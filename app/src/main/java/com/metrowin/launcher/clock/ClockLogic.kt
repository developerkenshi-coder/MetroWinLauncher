package com.metrowin.launcher.clock

import java.net.URLDecoder
import java.net.URLEncoder
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/** An alarm: [days] is a mask (bit 0 = Monday ... bit 6 = Sunday), 0 for one ring only ([dueAt]: the moment of that ring, so that a reboot can tell it was missed). */
data class ClockAlarm(val id: Long, val hour: Int, val minute: Int, val days: Int = 0, val label: String = "", val enabled: Boolean = true, val dueAt: Long = 0L) {
    fun repeats(day: DayOfWeek) = days and (1 shl (day.value - 1)) != 0

    /** This alarm as it is when it is switched on or changed: a one-ring alarm remembers its moment. */
    fun armed(now: ZonedDateTime) = copy(dueAt = if (days == 0) nextRing(now)?.toInstant()?.toEpochMilli() ?: 0L else 0L)

    /** The next moment this alarm rings after [now], or null when it is off. A time inside a DST gap moves on, as `ZonedDateTime.of` does. */
    fun nextRing(now: ZonedDateTime): ZonedDateTime? {
        if (!enabled) return null
        for (d in 0L..7L) {
            val date = now.toLocalDate().plusDays(d)
            val at = ZonedDateTime.of(date, LocalTime.of(hour, minute), now.zone)
            if (at.isAfter(now) && (days == 0 || repeats(date.dayOfWeek))) return at
        }
        return null
    }
}

/** A timer: running when [endAt] (epoch ms) is set, else paused or idle with [leftMs] to go. */
data class ClockTimer(val id: Long, val label: String, val lengthMs: Long, val endAt: Long = 0L, val leftMs: Long = lengthMs) {
    val running get() = endAt > 0L
    fun remaining(now: Long) = (if (running) endAt - now else leftMs).coerceAtLeast(0L)
    fun start(now: Long) = if (running || leftMs <= 0L) this else copy(endAt = now + leftMs)
    fun pause(now: Long) = if (running) copy(endAt = 0L, leftMs = remaining(now)) else this
    fun reset() = copy(endAt = 0L, leftMs = lengthMs)
}

/** The stopwatch: [startedAt] is a monotonic time (0 when stopped), [laps] are the total times at each lap. */
data class Stopwatch(val startedAt: Long = 0L, val accumulated: Long = 0L, val laps: List<Long> = emptyList()) {
    val running get() = startedAt > 0L
    fun elapsed(now: Long) = accumulated + if (running) (now - startedAt).coerceAtLeast(0L) else 0L
    fun start(now: Long) = if (running) this else copy(startedAt = now.coerceAtLeast(1L))
    fun stop(now: Long) = if (running) copy(startedAt = 0L, accumulated = elapsed(now)) else this
    fun lap(now: Long) = if (running) copy(laps = laps + elapsed(now)) else this
    fun reset() = Stopwatch()

    /** The time of each lap alone, oldest first. */
    fun splits(): List<Long> = laps.mapIndexed { i, total -> total - (laps.getOrNull(i - 1) ?: 0L) }

    /** After a reboot the monotonic clock starts over: a stopwatch that was running keeps only what it had counted before the last save. */
    fun sane(now: Long) = if (running && startedAt > now) copy(startedAt = 0L) else this
}

object ClockMath {
    /** "1:05.32" under an hour, "1:02:05.32" above: minutes, seconds and hundredths. */
    fun stopwatch(ms: Long): String {
        val t = ms.coerceAtLeast(0L)
        val cs = (t / 10) % 100
        val s = (t / 1000) % 60
        val m = (t / 60_000) % 60
        val h = t / 3_600_000
        val tail = "%02d.%02d".format(Locale.ROOT, s, cs)
        return if (h > 0) "%d:%02d:%s".format(Locale.ROOT, h, m, tail) else "%02d:%s".format(Locale.ROOT, m, tail)
    }

    /** "05:00" or "1:30:00": a timer counts whole seconds, rounded up so that it shows 0:01 until it is over. */
    fun timer(ms: Long): String {
        val total = (ms.coerceAtLeast(0L) + 999) / 1000
        val h = total / 3600
        val m = total / 60 % 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%02d:%02d".format(Locale.ROOT, m, s)
    }

    /** The cities a user may add: the regions of the zone database that have a city (no "Etc", no old aliases), by city name. */
    private val REGIONS = setOf("Africa", "America", "Antarctica", "Arctic", "Asia", "Atlantic", "Australia", "Europe", "Indian", "Pacific")

    fun pickableZones(all: Set<String> = ZoneId.getAvailableZoneIds()): List<String> =
        all.filter { it.substringBefore('/') in REGIONS && '/' in it }.sortedBy { city(it) }

    fun city(zone: String) = zone.substringAfterLast('/').replace('_', ' ')

    /** How many days the date in [zone] is from the date in [home] (-1, 0, +1 ... ) at the instant [now]. */
    fun dayShift(now: java.time.Instant, zone: String, home: ZoneId): Int =
        java.time.temporal.ChronoUnit.DAYS.between(now.atZone(home).toLocalDate(), now.atZone(ZoneId.of(zone)).toLocalDate()).toInt()

    /** "+5:30", "-1:00", "0:00": the hours that [zone] is ahead of [home] at [now]. */
    fun offset(now: java.time.Instant, zone: String, home: ZoneId): String {
        val minutes = (now.atZone(ZoneId.of(zone)).offset.totalSeconds - now.atZone(home).offset.totalSeconds) / 60
        val sign = if (minutes > 0) "+" else if (minutes < 0) "-" else ""
        return "%s%d:%02d".format(Locale.ROOT, sign, kotlin.math.abs(minutes) / 60, kotlin.math.abs(minutes) % 60)
    }

    // --- what is kept: one line for each thing, fields apart by a tab, the words escaped

    private fun esc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun unesc(s: String) = URLDecoder.decode(s, "UTF-8")

    fun encodeAlarms(list: List<ClockAlarm>) = list.joinToString("\n") { "${it.id}\t${it.hour}\t${it.minute}\t${it.days}\t${if (it.enabled) 1 else 0}\t${esc(it.label)}\t${it.dueAt}" }

    fun decodeAlarms(text: String): List<ClockAlarm> = text.lines().mapNotNull { line ->
        val f = line.split('\t')
        runCatching {
            ClockAlarm(f[0].toLong(), f[1].toInt().coerceIn(0, 23), f[2].toInt().coerceIn(0, 59), f[3].toInt() and 127, unesc(f[5]), f[4] == "1", f.getOrNull(6)?.toLong() ?: 0L)
        }.getOrNull()
    }

    fun encodeTimers(list: List<ClockTimer>) = list.joinToString("\n") { "${it.id}\t${it.lengthMs}\t${it.endAt}\t${it.leftMs}\t${esc(it.label)}" }

    fun decodeTimers(text: String): List<ClockTimer> = text.lines().mapNotNull { line ->
        val f = line.split('\t')
        runCatching { ClockTimer(f[0].toLong(), unesc(f[4]), f[1].toLong(), f[2].toLong(), f[3].toLong()) }.getOrNull()
    }

    fun encodeStopwatch(s: Stopwatch) = "${s.startedAt},${s.accumulated},${s.laps.joinToString(";")}"

    fun decodeStopwatch(text: String): Stopwatch = runCatching {
        val f = text.split(',')
        Stopwatch(f[0].toLong(), f[1].toLong(), f.getOrElse(2) { "" }.split(';').filter { it.isNotEmpty() }.map { it.toLong() })
    }.getOrDefault(Stopwatch())
}
