package com.flixclusive.provider.app.skipit.submit

import com.flixclusive.provider.app.skipit.segment.Segment
import com.flixclusive.provider.app.skipit.segment.SegmentType
import com.flixclusive.provider.app.skipit.source.PlaybackItem
import com.flixclusive.provider.app.skipit.source.Reply

internal data class MarkedSegment(
    val type: SegmentType,
    val startMs: Long,
    val endMs: Long,
    val endsWithVideo: Boolean = false,
) {
    fun toSegment() = Segment(type, startMs, endMs)
}

internal data class SubmitResult(val isSent: Boolean, val message: String)

internal interface SegmentSubmitter {
    val name: String
    val isOnByDefault: Boolean get() = true

    suspend fun canSubmit(item: PlaybackItem): Boolean

    fun problemWith(item: PlaybackItem, marked: MarkedSegment): String?

    // Throws when no answer arrived.
    suspend fun submit(item: PlaybackItem, marked: MarkedSegment): SubmitResult
}

internal fun lengthProblem(marked: MarkedSegment, maxSeconds: Map<SegmentType, Int>): String? {
    val length = marked.endMs - marked.startMs
    val max = maxSeconds.getValue(marked.type)
    return when {
        length < 5_000 -> "must last at least 5 seconds"
        length > max * 1000L -> "${marked.type.label.lowercase()} can last at most ${max / 60} minutes"
        else -> null
    }
}

internal fun Reply.toResult(success: String): SubmitResult =
    SubmitResult(
        isSent = isSuccessful,
        message =
            when {
                isSuccessful -> success
                code == 401 || code == 403 -> "API key was not accepted"
                code == 409 -> "already submitted"
                code == 429 -> "too many submissions, try again later"
                else -> "not accepted (HTTP $code)"
            },
    )
