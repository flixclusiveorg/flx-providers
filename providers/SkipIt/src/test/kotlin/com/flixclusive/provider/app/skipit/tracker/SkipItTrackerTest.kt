package com.flixclusive.provider.app.skipit.tracker

import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isNull

class SkipItTrackerTest {
    @Test
    fun `derives the duration from the position`() {
        expectThat(durationOf(progressPercent = 50f, atMs = 300_000)).isEqualTo(600_000)
    }

    @Test
    fun `has no duration at the start or while preparing`() {
        expectThat(durationOf(progressPercent = 0f, atMs = 0)).isNull()
        expectThat(durationOf(progressPercent = 0f, atMs = null)).isNull()
        expectThat(durationOf(progressPercent = -4.9e-13f, atMs = 45_394)).isNull()
    }
}
