package com.flixclusive.provider.app.nightjar.room

import com.flixclusive.provider.app.nightjar.episode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.contains
import strikt.assertions.containsExactly
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import strikt.assertions.isNotEqualTo
import strikt.assertions.isNotNull
import strikt.assertions.isNull
import strikt.assertions.isTrue

private const val STATE =
    """{"type":"state","you":"me","hostId":"me","isLocked":false,"media":null,"playing":true,"positionMs":1000,""" +
        """"speed":1,"waiting":[],"members":[{"id":"me","name":"Me","isWatching":false,"isOnline":true}],"later":1}"""

private class FakeRelay : RoomConnection {
    val urls = mutableListOf<String>()
    val sent = mutableListOf<String>()
    private var frames = Channel<Frame>(Channel.UNLIMITED)

    override fun open(url: String) = Channel<Frame>(Channel.UNLIMITED).also {
        urls += url
        frames = it
    }.consumeAsFlow()

    fun accept() {
        frames.trySend(Frame.Opened { sent += it })
        say(STATE)
    }

    fun say(text: String) = frames.trySend(Frame.Text(text))

    fun close(code: Int?) {
        frames.trySend(Frame.Closed(code))
        frames.close()
    }
}

private class FakeStore : PartyStore {
    var saved: SavedParty? = null

    override suspend fun load() = saved

    override suspend fun save(party: SavedParty?) {
        saved = party
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RoomSessionTest {
    private val relay = FakeRelay()
    private val store = FakeStore()
    private val invite = Invite("relay.dev", "ABC234")

    private fun TestScope.session() = RoomSession(backgroundScope, relay, store) { currentTime }

    private fun TestScope.joined() =
        session().also {
            it.join(invite, "Me & you")
            runCurrent()
            relay.accept()
            runCurrent()
        }

    @Test
    fun `joins over wss with an encoded name`() = runTest {
        val session = joined()

        expectThat(relay.urls.single()).contains("wss://relay.dev/rooms/ABC234?key=").contains("&name=Me+%26+you")
        expectThat(relay.urls.single().contains("create")).isFalse()
        expectThat(session.party.value).isNotNull().get { isConnected }.isTrue()
        expectThat(session.party.value?.room?.isHost).isEqualTo(true)
    }

    @Test
    fun `reconnects with the same identity and growing delays`() = runTest {
        val session = joined()
        relay.close(null)
        runCurrent()
        expectThat(session.party.value).isNotNull().get { isConnected }.isFalse()

        advanceTimeBy(1_001)
        relay.close(null)
        advanceTimeBy(1_500)
        expectThat(relay.urls.size).isEqualTo(2)
        advanceTimeBy(600)
        expectThat(relay.urls.distinct().size).isEqualTo(1)
        expectThat(relay.urls.size).isEqualTo(3)
        expectThat(listOf(0, 1, 3, 4, 9).map(::retryDelayMs)).containsExactly(1_000, 2_000, 8_000, 15_000, 15_000)
    }

    @Test
    fun `stops for good when the relay says so`() = runTest {
        listOf(4000, 4001, 4002, 4003, CLOSE_NOT_A_RELAY).forEach { code ->
            relay.urls.clear()
            val session = joined()
            relay.close(code)
            advanceTimeBy(60_000)

            expectThat(session.party.value).isNull()
            expectThat(session.error.value).isNotNull()
            expectThat(relay.urls.size).isEqualTo(1)
        }
    }

    @Test
    fun `picks another code when the first is taken`() = runTest {
        val session = session()
        session.create("relay.dev", "Me")
        runCurrent()
        val first = session.party.value?.invite
        relay.close(4004)
        runCurrent()

        expectThat(session.party.value?.invite).isNotNull().isNotEqualTo(first)
        relay.accept()
        runCurrent()
        relay.close(null)
        advanceTimeBy(1_001)
        expectThat(relay.urls.map { "create=1" in it }).containsExactly(true, true, false)
    }

    @Test
    fun `leaving tells the relay and does not reconnect`() = runTest {
        val session = joined()
        session.leave()
        advanceTimeBy(60_000)

        expectThat(relay.sent).containsExactly("""{"type":"leave"}""")
        expectThat(session.party.value).isNull()
        expectThat(session.error.value).isNull()
        expectThat(relay.urls.size).isEqualTo(1)
    }

    @Test
    fun `applies its own changes at once`() = runTest {
        val session = joined()
        session.send(ClientMessage.Control(playing = false, positionMs = 5_000))

        val room = session.party.value?.room
        expectThat(room?.shouldPlay).isEqualTo(false)
        expectThat(room?.positionAt(currentTime + 9_000)).isEqualTo(5_000)
        expectThat(relay.sent.single()).isEqualTo("""{"type":"control","playing":false,"positionMs":5000}""")

        session.send(ClientMessage.Media(episode(2), playing = true, positionMs = 0))
        expectThat(session.party.value?.room?.media).isEqualTo(episode(2))
    }

    @Test
    fun `a reply sent before my change does not undo it`() = runTest {
        val session = joined()
        val notice = { kind: String -> STATE.dropLast(1) + ""","notice":{"kind":"$kind","memberId":"me","name":"Me"}}""" }
        session.send(ClientMessage.Control(playing = false))
        session.send(ClientMessage.Media(episode(2), playing = true, positionMs = 0))

        relay.say(STATE)
        runCurrent()
        expectThat(session.party.value?.room?.media).isEqualTo(episode(2))

        relay.say(notice("paused"))
        runCurrent()
        expectThat(session.party.value?.room?.media).isEqualTo(episode(2))

        relay.say(notice("media"))
        runCurrent()
        expectThat(session.party.value?.room?.media).isNull()
    }

    @Test
    fun `gives way when the relay never confirms a change`() = runTest {
        val session = joined()
        session.send(ClientMessage.Media(episode(2), playing = true, positionMs = 0))
        advanceTimeBy(3_001)
        relay.say(STATE)
        runCurrent()

        expectThat(session.party.value?.room?.media).isNull()
    }

    @Test
    fun `asks the host for a link and takes the matching answer`() = runTest {
        val session = joined()
        val link = async { session.askForLink(1, 2) }
        runCurrent()
        expectThat(relay.sent.last()).isEqualTo("""{"type":"ask","season":1,"episode":2}""")

        relay.say("""{"type":"offer","season":1,"episode":1,"url":"https://a.b/1","headers":{}}""")
        relay.say("""{"type":"offer","season":1,"episode":2,"url":"https://a.b/2","headers":{"Referer":"x"}}""")
        expectThat(link.await()?.url).isEqualTo("https://a.b/2")
    }

    @Test
    fun `gets no link from a host who does not share or answer`() = runTest {
        val session = joined()
        val refused = async { session.askForLink(null, null) }
        runCurrent()
        relay.say("""{"type":"offer","headers":{}}""")
        expectThat(refused.await()).isNull()
        expectThat(session.askForLink(null, null)).isNull()
    }

    @Test
    fun `collects chat and survives unknown messages`() = runTest {
        val session = joined()
        relay.say("not json")
        relay.say("""{"type":"future"}""")
        relay.say("""{"type":"chat","memberId":"ana","name":"Ana","text":"hi"}""")
        relay.say("""{"type":"chat","memberId":"me","name":"Me","text":"hey"}""")
        runCurrent()

        expectThat(session.chat.value).containsExactly(ChatLine("Ana", "hi", false), ChatLine("Me", "hey", true))
    }

    @Test
    fun `links to the party's own page once the relay has one`() = runTest {
        val session = joined()
        expectThat(session.party.value?.link).isEqualTo("https://relay.dev/#ABC234")

        relay.say(STATE.replace("\"later\":1", "\"hasPartyPage\":true"))
        runCurrent()
        expectThat(session.party.value?.link).isEqualTo("https://relay.dev/ABC234")
    }

    @Test
    fun `comes back as the same member after a restart`() = runTest {
        joined()
        expectThat(store.saved?.invite).isEqualTo(invite)
        joined()
        expectThat(relay.urls.size).isEqualTo(2)
        expectThat(relay.urls.distinct().size).isEqualTo(1)
    }

    @Test
    fun `is somebody new in another room`() = runTest {
        joined()
        val key = store.saved?.key
        session().join(invite.copy(code = "XYZ789"), "Me")
        runCurrent()
        expectThat(relay.urls.last().contains("$key")).isFalse()
        expectThat(store.saved?.invite).isEqualTo(invite)
        relay.accept()
        runCurrent()
        expectThat(store.saved?.code).isEqualTo("XYZ789")
    }

    @Test
    fun `remembers a created room, but not one it never got into`() = runTest {
        val session = session()
        session.create("relay.dev", "Me")
        runCurrent()
        expectThat(store.saved).isNull()
        relay.accept()
        runCurrent()
        expectThat(store.saved?.invite).isEqualTo(session.party.value?.invite)
    }

    @Test
    fun `forgets a party that is over for this member`() = runTest {
        joined().leave()
        runCurrent()
        expectThat(store.saved).isNull()

        mapOf(4001 to false, 4003 to false, 4000 to true, 4002 to true, null to true).forEach { (code, isKept) ->
            joined()
            relay.close(code)
            runCurrent()
            expectThat(store.saved != null).describedAs("$code").isEqualTo(isKept)
        }
    }
}
