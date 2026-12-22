package com.flixclusive.provider.app.skipit.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.flixclusive.provider.app.skipit.segment.SegmentType
import com.flixclusive.provider.app.skipit.source.PlaybackItem
import com.flixclusive.provider.app.skipit.submit.MarkDraft
import com.flixclusive.provider.app.skipit.submit.MarkedSegment
import com.flixclusive.provider.app.skipit.submit.SegmentSubmitter
import com.flixclusive.provider.app.skipit.submit.SubmitResult
import com.flixclusive.provider.app.skipit.submit.formatTime
import com.flixclusive.provider.app.skipit.ui.Brand
import com.flixclusive.provider.app.skipit.ui.SkipItIcon
import com.flixclusive.provider.app.skipit.ui.icon

internal interface MarkActions {
    val item: PlaybackItem

    fun positionMs(): Long?

    fun preview(atMs: Long)

    fun findSubmitters(onFound: (List<SegmentSubmitter>) -> Unit)

    fun submit(
        marked: MarkedSegment,
        to: List<SegmentSubmitter>,
        onResult: (Map<SegmentSubmitter, SubmitResult>) -> Unit,
    )

    fun close()
}

internal class MarkSheet(context: Context, private val actions: MarkActions) : FrameLayout(context) {
    private var draft = MarkDraft()
    private var submitters = emptyList<SegmentSubmitter>()
    private val chosen = mutableSetOf<SegmentSubmitter>()
    private var sending = emptyList<SegmentSubmitter>()
    private var results = emptyMap<SegmentSubmitter, SubmitResult>()

    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context).apply { addView(column, LayoutParams(MATCH_PARENT, WRAP_CONTENT)) }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downY = 0f

    init {
        val radius = context.dp(28).toFloat()
        background =
            GradientDrawable().apply {
                setColor(Brand.surface)
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
        isClickable = true
        setPadding(context.dp(20), context.dp(8), context.dp(20), context.dp(12))
        addView(scroll, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        render()
        reveal()
        actions.findSubmitters {
            submitters = it
            chosen += it.filter { submitter -> submitter.isOnByDefault }
            render()
        }
    }

    fun reveal() {
        visibility = VISIBLE
        translationY = resources.displayMetrics.heightPixels / 2f
        animate().translationY(0f).setDuration(SLIDE_MS)
    }

    // Keeps the marks, so that the host's seek bar can be used between setting both ends.
    private fun hide() {
        if (sending.isEmpty()) visibility = GONE else actions.close()
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) downY = event.rawY
        return event.actionMasked == MotionEvent.ACTION_MOVE &&
            event.rawY - downY > touchSlop &&
            !scroll.canScrollVertically(-1)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        guard {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> translationY = (event.rawY - downY).coerceAtLeast(0f)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    if (translationY > height / 3f) hide() else animate().translationY(0f).setDuration(SLIDE_MS)
            }
        }
        return true
    }

    private fun render() {
        val marked = draft.toMarked(actions.item.durationMs)
        val problems = submitters.associateWith { submitter -> marked?.let { submitter.problemWith(actions.item, it) } }
        val targets = submitters.filter { it in chosen && problems[it] == null }
        val isEditing = sending.isEmpty()

        column.removeAllViews()
        column.addView(
            context.handle(),
            LinearLayout.LayoutParams(context.dp(36), context.dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        add(header(noteFor(marked, problems), isEditing))
        add(timesRow(isEditing))
        add(spread(serviceRow(problems, isEditing), actionChip(marked, targets)))
    }

    // The note takes the episode's place, so that the buttons below never move under a finger.
    private fun header(note: String?, isEditing: Boolean): View {
        val item = actions.item
        val text = note ?: if (item.isMovie) item.title else "S${item.season} E${item.episode}"
        val title =
            context.label(text, sizeSp = 13f).apply {
                setTextColor(if (note == null) Brand.mutedText else Brand.error)
                gravity = Gravity.END
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
        return LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(typeRow(isEditing))
            addView(title, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dp(12) })
            addView(
                context.chip(SkipItIcon.CLOSE, if (isEditing) "Discard" else "Close", onClick = actions::close),
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(12) },
            )
        }
    }

    private fun typeRow(isEditing: Boolean): View {
        val types =
            SegmentType.entries.map { type ->
                val isOn = type == draft.type
                context
                    .chip(type.icon, type.label, if (isOn) type.label else "", isOn) { update(draft.withType(type)) }
                    .apply { setUsable(isEditing) }
            }
        return context.row(*types.toTypedArray())
    }

    private fun timesRow(isEditing: Boolean): View {
        val start = timeRow(SkipItIcon.FLAG, "start", draft.startMs) { draft.copy(startMs = it) }
        val end = timeRow(SkipItIcon.END_FLAG, "end", draft.endMs) { draft.copy(endMs = it) }.apply { if (draft.endsWithVideo) setUsable(false) }
        val toEnd =
            context.chip(SkipItIcon.TO_END, "Ends with the video", isOn = draft.endsWithVideo) {
                update(draft.copy(endsWithVideo = !draft.endsWithVideo))
            }
        val ends = if (draft.type == SegmentType.CREDITS) context.row(end, toEnd) else end
        return spread(start, ends).apply { if (!isEditing) setUsable(false) }
    }

    private fun timeRow(flag: SkipItIcon, name: String, ms: Long?, change: (Long) -> MarkDraft): LinearLayout {
        fun step(by: Long) =
            context.chip(
                if (by < 0) SkipItIcon.MINUS else SkipItIcon.PLUS,
                if (by < 0) "One second earlier" else "One second later",
            ) { update(change(((ms ?: return@chip) + by).coerceIn(0, actions.item.durationMs))) }
                .apply { setUsable(ms != null) }

        return context.row(
            context.chip(flag, "Set $name to now", formatTime(ms), isOn = ms != null) {
                update(change(actions.positionMs() ?: return@chip))
            },
            step(-1000),
            step(1000),
            context
                .chip(SkipItIcon.PREVIEW, "Preview $name") { actions.preview(ms ?: return@chip) }
                .apply { setUsable(ms != null) },
        )
    }

    private fun serviceRow(problems: Map<SegmentSubmitter, String?>, isEditing: Boolean): View {
        if (submitters.isEmpty()) {
            return context.chip(SkipItIcon.KEY, "To share, add an API key in SkipIt's settings", "Only on this device") {}
        }
        val chips =
            submitters.map { submitter ->
                val result = results[submitter]
                val isOn =
                    if (isEditing) submitter in chosen && problems[submitter] == null else submitter in sending && result?.isSent != false
                val icon =
                    when {
                        result?.isSent == true -> SkipItIcon.CHECK
                        result != null || problems[submitter] != null -> SkipItIcon.FAILED
                        !isEditing && isOn -> SkipItIcon.WAITING
                        isOn -> SkipItIcon.CHECK
                        else -> SkipItIcon.PLUS
                    }
                val description = submitter.name + (result?.message ?: problems[submitter])?.let { ": $it" }.orEmpty()
                context
                    .chip(icon, description, submitter.name, isOn) {
                        if (submitter in chosen) chosen -= submitter else chosen += submitter
                        render()
                    }.apply {
                        isEnabled = isEditing && problems[submitter] == null
                        if (!isOn) alpha = 0.6f
                    }
            }
        return context.row(*chips.toTypedArray())
    }

    private fun actionChip(marked: MarkedSegment?, targets: List<SegmentSubmitter>): View =
        when {
            sending.isNotEmpty() ->
                context.chip(SkipItIcon.CHECK, "Done", isOn = true, onClick = actions::close).apply {
                    setUsable(results.isNotEmpty())
                }
            targets.isEmpty() ->
                context
                    .chip(SkipItIcon.CHECK, "Use only on this device", isOn = true) {
                        actions.submit(marked ?: return@chip, emptyList()) {}
                        actions.close()
                    }.apply { setUsable(marked != null) }
            else ->
                context
                    .chip(SkipItIcon.SEND, "Send", isOn = true) { send(marked ?: return@chip, targets) }
                    .apply { setUsable(marked != null) }
        }

    // Only what went wrong needs words.
    private fun noteFor(marked: MarkedSegment?, problems: Map<SegmentSubmitter, String?>): String? {
        val hasBothEnds = draft.startMs != null && (draft.endMs != null || draft.endsWithVideo)
        if (marked == null) return if (hasBothEnds) "The end must come after the start." else null

        val failures =
            if (sending.isEmpty()) {
                problems.filterKeys { it in chosen }.mapNotNull { (submitter, problem) -> problem?.let { submitter.name to it } }
            } else {
                results.filterValues { !it.isSent }.map { (submitter, result) -> submitter.name to result.message }
            }
        return failures
            .groupBy({ (_, problem) -> problem }, { (name, _) -> name })
            .map { (problem, names) -> "${names.joinToString()}: $problem" }
            .joinToString("\n")
            .ifEmpty { null }
    }

    private fun send(marked: MarkedSegment, to: List<SegmentSubmitter>) {
        sending = to
        render()
        actions.submit(marked, to) {
            results = it
            render()
        }
    }

    private fun update(draft: MarkDraft) {
        this.draft = draft
        render()
    }

    private fun add(view: View) =
        column.addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(8) })

    private fun spread(start: View, end: View) =
        LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(start)
            addView(View(context), LinearLayout.LayoutParams(context.dp(12), 1, 1f))
            addView(end)
        }
}

internal const val SHEET_WIDTH_DP = 680
private const val SLIDE_MS = 200L
