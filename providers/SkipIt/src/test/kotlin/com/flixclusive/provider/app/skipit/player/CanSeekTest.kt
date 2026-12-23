package com.flixclusive.provider.app.skipit.player

import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isFalse
import strikt.assertions.isTrue

class CanSeekTest {
    private fun player(state: Int = Player.STATE_READY, isSeekable: Boolean = true, hasCommand: Boolean = true) =
        mockk<Player> {
            every { playbackState } returns state
            every { isCurrentMediaItemSeekable } returns isSeekable
            every { isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) } returns hasCommand
        }

    @Test
    fun `seeks only a seekable video that is ready or buffering`() {
        expectThat(player().canSeek()).isTrue()
        expectThat(player(isSeekable = false).canSeek()).isFalse()
        expectThat(player(hasCommand = false).canSeek()).isFalse()
        expectThat(player(state = Player.STATE_BUFFERING).canSeek()).isTrue()
        expectThat(player(state = Player.STATE_IDLE).canSeek()).isFalse()
    }
}
