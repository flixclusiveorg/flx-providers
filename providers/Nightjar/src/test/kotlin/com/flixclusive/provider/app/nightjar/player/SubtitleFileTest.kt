package com.flixclusive.provider.app.nightjar.player

import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class SubtitleFileTest {
    @Test
    fun `a subtitle site sees where the stream is from, but not its account`() {
        val headers = mapOf("Referer" to "https://a.b/", "user-agent" to "App", "Authorization" to "secret", "Cookie" to "secret")
        expectThat(headers.forSubtitles()).isEqualTo(mapOf("Referer" to "https://a.b/", "user-agent" to "App"))
    }
}
