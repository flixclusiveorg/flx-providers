package com.flixclusive.provider.app.nightjar.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.flixclusive.provider.app.nightjar.room.ClientMessage
import com.flixclusive.provider.app.nightjar.room.Invite
import com.flixclusive.provider.app.nightjar.room.Member
import com.flixclusive.provider.app.nightjar.room.Party
import com.flixclusive.provider.app.nightjar.room.RoomSession
import com.flixclusive.provider.app.nightjar.room.SavedParty
import com.flixclusive.provider.app.nightjar.room.parseRelay
import com.flixclusive.provider.app.nightjar.ui.Brand
import com.flixclusive.provider.app.nightjar.ui.Field
import com.flixclusive.provider.app.nightjar.ui.ICON_URL
import com.flixclusive.provider.app.nightjar.ui.NightjarTheme
import com.flixclusive.provider.app.nightjar.ui.PartyGlyph
import com.flixclusive.provider.app.nightjar.ui.PartyIcon
import com.flixclusive.provider.app.nightjar.ui.RoundButton
import com.flixclusive.provider.app.nightjar.ui.Toggle
import com.flixclusive.provider.app.nightjar.ui.WideButton
import com.flixclusive.provider.extensions.getBoolAsFlow
import com.flixclusive.provider.extensions.getString
import com.flixclusive.provider.extensions.setBool
import com.flixclusive.provider.extensions.setString
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

private const val MAX_NAME = 24
private const val CHECK_DELAY_MS = 600L
private const val RETRY_MS = 5_000L
private const val CONFIRM_MS = 3_000L

@Composable
internal fun NightjarSettingsScreen(settings: DataStore<Preferences>, session: RoomSession, onOpenTitle: () -> Unit) =
    NightjarTheme {
        val party by session.party.collectAsStateWithLifecycle()

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            party?.let { InParty(it, settings, session, onOpenTitle) } ?: Lobby(settings, session)
            UpdateNote()
        }
    }

/** The bird in its bubble, as on the web page, next to what is going on. */
@Composable
private fun Header(title: String, detail: String, isAlert: Boolean = false, content: @Composable ColumnScope.() -> Unit) =
    Card {
        Row(
            modifier = Modifier.padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(64.dp).background(Color(Brand.container), CircleShape), contentAlignment = Alignment.Center) {
                AsyncImage(model = ICON_URL, contentDescription = null, modifier = Modifier.size(40.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(if (isAlert) Brand.error else Brand.mutedText),
                )
            }
        }
        content()
    }

@Composable
private fun UpdateNote() =
    Row(
        modifier = Modifier.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PartyGlyph(PartyIcon.INFO, tint = Color(Brand.mutedText), size = 16.dp)
        Hint("An app update can suddenly break Nightjar until it is updated too.")
    }

@Composable
private fun Lobby(settings: DataStore<Preferences>, session: RoomSession) {
    val scope = rememberCoroutineScope()
    val error by session.error.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf<String?>(null) }
    var invite by remember { mutableStateOf("") }
    var relayText by remember { mutableStateOf("") }
    var isGuideOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        name = settings.getString(PrefsKey.NAME, null).orEmpty()
        invite = settings.getString(PrefsKey.LAST_INVITE, null).orEmpty()
        relayText = settings.getString(PrefsKey.RELAY, null).orEmpty()
    }

    fun save(key: String, value: String?) = scope.launch { settings.setString(key, value) }

    val relay = parseRelay(relayText)
    val parsedInvite = Invite.parse(invite, relay)
    val displayName = name?.trim().orEmpty()
    val hasName = displayName.isNotEmpty()
    val detail = if (name == null || hasName) "Everyone stays in sync." else "Enter your name to join or host a party."

    Header(title = "Watch together", detail = error ?: detail, isAlert = error != null) {
        Field(
            value = name.orEmpty(),
            hint = "Your name",
            icon = PartyIcon.PERSON,
            onChange = {
                name = it.take(MAX_NAME)
                save(PrefsKey.NAME, it.take(MAX_NAME).trim().ifEmpty { null })
            },
        )
    }

    Rejoin(settings, isEnabled = hasName) { session.join(it, displayName) }

    Card {
        Title("Join a party")
        Field(value = invite, hint = "Invite", icon = PartyIcon.LINK, isAddress = true, onChange = { invite = it })
        WideButton(
            text = "Join",
            icon = PartyIcon.JOIN,
            isEnabled = hasName && parsedInvite != null,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                parsedInvite?.let {
                    save(PrefsKey.LAST_INVITE, it.toString())
                    session.join(it, displayName)
                }
            },
        )
    }

    Card {
        val isWorking = isWorking(relay)
        Title("Host a party")
        if (relay == null) Hint("Hosting needs your own free relay on Cloudflare. Guests don't need one.")
        Field(
            value = relayText,
            hint = "Relay address",
            icon = PartyIcon.RELAY,
            isAddress = true,
            end = {
                when (isWorking) {
                    true -> PartyGlyph(PartyIcon.CHECK, tint = Color(Brand.accent), description = "This relay works")
                    false -> PartyGlyph(PartyIcon.CLOSE, tint = Color(Brand.error))
                    null -> if (relay != null) PartyGlyph(PartyIcon.WAIT, tint = Color(Brand.mutedText), description = "Checking")
                }
            },
            onChange = {
                relayText = it
                save(PrefsKey.RELAY, parseRelay(it))
            },
        )
        if (isWorking == false) ErrorText("No relay answered there.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WideButton(
                text = "Create a room",
                icon = PartyIcon.GROUP,
                isEnabled = hasName && relay != null,
                modifier = Modifier.weight(1f),
                onClick = { relay?.let { session.create(it, displayName) } },
            )
            RoundButton(PartyIcon.HELP, "How to set up a relay") { isGuideOpen = true }
        }
    }

    if (isGuideOpen) RelayGuide(onDismiss = { isGuideOpen = false })
}

/** Shown only once the relay says that the room is still there. */
@Composable
private fun Rejoin(settings: DataStore<Preferences>, isEnabled: Boolean, onRejoin: (Invite) -> Unit) {
    val lastParty = remember { LastParty(settings) }
    val saved by lastParty.saved.collectAsStateWithLifecycle(null)
    val found by produceState<Pair<SavedParty, RoomPreview>?>(null, saved) {
        value = null
        val party = saved ?: return@produceState
        while (true) {
            try {
                value = previewRoom(party)?.let { party to it }
                if (value == null) lastParty.save(null)
                return@produceState
            } catch (_: IOException) {
                delay(RETRY_MS)
            }
        }
    }
    val (party, preview) = found ?: return
    Card {
        Title("Your last party")
        Hint(preview.detail)
        WideButton(
            text = "Rejoin ${party.code}",
            icon = PartyIcon.JOIN,
            isEnabled = isEnabled,
            modifier = Modifier.fillMaxWidth(),
            onClick = { onRejoin(party.invite) },
        )
    }
}

/** Null while it is not known. */
@Composable
private fun isWorking(relay: String?): Boolean? {
    val isWorking by produceState<Boolean?>(null, relay) {
        value = null
        if (relay == null) return@produceState
        delay(CHECK_DELAY_MS)
        value = isRelay(relay)
    }
    return isWorking
}

@Composable
private fun InParty(party: Party, settings: DataStore<Preferences>, session: RoomSession, onOpenTitle: () -> Unit) {
    val context = LocalContext.current
    val room = party.room
    var isCodeShown by remember { mutableStateOf(false) }
    var isAskingToLeave by remember { mutableStateOf(false) }
    if (isAskingToLeave) {
        LaunchedEffect(Unit) {
            delay(CONFIRM_MS)
            isAskingToLeave = false
        }
    }

    Header(
        title = party.invite.code,
        detail =
            when {
                isAskingToLeave -> "Tap again to leave"
                !party.isConnected -> "Connecting…"
                room?.media != null -> "Watching ${room.media?.label}"
                room?.isHost == false -> "Waiting for the host to play something. It opens here by itself."
                else -> "Play something to start. It opens for your guests too."
            },
        isAlert = isAskingToLeave,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WideButton(text = "Invite", icon = PartyIcon.SHARE, modifier = Modifier.weight(1f)) { context.shareInvite(party) }
            RoundButton(
                icon = PartyIcon.QR_CODE,
                description = if (isCodeShown) "Hide the QR code" else "Show a QR code",
                tint = Color(if (isCodeShown) Brand.onContainer else Brand.text),
                fill = Color(if (isCodeShown) Brand.container else Brand.chip),
            ) { isCodeShown = !isCodeShown }
            // An icon next to others is easy to hit by mistake, so leaving takes a second tap.
            RoundButton(
                icon = PartyIcon.LEAVE,
                description = if (isAskingToLeave) "Tap again to leave" else "Leave the room",
                tint = Color(if (isAskingToLeave) Brand.onErrorContainer else Brand.text),
                fill = Color(if (isAskingToLeave) Brand.errorContainer else Brand.chip),
            ) { if (isAskingToLeave) session.leave() else isAskingToLeave = true }
        }
        if (isCodeShown) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QrCode(party.link)
                Hint("Scan it to open the party in a browser.")
            }
        }
    }

    if (room == null) return
    val isWatching = room.server.members.any { it.id == room.server.you && it.isWatching }
    if (room.media != null && !(room.isHost && isWatching)) {
        WideButton(text = "Open ${room.media?.label}", icon = PartyIcon.PLAY, modifier = Modifier.fillMaxWidth(), onClick = onOpenTitle)
    }
    Card {
        room.server.members.forEach { member ->
            MemberRow(
                member = member,
                isHost = member.id == room.server.hostId,
                isYou = member.id == room.server.you,
                canManage = room.isHost,
                send = session::send,
            )
        }
    }
    if (room.isHost) {
        Card {
            Toggle("Only I control playback", PartyIcon.LOCK, isOn = room.server.isLocked) { session.send(ClientMessage.Lock(it)) }
            ShareLink(settings)
        }
    } else if (room.server.isLocked) {
        Hint("The host has locked the controls.")
    }
}

@Composable
private fun ShareLink(settings: DataStore<Preferences>) {
    val scope = rememberCoroutineScope()
    val isSharing by remember { settings.getBoolAsFlow(PrefsKey.SHARE_LINK, false) }.collectAsStateWithLifecycle(false)
    Toggle("Share my stream link", PartyIcon.LINK, isOn = isSharing) { scope.launch { settings.setBool(PrefsKey.SHARE_LINK, it) } }
    Hint(
        "Guests then play your link and subtitles. A link can give access to the account behind it, such as a debrid service, " +
            "so only share it with people you trust.\n\n" +
            "Turns on by itself for browser guests, who cannot watch without it. Their video may go through your relay.",
    )
}

@Composable
private fun MemberRow(
    member: Member,
    isHost: Boolean,
    isYou: Boolean,
    canManage: Boolean,
    send: (ClientMessage) -> Unit,
) {
    Row(
        modifier = Modifier.alpha(if (member.isOnline) 1f else 0.5f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Face(member, isHost)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = if (isYou) "You" else member.name, fontWeight = FontWeight.SemiBold)
            val state =
                when {
                    !member.isOnline -> "Offline"
                    member.isWatching -> "Watching"
                    else -> "Not watching yet"
                }
            Hint(if (member.isWeb) "$state, in a browser" else state)
        }
        if (canManage && !isYou) {
            // A browser has no link to share.
            if (!member.isWeb) RoundButton(PartyIcon.STAR, "Make ${member.name} the host") { send(ClientMessage.Host(member.id)) }
            RoundButton(PartyIcon.CLOSE, "Remove ${member.name}") { send(ClientMessage.Kick(member.id)) }
        }
    }
}

// The same faces as in the player's panel.
@Composable
private fun Face(member: Member, isHost: Boolean) =
    Box {
        val isHere = member.isOnline && member.isWatching
        Box(
            modifier = Modifier.size(40.dp).background(Color(if (isHere) Brand.container else Brand.chip), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = member.name.take(1).uppercase(),
                color = Color(if (isHere) Brand.onContainer else Brand.mutedText),
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (isHost) {
            Box(
                modifier = Modifier.align(Alignment.BottomEnd).size(16.dp).background(Color(Brand.accent), CircleShape),
                contentAlignment = Alignment.Center,
            ) { PartyGlyph(PartyIcon.STAR, tint = Color(Brand.onAccent), description = "Host", size = 12.dp) }
        }
    }

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier = Modifier.fillMaxWidth().background(Color(Brand.surface), RoundedCornerShape(28.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )

@Composable
private fun Title(text: String) =
    Text(text = text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 4.dp))

@Composable
private fun ErrorText(text: String) = Text(text = text, style = MaterialTheme.typography.bodySmall, color = Color(Brand.error))

@Composable
internal fun Hint(text: String) = Text(text = text, style = MaterialTheme.typography.bodySmall, color = Color(Brand.mutedText))
