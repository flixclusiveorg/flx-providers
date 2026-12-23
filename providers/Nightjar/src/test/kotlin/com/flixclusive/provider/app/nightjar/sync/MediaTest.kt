package com.flixclusive.provider.app.nightjar.sync

import com.flixclusive.provider.app.nightjar.episode
import com.flixclusive.provider.app.nightjar.movie
import com.flixclusive.provider.app.nightjar.room
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class MediaTest {
    private val coordinator = MediaCoordinator()

    @Test
    fun `matches by shared id before title`() {
        expectThat(episode(1).matches(episode(1, title = "Dunkel"))).isEqualTo(MediaMatch.SAME)
        expectThat(episode(1).matches(episode(1, ids = mapOf("TMDB" to "1")))).isEqualTo(MediaMatch.OTHER)
        expectThat(episode(1).matches(episode(2))).isEqualTo(MediaMatch.OTHER_EPISODE)
    }

    @Test
    fun `falls back to title and year`() {
        val dune = movie("Dune: Part One", 2021, mapOf("IMDB" to "tt1"))
        expectThat(dune.matches(movie("dune part one", 2021, mapOf("TMDB" to "9")))).isEqualTo(MediaMatch.SAME)
        expectThat(dune.matches(movie("Dune - Part One"))).isEqualTo(MediaMatch.SAME)
        expectThat(dune.matches(movie("Dune: Part One", 1984))).isEqualTo(MediaMatch.OTHER)
        expectThat(movie("Dark").matches(episode(1, ids = emptyMap()))).isEqualTo(MediaMatch.OTHER)
    }

    @Test
    fun `whoever may control fills an empty room`() {
        expectThat(coordinator.next(episode(1), room(media = null, isLocked = true))).isEqualTo(MediaStep.NONE)
        expectThat(coordinator.next(episode(1), room(media = null))).isEqualTo(MediaStep.PUBLISH)
    }

    @Test
    fun `a guest opening another episode follows the room, once`() {
        val room = room(media = episode(3))
        expectThat(coordinator.next(episode(1), room)).isEqualTo(MediaStep.FOLLOW)
        expectThat(coordinator.next(episode(1), room)).isEqualTo(MediaStep.NONE)
    }

    @Test
    fun `a host opening something else moves the room`() {
        expectThat(coordinator.next(movie("Dune"), room(isHost = true))).isEqualTo(MediaStep.PUBLISH)
    }

    @Test
    fun `a guest opening something else is left alone`() {
        expectThat(coordinator.next(movie("Dune"), room())).isEqualTo(MediaStep.NONE)
    }

    @Test
    fun `switching episode while watching moves the room`() {
        coordinator.next(episode(1), room())
        expectThat(coordinator.next(episode(2), room())).isEqualTo(MediaStep.PUBLISH)
    }

    @Test
    fun `reaching the followed episode sends nothing back`() {
        coordinator.next(episode(1), room())
        expectThat(coordinator.next(episode(1), room(media = episode(2)))).isEqualTo(MediaStep.FOLLOW)
        expectThat(coordinator.next(episode(2), room(media = episode(2)))).isEqualTo(MediaStep.NONE)
    }

    @Test
    fun `follows the same episode again after catching up`() {
        coordinator.next(episode(1), room(media = episode(2)))
        coordinator.next(episode(2), room(media = episode(2)))
        coordinator.next(episode(3), room(media = episode(2)))
        expectThat(coordinator.next(episode(3), room(media = episode(2)))).isEqualTo(MediaStep.FOLLOW)
    }

    @Test
    fun `a locked guest who runs ahead is not published`() {
        coordinator.next(episode(1), room(isLocked = true))
        expectThat(coordinator.next(episode(2), room(isLocked = true))).isEqualTo(MediaStep.FOLLOW)
    }
}
