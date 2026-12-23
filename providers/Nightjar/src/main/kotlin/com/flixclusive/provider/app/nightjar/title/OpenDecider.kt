package com.flixclusive.provider.app.nightjar.title

import com.flixclusive.provider.app.nightjar.room.PartyMedia
import com.flixclusive.provider.app.nightjar.room.RoomState
import com.flixclusive.provider.app.nightjar.sync.MediaMatch
import com.flixclusive.provider.app.nightjar.sync.matches

// Opens each title once. A guest who leaves it, or who chose to watch something else, is left alone.
internal class OpenDecider {
    private var handled: PartyMedia? = null

    fun shouldOpen(room: RoomState, isPlayerOpen: Boolean, wasInStep: Boolean): Boolean {
        val target = room.media ?: return false
        if (handled?.matches(target)?.let { it != MediaMatch.OTHER } == true) return false
        handled = target
        return !room.isHost && (!isPlayerOpen || wasInStep)
    }

    fun reset() {
        handled = null
    }
}
