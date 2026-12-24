package com.flixclusive.provider.app.nightjar.player

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.ImageView
import android.widget.TextView
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.provider.app.nightjar.ui.Brand
import com.flixclusive.provider.app.nightjar.ui.IconDrawable
import com.flixclusive.provider.app.nightjar.ui.PartyIcon

internal const val TOUCH_TARGET_DP = 48
internal const val ENTER_MS = 350L
internal const val EXIT_MS = 200L

// Material 3 "emphasized" easing: arrive gently, leave quickly.
internal val enterEasing = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
internal val exitEasing = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)

internal val mediumFont: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

// Click listeners run outside Nightjar's coroutines, so an error there would reach the host.
internal inline fun guard(block: () -> Unit) {
    try {
        block()
    } catch (e: Throwable) {
        warnLog("[Nightjar] $e")
    }
}

internal fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

internal fun Context.rounded(color: Int, radiusDp: Int) =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

internal fun pressable(shape: Drawable, rippleColor: Int): Drawable =
    RippleDrawable(ColorStateList.valueOf(rippleColor and 0xFFFFFF or 0x33000000), shape, null)

internal fun Context.icon(icon: PartyIcon, color: Int = Brand.text, sizeDp: Int = 24) = IconDrawable(icon, color, dp(sizeDp))

internal fun Context.label(content: String, sizeSp: Float = 14f, color: Int = Brand.text) =
    TextView(this).apply {
        text = content
        textSize = sizeSp
        setTextColor(color)
    }

internal fun Context.emojiButton(emoji: String, onClick: () -> Unit) =
    label(emoji, sizeSp = 24f).apply {
        gravity = Gravity.CENTER
        contentDescription = "React $emoji"
        background = pressable(rounded(Color.TRANSPARENT, TOUCH_TARGET_DP / 2), Brand.accent)
        setOnClickListener {
            guard {
                onClick()
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                scaleX = 1.45f
                scaleY = 1.45f
                animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(ENTER_MS).setInterpolator(OvershootInterpolator(2f))
            }
        }
    }

internal fun Context.iconButton(icon: PartyIcon, description: String, onClick: () -> Unit) =
    ImageView(this).apply {
        scaleType = ImageView.ScaleType.CENTER
        look(icon, description)
        setOnClickListener { guard(onClick) }
    }

internal fun ImageView.look(icon: PartyIcon, description: String, color: Int = Brand.text, fill: Int = Color.TRANSPARENT) {
    setImageDrawable(context.icon(icon, color))
    // The mask keeps a transparent button's ripple round.
    val round = context.rounded(Color.WHITE, TOUCH_TARGET_DP / 2)
    background =
        RippleDrawable(ColorStateList.valueOf(color and 0xFFFFFF or 0x33000000), context.rounded(fill, TOUCH_TARGET_DP / 2), round)
    contentDescription = description
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) tooltipText = description
}

/** A short message beside the bubble. Fades in and out. */
internal class NoteView(context: Context) : TextView(context) {
    private var shown: String? = null

    init {
        textSize = 13f
        typeface = mediumFont
        maxWidth = context.dp(280)
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(Brand.text)
        setPadding(context.dp(10), context.dp(8), context.dp(14), context.dp(8))
        compoundDrawablePadding = context.dp(8)
        background = context.rounded(Brand.chip and 0xFFFFFF or 0xF0000000.toInt(), radiusDp = 18)
        visibility = GONE
    }

    fun show(content: String?, icon: PartyIcon?) {
        if (content == shown) return
        val wasShown = shown != null
        shown = content
        animate().cancel()
        if (content == null) {
            animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).setDuration(EXIT_MS).setInterpolator(exitEasing)
                .withEndAction { visibility = GONE }
            return
        }

        text = content
        setCompoundDrawablesRelativeWithIntrinsicBounds(icon?.let { context.icon(it, Brand.accent, sizeDp = 18) }, null, null, null)
        if (!wasShown) {
            visibility = VISIBLE
            alpha = 0f
            scaleX = 0.9f
            scaleY = 0.9f
        }
        animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ENTER_MS).setInterpolator(enterEasing).withEndAction(null)
    }
}
