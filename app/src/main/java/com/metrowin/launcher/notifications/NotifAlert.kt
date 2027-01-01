package com.metrowin.launcher.notifications

import android.app.KeyguardManager
import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.MetroSound
import com.metrowin.launcher.ui.anim.MetroSoundPlayer

/**
 * What Metro does when a notification comes (see [NotifAlertOptions]): the sound the user chose for the app and the vibration. Android's
 * own are cut when the launcher takes its copy away, so this stands in for them. Asked by the banners and by the service from one place:
 * a post alerts once, whoever asks first.
 */
internal object NotifAlert {
    private const val TONE_MS = 6_000L
    private const val WAKE_MS = 3_000L
    private const val MAX_KEYS = 64
    private val played = HashMap<String, Long>()
    private var chime: MetroSoundPlayer? = null
    private var tone: Ringtone? = null
    private val handler = Handler(Looper.getMainLooper())
    private val stopTone = Runnable { tone?.stop() }

    /** Alerts for the post of [key] made at [postTime], when the Metro sounds are on and it has not alerted yet. */
    @Synchronized
    fun alert(context: Context, key: String, postTime: Long, packageName: String, settings: LauncherSettings) {
        // Without this, everything that waited for the phone to wake rang at once.
        val mode = NotifAlertOptions.watchMode(context)
        val away = !context.getSystemService(PowerManager::class.java).isInteractive || context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        // Only the watch tells it; or the copy stays with Android, which plays its own sound; or Android's is cut by "never on the watch".
        if (mode?.silences(away) == true || mode == WatchMode.BOTH && settings.hideSystemNotifications) return
        if (!settings.metroSounds && mode != WatchMode.NEVER || played[key] == postTime || NotificationHub.late(postTime, System.currentTimeMillis())) return
        if (played.size >= MAX_KEYS) played.clear()
        played[key] = postTime
        play(context.applicationContext, packageName, settings)
    }

    /** The same, at once, for the settings screen: [packageName] null is the sound for all apps. */
    @Synchronized
    fun preview(context: Context, packageName: String?, settings: LauncherSettings) = play(context.applicationContext, packageName, settings)

    private fun play(app: Context, packageName: String?, settings: LauncherSettings) {
        val choice = if (packageName == null) NotifAlertOptions.sound(app) else NotifAlertOptions.soundFor(app, packageName)
        // "Silent" for an app is no sound and no vibration.
        if (choice == NotifAlertOptions.SILENT) return
        // With the screen off the CPU may sleep before the sound has played.
        app.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "metrowin:notifalert")?.acquire(WAKE_MS)
        val volume = settings.soundVolume / 100f
        if (choice == NotifAlertOptions.METRO || !playTone(app, choice, volume)) {
            val player = chime ?: MetroSoundPlayer(app).also { chime = it; Thread { it.prepare() }.start() }
            player.play(MetroSound.Notify, volume)
        }
        vibrate(app)
    }

    /** False when the sound is gone from the phone: the Metro chime plays instead. */
    private fun playTone(app: Context, address: String, volume: Float): Boolean = runCatching {
        val next = RingtoneManager.getRingtone(app, Uri.parse(address)) ?: return false
        next.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        if (Build.VERSION.SDK_INT >= 28) next.volume = volume
        tone?.stop()
        tone = next
        next.play()
        handler.removeCallbacks(stopTone)
        handler.postDelayed(stopTone, TONE_MS)
        true
    }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun vibrate(app: Context) {
        if (!NotifAlertOptions.vibrates(app)) return
        val vibrator = app.getSystemService(Vibrator::class.java)?.takeIf { it.hasVibrator() } ?: return
        val amplitude = if (vibrator.hasAmplitudeControl()) NotifAlertOptions.AMPLITUDES[NotifAlertOptions.strength(app)] else VibrationEffect.DEFAULT_AMPLITUDE
        val effect = VibrationEffect.createOneShot(NotifAlertOptions.LENGTHS_MS[NotifAlertOptions.length(app)], amplitude)
        runCatching { vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build()) }
    }
}
