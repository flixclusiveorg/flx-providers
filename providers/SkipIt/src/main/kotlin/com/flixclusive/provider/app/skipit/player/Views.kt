package com.flixclusive.provider.app.skipit.player

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.StateListAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import com.flixclusive.core.util.log.warnLog

private val BUTTON_COLOR = 0xE6303030.toInt()
private const val FADE_IN_MS = 600L
private const val FADE_OUT_MS = 450L
private const val PRESS_MS = 150L
private const val PRESSED_SCALE = 0.94f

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

internal fun <T : View> T.fadeable() =
    apply {
        visibility = View.GONE
        alpha = 0f
        isEnabled = false
        stateListAnimator =
            StateListAnimator().apply {
                addState(intArrayOf(android.R.attr.state_pressed), scaleTo(PRESSED_SCALE))
                addState(intArrayOf(), scaleTo(1f))
            }
    }

// isEnabled holds the target, so that repeated calls don't restart the fade and a fading button can't be tapped.
internal fun View.fade(isShown: Boolean) {
    if (isEnabled == isShown) return
    isEnabled = isShown

    animate().cancel()
    val fade = animate().setInterpolator(AccelerateDecelerateInterpolator())
    if (isShown) {
        visibility = View.VISIBLE
        fade.alpha(1f).setDuration(FADE_IN_MS)
    } else {
        fade.alpha(0f).setDuration(FADE_OUT_MS).withEndAction { visibility = View.GONE }
    }
}

private fun View.scaleTo(scale: Float) =
    ObjectAnimator
        .ofPropertyValuesHolder(
            this,
            PropertyValuesHolder.ofFloat(View.SCALE_X, scale),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, scale),
        ).setDuration(PRESS_MS)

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
