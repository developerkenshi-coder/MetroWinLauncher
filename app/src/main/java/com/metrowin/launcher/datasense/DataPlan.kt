package com.metrowin.launcher.datasense

import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** One month of the history of use: Wi-Fi and mobile bytes. */
data class MonthUse(val month: YearMonth, val wifi: Long, val mobile: Long)

/** The pure arithmetic of the alerts and of the extra readings of the app. Tested. */
object DataPlan {
    private const val HOUR = 3_600_000L
    const val HOT_CELSIUS = 42f
    private const val COOL_CELSIUS = 40f
    const val CHARGE_STOP = 80
    private const val FINGERPRINT = 64 * 1024

    /** What can still be used each day until the cycle ends (today included), or null with no limit or when it is used up. */
    fun dailyQuota(used: Long, limit: Long, nowMs: Long, cycleEndMs: Long): Long? {
        if (limit <= 0 || used >= limit) return null
        val daysLeft = ((cycleEndMs - nowMs + 86_400_000L - 1) / 86_400_000L).coerceAtLeast(1L)
        return (limit - used) / daysLeft
    }

    /** The end of the cycle (epoch ms) when the reminder is due now and not told yet for that cycle; null otherwise. */
    fun renewalDue(now: ZonedDateTime, billDay: Int, daysBefore: Int, announcedEnd: Long): Long? {
        val end = DataPeriods.cycleEnd(now, billDay)
        val endMs = end.toInstant().toEpochMilli()
        if (endMs == announcedEnd) return null
        return if (!now.toLocalDate().isBefore(end.toLocalDate().minusDays(daysBefore.coerceIn(1, 7).toLong()))) endMs else null
    }

    /** The Monday of the week of [day]. */
    fun weekStart(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** The day of the cycle [now] is on, counting the first as 1. */
    fun cycleDay(start: ZonedDateTime, now: ZonedDateTime): Int = (ChronoUnit.DAYS.between(start.toLocalDate(), now.toLocalDate()) + 1).toInt().coerceAtLeast(1)

    /** Lines "package:value" of a list the user keeps (a threshold of data or of minutes for each app). Bad lines are dropped. */
    fun parseMap(text: String): Map<String, Long> = text.lineSequence().mapNotNull { line ->
        val at = line.lastIndexOf(':')
        if (at <= 0) null else line.substring(at + 1).toLongOrNull()?.takeIf { it > 0 }?.let { line.substring(0, at) to it }
    }.toMap()

    fun formatMap(map: Map<String, Long>): String = map.entries.joinToString("\n") { "${it.key}:${it.value}" }

    /** The packages whose [use] reached their [limits] and that [told] does not hold yet. */
    fun over(limits: Map<String, Long>, use: Map<String, Long>, told: Set<String>): List<String> =
        limits.filter { (pkg, max) -> pkg !in told && (use[pkg] ?: 0L) >= max }.keys.toList()

    /** Apps of [sizes] (package to bytes) of at least [minBytes] not opened for [days] days, or never in what Android remembers; the biggest first. */
    fun unused(sizes: List<Pair<String, Long>>, lastUsed: Map<String, Long>, nowMs: Long, days: Int, minBytes: Long, skip: (String) -> Boolean): List<Pair<String, Long>> =
        sizes.filter { (pkg, bytes) -> bytes >= minBytes && !skip(pkg) && (lastUsed[pkg] ?: 0L).let { it <= 0L || nowMs - it >= days * 86_400_000L } }
            .sortedByDescending { it.second }

    /** The hash of the first and last 64 KB of a file and its size: two files with the same name and size are the same file only if this agrees. */
    fun fingerprint(channel: SeekableByteChannel): String {
        val size = channel.size()
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteBuffer.allocate(FINGERPRINT)
        fun feed(from: Long, length: Int) {
            buffer.clear().limit(length)
            channel.position(from)
            while (buffer.hasRemaining() && channel.read(buffer) > 0) { /* fill */ }
            digest.update(buffer.array(), 0, buffer.position())
        }
        feed(0, minOf(size, FINGERPRINT.toLong()).toInt())
        if (size > FINGERPRINT) feed(maxOf(size - FINGERPRINT, FINGERPRINT.toLong()), minOf(size - FINGERPRINT, FINGERPRINT.toLong()).toInt())
        return digest.digest().joinToString("") { "%02x".format(it) } + ":" + size
    }

    /** Splits each group of possible duplicates by [key] (null: cannot be read, the file is left out) and keeps the parts that still have two. */
    fun <T> splitByContent(groups: List<List<T>>, key: (T) -> String?): List<List<T>> =
        groups.flatMap { group -> group.groupBy(key).filterKeys { it != null }.values.filter { it.size > 1 } }

    /** The capacity of the battery in mAh as the charge counter and the percent give it, or null when they are too small to say. */
    fun capacityMah(microAmpHours: Long?, percent: Int): Int? =
        if (microAmpHours == null || microAmpHours <= 0 || percent < 20) null else (microAmpHours / 10.0 / percent).toInt()

    /** The months of [days] (day, Wi-Fi, mobile) in the latest [count] ones, the oldest first; the months between with no day are empty. */
    fun monthly(days: List<Triple<Long, Long, Long>>, count: Int = 12): List<MonthUse> {
        val sums = sortedMapOf<YearMonth, LongArray>()
        days.forEach { (day, wifi, mobile) ->
            val sum = sums.getOrPut(YearMonth.from(LocalDate.ofEpochDay(day))) { LongArray(2) }
            sum[0] += wifi; sum[1] += mobile
        }
        if (sums.isEmpty()) return emptyList()
        val last = sums.lastKey()
        return (count - 1 downTo 0).map { last.minusMonths(it.toLong()) }.dropWhile { it !in sums && it < sums.firstKey() }
            .map { MonthUse(it, sums[it]?.get(0) ?: 0L, sums[it]?.get(1) ?: 0L) }
    }

    /** The bars of [months]: label is the number of the month, the span is the month in [zone]. */
    fun monthBars(months: List<MonthUse>, zone: ZoneId): List<Pair<DataBucket, Pair<Long, Long?>>> = months.map {
        DataBucket(it.month.monthValue.toString(), it.month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(), it.month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()) to (it.wifi to (it.mobile as Long?))
    }

    /** True when the look at the limit is due: every hour from half of the limit on, every 6 hours under it, and always the first time. */
    fun checkDue(used: Long?, limit: Long, lastMs: Long, nowMs: Long, adaptive: Boolean): Boolean {
        if (!adaptive || used == null || lastMs <= 0L || limit <= 0L) return true
        return nowMs - lastMs >= (if (used * 2 < limit) 6 * HOUR else HOUR) - 60_000L
    }

    /** The state after one reading of the heat: whether to tell now, and whether the phone is flagged as hot (flag clears under 40 degrees). */
    fun heat(celsius: Float, flagged: Boolean): Pair<Boolean, Boolean> = when {
        celsius >= HOT_CELSIUS -> !flagged to true
        celsius < COOL_CELSIUS -> false to false
        else -> false to flagged
    }

    /** The same for "charged to 80 %": told once for each time the phone is plugged in. */
    fun chargeStop(percent: Int, charging: Boolean, flagged: Boolean): Pair<Boolean, Boolean> = when {
        !charging -> false to false
        percent >= CHARGE_STOP -> !flagged to true
        else -> false to flagged
    }

    /** Addresses to show: no link-local ones, no repeats, at most [max]. */
    fun addresses(all: List<String>, max: Int = 4): List<String> =
        all.map { it.substringBefore('%') }.filterNot { it.startsWith("fe80", ignoreCase = true) }.distinct().take(max)

    /** The apps with the most traffic, as lines "name: bytes" in [format]; at most [n]. */
    fun topApps(apps: List<AppData>, n: Int = 5): List<AppData> = apps.filter { !it.tethering }.sortedByDescending { it.total }.take(n)
}

/** The text of the shared report. Pure, so it is tested. */
object DataSenseReport {
    fun build(title: String, totals: List<String>, change: String?, topTitle: String, top: List<Pair<String, String>>): String = buildString {
        append(title).append('\n')
        totals.forEach { append(it).append('\n') }
        change?.let { append(it).append('\n') }
        if (top.isNotEmpty()) {
            append('\n').append(topTitle).append('\n')
            top.forEachIndexed { i, (name, size) -> append(i + 1).append(". ").append(name).append(": ").append(size).append('\n') }
        }
    }.trimEnd()
}
