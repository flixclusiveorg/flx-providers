package com.flixclusive.provider.app.skipit.segment

internal enum class SkipMode(val label: String) {
    BUTTON("Button"),
    AUTO("Auto-skip"),
    OFF("Off"),
}

internal sealed interface SkipDecision {
    data object None : SkipDecision

    data class Offer(val segment: Segment) : SkipDecision

    data class Skip(val segment: Segment) : SkipDecision
}

internal class SkipDecider(private val modeOf: (SegmentType) -> SkipMode) {
    private val skipped = mutableSetOf<Segment>()

    fun decide(segments: List<Segment>, positionMs: Long): SkipDecision {
        val segment =
            segments.filter { modeOf(it.type) != SkipMode.OFF }.at(positionMs)
                ?: return SkipDecision.None

        return if (modeOf(segment.type) == SkipMode.AUTO && segment !in skipped) {
            SkipDecision.Skip(segment)
        } else {
            SkipDecision.Offer(segment)
        }
    }

    fun markSkipped(segment: Segment) {
        skipped += segment
    }
}
