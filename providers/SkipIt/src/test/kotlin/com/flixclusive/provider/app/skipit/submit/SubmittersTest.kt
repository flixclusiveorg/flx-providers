package com.flixclusive.provider.app.skipit.submit

import com.flixclusive.provider.app.skipit.FakeServer
import com.flixclusive.provider.app.skipit.fixture
import com.flixclusive.provider.app.skipit.segment.SegmentType
import com.flixclusive.provider.app.skipit.source.MalIdResolver
import com.flixclusive.provider.app.skipit.source.anime
import com.flixclusive.provider.app.skipit.source.episode
import com.flixclusive.provider.app.skipit.source.movie
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import strikt.api.expectThat
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import strikt.assertions.isNotNull
import strikt.assertions.isNull
import strikt.assertions.isTrue
import java.io.IOException

private const val UUID = "2f0f2c0e-6f5c-4c55-9d1c-3f6f0d9f7a11"

class SubmittersTest {
    private val server = FakeServer()
    private val theIntroDb = TheIntroDbSubmitter(server.http, { "key" })
    private val introDb = IntroDbSubmitter(server.http, { "key" })
    private val aniSkip = AniSkipSubmitter(server.http, MalIdResolver(server.http), { UUID })

    private val intro = MarkedSegment(SegmentType.INTRO, 5_500, 95_000)
    private val credits = MarkedSegment(SegmentType.CREDITS, 3_250_000, 3_320_000, endsWithVideo = true)

    @Test
    fun `TheIntroDB body for an episode`() = runBlocking<Unit> {
        server.answer = { 200 to "{}" }

        expectThat(theIntroDb.submit(episode, intro)).isEqualTo(SubmitResult(isSent = true, "sent, awaiting review"))
        expectThat(server.bodies.single()).isEqualTo(
            """{"tmdb_id":1399,"type":"tv","season":"1","episode":"2","segment":"intro",""" +
                """"start_ms":5500,"end_ms":95000,"video_duration_ms":3320000}""",
        )
        expectThat(server.requests.single().url.toString()).isEqualTo("https://api.theintrodb.org/v4/submit")
        expectThat(server.requests.single().header("Authorization")).isEqualTo("Bearer key")
    }

    @Test
    fun `TheIntroDB leaves the end open for credits that end with the video`() = runBlocking<Unit> {
        server.answer = { 200 to "{}" }

        theIntroDb.submit(movie.copy(durationMs = 200_000), credits)

        expectThat(server.bodies.single()).isEqualTo(
            """{"tmdb_id":1399,"type":"movie","segment":"credits",""" +
                """"start_ms":3250000,"end_ms":null,"video_duration_ms":0}""",
        )
    }

    @Test
    fun `IntroDB body for an episode and a movie`() = runBlocking<Unit> {
        server.answer = { 200 to "{}" }

        introDb.submit(episode, intro)
        introDb.submit(movie, credits)

        expectThat(server.bodies[0]).isEqualTo(
            """{"imdb_id":"tt0944947","season":1,"episode":2,"segment_type":"intro",""" +
                """"start_sec":5.5,"end_sec":95.0,"tmdb_id":1399}""",
        )
        expectThat(server.bodies[1]).isEqualTo(
            """{"imdb_id":"tt0944947","is_movie":true,"segment_type":"outro",""" +
                """"start_sec":3250.0,"end_sec":3320.0,"tmdb_id":1399}""",
        )
        expectThat(server.requests[0].header("X-API-Key")).isEqualTo("key")
    }

    @Test
    fun `AniSkip body`() = runBlocking<Unit> {
        server.answer = { 200 to if (it.method == "GET") fixture("arm_tmdb") else "{}" }

        expectThat(aniSkip.submit(anime, intro)).isEqualTo(SubmitResult(isSent = true, "sent"))
        expectThat(server.requests.last().url.toString()).isEqualTo("https://api.aniskip.com/v2/skip-times/16498/1")
        expectThat(server.bodies.single()).isEqualTo(
            """{"skipType":"op","providerName":"provider","startTime":5.5,"endTime":95.0,""" +
                """"episodeLength":1435.0,"submitterId":"$UUID"}""",
        )
    }

    @Test
    fun `is offered only with a key and a usable ID`() = runBlocking<Unit> {
        expectThat(theIntroDb.canSubmit(episode)).isTrue()
        expectThat(theIntroDb.canSubmit(episode.copy(tmdbId = null, imdbId = null))).isFalse()
        expectThat(TheIntroDbSubmitter(server.http, { " " }).canSubmit(episode)).isFalse()

        expectThat(introDb.canSubmit(movie)).isTrue()
        expectThat(introDb.canSubmit(episode.copy(imdbId = null))).isFalse()
        expectThat(introDb.canSubmit(episode.copy(season = 0))).isFalse()
        expectThat(IntroDbSubmitter(server.http, { null }).canSubmit(episode)).isFalse()

        server.answer = { 200 to fixture("arm_tmdb") }
        expectThat(aniSkip.canSubmit(anime)).isTrue()
        expectThat(aniSkip.canSubmit(anime.copy(season = 3))).isFalse()
        expectThat(aniSkip.canSubmit(movie)).isFalse()
        expectThat(aniSkip.isOnByDefault).isFalse()
    }

    @Test
    fun `checks length limits before sending`() {
        fun lasting(type: SegmentType, seconds: Long) = MarkedSegment(type, 0, seconds * 1000)

        expectThat(theIntroDb.problemWith(episode, lasting(SegmentType.INTRO, 4))).isNotNull()
        expectThat(theIntroDb.problemWith(episode, lasting(SegmentType.INTRO, 5))).isNull()
        expectThat(theIntroDb.problemWith(episode, lasting(SegmentType.INTRO, 300))).isNull()
        expectThat(theIntroDb.problemWith(episode, lasting(SegmentType.INTRO, 301))).isNotNull()
        expectThat(theIntroDb.problemWith(episode, lasting(SegmentType.RECAP, 1200))).isNull()
        expectThat(introDb.problemWith(episode, lasting(SegmentType.RECAP, 481))).isNotNull()
        expectThat(introDb.problemWith(movie, intro)).isNotNull()
        expectThat(introDb.problemWith(movie, credits)).isNull()
        expectThat(server.requests).isEmpty()
    }

    @Test
    fun `explains rejections and sends once`() {
        server.answer = { 401 to "" }
        runBlocking { expectThat(introDb.submit(episode, intro)).isEqualTo(SubmitResult(isSent = false, "API key was not accepted")) }
        expectThat(server.requests.size).isEqualTo(1)

        server.answer = { null }
        assertThrows<IOException> { runBlocking { introDb.submit(episode, intro) } }
        expectThat(server.requests.size).isEqualTo(2)
    }
}
