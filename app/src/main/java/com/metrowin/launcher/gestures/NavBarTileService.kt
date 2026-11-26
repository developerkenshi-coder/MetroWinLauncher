package com.metrowin.launcher.gestures

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.metrowin.launcher.MainActivity
import com.metrowin.launcher.R
import com.metrowin.launcher.data.SettingsStore

/**
 * A tile for the Quick Settings that puts the navigation buttons of Windows Phone away and brings them back (a bank or a game that does not like them),
 * without changing the setting that turns them on. With the buttons not turned on, a touch opens their settings; with the service off, the place where it is turned on.
 */
class NavBarTileService : TileService() {
    override fun onStartListening() = refresh()

    private fun refresh() {
        val tile = qsTile ?: return
        tile.label = getString(R.string.nav_tile)
        tile.state = if (LockAccessibilityService.barShown(this)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = getString(if (tile.state == Tile.STATE_ACTIVE) R.string.nav_tile_on else R.string.nav_tile_off)
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val wanted = SettingsStore.of(this).metroNavBarOn()
        if (wanted && LockAccessibilityService.isRunning()) {
            LockAccessibilityService.togglePaused(this)
            refresh()
            return
        }
        // Not turned on, or the service is off: where that is done.
        val intent = (if (wanted) Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        else Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_SETTINGS, true).putExtra(MainActivity.EXTRA_SETTINGS_PAGE, "NavBar")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) startActivityAndCollapse(PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_IMMUTABLE))
            else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
        }
    }
}
