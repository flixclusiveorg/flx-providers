package com.flixclusive.provider.app.skipit.source

import com.flixclusive.core.util.network.json.fromJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.concurrent.ConcurrentHashMap

@Serializable
internal data class AnimeIds(
    val myanimelist: Int? = null,
    val media: String? = null,
    @SerialName("themoviedb-season") val tmdbSeason: Int? = null,
)

internal class MalIdResolver(
    private val http: Http,
    private val baseUrl: String = "https://arm.haglund.dev/",
) {
    private val cache = ConcurrentHashMap<String, List<AnimeIds>>()

    suspend fun resolve(item: PlaybackItem): Int? {
        val season = item.season ?: return null

        // An AniList or Kitsu entry covers one season, so it cannot stand for a later one.
        val direct = if (season == 1) item.anilistId?.let { "anilist" to it } ?: item.kitsuId?.let { "kitsu" to it } else null
        if (direct != null) {
            val (source, id) = direct
            lookUp("$source:$id") {
                http.get(baseUrl.urlOf("api/v2/ids", "source" to source, "id" to id))?.let { listOf(fromJson<AnimeIds>(it)) }
            }.firstOrNull()?.myanimelist?.let { return it }
        }

        if (!item.isAnime || item.tmdbId == null) return null
        return lookUp("tmdb:${item.tmdbId}") {
            http.get(baseUrl.urlOf("api/v2/themoviedb", "id" to item.tmdbId))?.let { fromJson<List<AnimeIds>>(it) }
        }.filter { it.media == "TV" && it.tmdbSeason == season }
            .singleOrNull()
            ?.myanimelist
    }

    private suspend fun lookUp(key: String, fetch: suspend () -> List<AnimeIds>?): List<AnimeIds> =
        cache[key] ?: fetch().orEmpty().also { cache[key] = it }
}
