package com.metrowin.launcher.calls

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.telecom.Call
import android.telecom.PhoneAccount
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ContactImporter
import com.metrowin.launcher.data.LivePermissions
import com.metrowin.launcher.dialer.DialerActivity
import com.metrowin.launcher.dialer.FlipDetector
import com.metrowin.launcher.dialer.MinuteBuzz
import com.metrowin.launcher.dialer.MinutesAlert
import com.metrowin.launcher.dialer.NumberBook
import com.metrowin.launcher.dialer.NumberBookStore
import com.metrowin.launcher.dialer.PhonePrefs
import com.metrowin.launcher.dialer.billingCycleStart
import com.metrowin.launcher.dialer.billingMinutes
import com.metrowin.launcher.dialer.PAGE_HISTORY

/** What is done about a call that ended. Pure, so it is tried without a phone. */
object AfterCall {
    /** A call that was answered, with a number that no contact has: the one the notification after the call is about. */
    fun wants(line: CallLine): Boolean = !line.child && line.name == null && line.number.isNotEmpty() && line.connectedAt > 0
}

/**
 * The options of the Phone that live while a call rings or goes on and have no screen of their own: the flip that silences the ringer, the blinking
 * torch, the buzz at 50 seconds of each minute, the notification after a call with an unknown number and the alert for the minutes of the billing
 * period. [update] is called by [MetroInCallService] at each change of the calls; everything runs on the main thread, where the service delivers.
 */
internal class CallExtras(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private val seen = HashMap<Int, CallLine>()

    private val detector = FlipDetector()
    private var flipListener: SensorEventListener? = null
    private var silenced = HashSet<Int>()

    private var torch: Runnable? = null
    private var torchOn = false

    private var buzz: Runnable? = null
    private var buzzFor = 0L

    fun update(all: List<CallLine>) {
        val settings = PhonePrefs(context)
        val ringing = all.firstOrNull { it.ringing && !it.child && !it.ended }
        flip(if (settings.flipSilence) ringing else null)
        flash(ringing != null && settings.ringFlash)
        buzz(if (settings.minuteBuzz) all.firstOrNull { it.state == Call.STATE_ACTIVE && !it.child && it.connectedAt > 0 }?.connectedAt else null)
        val live = all.filter { !it.ended && !it.child }
        live.forEach { seen[it.id] = it }
        val ids = live.mapTo(HashSet()) { it.id }
        seen.keys.filter { it !in ids }.forEach { id -> seen.remove(id)?.let { ended(it, settings) } }
    }

    fun stop() {
        flip(null)
        flash(false)
        buzz(null)
    }

    // The default phone app may silence the ringer without MODIFY_PHONE_STATE; a refusal is caught.
    @android.annotation.SuppressLint("MissingPermission")
    private fun flip(ringing: CallLine?) {
        if (ringing == null || ringing.id in silenced) {
            flipListener?.let { context.getSystemService(SensorManager::class.java)?.unregisterListener(it) }
            flipListener = null
            if (ringing == null) silenced.clear()
            return
        }
        if (flipListener != null) return
        val sensors = context.getSystemService(SensorManager::class.java) ?: return
        val accelerometer = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        detector.reset()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (!detector.feed(event.values[2])) return
                silenced += ringing.id
                runCatching { context.getSystemService(TelecomManager::class.java)?.silenceRinger() }
                sensors.unregisterListener(this)
                flipListener = null
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        flipListener = listener
        sensors.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
    }

    private fun flash(on: Boolean) {
        if (!on) {
            torch?.let(handler::removeCallbacks)
            torch = null
            if (torchOn) setTorch(false)
            return
        }
        if (torch != null) return
        val tick = object : Runnable {
            override fun run() {
                setTorch(!torchOn)
                handler.postDelayed(this, TORCH_MS)
            }
        }
        torch = tick
        tick.run()
    }

    private fun setTorch(on: Boolean) {
        val camera = context.getSystemService(CameraManager::class.java) ?: return
        runCatching {
            val id = camera.cameraIdList.firstOrNull { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true } ?: return
            camera.setTorchMode(id, on)
            torchOn = on
        }
    }

    private fun buzz(connectedAt: Long?) {
        if (connectedAt == null) {
            buzz?.let(handler::removeCallbacks)
            buzz = null
            buzzFor = 0L
            return
        }
        if (buzz != null && buzzFor == connectedAt) return
        buzz?.let(handler::removeCallbacks)
        buzzFor = connectedAt
        val tick = object : Runnable {
            override fun run() {
                runCatching { context.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(BUZZ_MS, VibrationEffect.DEFAULT_AMPLITUDE)) }
                handler.postDelayed(this, MinuteBuzz.delay(connectedAt, System.currentTimeMillis()))
            }
        }
        buzz = tick
        handler.postDelayed(tick, MinuteBuzz.delay(connectedAt, System.currentTimeMillis()))
    }

    private fun ended(line: CallLine, settings: PhonePrefs) {
        if (settings.afterCall && AfterCall.wants(line) && !PhoneNumberUtils.isEmergencyNumber(line.number)) notifyAfter(line.number)
        if (settings.minutesLimit > 0 && line.connectedAt > 0) {
            // The telephony of Android writes the call into the log a moment after it ends: the minutes are counted after that.
            handler.postDelayed({ Thread { checkMinutes(context.applicationContext) }.start() }, LOG_WAIT_MS)
        }
    }

    private fun notifyAfter(number: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL_AFTER, context.getString(R.string.incall_channel_after), NotificationManager.IMPORTANCE_DEFAULT))
        val id = CHANNEL_AFTER.hashCode() + number.hashCode()
        val add = PendingIntent.getActivity(context, id, ContactImporter.createInsertIntent(number = number), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(
            context, id + 1, Intent(context, DialerActivity::class.java).putExtra("page", PAGE_HISTORY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val public = NotificationCompat.Builder(context, CHANNEL_AFTER).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(context.getString(R.string.incall_after_text)).build()
        val note = NotificationCompat.Builder(context, CHANNEL_AFTER).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(number).setContentText(context.getString(R.string.incall_after_text))
            .setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(public)
            .addAction(0, context.getString(R.string.incall_after_add), add)
        if (DialerRole.canBlock(context)) note.addAction(0, context.getString(R.string.incall_after_block), PhoneActionReceiver.pending(context, PhoneActionReceiver.ACTION_BLOCK, number, id + 2, mutable = false))
        val input = RemoteInput.Builder(PhoneActionReceiver.KEY_NOTE).setLabel(context.getString(R.string.incall_after_note_hint)).build()
        note.addAction(NotificationCompat.Action.Builder(0, context.getString(R.string.incall_after_note), PhoneActionReceiver.pending(context, PhoneActionReceiver.ACTION_NOTE, number, id + 3, mutable = true)).addRemoteInput(input).build())
        manager.notify(id, note.build())
    }

    private companion object {
        const val TORCH_MS = 500L
        const val BUZZ_MS = 120L
        const val LOG_WAIT_MS = 5_000L
        const val CHANNEL_AFTER = "incall_after"
    }
}

/** Tells the user, once for each billing period, that the minutes of talk reached the limit they set. Blocking. */
internal fun checkMinutes(context: Context) {
    val prefs = PhonePrefs(context)
    val limit = prefs.minutesLimit
    if (limit <= 0) return
    val cycle = billingCycleStart(context)
    val minutes = billingMinutes(context)
    if (!MinutesAlert.due(minutes, limit, prefs.minutesAlerted, cycle)) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (!manager.areNotificationsEnabled()) return
    prefs.minutesAlerted = cycle
    manager.createNotificationChannel(NotificationChannel("phone_minutes", context.getString(R.string.dialer_minutes_channel), NotificationManager.IMPORTANCE_DEFAULT))
    val open = PendingIntent.getActivity(context, 7, Intent(context, DialerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    manager.notify(
        "phone_minutes".hashCode(),
        NotificationCompat.Builder(context, "phone_minutes").setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(context.getString(R.string.dialer_minutes_title))
            .setContentText(context.getString(R.string.dialer_minutes_text, minutes, limit)).setContentIntent(open).setAutoCancel(true).build(),
    )
}

/** The buttons of the notification after a call (block, note): they work on the number, and nothing else can send them (the receiver is not exported). */
class PhoneActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val number = intent.getStringExtra(EXTRA_NUMBER).orEmpty()
        if (number.isEmpty()) return
        when (intent.action) {
            ACTION_BLOCK -> DialerRole.block(context, number)
            ACTION_NOTE -> RemoteInput.getResultsFromIntent(intent)?.getCharSequence(KEY_NOTE)?.toString()?.let { text ->
                val book = NumberBookStore(context.applicationContext)
                book.saveNotes(NumberBook.withNote(book.notes(), number, text))
            }
        }
        context.getSystemService(NotificationManager::class.java)?.cancel(intent.getIntExtra(EXTRA_ID, 0))
    }

    companion object {
        const val ACTION_BLOCK = "com.metrowin.launcher.calls.BLOCK"
        const val ACTION_NOTE = "com.metrowin.launcher.calls.NOTE"
        const val KEY_NOTE = "note"
        private const val EXTRA_NUMBER = "number"
        private const val EXTRA_ID = "id"

        /** [mutable] for the note: the text typed in the notification is put into the intent by Android, which needs a mutable one. */
        fun pending(context: Context, action: String, number: String, id: Int, mutable: Boolean): PendingIntent = PendingIntent.getBroadcast(
            context, id, Intent(context, PhoneActionReceiver::class.java).setAction(action).putExtra(EXTRA_NUMBER, number).putExtra(EXTRA_ID, id - if (action == ACTION_BLOCK) 2 else 3),
            PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/**
 * Android tells the phone app, and only it, that a voicemail came or was heard (a protected broadcast: no other app can send it). The notice
 * has a button that calls the voicemail. Without the phone app role Android shows its own notice, and this is never called.
 */
class VoicemailReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_SHOW_VOICEMAIL_NOTIFICATION) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (intent.getIntExtra(TelephonyManager.EXTRA_NOTIFICATION_COUNT, -1) == 0) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        if (!PhonePrefs(context).voicemailAlert || !manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.incall_channel_voicemail), NotificationManager.IMPORTANCE_DEFAULT))
        val uri = Uri.fromParts(PhoneAccount.SCHEME_VOICEMAIL, "", null)
        val action = if (LivePermissions.isGranted(context, Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        // The intent the system gives is the one that knows which SIM's voicemail it is; the plain one is the way when it gave none.
        // The receiver is exported: only an intent made by the system or the phone is put behind the notification.
        val listen = intent.getParcelableExtra<PendingIntent>(TelephonyManager.EXTRA_CALL_VOICEMAIL_INTENT)?.takeIf { it.creatorUid < android.os.Process.FIRST_APPLICATION_UID }
            ?: PendingIntent.getActivity(context, 1, Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val open = PendingIntent.getActivity(context, 2, Intent(context, DialerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(context.getString(R.string.incall_voicemail_title))
                .setContentText(context.getString(R.string.incall_voicemail_text)).setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .addAction(0, context.getString(R.string.incall_voicemail_listen), listen).build(),
        )
    }

    private companion object {
        const val CHANNEL = "incall_voicemail"
        const val NOTIFICATION_ID = 0x4D56
    }
}
