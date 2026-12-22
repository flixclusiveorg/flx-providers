package com.flixclusive.provider.app.skipit.segment

import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isNull

private const val DURATION = 1_420_000L

class SegmentMatchingTest {
    private fun fit(
        type: SegmentType,
        start: Long?,
        end: Long?,
        sourceDuration: Long? = null,
        duration: Long = DURATION,
    ) = fitSegments(listOf(RawSegment(type, start, end, sourceDuration)), duration)

    @Test
    fun `keeps a segment inside the video`() {
        expectThat(fit(SegmentType.INTRO, 5_000, 95_000))
            .containsExactly(Segment(SegmentType.INTRO, 5_000, 95_000))
    }

    @Test
    fun `drops everything while the duration is unknown`() {
        expectThat(fit(SegmentType.INTRO, 5_000, 95_000, duration = 0)).isEmpty()
        expectThat(fit(SegmentType.INTRO, 5_000, 95_000, duration = Long.MIN_VALUE + 1)).isEmpty()
    }

    @Test
    fun `drops negative, empty and reversed segments`() {
        expectThat(fit(SegmentType.INTRO, -1, 95_000)).isEmpty()
        expectThat(fit(SegmentType.INTRO, 95_000, 95_000)).isEmpty()
        expectThat(fit(SegmentType.INTRO, 95_000, 5_000)).isEmpty()
    }

    @Test
    fun `clamps a small overrun and drops a large one`() {
        expectThat(fit(SegmentType.CREDITS, 1_300_000, DURATION + 2_000))
            .containsExactly(Segment(SegmentType.CREDITS, 1_300_000, DURATION))
        expectThat(fit(SegmentType.CREDITS, 1_300_000, DURATION + 2_001)).isEmpty()
    }

    @Test
    fun `drops a segment that starts in the overrun`() {
        expectThat(fit(SegmentType.CREDITS, DURATION, DURATION + 1_000)).isEmpty()
    }

    @Test
    fun `treats a missing start as the beginning`() {
        expectThat(fit(SegmentType.INTRO, null, 23_000))
            .containsExactly(Segment(SegmentType.INTRO, 0, 23_000))
    }

    @Test
    fun `treats a missing end as the end of the video for credits only`() {
        expectThat(fit(SegmentType.CREDITS, 1_300_000, null))
            .containsExactly(Segment(SegmentType.CREDITS, 1_300_000, DURATION))
        expectThat(fit(SegmentType.INTRO, 5_000, null)).isEmpty()
        expectThat(fit(SegmentType.RECAP, 5_000, null)).isEmpty()
    }

    @Test
    fun `drops credits without a start`() {
        expectThat(fit(SegmentType.CREDITS, null, null)).isEmpty()
        expectThat(fit(SegmentType.CREDITS, null, DURATION)).isEmpty()
    }

    @Test
    fun `treats zero to zero as no segment`() {
        expectThat(fit(SegmentType.INTRO, 0, 0)).isEmpty()
        expectThat(fit(SegmentType.INTRO, null, 0)).isEmpty()
    }

    @Test
    fun `drops segments timed for another cut`() {
        expectThat(fit(SegmentType.INTRO, 5_000, 95_000, sourceDuration = DURATION + 10_000))
            .containsExactly(Segment(SegmentType.INTRO, 5_000, 95_000))
        expectThat(fit(SegmentType.INTRO, 5_000, 95_000, sourceDuration = DURATION - 10_001)).isEmpty()
        expectThat(fit(SegmentType.INTRO, 5_000, 95_000, sourceDuration = DURATION + 10_001)).isEmpty()
    }

    @Test
    fun `ignores a source duration of zero`() {
        expectThat(fit(SegmentType.INTRO, 5_000, 95_000, sourceDuration = 0))
            .containsExactly(Segment(SegmentType.INTRO, 5_000, 95_000))
    }

    @Test
    fun `sorts by start`() {
        val raw =
            listOf(
                RawSegment(SegmentType.CREDITS, 1_300_000, null),
                RawSegment(SegmentType.RECAP, 0, 30_000),
                RawSegment(SegmentType.INTRO, 30_000, 120_000),
            )

        expectThat(fitSegments(raw, DURATION).map { it.type })
            .containsExactly(SegmentType.RECAP, SegmentType.INTRO, SegmentType.CREDITS)
    }

    @Test
    fun `finds the segment at a position`() {
        val segments = listOf(Segment(SegmentType.INTRO, 30_000, 120_000))

        expectThat(segments.at(29_999)).isNull()
        expectThat(segments.at(30_000)).isEqualTo(segments[0])
        expectThat(segments.at(118_999)).isEqualTo(segments[0])
        expectThat(segments.at(119_000)).isNull()
        expectThat(segments.at(120_000)).isNull()
    }
}
