package com.flixclusive.provider.app.skipit.submit

import com.flixclusive.provider.app.skipit.segment.SegmentType
import com.flixclusive.provider.app.skipit.source.Http
import com.flixclusive.provider.app.skipit.source.INTRODB_URL
import com.flixclusive.provider.app.skipit.source.PlaybackItem
import com.flixclusive.provider.app.skipit.source.urlOf
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Only the recap limit is published. The others follow TheIntroDB's.
private val MAX_SECONDS = mapOf(SegmentType.INTRO to 300, SegmentType.RECAP to 480, SegmentType.CREDITS to 1800)

internal class IntroDbSubmitter(
    private val http: Http,
    private val apiKey: suspend () -> String?,
    private val baseUrl: String = INTRODB_URL,
) : SegmentSubmitter {
    override val name = "IntroDB"

    override suspend fun canSubmit(item: PlaybackItem) =
        item.imdbId != null &&
            (item.isMovie || (item.season ?: 0) > 0 && (item.episode ?: 0) > 0) &&
            !apiKey().isNullOrBlank()

    override fun problemWith(item: PlaybackItem, marked: MarkedSegment) =
        if (item.isMovie && marked.type != SegmentType.CREDITS) {
            "only takes credits for movies"
        } else {
            lengthProblem(marked, MAX_SECONDS)
        }

    override suspend fun submit(item: PlaybackItem, marked: MarkedSegment): SubmitResult {
        val body =
            buildJsonObject {
                put("imdb_id", item.imdbId)
                if (item.isMovie) {
                    put("is_movie", true)
                } else {
                    put("season", item.season)
                    put("episode", item.episode)
                }
                put("segment_type", if (marked.type == SegmentType.CREDITS) "outro" else marked.type.name.lowercase())
                put("start_sec", marked.startMs / 1000.0)
                put("end_sec", marked.endMs / 1000.0)
                item.tmdbId?.toLongOrNull()?.let { put("tmdb_id", it) }
                item.tvdbId?.toLongOrNull()?.let { put("tvdb_id", it) }
            }

        return http
            .post(baseUrl.urlOf("submit"), body, mapOf("X-API-Key" to apiKey().orEmpty()))
            .toResult("sent, awaiting review")
    }
}
