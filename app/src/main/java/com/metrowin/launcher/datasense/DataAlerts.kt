package com.metrowin.launcher.datasense

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.metrowin.launcher.R
import com.metrowin.launcher.data.StorageInfo
import java.text.DateFormat
import java.time.ZonedDateTime
import java.util.Date
import java.util.Locale

/**
 * The alerts of the hourly look besides the monthly limit (which stays in [DataLimitWatch]): the renewal of the plan, a daily and a weekly limit,
 * thresholds of data and goals of time for chosen apps, roaming, heat and the charge. Each is off until the user sets it, and tells once.
 */
internal object DataAlerts {
    private const val ID = 0x4453
    private const val APP_ID = 0x4600
    private const val GOAL_ID = 0x5600

    private fun on(store: SharedPreferences, option: Opt) = DsOptions.read(store, option)

    fun appLimits(store: SharedPreferences) = DataPlan.parseMap(store.getString("app_limits", "").orEmpty())

    fun timeGoals(store: SharedPreferences) = DataPlan.parseMap(store.getString("time_goals", "").orEmpty())

    /** Whether anything needs the hourly job: a limit of any kind, a threshold, a goal, or one of the switches. */
    fun watching(store: SharedPreferences): Boolean =
        store.getLong("limit_mb", 0L) > 0 || store.getLong("limit_day_mb", 0L) > 0 || store.getLong("limit_week_mb", 0L) > 0 ||
            (on(store, Opt.AppLimits) && appLimits(store).isNotEmpty()) || (on(store, Opt.TimeGoals) && timeGoals(store).isNotEmpty()) ||
            on(store, Opt.RoamingAlert) || on(store, Opt.Hot) || on(store, Opt.Charge80)

    /** The packages already told about on [day]; what was told on another day is forgotten. */
    internal fun told(store: SharedPreferences, key: String, day: Long): MutableSet<String> {
        val lines = store.getString(key, "").orEmpty().lines()
        return if (lines.firstOrNull() == day.toString()) lines.drop(1).filter { it.isNotEmpty() }.toMutableSet() else mutableSetOf()
    }

    internal fun saveTold(store: SharedPreferences, key: String, day: Long, set: Set<String>) =
        store.edit { putString(key, (listOf(day.toString()) + set).joinToString("\n")) }

    fun run(context: Context, store: SharedPreferences, reader: UsageReader, now: ZonedDateTime, usage: Boolean, usedCycle: Long?, limit: Long) {
        val nowMs = now.toInstant().toEpochMilli()
        val locale = Locale.getDefault()
        val today = now.toLocalDate()
        val dayStart = today.atStartOfDay(now.zone).toInstant().toEpochMilli()
        fun size(bytes: Long) = StorageInfo.format(bytes, locale)

        if (usage && on(store, Opt.Renew) && limit > 0 && usedCycle != null) {
            val billDay = store.getInt("bill_day", 1)
            DataPlan.renewalDue(now, billDay, store.getInt("renew_days", 3), store.getLong("renew_told", 0L))?.let { end ->
                val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(end))
                DataLimitWatch.post(context, ID + 1, context.getString(R.string.dsx_alert_renew_title), context.getString(R.string.dsx_alert_renew, date, size((limit - usedCycle).coerceAtLeast(0L)), size(limit)))
                store.edit { putLong("renew_told", end) }
            }
        }
        if (usage) {
            fun periodLimit(name: String, key: String, from: Long, announceKey: Long, id: Int, textId: Int) {
                val max = store.getLong(key, 0L) * 1_000_000L
                if (max <= 0L) return
                val used = reader.device(from, nowMs).second ?: return
                val announced = if (store.getLong("a_${name}_key", 0L) == announceKey) store.getInt("a_${name}_level", 0) else 0
                val level = DataPeriods.alertLevel(used, max, announced, store.getInt("alert_pct", DataPeriods.DEFAULT_WARN))
                if (level > 0) {
                    DataLimitWatch.post(context, id, context.getString(R.string.ds_alert_title), context.getString(textId, size(used), size(max), (used * 100 / max).toInt()))
                    store.edit { putLong("a_${name}_key", announceKey); putInt("a_${name}_level", level) }
                }
            }
            periodLimit("day", "limit_day_mb", dayStart, today.toEpochDay(), ID + 2, R.string.dsx_alert_day)
            val monday = DataPlan.weekStart(today)
            periodLimit("week", "limit_week_mb", monday.atStartOfDay(now.zone).toInstant().toEpochMilli(), monday.toEpochDay(), ID + 3, R.string.dsx_alert_week)

            val limits = if (on(store, Opt.AppLimits)) appLimits(store) else emptyMap()
            if (limits.isNotEmpty()) {
                val use = reader.apps(dayStart, nowMs, 500).filter { it.packageName != null }.associate { it.packageName!! to it.mobile }
                val seen = told(store, "app_told", today.toEpochDay())
                DataPlan.over(limits.mapValues { it.value * 1_000_000L }, use, seen).forEach { pkg ->
                    val name = reader.appName(pkg)
                    DataLimitWatch.post(context, APP_ID + (pkg.hashCode() and 0xfff), context.getString(R.string.ds_alert_title), context.getString(R.string.dsx_alert_app, name, size(use[pkg] ?: 0L), size(limits.getValue(pkg) * 1_000_000L)))
                    seen += pkg
                }
                saveTold(store, "app_told", today.toEpochDay(), seen)
            }
            val goals = if (on(store, Opt.TimeGoals)) timeGoals(store) else emptyMap()
            if (goals.isNotEmpty()) {
                val use = reader.screenTime(dayStart, nowMs, 500).associate { it.packageName to it.millis }
                val seen = told(store, "goal_told", today.toEpochDay())
                DataPlan.over(goals.mapValues { it.value * 60_000L }, use, seen).forEach { pkg ->
                    val minutes = (use[pkg] ?: 0L) / 60_000L
                    DataLimitWatch.post(context, GOAL_ID + (pkg.hashCode() and 0xfff), context.getString(R.string.dsx_alert_goal_title), context.getString(R.string.dsx_alert_goal, reader.appName(pkg), minutes, goals.getValue(pkg)))
                    seen += pkg
                }
                saveTold(store, "goal_told", today.toEpochDay(), seen)
            }
        }
        if (on(store, Opt.RoamingAlert)) {
            val roaming = reader.roamingNow()
            if (roaming && !store.getBoolean("roam_flag", false)) DataLimitWatch.post(context, ID + 4, context.getString(R.string.dsx_alert_roaming_title), context.getString(R.string.dsx_alert_roaming))
            if (roaming != store.getBoolean("roam_flag", false)) store.edit { putBoolean("roam_flag", roaming) }
        }
        if (on(store, Opt.Hot) || on(store, Opt.Charge80)) reader.battery()?.let { b ->
            if (on(store, Opt.Hot)) {
                val (tell, flag) = DataPlan.heat(b.celsius, store.getBoolean("hot_flag", false))
                if (tell) DataLimitWatch.post(context, ID + 5, context.getString(R.string.ds_battery), context.getString(R.string.dsx_alert_hot, "%.1f °C".format(b.celsius)))
                if (flag != store.getBoolean("hot_flag", false)) store.edit { putBoolean("hot_flag", flag) }
            }
            if (on(store, Opt.Charge80)) {
                val (tell, flag) = DataPlan.chargeStop(b.percent, b.charging, store.getBoolean("chg_flag", false))
                if (tell) DataLimitWatch.post(context, ID + 6, context.getString(R.string.ds_battery), context.getString(R.string.dsx_alert_charge, b.percent))
                if (flag != store.getBoolean("chg_flag", false)) store.edit { putBoolean("chg_flag", flag) }
            }
        }
    }
}
