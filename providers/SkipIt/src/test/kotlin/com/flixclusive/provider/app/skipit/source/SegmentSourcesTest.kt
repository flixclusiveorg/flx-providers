package com.flixclusive.provider.app.skipit.source

import com.flixclusive.provider.app.skipit.FakeServer
import com.flixclusive.provider.app.skipit.fixture
import com.flixclusive.provider.app.skipit.segment.RawSegment
import com.flixclusive.provider.app.skipit.segment.SegmentType
import com.flixclusive.provider.app.skipit.segment.fitSegments
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import strikt.api.expectThat
import strikt.assertions.contains
import strikt.assertions.containsExactly
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isNull
import java.io.IOException

internal val episode =
    PlaybackItem(
        mediaId = "1",
        providerId = "provider",
        title = "Show",
        season = 1,
        episode = 2,
        durationMs = 3_320_000,
        tmdbId = "1399",
        imdbId = "tt0944947",
    )
internal val movie = episode.copy(season = null, episode = null, durationMs = 596_504)
internal val anime = episode.copy(episode = 1, durationMs = 1_435_000, tmdbId = "1429", isAnime = true)

class SegmentSourcesTest {
    private val server = FakeServer()
    private val malIds = MalIdResolver(server.http)

    private fun answer(code: Int, body: String) {
        server.answer = { code to body }
    }

    @Test
    fun `TheIntroDB reads ranges and the cut they belong to`() = runBlocking<Unit> {
        answer(200, fixture("theintrodb"))

        expectThat(TheIntroDb(server.http).fetch(episode)).containsExactly(
            RawSegment(SegmentType.INTRO, 5_006, 106_014, 3_315_000),
            RawSegment(SegmentType.CREDITS, 3_250_962, null, 3_315_000),
        )
        expectThat(server.requests.single().url.toString()).isEqualTo(
            "https://api.theintrodb.org/v4/media?tmdb_id=1399&season=1&episode=2&duration_ms=3320000&details=true",
        )
    }

    @Test
    fun `TheIntroDB zero-length intro means there is none`() = runBlocking<Unit> {
        answer(200, fixture("theintrodb_no_intro"))

        val segments = fitSegments(TheIntroDb(server.http).fetch(movie), movie.durationMs)

        expectThat(segments.map { it.type }).containsExactly(SegmentType.CREDITS)
    }

    @Test
    fun `IntroDB maps outro to credits`() = runBlocking<Unit> {
        answer(200, fixture("introdb"))

        expectThat(IntroDb(server.http).fetch(episode)).containsExactly(
            RawSegment(SegmentType.INTRO, 6_000, 105_000),
            RawSegment(SegmentType.CREDITS, 3_252_000, 3_320_000),
        )
    }

    @Test
    fun `IntroDB asks for movies without an episode`() = runBlocking<Unit> {
        IntroDb(server.http).fetch(movie)

        expectThat(server.requests.single().url.query).isEqualTo("imdb_id=tt0944947&is_movie=true")
    }

    @Test
    fun `AniSkip reads seconds and ignores mixed types`() = runBlocking<Unit> {
        val mixed = """{"interval":{"startTime":10,"endTime":20.5},"skipType":"mixed-op","episodeLength":1435}"""
        server.answer = {
            200 to
                if (it.url.host == "api.aniskip.com") {
                    fixture("aniskip").replace("\"results\":[", "\"results\":[$mixed,")
                } else {
                    fixture("arm_tmdb")
                }
        }

        expectThat(AniSkip(server.http, malIds).fetch(anime))
            .containsExactly(RawSegment(SegmentType.INTRO, 0, 90_000, 1_435_000))
        expectThat(server.requests.last().url.encodedPath).isEqualTo("/v2/skip-times/16498/1")
    }

    @Test
    fun `sends no request without a usable ID`() = runBlocking<Unit> {
        val unknown = episode.copy(tmdbId = null, imdbId = null)

        listOf(TheIntroDb(server.http), IntroDb(server.http), AniSkip(server.http, malIds)).forEach {
            expectThat(it.fetch(unknown)).isEmpty()
        }
        expectThat(server.requests).isEmpty()
    }

    @Test
    fun `not found is empty and other errors throw`() {
        answer(404, """{"code":"no_submissions"}""")
        runBlocking { expectThat(TheIntroDb(server.http).fetch(episode)).isEmpty() }

        answer(500, "")
        assertThrows<IOException> { runBlocking { TheIntroDb(server.http).fetch(episode) } }
    }

    @Test
    fun `MAL lookup by TMDB needs exactly one TV entry for the season`() = runBlocking<Unit> {
        answer(200, fixture("arm_tmdb"))

        expectThat(malIds.resolve(anime)).isEqualTo(16498)
        expectThat(malIds.resolve(anime.copy(season = 2))).isEqualTo(25777)
        expectThat(malIds.resolve(anime.copy(season = 3))).isNull()
        expectThat(malIds.resolve(anime.copy(season = 0))).isNull()
        expectThat(server.requests.size).isEqualTo(1)
    }

    @Test
    fun `MAL lookup skips titles that are not anime`() = runBlocking<Unit> {
        expectThat(malIds.resolve(episode)).isNull()
        expectThat(server.requests).isEmpty()
    }

    @Test
    fun `MAL lookup uses an AniList ID for the first season only`() = runBlocking<Unit> {
        answer(200, fixture("arm_ids"))
        val item = episode.copy(tmdbId = null, anilistId = "16498")

        expectThat(malIds.resolve(item)).isEqualTo(16498)
        expectThat(server.requests.single().url.query).isEqualTo("source=anilist&id=16498")
        expectThat(malIds.resolve(item.copy(season = 2))).isNull()
    }

    @Test
    fun `requests carry only a generic user agent`() = runBlocking<Unit> {
        TheIntroDb(server.http).fetch(episode)

        expectThat(server.requests.single().headers.names()).isEmpty()
        expectThat(server.requests.single().url.toString()).contains("api.theintrodb.org")
    }
}
