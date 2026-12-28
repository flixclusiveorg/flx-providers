package com.flixclusive.provider.app.nightjar.title

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.provider.app.nightjar.room.PartyMedia
import java.util.Calendar
import java.util.TimeZone

private const val OWN_ID = "nightjar:"

// The room's title as this provider's own, for guests whose other providers do not have it.
internal object RoomTitles {
    fun isOwn(media: MediaMetadata?) = media?.id?.startsWith(OWN_ID) == true

    fun episode(season: Int, number: Int) =
        Episode(id = "s${season}e$number", number = number, season = season, isReleased = true, title = "Episode $number")

    fun partial(target: PartyMedia, mediaId: String, providerId: String) =
        PartialMedia(
            type = target.type,
            id = mediaId,
            title = target.title,
            providerId = providerId,
            posterImage = null,
            externalIds = target.externalIds(),
            releaseDate = target.year?.let(::startOf),
        )

    fun partial(show: Show) =
        PartialMedia(
            type = show.type,
            id = show.id,
            title = show.title,
            providerId = show.providerId,
            posterImage = show.posterImage,
            adult = show.adult,
            externalIds = show.externalIds,
            customProperties = show.customProperties,
            genres = show.genres,
            homePage = show.homePage,
            backdropImage = show.backdropImage,
            logoImage = show.logoImage,
            releaseDate = show.releaseDate,
            rating = show.rating,
            language = show.language,
            overview = show.overview,
            certification = show.certification,
        )

    fun own(target: PartyMedia, providerId: String): MediaMetadata {
        val slug = target.title.lowercase().filter { it.isLetterOrDigit() }
        val media = partial(target, "$OWN_ID$slug${target.year ?: ""}", providerId)
        return if (target.type == MediaType.MOVIE) movie(media) else show(media, target)
    }

    fun movie(media: PartialMedia) =
        Movie(
            id = media.id,
            title = media.title,
            providerId = media.providerId,
            posterImage = media.posterImage,
            externalIds = media.externalIds,
            releaseDate = media.releaseDate,
        )

    // Nobody told us how many episodes there are, so list those up to the one after the current.
    fun show(media: PartialMedia, playing: PartyMedia?): Show {
        val season = playing?.season
        val episodes = if (season == null) emptyList() else (1..(playing.episode ?: 0) + 1).map { episode(season, it) }
        return Show(
            id = media.id,
            title = media.title,
            providerId = media.providerId,
            posterImage = media.posterImage,
            externalIds = media.externalIds,
            releaseDate = media.releaseDate,
            totalSeasons = if (season == null) 0 else 1,
            totalEpisodes = episodes.size,
            seasons = listOfNotNull(season?.let { Season.Full(id = "s$it", number = it, isReleased = true, title = "Season $it", episodes = episodes) }),
        )
    }

    private fun startOf(year: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(year, Calendar.JANUARY, 1) }.timeInMillis
}

internal fun PartyMedia.externalIds(): Map<MediaIdSource, String> =
    ids.mapNotNull { (name, id) -> MediaIdSource.entries.find { it.name == name }?.let { it to id } }.toMap()
