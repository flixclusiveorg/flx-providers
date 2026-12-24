package com.flixclusive.provider.app.nightjar.player

import android.app.Activity
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.provider.app.nightjar.room.About
import com.flixclusive.provider.app.nightjar.room.ClientMessage
import com.flixclusive.provider.app.nightjar.room.Notice
import com.flixclusive.provider.app.nightjar.room.PartyMedia
import com.flixclusive.provider.app.nightjar.room.RoomSession
import com.flixclusive.provider.app.nightjar.room.RoomState
import com.flixclusive.provider.app.nightjar.room.ServerMessage
import com.flixclusive.provider.app.nightjar.sync.LocalChange
import com.flixclusive.provider.app.nightjar.sync.MediaCoordinator
import com.flixclusive.provider.app.nightjar.sync.MediaMatch
import com.flixclusive.provider.app.nightjar.sync.MediaStep
import com.flixclusive.provider.app.nightjar.sync.PlayerAction
import com.flixclusive.provider.app.nightjar.sync.SyncEngine
import com.flixclusive.provider.app.nightjar.sync.matches
import com.flixclusive.provider.app.nightjar.title.HostLinkProvider
import com.flixclusive.provider.app.nightjar.title.OpenDecider
import com.flixclusive.provider.app.nightjar.title.TitleOpener
import com.flixclusive.provider.app.nightjar.ui.PartyIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

private const val TICK_MS = 1_000L
private const val STALL_REPORT_MS = 600L
private const val FOLLOW_LIMIT_MS = 60_000L
private const val OTHER_CUT_MS = 60_000L
private const val OWN_LINK_LIMIT_MS = 10_000L

// Runs on the main thread, like the player it watches.
internal class PartyController(
    private val session: RoomSession,
    private val scope: CoroutineScope,
    private val opener: TitleOpener,
    private val hostLinks: HostLinkProvider,
    private val isSharing: suspend () -> Boolean,
    startSharing: suspend () -> Unit,
    private val sound: MessageSound,
    private val reactions: QuickReactions,
    private val now: () -> Long,
) {
    private val engine = SyncEngine()
    private val coordinator = MediaCoordinator()
    private val decider = OpenDecider()

    private var host: HostScreen? = null
    private var overlay: PartyOverlay? = null
    private var aligned: PartyMedia? = null
    private var isKnownToPlay = false
    private var isToggling = false
    private var stalledSinceMs: Long? = null
    private var followUntilMs: Long? = null
    private var presence: ClientMessage.Presence? = null
    private var readLines = 0

    // Who plays the host's link, and which one they were sent.
    private val borrowers = mutableMapOf<String, String>()

    // The only addresses a guest may have this phone read, with the headers of the stream they came with.
    private val lentSubtitles = mutableMapOf<String, Map<String, String>>()

    private val browserSharing = BrowserSharing(startSharing)

    private val listener =
        object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // Decided now, because by the time the check below runs the room may have moved on.
                if (playWhenReady == session.party.value?.room?.shouldPlay) return
                // Only after this call is it clear whether the host paused to close, to change episode or on a dead link.
                isToggling = true
                scope.launch {
                    isToggling = false
                    val screen = host ?: return@launch
                    val isUsers = playWhenReady || screen.player.playbackState !in setOf(Player.STATE_ENDED, Player.STATE_IDLE)
                    if (isUsers && screen.player.playWhenReady == playWhenReady) onLocalChange(LocalChange.PLAY_PAUSE)
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = onLocalChange(LocalChange.SPEED)

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) onLocalChange(LocalChange.SEEK)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                scope.launch {
                    if (playbackState == Player.STATE_BUFFERING) {
                        step()
                        delay(STALL_REPORT_MS)
                    }
                    step()
                }
            }
        }

    fun start() {
        scope.launch {
            session.party.map { it != null }.distinctUntilChanged().collectLatest { isInParty ->
                if (!isInParty) return@collectLatest
                readLines = 0
                try {
                    watch()
                } finally {
                    detach()
                    presence = null
                    decider.reset()
                    opener.cancel()
                    borrowers.clear()
                    lentSubtitles.clear()
                    browserSharing.reset()
                }
            }
        }
    }

    private suspend fun watch() =
        coroutineScope {
            launch { session.party.collect { step() } }
            launch { session.notices.collect(::onNotice) }
            launch { session.reactions.collect { overlay?.react(it) } }
            launch { session.chat.collect { showChat() } }
            launch { session.chat.drop(1).collect { if (it.lastOrNull()?.isMine == false) overlay?.playSound() } }
            launch { session.party.collect { party -> party?.room?.let { browserSharing.update(it) } } }
            launch { session.asks.collect { launch { offer(it) } } }
            launch { session.subtitleAsks.collect { launch { sendSubtitle(it) } } }
            launch { session.offers.collect(hostLinks::onOffer) }
            launch {
                while (true) {
                    refreshLink()
                    delay(TICK_MS)
                }
            }
            while (true) {
                step()
                delay(TICK_MS)
            }
        }

    private fun step() =
        guard {
            val party = session.party.value ?: return@guard
            if (!party.isConnected) presence = null

            val screen = HostPlayerLocator.locate()
            if (party.room != null && decider.shouldOpen(party.room, screen != null, wasInStep = aligned != null)) opener.open()
            if (screen == null) {
                releasePlayer()
                present(isWatching = false, isBuffering = party.room?.isHost == false && opener.isOpening)
                HostPlayerLocator.resumedActivity()?.let(::showOverlay)
                overlay?.show(party, "Connecting…".takeIf { !party.isConnected })
                return@guard
            }
            attach(screen)

            val status = if (party.room != null && party.isConnected) sync(screen, party.room) else "Connecting…"
            overlay?.show(party, status)
        }

    /** Returns what the user should know, if anything. */
    private fun sync(screen: HostScreen, before: RoomState): String? {
        if (!screen.isActive) {
            present(isWatching = false, isBuffering = false)
            return null
        }

        val isFollowing = followUntilMs?.let { now() < it } == true
        if (!isFollowing) followUntilMs = null

        val local = screen.media()?.takeIf { screen.isLoaded }
        if (local == null) {
            present(isWatching = isFollowing || isKnownToPlay, isBuffering = true)
            return null
        }

        when (coordinator.next(local, before)) {
            MediaStep.PUBLISH -> {
                val playback = screen.playback()
                session.send(ClientMessage.Media(local, playback.isPlaying, playback.positionMs))
            }
            MediaStep.FOLLOW -> follow(screen, before)
            MediaStep.NONE -> Unit
        }

        val room = session.party.value?.room ?: return null
        val target = room.media ?: return "Only the host can pick what to watch"
        val match = local.matches(target)
        if (match != MediaMatch.SAME) {
            present(isWatching = followUntilMs != null, isBuffering = followUntilMs != null)
            return when {
                followUntilMs != null -> "Opening ${target.episodeLabel}…"
                match == MediaMatch.OTHER_EPISODE -> "Go to ${target.episodeLabel} to rejoin"
                else -> "The room is watching ${target.label}"
            }
        }

        followUntilMs = null
        align(screen, local)
        return room.waitingNames.takeIf { it.isNotEmpty() }?.let { "Waiting for ${it.joinToString()}" }
    }

    private fun align(screen: HostScreen, local: PartyMedia) {
        val playback = screen.playback()
        if (playback.isReady) {
            stalledSinceMs = null
            isKnownToPlay = true
        } else if (stalledSinceMs == null) {
            stalledSinceMs = now()
        }
        val isStalled = stalledSinceMs?.let { !isKnownToPlay || now() - it >= STALL_REPORT_MS } == true
        present(isWatching = isKnownToPlay, isBuffering = isStalled)

        val room = session.party.value?.room ?: return
        if (isToggling || screen.player.playbackState == Player.STATE_IDLE) return
        engine.reconcile(playback, room, now()).forEach { screen.player.apply(it) }

        if (playback.isReady && aligned?.matches(local) != MediaMatch.SAME) {
            aligned = local
            val otherMs = room.media?.durationMs ?: 0
            if (otherMs > 0 && abs(otherMs - local.durationMs) > OTHER_CUT_MS) {
                overlay?.announce("Your video has a different length, so it may be out of step")
            }
        }
    }

    private fun onLocalChange(change: LocalChange) =
        guard {
            val screen = host ?: return@guard
            val room = session.party.value?.takeIf { it.isConnected }?.room ?: return@guard
            val local = screen.media() ?: return@guard
            val isShared =
                aligned?.matches(local) == MediaMatch.SAME && room.media?.matches(local) == MediaMatch.SAME
            if (!isShared || !screen.isLoaded || !screen.isActive) return@guard

            val control = engine.toPublish(change, screen.playback(), room, now())
            if (control != null && room.canControl) {
                session.send(control)
            } else if (control != null) {
                engine.allowCorrection()
                overlay?.announce("The host has locked the controls", PartyIcon.LOCK)
            }
            // Not now: the player is still telling its other listeners about this change.
            scope.launch { step() }
        }

    private fun follow(screen: HostScreen, room: RoomState) {
        val season = room.media?.season ?: return
        val episode = room.media?.episode ?: return
        if (screen.openEpisode(season, episode)) followUntilMs = now() + FOLLOW_LIMIT_MS
    }

    // The guest may be quicker to the next episode than the host, so wait for the host's own link.
    private suspend fun offer(ask: ServerMessage.Ask) {
        // The guest may ask before the setting is saved.
        session.party.value?.room?.let { browserSharing.update(it) }
        val link =
            withTimeoutOrNull(OWN_LINK_LIMIT_MS) {
                if (isSharing()) {
                    while (true) {
                        linkFor(ask)?.let { return@withTimeoutOrNull it }
                        delay(TICK_MS)
                    }
                }
                null
            }
        lend(ask.memberId, ask.season, ask.episode, link, aboutFor(ask))
    }

    private fun lend(memberId: String, season: Int?, episode: Int?, link: HostLink?, about: About? = null) {
        if (link != null) {
            borrowers[memberId] = link.url
            link.subtitles.forEach { lentSubtitles[it.url] = link.headers.forSubtitles() }
        }
        session.send(
            ClientMessage.Offer(memberId, season, episode, link?.url, link?.headers.orEmpty(), link?.subtitles.orEmpty(), about),
        )
    }

    private suspend fun sendSubtitle(ask: ServerMessage.AskSubtitle) {
        val headers = lentSubtitles[ask.url] ?: headersAfterRestart(ask) ?: return
        session.send(ClientMessage.Subtitle(ask.memberId, ask.url, readSubtitle(ask.url, headers)))
    }

    // The guest may still play a link from before this app restarted.
    private suspend fun headersAfterRestart(ask: ServerMessage.AskSubtitle): Map<String, String>? {
        val media = session.party.value?.room?.media ?: return null
        if (!isSharing()) return null
        val link = linkFor(ServerMessage.Ask(ask.memberId, media.season, media.episode)) ?: return null
        return link.headers.forSubtitles().takeIf { link.subtitles.any { it.url == ask.url } }
    }

    // The host can change server or provider at any time, often because the old link died.
    private suspend fun refreshLink() {
        try {
            val room = session.party.value?.takeIf { it.isConnected }?.room ?: return
            if (room.isHost) relend(room) else reborrow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            warnLog("[Nightjar] Could not refresh the shared link: $e")
        }
    }

    private suspend fun relend(room: RoomState) {
        if (borrowers.isEmpty() || !isSharing()) return
        val screen = host?.takeIf { it.isActive && it.player.playbackState == Player.STATE_READY } ?: return
        val local = screen.media()?.takeIf { room.media?.matches(it) == MediaMatch.SAME } ?: return
        if (borrowers.values.all { it == screen.playingUrl }) return

        val link = screen.link() ?: return
        borrowers.filterValues { it != link.url }.keys.forEach { lend(it, local.season, local.episode, link) }
    }

    private suspend fun reborrow() {
        val screen = host?.takeIf { it.isActive } ?: return
        val local = screen.media() ?: return
        val url = screen.playingUrl ?: return
        if (hostLinks.takeNewer(local, screen.isOwnTitle, url) && screen.playingUrl == url) screen.reloadLink()
    }

    private suspend fun linkFor(ask: ServerMessage.Ask): HostLink? {
        val screen = host?.takeIf { it.isLoaded } ?: return null
        return try {
            val local = screen.media()
            if (local?.season == ask.season && local?.episode == ask.episode) screen.link() else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            warnLog("[Nightjar] No link to share: $e")
            null
        }
    }

    private fun aboutFor(ask: ServerMessage.Ask): About? {
        val isWeb = session.party.value?.room?.server?.members?.any { it.id == ask.memberId && it.isWeb } == true
        val screen = host?.takeIf { isWeb } ?: return null
        return try {
            val local = screen.media()
            if (local?.season == ask.season && local?.episode == ask.episode) screen.about() else null
        } catch (e: Exception) {
            warnLog("[Nightjar] No details to share: $e")
            null
        }
    }

    // Buffering without watching means still opening. The room only waits for that when the title is new.
    private fun present(isWatching: Boolean, isBuffering: Boolean) {
        val next = ClientMessage.Presence(isWatching, isBuffering)
        if (next == presence || session.party.value?.isConnected != true) return
        presence = next
        session.send(next)
    }

    private fun onNotice(notice: Notice) {
        val room = session.party.value?.room ?: return
        if (notice.kind in setOf("seeked", "paused", "media")) {
            engine.allowCorrection()
            step()
        }
        // Someone who is browsing the app does not need every pause.
        if (host == null && notice.kind in setOf("paused", "resumed", "seeked", "speed")) return
        if (notice.memberId != room.server.you || notice.kind == "host") {
            guard { overlay?.announce(notice.describe(room), notice.icon) }
        }
    }

    private fun attach(screen: HostScreen) {
        if (host?.player !== screen.player) {
            releasePlayer()
            host = screen
        }
        // The host can rebuild its player behind the same object. Adding the listener twice has no effect.
        screen.player.addListener(listener)
        showOverlay(screen.activity)
    }

    private fun showOverlay(activity: Activity) {
        if (overlay?.activity === activity) return
        overlay?.remove()
        overlay = PartyOverlay(activity, session, sound, reactions, ::showChat)
        showChat()
    }

    private fun detach() {
        releasePlayer()
        guard { overlay?.remove() }
        overlay = null
    }

    private fun releasePlayer() {
        guard { host?.player?.removeListener(listener) }
        host = null
        aligned = null
        isKnownToPlay = false
        stalledSinceMs = null
        followUntilMs = null
        coordinator.reset()
    }

    private fun showChat() =
        guard {
            val overlay = overlay ?: return@guard
            val lines = session.chat.value
            if (overlay.isPanelOpen) readLines = lines.size
            overlay.showChat(lines, unread = (lines.size - readLines).coerceAtLeast(0))
        }
}

private fun Player.apply(action: PlayerAction) =
    when (action) {
        is PlayerAction.SetSpeed -> setPlaybackSpeed(action.speed)
        is PlayerAction.SetPlaying -> playWhenReady = action.isPlaying
        is PlayerAction.Seek -> seekTo(action.positionMs)
    }

internal fun Notice.describe(room: RoomState): String =
    when (kind) {
        "paused" -> "$name paused"
        "resumed" -> "$name pressed play"
        "seeked" -> "$name jumped to ${clock(room.server.positionMs)}"
        "speed" -> "$name set the speed to ${room.server.speed}x"
        "media" -> "$name put on ${room.media?.label}"
        "joined" -> "$name joined"
        "left" -> "$name left"
        "locked" -> "$name locked the controls"
        "unlocked" -> "$name unlocked the controls"
        "host" -> if (memberId == room.server.you) "You are the host now" else "$name is the host now"
        "kicked" -> "$name was removed"
        else -> name
    }

private val Notice.icon
    get() =
        when (kind) {
            "paused" -> PartyIcon.PAUSE
            "resumed", "media" -> PartyIcon.PLAY
            "seeked", "speed" -> PartyIcon.SEEK
            "joined" -> PartyIcon.JOIN
            "left", "kicked" -> PartyIcon.LEAVE
            "locked" -> PartyIcon.LOCK
            "unlocked" -> PartyIcon.UNLOCK
            "host" -> PartyIcon.STAR
            else -> null
        }

internal fun clock(ms: Long): String {
    val seconds = ms / 1000
    val tail = "${(seconds / 60 % 60).toString().padStart(if (seconds >= 3600) 2 else 1, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
    return if (seconds >= 3600) "${seconds / 3600}:$tail" else tail
}
