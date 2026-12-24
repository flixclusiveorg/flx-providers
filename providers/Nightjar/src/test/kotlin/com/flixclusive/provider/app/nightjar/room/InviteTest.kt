package com.flixclusive.provider.app.nightjar.room

import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isNull

class InviteTest {
    private val invite = Invite("nightjar.ana.workers.dev", "ABC234")

    @Test
    fun `reads an invite, however it was pasted`() {
        listOf(
            "nightjar.ana.workers.dev#ABC234",
            "https://nightjar.ana.workers.dev/#abc234",
            "https://nightjar.ana.workers.dev/ABC234",
            "Join me: nightjar.ana.workers.dev/abc234.",
            "  Nightjar.Ana.workers.dev#ABC234\n",
            "Join me: nightjar.ana.workers.dev#ABC234 tonight",
        ).forEach { expectThat(Invite.parse(it, savedRelay = "other.dev")).describedAs(it).isEqualTo(invite) }

        expectThat(Invite.parse(invite.toString(), null)).isEqualTo(invite)
        listOf(true, false).forEach { expectThat(Invite.parse(invite.link(it), null)).isEqualTo(invite) }
    }

    @Test
    fun `reads a code alone only when a relay is saved`() {
        expectThat(Invite.parse("abc234", savedRelay = invite.relay)).isEqualTo(invite)
        expectThat(Invite.parse("ABC234", savedRelay = null)).isNull()
    }

    @Test
    fun `rejects anything else`() {
        listOf("", "ABC23", "ABC10O", "ABC2345", "relay.dev", "relay.dev#", "relay.dev#ABC2345", "relay.dev/ABC2345", "localhost#ABC234")
            .forEach { expectThat(Invite.parse(it, savedRelay = "saved.dev")).describedAs(it).isNull() }
    }

    @Test
    fun `reads a relay address`() {
        listOf("Relay.dev", "https://relay.dev/", "wss://relay.dev", " relay.dev ")
            .forEach { expectThat(parseRelay(it)).describedAs(it).isEqualTo("relay.dev") }
        listOf("", "relay", "http://relay.dev", "relay.dev/path", "user@relay.dev", "relay.dev?x=1")
            .forEach { expectThat(parseRelay(it)).describedAs(it).isNull() }
    }

    @Test
    fun `creates codes that can be read back`() {
        repeat(50) {
            val created = Invite.create("relay.dev")
            expectThat(Invite.parse(created.toString(), null)).isEqualTo(created)
        }
    }
}
