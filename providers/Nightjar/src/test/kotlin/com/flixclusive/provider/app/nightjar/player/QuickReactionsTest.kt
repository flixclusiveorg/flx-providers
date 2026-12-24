package com.flixclusive.provider.app.nightjar.player

import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class QuickReactionsTest {
    @Test
    fun `a reaction is added, removed, and never the fifth`() {
        val full = reactionPalette.take(MAX_REACTIONS)

        expectThat(listOf("🔥").toggled("👏")).isEqualTo(listOf("🔥", "👏"))
        expectThat(listOf("🔥", "👏").toggled("🔥")).isEqualTo(listOf("👏"))
        expectThat(full.toggled("🍿")).isEqualTo(full)
    }
}
