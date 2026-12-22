package com.flixclusive.provider.app.skipit.ui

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

// Shared by the Compose settings and the plain views in the player.
internal object Brand {
    val accent = 0xFFFF9D5C.toInt()
    val onAccent = 0xFF3A1700.toInt()
    val surface = 0xFF17110E.toInt()
    val chip = 0xFF2E2420.toInt()
    val text = 0xFFF5E9E2.toInt()
    val mutedText = 0xFFC9B5AA.toInt()
    val error = 0xFFFFB4AB.toInt()
}

private val darkColors =
    darkColorScheme(
        primary = Color(Brand.accent),
        onPrimary = Color(Brand.onAccent),
        background = Color(0xFF100B09),
        onBackground = Color(Brand.text),
        surface = Color(0xFF100B09),
        onSurface = Color(Brand.text),
        onSurfaceVariant = Color(Brand.mutedText),
        surfaceContainerLow = Color(Brand.surface),
        surfaceContainerHighest = Color(Brand.chip),
        outline = Color(0xFF8F7B71),
        error = Color(Brand.error),
    )

private val lightColors =
    lightColorScheme(
        primary = Color(0xFFA14A0A),
        onPrimary = Color.White,
        background = Color(0xFFFFF8F5),
        onBackground = Color(0xFF231914),
        surface = Color(0xFFFFF8F5),
        onSurface = Color(0xFF231914),
        onSurfaceVariant = Color(0xFF53433B),
        surfaceContainerLow = Color(0xFFFFEFE7),
        surfaceContainerHighest = Color(0xFFF3DED3),
        outline = Color(0xFF85736A),
    )

@Composable
internal fun SkipItTheme(content: @Composable () -> Unit) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    MaterialTheme(
        colorScheme = if (isDark) darkColors else lightColors,
        typography = MaterialTheme.typography,
        shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
        content = content,
    )
}

private val vectors = mutableMapOf<SkipItIcon, ImageVector>()

internal val SkipItIcon.vector: ImageVector
    get() =
        vectors.getOrPut(this) {
            ImageVector
                .Builder(name, 24.dp, 24.dp, ICON_BOX, ICON_BOX)
                .addGroup(translationY = ICON_BOX)
                .addPath(addPathNodes(pathData), fill = SolidColor(Color.Black))
                .clearGroup()
                .build()
        }
