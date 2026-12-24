package com.flixclusive.provider.app.nightjar.title

import android.app.Activity
import com.flixclusive.core.util.android.showToast
import com.flixclusive.core.util.log.warnLog
import com.flixclusive.provider.app.nightjar.player.HostPlayerLocator
import com.flixclusive.provider.app.nightjar.room.PartyMedia
import com.flixclusive.provider.app.nightjar.room.RoomSession
import com.flixclusive.provider.app.nightjar.sync.MediaMatch
import com.flixclusive.provider.app.nightjar.sync.matches
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SCREEN_CHECK_MS = 500L

internal class TitleOpener(
    private val session: RoomSession,
    private val scope: CoroutineScope,
    private val hostLinks: HostLinkProvider,
    private val ownId: () -> String,
) {
    private var opening: Job? = null

    val isOpening: Boolean
        get() {
            val activity = HostPlayerLocator.resumedActivity() ?: return false
            return opening?.isActive == true || HostApp(activity).isOpening
        }

    fun open() {
        opening?.cancel()
        opening =
            scope.launch {
                try {
                    openRoomTitle()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    warnLog("[Nightjar] Could not open the room's title: $e")
                }
            }
    }

    fun cancel() {
        opening?.cancel()
    }

    private suspend fun openRoomTitle() {
        val target = session.party.value?.room?.media ?: return
        val (activity, app) = awaitScreen()
        activity.showToast("Opening ${target.label}…")

        val found = borrow(target) ?: TitleFinder(activity.applicationContext, ownId()).find(target, app.plugins())
        if (found == null) {
            val isHost = session.party.value?.room?.isHost == true
            activity.showToast("No source for ${target.title}." + if (isHost) "" else " Ask the host to share their link.")
            return
        }

        val (_, current) = awaitScreen()
        val room = session.party.value?.room ?: return
        if (room.media?.matches(target) == MediaMatch.OTHER) return

        val playing = HostPlayerLocator.locate()
        if (playing != null) {
            if (playing.media()?.matches(target) != MediaMatch.OTHER) return
            current.closePlayer()
        } else if (current.isOpening) {
            return
        }
        current.play(found.media, found.episode)
    }

    private suspend fun borrow(target: PartyMedia): FoundTitle? {
        if (!hostLinks.borrow(target)) return null
        val episode = target.season?.let { season -> target.episode?.let { RoomTitles.episode(season, it) } }
        return FoundTitle(RoomTitles.own(target, ownId()), episode)
    }

    private suspend fun awaitScreen(): Pair<Activity, HostApp> {
        while (true) {
            HostPlayerLocator.resumedActivity()?.let { return it to HostApp(it) }
            delay(SCREEN_CHECK_MS)
        }
    }
}
