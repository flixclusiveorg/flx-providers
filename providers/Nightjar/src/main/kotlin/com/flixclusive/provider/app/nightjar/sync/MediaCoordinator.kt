package com.flixclusive.provider.app.nightjar.sync

import com.flixclusive.provider.app.nightjar.room.PartyMedia
import com.flixclusive.provider.app.nightjar.room.RoomState

internal enum class MediaStep { NONE, PUBLISH, FOLLOW }

// Acts once per change, on either side. Otherwise two members could keep switching each other back.
internal class MediaCoordinator {
    private var handled: PartyMedia? = null
    private var followed: PartyMedia? = null

    fun next(local: PartyMedia, room: RoomState): MediaStep {
        val previous = handled
        handled = local
        val hasChanged = previous == null || previous.matches(local) != MediaMatch.SAME

        val target = room.media ?: return if (room.canControl) MediaStep.PUBLISH else MediaStep.NONE
        val match = local.matches(target)
        if (match == MediaMatch.SAME) {
            followed = null
            return MediaStep.NONE
        }

        // A guest who only just opened the player is joining, not choosing for the room.
        val isChoice = room.isHost || (previous != null && match == MediaMatch.OTHER_EPISODE)
        if (hasChanged && isChoice && room.canControl) {
            followed = null
            return MediaStep.PUBLISH
        }

        if (match == MediaMatch.OTHER_EPISODE && followed?.matches(target) != MediaMatch.SAME) {
            followed = target
            return MediaStep.FOLLOW
        }
        return MediaStep.NONE
    }

    fun reset() {
        handled = null
        followed = null
    }
}
