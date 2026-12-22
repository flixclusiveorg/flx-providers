package com.flixclusive.provider.app.skipit.submit

import com.flixclusive.provider.app.skipit.segment.SegmentType
import com.flixclusive.provider.app.skipit.source.Http
import com.flixclusive.provider.app.skipit.source.PlaybackItem
import com.flixclusive.provider.app.skipit.source.THEINTRODB_URL
import com.flixclusive.provider.app.skipit.source.theIntroDbId
import com.flixclusive.provider.app.skipit.source.urlOf
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val MAX_SECONDS = mapOf(SegmentType.INTRO to 300, SegmentType.RECAP to 1200, SegmentType.CREDITS to 1800)
private val KNOWN_DURATIONS = 300_000L..21_600_000L

internal class TheIntroDbSubmitter(
    private val http: Http,
    private val apiKey: suspend () -> String?,
    private val baseUrl: String = THEINTRODB_URL,
) : SegmentSubmitter {
    override val name = "TheIntroDB"

    override suspend fun canSubmit(item: PlaybackItem) = item.theIntroDbId() != null && !apiKey().isNullOrBlank()

    override fun problemWith(item: PlaybackItem, marked: MarkedSegment) = lengthProblem(marked, MAX_SECONDS)

    override suspend fun submit(item: PlaybackItem, marked: MarkedSegment): SubmitResult {
        val (idName, id) = item.theIntroDbId() ?: error("no supported ID")
        val body =
            buildJsonObject {
                if (idName == "imdb_id") put(idName, id) else put(idName, id.toLong())
                put("type", if (item.isMovie) "movie" else "tv")
                if (!item.isMovie) {
                    put("season", item.season.toString())
                    put("episode", item.episode.toString())
                }
                put("segment", marked.type.name.lowercase())
                put("start_ms", marked.startMs)
                put("end_ms", marked.endMs.takeUnless { marked.endsWithVideo })
                put("video_duration_ms", item.durationMs.takeIf { it in KNOWN_DURATIONS } ?: 0)
            }

        return http
            .post(baseUrl.urlOf("submit"), body, mapOf("Authorization" to "Bearer ${apiKey()}"))
            .toResult("sent, awaiting review")
    }
}
