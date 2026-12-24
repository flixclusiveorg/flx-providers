package com.flixclusive.provider.app.nightjar.room

import com.flixclusive.core.util.log.warnLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URLEncoder
import java.util.UUID

private const val MAX_CHAT_LINES = 200
private const val MAX_CREATE_TRIES = 3
private const val CLOSE_CODE_REPLACED = 4000
private const val CLOSE_CODE_MISSING = 4001
private const val CLOSE_CODE_KICKED = 4003
private const val CLOSE_CODE_TAKEN = 4004
private const val CONFIRM_LIMIT_MS = 3_000L
private const val OFFER_LIMIT_MS = 15_000L

private val endReasons =
    mapOf(
        CLOSE_NOT_A_RELAY to "That address is not a Nightjar relay.",
        // Two copies with the same key would otherwise keep replacing each other.
        CLOSE_CODE_REPLACED to "You joined this room somewhere else.",
        CLOSE_CODE_MISSING to "That room does not exist, or it has ended.",
        4002 to "That room is full.",
        CLOSE_CODE_KICKED to "The host removed you from the room.",
        CLOSE_CODE_TAKEN to "Could not create a room. Try again.",
    )

internal data class Party(
    val invite: Invite,
    val room: RoomState? = null,
    val isConnected: Boolean = false,
) {
    val link get() = invite.link(room?.server?.hasPartyPage == true)
}

internal data class ChatLine(
    val name: String,
    val text: String,
    val isMine: Boolean,
)

private class Unconfirmed(val message: ClientMessage, val sentAtMs: Long)

// Everything here runs on the scope's single thread.
internal class RoomSession(
    private val scope: CoroutineScope,
    private val connection: RoomConnection,
    private val store: PartyStore,
    private val now: () -> Long,
) {
    private val _party = MutableStateFlow<Party?>(null)
    val party = _party.asStateFlow()

    private val _chat = MutableStateFlow<List<ChatLine>>(emptyList())
    val chat = _chat.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _notices = MutableSharedFlow<Notice>(extraBufferCapacity = 16)
    val notices = _notices.asSharedFlow()

    private val _reactions = MutableSharedFlow<ServerMessage.React>(extraBufferCapacity = 16)
    val reactions = _reactions.asSharedFlow()

    private val _asks = MutableSharedFlow<ServerMessage.Ask>(extraBufferCapacity = 16)
    val asks = _asks.asSharedFlow()

    private val _subtitleAsks = MutableSharedFlow<ServerMessage.AskSubtitle>(extraBufferCapacity = 16)
    val subtitleAsks = _subtitleAsks.asSharedFlow()

    private val _offers = MutableSharedFlow<ServerMessage.Offer>(extraBufferCapacity = 16)
    val offers = _offers.asSharedFlow()

    private var running: Job? = null
    private var send: ((String) -> Unit)? = null
    private var key = ""
    private val unconfirmed = mutableListOf<Unconfirmed>()

    fun create(relay: String, name: String) = start(Invite.create(relay), name, isCreating = true)

    fun join(invite: Invite, name: String) = start(invite, name, isCreating = false)

    fun leave() {
        send(ClientMessage.Leave)
        stop(null)
        remember(null)
    }

    fun send(message: ClientMessage) {
        val send = send ?: return
        _party.value = _party.value?.let { it.copy(room = it.room?.after(message, now())) }
        if (message is ClientMessage.Control || message is ClientMessage.Media) unconfirmed += Unconfirmed(message, now())
        send(PartyJson.encodeToString(ClientMessage.serializer(), message))
    }

    /** The host's link for an episode or film. Null when the host does not share, or has none. */
    suspend fun askForLink(season: Int?, episode: Int?): ServerMessage.Offer? =
        withTimeoutOrNull(OFFER_LIMIT_MS) {
            offers
                .onSubscription { send(ClientMessage.Ask(season, episode)) }
                .first { it.season == season && it.episode == episode }
        }?.takeIf { it.url != null }

    private fun start(invite: Invite, name: String, isCreating: Boolean) {
        if (_party.value != null) leave()
        _error.value = null
        _chat.value = emptyList()
        _party.value = Party(invite)
        running = scope.launch { run(invite, name, isCreating) }
    }

    private fun remember(party: SavedParty?) = scope.launch { store.save(party) }

    private fun stop(reason: String?) {
        send = null
        _party.value = null
        _error.value = reason
        running?.cancel()
    }

    private suspend fun run(first: Invite, name: String, isCreating: Boolean) {
        key = store.load()?.takeIf { !isCreating && it.invite == first }?.key ?: "${UUID.randomUUID()}"
        var invite = first
        var createTries = 0
        var failures = 0

        while (true) {
            val hadRoom = _party.value?.room != null
            val create = if (isCreating && !hadRoom) "&create=1" else ""
            val url = "wss://${invite.relay}/rooms/${invite.code}?key=$key&name=${URLEncoder.encode(name, "UTF-8")}$create"
            val code = listen(url) { failures = 0 }

            send = null
            if (code == CLOSE_CODE_TAKEN && ++createTries < MAX_CREATE_TRIES) {
                invite = Invite.create(invite.relay)
                _party.value = Party(invite)
                continue
            }
            if (code == CLOSE_CODE_MISSING || code == CLOSE_CODE_KICKED) store.save(null)
            endReasons[code]?.let { return stop(it) }

            _party.value = _party.value?.copy(isConnected = false)
            delay(retryDelayMs(failures++))
        }
    }

    private suspend fun listen(url: String, onOpened: () -> Unit): Int? {
        var code: Int? = null
        connection.open(url).collect { frame ->
            when (frame) {
                is Frame.Opened -> {
                    unconfirmed.clear()
                    send = frame.send
                    onOpened()
                }
                is Frame.Text -> receive(frame.text)
                is Frame.Closed -> code = frame.code
            }
        }
        return code
    }

    private fun confirm(state: ServerMessage.State) {
        unconfirmed.removeAll { now() - it.sentAtMs > CONFIRM_LIMIT_MS }
        val kind = state.notice?.takeIf { it.memberId == state.you }?.kind ?: return
        val index =
            unconfirmed.indexOfFirst {
                if (it.message is ClientMessage.Media) kind == "media" else kind in setOf("speed", "seeked", "paused", "resumed")
            }
        repeat(index + 1) { unconfirmed.removeAt(0) }
    }

    private fun receive(text: String) {
        val message =
            try {
                PartyJson.decodeFromString(ServerMessage.serializer(), text)
            } catch (e: IllegalArgumentException) {
                warnLog("[Nightjar] Unknown message: ${e.javaClass.simpleName}")
                return
            }

        when (message) {
            is ServerMessage.State -> {
                confirm(message)
                _party.value?.takeIf { it.room == null }?.invite?.let { remember(SavedParty(it.relay, it.code, key)) }
                // This reply may have left the relay before my latest changes reached it.
                val room = unconfirmed.fold(RoomState(message, now())) { room, mine -> room.after(mine.message, now()) }
                _party.value = _party.value?.copy(room = room, isConnected = true)
                message.notice?.let(_notices::tryEmit)
            }
            is ServerMessage.Chat -> {
                val isMine = message.memberId == _party.value?.room?.server?.you
                _chat.value = (_chat.value + ChatLine(message.name, message.text, isMine)).takeLast(MAX_CHAT_LINES)
            }
            is ServerMessage.React -> _reactions.tryEmit(message)
            is ServerMessage.Ask -> _asks.tryEmit(message)
            is ServerMessage.AskSubtitle -> _subtitleAsks.tryEmit(message)
            is ServerMessage.Offer -> _offers.tryEmit(message)
        }
    }
}

internal fun retryDelayMs(failures: Int): Long = (1_000L shl failures.coerceAtMost(4)).coerceAtMost(15_000L)
