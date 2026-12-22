package com.flixclusive.provider.app.skipit.source

import com.flixclusive.provider.app.skipit.segment.RawSegment

internal interface SegmentSource {
    // Empty means the source has no data. Failures throw.
    suspend fun fetch(item: PlaybackItem): List<RawSegment>
}
