package com.flixclusive.provider.app.nightjar.player

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.flixclusive.provider.app.nightjar.settings.PrefsKey
import com.flixclusive.provider.extensions.getString
import com.flixclusive.provider.extensions.setString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal const val MAX_REACTIONS = 4

// The same ones as in relay/public/reactions.js.
internal val reactionPalette =
    listOf(
        "❤️", "😂", "😮", "😢", "🔥", "👏", "👍", "👎", "😍", "🥰", "😭", "😱",
        "😡", "🤔", "🙄", "🤣", "😎", "🤯", "🥳", "💀", "👀", "🙏", "🎉", "🍿",
    )

/** The reactions the user keeps at hand. */
internal class QuickReactions(private val scope: CoroutineScope, private val settings: DataStore<Preferences>) {
    var chosen = reactionPalette.take(MAX_REACTIONS)
        private set

    init {
        scope.launch {
            settings.getString(PrefsKey.REACTIONS, null)?.let { saved -> chosen = saved.split(" ").filter { it in reactionPalette } }
        }
    }

    fun toggle(emoji: String) {
        chosen = chosen.toggled(emoji)
        scope.launch { settings.setString(PrefsKey.REACTIONS, chosen.joinToString(" ")) }
    }
}

internal fun List<String>.toggled(emoji: String) =
    when {
        emoji in this -> this - emoji
        size < MAX_REACTIONS -> this + emoji
        else -> this
    }
