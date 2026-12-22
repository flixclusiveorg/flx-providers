package com.flixclusive.provider.app.skipit.source

import com.flixclusive.core.util.network.json.fromJson
import com.flixclusive.provider.app.skipit.segment.RawSegment
import com.flixclusive.provider.app.skipit.segment.SegmentType
import kotlinx.serialization.Serializable

internal const val ANISKIP_URL = "https://api.aniskip.com/"

@Serializable
private data class AniSkipResponse(val results: List<AniSkipResult> = emptyList())

@Serializable
private data class AniSkipResult(
    val interval: AniSkipInterval,
    val skipType: String,
    val episodeLength: Double? = null,
)

@Serializable
private data class AniSkipInterval(val startTime: Double, val endTime: Double)

internal class AniSkip(
    private val http: Http,
    private val malIds: MalIdResolver,
    private val baseUrl: String = ANISKIP_URL,
) : SegmentSource {
    override suspend fun fetch(item: PlaybackItem): List<RawSegment> {
        val episode = item.episode ?: return emptyList()
        val malId = malIds.resolve(item) ?: return emptyList()
        val url =
            baseUrl.urlOf(
                "v2/skip-times/$malId/$episode",
                "types" to "op",
                "types" to "ed",
                "types" to "recap",
                "episodeLength" to item.durationMs / 1000.0,
            )

        return http.get(url)?.let { fromJson<AniSkipResponse>(it) }?.results.orEmpty().mapNotNull {
            RawSegment(
                type = typeOf(it.skipType) ?: return@mapNotNull null,
                startMs = it.interval.startTime.toMs(),
                endMs = it.interval.endTime.toMs(),
                sourceDurationMs = it.episodeLength?.toMs(),
            )
        }
    }

    // Story plays under mixed-op and mixed-ed, so they are left out.
    private fun typeOf(skipType: String) =
        when (skipType) {
            "op" -> SegmentType.INTRO
            "ed" -> SegmentType.CREDITS
            "recap" -> SegmentType.RECAP
            else -> null
        }
}

private fun Double.toMs() = (this * 1000).toLong()
