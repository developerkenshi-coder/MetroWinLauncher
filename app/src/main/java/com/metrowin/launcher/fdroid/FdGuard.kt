package com.metrowin.launcher.fdroid

import java.net.URL

/**
 * The checks on what comes from the network and on what is shown about it, apart from the screens so they can be tested (F302 to F306, F309, F319 to F324).
 * Nothing here reads the network or the phone.
 */
object FdGuard {
    /** An index may be at most a day ahead of the clock of the phone (the two clocks are never the same). */
    const val FUTURE_SLACK_MS = 86_400_000L

    /** The time of an index in milliseconds: the format says milliseconds, an old repository may say seconds. */
    fun millis(t: Long): Long = if (t in 1 until 100_000_000_000L) t * 1000 else t

    /** Whether the signed entry of a repository is believable: not from the future (F303) and not older than the one already kept (F302, a rollback). */
    fun checkStamp(new: Long, kept: Long, now: Long): FdError = when {
        millis(new) > now + FUTURE_SLACK_MS -> FdError.Future
        kept > 0 && new > 0 && millis(new) < millis(kept) -> FdError.Rollback
        else -> FdError.None
    }

    /** An answer that is a web page cannot be an APK, an index or a picture (F305). */
    fun badType(contentType: String?): Boolean = contentType.orEmpty().trim().lowercase().let { it.startsWith("text/html") || it.startsWith("application/xhtml") }

    /** The first bytes of a PNG, JPEG, GIF or WebP file (F305). */
    fun isPicture(head: ByteArray): Boolean {
        fun at(vararg b: Int) = head.size >= b.size && b.indices.all { head[it] == b[it].toByte() }
        return at(0x89, 0x50, 0x4E, 0x47) || at(0xFF, 0xD8, 0xFF) || at(0x47, 0x49, 0x46, 0x38) ||
            (at(0x52, 0x49, 0x46, 0x46) && head.size >= 12 && head[8] == 'W'.code.toByte() && head[9] == 'E'.code.toByte() && head[10] == 'B'.code.toByte() && head[11] == 'P'.code.toByte())
    }

    /** A zip (an APK, a jar) starts with `PK` (F305). */
    fun isZip(head: ByteArray): Boolean = head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2] == 3.toByte() && head[3] == 4.toByte()

    /** The size a picture may have once decoded, in pixels (F306): a small file can hold a huge canvas. */
    const val MAX_SIDE = 16_384
    const val MAX_PIXELS = 40_000_000L

    fun pictureSizeOk(width: Int, height: Int): Boolean = width in 1..MAX_SIDE && height in 1..MAX_SIDE && width.toLong() * height <= MAX_PIXELS

    // ---- links (F308, F309) ----

    private val TRACKERS = Regex("(?i)(utm_[a-z_]+|fbclid|gclid|dclid|msclkid|mc_cid|mc_eid|igshid|yclid|_hsenc|_hsmi|mkt_tok|ref_src|spm)")

    /** [url] without the parameters that only tell the site where the visitor came from (F309); the rest is as it was. */
    fun cleanUrl(url: String): String {
        val hash = url.indexOf('#').let { if (it < 0) "" else url.substring(it) }
        val noHash = if (hash.isEmpty()) url else url.substring(0, url.length - hash.length)
        val at = noHash.indexOf('?')
        if (at < 0) return url
        val keep = noHash.substring(at + 1).split('&').filter { it.isNotEmpty() && !TRACKERS.matches(it.substringBefore('=')) }
        return noHash.substring(0, at) + (if (keep.isEmpty()) "" else "?" + keep.joinToString("&")) + hash
    }

    /** The address as the user must see it before it opens: the host first, in full (F308). The host is what a link really goes to. */
    fun hostOf(url: String): String = runCatching { URL(url).host }.getOrDefault("")

    /** Only http and https links are ever opened. */
    fun openable(url: String): Boolean = url.startsWith("https://") || url.startsWith("http://")

    // ---- the profile of privacy (F319) ----

    /** What each kind of permission costs a person who installs the app, in points; the anti-features that harm the user cost more. */
    private val COST = mapOf(
        FdPermGroup.Location to 2, FdPermGroup.Contacts to 2, FdPermGroup.Phone to 3, FdPermGroup.Media to 2, FdPermGroup.Calendar to 1, FdPermGroup.Storage to 1, FdPermGroup.Sensors to 1,
    )
    private val HARMFUL_ANTI = setOf("Tracking", "Ads", "NonFreeNet", "NonFreeDep", "NonFreeAdd", "KnownVuln", "NonFreeAssets", "UpstreamNonFree")

    /** A letter from A (asks for little, tells nobody) to E (asks for a lot, or tracks), worked out on the phone from the permissions and the anti-features. */
    fun privacyGrade(permissions: List<String>, anti: List<String>): Char {
        val perms = permissions.map { it.substringAfterLast('.') }.distinct()
        var points = perms.filter { FdPerms.risk(it) == FdRisk.High }.sumOf { COST[FdPerms.group(it)] ?: 1 }
        points += anti.sumOf { if (it in HARMFUL_ANTI) 3 else 1 }
        if (perms.none { it == "INTERNET" }) points = maxOf(0, points - 1)
        return when {
            points == 0 -> 'A'
            points <= 2 -> 'B'
            points <= 5 -> 'C'
            points <= 9 -> 'D'
            else -> 'E'
        }
    }

    // ---- the apps on the phone (F321 to F324) ----

    /** The installed apps with at least half as many permissions again as the average of the catalog in their first category, and three more (F321). */
    fun heavy(installed: List<FdApp>, catalog: List<FdApp>): List<FdApp> {
        val average = catalog.filter { it.categories.isNotEmpty() }.groupBy { it.categories.first() }.mapValues { e -> e.value.map { it.permissions.size }.average() }
        return installed.filter { a ->
            val avg = a.categories.firstOrNull()?.let { average[it] } ?: return@filter false
            a.permissions.size >= avg * 1.5 && a.permissions.size - avg >= 3
        }
    }

    /** The installed apps that the catalog lists with an anti-feature (F322). */
    fun withAnti(installed: List<FdApp>): List<FdApp> = installed.filter { it.anti.isNotEmpty() }

    /** The packages whose key on the phone is not the one the catalog gives (F323, F324): nothing is said when either side does not know its key. */
    fun otherKey(onPhone: Map<String, Set<String>>, catalog: Map<String, String>): List<String> =
        onPhone.filter { (id, keys) -> keys.isNotEmpty() && catalog[id].orEmpty().isNotEmpty() && catalog.getValue(id) !in keys }.keys.sorted()

    /** How long ago an app was used, as a group: 0 this week, 1 this month, 2 in the last three months, 3 longer or never (F354, F355). */
    fun useBucket(last: Long, now: Long): Int = (now - last).let { age -> if (last <= 0) 3 else if (age < 7 * 86_400_000L) 0 else if (age < 30 * 86_400_000L) 1 else 2 }

    /** The space an app takes, as a group: 0 from 100 MB, 1 from 10 MB, 2 less (F356). */
    fun sizeBucket(bytes: Long): Int = if (bytes >= 100L shl 20) 0 else if (bytes >= 10L shl 20) 1 else 2

    // ---- permissions that deserve a word before an install (F316) ----

    private val GRAVE = setOf("READ_SMS", "SEND_SMS", "RECEIVE_SMS", "RECEIVE_MMS", "READ_CALL_LOG", "PROCESS_OUTGOING_CALLS", "MANAGE_EXTERNAL_STORAGE", "INSTALL_PACKAGES", "REQUEST_INSTALL_PACKAGES")

    /** The permissions very sensitive on their own: texts, the call log, every file, installing apps, the accessibility service and the device administrator (F316). */
    fun grave(permissions: List<String>): List<String> = permissions.map { it.substringAfterLast('.') }.filter { it in GRAVE || it.startsWith("BIND_ACCESSIBILITY") || it.startsWith("BIND_DEVICE_ADMIN") }.distinct()

    /** The ones F-Droid itself lists as worth watching: seeing every app, drawing over others, every file (F318). */
    private val WIDE = setOf("QUERY_ALL_PACKAGES", "MANAGE_EXTERNAL_STORAGE", "SYSTEM_ALERT_WINDOW")

    fun wide(permissions: List<String>): List<String> = permissions.map { it.substringAfterLast('.') }.filter { it in WIDE }.distinct()
}
