package com.flixclusive.provider.app.nightjar.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal const val ICON_URL = "https://i.imgur.com/1EOOWvn.png"

// Shared by the Compose settings and the plain views in the player.
internal object Brand {
    val accent = 0xFFB9A7FF.toInt()
    val onAccent = 0xFF21105C.toInt()
    val surface = 0xFF13111A.toInt()
    val chip = 0xFF292536.toInt()
    val container = 0xFF45358A.toInt()
    val onContainer = 0xFFE5DEFF.toInt()
    val text = 0xFFEAE6F5.toInt()
    val mutedText = 0xFFB6AFC9.toInt()
    val error = 0xFFFFB4AB.toInt()
    val errorContainer = 0xFF93000A.toInt()
    val onErrorContainer = 0xFFFFDAD6.toInt()
}

private val darkColors =
    darkColorScheme(
        primary = Color(Brand.accent),
        onPrimary = Color(Brand.onAccent),
        background = Color(0xFF0C0A11),
        onBackground = Color(Brand.text),
        surface = Color(0xFF0C0A11),
        onSurface = Color(Brand.text),
        onSurfaceVariant = Color(Brand.mutedText),
        surfaceContainerLow = Color(Brand.surface),
        surfaceContainerHighest = Color(Brand.chip),
        outline = Color(0xFF7C7591),
        error = Color(Brand.error),
    )

/** The look of the web page. It is dark there as well, whatever the app's theme is. */
@Composable
internal fun NightjarTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = darkColors, typography = MaterialTheme.typography) {
        CompositionLocalProvider(LocalContentColor provides darkColors.onSurface, content = content)
    }

private val vectors = mutableMapOf<PartyIcon, ImageVector>()

internal val PartyIcon.vector: ImageVector
    get() =
        vectors.getOrPut(this) {
            ImageVector
                .Builder(name, 24.dp, 24.dp, 24f, 24f)
                .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
                .build()
        }
