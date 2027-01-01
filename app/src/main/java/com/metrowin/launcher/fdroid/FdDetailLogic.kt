package com.metrowin.launcher.fdroid

/** One link found in a description: what it says and where it goes (only http and https are kept). */
class FdLink(val label: String, val url: String)

/** A piece of the long description: a heading, a paragraph or a point of a list, with the links that were in it (F133). */
class FdBlock(val kind: Kind, val text: String, val links: List<FdLink> = emptyList()) {
    enum class Kind { Heading, Paragraph, Bullet }
}

/**
 * The description of an app as the index writes it (a little HTML and lines that start with `*`) as blocks the screen can set: nothing of it is
 * run or loaded, only read as text (F133, F134).
 */
object FdDescription {
    private val ANCHOR = Regex("<a\\s[^>]*?href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val URL = Regex("https?://[^\\s<>\"')]+")
    private val TAG = Regex("<[^>]*>")
    private const val LINK_OPEN = '\u0003'
    private const val LINK_CLOSE = '\u0004'
    private const val BOLD_OPEN = '\u0001'
    private const val BOLD_CLOSE = '\u0002'

    fun parse(raw: String): List<FdBlock> {
        if (raw.isBlank()) return emptyList()
        var t = raw.replace("\r", "")
        t = ANCHOR.replace(t) { m -> m.groupValues[2] + LINK_OPEN + m.groupValues[1] + LINK_CLOSE }
        t = t.replace(Regex("(?i)</?(b|strong)>")) { if (it.value.startsWith("</")) "$BOLD_CLOSE" else "$BOLD_OPEN" }
        t = t.replace(Regex("(?i)<br\\s*/?>|</p>|</li>|</ul>|</ol>|</h[1-6]>"), "\n").replace(Regex("(?i)<li[^>]*>"), "\n* ").replace(Regex("(?i)<h[1-6][^>]*>"), "\n$BOLD_OPEN")
        t = TAG.replace(t, "")
        t = entities(t)
        val out = ArrayList<FdBlock>()
        for (line in t.split('\n')) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val links = ArrayList<FdLink>()
            var text = Regex("([^$LINK_OPEN$LINK_CLOSE]*)$LINK_OPEN([^$LINK_CLOSE]*)$LINK_CLOSE").replace(trimmed) { m ->
                val url = m.groupValues[2]
                if (url.startsWith("https://") || url.startsWith("http://")) links += FdLink(m.groupValues[1].takeLast(60).trim().ifEmpty { url }, url.take(300))
                m.groupValues[1]
            }
            val heading = text.startsWith(BOLD_OPEN) && text.endsWith(BOLD_CLOSE) && text.indexOf(BOLD_OPEN, 1) < 0
            text = text.filter { it != BOLD_OPEN && it != BOLD_CLOSE }.trim()
            if (text.isEmpty()) continue
            URL.findAll(text).forEach { u -> if (links.none { it.url == u.value }) links += FdLink(u.value.removePrefix("https://").removePrefix("http://").take(60), u.value.trimEnd('.', ',', ';', ':')) }
            val bullet = text.length > 1 && text[0] in "*-•" && text[1] == ' '
            out += when {
                bullet -> FdBlock(FdBlock.Kind.Bullet, text.substring(2).trim(), links.take(3))
                heading -> FdBlock(FdBlock.Kind.Heading, text, emptyList())
                else -> FdBlock(FdBlock.Kind.Paragraph, text, links.take(3))
            }
        }
        return out
    }

    /** The plain words of the description, tags and links gone (what the search reads). */
    fun plain(raw: String): String = parse(raw).joinToString("\n") { it.text }

    /** The first blocks that fit in [chars] letters, and whether any are left out: for the "show more" (F134). */
    fun head(blocks: List<FdBlock>, chars: Int = 500): Pair<List<FdBlock>, Boolean> {
        var used = 0
        val kept = ArrayList<FdBlock>()
        for (b in blocks) {
            if (kept.isNotEmpty() && used + b.text.length > chars) return kept to true
            kept += b
            used += b.text.length
        }
        return kept to false
    }

    private fun entities(text: String): String = text.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&")
}

/** How much an app can do with a permission. */
enum class FdRisk { Low, Medium, High }

/** The families the permissions of an app are put in (F139), in the order they are shown. */
enum class FdPermGroup(val glyph: String) {
    Location("⌖"), Media("◉"), Contacts("☺"), Phone("☎"), Storage("▤"), Calendar("▦"), Sensors("≋"), Network("⇅"), System("⚙"), Other("◇"),
}

/** What a permission is for, in groups and in how much it matters (F138, F139). The words of each one come from Android itself, in the language of the phone. */
object FdPerms {
    private val groups: Map<FdPermGroup, Set<String>> = mapOf(
        FdPermGroup.Location to setOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "ACCESS_MEDIA_LOCATION", "ACCESS_LOCATION_EXTRA_COMMANDS"),
        FdPermGroup.Media to setOf("CAMERA", "RECORD_AUDIO", "CAPTURE_AUDIO_OUTPUT", "MODIFY_AUDIO_SETTINGS"),
        FdPermGroup.Contacts to setOf("READ_CONTACTS", "WRITE_CONTACTS", "GET_ACCOUNTS", "READ_PROFILE", "WRITE_PROFILE", "AUTHENTICATE_ACCOUNTS", "MANAGE_ACCOUNTS", "USE_CREDENTIALS"),
        FdPermGroup.Phone to setOf(
            "READ_PHONE_STATE", "READ_PHONE_NUMBERS", "CALL_PHONE", "READ_CALL_LOG", "WRITE_CALL_LOG", "ANSWER_PHONE_CALLS", "PROCESS_OUTGOING_CALLS", "READ_SMS", "SEND_SMS",
            "RECEIVE_SMS", "RECEIVE_MMS", "RECEIVE_WAP_PUSH", "USE_SIP", "ADD_VOICEMAIL", "MANAGE_OWN_CALLS",
        ),
        FdPermGroup.Storage to setOf("READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "MANAGE_EXTERNAL_STORAGE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_AUDIO", "READ_MEDIA_VISUAL_USER_SELECTED", "MOUNT_UNMOUNT_FILESYSTEMS"),
        FdPermGroup.Calendar to setOf("READ_CALENDAR", "WRITE_CALENDAR"),
        FdPermGroup.Sensors to setOf("BODY_SENSORS", "BODY_SENSORS_BACKGROUND", "ACTIVITY_RECOGNITION", "HIGH_SAMPLING_RATE_SENSORS", "NFC", "UWB_RANGING", "USE_BIOMETRIC", "USE_FINGERPRINT", "TRANSMIT_IR"),
        FdPermGroup.Network to setOf("INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_WIFI_STATE", "CHANGE_WIFI_STATE", "CHANGE_NETWORK_STATE", "CHANGE_WIFI_MULTICAST_STATE", "NEARBY_WIFI_DEVICES"),
        FdPermGroup.System to setOf(
            "WAKE_LOCK", "RECEIVE_BOOT_COMPLETED", "VIBRATE", "POST_NOTIFICATIONS", "SYSTEM_ALERT_WINDOW", "REQUEST_INSTALL_PACKAGES", "REQUEST_DELETE_PACKAGES", "QUERY_ALL_PACKAGES",
            "REORDER_TASKS", "KILL_BACKGROUND_PROCESSES", "SCHEDULE_EXACT_ALARM", "USE_EXACT_ALARM", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "WRITE_SETTINGS", "DISABLE_KEYGUARD",
            "EXPAND_STATUS_BAR", "INSTALL_SHORTCUT", "BROADCAST_STICKY", "SET_WALLPAPER", "FLASHLIGHT", "PACKAGE_USAGE_STATS", "READ_LOGS", "USE_FULL_SCREEN_INTENT", "GET_TASKS", "SET_ALARM",
        ),
    )
    private val byName: Map<String, FdPermGroup> = groups.flatMap { (g, names) -> names.map { it to g } }.toMap()

    private val high = setOf(
        "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION", "CAMERA", "RECORD_AUDIO", "READ_CONTACTS", "WRITE_CONTACTS", "GET_ACCOUNTS", "READ_SMS",
        "SEND_SMS", "RECEIVE_SMS", "RECEIVE_MMS", "RECEIVE_WAP_PUSH", "CALL_PHONE", "READ_CALL_LOG", "WRITE_CALL_LOG", "READ_PHONE_STATE", "READ_PHONE_NUMBERS", "ANSWER_PHONE_CALLS",
        "PROCESS_OUTGOING_CALLS", "READ_CALENDAR", "WRITE_CALENDAR", "MANAGE_EXTERNAL_STORAGE", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO",
        "READ_MEDIA_AUDIO", "SYSTEM_ALERT_WINDOW", "REQUEST_INSTALL_PACKAGES", "QUERY_ALL_PACKAGES", "BODY_SENSORS", "BODY_SENSORS_BACKGROUND", "ACTIVITY_RECOGNITION", "PACKAGE_USAGE_STATS",
        "READ_LOGS", "WRITE_SETTINGS", "INSTALL_PACKAGES", "ACCESS_MEDIA_LOCATION",
    )
    private val medium = setOf(
        "RECEIVE_BOOT_COMPLETED", "WAKE_LOCK", "SCHEDULE_EXACT_ALARM", "USE_EXACT_ALARM", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "USE_BIOMETRIC", "USE_FINGERPRINT", "DISABLE_KEYGUARD",
        "KILL_BACKGROUND_PROCESSES", "REORDER_TASKS", "EXPAND_STATUS_BAR", "REQUEST_DELETE_PACKAGES", "NFC", "NEARBY_WIFI_DEVICES", "USE_FULL_SCREEN_INTENT", "MODIFY_AUDIO_SETTINGS", "GET_TASKS",
    )

    fun group(name: String): FdPermGroup = byName[name] ?: when {
        name.startsWith("BLUETOOTH") -> FdPermGroup.Sensors
        name.startsWith("FOREGROUND_SERVICE") || name.startsWith("BIND_") -> FdPermGroup.System
        else -> FdPermGroup.Other
    }

    fun risk(name: String): FdRisk = when {
        name in high -> FdRisk.High
        name in medium || name.startsWith("BLUETOOTH") || name.startsWith("FOREGROUND_SERVICE") -> FdRisk.Medium
        name.startsWith("BIND_ACCESSIBILITY") || name.startsWith("BIND_DEVICE_ADMIN") || name.startsWith("BIND_NOTIFICATION_LISTENER") || name.startsWith("BIND_VPN") -> FdRisk.High
        else -> FdRisk.Low
    }

    /** The permissions of an app by group, in the order of [FdPermGroup], the riskiest first inside each. */
    fun grouped(names: List<String>): List<Pair<FdPermGroup, List<String>>> =
        names.distinct().groupBy { group(it) }.toSortedMap(compareBy { it.ordinal }).map { (g, l) -> g to l.sortedWith(compareByDescending<String> { risk(it).ordinal }.thenBy { it }) }

    /** The worst risk among [names] (low for none). */
    fun worst(names: List<String>): FdRisk = names.maxOfOrNull { risk(it).ordinal }?.let { FdRisk.entries[it] } ?: FdRisk.Low
}

/** The Android of an API level in words (F147). */
object FdAndroid {
    private val names = mapOf(
        21 to "5.0", 22 to "5.1", 23 to "6", 24 to "7.0", 25 to "7.1", 26 to "8.0", 27 to "8.1", 28 to "9", 29 to "10", 30 to "11", 31 to "12", 32 to "12L", 33 to "13", 34 to "14", 35 to "15", 36 to "16",
    )

    /** `8.0` for 26; an API level this list does not know is shown as it is. */
    fun name(sdk: Int): String = names[sdk] ?: if (sdk < 21) "≤ 4.4" else "API $sdk"
}

/** The full name of a licence and the page of its text (F141). The ids are SPDX ones, as F-Droid writes them. */
object FdLicense {
    private val gnu = mapOf("GPL" to "GNU General Public License", "LGPL" to "GNU Lesser General Public License", "AGPL" to "GNU Affero General Public License")
    private val names = mapOf(
        "Apache-2.0" to "Apache License 2.0", "MIT" to "MIT License", "BSD-2-Clause" to "BSD 2-Clause License", "BSD-3-Clause" to "BSD 3-Clause License", "MPL-2.0" to "Mozilla Public License 2.0",
        "ISC" to "ISC License", "Unlicense" to "The Unlicense", "CC0-1.0" to "Creative Commons Zero v1.0", "CC-BY-SA-4.0" to "Creative Commons Attribution-ShareAlike 4.0",
        "CC-BY-4.0" to "Creative Commons Attribution 4.0", "EPL-2.0" to "Eclipse Public License 2.0", "EPL-1.0" to "Eclipse Public License 1.0", "WTFPL" to "Do What The F*ck You Want To Public License",
        "Zlib" to "zlib License", "Artistic-2.0" to "Artistic License 2.0", "OFL-1.1" to "SIL Open Font License 1.1", "EUPL-1.2" to "European Union Public Licence 1.2", "0BSD" to "BSD Zero Clause License",
        "BSL-1.0" to "Boost Software License 1.0", "MPL-1.1" to "Mozilla Public License 1.1",
    )
    private val SPDX = Regex("[A-Za-z0-9][A-Za-z0-9.+-]*")

    fun name(id: String): String {
        names[id]?.let { return it }
        val m = Regex("(GPL|LGPL|AGPL)-(\\d(?:\\.\\d)?)(-only|-or-later|\\+)?").matchEntire(id) ?: return id
        val suffix = when (m.groupValues[3]) { "-only" -> " only"; "-or-later", "+" -> " or later"; else -> "" }
        return "${gnu.getValue(m.groupValues[1])} v${m.groupValues[2]}$suffix"
    }

    /** The page of the text of the licence, or "" when the id is not one of the standard ones. */
    fun url(id: String): String = if (SPDX.matches(id) && ('-' in id || id in names) && id.length <= 40) "https://spdx.org/licenses/$id.html" else ""
}

/** Where a link to an app of F-Droid points (F121, F122). */
object FdLinks {
    private val ID = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+")
    private val PAGE = Regex("https?://(?:www\\.)?(?:f-droid\\.org|fdroid\\.link)/(?:[A-Za-z_-]{2,8}/)?packages/([A-Za-z0-9_.]+)")

    /** The package a link or a shared text names, or null. */
    fun packageOf(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val id = PAGE.find(text)?.groupValues?.get(1) ?: Regex("fdroid\\.app:([A-Za-z0-9_.]+)").find(text)?.groupValues?.get(1) ?: return null
        return id.trimEnd('.').takeIf { ID.matches(it) }
    }
}

/** What the APK that was fetched turned out to be, as Android reads it (F195). */
class FdArchive(val packageName: String, val versionCode: Long, val signers: Set<String>, val permissions: Set<String> = emptySet())

/** What the check of a fetched APK says (F195, F196, F197). */
enum class FdVerdict { Ok, Unreadable, WrongPackage, WrongVersion, SignatureMismatch, Older }

/** The decision to install or not, from facts only, so that it can be tested. */
object FdInstallCheck {
    /**
     * [archive] is the file read, null when Android could not read it. [expectedSigner] is the certificate the index names (empty when it does not),
     * [installedSigners] the ones of the app already on the phone (empty when it is not installed). A lower version than the installed one is refused
     * unless [allowDowngrade].
     */
    fun decide(
        archive: FdArchive?, expectedId: String, expectedCode: Long, expectedSigner: String, installedCode: Long?, installedSigners: Set<String>, allowDowngrade: Boolean,
    ): FdVerdict = when {
        archive == null -> FdVerdict.Unreadable
        archive.packageName != expectedId -> FdVerdict.WrongPackage
        archive.versionCode != expectedCode -> FdVerdict.WrongVersion
        archive.signers.isNotEmpty() && expectedSigner.isNotEmpty() && expectedSigner !in archive.signers -> FdVerdict.SignatureMismatch
        archive.signers.isNotEmpty() && installedSigners.isNotEmpty() && archive.signers.none { it in installedSigners } -> FdVerdict.SignatureMismatch
        installedCode != null && archive.versionCode < installedCode && !allowDowngrade -> FdVerdict.Older
        else -> FdVerdict.Ok
    }

    /**
     * The permissions the APK asks for that the index did not list (FD19), as the index writes them (without `android.permission.`), sorted. Nothing is
     * said when the index lists none: then there is nothing to compare with.
     */
    fun extraPermissions(apk: Set<String>, index: List<String>): List<String> =
        if (index.isEmpty()) emptyList() else apk.map { it.removePrefix("android.permission.") }.filter { it !in index }.distinct().sorted()

    /** The lowest `targetSdkVersion` an app may have for this Android to install it: 23 from Android 14, 24 from 15 (FD4). */
    fun minTarget(sdk: Int): Int = when { sdk >= 35 -> 24; sdk >= 34 -> 23; else -> 0 }

    /** The app is made for a level this Android refuses to install (FD4); false when the index gives no level. */
    fun targetTooOld(target: Int, sdk: Int): Boolean = target in 1 until minTarget(sdk)

    /** The certificate of the release does not match the one of the app on the phone: it cannot be updated, only replaced after removing it (F149, F150). */
    fun differs(installedSigners: Set<String>, releaseSigner: String): Boolean = installedSigners.isNotEmpty() && releaseSigner.isNotEmpty() && releaseSigner !in installedSigners
}

/** "Apps like this" (FD5): the apps of the same categories, those that share words with the name and the summary first, then the categories, then the freshest. All on the phone. */
object FdSimilar {
    private val STOP = setOf("with", "that", "this", "from", "your", "have", "free", "open", "source", "android", "application", "simple", "easy", "using", "based", "more", "into", "other", "which", "will", "just")

    fun words(a: FdApp): Set<String> = FdText.words(a.name + " " + a.summary).filter { it.length >= 4 && it !in STOP }.toSet()

    /** [candidates] come freshest first and stay in that order among equals. */
    fun rank(app: FdApp, candidates: List<FdApp>): List<FdApp> {
        val mine = words(app)
        return candidates.sortedByDescending { c -> 2 * (words(c) intersect mine).size + c.categories.count { it in app.categories } }
    }
}
