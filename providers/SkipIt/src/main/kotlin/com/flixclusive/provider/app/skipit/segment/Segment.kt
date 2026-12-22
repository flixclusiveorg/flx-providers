package com.flixclusive.provider.app.skipit.segment

import kotlin.math.abs

internal enum class SegmentType(val label: String) {
    INTRO("Intro"),
    RECAP("Recap"),
    CREDITS("Credits"),
}

internal data class RawSegment(
    val type: SegmentType,
    val startMs: Long?,
    val endMs: Long?,
    val sourceDurationMs: Long? = null,
)

internal data class Segment(
    val type: SegmentType,
    val startMs: Long,
    val endMs: Long,
)

private const val MAX_OVERRUN_MS = 2_000L
private const val MAX_CUT_DIFFERENCE_MS = 10_000L
private const val NOT_WORTH_SKIPPING_MS = 1_000L

internal fun fitSegments(raw: List<RawSegment>, durationMs: Long): List<Segment> {
    if (durationMs <= 0) return emptyList()
    return raw.mapNotNull { it.fit(durationMs) }.sortedBy { it.startMs }
}

private fun RawSegment.fit(durationMs: Long): Segment? {
    val isOtherCut =
        sourceDurationMs != null && sourceDurationMs > 0 && abs(sourceDurationMs - durationMs) > MAX_CUT_DIFFERENCE_MS
    if (isOtherCut) return null

    val isCredits = type == SegmentType.CREDITS
    val start = startMs ?: if (isCredits) return null else 0
    val end = endMs ?: if (isCredits) durationMs else return null
    if (start < 0 || end > durationMs + MAX_OVERRUN_MS) return null

    return Segment(type, start, minOf(end, durationMs)).takeIf { it.endMs > it.startMs }
}

internal fun List<Segment>.at(positionMs: Long): Segment? =
    firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - NOT_WORTH_SKIPPING_MS }
