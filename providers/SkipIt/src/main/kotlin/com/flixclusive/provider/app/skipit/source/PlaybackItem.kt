package com.flixclusive.provider.app.skipit.source

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.common.MediaIdSource.Companion.anilistId
import com.flixclusive.model.media.common.MediaIdSource.Companion.imdbId
import com.flixclusive.model.media.common.MediaIdSource.Companion.kitsuId
import com.flixclusive.model.media.common.MediaIdSource.Companion.tmdbId
import com.flixclusive.model.media.common.MediaIdSource.Companion.tvdbId
import com.flixclusive.model.media.common.tv.Episode

internal data class PlaybackItem(
    val mediaId: String,
    val providerId: String,
    val title: String,
    val season: Int?,
    val episode: Int?,
    val durationMs: Long,
    val tmdbId: String? = null,
    val imdbId: String? = null,
    val tvdbId: String? = null,
    val anilistId: String? = null,
    val kitsuId: String? = null,
    val isAnime: Boolean = false,
) {
    val isMovie get() = episode == null
}

internal fun MediaMetadata.toPlaybackItem(episode: Episode?, durationMs: Long) =
    PlaybackItem(
        mediaId = id,
        providerId = providerId,
        title = title,
        season = episode?.season,
        episode = episode?.number,
        durationMs = durationMs,
        tmdbId = tmdbId,
        imdbId = imdbId,
        tvdbId = tvdbId,
        anilistId = anilistId,
        kitsuId = kitsuId,
        isAnime = genres.any { it.name.contains("anim", ignoreCase = true) },
    )
