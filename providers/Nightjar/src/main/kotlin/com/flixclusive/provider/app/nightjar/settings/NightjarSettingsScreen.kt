package com.flixclusive.provider.app.nightjar.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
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
import com.flixclusive.provider.app.nightjar.room.parseRelay
import com.flixclusive.provider.app.nightjar.ui.ICON_URL
import com.flixclusive.provider.app.nightjar.ui.NightjarTheme
import com.flixclusive.provider.app.nightjar.ui.infoIcon
import com.flixclusive.provider.extensions.getBoolAsFlow
import com.flixclusive.provider.extensions.getString
import com.flixclusive.provider.extensions.setBool
import com.flixclusive.provider.extensions.setString
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MAX_NAME = 24
private const val CHECK_DELAY_MS = 600L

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
            Header()
            party?.let { InParty(it, settings, session, onOpenTitle) } ?: Lobby(settings, session)
            UpdateNote()
        }
    }

@Composable
private fun Header() {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AsyncImage(model = ICON_URL, contentDescription = null, modifier = Modifier.size(56.dp))
        Column {
            Text(text = "Nightjar", style = MaterialTheme.typography.headlineSmall, color = colors.onBackground)
            Hint("Watch together, in sync.")
        }
    }
}

@Composable
private fun UpdateNote() =
    Row(
        modifier = Modifier.padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(infoIcon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Hint("Nightjar is tied closely to the app's inner workings. An app update can suddenly break it until Nightjar is updated too.")
    }

@Composable
private fun Lobby(settings: DataStore<Preferences>, session: RoomSession) {
    val scope = rememberCoroutineScope()
    val error by session.error.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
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
    val displayName = name.trim().ifEmpty { "Guest" }

    error?.let { Text(text = it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 4.dp)) }

    Card {
        Field(
            value = name,
            label = "Your name",
            onChange = {
                name = it.take(MAX_NAME)
                save(PrefsKey.NAME, name.trim().ifEmpty { null })
            },
        )
    }

    Card {
        Title("Join a party")
        Field(value = invite, label = "Invite", isAddress = true, onChange = { invite = it })
        Button(
            enabled = parsedInvite != null,
            onClick = {
                parsedInvite?.let {
                    save(PrefsKey.LAST_INVITE, it.toString())
                    session.join(it, displayName)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Join") }
    }

    Card {
        Title("Host a party")
        Hint("Hosting needs your own free relay on Cloudflare. Guests don't need one.")
        OutlinedButton(onClick = { isGuideOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("How to set up a relay") }
        Field(
            value = relayText,
            label = "Relay address",
            isAddress = true,
            onChange = {
                relayText = it
                save(PrefsKey.RELAY, parseRelay(it))
            },
        )
        RelayCheck(relay)
        Button(
            enabled = relay != null,
            onClick = { relay?.let { session.create(it, displayName) } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Create a room") }
    }

    if (isGuideOpen) RelayGuide(onDismiss = { isGuideOpen = false })
}

@Composable
private fun RelayCheck(relay: String?) {
    if (relay == null) return
    val isWorking by produceState<Boolean?>(null, relay) {
        value = null
        delay(CHECK_DELAY_MS)
        value = isRelay(relay)
    }
    when (isWorking) {
        null -> Hint("Checking…")
        true -> Hint("This relay works.")
        false -> Text(
            text = "No relay answered there.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun InParty(party: Party, settings: DataStore<Preferences>, session: RoomSession, onOpenTitle: () -> Unit) {
    val context = LocalContext.current
    val room = party.room

    Card {
        Hint(if (party.isConnected) "Room" else "Connecting…")
        Text(text = party.invite.code, style = MaterialTheme.typography.displaySmall)
        Hint(
            when {
                room?.media != null -> "Watching ${room.media?.label}"
                room?.isHost == false -> "Waiting for the host to play something. It opens here by itself."
                else -> "Play something to start. It opens for your guests too."
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { context.shareInvite(party.invite) }) { Text("Share invite") }
            OutlinedButton(onClick = session::leave) { Text("Leave") }
        }
    }

    if (room == null) return
    if (room.isHost) {
        ShareLink(settings)
    } else if (room.media != null) {
        Button(onClick = onOpenTitle, modifier = Modifier.fillMaxWidth()) { Text("Open ${room.media?.label}") }
    }
    Card {
        Title("Members")
        room.server.members.forEach { member ->
            MemberRow(
                member = member,
                isHost = member.id == room.server.hostId,
                isYou = member.id == room.server.you,
                canManage = room.isHost,
                send = session::send,
            )
        }
        if (room.isHost) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Only I control playback", modifier = Modifier.weight(1f))
                Switch(checked = room.server.isLocked, onCheckedChange = { session.send(ClientMessage.Lock(it)) })
            }
        } else if (room.server.isLocked) {
            Hint("The host has locked the controls.")
        }
    }
}

@Composable
private fun ShareLink(settings: DataStore<Preferences>) {
    val scope = rememberCoroutineScope()
    val isSharing by remember { settings.getBoolAsFlow(PrefsKey.SHARE_LINK, false) }.collectAsStateWithLifecycle(false)
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = "Share my stream link", modifier = Modifier.weight(1f))
            Switch(
                checked = isSharing,
                onCheckedChange = { scope.launch { settings.setBool(PrefsKey.SHARE_LINK, it) } },
            )
        }
        Hint(
            "Guests then play your link and subtitles instead of finding their own. A link can give access to the account behind it, " +
                "such as a debrid service, so only turn this on with people you trust. Some links work for you alone.",
        )
    }
}

@Composable
private fun MemberRow(
    member: Member,
    isHost: Boolean,
    isYou: Boolean,
    canManage: Boolean,
    send: (ClientMessage) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = if (isYou) "${member.name} (you)" else member.name)
            val state =
                when {
                    !member.isOnline -> "Offline"
                    member.isWatching -> "Watching"
                    else -> "Not watching yet"
                }
            Hint(if (isHost) "Host, ${state.lowercase()}" else state)
        }
        if (canManage && !isYou) {
            TextButton(onClick = { send(ClientMessage.Host(member.id)) }) { Text("Make host") }
            TextButton(onClick = { send(ClientMessage.Kick(member.id)) }) { Text("Remove") }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { content() }
    }
}

@Composable
private fun Title(text: String) = Text(text = text, style = MaterialTheme.typography.titleMedium)

@Composable
internal fun Hint(text: String) =
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Field(value: String, label: String, isAddress: Boolean = false, onChange: (String) -> Unit) =
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(keyboardType = if (isAddress) KeyboardType.Uri else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
    )
