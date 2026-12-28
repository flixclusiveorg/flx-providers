package com.flixclusive.provider.app.nightjar.title

import android.content.Context
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.provider.app.nightjar.room.PartyMedia
import com.flixclusive.provider.app.nightjar.sync.MediaMatch
import com.flixclusive.provider.app.nightjar.sync.matches
import com.flixclusive.provider.app.nightjar.sync.toPartyMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

private const val PROVIDER_LIMIT_MS = 15_000L

internal class FoundTitle(val media: MediaMetadata, val episode: Episode?)

internal class TitleFinder(private val context: Context, private val ownId: String) {
    suspend fun find(target: PartyMedia, installed: List<InstalledPlugin>): FoundTitle? {
        val others = installed.filter { it.id != ownId }
        val same = others.filter { it.id == target.providerId && it.hasMetadata && target.mediaId != null }

        return same.firstNotNullOfOrNull { tryFind(it, target, ::fetch) }
            ?: others.filter { it.canMatch }.firstNotNullOfOrNull { tryFind(it, target, ::match) }
    }

    private suspend fun tryFind(
        provider: InstalledPlugin,
        target: PartyMedia,
        load: suspend (InstalledPlugin, PartyMedia) -> MediaMetadata?,
    ): FoundTitle? =
        try {
            withTimeoutOrNull(PROVIDER_LIMIT_MS) {
                val media = load(provider, target)?.takeIf { it.toPartyMedia().matches(target) != MediaMatch.OTHER }
                when (media) {
                    null -> null
                    is Show -> episode(provider, media, target)?.let { FoundTitle(sheetMedia(provider, media), it) }
                    else -> FoundTitle(media, null)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            warnLog("[Nightjar] ${provider.plugin.name} could not look up the room's title: $e")
            null
        }

    private suspend fun fetch(provider: InstalledPlugin, target: PartyMedia): MediaMetadata? {
        val api = provider.plugin.getMetadataApi(context) ?: return null
        val media = RoomTitles.partial(target, target.mediaId ?: return null, provider.id)
        return if (target.type == MediaType.MOVIE) api.getMovie(media) else api.getShow(media)
    }

    private suspend fun match(provider: InstalledPlugin, target: PartyMedia): MediaMetadata? {
        val api = provider.plugin.getCrossMatchApi(context) ?: return null
        val ids = target.externalIds()
        return ids.takeIf { it.isNotEmpty() }?.let { api.getById(target.type, it) }
            ?: api.getByFuzzy(RoomTitles.partial(target, target.mediaId.orEmpty(), provider.id))
    }

    private suspend fun sheetMedia(provider: InstalledPlugin, show: Show): MediaMetadata {
        val canReload = provider.hasMetadata && show.providerId == provider.id && provider.plugin.getMetadataApi(context) != null
        return if (canReload) RoomTitles.partial(show) else show
    }

    private suspend fun episode(provider: InstalledPlugin, show: Show, target: PartyMedia): Episode? {
        val number = target.episode ?: return null
        return when (val season = show.getSeason(target.season ?: return null)) {
            is Season.Full -> season
            is Season.Partial -> provider.plugin.getMetadataApi(context)?.getSeason(show, season)
            null -> null
        }?.getEpisode(number)
    }
}
