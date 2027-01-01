package com.metrowin.launcher.gestures

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.StringRes
import com.metrowin.launcher.R
import com.metrowin.launcher.notes.NotesActivity
import com.metrowin.launcher.recorder.EXTRA_RECORD_NOW
import com.metrowin.launcher.recorder.RecorderActivity
import com.metrowin.launcher.scan.ScanActivity

/** A tile of the Quick Settings that opens one screen of the launcher and closes the panel; it has no state to show. */
abstract class LaunchTile(@param:StringRes private val label: Int) : TileService() {
    protected abstract fun intent(): Intent

    override fun onStartListening() {
        val tile = qsTile ?: return
        tile.label = getString(label)
        tile.state = Tile.STATE_INACTIVE
        tile.updateTile()
    }

    // The Intent version is only used before Android 14, where it is the only one; from 14 on the PendingIntent version is.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val intent = intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION") // the Intent version is the only one before Android 14
                startActivityAndCollapse(intent)
            }
        }
    }
}

/** A new, empty note (the same extra as the shortcut of the icon). */
class NoteTileService : LaunchTile(R.string.sc_new_note) {
    override fun intent() = Intent(this, NotesActivity::class.java).putExtra(NotesActivity.EXTRA_NEW, true)
}

/** The recorder, already recording. */
class RecordTileService : LaunchTile(R.string.sc_record) {
    override fun intent() = Intent(this, RecorderActivity::class.java).putExtra(EXTRA_RECORD_NOW, true)
}

/** The code scanner (see [ScanActivity]). */
class ScanTileService : LaunchTile(R.string.scan_title) {
    override fun intent() = Intent(this, ScanActivity::class.java)
}
