package com.metrowin.launcher.data

import android.content.Context
import androidx.core.content.edit

/**
 * The choices of the battery hub (alerts, closer readings, tile faces, the scheduled power off) and what the alerts remember, in the file of the Terminal.
 * Everything that notifies, reads more often or touches the power of the phone is off until the user turns it on.
 */
object BatteryOptions {
    private fun prefs(context: Context) = Prefs.open(context, Prefs.SHIZUKU)

    /** The charge at which a "unplug" notification is wanted: 0 off, else 80 or 100. */
    fun chargeAlert(context: Context) = prefs(context).getInt("bx_charge_alert", 0)
    fun setChargeAlert(context: Context, value: Int) = prefs(context).edit { putInt("bx_charge_alert", value) }

    fun lowAlerts(context: Context) = prefs(context).getBoolean("bx_low", false)
    fun setLowAlerts(context: Context, on: Boolean) = prefs(context).edit { putBoolean("bx_low", on) }

    fun heatAlert(context: Context) = prefs(context).getBoolean("bx_heat", false)
    fun setHeatAlert(context: Context, on: Boolean) = prefs(context).edit { putBoolean("bx_heat", on) }

    fun healthAlert(context: Context) = prefs(context).getBoolean("bx_health", false)
    fun setHealthAlert(context: Context, on: Boolean) = prefs(context).edit { putBoolean("bx_health", on) }

    /** Two more faces on the tile of the battery: the minutes left and, charging, the watts. */
    fun faces(context: Context) = prefs(context).getBoolean("bx_faces", false)
    fun setFaces(context: Context, on: Boolean) = prefs(context).edit { putBoolean("bx_faces", on) }

    /** The watts, a moment after the banner of the cable. */
    fun bannerWatts(context: Context) = prefs(context).getBoolean("bx_banner_watts", false)
    fun setBannerWatts(context: Context, on: Boolean) = prefs(context).edit { putBoolean("bx_banner_watts", on) }

    /** A reading every five minutes while charging. */
    fun dense(context: Context) = prefs(context).getBoolean("bx_dense", false)
    fun setDense(context: Context, on: Boolean) = prefs(context).edit { putBoolean("bx_dense", on) }

    /** 30 or 90 days of readings kept. */
    fun keepDays(context: Context) = prefs(context).getInt("bx_keep", 30).let { if (it == 90) 90 else 30 }
    fun setKeepDays(context: Context, days: Int) = prefs(context).edit { putInt("bx_keep", if (days == 90) 90 else 30) }

    /** The buttons of the recovery and the bootloader on the screen of the power. */
    fun advancedReboot(context: Context) = prefs(context).getBoolean("bx_adv_reboot", false)
    fun setAdvancedReboot(context: Context, on: Boolean) = prefs(context).edit { putBoolean("bx_adv_reboot", on) }

    /** The drain in % an hour the last readings gave, kept for the tile; 0 when unknown. */
    fun drain(context: Context) = prefs(context).getFloat("bx_drain", 0f).takeIf { it > 0f }
    fun setDrain(context: Context, value: Float) = prefs(context).edit { putFloat("bx_drain", value) }

    // What the alerts remember, so that each is said once.
    fun lowAlerted(context: Context) = prefs(context).getInt("bx_low_said", 100)
    fun setLowAlerted(context: Context, level: Int) = prefs(context).edit { putInt("bx_low_said", level) }
    fun heatSaid(context: Context) = prefs(context).getBoolean("bx_heat_said", false)
    fun setHeatSaid(context: Context, on: Boolean) = prefs(context).edit { putBoolean("bx_heat_said", on) }
    fun healthSaid(context: Context) = prefs(context).getBoolean("bx_health_said", false)
    fun setHealthSaid(context: Context, on: Boolean) = prefs(context).edit { putBoolean("bx_health_said", on) }
    fun chargeSaid(context: Context) = prefs(context).getBoolean("bx_charge_said", false)
    fun setChargeSaid(context: Context, on: Boolean) = prefs(context).edit { putBoolean("bx_charge_said", on) }
}
