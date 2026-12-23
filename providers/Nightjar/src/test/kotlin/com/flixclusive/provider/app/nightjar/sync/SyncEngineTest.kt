package com.flixclusive.provider.app.nightjar.sync

import com.flixclusive.provider.app.nightjar.room
import com.flixclusive.provider.app.nightjar.room.ClientMessage.Control
import com.flixclusive.provider.app.nightjar.room.ClientMessage.Presence
import com.flixclusive.provider.app.nightjar.sync.PlayerAction.Seek
import com.flixclusive.provider.app.nightjar.sync.PlayerAction.SetPlaying
import com.flixclusive.provider.app.nightjar.sync.PlayerAction.SetSpeed
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isNull

class SyncEngineTest {
    private val engine = SyncEngine()

    private fun local(
        positionMs: Long = 100_000,
        isPlaying: Boolean = true,
        speed: Float = 1f,
        isReady: Boolean = true,
        canSeek: Boolean = true,
        durationMs: Long = 3_000_000,
    ) = Playback(isPlaying, positionMs, durationMs, speed, isReady, canSeek)

    @Test
    fun `publishes what the user changed`() {
        expectThat(engine.toPublish(LocalChange.PLAY_PAUSE, local(isPlaying = false), room(), 0))
            .isEqualTo(Control(playing = false, positionMs = 100_000))
        expectThat(engine.toPublish(LocalChange.PLAY_PAUSE, local(), room(isPlaying = false), 0))
            .isEqualTo(Control(playing = true))
        expectThat(engine.toPublish(LocalChange.SEEK, local(500_000), room(), 0)).isEqualTo(Control(positionMs = 500_000))
        expectThat(engine.toPublish(LocalChange.SPEED, local(speed = 1.5f), room(), 0)).isEqualTo(Control(speed = 1.5f))
    }

    @Test
    fun `never echoes a change that came from the room`() {
        val room = room(positionMs = 700_000, isPlaying = false, speed = 2f)
        val applied = local(700_000, isPlaying = false, speed = 2f)
        LocalChange.entries.forEach { expectThat(engine.toPublish(it, applied, room, 0)).isNull() }
    }

    @Test
    fun `the clock starts once someone's video does`() {
        val loading = room(isWatched = false)
        expectThat(loading.positionAt(30_000)).isEqualTo(100_000)
        expectThat(engine.reconcile(local(), loading, 30_000)).isEmpty()

        val started = loading.after(Presence(isWatching = true, isBuffering = false), 30_000)
        expectThat(started.positionAt(31_000)).isEqualTo(101_000)
    }

    @Test
    fun `my own stall holds the clock, not my player`() {
        val waiting = room(waiting = listOf("me"))
        expectThat(waiting.positionAt(5_000)).isEqualTo(100_000)
        expectThat(engine.reconcile(local(isReady = false), waiting, 5_000)).isEmpty()
        expectThat(engine.toPublish(LocalChange.PLAY_PAUSE, local(isPlaying = false, isReady = false), waiting, 5_000))
            .isEqualTo(Control(playing = false, positionMs = 100_000))
    }

    @Test
    fun `waiting for someone is not a pause, and cannot be skipped`() {
        val waiting = room(waiting = listOf("ana"))
        expectThat(engine.toPublish(LocalChange.PLAY_PAUSE, local(isPlaying = false), waiting, 0)).isNull()
        expectThat(engine.toPublish(LocalChange.PLAY_PAUSE, local(isPlaying = true), waiting, 0)).isNull()
        expectThat(engine.reconcile(local(), waiting, 0)).containsExactly(SetPlaying(false))
        expectThat(waiting.waitingNames).containsExactly("Ana")
    }

    @Test
    fun `leaves a player in sync alone`() {
        expectThat(engine.reconcile(local(108_500), room(), 10_000)).isEmpty()
        expectThat(engine.reconcile(local(120_000, speed = 2f), room(speed = 2f), 10_000)).isEmpty()
    }

    @Test
    fun `brings a player back to the room`() {
        expectThat(engine.reconcile(local(0, isPlaying = false), room(speed = 1.5f), 10_000))
            .containsExactly(SetSpeed(1.5f), SetPlaying(true), Seek(115_000))
    }

    @Test
    fun `spaces out corrections unless the room moved`() {
        expectThat(engine.reconcile(local(0), room(), 0)).containsExactly(Seek(100_000))
        expectThat(engine.reconcile(local(0), room(), 4_000)).isEmpty()
        engine.allowCorrection()
        expectThat(engine.reconcile(local(0), room(), 4_000)).containsExactly(Seek(104_000))
        expectThat(engine.reconcile(local(0), room(), 9_000)).containsExactly(Seek(109_000))
    }

    @Test
    fun `does not seek a player that cannot`() {
        expectThat(engine.reconcile(local(0, isReady = false), room(), 0)).isEmpty()
        expectThat(engine.reconcile(local(0, canSeek = false), room(), 0)).isEmpty()
        expectThat(engine.reconcile(local(0, durationMs = 90_000), room(), 0)).isEmpty()
    }
}
