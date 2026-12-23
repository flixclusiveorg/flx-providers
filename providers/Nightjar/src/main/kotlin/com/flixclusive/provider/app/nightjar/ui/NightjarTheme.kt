package com.flixclusive.provider.app.nightjar.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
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

private val lightColors =
    lightColorScheme(
        primary = Color(0xFF5B3FC4),
        onPrimary = Color.White,
        background = Color(0xFFFBF9FF),
        onBackground = Color(0xFF1B1824),
        surface = Color(0xFFFBF9FF),
        onSurface = Color(0xFF1B1824),
        onSurfaceVariant = Color(0xFF494458),
        surfaceContainerLow = Color(0xFFF2EEFC),
        surfaceContainerHighest = Color(0xFFE2DBF5),
        outline = Color(0xFF79738A),
    )

@Composable
internal fun NightjarTheme(content: @Composable () -> Unit) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    MaterialTheme(
        colorScheme = if (isDark) darkColors else lightColors,
        typography = MaterialTheme.typography,
        shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
        content = content,
    )
}

internal val infoIcon by lazy { PartyIcon.INFO.toVector() }

private fun PartyIcon.toVector(): ImageVector =
    ImageVector
        .Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
        .build()
