package com.flixclusive.provider.app.nightjar.player

import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isLessThanOrEqualTo
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

private const val WAV_HEADER = 44

class MessageSoundTest {
    @Test
    fun `the app and the browser play the same sound`() {
        val file = File("relay/public/message.wav").readBytes()
        val browser = ByteBuffer.wrap(file, WAV_HEADER, file.size - WAV_HEADER).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val app = wingClap()

        expectThat(app.size).isEqualTo(browser.remaining())
        expectThat(app.indices.maxOf { abs(app[it] - browser[it]) }).isLessThanOrEqualTo(1)
    }
}
