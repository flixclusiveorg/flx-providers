package com.flixclusive.provider.app.nightjar.title

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.model.provider.link.Flag
import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Stream
import com.flixclusive.model.provider.link.Subtitle
import com.flixclusive.provider.app.nightjar.room.PartyMedia
import com.flixclusive.provider.app.nightjar.room.RoomSession
import com.flixclusive.provider.app.nightjar.room.ServerMessage
import com.flixclusive.provider.app.nightjar.sync.MediaMatch
import com.flixclusive.provider.app.nightjar.sync.matches
import com.flixclusive.provider.app.nightjar.sync.toPartyMedia
import com.flixclusive.provider.capability.CrossMatchProviderApi
import com.flixclusive.provider.capability.MediaLinkProviderApi
import com.flixclusive.provider.capability.MediaLinkType
import com.flixclusive.provider.capability.MediaMetadataProviderApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers.Companion.toHeaders
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val LINK_LIFE_MS = 2 * 60 * 60_000L

// The app asks other providers for a match when a title's own provider has no links.
// Here that match is the room's title, and its link is the host's.
internal class HostLinkProvider(
    private val session: RoomSession,
    private val providerId: String,
    private val isPlayable: suspend (String, Map<String, String>) -> Boolean = ::answers,
) : CrossMatchProviderApi, MediaMetadataProviderApi, MediaLinkProviderApi {
    override val supportedLinkTypes = setOf(MediaLinkType.STREAMS, MediaLinkType.SUBTITLES)

    private val lentUrls = ConcurrentHashMap.newKeySet<String>()
    private var latest: Lent? = null
    private var ready: Lent? = null

    // Nobody can lend the host their own link back.
    private val target: PartyMedia? get() = session.party.value?.room?.takeIf { !it.isHost }?.media

    override suspend fun getById(mediaType: MediaType, sourceIds: Map<MediaIdSource, String>): MediaMetadata? {
        val target = target?.takeIf { it.type == mediaType } ?: return null
        val isMatch = target.externalIds().any { (source, id) -> sourceIds[source] == id }
        return if (isMatch) RoomTitles.own(target, providerId) else null
    }

    override suspend fun getByFuzzy(media: MediaMetadata): MediaMetadata? =
        target?.takeIf { it.matches(media.toPartyMedia()) != MediaMatch.OTHER }?.let { RoomTitles.own(it, providerId) }

    override suspend fun getMovie(media: PartialMedia) = RoomTitles.movie(media)

    override suspend fun getShow(media: PartialMedia) =
        RoomTitles.show(media, target?.takeIf { it.matches(media.toPartyMedia()) != MediaMatch.OTHER })

    override suspend fun getSeason(show: Show, season: Season.Partial): Season.Full? = null

    override suspend fun getLinks(media: MediaMetadata, episode: Episode?, onLinkFound: (MediaLink) -> Unit) {
        val target = target ?: return
        val wanted = media.toPartyMedia(episode)
        if (!RoomTitles.isOwn(media) || target.matches(wanted) == MediaMatch.OTHER) return

        val offer =
            withContext(Dispatchers.Main.immediate) {
                if (ready?.target?.matches(wanted) != MediaMatch.SAME) {
                    ready = null
                    borrow(wanted)
                }
                ready?.offer.also { ready = null }
            } ?: return
        val url = offer.url ?: return
        lentUrls += url

        val expiry = Flag.Expires(System.currentTimeMillis() + LINK_LIFE_MS)
        onLinkFound(Stream(name = "Shared by the host", url = url, flags = setOf(Flag.RequiresAuth(offer.headers), expiry)))
        offer.subtitles.forEach { onLinkFound(Subtitle(language = it.label, url = it.url)) }
    }

    /** Asks the host for their link and keeps it for [getLinks]. False when there is none that works here. */
    suspend fun borrow(wanted: PartyMedia): Boolean {
        if (target == null) return false
        val offer = session.askForLink(wanted.season, wanted.episode) ?: return false
        return keep(Lent(wanted, offer))
    }

    fun onOffer(offer: ServerMessage.Offer) {
        latest = target?.takeIf { offer.url != null }?.let { Lent(it.copy(season = offer.season, episode = offer.episode), offer) }
    }

    /** Whether the host moved to another link than the borrowed one playing here, and that link works here. */
    suspend fun takeNewer(playing: PartyMedia, isOwnTitle: Boolean, url: String): Boolean {
        val lent = latest?.takeIf { it.target.matches(playing) == MediaMatch.SAME && it.offer.url != url } ?: return false
        if (!isOwnTitle && url !in lentUrls) return false
        latest = null
        return keep(lent)
    }

    private suspend fun keep(lent: Lent): Boolean =
        isPlayable(lent.offer.url!!, lent.offer.headers).also { if (it) ready = lent }
}

private class Lent(val target: PartyMedia, val offer: ServerMessage.Offer)

private val client by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build() }

// Some links only work on the network they were made for.
private suspend fun answers(url: String, headers: Map<String, String>): Boolean =
    withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).headers(headers.toHeaders()).header("Range", "bytes=0-1").build()
            client.newCall(request).execute().use { it.isSuccessful }
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }
