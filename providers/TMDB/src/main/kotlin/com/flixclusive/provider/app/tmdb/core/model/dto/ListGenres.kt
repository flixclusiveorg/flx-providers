package com.flixclusive.provider.app.tmdb.core.model.dto

import com.flixclusive.model.media.common.Genre

private val genreNames = mapOf(
    12 to "Adventure",
    14 to "Fantasy",
    16 to "Animation",
    18 to "Drama",
    27 to "Horror",
    28 to "Action",
    35 to "Comedy",
    36 to "History",
    37 to "Western",
    53 to "Thriller",
    80 to "Crime",
    99 to "Documentary",
    878 to "Science Fiction",
    9648 to "Mystery",
    10402 to "Music",
    10749 to "Romance",
    10751 to "Family",
    10752 to "War",
    10759 to "Action & Adventure",
    10762 to "Kids",
    10763 to "News",
    10764 to "Reality",
    10765 to "Sci-Fi & Fantasy",
    10766 to "Soap",
    10767 to "Talk",
    10768 to "War & Politics",
    10770 to "TV Movie",
)

internal fun List<Int>.toListGenres(): List<Genre> =
    mapNotNull { id -> genreNames[id]?.let { Genre(name = it) } }
