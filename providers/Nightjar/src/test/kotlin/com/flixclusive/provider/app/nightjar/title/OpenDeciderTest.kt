package com.flixclusive.provider.app.nightjar.title

import com.flixclusive.provider.app.nightjar.episode
import com.flixclusive.provider.app.nightjar.movie
import com.flixclusive.provider.app.nightjar.room
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isFalse
import strikt.assertions.isTrue

class OpenDeciderTest {
    private val decider = OpenDecider()

    @Test
    fun `opens a title once, whatever the episode`() {
        expectThat(decider.shouldOpen(room(), isPlayerOpen = false, wasInStep = false)).isTrue()
        expectThat(decider.shouldOpen(room(), isPlayerOpen = false, wasInStep = false)).isFalse()
        expectThat(decider.shouldOpen(room(media = episode(2)), isPlayerOpen = false, wasInStep = false)).isFalse()
    }

    @Test
    fun `follows to a new title only when in step with the last`() {
        decider.shouldOpen(room(), isPlayerOpen = false, wasInStep = false)
        expectThat(decider.shouldOpen(room(media = movie("Dune")), isPlayerOpen = true, wasInStep = true)).isTrue()
        expectThat(decider.shouldOpen(room(media = movie("Heat")), isPlayerOpen = true, wasInStep = false)).isFalse()
    }

    @Test
    fun `never moves the host, or opens an empty room`() {
        expectThat(decider.shouldOpen(room(media = null), isPlayerOpen = false, wasInStep = false)).isFalse()
        expectThat(decider.shouldOpen(room(isHost = true), isPlayerOpen = false, wasInStep = false)).isFalse()
    }
}
