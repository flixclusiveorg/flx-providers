package com.flixclusive.provider.app.skipit.player

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import com.flixclusive.core.util.log.warnLog

private val BUTTON_COLOR = 0xE6303030.toInt()

// Click listeners run outside SkipIt's coroutines, so an error there would reach the host.
internal inline fun guard(block: () -> Unit) {
    try {
        block()
    } catch (e: Throwable) {
        warnLog("[SkipIt] $e")
    }
}

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

internal fun Context.rounded(color: Int, radiusDp: Int = 8) =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

internal fun Context.label(content: String, sizeSp: Float = 14f) =
    TextView(this).apply {
        text = content
        textSize = sizeSp
        setTextColor(Color.WHITE)
    }

internal fun Context.button(content: String, isStrong: Boolean = false, onClick: () -> Unit) =
    label(content).apply {
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(9), dp(14), dp(9))
        style(isStrong)
        setOnClickListener { guard(onClick) }
    }

internal fun TextView.style(isStrong: Boolean) {
    background = context.rounded(if (isStrong) Color.WHITE else BUTTON_COLOR)
    setTextColor(if (isStrong) Color.BLACK else Color.WHITE)
}

internal fun View.setUsable(isUsable: Boolean) {
    alpha = if (isUsable) 1f else 0.4f
    enableAll(isUsable)
}

private fun View.enableAll(isUsable: Boolean) {
    isEnabled = isUsable
    if (this is ViewGroup) repeat(childCount) { getChildAt(it).enableAll(isUsable) }
}

internal fun Context.row(vararg children: View) =
    LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        children.forEachIndexed { index, child ->
            addView(
                child,
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { if (index > 0) marginStart = dp(8) },
            )
        }
    }
