package com.metrowin.launcher.player

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast

/** The cast screen of Android (Smart View, Cast): the phone's own way to send the picture or the sound to a TV. No Google SDK, no streaming code here. */
object CastLink {
    fun open(context: Context) {
        runCatching { context.startActivity(Intent(Settings.ACTION_CAST_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { MetroToast.show(context, R.string.cast_missing) }
    }
}
