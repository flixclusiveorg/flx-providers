package com.flixclusive.provider.app.nightjar.title

import android.app.Activity
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import com.flixclusive.model.media.MediaMetadata
import com.flixclusive.model.media.common.tv.Episode
import com.flixclusive.provider.ProviderPlugin
import com.flixclusive.provider.app.nightjar.callSuspend
import com.flixclusive.provider.app.nightjar.get
import com.flixclusive.provider.app.nightjar.read
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

private const val APP_VIEW_MODEL = "com.flixclusive.mobile.MobileAppViewModel"
private const val NAV_IMPL = "androidx.navigation.internal.NavControllerImpl"
private const val LINKS_SHEET = "com.ramcosta.composedestinations.generated.media.destinations.MediaLinksBottomSheetDestination"
private val openingRoutes = listOf("media/media_links_bottom_sheet", "player/")

internal class InstalledPlugin(
    val id: String,
    val plugin: ProviderPlugin,
    val canMatch: Boolean,
    val hasMetadata: Boolean,
)

// The parts of the app that no provider API offers. Every call can throw after an app update.
internal class HostApp(private val activity: Activity) {
    private val nav: Any = findNav()

    val isOpening: Boolean
        get() {
            val route = nav.get("getCurrentDestination")?.get("getRoute") as String?
            return openingRoutes.any { route?.startsWith(it) == true }
        }

    fun closePlayer() {
        nav.get("popBackStack")
    }

    /** Opens the sheet that finds links and then starts the player, as if the user had pressed play. */
    fun play(media: MediaMetadata, episode: Episode?) {
        val sheet = Class.forName(LINKS_SHEET)
        val direction =
            sheet
                .getMethod("invoke", MediaMetadata::class.java, Episode::class.java)
                .invoke(sheet.getField("INSTANCE").get(null), media, episode)!!
        nav.javaClass.getMethod("navigate", String::class.java).invoke(nav, direction.get("getRoute"))
    }

    suspend fun plugins(): List<InstalledPlugin> {
        val store = (activity as ViewModelStoreOwner).viewModelStore
        val app: ViewModel = store.keys().firstNotNullOf { key -> store.get(key)?.takeIf { it.javaClass.name == APP_VIEW_MODEL } }
        val users = app.read("userSessionDataStore")!!
        val repository = app.read("initializeProviders")!!.read("providerRepository")!!

        val user = (users.get("getCurrentUserId") as Flow<*>).filterNotNull().first()
        val installed = repository.callSuspend("getProviders", user) as List<*>

        return installed.mapNotNull { provider ->
            InstalledPlugin(
                id = provider!!.get("getId") as String,
                plugin = provider.get("getPlugin") as ProviderPlugin? ?: return@mapNotNull null,
                canMatch = provider.get("isCrossMatchEnabled") as Boolean,
                hasMetadata = provider.get("isMetadataEnabled") as Boolean,
            )
        }
    }

    // The navigation controller watches the activity's lifecycle, which is the only way to it from outside.
    private fun findNav(): Any {
        val observers = (activity as LifecycleOwner).lifecycle.read("observerMap") as Iterable<*>
        return observers.firstNotNullOf { entry ->
            val observer = (entry as Map.Entry<*, *>).key!!
            observer.javaClass.declaredFields
                .firstOrNull { it.type.name == NAV_IMPL }
                ?.apply { isAccessible = true }
                ?.get(observer)
                ?.get("getNavController")
        }
    }
}
