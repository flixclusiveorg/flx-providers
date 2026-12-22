package com.flixclusive.provider.app.skipit.source

import com.flixclusive.core.util.network.json.fromJson
import com.flixclusive.provider.app.skipit.segment.RawSegment
import com.flixclusive.provider.app.skipit.segment.SegmentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

internal const val THEINTRODB_URL = "https://api.theintrodb.org/v4/"

@Serializable
private data class TheIntroDbResponse(
    @SerialName("group_duration_ms") val durationMs: Long? = null,
    val intro: List<TimeRange>? = null,
    val recap: List<TimeRange>? = null,
    val credits: List<TimeRange>? = null,
)

@Serializable
internal data class TimeRange(
    @SerialName("start_ms") val startMs: Long? = null,
    @SerialName("end_ms") val endMs: Long? = null,
)

// TVDB is the service's own numbering, so its ID is preferred.
internal fun PlaybackItem.theIntroDbId(): Pair<String, String>? =
    tvdbId?.let { "tvdb_id" to it } ?: tmdbId?.let { "tmdb_id" to it } ?: imdbId?.let { "imdb_id" to it }

internal class TheIntroDb(
    private val http: Http,
    private val baseUrl: String = THEINTRODB_URL,
) : SegmentSource {
    override suspend fun fetch(item: PlaybackItem): List<RawSegment> {
        val id = item.theIntroDbId() ?: return emptyList()
        val url =
            baseUrl.urlOf(
                "media",
                id,
                "season" to item.season,
                "episode" to item.episode,
                "duration_ms" to item.durationMs,
                "details" to true,
            )
        val response = http.get(url)?.let { fromJson<TheIntroDbResponse>(it) } ?: return emptyList()

        return listOf(
            SegmentType.INTRO to response.intro,
            SegmentType.RECAP to response.recap,
            SegmentType.CREDITS to response.credits,
        ).flatMap { (type, ranges) ->
            ranges.orEmpty().map { RawSegment(type, it.startMs, it.endMs, response.durationMs) }
        }
    }
}
