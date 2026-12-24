package com.flixclusive.provider.app.nightjar.player

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.graphics.Insets
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.ImageRequest
import com.flixclusive.provider.app.nightjar.ui.Brand
import com.flixclusive.provider.app.nightjar.ui.ICON_URL
import com.flixclusive.provider.app.nightjar.ui.PartyIcon
import kotlin.math.hypot

private const val SIZE_DP = 52
private const val ICON_DP = 36
private const val EDGE_DP = 20
private const val FIRST_TOP_DP = 60
private const val FIRST_UPRIGHT_FRACTION = 0.7f
private const val HELD_SCALE = 1.15f
private const val SNAP_MS = 380L
private const val IDLE_MS = 4_000L
private const val IDLE_ALPHA = 0.55f

// Where it was left, so the next episode's player shows it in the same place.
private class Spot(var isOnLeft: Boolean, var heightFraction: Float?)

private val sidewaysSpot = Spot(isOnLeft = true, heightFraction = null)

// The app's own screens have their back button at the top left.
private val uprightSpot = Spot(isOnLeft = false, heightFraction = FIRST_UPRIGHT_FRACTION)

/** Tap to open. Hold for the reactions, or to pick it up and drag. It settles at the nearest side. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class PartyBubble(
    context: Context,
    private val onMoved: () -> Unit,
    private val onHeld: () -> Unit,
    private val onDragged: () -> Unit,
    private val onLetGo: () -> Unit,
) : FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val badge =
        context.label("", sizeSp = 11f, color = Brand.onAccent).apply {
            typeface = mediumFont
            gravity = Gravity.CENTER
            minWidth = context.dp(18)
            setPadding(context.dp(5), 0, context.dp(5), 0)
            background = context.rounded(Brand.accent, radiusDp = 9)
            scaleX = 0f
            scaleY = 0f
        }

    private val cross =
        ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER
            setImageDrawable(context.icon(PartyIcon.CLOSE, sizeDp = 26))
            background = context.rounded(Brand.chip, SIZE_DP / 2)
            elevation = context.dp(6).toFloat()
            alpha = 0f
            rotation = -90f
        }

    private var isCross = false
    private var unread = 0
    private var isHidden = false
    private var isPlaced = false
    private var isMoved = false
    private var isDragged = false
    private var bars = Insets.NONE
    private var downX = 0f
    private var downY = 0f
    private var grabX = 0f
    private var grabY = 0f

    private val pickUp = Runnable { guard { hold() } }
    private val dim = Runnable { if (unread == 0 && !isHidden && !isHeld && !isCross) animate().alpha(IDLE_ALPHA).setDuration(ENTER_MS) }

    var isHeld = false
        private set
    val isLeft get() = spot.isOnLeft

    private val spot get() = (parent as? View).let { if (it != null && it.height > it.width) uprightSpot else sidewaysSpot }

    init {
        val face =
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER
                setImageDrawable(context.icon(PartyIcon.GROUP, Brand.accent, sizeDp = 26))
                background = pressable(context.rounded(Brand.chip, SIZE_DP / 2), Brand.accent)
                elevation = context.dp(6).toFloat()
            }
        // The people icon stays when the image cannot load.
        guard {
            val bird = ImageRequest.Builder(context).data(ICON_URL).size(context.dp(ICON_DP)).target { face.setImageDrawable(it.asDrawable(resources)) }
            context.imageLoader.enqueue(bird.build())
        }
        clipChildren = false
        clipToPadding = false
        addView(face, LayoutParams(context.dp(SIZE_DP), context.dp(SIZE_DP)))
        addView(cross, LayoutParams(context.dp(SIZE_DP), context.dp(SIZE_DP)))
        addView(badge, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(18), Gravity.TOP or Gravity.END))
        badge.elevation = context.dp(7).toFloat()

        contentDescription = "Party chat"
        isClickable = true
        isFocusable = true
        alpha = 0f
        scaleX = 0f
        scaleY = 0f
        setOnTouchListener { _, event ->
            guard { onTouch(event) }
            true
        }
    }

    fun fit(bars: Insets) {
        if (bars == this.bars) return
        this.bars = bars
        place()
    }

    fun place(isAnimated: Boolean = false) {
        val area = parent as View? ?: return
        if (area.width == 0 || width == 0 || isHeld) return
        val edge = context.dp(EDGE_DP).toFloat()
        val spareY = (area.height - height).toFloat()
        val toX = if (spot.isOnLeft) edge + bars.left else area.width - width - edge - bars.right
        val top = edge + bars.top
        val toY =
            ((spot.heightFraction ?: (context.dp(FIRST_TOP_DP) / spareY)) * spareY)
                .coerceIn(top, (spareY - edge - bars.bottom).coerceAtLeast(top))
        if (isAnimated) {
            animate().x(toX).y(toY).scaleX(1f).scaleY(1f).setDuration(SNAP_MS).setInterpolator(OvershootInterpolator(1.1f))
                .withEndAction { onMoved() }
        } else {
            x = toX
            y = toY
            onMoved()
        }
        if (!isPlaced) {
            isPlaced = true
            setHidden(isHidden)
        }
    }

    fun setHidden(hidden: Boolean) {
        isHidden = hidden
        val size = if (hidden) 0f else 1f
        isEnabled = !hidden
        animate().scaleX(size).scaleY(size).alpha(size).setDuration(if (hidden) EXIT_MS else ENTER_MS)
            .setInterpolator(if (hidden) exitEasing else enterEasing).withEndAction(null)
        if (!hidden) wake()
    }

    /** Takes the place of the bird while a tap closes the reactions. */
    fun showCross(isShown: Boolean) {
        isCross = isShown
        contentDescription = if (isShown) "Close reactions" else "Party chat"
        cross.animate().alpha(if (isShown) 1f else 0f).rotation(if (isShown) 0f else -90f).setDuration(EXIT_MS).setInterpolator(enterEasing)
        if (!isHidden) wake()
    }

    fun setUnread(count: Int) {
        if (count == unread) return
        val hasNew = count > unread
        unread = count
        if (count > 0) badge.text = if (count > 99) "99+" else "$count"
        val size = if (count > 0) 1f else 0f
        if (hasNew) {
            badge.scaleX = 0.5f
            badge.scaleY = 0.5f
        }
        badge.animate().scaleX(size).scaleY(size).setDuration(ENTER_MS).setInterpolator(OvershootInterpolator(3f))
        if (!isHidden) wake()
    }

    fun release() {
        removeCallbacks(pickUp)
        removeCallbacks(dim)
        animate().cancel()
    }

    private fun wake() {
        removeCallbacks(dim)
        if (!isHeld) animate().alpha(1f)
        postDelayed(dim, IDLE_MS)
    }

    private fun onTouch(event: MotionEvent) {
        if (isHidden) return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                isMoved = false
                isPressed = true
                wake()
                postDelayed(pickUp, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE ->
                if (isHeld) {
                    if (!isDragged && hypot(event.rawX - downX, event.rawY - downY) > slop) {
                        isDragged = true
                        onDragged()
                    }
                    if (isDragged) drag(event)
                } else if (hypot(event.rawX - downX, event.rawY - downY) > slop) {
                    isMoved = true
                    isPressed = false
                    removeCallbacks(pickUp)
                } else {
                    // Picked up from wherever the finger rests by then.
                    grabX = event.rawX - x
                    grabY = event.rawY - y
                }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(pickUp)
                isPressed = false
                if (isHeld) {
                    drop()
                } else if (!isMoved && event.actionMasked == MotionEvent.ACTION_UP) {
                    performClick()
                }
            }
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            grabX = event.rawX - x
            grabY = event.rawY - y
        }
    }

    private fun hold() {
        isHeld = true
        isDragged = false
        isPressed = false
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        animate().scaleX(HELD_SCALE).scaleY(HELD_SCALE).alpha(1f).setDuration(EXIT_MS).setInterpolator(OvershootInterpolator(2f))
            .withEndAction(null)
        onMoved()
        onHeld()
    }

    private fun drag(event: MotionEvent) {
        val area = parent as View
        x = (event.rawX - grabX).coerceIn(0f, (area.width - width).toFloat())
        y = (event.rawY - grabY).coerceIn(0f, (area.height - height).toFloat())
    }

    private fun drop() {
        val area = parent as View
        isHeld = false
        if (isDragged) {
            spot.isOnLeft = x + width / 2f < area.width / 2f
            spot.heightFraction = y / (area.height - height)
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        onLetGo()
        place(isAnimated = true)
        wake()
    }
}
