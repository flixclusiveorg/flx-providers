package com.flixclusive.provider.app.nightjar.player

import com.flixclusive.provider.app.nightjar.room.RoomState

/** Turns link sharing on for guests in a browser, who have no other way to watch. */
internal class BrowserSharing(private val start: suspend () -> Unit) {
    private val known = mutableSetOf<String>()

    // Once per guest, so it stays off if the host turns it off again.
    suspend fun update(room: RoomState) {
        if (!room.isHost) return
        val new = room.server.members.filter { it.isWeb && it.id !in known }.map { it.id }
        if (new.isEmpty()) return
        start()
        known += new
    }

    fun reset() = known.clear()
}
