package com.flixclusive.provider.app.skipit.segment

import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class SkipDeciderTest {
    private val intro = Segment(SegmentType.INTRO, 0, 90_000)
    private val credits = Segment(SegmentType.CREDITS, 1_300_000, 1_420_000)
    private val segments = listOf(intro, credits)

    @Test
    fun `offers a button`() {
        val decider = SkipDecider { SkipMode.BUTTON }

        expectThat(decider.decide(segments, 10_000)).isEqualTo(SkipDecision.Offer(intro))
        expectThat(decider.decide(segments, 200_000)).isEqualTo(SkipDecision.None)
    }

    @Test
    fun `follows the mode of each type`() {
        val decider = SkipDecider { if (it == SegmentType.INTRO) SkipMode.OFF else SkipMode.AUTO }

        expectThat(decider.decide(segments, 10_000)).isEqualTo(SkipDecision.None)
        expectThat(decider.decide(segments, 1_300_000)).isEqualTo(SkipDecision.Skip(credits))
    }

    @Test
    fun `skips automatically once, then only offers`() {
        val decider = SkipDecider { SkipMode.AUTO }

        expectThat(decider.decide(segments, 0)).isEqualTo(SkipDecision.Skip(intro))
        decider.markSkipped(intro)
        expectThat(decider.decide(segments, 5_000)).isEqualTo(SkipDecision.Offer(intro))
        expectThat(decider.decide(segments, 1_300_000)).isEqualTo(SkipDecision.Skip(credits))
    }

    @Test
    fun `keeps wanting to skip until the skip happened`() {
        val decider = SkipDecider { SkipMode.AUTO }

        repeat(2) { expectThat(decider.decide(segments, 0)).isEqualTo(SkipDecision.Skip(intro)) }
    }

    @Test
    fun `an off segment does not hide an overlapping one`() {
        val recap = Segment(SegmentType.RECAP, 0, 60_000)
        val decider = SkipDecider { if (it == SegmentType.RECAP) SkipMode.OFF else SkipMode.BUTTON }

        expectThat(decider.decide(listOf(recap, intro), 10_000)).isEqualTo(SkipDecision.Offer(intro))
    }
}
