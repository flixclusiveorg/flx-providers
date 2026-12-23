package com.flixclusive.provider.app.skipit.player

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.inspector.WindowInspector
import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.media3.common.Player
import com.flixclusive.core.util.log.warnLog
import java.util.concurrent.atomic.AtomicBoolean

internal class HostPlayer(
    val activity: Activity,
    val player: Player,
)

internal object HostPlayerLocator {
    private const val NAV_VIEW_MODEL = "androidx.navigation.NavControllerViewModel"
    private const val NAV_STORES_FIELD = "viewModelStores"
    private const val PLAYER_VIEW_MODEL = "com.flixclusive.feature.mobile.player.PlayerScreenViewModel"
    private const val PLAYER_FIELD = "player\$delegate"

    private val warned = AtomicBoolean(false)

    // Pass isExpected only while something must be playing, so that leaving the player logs nothing.
    @MainThread
    fun locate(isExpected: Boolean = false): HostPlayer? =
        try {
            val activity = findActivity() ?: error("no activity window")
            HostPlayer(activity, findPlayer((activity as ViewModelStoreOwner).viewModelStore))
        } catch (e: Throwable) {
            if (isExpected && warned.compareAndSet(false, true)) warnLog("[SkipIt] Player not reachable, skipping is off: $e")
            null
        }

    fun findPlayer(
        activityStore: ViewModelStore,
        navClass: String = NAV_VIEW_MODEL,
        playerClass: String = PLAYER_VIEW_MODEL,
    ): Player {
        val stores =
            activityStore.viewModels()
                .filter { it.javaClass.name == navClass }
                .flatMap { (it.readField(NAV_STORES_FIELD) as Map<*, *>).values }
                .filterIsInstance<ViewModelStore>()

        val delegates =
            stores
                .flatMap { it.viewModels() }
                .filter { it.javaClass.name == playerClass }
                .map { it.readField(PLAYER_FIELD) as Lazy<*> }

        // Reading an uninitialised delegate would build a second player on the host's behalf.
        return delegates.lastOrNull { it.isInitialized() }?.value as? Player
            ?: error("no running player in ${stores.size} screens")
    }

    private fun findActivity(): Activity? =
        windowViews().firstNotNullOfOrNull { it.findViewTreeViewModelStoreOwner() as? Activity }

    private fun windowViews(): List<View> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return WindowInspector.getGlobalWindowViews()

        val windows = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)!!
        return (windows.readField("mViews") as List<*>).filterIsInstance<View>()
    }

    private fun ViewModelStore.viewModels(): List<ViewModel> = keys().mapNotNull { get(it) }

    private fun Any.readField(name: String): Any? =
        javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)
}
