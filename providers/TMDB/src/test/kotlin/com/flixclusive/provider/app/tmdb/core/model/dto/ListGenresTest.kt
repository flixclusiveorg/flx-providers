package com.flixclusive.provider.app.tmdb.core.model.dto

import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.containsExactly
import strikt.assertions.isEmpty

class ListGenresTest {
    @Test
    fun `list items name their genres in order`() {
        expectThat(genresOf(878, 12, 28)).containsExactly("Science Fiction", "Adventure", "Action")
        expectThat(genresOf(10765, 18)).containsExactly("Sci-Fi & Fantasy", "Drama")
    }

    @Test
    fun `unknown genres are left out`() {
        expectThat(genresOf(1, 35)).containsExactly("Comedy")
    }

    @Test
    fun `an item without genres has none`() {
        expectThat(genresOf()).isEmpty()
    }

    private fun genresOf(vararg ids: Int): List<String> =
        FilmSearchItemDto(id = 1, title = "Title", mediaType = "movie", genreIds = ids.toList())
            .toPartialMedia(providerId = "tmdb")!!
            .genres
            .map { it.name }
}
