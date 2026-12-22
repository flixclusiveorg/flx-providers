package com.flixclusive.provider.app.skipit.source

import com.flixclusive.core.util.network.json.fromJson
import com.flixclusive.provider.app.skipit.segment.RawSegment
import com.flixclusive.provider.app.skipit.segment.SegmentType
import kotlinx.serialization.Serializable

internal const val INTRODB_URL = "https://api.introdb.app/"

@Serializable
private data class IntroDbResponse(
    val intro: TimeRange? = null,
    val recap: TimeRange? = null,
    val outro: TimeRange? = null,
)

internal class IntroDb(
    private val http: Http,
    private val baseUrl: String = INTRODB_URL,
) : SegmentSource {
    override suspend fun fetch(item: PlaybackItem): List<RawSegment> {
        val url =
            baseUrl.urlOf(
                "segments",
                "imdb_id" to (item.imdbId ?: return emptyList()),
                "is_movie" to true.takeIf { item.isMovie },
                "season" to item.season,
                "episode" to item.episode,
            )
        val response = http.get(url)?.let { fromJson<IntroDbResponse>(it) } ?: return emptyList()

        return listOfNotNull(
            response.intro?.let { RawSegment(SegmentType.INTRO, it.startMs, it.endMs) },
            response.recap?.let { RawSegment(SegmentType.RECAP, it.startMs, it.endMs) },
            response.outro?.let { RawSegment(SegmentType.CREDITS, it.startMs, it.endMs) },
        )
    }
}
