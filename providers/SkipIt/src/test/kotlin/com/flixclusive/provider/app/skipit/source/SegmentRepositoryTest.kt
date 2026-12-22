package com.flixclusive.provider.app.skipit.source

import com.flixclusive.provider.app.skipit.segment.RawSegment
import com.flixclusive.provider.app.skipit.segment.Segment
import com.flixclusive.provider.app.skipit.segment.SegmentType
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import java.io.IOException

class SegmentRepositoryTest {
    private class FakeSource(var answer: () -> List<RawSegment>) : SegmentSource {
        var calls = 0

        override suspend fun fetch(item: PlaybackItem): List<RawSegment> {
            calls++
            return answer()
        }
    }

    private val intro = RawSegment(SegmentType.INTRO, 0, 90_000)
    private suspend fun SegmentRepository.segments(item: PlaybackItem): List<Segment> {
        load(item)
        return known(item)
    }

    private val fitted = Segment(SegmentType.INTRO, 0, 90_000)

    @Test
    fun `uses the first source with a fitting segment`() = runBlocking<Unit> {
        val otherCut = FakeSource { listOf(intro.copy(sourceDurationMs = 1_000_000)) }
        val good = FakeSource { listOf(intro) }
        val unused = FakeSource { listOf(intro) }

        expectThat(SegmentRepository(listOf(otherCut, good, unused)).segments(episode)).containsExactly(fitted)
        expectThat(unused.calls).isEqualTo(0)
    }

    @Test
    fun `falls through a failing source`() = runBlocking<Unit> {
        val failing = FakeSource { throw IOException("offline") }

        expectThat(SegmentRepository(listOf(failing, FakeSource { listOf(intro) })).segments(episode))
            .containsExactly(fitted)
    }

    @Test
    fun `caches results and empty answers per episode and duration`() = runBlocking<Unit> {
        val source = FakeSource { emptyList() }
        val repository = SegmentRepository(listOf(source))

        repeat(2) { expectThat(repository.segments(episode)).isEmpty() }
        expectThat(source.calls).isEqualTo(1)

        repository.segments(episode.copy(episode = 3))
        repository.segments(episode.copy(durationMs = 1_000_000))
        expectThat(source.calls).isEqualTo(3)
    }

    @Test
    fun `asks again after a failure`() = runBlocking<Unit> {
        val source = FakeSource { throw IOException("offline") }
        val repository = SegmentRepository(listOf(source))

        expectThat(repository.segments(episode)).isEmpty()
        source.answer = { listOf(intro) }
        expectThat(repository.segments(episode)).containsExactly(fitted)
    }

    @Test
    fun `a marked segment replaces its type and stays for the session`() = runBlocking<Unit> {
        val credits = Segment(SegmentType.CREDITS, 3_200_000, 3_320_000)
        val repository = SegmentRepository(listOf(FakeSource { listOf(intro) }))
        repository.addMarked(episode, credits)
        repository.segments(episode)
        repository.addMarked(episode, fitted.copy(endMs = 80_000))

        expectThat(repository.segments(episode)).containsExactly(fitted.copy(endMs = 80_000), credits)
    }
}
