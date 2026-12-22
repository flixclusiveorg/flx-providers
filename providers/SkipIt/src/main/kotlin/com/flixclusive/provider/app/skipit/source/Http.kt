package com.flixclusive.provider.app.skipit.source

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class Reply(val code: Int, val body: String) {
    val isSuccessful get() = code in 200..299
}

internal class Http(
    private val client: OkHttpClient =
        OkHttpClient
            .Builder()
            .callTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build(),
) {
    // Null means the service has nothing for this request.
    suspend fun get(url: HttpUrl): String? {
        val reply = send(Request.Builder().url(url).build())
        return when {
            reply.isSuccessful -> reply.body
            reply.code == 404 -> null
            else -> throw IOException("${url.host} answered HTTP ${reply.code}")
        }
    }

    suspend fun post(url: HttpUrl, json: JsonObject, headers: Map<String, String> = emptyMap()): Reply =
        send(
            Request
                .Builder()
                .url(url)
                .apply { headers.forEach { (name, value) -> header(name, value) } }
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .build(),
        )

    private suspend fun send(request: Request): Reply =
        withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { Reply(it.code, it.body.string()) }
        }
}

internal fun String.urlOf(path: String, vararg query: Pair<String, Any?>): HttpUrl =
    toHttpUrl()
        .newBuilder()
        .addPathSegments(path)
        .apply { query.forEach { (name, value) -> if (value != null) addQueryParameter(name, value.toString()) } }
        .build()
