package com.metrowin.launcher.fdroid

/**
 * One app of the catalog as the lists show it: the version this phone can run (or, when none can, the newest one and why not).
 * The long texts ([description], [whatsNew]) are read only for the page of one app, so a list of thousands stays small.
 */
class FdApp(
    val id: String,
    val name: String,
    val summary: String = "",
    val description: String = "",
    /** The path of the icon under [base], or "". */
    val icon: String = "",
    val categories: List<String> = emptyList(),
    val updated: Long = 0,
    val versionName: String = "",
    val versionCode: Long = 0,
    /** The path of the APK under [base]. */
    val apk: String = "",
    val sha256: String = "",
    val size: Long = 0,
    val permissions: List<String> = emptyList(),
    val added: Long = 0,
    val license: String = "",
    val author: String = "",
    val anti: List<String> = emptyList(),
    val minSdk: Int = 0,
    /** "" when this phone can run it, else "sdk" (Android too old) or "abi" (no code for this processor). */
    val compat: String = "",
    /** The texts of the app exist in the language of the phone. */
    val localized: Boolean = true,
    /** The repository the app comes from and its address (no trailing slash). */
    val repo: Long = 1,
    val repoName: String = "",
    val base: String = FdroidIndex.REPO,
    val web: String = "",
    val source: String = "",
    val issues: String = "",
    val changelog: String = "",
    val donate: String = "",
    val whatsNew: String = "",
    /** The paths under [base] of the screenshots of the phone and of the cover picture (F131, F132). */
    val shots: List<String> = emptyList(),
    val feature: String = "",
    val translation: String = "",
    /** The languages the texts of the app exist in (F166). */
    val langs: List<String> = emptyList(),
    val target: Int = 0,
    /** SHA-256 (hex) of the certificate that signs the release shown (F149). */
    val signer: String = "",
    val abis: List<String> = emptyList(),
    val beta: Boolean = false,
    /** What the repository says of each anti-feature of this release, by id (F184). */
    val antiText: Map<String, String> = emptyMap(),
) {
    val iconUrl get() = if (icon.isEmpty()) "" else base + icon
    val apkUrl get() = base + apk
}

/** [app] as the release [v] of it: what a release has of its own is taken from it, the rest stays (F28, F137). */
fun FdApp.withVersion(v: FdVersion): FdApp = FdApp(
    id, name, summary, description, icon, categories, updated, v.name, v.code, v.apk, v.sha256, v.size, v.permissions.ifEmpty { permissions }, added, license, author, v.anti, v.minSdk, v.compat, localized,
    repo, repoName, base, web, source, issues, changelog, donate, v.whatsNew, shots, feature, translation, langs, v.target, v.signer, v.abis, v.beta, antiText,
)

/** One release of an app, kept so an older one can be chosen (F29). */
class FdVersion(
    val code: Long,
    val name: String,
    val apk: String,
    val sha256: String,
    val size: Long,
    val minSdk: Int,
    val added: Long,
    val beta: Boolean,
    val anti: List<String>,
    val compat: String,
    val whatsNew: String = "",
    val target: Int = 0,
    val signer: String = "",
    val abis: List<String> = emptyList(),
    val permissions: List<String> = emptyList(),
)

/** A repository: where the catalog comes from. [fingerprint] is the SHA-256 of the key that signs it (hex, lower case); empty until the first fetch pins it. */
class FdRepo(
    val id: Long,
    val name: String,
    val url: String,
    val fingerprint: String,
    val enabled: Boolean,
    val priority: Int,
    val builtin: Boolean,
    /** The time of the index that is kept (the repository's own clock), 0 when none. */
    val stamp: Long = 0,
    val fetched: Long = 0,
    val error: String = "",
    val apps: Int = 0,
    val maxAgeDays: Int = 14,
    val mirrors: List<String> = emptyList(),
    /** The hash of the index kept, from its signed entry. */
    val sha: String = "",
    val format: Int = 2,
) {
    val host: String get() = runCatching { java.net.URL(url).host }.getOrDefault("")
}

/** What a fetch of the index can end in. */
enum class FdError { None, Offline, Dns, Certificate, Slow, Http, Corrupt, Signature, Fingerprint, Format, Disk, Blocked, Other, Rollback, Future }

/** The ways to order a list; [Relevance] is for a search only. */
enum class FdSort { Relevance, Name, Updated, Added, Size }

/** What the phone has of an app, for the filter of F57. */
enum class FdState { Any, NotInstalled, Installed, Updatable }

/** How long ago an app was updated, for the filter of F54. */
enum class FdAge(val days: Int) { Any(0), Month(30), Year(365), Stale(730) }

/**
 * Everything the lists can be narrowed by. Each field that is empty/zero/false does not narrow; [describe] lists the ones that do,
 * so the top of a list can say what is on (F62). Kept as text for the saved filters (F61).
 */
data class FdFilter(
    val categories: Set<String> = emptySet(),
    val licenses: Set<String> = emptySet(),
    /** Anti-features the app must not have. */
    val noAnti: Set<String> = emptySet(),
    val onlyFree: Boolean = false,
    val noInternet: Boolean = false,
    val noLocation: Boolean = false,
    val noContacts: Boolean = false,
    /** Largest APK in megabytes, 0 for any. */
    val maxSizeMb: Int = 0,
    val age: FdAge = FdAge.Any,
    /** The oldest Android the app may need to run on (minSdk at most this), 0 for any. */
    val sdkUpTo: Int = 0,
    /** The newest Android it needs at least (minSdk at least this), 0 for any. */
    val sdkFrom: Int = 0,
    val localized: Boolean = false,
    val state: FdState = FdState.Any,
) {
    val active: Boolean get() = this != FdFilter()

    fun toJson(): String = org.json.JSONObject()
        .put("c", org.json.JSONArray(categories.toList())).put("l", org.json.JSONArray(licenses.toList())).put("na", org.json.JSONArray(noAnti.toList()))
        .put("f", onlyFree).put("ni", noInternet).put("nl", noLocation).put("nc", noContacts).put("mb", maxSizeMb).put("ag", age.name)
        .put("su", sdkUpTo).put("sf", sdkFrom).put("lo", localized).put("st", state.name).toString()

    companion object {
        fun fromJson(text: String?): FdFilter = runCatching {
            val o = org.json.JSONObject(text ?: return FdFilter())
            fun set(key: String) = o.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) }.toSet() }.orEmpty()
            FdFilter(
                set("c"), set("l"), set("na"), o.optBoolean("f"), o.optBoolean("ni"), o.optBoolean("nl"), o.optBoolean("nc"), o.optInt("mb"),
                FdAge.entries.firstOrNull { it.name == o.optString("ag") } ?: FdAge.Any, o.optInt("su"), o.optInt("sf"), o.optBoolean("lo"),
                FdState.entries.firstOrNull { it.name == o.optString("st") } ?: FdState.Any,
            )
        }.getOrDefault(FdFilter())
    }
}

/** The permissions that tell an app reaches the network, the position or the contacts (F52). */
object FdPermissions {
    val network = setOf("INTERNET")
    val location = setOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION")
    val contacts = setOf("READ_CONTACTS", "WRITE_CONTACTS", "GET_ACCOUNTS")
}
