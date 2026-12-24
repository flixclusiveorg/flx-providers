package com.flixclusive.provider.app.nightjar.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.flixclusive.provider.app.nightjar.room.PartyJson
import com.flixclusive.provider.app.nightjar.room.PartyStore
import com.flixclusive.provider.app.nightjar.room.SavedParty
import com.flixclusive.provider.extensions.getStringAsFlow
import com.flixclusive.provider.extensions.setString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.IOException
import java.util.UUID

internal class LastParty(private val settings: DataStore<Preferences>) : PartyStore {
    val saved: Flow<SavedParty?> = settings.getStringAsFlow(PrefsKey.LAST_PARTY).map { it?.let(::read) }

    override suspend fun load() = saved.first()

    override suspend fun save(party: SavedParty?) =
        settings.setString(PrefsKey.LAST_PARTY, party?.let { PartyJson.encodeToString(SavedParty.serializer(), it) })

    private fun read(text: String) =
        try {
            PartyJson.decodeFromString(SavedParty.serializer(), text)
        } catch (_: IllegalArgumentException) {
            null
        }
}

@Serializable
internal data class RoomPreview(val host: String? = null, val media: Title? = null) {
    @Serializable
    data class Title(val title: String, val season: Int? = null, val episode: Int? = null)

    val detail
        get() =
            when {
                media == null -> host?.let { "$it is hosting" } ?: "The room is still open"
                media.episode == null -> media.title
                else -> "${media.title} S${media.season}E${media.episode}"
            }
}

/** Null when the room has ended. Throws when the relay did not say. */
internal suspend fun previewRoom(party: SavedParty): RoomPreview? =
    withContext(Dispatchers.IO) {
        // A relay from before 0.0.2 wants some key, and then only says that this is not a WebSocket.
        val url = "https://${party.relay}/rooms/${party.code}".toHttpUrl().newBuilder().addQueryParameter("key", "${UUID.randomUUID()}")
        client.newCall(Request.Builder().url(url.build()).build()).execute().use { readPreview(it.code, it.body?.string().orEmpty()) }
    }

internal fun readPreview(code: Int, body: String): RoomPreview? =
    when (code) {
        200 ->
            try {
                PartyJson.decodeFromString(RoomPreview.serializer(), body)
            } catch (e: IllegalArgumentException) {
                throw IOException(e)
            }
        404 -> null
        426 -> RoomPreview()
        else -> throw IOException("Unexpected $code")
    }
