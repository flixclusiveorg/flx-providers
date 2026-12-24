package com.flixclusive.provider.app.nightjar.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers.Companion.toHeaders
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

// In Base64 it still fits in one message to the relay.
private const val MAX_BYTES = 700_000L

private val client by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build() }

/** The others can hold an account, which is none of a subtitle site's business. */
internal fun Map<String, String>.forSubtitles() = filterKeys { it.lowercase() in setOf("origin", "referer", "user-agent") }

/** The file in Base64. Null when it does not load or is too large. */
internal suspend fun readSubtitle(url: String, headers: Map<String, String>): String? =
    withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).headers(headers.toHeaders()).build()).execute().use { response ->
                val source = response.body?.source()?.takeIf { response.isSuccessful } ?: return@use null
                if (source.request(MAX_BYTES + 1)) null else source.readByteString().base64()
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
