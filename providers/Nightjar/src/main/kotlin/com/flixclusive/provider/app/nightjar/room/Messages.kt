package com.flixclusive.provider.app.nightjar.room

import com.flixclusive.model.media.common.MediaType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val PartyJson =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

@Serializable
internal data class PartyMedia(
    val type: MediaType,
    val title: String,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val durationMs: Long = 0,
    val ids: Map<String, String> = emptyMap(),
    val mediaId: String? = null,
    val providerId: String? = null,
) {
    val label get() = if (episode == null) title else "$title $episodeLabel"
    val episodeLabel get() = "S${season}E$episode"
}

@Serializable
internal data class PartySubtitle(val label: String, val url: String)

/** What a browser guest can read about the title. The app shows its own. */
@Serializable
internal data class About(
    val overview: String? = null,
    val tagline: String? = null,
    val certification: String? = null,
    val rating: Double? = null,
    val runtime: Int? = null,
    val genres: List<String> = emptyList(),
    val poster: String? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    val cast: List<Person> = emptyList(),
    val episode: EpisodeAbout? = null,
) {
    @Serializable
    data class Person(val name: String, val character: String? = null, val image: String? = null)

    @Serializable
    data class EpisodeAbout(val title: String? = null, val overview: String? = null, val image: String? = null, val runtime: Int? = null)
}

@Serializable
internal data class Member(
    val id: String,
    val name: String,
    val isWatching: Boolean = false,
    val isOnline: Boolean = true,
    val isWeb: Boolean = false,
)

@Serializable
internal data class Notice(
    val kind: String,
    val memberId: String,
    val name: String,
)

@Serializable
internal sealed interface ServerMessage {
    @Serializable
    @SerialName("state")
    data class State(
        val you: String,
        val hostId: String? = null,
        val isLocked: Boolean = false,
        val media: PartyMedia? = null,
        val playing: Boolean = false,
        val positionMs: Long = 0,
        val speed: Float = 1f,
        val waiting: List<String> = emptyList(),
        val members: List<Member> = emptyList(),
        val notice: Notice? = null,
        val hasPartyPage: Boolean = false,
    ) : ServerMessage

    @Serializable
    @SerialName("chat")
    data class Chat(val memberId: String, val name: String, val text: String) : ServerMessage

    @Serializable
    @SerialName("react")
    data class React(val memberId: String, val name: String, val emoji: String) : ServerMessage

    @Serializable
    @SerialName("ask")
    data class Ask(val memberId: String, val season: Int? = null, val episode: Int? = null) : ServerMessage

    @Serializable
    @SerialName("askSubtitle")
    data class AskSubtitle(val memberId: String, val url: String) : ServerMessage

    @Serializable
    @SerialName("offer")
    data class Offer(
        val season: Int? = null,
        val episode: Int? = null,
        val url: String? = null,
        val headers: Map<String, String> = emptyMap(),
        val subtitles: List<PartySubtitle> = emptyList(),
    ) : ServerMessage
}

@Serializable
internal sealed interface ClientMessage {
    @Serializable
    @SerialName("control")
    data class Control(
        val playing: Boolean? = null,
        val positionMs: Long? = null,
        val speed: Float? = null,
    ) : ClientMessage

    @Serializable
    @SerialName("media")
    data class Media(val media: PartyMedia, val playing: Boolean, val positionMs: Long) : ClientMessage

    @Serializable
    @SerialName("presence")
    data class Presence(val isWatching: Boolean, val isBuffering: Boolean) : ClientMessage

    @Serializable
    @SerialName("chat")
    data class Chat(val text: String) : ClientMessage

    @Serializable
    @SerialName("react")
    data class React(val emoji: String) : ClientMessage

    @Serializable
    @SerialName("lock")
    data class Lock(val isLocked: Boolean) : ClientMessage

    @Serializable
    @SerialName("ask")
    data class Ask(val season: Int?, val episode: Int?) : ClientMessage

    @Serializable
    @SerialName("offer")
    data class Offer(
        val memberId: String,
        val season: Int?,
        val episode: Int?,
        val url: String?,
        val headers: Map<String, String>,
        val subtitles: List<PartySubtitle>,
        val about: About? = null,
    ) : ClientMessage

    /** `data` is the file in Base64, or null when it could not be fetched. */
    @Serializable
    @SerialName("subtitle")
    data class Subtitle(val memberId: String, val url: String, val data: String?) : ClientMessage

    @Serializable
    @SerialName("host")
    data class Host(val memberId: String) : ClientMessage

    @Serializable
    @SerialName("kick")
    data class Kick(val memberId: String) : ClientMessage

    @Serializable
    @SerialName("leave")
    data object Leave : ClientMessage
}
