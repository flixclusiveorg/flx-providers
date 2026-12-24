package com.flixclusive.provider.app.nightjar.player

import android.app.Activity
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.media3.common.Player
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.provider.app.nightjar.callSuspend
import com.flixclusive.provider.app.nightjar.get
import com.flixclusive.provider.app.nightjar.read
import com.flixclusive.provider.app.nightjar.room.About
import com.flixclusive.provider.app.nightjar.room.PartyMedia
import com.flixclusive.provider.app.nightjar.room.PartySubtitle
import com.flixclusive.provider.app.nightjar.sync.Playback
import com.flixclusive.provider.app.nightjar.sync.about
import com.flixclusive.provider.app.nightjar.sync.toPartyMedia
import com.flixclusive.provider.app.nightjar.title.RoomTitles
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

private const val MAX_SUBTITLES_SIZE = 20_000

internal class HostScreen(
    val activity: Activity,
    val player: Player,
    private val viewModel: Any,
) {
    // The player screen's own state. The host pauses once it is stopped or closing, and that must not pause the room.
    // Picture-in-picture stays started.
    val isActive: Boolean
        get() {
            val view = player.javaClass.getDeclaredField("subtitleView").apply { isAccessible = true }.get(player) as View?
            return view?.findViewTreeLifecycleOwner()?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true
        }

    // While the host swaps videos its own resume seek looks like the user's, but has no duration yet.
    val isLoaded get() = player.duration > 0

    fun media(): PartyMedia? {
        val media = metadata() ?: return null
        val episode = uiState().get("getCurrentEpisode") as Episode?
        if (media.isShow && episode == null) return null

        return media.toPartyMedia(episode, player.duration.coerceAtLeast(0))
    }

    fun about(): About? = metadata()?.about(uiState().get("getCurrentEpisode") as Episode?)

    fun playback() =
        Playback(
            isPlaying = player.playWhenReady,
            positionMs = player.currentPosition,
            durationMs = player.duration,
            speed = player.playbackParameters.speed,
            isReady = player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_ENDED,
            canSeek = player.canSeek(),
        )

    fun openEpisode(season: Int, number: Int): Boolean {
        val next = uiState().get("getNextEpisode") as Episode?
        val episode =
            (metadata() as? Show)?.getEpisode(season, number)
                ?: next?.takeIf { it.season == season && it.number == number }
                ?: RoomTitles.episode(season, number).takeIf { RoomTitles.isOwn(metadata()) }
                ?: return false
        viewModel.javaClass.getMethod("onEpisodeChange", Episode::class.java).invoke(viewModel, episode)
        return true
    }

    val isOwnTitle get() = RoomTitles.isOwn(metadata())

    // The app sets the address as the id. Its own server number can point into an older list.
    val playingUrl get() = player.currentMediaItem?.mediaId

    /** What is playing, as others can play it. Downloads have no address to share. */
    suspend fun link(): HostLink? {
        val url = playingUrl?.takeIf { it.startsWith("http") } ?: return null
        val servers = (viewModel.get("getServers") as StateFlow<*>).value!!.get("getData") as List<*>
        val server = servers.firstOrNull { it!!.get("getUrl") == url } ?: return null

        @Suppress("UNCHECKED_CAST")
        val headers = server.get("getHeaders") as Map<String, String>?
        return HostLink(url, headers.orEmpty(), subtitles())
    }

    /** Drops the link that is playing and has the app look for another, at the same position. */
    suspend fun reloadLink() {
        val url = playingUrl ?: return
        val provider = currentProvider()
        links().callSuspend("deleteLink", url, userId())
        viewModel.javaClass.getMethod("onProviderChange", String::class.java).invoke(viewModel, provider)
    }

    private suspend fun subtitles(): List<PartySubtitle> {
        val episode = uiState().get("getCurrentEpisode") as Episode?
        val cached =
            links().callSuspend("getLinksByProvider", userId(), currentProvider(), metadata()!!.id, episode?.number, episode?.season)
                ?: return emptyList()
        return (cached.get("getSubtitles") as List<*>)
            .map { PartySubtitle(label = it!!.get("getLabel") as String, url = it.get("getUrl") as String) }
            .shareable()
    }

    private fun links() = viewModel.read("mediaLinksRepository")!!

    private suspend fun userId() =
        (viewModel.read("userSessionDataStore")!!.get("getCurrentUserId") as Flow<*>).filterNotNull().first() as String

    private fun currentProvider() = uiState().get("getCurrentProvider") as String

    private fun metadata() = (viewModel.get("getMedia") as StateFlow<*>).value as MediaMetadata?

    private fun uiState(): Any = (viewModel.get("getUiState") as StateFlow<*>).value!!
}

internal class HostLink(val url: String, val headers: Map<String, String>, val subtitles: List<PartySubtitle>)

// The relay refuses messages over 32 KB.
internal fun List<PartySubtitle>.shareable(): List<PartySubtitle> {
    var size = 0
    return filter { it.url.startsWith("http") }.takeWhile {
        size += it.url.length + it.label.length + 24
        size <= MAX_SUBTITLES_SIZE
    }
}

// Some MKV files have no seek index. Seeking in those would restart the video.
internal fun Player.canSeek() =
    playbackState != Player.STATE_IDLE &&
        isCurrentMediaItemSeekable &&
        isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
