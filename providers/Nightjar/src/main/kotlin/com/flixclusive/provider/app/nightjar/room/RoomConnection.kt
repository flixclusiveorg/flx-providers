package com.flixclusive.provider.app.nightjar.room

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

internal sealed interface Frame {
    class Opened(val send: (String) -> Unit) : Frame

    data class Text(val text: String) : Frame

    data class Closed(val code: Int?) : Frame
}

internal const val CLOSE_NOT_A_RELAY = -1

internal fun interface RoomConnection {
    fun open(url: String): Flow<Frame>
}

internal class WebSocketConnection : RoomConnection {
    private val client by lazy {
        OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    }

    override fun open(url: String): Flow<Frame> =
        callbackFlow {
            val listener =
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        trySend(Frame.Opened { webSocket.send(it) })
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        trySend(Frame.Text(text))
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(1000, null)
                        end(code)
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) =
                        end(if (response?.code in 400..499) CLOSE_NOT_A_RELAY else null)

                    private fun end(code: Int?) {
                        trySend(Frame.Closed(code))
                        close()
                    }
                }
            val socket = client.newWebSocket(Request.Builder().url(url).build(), listener)
            awaitClose { socket.close(1000, null) }
        }.buffer(Channel.UNLIMITED)
}
