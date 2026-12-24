package com.flixclusive.provider.app.nightjar.sync

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.provider.app.nightjar.room.About

private const val MAX_CAST = 12
private const val MAX_OVERVIEW = 1_000
private const val MAX_URL = 300

// Kept short, because the relay refuses messages over 32 KB and the subtitles need most of that.
internal fun MediaMetadata.about(episode: Episode?) =
    About(
        overview = overview?.take(MAX_OVERVIEW),
        tagline = tagLine,
        certification = certification,
        rating = rating,
        runtime = runtime,
        genres = genres.map { it.name },
        poster = posterImage.link(),
        backdrop = backdropImage.link(),
        logo = logoImage.link(),
        cast = casts.take(MAX_CAST).map { About.Person(it.name, it.character, it.profileImage.link()) },
        episode = episode?.run { About.EpisodeAbout(title, overview?.take(MAX_OVERVIEW), image.link(), runtime) },
    )

private fun String?.link() = this?.takeIf { it.startsWith("https://") && it.length <= MAX_URL }
