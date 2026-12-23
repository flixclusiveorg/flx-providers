package com.flixclusive.provider.app.nightjar.room

internal data class RoomState(
    val server: ServerMessage.State,
    val receivedAtMs: Long,
) {
    val media get() = server.media
    val isHost get() = server.hostId == server.you
    val canControl get() = isHost || !server.isLocked

    // A stalled player already stands still. Pausing it as well would only delay it.
    val shouldPlay get() = server.playing && server.waiting.all { it == server.you }
    val waitingNames get() = server.members.filter { it.id in server.waiting && it.id != server.you }.map { it.name }

    fun positionAt(nowMs: Long): Long {
        val isMoving = server.playing && server.waiting.isEmpty() && server.members.any { it.isWatching }
        val elapsed = if (isMoving) ((nowMs - receivedAtMs) * server.speed).toLong() else 0
        val end = server.media?.durationMs?.takeIf { it > 0 } ?: Long.MAX_VALUE
        return (server.positionMs + elapsed).coerceAtMost(end)
    }

    // The relay answers a moment later. Until then the player must not be pulled back to the old state.
    fun after(message: ClientMessage, nowMs: Long): RoomState {
        val next =
            when (message) {
                is ClientMessage.Control ->
                    server.copy(
                        playing = message.playing ?: server.playing,
                        positionMs = message.positionMs ?: positionAt(nowMs),
                        speed = message.speed ?: server.speed,
                    )
                is ClientMessage.Media ->
                    server.copy(media = message.media, playing = message.playing, positionMs = message.positionMs)
                is ClientMessage.Presence ->
                    server.copy(
                        positionMs = positionAt(nowMs),
                        members = server.members.map { if (it.id == server.you) it.copy(isWatching = message.isWatching) else it },
                    )
                else -> return this
            }
        return RoomState(next, nowMs)
    }
}
