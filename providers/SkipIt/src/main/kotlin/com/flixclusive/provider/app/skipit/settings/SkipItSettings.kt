package com.flixclusive.provider.app.skipit.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.flixclusive.provider.app.skipit.segment.SegmentType
import com.flixclusive.provider.app.skipit.segment.SkipMode
import com.flixclusive.provider.extensions.getString
import com.flixclusive.provider.extensions.setString
import java.util.UUID

internal object PrefsKey {
    const val CAN_MARK = "skipit_prefs_can_mark"
    const val THEINTRODB_KEY = "skipit_prefs_theintrodb_key"
    const val INTRODB_KEY = "skipit_prefs_introdb_key"
    const val ANISKIP_SUBMITTER = "skipit_prefs_aniskip_submitter"

    fun mode(type: SegmentType) = "skipit_prefs_mode_${type.name.lowercase()}"
}

internal fun skipModeOf(name: String?): SkipMode = SkipMode.entries.find { it.name == name } ?: SkipMode.BUTTON

internal suspend fun DataStore<Preferences>.skipMode(type: SegmentType): SkipMode =
    skipModeOf(getString(PrefsKey.mode(type), null))

internal suspend fun DataStore<Preferences>.aniSkipSubmitterId(): String =
    getString(PrefsKey.ANISKIP_SUBMITTER, null)
        ?: UUID.randomUUID().toString().also { setString(PrefsKey.ANISKIP_SUBMITTER, it) }
