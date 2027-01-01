package com.metrowin.launcher.data

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.datasense.DataLimitWatch

/**
 * The notifications of the battery hub: low charge at 30, 20 and 10, heat while charging, a worn battery, and "unplug" at the charge the user chose.
 * All are off until turned on. They are looked at by the reading that already happens every 15 minutes (nothing runs more often because of them), except the
 * "unplug" one, which also sets one alarm of Android from what the history says of the speed of this charger.
 */
object BatteryAlerts {
    private const val CHANNEL = "battery_alerts"
    private const val ID_LOW = 0x4261
    private const val ID_HEAT = 0x4262
    private const val ID_HEALTH = 0x4263
    private const val ID_CHARGE = 0x4264
    const val ACTION_CHARGE = "battery.charge.level"

    /** BATTERY_PROPERTY_STATE_OF_HEALTH of Android 14: not in the public SDK, so its number; a phone that does not know it answers with a value outside 1..100. */
    private const val PROPERTY_STATE_OF_HEALTH = 10

    /** The state of health the phone gives (Android 14 and later), in percent; null when it does not. */
    fun phoneHealth(context: Context): Int? {
        if (Build.VERSION.SDK_INT < 34) return null
        val manager = context.getSystemService(BatteryManager::class.java) ?: return null
        return runCatching { manager.getIntProperty(PROPERTY_STATE_OF_HEALTH) }.getOrNull()?.takeIf { it in 1..100 }
    }

    /** The health from the phone, else the capacity of the readings against the best one recorded. */
    fun health(context: Context, samples: List<BatterySample> = BatteryHistory.readAll(context)): Int? {
        phoneHealth(context)?.let { return it }
        val byDay = BatteryHistory.capacityByDay(samples).map { it.second }
        if (byDay.size < 3) return null
        return BatteryInsights.healthPercent(byDay.takeLast(3).sorted()[1], byDay.max())
    }

    /** Looks at a new reading: said once each, and said again only after the cause went away. */
    fun onSample(context: Context, s: BatterySample) {
        if (BatteryOptions.lowAlerts(context)) {
            if (s.charging || s.level > BatteryInsights.LOW_STEPS.max()) BatteryOptions.setLowAlerted(context, 100)
            else BatteryInsights.lowCrossed(s.level, false, BatteryOptions.lowAlerted(context))?.let { step ->
                BatteryOptions.setLowAlerted(context, step)
                post(context, ID_LOW, context.getString(R.string.bx_low_title), context.getString(R.string.bx_low_text, s.level))
            }
        }
        if (BatteryOptions.heatAlert(context)) {
            val hot = BatteryInsights.tooHot(s.tenths, s.charging)
            if (hot && !BatteryOptions.heatSaid(context)) {
                BatteryOptions.setHeatSaid(context, true)
                post(context, ID_HEAT, context.getString(R.string.bx_heat_title), context.getString(R.string.bx_heat_text, s.tenths / 10f))
            } else if (!hot && s.tenths < BatteryInsights.HEAT_TENTHS - 30) BatteryOptions.setHeatSaid(context, false)
        }
        if (BatteryOptions.healthAlert(context)) {
            val h = health(context)
            if (h != null && h < BatteryInsights.HEALTH_LOW && !BatteryOptions.healthSaid(context)) {
                BatteryOptions.setHealthSaid(context, true)
                post(context, ID_HEALTH, context.getString(R.string.bx_health_title), context.getString(R.string.bx_health_text, h))
            } else if (h != null && h >= BatteryInsights.HEALTH_LOW + 3) BatteryOptions.setHealthSaid(context, false)
        }
        val target = BatteryOptions.chargeAlert(context)
        if (target > 0) {
            if (!s.charging) BatteryOptions.setChargeSaid(context, false)
            else if (s.level >= target && !BatteryOptions.chargeSaid(context)) sayCharge(context, target)
        }
    }

    /** A cable was plugged: with an "unplug" level chosen, an alarm is set for the moment the history says it is reached. */
    fun plugged(context: Context) {
        BatteryOptions.setChargeSaid(context, false)
        planCharge(context)
    }

    private fun chargeIntent(context: Context) = PendingIntent.getBroadcast(
        context, ID_CHARGE, Intent(context, ChargeLevelReceiver::class.java).setAction(ACTION_CHARGE), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    internal fun planCharge(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val target = BatteryOptions.chargeAlert(context)
        if (target <= 0) {
            runCatching { alarms.cancel(chargeIntent(context)) }
            return
        }
        val now = BatteryHistory.now(context) ?: return
        val rate = BatteryHistory.summary(BatteryHistory.read(context, System.currentTimeMillis() - 14 * 86_400_000L)).chargePerHour
        val minutes = BatteryInsights.minutesToLevel(now.level, target, rate) ?: return
        // shortcut: inexact alarm (a few minutes off) so no permission is asked; the reading every 15 minutes is the net if the alarm is late.
        runCatching { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + minutes * 60_000L, chargeIntent(context)) }
    }

    internal fun onChargeAlarm(context: Context) {
        val target = BatteryOptions.chargeAlert(context)
        val now = BatteryHistory.now(context) ?: return
        if (target <= 0 || !now.charging || BatteryOptions.chargeSaid(context)) return
        if (now.level >= target) sayCharge(context, target) else planCharge(context)
    }

    private fun sayCharge(context: Context, target: Int) {
        BatteryOptions.setChargeSaid(context, true)
        post(context, ID_CHARGE, context.getString(R.string.bx_charge_title), context.getString(R.string.bx_charge_text, target))
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, id: Int, title: String, text: String) {
        if (!DataLimitWatch.canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.bx_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        val n = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_metro).setContentTitle(title).setContentText(text)
            .setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_STATUS).build()
        runCatching { NotificationManagerCompat.from(context).notify(id, n) }
    }
}

/** The alarm of Android for the "unplug" notification. */
class ChargeLevelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BatteryAlerts.ACTION_CHARGE) return
        val result = goAsync()
        Thread {
            try { BatteryAlerts.onChargeAlarm(context.applicationContext) } finally { result.finish() }
        }.start()
    }
}
