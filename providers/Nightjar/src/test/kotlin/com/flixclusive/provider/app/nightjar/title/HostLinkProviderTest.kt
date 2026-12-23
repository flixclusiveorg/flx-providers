package com.flixclusive.provider.app.nightjar.title

import com.flixclusive.model.media.common.MediaIdSource
import com.flixclusive.model.media.common.MediaType
import com.flixclusive.model.provider.link.MediaLink
import com.flixclusive.model.provider.link.Subtitle
import com.flixclusive.provider.app.nightjar.episode
import com.flixclusive.provider.app.nightjar.room
import com.flixclusive.provider.app.nightjar.room.Invite
import com.flixclusive.provider.app.nightjar.room.Party
import com.flixclusive.provider.app.nightjar.room.PartySubtitle
import com.flixclusive.provider.app.nightjar.room.RoomSession
import com.flixclusive.provider.app.nightjar.room.RoomState
import com.flixclusive.provider.app.nightjar.room.ServerMessage
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEmpty
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import strikt.assertions.isNotNull
import strikt.assertions.isNull
import strikt.assertions.isTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HostLinkProviderTest {
    private val dark = mapOf(MediaIdSource.TMDB to "70523")

    private fun provider(room: RoomState = room(media = episode(2)), isPlayable: Boolean = true): HostLinkProvider {
        val session = mockk<RoomSession> {
            every { party } returns MutableStateFlow(Party(Invite("a.b", "ABC234"), room, true))
            coEvery { askForLink(1, 2) } returns ServerMessage.Offer(1, 2, "https://a.b/2", mapOf("Referer" to "x"), listOf(PartySubtitle("English", "https://a.b/en")))
        }
        return HostLinkProvider(session, "own") { _, _ -> isPlayable }
    }

    private suspend fun HostLinkProvider.links(): List<MediaLink> {
        val show = getById(MediaType.SHOW, dark)!!
        return buildList { getLinks(show, RoomTitles.episode(1, 2)) { add(it) } }
    }

    @BeforeEach
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `lends a guest the host's link with its headers`() = runTest {
        val (link, subtitle) = provider().links()
        expectThat(link.url).isEqualTo("https://a.b/2")
        expectThat(link.customHeaders).isEqualTo(mapOf("Referer" to "x"))
        expectThat(subtitle).isEqualTo(Subtitle(language = "English", url = "https://a.b/en"))
    }

    @Test
    fun `takes the host's new link once, and only for a borrowed one`() = runTest {
        val provider = provider()
        provider.links()
        val new = ServerMessage.Offer(1, 2, "https://a.b/new")

        provider.onOffer(new)
        expectThat(provider.takeNewer(episode(2), isOwnTitle = false, url = "https://mine/2")).isFalse()
        expectThat(provider.takeNewer(episode(1), isOwnTitle = true, url = "https://a.b/1")).isFalse()
        expectThat(provider.takeNewer(episode(2), isOwnTitle = false, url = "https://a.b/2")).isTrue()
        expectThat(provider.takeNewer(episode(2), isOwnTitle = false, url = "https://a.b/2")).isFalse()
        expectThat(provider.links().single().url).isEqualTo("https://a.b/new")

        provider.onOffer(new)
        expectThat(provider.takeNewer(episode(2), isOwnTitle = true, url = "https://a.b/new")).isFalse()
    }

    @Test
    fun `keeps the old link when the new one does not work here`() = runTest {
        val provider = provider(isPlayable = false)
        provider.onOffer(ServerMessage.Offer(1, 2, "https://a.b/new"))
        expectThat(provider.takeNewer(episode(2), isOwnTitle = true, url = "https://a.b/2")).isFalse()
    }

    @Test
    fun `drops a link that does not work here`() = runTest {
        expectThat(provider(isPlayable = false).links()).isEmpty()
    }

    @Test
    fun `knows only the room's title, and never for the host`() = runTest {
        expectThat(provider().getById(MediaType.SHOW, mapOf(MediaIdSource.TMDB to "1"))).isNull()
        expectThat(provider().getById(MediaType.MOVIE, dark)).isNull()
        expectThat(provider(room(isHost = true)).getById(MediaType.SHOW, dark)).isNull()
        expectThat(provider().getByFuzzy(RoomTitles.own(episode(2), "tmdb"))).isNotNull()
    }
}
