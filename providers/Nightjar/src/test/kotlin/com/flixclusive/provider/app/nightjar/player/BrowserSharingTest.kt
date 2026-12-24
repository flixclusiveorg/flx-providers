package com.flixclusive.provider.app.nightjar.player

import com.flixclusive.provider.app.nightjar.room.Member
import com.flixclusive.provider.app.nightjar.room.RoomState
import com.flixclusive.provider.app.nightjar.room.ServerMessage
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo

class BrowserSharingTest {
    private var starts = 0
    private val sharing = BrowserSharing { starts++ }

    private val host = Member(id = "me", name = "Ana")
    private val app = Member(id = "app", name = "Cy")
    private val web = Member(id = "web", name = "Ben", isWeb = true)

    private fun room(vararg members: Member, hostId: String = "me") =
        RoomState(ServerMessage.State(you = "me", hostId = hostId, members = members.toList()), receivedAtMs = 0)

    @Test
    fun `starts for a guest in a browser only`() = runTest {
        sharing.update(room(host, app))
        expectThat(starts).isEqualTo(0)
        sharing.update(room(host, app, web))
        expectThat(starts).isEqualTo(1)
    }

    @Test
    fun `stays off for the same guest, and starts for the next one`() = runTest {
        repeat(3) { sharing.update(room(host, web)) }
        expectThat(starts).isEqualTo(1)
        sharing.update(room(host, web, web.copy(id = "web2")))
        expectThat(starts).isEqualTo(2)
    }

    @Test
    fun `only the host shares, also when they became it later`() = runTest {
        sharing.update(room(host, app, web, hostId = "app"))
        expectThat(starts).isEqualTo(0)
        sharing.update(room(host, app, web))
        expectThat(starts).isEqualTo(1)
    }
}
