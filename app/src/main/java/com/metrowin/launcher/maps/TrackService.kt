package com.metrowin.launcher.maps

import com.metrowin.launcher.data.logged
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import java.io.BufferedWriter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the recording of a track says to the screen, and where the tracks are kept (GPX files in the private folder of the app). */
object Tracks {
    @Volatile var recording = false
    @Volatile var paused = false
    @Volatile var meters = 0.0
    /** The file being recorded now, or null; the lists and the sealing leave it alone (it is not the first of the list when an imported track has a later name). */
    @Volatile var currentFile: File? = null

    const val START = "start"
    const val PAUSE = "pause"
    const val STOP = "stop"
    /** The drive wants its notification: the next turn where the phone is seen while the app is in the background (an option, off at the start). */
    const val NAV = "nav"
    const val NAV_STOP = "nav_stop"
    private const val FOOTER = "</trkseg></trk>\n</gpx>\n"

    fun dir(context: Context) = File(File(context.filesDir, "maps"), "tracks")

    /** The newest first. */
    fun list(context: Context): List<File> = dir(context).listFiles { f -> f.extension == "gpx" }.orEmpty().sortedByDescending { it.name }

    /** The GPX of a file, closed when the recording was cut short. */
    fun text(file: File): String = (SealedFiles.read(file) ?: throw java.io.IOException("sealed")).let { if (it.contains("</gpx>")) it else it + FOOTER }

    /**
     * False when Android would not start the service (MT64): the permission is only "while in use" and the app is not on screen, or the permission is gone. The recording and the
     * drive start from the screen, where "only while using the app" is enough for a foreground service of the location kind; no permission for the background is asked.
     */
    fun command(context: Context, action: String): Boolean {
        // Without the permission the service could not call startForeground, and Android stops the app when a service started as a foreground one does not: it is not started at all.
        if ((action == START && !Gps.precise(context)) || (action == NAV && !hasLocationPermission(context))) return false
        return runCatching {
            val intent = Intent(context, TrackService::class.java).setAction(action)
            if (action == START || action == NAV) ContextCompat.startForegroundService(context, intent) else if (recording) context.startService(intent)
        }.logged("maps.trackStart", withMessage = false).isSuccess
    }

    internal fun header(name: String) =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"MetroWinLauncher\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n<trk><name>$name</name><trkseg>\n"

    internal fun footer() = FOOTER
}

/**
 * Records the position while the launcher is not on screen (a notification to see it, hold it and stop it). It uses the location of Android
 * itself, no Google service. The points go to the file as they come, so a recording cut short is still a track. The same foreground service shows the
 * next turn of a drive while the app is in the background (the drive itself runs in [NavSession], this only shows its words).
 */
class TrackService : Service(), LocationListener {
    private var out: BufferedWriter? = null
    private var current: File? = null
    private var last: Location? = null
    private var written = 0
    private val filter = FixFilter()
    private val arbiter = FixArbiter()
    /** The time of the fix from which the phone has not moved (speed under 0.5 m/s), or 0. */
    private var stillSince = 0L
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (NavSession.active) { show(); handler.postDelayed(this, 3000) } else if (!Tracks.recording) { stopForeground(); stopSelf() } else show()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            Tracks.STOP -> finish()
            Tracks.PAUSE -> { Tracks.paused = !Tracks.paused; last = null; show() }
            Tracks.NAV -> { if (!show()) stopSelf(); handler.removeCallbacks(tick); handler.postDelayed(tick, 3000) }
            Tracks.NAV_STOP -> NavSession.stop()
            else -> if (!Tracks.recording) begin() else show()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun begin() {
        // A foreground service of the location kind needs the permission: without it the call below would throw. A track wants the precise position (MT63).
        if (!Gps.precise(this)) { MetroToast.show(this, R.string.mt3_need_precise); stopSelf(); return }
        if (!show()) { stopSelf(); return }
        val name = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        val file = File(Tracks.dir(this).also { it.mkdirs() }, "$name.gpx")
        current = file
        written = 0
        stillSince = 0L
        Tracks.currentFile = file
        out = file.bufferedWriter().also { it.write(Tracks.header(name)); it.flush() }
        Tracks.recording = true
        Tracks.paused = false
        Tracks.meters = 0.0
        // The permission can be taken back while the service starts (MT64): then there is no recording, and the file just made is not left empty.
        filter.reset(); arbiter.reset()
        // The satellites and, where the phone has it, the fused provider: a recording is made of positions that are good, so the network (cell and Wi-Fi, hundreds of meters off) is left out.
        val manager = getSystemService(LocationManager::class.java)
        val sources = Gps.sources(manager, true).filter { it != LocationManager.NETWORK_PROVIDER }
        if (sources.count { runCatching { manager.requestLocationUpdates(it, 2000L, 5f, this) }.isSuccess } == 0) {
            Tracks.recording = false
            runCatching { out?.close() }
            out = null
            file.delete()
            MetroToast.show(this, R.string.mt3_track_denied)
            stopSelf()
        }
    }

    @SuppressLint("MissingPermission")
    override fun onProviderEnabled(provider: String) {
        // The satellites switched on while recording: they are asked for now (the recording began with what there was).
        if (Tracks.recording && provider != LocationManager.NETWORK_PROVIDER) runCatching { getSystemService(LocationManager::class.java).requestLocationUpdates(provider, 2000L, 5f, this) }
    }
    override fun onProviderDisabled(provider: String) = Unit
    @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit

    override fun onLocationChanged(location: Location) {
        // The same care as the map: jumps and poor fixes by the filter (a poor one is taken when the signal fades, so the track does not stop), the two sources not written twice.
        val good = (if (location.provider == LocationManager.GPS_PROVIDER) filter.accept(location) else location) ?: return
        if (!arbiter.allow(good, android.os.SystemClock.elapsedRealtime())) return
        if (last != null && good.time - last!!.time < 800L) return
        record(good)
    }

    private fun record(location: Location) {
        if (Tracks.paused || location.hasAccuracy() && location.accuracy > 80f) return
        // Standing still for more than 30 s: no points (they would be a cloud of noise on one spot) until the phone moves again; the clock of the track shows the stop.
        if (!location.hasSpeed() || location.speed >= 0.5f) stillSince = 0L
        else { if (stillSince == 0L) stillSince = location.time; if (location.time - stillSince > 30_000L) return }
        last?.let { Tracks.meters += it.distanceTo(location) }
        last = location
        out?.let { it.write(MapsFiles.trackPoint(location.latitude, location.longitude, location.time, Gps.altitude(location))); it.flush(); written++ }
    }

    private fun finish() {
        runCatching { getSystemService(LocationManager::class.java).removeUpdates(this) }
        out?.let { runCatching { it.write(Tracks.footer()); it.close() } }
        out = null
        // Fewer than two points is no track (the saving of a drawn track refuses it too): the file is not left in the list.
        if (written < 2) current?.delete()
        // Sealed once it is whole: a file that is still written to is never swapped under the writer.
        // The Keystore and the whole file are slow (up to 30 MB): not on the main thread.
        else current?.takeIf { SealedFiles.wanted(this) }?.let { f -> Thread { SealedFiles.change(listOf(f), true) }.start() }
        current = null
        Tracks.currentFile = null
        Tracks.recording = false
        Tracks.paused = false
        if (NavSession.active) show() else stopForeground()
        if (!NavSession.active) stopSelf()
    }

    private fun stopForeground() = ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        if (Tracks.recording) finish()
        super.onDestroy()
    }

    /** False when Android refused the foreground service (no permission, or the app is not allowed to start one now). */
    private fun show(): Boolean {
        val manager = getSystemService(NotificationManager::class.java)
        return runCatching { if (NavSession.active) showDrive(manager) else showTrack(manager) }.logged("maps.trackNotification", withMessage = false).isSuccess
    }

    private fun showTrack(manager: NotificationManager) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.mp_track_title), NotificationManager.IMPORTANCE_LOW))
        fun action(code: Int, name: String) = PendingIntent.getService(this, code, Intent(this, TrackService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MapsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(getString(R.string.mp_track_title))
            .setContentText(getString(if (Tracks.paused) R.string.mp_track_paused else R.string.mp_track_note))
            .setCategory(Notification.CATEGORY_SERVICE).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(0, getString(if (Tracks.paused) R.string.mp_track_resume else R.string.mp_track_pause), action(1, Tracks.PAUSE))
            .addAction(0, getString(R.string.mp_track_stop), action(2, Tracks.STOP))
            .build()
        ServiceCompat.startForeground(this, ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }

    /**
     * The drive (MT62): a notification that is always there while it runs (the foreground service keeps the position and the voice alive with the screen off, in the pocket, in
     * Doze), with a button to end it. The next turn, the road and the arrival are in it only with the option; without it, one line. The lock screen sees all of it only with the option for that.
     */
    private fun showDrive(manager: NotificationManager) {
        val full = NavSession.notice
        manager.createNotificationChannel(NotificationChannel(DRIVE, getString(R.string.mp4_nav_title), NotificationManager.IMPORTANCE_LOW).apply { lockscreenVisibility = Notification.VISIBILITY_PRIVATE })
        val open = PendingIntent.getActivity(this, 0, Intent(this, MapsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        val end = PendingIntent.getService(this, 3, Intent(this, TrackService::class.java).setAction(Tracks.NAV_STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, DRIVE)
            .setSmallIcon(R.drawable.ic_stat_metro)
            .setContentTitle(if (full) NavSession.noticeTitle else getString(R.string.mp4_nav_title)).setContentText(if (full) NavSession.noticeText else getString(R.string.mt3_drive_quiet))
            .setCategory(Notification.CATEGORY_NAVIGATION).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
.setVisibility(if (full && NavSession.lockScreen) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(this, DRIVE).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(getString(R.string.mp4_nav_title)).build())
            .addAction(0, getString(R.string.mp4_nav_end), end)
            .build()
        ServiceCompat.startForeground(this, ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }

    private companion object {
        const val DRIVE = "maps_drive"
        const val CHANNEL = "maps_track"
        const val ID = 4107
    }
}
