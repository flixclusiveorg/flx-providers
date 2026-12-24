package com.flixclusive.provider.app.nightjar.player

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.flixclusive.provider.app.nightjar.room.ChatLine
import com.flixclusive.provider.app.nightjar.room.ClientMessage
import com.flixclusive.provider.app.nightjar.room.Party
import com.flixclusive.provider.app.nightjar.room.RoomSession
import com.flixclusive.provider.app.nightjar.room.ServerMessage
import com.flixclusive.provider.app.nightjar.ui.PartyIcon
import kotlin.random.Random

private const val PANEL_WIDTH_DP = 360
private const val SCRIM_ALPHA = 0.5f
private const val OPEN_CHAT_VOLUME = 0.5f
private const val ANNOUNCE_MS = 3_500L
private const val REACTION_MS = 2_800L

// Plain views, because an error in Compose would surface in the host's own frame.
@SuppressLint("RtlHardcoded")
internal class PartyOverlay(
    val activity: Activity,
    private val session: RoomSession,
    private val sound: MessageSound,
    private val reactions: QuickReactions,
    private val onPanelToggled: () -> Unit,
) {
    private val root = FrameLayout(activity).apply { clipChildren = false }
    private val bubble: PartyBubble =
        PartyBubble(
            activity,
            onMoved = ::placeNotes,
            onHeld = { showReactions() },
            onDragged = { pill.close() },
            onLetGo = { pill.stayOpen() },
        )
    private val pill =
        ReactionPill(activity, { session.send(ClientMessage.React(it)) }) { isOpen ->
            bubble.showCross(isOpen)
            placeNotes()
        }
    private val status = NoteView(activity)
    private val announcement = NoteView(activity)
    private val notes = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val hideAnnouncement = Runnable { announcement.show(null, null) }
    private val scrim = View(activity)
    private val panel = PartyPanel(activity, session, sound, reactions, ::closePanel)
    private var party: Party? = null

    private val onBack =
        object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = guard { closePanel() }
        }

    var isPanelOpen = false
        private set

    init {
        listOf(status, announcement).forEach {
            notes.addView(it, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = activity.dp(6) })
        }
        root.addView(notes, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        root.addView(pill, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        root.addView(bubble, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        bubble.setOnClickListener { guard { if (pill.isOpen) pill.close() else openPanel() } }

        scrim.setBackgroundColor(Color.BLACK)
        scrim.alpha = 0f
        scrim.visibility = View.GONE
        scrim.contentDescription = "Close"
        scrim.setOnClickListener { guard { closePanel() } }
        root.addView(scrim, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        panel.visibility = View.GONE
        root.addView(panel, FrameLayout.LayoutParams(activity.dp(PANEL_WIDTH_DP), MATCH_PARENT, Gravity.RIGHT))

        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> guard { if (!bubble.isHeld) bubble.place() } }
        notes.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> guard { placeNotes() } }
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            guard {
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                panel.fit(bars, keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
                bubble.fit(bars)
            }
            insets
        }

        activity.findViewById<ViewGroup>(android.R.id.content).addView(root, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.requestApplyInsets()
    }

    fun show(party: Party, statusText: String?) {
        this.party = party
        root.visibility = if (activity.isInPictureInPicture()) View.GONE else View.VISIBLE
        status.show(statusText, PartyIcon.WAIT)
        panel.show(party)
    }

    fun showChat(lines: List<ChatLine>, unread: Int) {
        panel.showChat(lines)
        bubble.setUnread(unread)
    }

    // Not from the background. Picture-in-picture stays started.
    fun playSound() {
        val isInSight = (activity as LifecycleOwner).lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (isInSight) sound.play(activity, if (isPanelOpen) OPEN_CHAT_VOLUME else 1f)
    }

    fun announce(text: String, icon: PartyIcon? = null) {
        announcement.show(text, icon)
        announcement.removeCallbacks(hideAnnouncement)
        announcement.postDelayed(hideAnnouncement, ANNOUNCE_MS)
    }

    fun react(reaction: ServerMessage.React) =
        guard {
            val view = activity.label("${reaction.emoji}  ${reaction.name}", sizeSp = 20f).apply { setShadowLayer(6f, 0f, 1f, 0xB0000000.toInt()) }
            val side = activity.dp(60 + Random.nextInt(140)) + if (isPanelOpen) activity.dp(PANEL_WIDTH_DP) else 0
            val params =
                FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                    setMargins(0, 0, side, activity.dp(96))
                }
            root.addView(view, params)
            view.scaleX = 0f
            view.scaleY = 0f
            view.animate().scaleX(1f).scaleY(1f).setDuration(ENTER_MS).setInterpolator(OvershootInterpolator(2.5f)).withEndAction {
                view
                    .animate()
                    .translationY(-root.height * 0.45f)
                    .translationX(activity.dp(Random.nextInt(-24, 24)).toFloat())
                    .alpha(0f)
                    .setDuration(REACTION_MS)
                    .setInterpolator(LinearInterpolator())
                    .withEndAction { root.removeView(view) }
            }
        }

    fun remove() {
        onBack.remove()
        announcement.removeCallbacks(hideAnnouncement)
        pill.close()
        bubble.release()
        panel.hideKeyboard()
        (root.parent as? ViewGroup)?.removeView(root)
    }

    private fun openPanel() {
        if (isPanelOpen) return
        isPanelOpen = true
        // Added on opening, because the latest callback wins and every screen of the app may add its own.
        (activity as? ComponentActivity)?.onBackPressedDispatcher?.addCallback(onBack)
        bubble.setHidden(true)
        pill.close()

        scrim.visibility = View.VISIBLE
        scrim.animate().alpha(SCRIM_ALPHA).setDuration(ENTER_MS).withEndAction(null)
        if (panel.visibility != View.VISIBLE) panel.translationX = activity.dp(PANEL_WIDTH_DP).toFloat()
        panel.visibility = View.VISIBLE
        panel.animate().translationX(0f).setDuration(ENTER_MS).setInterpolator(enterEasing).withEndAction(null)
        onPanelToggled()
    }

    private fun closePanel() {
        if (!isPanelOpen) return
        isPanelOpen = false
        onBack.remove()
        panel.hideKeyboard()
        bubble.setHidden(false)

        scrim.animate().alpha(0f).setDuration(EXIT_MS).withEndAction { scrim.visibility = View.GONE }
        panel.animate().translationX(panel.width.toFloat()).setDuration(EXIT_MS).setInterpolator(exitEasing)
            .withEndAction { panel.visibility = View.GONE }
        onPanelToggled()
    }

    private fun showReactions() {
        pill.open(reactions.chosen, isFromLeft = bubble.isLeft)
        val gap = activity.dp(10)
        pill.x = if (bubble.isLeft) bubble.x + bubble.width + gap else bubble.x - pill.measuredWidth - gap
        pill.y = bubble.y + (bubble.height - pill.measuredHeight) / 2f
    }

    // Beside the bubble, on the side facing the middle of the screen.
    private fun placeNotes() {
        notes.animate().alpha(if (bubble.isHeld || pill.isOpen) 0f else 1f).setDuration(EXIT_MS)
        if (bubble.isHeld) return
        val gap = activity.dp(10)
        notes.gravity = if (bubble.isLeft) Gravity.LEFT else Gravity.RIGHT
        notes.x = if (bubble.isLeft) bubble.x + bubble.width + gap else bubble.x - notes.width - gap
        notes.y = (bubble.y + activity.dp(8)).coerceAtMost((root.height - notes.height).toFloat())
    }
}

private fun Activity.isInPictureInPicture() =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode
