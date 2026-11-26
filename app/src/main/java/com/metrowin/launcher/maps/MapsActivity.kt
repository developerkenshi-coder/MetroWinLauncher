package com.metrowin.launcher.maps

import android.annotation.SuppressLint

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.StrictMode
import android.os.Bundle
import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.mini.MiniActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** StrictMode for the map, only in a build that can be debugged: what it finds (a read of the disk or a network call on the main thread, a leak) goes to the log, never to a crash. */
internal object MapsStrict {
    fun enable(context: Context) {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectLeakedClosableObjects().detectLeakedSqlLiteObjects().detectActivityLeaks().penaltyLog().build())
    }
}

/**
 * The map of the launcher: OpenStreetMap tiles, search, places, routes, and maps kept on the phone. No Google services.
 * It also takes a geo: link, a link of OpenStreetMap or a text shared from another app, and shows the place on the map.
 */
class MapsActivity : MiniActivity() {
    private var incoming by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        MapsStrict.enable(this)
        if (savedInstanceState == null) incoming = intent
        super.onCreate(savedInstanceState)
        NetCore.setup(this)
        NavCrash.install(this)
        // What the network could not do, in a word (a service that asked to wait, a hotspot page, a metered network, an answer in a new shape); and the half-written files of a start that did not end.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { NetCore.problems.collect { MetroToast.show(this@MapsActivity, it.message) } } }
        lifecycleScope.launch(Dispatchers.IO) { runCatching { MapsClean.run(applicationContext) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        incoming = intent
    }

    /** With the option, the volume keys say the last instruction again during a drive (and do not change the volume). */
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val volume = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (volume && NavSession.active && MapsStore(this).on(MapsOption.NavKeys)) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) NavSession.again()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Composable
    override fun Content() = MapsScreen(incoming) { incoming = null }

    companion object {
        /** True in the intent of the notification "Alerts of my city": the map opens on the page News. */
        const val EXTRA_NEWS = "maps_news"
    }
}
