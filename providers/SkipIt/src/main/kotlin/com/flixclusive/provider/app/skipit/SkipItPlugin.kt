package com.flixclusive.provider.app.skipit

import android.content.Context
import androidx.compose.runtime.Composable
import com.flixclusive.provider.FlixclusiveProvider
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.app.skipit.player.SkipController
import com.flixclusive.provider.app.skipit.settings.PrefsKey
import com.flixclusive.provider.app.skipit.settings.SkipItSettingsScreen
import com.flixclusive.provider.app.skipit.settings.aniSkipSubmitterId
import com.flixclusive.provider.app.skipit.source.AniSkip
import com.flixclusive.provider.app.skipit.source.Http
import com.flixclusive.provider.app.skipit.source.IntroDb
import com.flixclusive.provider.app.skipit.source.MalIdResolver
import com.flixclusive.provider.app.skipit.source.SegmentRepository
import com.flixclusive.provider.app.skipit.source.TheIntroDb
import com.flixclusive.provider.app.skipit.submit.AniSkipSubmitter
import com.flixclusive.provider.app.skipit.submit.IntroDbSubmitter
import com.flixclusive.provider.app.skipit.submit.TheIntroDbSubmitter
import com.flixclusive.provider.app.skipit.tracker.SkipItTracker
import com.flixclusive.provider.capability.TrackerProviderApi
import com.flixclusive.provider.extensions.getString

@FlixclusiveProvider
class SkipItPlugin : ProviderPlugin() {
    private val http by lazy { Http() }
    private val malIds by lazy { MalIdResolver(http) }

    private val controller by lazy {
        SkipController(
            settings = settings,
            repository = SegmentRepository(listOf(AniSkip(http, malIds), TheIntroDb(http), IntroDb(http))),
            submitters =
                listOf(
                    TheIntroDbSubmitter(http, { settings.getString(PrefsKey.THEINTRODB_KEY, null) }),
                    IntroDbSubmitter(http, { settings.getString(PrefsKey.INTRODB_KEY, null) }),
                    AniSkipSubmitter(http, malIds, { settings.aniSkipSubmitterId() }),
                ),
        )
    }

    private val tracker by lazy { SkipItTracker(controller::onScrobble) }

    override suspend fun getTrackerApi(context: Context): TrackerProviderApi = tracker

    override suspend fun onUnload(context: Context) = controller.close()

    @Composable
    override fun SettingsScreen() = SkipItSettingsScreen(settings)
}
