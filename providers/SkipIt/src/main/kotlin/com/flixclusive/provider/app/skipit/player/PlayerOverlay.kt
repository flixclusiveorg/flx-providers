package com.flixclusive.provider.app.skipit.player

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import com.flixclusive.provider.app.skipit.segment.Segment

// Plain views, because an error in Compose would surface in the host's own frame.
internal class PlayerOverlay(
    val activity: Activity,
    private val onSkip: (Segment) -> Unit,
    private val markActions: MarkActions,
) {
    private val root = FrameLayout(activity)
    private val skip = activity.button("", isStrong = true) { offered?.let(onSkip) }
    private val mark = activity.button("+ Mark segment", onClick = ::openMarkSheet)
    private var sheet: MarkSheet? = null
    private var offered: Segment? = null

    val isMarking get() = sheet?.visibility == View.VISIBLE

    init {
        skip.visibility = View.GONE
        mark.visibility = View.GONE
        root.addView(skip, params(Gravity.BOTTOM or Gravity.END, bottom = 120))
        root.addView(mark, params(Gravity.TOP or Gravity.END, top = 64))
        activity.findViewById<ViewGroup>(android.R.id.content).addView(root, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    fun setVisible(isVisible: Boolean) = root.show(isVisible)

    fun offer(segment: Segment?) {
        offered = segment
        if (segment != null) skip.text = "Skip ${segment.type.label.lowercase()}"
        skip.show(segment != null)
    }

    fun offerMarking(isOffered: Boolean) = mark.show(isOffered && !isMarking)

    fun closeMarkSheet() {
        sheet?.let(root::removeView)
        sheet = null
    }

    fun remove() {
        (root.parent as? ViewGroup)?.removeView(root)
    }

    private fun openMarkSheet() {
        offer(null)
        mark.show(false)
        sheet?.let { return it.reveal() }

        val width = minOf(activity.dp(SHEET_WIDTH_DP), root.width)
        val params = FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        sheet = MarkSheet(activity, markActions).also { root.addView(it, params) }
    }

    private fun params(gravity: Int, top: Int = 0, bottom: Int = 0) =
        FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, gravity).apply {
            setMargins(activity.dp(24), activity.dp(top), activity.dp(24), activity.dp(bottom))
        }

    private fun View.show(isShown: Boolean) {
        visibility = if (isShown) View.VISIBLE else View.GONE
    }
}
