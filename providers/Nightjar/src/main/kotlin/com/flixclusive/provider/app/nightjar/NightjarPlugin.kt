package com.flixclusive.provider.app.nightjar

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Composable
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.provider.FlixclusiveProvider
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.app.nightjar.player.MessageSound
import com.flixclusive.provider.app.nightjar.player.PartyController
import com.flixclusive.provider.app.nightjar.player.QuickReactions
import com.flixclusive.provider.app.nightjar.room.RoomSession
import com.flixclusive.provider.app.nightjar.room.WebSocketConnection
import com.flixclusive.provider.app.nightjar.settings.LastParty
import com.flixclusive.provider.app.nightjar.settings.PrefsKey
import com.flixclusive.provider.app.nightjar.settings.NightjarSettingsScreen
import com.flixclusive.provider.app.nightjar.title.HostLinkProvider
import com.flixclusive.provider.app.nightjar.title.TitleOpener
import com.flixclusive.provider.capability.CrossMatchProviderApi
import com.flixclusive.provider.capability.MediaMetadataProviderApi
import com.flixclusive.provider.capability.MediaLinkProviderApi
import com.flixclusive.provider.extensions.getBool
import com.flixclusive.provider.extensions.setBool
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

@FlixclusiveProvider
class NightjarPlugin : ProviderPlugin() {
    private val scope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> warnLog("[Nightjar] Stopped: $e") },
        )

    private val session by lazy { RoomSession(scope, WebSocketConnection(), LastParty(settings), SystemClock::elapsedRealtime) }
    private val hostLinks by lazy { HostLinkProvider(session, id) }
    private val opener by lazy {
        val isSharing = suspend { settings.getBool(PrefsKey.SHARE_LINK, false) }
        val startSharing = suspend { settings.setBool(PrefsKey.SHARE_LINK, true) }
        TitleOpener(session, scope, hostLinks) { id }
            .also {
                val sound = MessageSound(scope, settings)
                val reactions = QuickReactions(scope, settings)
                PartyController(session, scope, it, hostLinks, isSharing, startSharing, sound, reactions, SystemClock::elapsedRealtime).start()
            }
    }

    override suspend fun getCrossMatchApi(context: Context): CrossMatchProviderApi = hostLinks

    override suspend fun getMetadataApi(context: Context): MediaMetadataProviderApi = hostLinks

    override suspend fun getMediaLinkApi(context: Context): MediaLinkProviderApi = hostLinks

    // Drops out without leaving, so that the party can be rejoined after an update.
    override suspend fun onUnload(context: Context) = scope.cancel()

    @Composable
    override fun SettingsScreen() = NightjarSettingsScreen(settings, session, opener::open)
}
