package com.flixclusive.provider.app.nightjar.sync

import com.flixclusive.provider.app.nightjar.room.ClientMessage
import com.flixclusive.provider.app.nightjar.room.RoomState
import kotlin.math.abs

private const val SEEK_TOLERANCE_MS = 1_000L
private const val DRIFT_TOLERANCE_MS = 2_000L
private const val CORRECTION_GAP_MS = 5_000L

internal data class Playback(
    val isPlaying: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val speed: Float,
    val isReady: Boolean,
    val canSeek: Boolean,
)

internal enum class LocalChange { PLAY_PAUSE, SEEK, SPEED }

internal sealed interface PlayerAction {
    data class SetSpeed(val speed: Float) : PlayerAction

    data class SetPlaying(val isPlaying: Boolean) : PlayerAction

    data class Seek(val positionMs: Long) : PlayerAction
}

internal class SyncEngine {
    private var correctedAtMs: Long? = null

    // Compared with the room rather than timed, so applying a remote change never sends it back.
    fun toPublish(change: LocalChange, local: Playback, room: RoomState, nowMs: Long): ClientMessage.Control? =
        when (change) {
            LocalChange.PLAY_PAUSE ->
                ClientMessage
                    .Control(playing = local.isPlaying, positionMs = local.positionMs.takeIf { !local.isPlaying })
                    .takeIf { local.isPlaying != room.server.playing && local.isPlaying != room.shouldPlay }
            LocalChange.SEEK ->
                ClientMessage
                    .Control(positionMs = local.positionMs)
                    .takeIf { abs(local.positionMs - room.positionAt(nowMs)) > SEEK_TOLERANCE_MS }
            LocalChange.SPEED ->
                ClientMessage.Control(speed = local.speed).takeIf { local.speed != room.server.speed }
        }

    fun reconcile(local: Playback, room: RoomState, nowMs: Long): List<PlayerAction> =
        buildList {
            if (local.speed != room.server.speed) add(PlayerAction.SetSpeed(room.server.speed))
            if (local.isPlaying != room.shouldPlay) add(PlayerAction.SetPlaying(room.shouldPlay))

            val target = room.positionAt(nowMs)
            val tolerance = if (room.shouldPlay) DRIFT_TOLERANCE_MS else SEEK_TOLERANCE_MS
            val isOff = abs(local.positionMs - target) > tolerance
            val isDue = correctedAtMs.let { it == null || nowMs - it >= CORRECTION_GAP_MS }
            // A shorter cut has no such position, and seeking to its end would start the next episode.
            if (isOff && isDue && local.isReady && local.canSeek && target < local.durationMs) {
                correctedAtMs = nowMs
                add(PlayerAction.Seek(target))
            }
        }

    fun allowCorrection() {
        correctedAtMs = null
    }
}
