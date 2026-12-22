package com.flixclusive.provider.app.skipit.submit

import com.flixclusive.provider.app.skipit.segment.SegmentType
import com.flixclusive.provider.app.skipit.source.ANISKIP_URL
import com.flixclusive.provider.app.skipit.source.Http
import com.flixclusive.provider.app.skipit.source.MalIdResolver
import com.flixclusive.provider.app.skipit.source.PlaybackItem
import com.flixclusive.provider.app.skipit.source.urlOf
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// AniSkip publishes no limits, so TheIntroDB's are used.
private val MAX_SECONDS = mapOf(SegmentType.INTRO to 300, SegmentType.RECAP to 1200, SegmentType.CREDITS to 1800)

internal class AniSkipSubmitter(
    private val http: Http,
    private val malIds: MalIdResolver,
    private val submitterId: suspend () -> String,
    private val baseUrl: String = ANISKIP_URL,
) : SegmentSubmitter {
    override val name = "AniSkip"

    // It takes submissions without an account and offers no way to delete them.
    override val isOnByDefault = false

    override suspend fun canSubmit(item: PlaybackItem) = !item.isMovie && malIds.resolve(item) != null

    override fun problemWith(item: PlaybackItem, marked: MarkedSegment) = lengthProblem(marked, MAX_SECONDS)

    override suspend fun submit(item: PlaybackItem, marked: MarkedSegment): SubmitResult {
        val malId = malIds.resolve(item) ?: error("no MyAnimeList match")
        val body =
            buildJsonObject {
                put(
                    "skipType",
                    when (marked.type) {
                        SegmentType.INTRO -> "op"
                        SegmentType.RECAP -> "recap"
                        SegmentType.CREDITS -> "ed"
                    },
                )
                put("providerName", item.providerId.take(64))
                put("startTime", marked.startMs / 1000.0)
                put("endTime", marked.endMs / 1000.0)
                put("episodeLength", item.durationMs / 1000.0)
                put("submitterId", submitterId())
            }

        return http.post(baseUrl.urlOf("v2/skip-times/$malId/${item.episode}"), body).toResult("sent")
    }
}
