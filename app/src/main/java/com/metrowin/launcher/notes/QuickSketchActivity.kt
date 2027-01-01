package com.metrowin.launcher.notes

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.mini.MiniActivity
import java.util.UUID

/**
 * The quick note of the pen (Android 14 notes role, also over the lock screen): an empty sheet that becomes a new note.
 * Over the lock screen it shows nothing of what is already written: it only adds.
 */
class QuickSketchActivity : MiniActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        super.onCreate(savedInstanceState)
    }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val store = NoteStore(context)
        SketchEditor(emptyList(), 0, NotePrefs(context), onDraft = { _, _ -> }) { strokes, paper ->
            if (strokes.isNotEmpty()) {
                val now = System.currentTimeMillis()
                // A store that cannot be read is not written over.
                val saved = !store.hasUnreadable() && store.save(store.load() + Note(UUID.randomUUID().toString(), strokes = strokes, paper = paper, created = now, updated = now))
                if (!saved) MetroToast.show(context, R.string.mail_download_failed)
            }
            finish()
        }
    }
}
