package com.metrowin.launcher.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R

/**
 * Keeps the player alive when the launcher is left or the screen goes off: a foreground service with the media notification (the cover, the
 * title, previous, play or pause, next, and a lock screen card through the session of the player). It is started when something plays and
 * stops itself when the player ends. The notification can be swiped away once the sound is paused, which ends the player.
 */
class PlayerService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        PlayerEngine.onChange = ::update
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PREVIOUS -> PlayerEngine.previous()
            TOGGLE -> PlayerEngine.toggle()
            NEXT -> PlayerEngine.next()
            STOP -> PlayerEngine.stop()
        }
        update()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (PlayerEngine.onChange != null) PlayerEngine.onChange = null
        super.onDestroy()
    }

    private fun update() {
        val state = PlayerEngine.state
        val item = state.item
        // A service started as a foreground one must say so at once, even when it is only there to stop.
        if (item == null || state.failed) {
            ServiceCompat.startForeground(this, ID, bare(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        val notification = build(item)
        if (state.playing || state.loading) ServiceCompat.startForeground(this, ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else {
            // Paused: the notification stays, and can be swiped away.
            ServiceCompat.startForeground(this, ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
            getSystemService(NotificationManager::class.java).notify(ID, notification)
        }
    }

    private fun channel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.pl_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
    }

    private fun bare(): Notification {
        channel()
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(getString(R.string.pl_channel)).build()
    }

    private fun action(icon: Int, label: Int, what: String, code: Int): Notification.Action {
        val intent = PendingIntent.getService(this, code, Intent(this, PlayerService::class.java).setAction(what), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(Icon.createWithResource(this, icon), getString(label), intent).build()
    }

    private fun build(item: PlayItem): Notification {
        channel()
        val state = PlayerEngine.state
        val toggle = if (state.playing) action(android.R.drawable.ic_media_pause, R.string.np_pause, TOGGLE, 1) else action(android.R.drawable.ic_media_play, R.string.np_play, TOGGLE, 1)
        val stop = PendingIntent.getService(this, 3, Intent(this, PlayerService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val style = Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2)
        PlayerEngine.sessionToken?.let { style.setMediaSession(it) }
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(item.title).setContentText(item.artist.ifBlank { item.album })
            .setLargeIcon(state.art)
            .setContentIntent(PlayerEngine.openIntent(this))
            .setDeleteIntent(stop)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOnlyAlertOnce(true).setOngoing(state.playing).setShowWhen(false)
            .addAction(action(android.R.drawable.ic_media_previous, R.string.np_previous, PREVIOUS, 0))
            .addAction(toggle)
            .addAction(action(android.R.drawable.ic_media_next, R.string.np_next, NEXT, 2))
            .setStyle(style)
            .build()
    }

    companion object {
        private const val CHANNEL = "player"
        private const val ID = 4107
        private const val PREVIOUS = "metrowin.player.previous"
        private const val TOGGLE = "metrowin.player.toggle"
        private const val NEXT = "metrowin.player.next"
        private const val STOP = "metrowin.player.stop"

        /** Starts the service (and its notification) when something plays; if the phone does not allow it now the sound goes on without one. */
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, PlayerService::class.java)) }
        }
    }
}
