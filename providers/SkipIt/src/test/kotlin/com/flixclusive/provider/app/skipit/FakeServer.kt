package com.flixclusive.provider.app.skipit

import com.flixclusive.provider.app.skipit.source.Http
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.IOException

internal class FakeServer : Interceptor {
    val requests = mutableListOf<Request>()
    val bodies = mutableListOf<String>()
    val http = Http(OkHttpClient.Builder().addInterceptor(this).build())

    // Null simulates a dropped connection.
    var answer: (Request) -> Pair<Int, String>? = { 404 to "" }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        requests += request
        request.body?.let { bodies += Buffer().apply(it::writeTo).readUtf8() }

        val (code, body) = answer(request) ?: throw IOException("offline")
        return Response
            .Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("")
            .body(body.toResponseBody())
            .build()
    }
}

internal fun fixture(name: String): String =
    checkNotNull(FakeServer::class.java.classLoader?.getResource("$name.json")).readText()
