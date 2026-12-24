package com.flixclusive.provider.app.nightjar.room

import kotlinx.serialization.Serializable

/** The party to come back to after a restart. The key makes this the same member as before. */
@Serializable
internal data class SavedParty(val relay: String, val code: String, val key: String) {
    val invite get() = Invite(relay, code)
}

internal interface PartyStore {
    suspend fun load(): SavedParty?

    suspend fun save(party: SavedParty?)
}
