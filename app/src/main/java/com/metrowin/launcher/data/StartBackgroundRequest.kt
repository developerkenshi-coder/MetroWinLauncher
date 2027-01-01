package com.metrowin.launcher.data

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow

/** A picture another screen of the launcher (the Photo hub) wants as the Start background: the launcher takes it when it is running, and when it starts. */
object StartBackgroundRequest {
    val uri = MutableStateFlow<Uri?>(null)
}
