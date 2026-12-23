package com.flixclusive.provider.app.skipit.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.TextView
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import com.flixclusive.provider.app.skipit.ui.Brand
import com.flixclusive.provider.app.skipit.ui.ICON_BOX
import com.flixclusive.provider.app.skipit.ui.SkipItIcon

private class IconDrawable(icon: SkipItIcon, color: Int) : Drawable() {
    private val path = PathParser().parsePathString(icon.pathData).toPath().asAndroidPath()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    override fun draw(canvas: Canvas) {
        val saved = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.bottom.toFloat())
        canvas.scale(bounds.width() / ICON_BOX, bounds.height() / ICON_BOX)
        canvas.drawPath(path, paint)
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

// A round icon, or a pill when there is text next to it.
internal fun Context.chip(
    icon: SkipItIcon,
    description: String,
    content: String = "",
    isOn: Boolean = false,
    onClick: () -> Unit,
) = TextView(this).apply {
    val color = if (isOn) Brand.onAccent else Brand.text
    val side = dp(if (content.isEmpty()) 9 else 14)
    text = content
    textSize = 14f
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
    gravity = Gravity.CENTER_VERTICAL
    setTextColor(color)
    setPadding(side, dp(9), side, dp(9))
    compoundDrawablePadding = if (content.isEmpty()) 0 else dp(8)
    setCompoundDrawablesRelative(IconDrawable(icon, color).apply { setBounds(0, 0, dp(22), dp(22)) }, null, null, null)
    background = rounded(if (isOn) Brand.accent else Brand.chip, radiusDp = 20)
    contentDescription = description
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) tooltipText = description
    isSelected = isOn
    setOnClickListener { guard(onClick) }
}

internal fun Context.handle() =
    View(this).apply { background = rounded(Brand.mutedText, radiusDp = 2) }
