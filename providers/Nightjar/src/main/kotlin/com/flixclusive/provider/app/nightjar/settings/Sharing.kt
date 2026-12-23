package com.flixclusive.provider.app.nightjar.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.flixclusive.provider.app.nightjar.room.Invite

internal fun Context.shareInvite(invite: Invite) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, invite.toString())
    val chooser = Intent.createChooser(send, "Share invite")
    if (this !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(chooser)
}
