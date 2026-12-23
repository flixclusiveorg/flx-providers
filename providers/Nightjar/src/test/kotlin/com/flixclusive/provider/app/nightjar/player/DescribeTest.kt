package com.flixclusive.provider.app.nightjar.player

import com.flixclusive.provider.app.nightjar.room
import com.flixclusive.provider.app.nightjar.room.Notice
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class DescribeTest {
    @Test
    fun `names who did what`() {
        val room = room(positionMs = 3_725_000)
        expectThat(Notice("seeked", "ana", "Ana").describe(room)).isEqualTo("Ana jumped to 1:02:05")
        expectThat(Notice("media", "ana", "Ana").describe(room)).isEqualTo("Ana put on Dark S1E1")
        expectThat(Notice("host", "me", "Me").describe(room)).isEqualTo("You are the host now")
    }

    @Test
    fun `formats short and long times`() {
        expectThat(listOf(0L, 65_000L, 600_000L, 3_600_000L).map(::clock)).isEqualTo(listOf("0:00", "1:05", "10:00", "1:00:00"))
    }
}
