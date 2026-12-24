package com.flixclusive.provider.app.dummy

import android.content.Context
import com.flixclusive.provider.FlixclusiveProvider
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.capability.MediaLinkProviderApi
import com.flixclusive.provider.capability.MediaMetadataProviderApi
import com.flixclusive.provider.capability.SearchProviderApi

@FlixclusiveProvider
class DummyPlugin : ProviderPlugin() {
    private val api by lazy { DummyApi(manifest.id) }

    override suspend fun getSearchApi(context: Context): SearchProviderApi = api

    override suspend fun getMetadataApi(context: Context): MediaMetadataProviderApi = api

    override suspend fun getMediaLinkApi(context: Context): MediaLinkProviderApi = api
}
