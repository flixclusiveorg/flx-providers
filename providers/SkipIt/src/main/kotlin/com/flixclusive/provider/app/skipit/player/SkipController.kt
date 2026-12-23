package com.flixclusive.provider.app.skipit.player

import android.app.Activity
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.media3.common.Player
import com.flixclusive.core.util.log.infoLog
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.provider.app.skipit.segment.Segment
import com.flixclusive.provider.app.skipit.segment.SegmentType
import com.flixclusive.provider.app.skipit.segment.SkipDecider
import com.flixclusive.provider.app.skipit.segment.SkipDecision
import com.flixclusive.provider.app.skipit.segment.SkipMode
import com.flixclusive.provider.app.skipit.settings.PrefsKey
import com.flixclusive.provider.app.skipit.settings.skipMode
import com.flixclusive.provider.app.skipit.source.PlaybackItem
import com.flixclusive.provider.app.skipit.source.SegmentRepository
import com.flixclusive.provider.app.skipit.source.toPlaybackItem
import com.flixclusive.provider.app.skipit.submit.MarkedSegment
import com.flixclusive.provider.app.skipit.submit.SegmentSubmitter
import com.flixclusive.provider.app.skipit.submit.SubmitResult
import com.flixclusive.provider.extensions.getBool
import com.flixclusive.provider.tracker.ScrobbleAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val TICK_MS = 500L
private const val DURATION_TOLERANCE_MS = 1_000L
private const val PREVIEW_LEAD_MS = 3_000L

internal class SkipController(
    private val settings: DataStore<Preferences>,
    private val repository: SegmentRepository,
    private val submitters: List<SegmentSubmitter>,
) {
    private val scope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> warnLog("[SkipIt] Stopped: $e") },
        )
    private var starting: Job? = null
    private var watching: Job? = null
    private var current: PlaybackItem? = null

    fun onScrobble(action: ScrobbleAction, media: MediaMetadata, episode: Episode?, durationMs: Long?) {
        if (action != ScrobbleAction.START) return
        scope.launch {
            starting?.cancel()
            starting = scope.launch { start(media, episode, durationMs) }
        }
    }

    fun close() = scope.cancel()

    private suspend fun start(media: MediaMetadata, episode: Episode?, reportedMs: Long?) {
        val liveMs = awaitDuration() ?: return
        if (reportedMs != null && abs(reportedMs - liveMs) > DURATION_TOLERANCE_MS) return

        val item = media.toPlaybackItem(episode, liveMs)
        if (watching?.isActive == true && item == current) return

        watching?.cancelAndJoin()
        current = item
        watching = scope.launch { watch(item) }
    }

    private suspend fun awaitDuration(): Long? {
        repeat(20) {
            val player = HostPlayerLocator.locate(isExpected = true)?.player ?: return null
            if (player.duration > 0) return player.duration
            delay(TICK_MS)
        }
        return null
    }

    private suspend fun watch(item: PlaybackItem) {
        val modes = SegmentType.entries.associateWith { settings.skipMode(it) }
        val canMark = settings.getBool(PrefsKey.CAN_MARK, true)
        val decider = SkipDecider(modes::getValue)
        var overlay: PlayerOverlay? = null

        try {
            coroutineScope {
                val loading =
                    launch {
                        if (modes.values.all { it == SkipMode.OFF }) return@launch
                        repository.load(item)
                        infoLog("[SkipIt] '${item.title}' S${item.season}E${item.episode}: ${repository.known(item)}")
                    }

                while (true) {
                    val host = HostPlayerLocator.locate() ?: break
                    if (overlay?.activity !== host.activity) {
                        overlay?.remove()
                        overlay = createOverlay(host, item, decider)
                    }
                    update(overlay, host, item, decider, canMark)
                    delay(TICK_MS)
                }
                loading.cancel()
            }
        } finally {
            overlay?.remove()
        }
    }

    private fun update(
        overlay: PlayerOverlay,
        host: HostPlayer,
        item: PlaybackItem,
        decider: SkipDecider,
        canMark: Boolean,
    ) {
        val player = host.player
        val isCurrent = player.isShowing(item)
        overlay.setVisible(isCurrent && !host.activity.isInPictureInPicture())
        if (!isCurrent || overlay.isMarking) return

        val isPaused = !player.playWhenReady && player.playbackState == Player.STATE_READY
        overlay.offerMarking(canMark && isPaused)

        val decision =
            if (player.canSeek()) decider.decide(repository.known(item), player.currentPosition) else SkipDecision.None
        // While a server change buffers, the position can still be 0, so auto-skip waits.
        if (decision is SkipDecision.Skip && player.playbackState == Player.STATE_READY) {
            skip(player, decision.segment, decider)
        }
        overlay.offer((decision as? SkipDecision.Offer)?.segment)
    }

    private fun createOverlay(host: HostPlayer, item: PlaybackItem, decider: SkipDecider): PlayerOverlay {
        lateinit var overlay: PlayerOverlay

        fun player() = HostPlayerLocator.locate()?.player?.takeIf { it.isShowing(item) }

        val markActions =
            object : MarkActions {
                override val item = item

                override fun positionMs() = player()?.currentPosition

                override fun preview(atMs: Long) {
                    val player = player()?.takeIf { it.canSeek() } ?: return
                    player.seekTo((atMs - PREVIEW_LEAD_MS).coerceAtLeast(0))
                    player.play()
                }

                override fun findSubmitters(onFound: (List<SegmentSubmitter>) -> Unit) {
                    scope.launch { onFound(submitters.filter { it.tryCanSubmit(item) }) }
                }

                override fun submit(
                    marked: MarkedSegment,
                    to: List<SegmentSubmitter>,
                    onResult: (Map<SegmentSubmitter, SubmitResult>) -> Unit,
                ) {
                    // The marks belong to this episode only, so they are not sent once another one plays.
                    if (player() == null) return overlay.closeMarkSheet()

                    repository.addMarked(item, marked.toSegment())
                    decider.markSkipped(marked.toSegment())
                    scope.launch {
                        onResult(to.map { async { it to it.trySubmit(item, marked) } }.awaitAll().toMap())
                    }
                }

                override fun close() = overlay.closeMarkSheet()
            }

        overlay =
            PlayerOverlay(
                activity = host.activity,
                onSkip = { segment -> player()?.let { skip(it, segment, decider) } },
                markActions = markActions,
            )
        return overlay
    }

    private fun skip(player: Player, segment: Segment, decider: SkipDecider) {
        if (!player.canSeek()) return
        decider.markSkipped(segment)
        player.seekTo(segment.endMs)
    }
}

private fun Activity.isInPictureInPicture() =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode

private fun Player.isShowing(item: PlaybackItem) = abs(duration - item.durationMs) <= DURATION_TOLERANCE_MS

// Some MKV files have no seek index. Seeking in those would restart the video.
internal fun Player.canSeek() =
    (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING) &&
        isCurrentMediaItemSeekable &&
        isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)

private suspend fun SegmentSubmitter.tryCanSubmit(item: PlaybackItem): Boolean =
    try {
        canSubmit(item)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        warnLog("[SkipIt] $name not available: $e")
        false
    }

private suspend fun SegmentSubmitter.trySubmit(item: PlaybackItem, marked: MarkedSegment): SubmitResult =
    try {
        submit(item, marked)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        warnLog("[SkipIt] $name submission failed: ${e.javaClass.simpleName}")
        SubmitResult(isSent = false, "no answer, it may not have arrived")
    }
