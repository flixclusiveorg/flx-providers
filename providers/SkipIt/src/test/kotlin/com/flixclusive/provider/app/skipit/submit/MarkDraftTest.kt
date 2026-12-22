package com.flixclusive.provider.app.skipit.submit

import com.flixclusive.provider.app.skipit.segment.SegmentType
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import strikt.assertions.isNull

class MarkDraftTest {
    private val duration = 600_000L

    @Test
    fun `needs both ends in order and inside the video`() {
        expectThat(MarkDraft(startMs = 5_000).toMarked(duration)).isNull()
        expectThat(MarkDraft(startMs = 9_000, endMs = 5_000).toMarked(duration)).isNull()
        expectThat(MarkDraft(startMs = 9_000, endMs = duration + 1).toMarked(duration)).isNull()
        expectThat(MarkDraft(startMs = 5_000, endMs = 9_000).toMarked(duration))
            .isEqualTo(MarkedSegment(SegmentType.INTRO, 5_000, 9_000))
    }

    @Test
    fun `credits can end with the video, other types cannot`() {
        val credits = MarkDraft(SegmentType.CREDITS, startMs = 500_000, endsWithVideo = true)

        expectThat(credits.toMarked(duration))
            .isEqualTo(MarkedSegment(SegmentType.CREDITS, 500_000, duration, endsWithVideo = true))
        expectThat(credits.withType(SegmentType.RECAP).endsWithVideo).isFalse()
    }

    @Test
    fun `formats times`() {
        expectThat(formatTime(null)).isEqualTo("--:--")
        expectThat(formatTime(62_900)).isEqualTo("1:02")
        expectThat(formatTime(3_725_000)).isEqualTo("1:02:05")
    }
}
