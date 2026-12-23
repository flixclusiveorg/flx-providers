package com.flixclusive.provider.app.nightjar.player

import com.flixclusive.provider.app.nightjar.room.PartySubtitle
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.hasSize
import strikt.assertions.isEqualTo

class ShareableTest {
    @Test
    fun `shares online subtitles, up to what the relay accepts`() {
        val online = PartySubtitle("English", "https://a.b/en.vtt")
        expectThat(listOf(PartySubtitle("Local", "file:///x"), online).shareable()).isEqualTo(listOf(online))

        val long = PartySubtitle("English", "https://a.b/".padEnd(1_969, 'x'))
        expectThat(List(50) { long }.shareable()).hasSize(10)
    }
}
