package com.flixclusive.provider.app.nightjar.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.Player
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import strikt.api.expectThat
import strikt.assertions.isEqualTo
import strikt.assertions.isFalse
import strikt.assertions.isNull

@Suppress("unused")
private class FakeNav(private val viewModelStores: Map<String, ViewModelStore>) : ViewModel()

private class NavWithoutStores : ViewModel()

private class FakePlayerScreen(create: () -> Any) : ViewModel() {
    val player by lazy(create)
}

private class ScreenWithoutPlayer : ViewModel()

class HostPlayerLocatorTest {
    private val player = mockk<Player>()

    private fun storeOf(viewModel: ViewModel) = ViewModelStore().apply { put("key", viewModel) }

    private fun activityWith(vararg screens: ViewModel) =
        storeOf(FakeNav(screens.withIndex().associate { "${it.index}" to storeOf(it.value) }))

    private fun find(
        store: ViewModelStore,
        nav: Class<*> = FakeNav::class.java,
        screen: Class<*> = FakePlayerScreen::class.java,
    ) = HostPlayerLocator.findScreen(store, nav.name, screen.name)

    @Test
    fun `finds the player among other screens`() {
        val screen = FakePlayerScreen { player }.also { it.player }

        expectThat(find(activityWith(ScreenWithoutPlayer(), screen))).isEqualTo(player to screen)
    }

    @Test
    fun `never creates a player`() {
        var isCreated = false
        val store = activityWith(FakePlayerScreen { player.also { isCreated = true } })

        expectThat(find(store)).isNull()
        expectThat(isCreated).isFalse()
    }

    @Test
    fun `fails when a class, a field or the type changed`() {
        val screen = FakePlayerScreen { player }.also { it.player }

        expectThat(HostPlayerLocator.findScreen(activityWith(screen), FakeNav::class.java.name, "renamed")).isNull()
        assertThrows<NoSuchFieldException> { find(storeOf(NavWithoutStores()), nav = NavWithoutStores::class.java) }
        assertThrows<NoSuchFieldException> {
            find(activityWith(ScreenWithoutPlayer()), screen = ScreenWithoutPlayer::class.java)
        }
        assertThrows<ClassCastException> { find(activityWith(FakePlayerScreen { "not a player" }.also { it.player })) }
    }

    @Test
    fun `turns any failure into null`() {
        expectThat(HostPlayerLocator.locate()).isNull()
    }
}
