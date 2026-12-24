package com.flixclusive.provider.app.nightjar.player

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import com.flixclusive.provider.app.nightjar.ui.Brand

private const val OPEN_MS = 3_000L
private const val STAGGER_MS = 45L

/** The user's reactions beside the bubble. Closes by itself. */
@SuppressLint("ViewConstructor")
internal class ReactionPill(
    context: Context,
    private val onReact: (String) -> Unit,
    private val onToggled: (Boolean) -> Unit,
) : LinearLayout(context) {
    private val close = Runnable { guard { close() } }

    var isOpen = false
        private set

    init {
        visibility = GONE
        setPadding(context.dp(6), context.dp(2), context.dp(6), context.dp(2))
        background = context.rounded(Brand.chip, radiusDp = 26)
        elevation = context.dp(6).toFloat()
    }

    fun open(emojis: List<String>, isFromLeft: Boolean) {
        if (emojis.isEmpty()) return
        isOpen = true
        removeAllViews()
        emojis.forEach { addView(reactionButton(it), LayoutParams(context.dp(TOUCH_TARGET_DP), context.dp(TOUCH_TARGET_DP))) }

        measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        pivotX = if (isFromLeft) 0f else measuredWidth.toFloat()
        pivotY = measuredHeight / 2f
        visibility = VISIBLE
        alpha = 0f
        scaleX = 0.3f
        scaleY = 0.6f
        animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ENTER_MS).setInterpolator(enterEasing).withEndAction(null)

        // Each one pops up in turn, the one next to the bubble first.
        for (i in 0 until childCount) {
            val view = getChildAt(if (isFromLeft) i else childCount - 1 - i)
            view.scaleX = 0f
            view.scaleY = 0f
            view.animate().scaleX(1f).scaleY(1f).setStartDelay(i * STAGGER_MS).setDuration(ENTER_MS)
                .setInterpolator(OvershootInterpolator(2.5f))
        }
        stayOpen()
        onToggled(isOpen)
    }

    // Counts from the moment the finger is off the bubble.
    fun stayOpen() {
        removeCallbacks(close)
        if (isOpen) postDelayed(close, OPEN_MS)
    }

    fun close() {
        removeCallbacks(close)
        if (!isOpen) return
        isOpen = false
        animate().alpha(0f).scaleX(0.3f).scaleY(0.6f).setDuration(EXIT_MS).setInterpolator(exitEasing).withEndAction { visibility = GONE }
        onToggled(isOpen)
    }

    private fun reactionButton(emoji: String) =
        context.emojiButton(emoji) {
            if (!isOpen) return@emojiButton
            onReact(emoji)
            stayOpen()
        }.apply { gravity = Gravity.CENTER }
}
