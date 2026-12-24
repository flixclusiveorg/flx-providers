package com.flixclusive.provider.app.nightjar.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

internal const val DEPLOY_URL =
    "https://deploy.workers.cloudflare.com/?url=" +
        "https://github.com/flixclusiveorg/flx-providers/tree/main/providers/Nightjar/relay"

internal object PrefsKey {
    const val NAME = "nightjar_prefs_name"
    const val RELAY = "nightjar_prefs_relay"
    const val SHARE_LINK = "nightjar_prefs_share_link"
    const val SOUND = "nightjar_prefs_sound"
    const val REACTIONS = "nightjar_prefs_reactions"
    const val LAST_PARTY = "nightjar_prefs_last_party"
    const val LAST_INVITE = "nightjar_prefs_last_invite"
}

internal val client by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build() }

internal suspend fun isRelay(address: String): Boolean =
    withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url("https://$address/").build()).execute().use {
                it.isSuccessful && it.peekBody(200).string().contains("\"nightjar\"")
            }
        } catch (_: IOException) {
            false
        }
    }
