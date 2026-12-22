package com.flixclusive.provider.app.skipit.submit

import com.flixclusive.provider.app.skipit.segment.SegmentType

internal data class MarkDraft(
    val type: SegmentType = SegmentType.INTRO,
    val startMs: Long? = null,
    val endMs: Long? = null,
    val endsWithVideo: Boolean = false,
) {
    fun withType(type: SegmentType) =
        copy(type = type, endsWithVideo = endsWithVideo && type == SegmentType.CREDITS)

    fun toMarked(durationMs: Long): MarkedSegment? {
        val start = startMs ?: return null
        val end = (if (endsWithVideo) durationMs else endMs) ?: return null
        return MarkedSegment(type, start, end, endsWithVideo).takeIf { start >= 0 && end > start && end <= durationMs }
    }
}

internal fun formatTime(ms: Long?): String {
    if (ms == null) return "--:--"
    val seconds = ms / 1000
    val (h, m, s) = Triple(seconds / 3600, seconds / 60 % 60, seconds % 60)
    fun Long.padded() = toString().padStart(2, '0')
    return if (h > 0) "$h:${m.padded()}:${s.padded()}" else "$m:${s.padded()}"
}
