package com.flixclusive.provider.app.nightjar.player

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.Insets
import com.flixclusive.provider.app.nightjar.room.ChatLine
import com.flixclusive.provider.app.nightjar.room.ClientMessage
import com.flixclusive.provider.app.nightjar.room.Member
import com.flixclusive.provider.app.nightjar.room.Party
import com.flixclusive.provider.app.nightjar.room.RoomSession
import com.flixclusive.provider.app.nightjar.room.RoomState
import com.flixclusive.provider.app.nightjar.settings.shareInvite
import com.flixclusive.provider.app.nightjar.ui.Brand
import com.flixclusive.provider.app.nightjar.ui.PartyIcon

private const val MAX_CHAT = 300
private const val CONFIRM_MS = 3_000L
private const val CORNER_DP = 28
private const val DISABLED_ALPHA = 0.38f

@SuppressLint("ViewConstructor")
internal class PartyPanel(
    private val activity: Activity,
    private val session: RoomSession,
    private val sound: MessageSound,
    private val reactions: QuickReactions,
    onClose: () -> Unit,
) : LinearLayout(activity) {
    private val title = activity.label("", sizeSp = 18f).apply { typeface = mediumFont }
    private val share = activity.iconButton(PartyIcon.SHARE, "Share invite") { party?.let { activity.shareInvite(it) } }
    private val lock = activity.iconButton(PartyIcon.UNLOCK, "Lock controls") { toggleLock() }
    private val leave = activity.iconButton(PartyIcon.LEAVE, "Leave the room") { confirmLeave() }
    private val bell =
        activity.iconButton(PartyIcon.SOUND, "") {
            sound.toggle(activity)
            showBell()
        }
    private val calmDown = Runnable { showLeave(isAsking = false) }

    private val members = LinearLayout(activity)
    private val removeText =
        activity.label("").apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
    private val removeRow = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
    private var removing: Member? = null
    private val empty =
        activity.label("Say hi 👋", color = Brand.mutedText).apply { gravity = Gravity.CENTER }
    private val lines = LinearLayout(activity).apply { orientation = VERTICAL }
    private val scroll =
        ScrollView(activity).apply {
            isVerticalScrollBarEnabled = false
            addView(lines)
        }
    private val send = activity.iconButton(PartyIcon.SEND, "Send") { sendMessage() }
    private val input =
        EditText(activity).apply {
            hint = "Message"
            textSize = 15f
            maxLines = 3
            minHeight = activity.dp(TOUCH_TARGET_DP)
            filters = arrayOf(InputFilter.LengthFilter(MAX_CHAT))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            background = activity.rounded(Brand.chip, TOUCH_TARGET_DP / 2)
            setTextColor(Brand.text)
            setHintTextColor(Brand.mutedText)
            setPadding(activity.dp(18), activity.dp(10), activity.dp(18), activity.dp(10))
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) guard { sendMessage() }
                action == EditorInfo.IME_ACTION_SEND
            }
        }
    private val quick = LinearLayout(activity)
    private val paletteRow = LinearLayout(activity)
    private val palette = LinearLayout(activity).apply { orientation = VERTICAL }
    private val paletteHint = activity.label("", sizeSp = 12f, color = Brand.mutedText)
    private var isEditingReactions = false
    private val extras = mutableListOf<View>()
    private var party: Party? = null
    private var shownRoom: Pair<List<Member>, String?>? = null
    private var shownChat = emptyList<ChatLine>()
    private var isAskingToLeave = false

    init {
        orientation = VERTICAL
        val corner = activity.dp(CORNER_DP).toFloat()
        background =
            GradientDrawable().apply {
                setColor(Brand.surface)
                cornerRadii = floatArrayOf(corner, corner, 0f, 0f, 0f, 0f, corner, corner)
            }
        elevation = activity.dp(8).toFloat()
        clipToOutline = true
        // Keeps taps on the panel from reaching the player underneath.
        isClickable = true

        val header = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(title, LayoutParams(0, WRAP_CONTENT, 1f))
        listOf(lock, share, leave, activity.iconButton(PartyIcon.CLOSE, "Close", onClose)).forEach { header.addView(it, square()) }
        addView(header, LayoutParams(MATCH_PARENT, WRAP_CONTENT).margins(start = 20, top = 8, end = 8))

        val people =
            HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                clipToPadding = false
                setPadding(activity.dp(16), 0, activity.dp(16), 0)
                addView(members)
            }
        val top = LinearLayout(activity)
        top.addView(people, LayoutParams(0, WRAP_CONTENT, 1f))
        top.addView(bell, square().margins(end = 8))
        addView(top, LayoutParams(MATCH_PARENT, WRAP_CONTENT).margins(top = 4))
        showBell()

        removeRow.addView(removeText, LayoutParams(0, WRAP_CONTENT, 1f))
        removeRow.addView(textButton("Cancel", Brand.text, Color.TRANSPARENT) { askToRemove(null) })
        removeRow.addView(textButton("Remove", Brand.onErrorContainer, Brand.errorContainer) { remove() })
        addView(removeRow, LayoutParams(MATCH_PARENT, WRAP_CONTENT).margins(start = 20, top = 4, end = 16))
        askToRemove(null)

        val chat = FrameLayout(activity)
        chat.addView(empty, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        chat.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(chat, LayoutParams(MATCH_PARENT, 0, 1f).margins(start = 16, top = 8, end = 16))

        reactionPalette.filter(Paint()::hasGlyph).forEach { emoji ->
            val add = activity.emojiButton(emoji) { toggleReaction(emoji) }
            add.contentDescription = "Add $emoji"
            add.tag = emoji
            paletteRow.addView(add, square())
        }
        val scroller =
            HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(paletteRow)
            }
        palette.addView(paletteHint, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).margins(start = 8))
        palette.addView(scroller)
        val emoji = LinearLayout(activity).apply { orientation = VERTICAL }
        emoji.addView(palette)
        emoji.addView(quick)
        addView(emoji, LayoutParams(MATCH_PARENT, WRAP_CONTENT).margins(start = 12, top = 4, end = 12))
        editReactions(false)

        val write = LinearLayout(activity).apply { gravity = Gravity.BOTTOM }
        write.addView(input, LayoutParams(0, WRAP_CONTENT, 1f))
        write.addView(send, square().margins(start = 8))
        addView(write, LayoutParams(MATCH_PARENT, WRAP_CONTENT).margins(start = 16, top = 4, end = 12, bottom = 12))

        extras += listOf(top, emoji)
        send.look(PartyIcon.SEND, "Send", Brand.onAccent, Brand.accent)
        input.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit

                override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit

                override fun afterTextChanged(text: Editable?) = guard { showSend(isAnimated = true) }
            },
        )
        showSend(isAnimated = false)
        showLeave(isAsking = false)
    }

    fun show(party: Party) {
        val before = this.party?.room
        this.party = party
        val room = party.room
        if (!isAskingToLeave) title.text = party.invite.code

        lock.visibility = if (room?.isHost == true) VISIBLE else GONE
        if (room != null && room.server.isLocked != before?.server?.isLocked) showLock(room.server.isLocked)
        if (room != null) showMembers(room)
    }

    fun showChat(chat: List<ChatLine>) {
        if (chat == shownChat) return
        val isMore = shownChat.isNotEmpty() && chat.size > shownChat.size && chat.subList(0, shownChat.size) == shownChat
        val from = if (isMore) shownChat.size else 0
        if (!isMore) lines.removeAllViews()
        for (index in from until chat.size) {
            val isFirst = index == 0 || chat[index - 1].name != chat[index].name || chat[index - 1].isMine != chat[index].isMine
            addLine(chat[index], isFirst, isAnimated = isMore || chat.size == 1)
        }
        shownChat = chat
        empty.visibility = if (chat.isEmpty()) VISIBLE else GONE
        scrollToEnd()
    }

    // In landscape the keyboard leaves room for little more than the chat.
    fun fit(bars: Insets, keyboard: Int) {
        val bottom = maxOf(bars.bottom, keyboard)
        if (paddingTop == bars.top && paddingRight == bars.right && paddingBottom == bottom) return
        setPadding(0, bars.top, bars.right, bottom)
        extras.forEach { it.visibility = if (keyboard > 0) GONE else VISIBLE }
        scrollToEnd()
    }

    fun hideKeyboard() {
        input.clearFocus()
        val keyboard = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        keyboard.hideSoftInputFromWindow(windowToken, 0)
        removeCallbacks(calmDown)
        if (isAskingToLeave) showLeave(isAsking = false)
        askToRemove(null)
        if (isEditingReactions) editReactions(false)
    }

    private fun askToRemove(member: Member?) {
        removing = member
        removeRow.visibility = if (member == null) GONE else VISIBLE
        if (member != null) removeText.text = "Remove ${member.name}?"
    }

    private fun remove() {
        removing?.let { session.send(ClientMessage.Kick(it.id)) }
        askToRemove(null)
    }

    private fun scrollToEnd() = scroll.post { scroll.smoothScrollTo(0, lines.height) }

    private fun addLine(line: ChatLine, isFirst: Boolean, isAnimated: Boolean) {
        val row =
            LinearLayout(activity).apply {
                orientation = VERTICAL
                gravity = if (line.isMine) Gravity.END else Gravity.START
            }
        if (isFirst && !line.isMine) {
            row.addView(
                activity.label(line.name, sizeSp = 12f, color = Brand.accent).apply { typeface = mediumFont },
                LayoutParams(WRAP_CONTENT, WRAP_CONTENT).margins(start = 12, bottom = 2),
            )
        }
        val bubble =
            activity.label(line.text, sizeSp = 15f, color = if (line.isMine) Brand.onContainer else Brand.text).apply {
                maxWidth = activity.dp(240)
                setPadding(activity.dp(12), activity.dp(8), activity.dp(12), activity.dp(8))
                background = activity.rounded(if (line.isMine) Brand.container else Brand.chip, radiusDp = 18)
            }
        row.addView(bubble, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        lines.addView(row, LayoutParams(MATCH_PARENT, WRAP_CONTENT).margins(top = if (isFirst) 10 else 3))

        if (!isAnimated) return
        row.alpha = 0f
        row.translationY = activity.dp(16).toFloat()
        row.animate().alpha(1f).translationY(0f).setDuration(ENTER_MS).setInterpolator(enterEasing)
    }

    private fun showMembers(room: RoomState) {
        val next = room.server.members to room.server.hostId
        if (next == shownRoom) return
        val known = shownRoom?.first?.map { it.id }.orEmpty()
        shownRoom = next
        members.removeAllViews()
        if (!room.isHost || next.first.none { it.id == removing?.id }) askToRemove(null)
        room.server.members.forEach { member ->
            val isYou = member.id == room.server.you
            val view = avatar(member, isHost = member.id == room.server.hostId, isYou, canRemove = room.isHost && !isYou)
            members.addView(view, LayoutParams(activity.dp(60), WRAP_CONTENT))
            if (member.id !in known) {
                view.scaleX = 0f
                view.scaleY = 0f
                view.animate().scaleX(1f).scaleY(1f).setDuration(ENTER_MS).setInterpolator(OvershootInterpolator(1.5f))
            }
        }
    }

    private fun avatar(member: Member, isHost: Boolean, isYou: Boolean, canRemove: Boolean): View {
        val isHere = member.isOnline && member.isWatching
        val face = FrameLayout(activity)
        face.addView(
            activity.label(member.name.take(1).uppercase(), sizeSp = 16f, color = if (isHere) Brand.onContainer else Brand.mutedText).apply {
                typeface = mediumFont
                gravity = Gravity.CENTER
                background = activity.rounded(if (isHere) Brand.container else Brand.chip, radiusDp = 20)
            },
            FrameLayout.LayoutParams(activity.dp(40), activity.dp(40)),
        )
        if (isHost) face.addView(mark(PartyIcon.STAR, Brand.onAccent, Brand.accent), markAt(Gravity.BOTTOM))
        if (canRemove) face.addView(mark(PartyIcon.CLOSE, Brand.onErrorContainer, Brand.errorContainer), markAt(Gravity.TOP))

        val name = if (isYou) "You" else member.name
        val state = if (!member.isOnline) "offline" else if (member.isWatching) "watching" else "not watching"
        return LinearLayout(activity).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            alpha = if (member.isOnline) 1f else DISABLED_ALPHA
            contentDescription = listOfNotNull(name, "host".takeIf { isHost }, "in a browser".takeIf { member.isWeb }, state).joinToString()
            if (canRemove) {
                contentDescription = "Remove $contentDescription"
                background = pressable(activity.rounded(Color.TRANSPARENT, radiusDp = 12), Brand.accent)
                setOnClickListener { guard { askToRemove(member) } }
            }
            addView(face, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            addView(
                activity.label(name, sizeSp = 11f, color = if (isHere) Brand.text else Brand.mutedText).apply {
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
                LayoutParams(MATCH_PARENT, WRAP_CONTENT).margins(start = 2, top = 4, end = 2),
            )
            if (member.isWeb) {
                addView(activity.label("Browser", sizeSp = 10f, color = Brand.accent).apply { gravity = Gravity.CENTER })
            }
        }
    }

    private fun mark(icon: PartyIcon, color: Int, fill: Int) =
        ImageView(activity).apply {
            setImageDrawable(activity.icon(icon, color, sizeDp = 12))
            scaleType = ImageView.ScaleType.CENTER
            background = activity.rounded(fill, radiusDp = 8)
        }

    private fun markAt(edge: Int) = FrameLayout.LayoutParams(activity.dp(16), activity.dp(16), edge or Gravity.END)

    private fun textButton(text: String, color: Int, fill: Int, onClick: () -> Unit) =
        activity.label(text, color = color).apply {
            typeface = mediumFont
            gravity = Gravity.CENTER
            minHeight = activity.dp(TOUCH_TARGET_DP)
            setPadding(activity.dp(16), 0, activity.dp(16), 0)
            background = pressable(activity.rounded(fill, TOUCH_TARGET_DP / 2), color)
            setOnClickListener { guard(onClick) }
        }

    private fun editReactions(isEditing: Boolean) {
        isEditingReactions = isEditing
        palette.visibility = if (isEditing) VISIBLE else GONE
        showReactions()
    }

    private fun showReactions() {
        quick.removeAllViews()
        reactions.chosen.forEach { emoji ->
            val slot = FrameLayout(activity)
            val button = activity.emojiButton(emoji) { if (isEditingReactions) toggleReaction(emoji) else session.send(ClientMessage.React(emoji)) }
            slot.addView(button, FrameLayout.LayoutParams(activity.dp(TOUCH_TARGET_DP), MATCH_PARENT, Gravity.CENTER))
            if (isEditingReactions) {
                button.contentDescription = "Remove $emoji"
                val remove = mark(PartyIcon.CLOSE, Brand.onErrorContainer, Brand.errorContainer)
                remove.translationX = activity.dp(15).toFloat()
                remove.translationY = -activity.dp(14).toFloat()
                slot.addView(remove, FrameLayout.LayoutParams(activity.dp(16), activity.dp(16), Gravity.CENTER))
            }
            quick.addView(slot, LayoutParams(0, activity.dp(TOUCH_TARGET_DP), 1f))
        }
        val icon = if (isEditingReactions) PartyIcon.CHECK else PartyIcon.EDIT
        val text = if (isEditingReactions) "Done" else "Change reactions"
        val edit = activity.iconButton(icon, text) { editReactions(!isEditingReactions) }
        edit.look(icon, text, Brand.mutedText)
        if (reactions.chosen.isEmpty()) quick.addView(View(activity), LayoutParams(0, 1, 1f))
        quick.addView(edit, square())

        val isFull = reactions.chosen.size == MAX_REACTIONS
        paletteHint.text = if (isFull) "Remove one below to add another" else "Pick up to $MAX_REACTIONS reactions"
        for (i in 0 until paletteRow.childCount) {
            val view = paletteRow.getChildAt(i)
            view.isEnabled = !isFull && view.tag !in reactions.chosen
            view.alpha = if (view.isEnabled) 1f else DISABLED_ALPHA
        }
    }

    private fun toggleReaction(emoji: String) {
        reactions.toggle(emoji)
        showReactions()
    }

    private fun showSend(isAnimated: Boolean) {
        val canSend = input.text.isNotBlank()
        if (isAnimated && send.isEnabled == canSend) return
        send.isEnabled = canSend
        val size = if (canSend) 1f else 0.85f
        send.animate().alpha(if (canSend) 1f else DISABLED_ALPHA).scaleX(size).scaleY(size)
            .setDuration(if (isAnimated) EXIT_MS else 0).setInterpolator(enterEasing)
    }

    private fun sendMessage() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        session.send(ClientMessage.Chat(text))
        input.text.clear()
    }

    private fun toggleLock() {
        val room = party?.room ?: return
        lock.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        session.send(ClientMessage.Lock(!room.server.isLocked))
    }

    private fun showLock(isLocked: Boolean) =
        if (isLocked) {
            lock.look(PartyIcon.LOCK, "Unlock controls", Brand.onContainer, Brand.container)
        } else {
            lock.look(PartyIcon.UNLOCK, "Lock controls")
        }

    private fun showBell() {
        if (sound.isOn) {
            bell.look(PartyIcon.SOUND, "Turn message sound off", Brand.mutedText)
        } else {
            bell.look(PartyIcon.SILENT, "Turn message sound on", Brand.mutedText)
        }
    }

    // An icon next to Close is easy to hit by mistake, so leaving takes a second tap.
    private fun confirmLeave() {
        removeCallbacks(calmDown)
        if (isAskingToLeave) return session.leave()
        showLeave(isAsking = true)
        postDelayed(calmDown, CONFIRM_MS)
    }

    private fun showLeave(isAsking: Boolean) {
        isAskingToLeave = isAsking
        if (isAsking) {
            leave.look(PartyIcon.LEAVE, "Tap again to leave", Brand.onErrorContainer, Brand.errorContainer)
        } else {
            leave.look(PartyIcon.LEAVE, "Leave the room")
        }
        title.text = if (isAsking) "Tap again to leave" else party?.invite?.code
    }

    private fun square() = LayoutParams(activity.dp(TOUCH_TARGET_DP), activity.dp(TOUCH_TARGET_DP))

    private fun LayoutParams.margins(start: Int = 0, top: Int = 0, end: Int = 0, bottom: Int = 0) =
        apply { setMargins(activity.dp(start), activity.dp(top), activity.dp(end), activity.dp(bottom)) }
}
