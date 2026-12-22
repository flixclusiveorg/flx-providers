package com.flixclusive.provider.app.skipit.tracker

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.common.PaginatedMedia
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.provider.capability.TrackerFeature
import com.flixclusive.provider.capability.TrackerProviderApi
import com.flixclusive.provider.tracker.ScrobbleAction
import com.flixclusive.provider.tracker.TrackerList

internal class SkipItTracker(
    private val onScrobble: (ScrobbleAction, MediaMetadata, Episode?, Long?) -> Unit,
) : TrackerProviderApi {
    override suspend fun getFeatures(): Set<TrackerFeature> = setOf(TrackerFeature.SCROBBLE)

    override suspend fun isAuthenticated(): Boolean = true

    override suspend fun scrobble(
        action: ScrobbleAction,
        media: MediaMetadata,
        progressPercent: Float,
        atMs: Long?,
        episode: Episode?,
    ) = onScrobble(action, media, episode, durationOf(progressPercent, atMs))

    override suspend fun getScrobbledProgress(
        item: MediaMetadata,
        episode: Episode?,
    ): Float = 0f

    override suspend fun getLists(): List<TrackerList> = unsupported()

    override suspend fun getList(id: String): TrackerList = unsupported()

    override suspend fun createList(
        name: String,
        description: String?,
    ): TrackerList = unsupported()

    override suspend fun updateList(list: TrackerList): TrackerList = unsupported()

    override suspend fun deleteList(list: TrackerList): Unit = unsupported()

    override suspend fun getListItems(
        list: TrackerList,
        page: Int,
        pageSize: Int,
    ): PaginatedMedia<MediaMetadata> = unsupported()

    override suspend fun addListItem(
        list: TrackerList,
        item: MediaMetadata,
    ): Unit = unsupported()

    override suspend fun removeListItem(
        list: TrackerList,
        item: MediaMetadata,
    ): Unit = unsupported()

    override suspend fun isInList(
        list: TrackerList,
        item: MediaMetadata,
    ): Boolean = unsupported()
}

// Null when the host cannot tell yet: percent is 0 at the start and nonsense while the player is preparing.
internal fun durationOf(progressPercent: Float, atMs: Long?): Long? =
    if (atMs != null && atMs > 0 && progressPercent > 0) (atMs * 100.0 / progressPercent).toLong() else null

private fun unsupported(): Nothing = throw UnsupportedOperationException("SkipIt does not support lists.")
