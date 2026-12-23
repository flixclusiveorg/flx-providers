package com.flixclusive.provider.app.nightjar.player

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.inspector.WindowInspector
import androidx.annotation.MainThread
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.media3.common.Player
import com.flixclusive.core.util.log.warnLog
import java.util.concurrent.atomic.AtomicBoolean

internal object HostPlayerLocator {
    private const val NAV_VIEW_MODEL = "androidx.navigation.NavControllerViewModel"
    private const val NAV_STORES_FIELD = "viewModelStores"
    private const val PLAYER_VIEW_MODEL = "com.flixclusive.feature.mobile.player.PlayerScreenViewModel"
    private const val PLAYER_FIELD = "player\$delegate"

    private val warned = AtomicBoolean(false)

    // Null whenever the player screen is closed, so only an unexpected failure is logged.
    @MainThread
    fun locate(): HostScreen? =
        try {
            findActivities().ifEmpty { error("no activity window") }.firstNotNullOfOrNull { activity ->
                findScreen((activity as ViewModelStoreOwner).viewModelStore)?.let { (player, viewModel) ->
                    HostScreen(activity, player, viewModel)
                }
            }
        } catch (e: Throwable) {
            if (warned.compareAndSet(false, true)) warnLog("[Nightjar] Player not reachable: $e")
            null
        }

    fun findScreen(
        activityStore: ViewModelStore,
        navClass: String = NAV_VIEW_MODEL,
        playerClass: String = PLAYER_VIEW_MODEL,
    ): Pair<Player, ViewModel>? =
        activityStore.viewModels()
            .filter { it.javaClass.name == navClass }
            .flatMap { (it.readField(NAV_STORES_FIELD) as Map<*, *>).values }
            .filterIsInstance<ViewModelStore>()
            .flatMap { it.viewModels() }
            .filter { it.javaClass.name == playerClass }
            .mapNotNull { screen ->
                // Reading an uninitialised delegate would build a second player on the host's behalf.
                val player = (screen.readField(PLAYER_FIELD) as Lazy<*>).takeIf { it.isInitialized() }?.value
                player?.let { it as Player to screen }
            }.lastOrNull()

    fun resumedActivity(): Activity? =
        findActivities().firstOrNull { (it as LifecycleOwner).lifecycle.currentState == Lifecycle.State.RESUMED }

    // Opening the app from the launcher during picture-in-picture leaves a stopped copy behind.
    private fun findActivities(): List<Activity> =
        windowViews()
            .mapNotNull { it.findViewTreeViewModelStoreOwner() as? Activity }
            .distinct()
            .sortedByDescending { (it as LifecycleOwner).lifecycle.currentState }

    private fun windowViews(): List<View> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return WindowInspector.getGlobalWindowViews()

        val windows = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)!!
        return (windows.readField("mViews") as List<*>).filterIsInstance<View>()
    }

    private fun ViewModelStore.viewModels(): List<ViewModel> = keys().mapNotNull { get(it) }

    private fun Any.readField(name: String): Any? =
        javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)
}
