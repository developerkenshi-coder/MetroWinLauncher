package com.metrowin.launcher.data

import android.content.Context
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ceil

/** The watts of a reading while charging (current times voltage), or null when the phone gave no current. */
val BatterySample.watts: Float? get() = (abs(microAmps) / 1000f * millivolts / 1_000_000f).takeIf { it > 0f }

enum class ChargerGrade { Slow, Normal, Fast }

/** One stretch of charging: from the first reading of the cable to the last one still charging. */
class ChargeSession(val start: Long, val end: Long, val fromLevel: Int, val toLevel: Int, val avgWatts: Float?, val peakWatts: Float?) {
    val minutes: Int get() = ((end - start) / 60_000L).toInt()

    /** Below five watts the cable or the charger is the slow part. */
    val grade: ChargerGrade? get() = avgWatts?.let { if (it < SLOW_WATTS) ChargerGrade.Slow else if (it < FAST_WATTS) ChargerGrade.Normal else ChargerGrade.Fast }

    companion object {
        const val SLOW_WATTS = 5f
        const val FAST_WATTS = 15f
    }
}

class NightReport(val lossPercent: Int, val perHour: Float, val averagePerHour: Float?, val anomalous: Boolean)

/** What the chart says in words (for TalkBack): where it begins and ends, the charges and the top temperature. */
class Overview(val from: Int, val to: Int, val charges: Int, val tempMax: Float)

/** What the readings of the battery say, as plain functions of the list (no clock, no file). */
object BatteryInsights {
    const val NIGHT_START_HOUR = 23
    const val NIGHT_END_HOUR = 7
    const val HEAT_TENTHS = 420
    const val HEALTH_LOW = 80
    val LOW_STEPS = listOf(30, 20, 10)

    /** The stretches of charging, oldest first. A stretch of one reading is not one: a rate needs two. */
    fun sessions(samples: List<BatterySample>): List<ChargeSession> {
        val out = ArrayList<ChargeSession>()
        var run = ArrayList<BatterySample>()
        fun close() {
            if (run.size >= 2) {
                val w = run.mapNotNull { it.watts }
                out += ChargeSession(run.first().time, run.last().time, run.first().level, run.last().level, w.takeIf { it.isNotEmpty() }?.average()?.toFloat(), w.maxOrNull())
            }
            run = ArrayList()
        }
        samples.forEach { s ->
            if (!s.charging) close()
            else {
                if (run.isNotEmpty() && s.time - run.last().time > BatteryHistory.GAP) close()
                run.add(s)
            }
        }
        close()
        return out
    }

    /** The loss of percent an hour on the battery alone, or null when the readings are fewer than half an hour. */
    fun drain(samples: List<BatterySample>, screen: Boolean? = null): Float? {
        val steps = BatteryHistory.pairs(samples).filter { (a, b) ->
            !a.charging && !b.charging && b.level <= a.level && (screen == null || a.screenOn == screen)
        }
        val hours = steps.sumOf { (a, b) -> b.time - a.time } / 3_600_000f
        if (hours < 0.5f) return null
        val change = steps.sumOf { (a, b) -> a.level - b.level }
        return change / hours
    }

    /** The night from [from] to [to]: the loss, and whether it is clearly worse than [averagePerHour]. Null when the night has under two hours of readings. */
    fun night(samples: List<BatterySample>, from: Long, to: Long, averagePerHour: Float?): NightReport? {
        val inside = samples.filter { it.time in from..to }
        val steps = BatteryHistory.pairs(inside).filter { (a, b) -> !a.charging && !b.charging && b.level <= a.level }
        val hours = steps.sumOf { (a, b) -> b.time - a.time } / 3_600_000f
        if (hours < 2f) return null
        val loss = steps.sumOf { (a, b) -> a.level - b.level }
        val rate = loss / hours
        return NightReport(loss, rate, averagePerHour, averagePerHour != null && rate >= maxOf(averagePerHour * 1.5f, averagePerHour + 0.5f))
    }

    /** The last night that is over at [now]: 23:00 to 07:00 of the zone. */
    fun lastNight(now: Long, zone: ZoneId): Pair<Long, Long> {
        val day = Instant.ofEpochMilli(now).atZone(zone)
        var end = day.toLocalDate().atTime(NIGHT_END_HOUR, 0).atZone(zone)
        if (end.toInstant().toEpochMilli() > now) end = end.minusDays(1)
        val start = end.minusDays(1).toLocalDate().atTime(NIGHT_START_HOUR, 0).atZone(zone)
        return start.toInstant().toEpochMilli() to end.toInstant().toEpochMilli()
    }

    /** Minutes the charge lasts at [perHour] percent an hour, or null when the drain is not known (or too small to say). Capped at 99 hours. */
    fun minutesLeft(level: Int, perHour: Float?): Int? =
        if (perHour == null || perHour < 0.05f) null else minOf((level / perHour * 60f).toInt(), 99 * 60)

    /** Minutes until [target] percent at [perHour] percent an hour of charge; null when it is reached already or the rate is not known. */
    fun minutesToLevel(level: Int, target: Int, perHour: Float?): Int? =
        if (level >= target || perHour == null || perHour <= 0.05f) null else ceil((target - level) / perHour * 60f).toInt()

    /** The share of the capacity the battery still holds, or null; never above 100. */
    fun healthPercent(current: Float?, reference: Float?): Int? =
        if (current == null || reference == null || reference <= 0f || current <= 0f) null else minOf(100, (current / reference * 100f).toInt())

    /** The step of the low alerts that was just crossed (the lowest one the level is at or under, not said yet); null when none. */
    fun lowCrossed(level: Int, charging: Boolean, alerted: Int): Int? =
        if (charging) null else LOW_STEPS.filter { level <= it && it < alerted }.minOrNull()

    fun tooHot(tenths: Int, charging: Boolean) = charging && tenths >= HEAT_TENTHS

    fun overview(samples: List<BatterySample>): Overview? {
        if (samples.size < 2) return null
        return Overview(samples.first().level, samples.last().level, samples.zipWithNext().count { (a, b) -> !a.charging && b.charging }, samples.maxOf { it.tenths } / 10f)
    }
}

/** A short note on the history ("new cable"), kept in a file of the launcher; nothing leaves the phone. */
object BatteryNotes {
    class Note(val time: Long, val text: String)

    private const val MAX = 200
    private const val MAX_LENGTH = 60

    fun encode(note: Note) = "${note.time}\t${note.text.replace('\t', ' ').replace('\n', ' ').trim().take(MAX_LENGTH)}"

    fun parse(line: String): Note? {
        val i = line.indexOf('\t')
        if (i <= 0) return null
        val time = line.substring(0, i).toLongOrNull() ?: return null
        return line.substring(i + 1).takeIf { it.isNotBlank() }?.let { Note(time, it) }
    }

    private fun file(context: Context) = File(context.filesDir, "battery_notes.txt")

    @Synchronized
    fun all(context: Context): List<Note> = file(context).takeIf { it.exists() }?.readLines()?.mapNotNull(::parse).orEmpty()

    @Synchronized
    fun add(context: Context, text: String, time: Long = System.currentTimeMillis()): Boolean {
        if (text.isBlank()) return false
        val list = (all(context) + Note(time, text.trim().take(MAX_LENGTH))).takeLast(MAX)
        file(context).writeText(list.joinToString("") { encode(it) + "\n" })
        return true
    }

    @Synchronized
    fun clear(context: Context) {
        file(context).delete()
    }
}
