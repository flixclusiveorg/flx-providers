package com.flixclusive.provider.app.nightjar

import com.flixclusive.model.media.common.MediaType
import com.flixclusive.provider.app.nightjar.room.Member
import com.flixclusive.provider.app.nightjar.room.PartyMedia
import com.flixclusive.provider.app.nightjar.room.RoomState
import com.flixclusive.provider.app.nightjar.room.ServerMessage

internal fun episode(number: Int, title: String = "Dark", ids: Map<String, String> = mapOf("TMDB" to "70523")) =
    PartyMedia(MediaType.SHOW, title, 2017, season = 1, episode = number, durationMs = 3_000_000, ids = ids)

internal fun movie(title: String, year: Int? = null, ids: Map<String, String> = emptyMap()) =
    PartyMedia(MediaType.MOVIE, title, year, durationMs = 6_000_000, ids = ids)

internal fun room(
    media: PartyMedia? = episode(1),
    isPlaying: Boolean = true,
    positionMs: Long = 100_000,
    speed: Float = 1f,
    isHost: Boolean = false,
    isLocked: Boolean = false,
    waiting: List<String> = emptyList(),
    isWatched: Boolean = true,
) = RoomState(
    ServerMessage.State(
        you = "me",
        hostId = if (isHost) "me" else "ana",
        isLocked = isLocked,
        media = media,
        playing = isPlaying,
        positionMs = positionMs,
        speed = speed,
        waiting = waiting,
        members = listOf(Member("ana", "Ana", isWatching = isWatched), Member("me", "Me")),
    ),
    receivedAtMs = 0,
)
