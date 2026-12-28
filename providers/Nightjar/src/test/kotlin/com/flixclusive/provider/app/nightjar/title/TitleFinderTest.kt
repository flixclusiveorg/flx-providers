package com.flixclusive.provider.app.nightjar.title

import com.flixclusive.model.media.PartialMedia
import com.flixclusive.model.media.Show
import com.flixclusive.model.media.common.tv.Season
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.app.nightjar.episode
import com.flixclusive.provider.app.nightjar.movie
import com.flixclusive.provider.app.nightjar.room.PartyMedia
import com.flixclusive.provider.capability.CrossMatchProviderApi
import com.flixclusive.provider.capability.MediaMetadataProviderApi
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import strikt.api.expectThat
import strikt.assertions.isA
import strikt.assertions.isEqualTo
import strikt.assertions.isNotNull
import strikt.assertions.isNull

class TitleFinderTest {
    private val finder = TitleFinder(mockk(relaxed = true), "own")
    private val target = episode(2).copy(mediaId = "dark", providerId = "host")

    private fun found(by: String, target: PartyMedia = this.target) = RoomTitles.own(target, by) as Show

    private fun plugin(id: String, metadata: MediaMetadataProviderApi? = null, match: CrossMatchProviderApi? = null): InstalledPlugin {
        val plugin = mockk<ProviderPlugin>(relaxed = true)
        coEvery { plugin.getMetadataApi(any()) } returns metadata
        coEvery { plugin.getCrossMatchApi(any()) } returns match
        return InstalledPlugin(id, plugin, canMatch = match != null, hasMetadata = metadata != null)
    }

    private fun matcher(show: Show?) = mockk<CrossMatchProviderApi> {
        coEvery { getById(any(), any()) } returns show
        coEvery { getByFuzzy(any()) } returns null
    }

    @Test
    fun `prefers the provider the host used`() = runTest {
        val metadata = mockk<MediaMetadataProviderApi> { coEvery { getShow(any()) } returns found("host") }
        val title = finder.find(target, listOf(plugin("tmdb", match = matcher(found("tmdb"))), plugin("host", metadata)))
        expectThat(title).isNotNull().get { media.providerId to episode?.number }.isEqualTo("host" to 2)
    }

    @Test
    fun `tries the next provider when one fails or knows another title`() = runTest {
        val broken = mockk<MediaMetadataProviderApi> { coEvery { getShow(any()) } throws IllegalStateException() }
        val wrong = matcher(found("wrong", episode(2, ids = mapOf("TMDB" to "1"))))
        val installed = listOf(plugin("host", broken), plugin("wrong", match = wrong), plugin("tmdb", match = matcher(found("tmdb"))))
        expectThat(finder.find(target, installed)?.media?.providerId).isEqualTo("tmdb")
    }

    @Test
    fun `loads a season that only has a summary`() = runTest {
        val full = found("tmdb").seasons.single() as Season.Full
        val show = found("tmdb").copy(seasons = listOf(Season.Partial("s1", 1, true, 3)))
        val metadata = mockk<MediaMetadataProviderApi> { coEvery { getSeason(any(), any()) } returns full }
        expectThat(finder.find(target, listOf(plugin("tmdb", metadata, matcher(show))))?.episode?.number).isEqualTo(2)
    }

    @Test
    fun `finds nothing without a provider that knows the title, or in itself`() = runTest {
        expectThat(finder.find(target, listOf(plugin("a", match = matcher(null)), plugin("own", match = matcher(found("own")))))).isNull()
        expectThat(finder.find(movie("Dune"), emptyList())).isNull()
    }

    @Test
    fun `leaves the seasons out when the app can load them again`() = runTest {
        val show = found("host").copy(customProperties = mapOf("addon" to "one"))
        val metadata = mockk<MediaMetadataProviderApi> { coEvery { getShow(any()) } returns show }
        expectThat(finder.find(target, listOf(plugin("host", metadata)))?.media).isA<PartialMedia>().and {
            get { id }.isEqualTo(show.id)
            get { providerId }.isEqualTo("host")
            get { externalIds }.isEqualTo(show.externalIds)
            get { customProperties }.isEqualTo(show.customProperties)
        }
    }

    @Test
    fun `keeps the seasons when the app cannot load them again`() = runTest {
        val show = found("tmdb")
        expectThat(finder.find(target, listOf(plugin("tmdb", match = matcher(show))))?.media).isA<Show>().get { seasons }.isEqualTo(show.seasons)
    }
}
