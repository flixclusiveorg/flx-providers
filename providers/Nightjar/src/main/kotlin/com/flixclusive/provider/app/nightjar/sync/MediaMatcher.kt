package com.flixclusive.provider.app.nightjar.sync

import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.provider.app.nightjar.room.PartyMedia
import java.util.Calendar
import java.util.TimeZone

internal fun MediaMetadata.toPartyMedia(episode: Episode? = null, durationMs: Long = 0) =
    PartyMedia(
        type = type,
        title = title,
        year = releaseDate?.let(::yearOf),
        season = episode?.season,
        episode = episode?.number,
        durationMs = durationMs,
        ids = externalIds.mapKeys { it.key.name },
        mediaId = id,
        providerId = providerId,
    )

internal enum class MediaMatch { SAME, OTHER_EPISODE, OTHER }

internal fun PartyMedia.matches(other: PartyMedia): MediaMatch =
    when {
        type != other.type || !isSameTitle(other) -> MediaMatch.OTHER
        season == other.season && episode == other.episode -> MediaMatch.SAME
        else -> MediaMatch.OTHER_EPISODE
    }

private fun PartyMedia.isSameTitle(other: PartyMedia): Boolean {
    val shared = ids.keys intersect other.ids.keys
    if (shared.isNotEmpty()) return shared.any { ids[it] == other.ids[it] }
    return title.normalised() == other.title.normalised() && (year == null || other.year == null || year == other.year)
}

private fun String.normalised() = lowercase().filter { it.isLetterOrDigit() }

private fun yearOf(epochMs: Long): Int =
    Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = epochMs }.get(Calendar.YEAR)
