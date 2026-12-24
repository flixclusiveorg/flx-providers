package com.flixclusive.provider.app.dummy

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.Movie
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.Cast
import com.flixclusive.model.media.common.Genre
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.PaginatedMedia
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Stream
import com.flixclusive.model.provider.link.Subtitle
import com.flixclusive.provider.capability.MediaLinkProviderApi
import com.flixclusive.provider.capability.MediaLinkType
import com.flixclusive.provider.capability.MediaMetadataProviderApi
import com.flixclusive.provider.capability.SearchProviderApi
import com.flixclusive.provider.filter.FilterList

// Both are small, because an emulator is slow at decoding.
// Allows other sites, so a browser can play it by itself.
private val open =
    Stream(
        name = "HLS, open to browsers",
        url = "https://test-streams.mux.dev/x36xhzz/url_4/193039199_mp4_h264_aac_7.m3u8",
    )

// Does not allow other sites, so a browser needs Nightjar's relay.
private val closed =
    Stream(
        name = "MP4, closed to browsers",
        url = "https://archive.org/download/BigBuckBunny_328/BigBuckBunny_512kb.mp4",
    )

private const val POSTER = "https://upload.wikimedia.org/wikipedia/commons/c/c5/Big_buck_bunny_poster_big.jpg"
private const val BACKDROP = "https://peach.blender.org/wp-content/uploads/bbb-splash.png"
private const val OVERVIEW = "A giant rabbit takes on three rodents who will not leave the butterflies alone."
private const val RELEASED = 1_207_785_600_000 // 10 April 2008

// Its lines are in the first 32 seconds.
private val subtitle =
    Subtitle(
        language = "English",
        url = "https://raw.githubusercontent.com/moust/MediaPlayer/master/demo/subtitles.srt",
    )

/** Every search returns the same titles, and nothing here needs the network except the video. */
internal class DummyApi(private val providerId: String) : SearchProviderApi, MediaMetadataProviderApi, MediaLinkProviderApi {
    override val filters = FilterList()
    override val supportedLinkTypes = setOf(MediaLinkType.STREAMS, MediaLinkType.SUBTITLES)

    override suspend fun search(query: String, page: Int, filters: FilterList) =
        PaginatedMedia(
            results =
                listOf(
                    partial("open", "Dummy open", MediaType.MOVIE),
                    partial("closed", "Dummy closed", MediaType.MOVIE),
                    partial("show", "Dummy show", MediaType.SHOW),
                ),
        )

    override suspend fun getMovie(media: PartialMedia) =
        Movie(
            id = media.id,
            title = media.title,
            providerId = providerId,
            posterImage = POSTER,
            backdropImage = BACKDROP,
            overview = OVERVIEW,
            tagLine = "He was minding his own business.",
            certification = "G",
            rating = 7.8,
            releaseDate = RELEASED,
            genres = listOf(Genre("Animation"), Genre("Comedy")),
            casts = listOf(Cast("Bunny", character = "Himself"), Cast("Frank", character = "Flying squirrel"), Cast("Rinky"), Cast("Gimera")),
        )

    override suspend fun getShow(media: PartialMedia): Show {
        val episodes = (1..3).map { Episode(id = "$it", number = it, season = 1, isReleased = true, title = "Episode $it", overview = OVERVIEW, image = BACKDROP) }
        return Show(
            id = media.id,
            title = media.title,
            providerId = providerId,
            posterImage = POSTER,
            backdropImage = BACKDROP,
            overview = OVERVIEW,
            releaseDate = RELEASED,
            seasons = listOf(Season.Full(id = "1", number = 1, isReleased = true, episodes = episodes)),
            totalSeasons = 1,
            totalEpisodes = episodes.size,
        )
    }

    override suspend fun getSeason(show: Show, season: Season.Partial): Season.Full? = null

    // Both servers every time, to test switching between them.
    override suspend fun getLinks(media: MediaMetadata, episode: Episode?, onLinkFound: (MediaLink) -> Unit) {
        val links = if (media.id == "closed" || episode?.number == 2) listOf(closed, open) else listOf(open, closed)
        links.forEach(onLinkFound)
        onLinkFound(subtitle)
    }

    private fun partial(id: String, title: String, type: MediaType) =
        PartialMedia(type = type, id = id, title = title, providerId = providerId, posterImage = POSTER, releaseDate = RELEASED)
}
