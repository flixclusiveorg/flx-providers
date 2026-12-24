package com.flixclusive.provider.app.nightjar.settings

import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.api.expectThrows
import strikt.assertions.isEqualTo
import strikt.assertions.isNull
import java.io.IOException

class RoomPreviewTest {
    @Test
    fun `tells an ended room from one it cannot ask about`() {
        expectThat(readPreview(404, "Not found")).isNull()
        expectThat(readPreview(426, "Expected a WebSocket")).isEqualTo(RoomPreview())
        expectThrows<IOException> { readPreview(500, "") }
        expectThrows<IOException> { readPreview(200, "<html>") }
    }

    @Test
    fun `describes the room`() {
        val show = """{"host":"Ana","media":{"title":"Dark","year":2017,"season":1,"episode":2},"members":2,"isFull":false}"""
        val film = """{"host":null,"media":{"title":"Up","year":2009,"season":null,"episode":null},"members":0}"""
        expectThat(readPreview(200, show)?.detail).isEqualTo("Dark S1E2")
        expectThat(readPreview(200, film)?.detail).isEqualTo("Up")
        expectThat(readPreview(200, """{"host":"Ana","media":null}""")?.detail).isEqualTo("Ana is hosting")
        expectThat(RoomPreview().detail).isEqualTo("The room is still open")
    }
}
