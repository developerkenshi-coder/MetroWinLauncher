package com.metrowin.launcher.fdroid

import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONObject
import java.io.Reader

/** What the phone is, for the choice of the version of an app and of the words to show. */
class FdEnv(
    /** The languages to prefer, in order: `it-IT`, `it`. English is always tried after them. */
    val locales: List<String>,
    val sdk: Int,
    val abis: Set<String>,
    /** Keep the names and summaries of every language for the search (F23), not only the ones of the phone and English. */
    val allLanguages: Boolean = false,
)

/**
 * The index of a repository (`index-v2.json`, tens of megabytes) read as a stream: one app is in memory at a time. For each app it hands over
 * the line of the list (the newest version this phone can run, or the newest and why not), the releases kept for going back and the words
 * that are only searched. Nothing is trusted: sizes are capped, a version without a proper hash or file name is left out.
 */
object FdroidIndex {
    const val HOST = "f-droid.org"
    const val REPO = "https://f-droid.org/repo"
    private const val MAX_DESCRIPTION = 800
    private const val MAX_LONG = 6000
    /** The most a name or a summary keeps: a row of a list is not a page (F471). */
    const val MAX_NAME = 300
    private const val MAX_NEWS = 1500
    private const val MAX_SHOTS = 12
    private const val MAX_PERMISSIONS = 120
    private const val MAX_VERSIONS = 8
    private const val MAX_ALT = 600

    private val FALLBACK = listOf("en-US", "en-GB", "en")

    /** Reads the index from [reader] and calls [onApp] for each app; returns what the index says of its repository. */
    fun parse(reader: Reader, env: FdEnv, onApp: (FdParsed) -> Unit): FdRepoInfo {
        var info = FdRepoInfo()
        val wanted = (env.locales + FALLBACK).distinct()
        JsonReader(reader).use { json ->
            json.beginObject()
            while (json.hasNext()) {
                when (json.nextName()) {
                    "repo" -> info = readRepo(json, wanted)
                    "packages" -> {
                        json.beginObject()
                        while (json.hasNext()) readApp(json, json.nextName(), wanted, env)?.let(onApp)
                        json.endObject()
                    }
                    else -> json.skipValue()
                }
            }
        }
        return info
    }

    /** The apps only, for the callers that want a list (the tests). */
    fun parse(reader: Reader, env: FdEnv): List<FdApp> = ArrayList<FdApp>().also { out -> parse(reader, env) { out += it.app } }

    // ---- the repository ----

    private fun readRepo(json: JsonReader, wanted: List<String>): FdRepoInfo {
        var name = ""
        var stamp = 0L
        val mirrors = ArrayList<String>()
        var categories = emptyMap<String, String>()
        var anti = emptyMap<String, String>()
        var antiWords = emptyMap<String, String>()
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "name" -> name = pick(texts(json, wanted), wanted)
                "categories" -> categories = labels(json, wanted).first
                "antiFeatures" -> labels(json, wanted).let { anti = it.first; antiWords = it.second }
                "timestamp" -> stamp = long(json)
                "mirrors" -> {
                    if (json.peek() != JsonToken.BEGIN_ARRAY) json.skipValue() else {
                        json.beginArray()
                        while (json.hasNext()) {
                            if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); continue }
                            json.beginObject()
                            while (json.hasNext()) if (json.nextName() == "url" && json.peek() == JsonToken.STRING) json.nextString().let { if (it.startsWith("https://")) mirrors += it.trimEnd('/') } else json.skipValue()
                            json.endObject()
                        }
                        json.endArray()
                    }
                }
                else -> json.skipValue()
            }
        }
        json.endObject()
        return FdRepoInfo(name = name, stamp = stamp, mirrors = mirrors.take(30), categories = categories, antiFeatures = anti, antiDescriptions = antiWords)
    }

    /** `{"Games": {"name": {"it": "Giochi"}}}` as id to name in the language of the phone (F51, F85), and the same for the "description" (F140). */
    private fun labels(json: JsonReader, wanted: List<String>): Pair<Map<String, String>, Map<String, String>> {
        if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); return emptyMap<String, String>() to emptyMap() }
        val names = LinkedHashMap<String, String>()
        val words = LinkedHashMap<String, String>()
        json.beginObject()
        while (json.hasNext()) {
            val id = json.nextName()
            if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); continue }
            json.beginObject()
            while (json.hasNext()) when (json.nextName()) {
                "name" -> pick(texts(json, wanted), wanted).takeIf { it.isNotEmpty() }?.let { names[id] = it }
                "description" -> pick(texts(json, wanted), wanted).takeIf { it.isNotEmpty() }?.let { words[id] = it.take(300) }
                else -> json.skipValue()
            }
            json.endObject()
        }
        json.endObject()
        return names to words
    }

    // ---- an app ----

    private class Meta(
        var name: String = "", var summary: String = "", var description: String = "", var icon: String = "", var categories: List<String> = emptyList(),
        var updated: Long = 0, var added: Long = 0, var license: String = "", var author: String = "", var web: String = "", var source: String = "",
        var issues: String = "", var changelog: String = "", var donate: String = "", var localized: Boolean = false, var alt: String = "",
        var shots: List<String> = emptyList(), var feature: String = "", var translation: String = "", var langs: List<String> = emptyList(),
    )

    internal class Release(
        val code: Long, val name: String, val apk: String, val sha: String, val size: Long, val minSdk: Int, val added: Long,
        val beta: Boolean, val anti: List<String>, val compat: String, val permissions: List<String>, val news: String,
        val target: Int = 0, val signer: String = "", val abis: List<String> = emptyList(), val antiText: Map<String, String> = emptyMap(),
    )

    private fun readApp(json: JsonReader, id: String, wanted: List<String>, env: FdEnv): FdParsed? {
        val meta = Meta()
        val releases = ArrayList<Release>()
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "metadata" -> readMeta(json, wanted, env, meta)
                "versions" -> {
                    json.beginObject()
                    while (json.hasNext()) {
                        json.nextName()
                        readRelease(json, wanted, env)?.let(releases::add)
                    }
                    json.endObject()
                }
                else -> json.skipValue()
            }
        }
        json.endObject()
        val best = chooseCurrent(releases) ?: return null
        val kept = releases.sortedByDescending { it.code }.take(MAX_VERSIONS)
        val app = FdApp(
            id = id, name = meta.name.take(MAX_NAME).ifBlank { id }, summary = meta.summary.take(MAX_NAME), description = meta.description, icon = meta.icon, categories = meta.categories,
            updated = meta.updated, versionName = best.name, versionCode = best.code, apk = best.apk, sha256 = best.sha, size = best.size,
            permissions = best.permissions, added = meta.added, license = meta.license, author = meta.author, anti = best.anti, minSdk = best.minSdk,
            compat = best.compat, localized = meta.localized, web = meta.web, source = meta.source, issues = meta.issues, changelog = meta.changelog,
            donate = meta.donate, whatsNew = best.news, shots = meta.shots, feature = meta.feature, translation = meta.translation, langs = meta.langs,
            target = best.target, signer = best.signer, abis = best.abis, beta = best.beta, antiText = best.antiText,
        )
        val versions = kept.map { FdVersion(it.code, it.name, it.apk, it.sha, it.size, it.minSdk, it.added, it.beta, it.anti, it.compat, it.news, it.target, it.signer, it.abis, it.permissions) }
        // What is only searched: the long text, what the newest release says, and the names in the other languages.
        return FdParsed(app, versions, listOf(clean(meta.description), recentNews(listOf(best.news) + kept.take(3).map { it.news }), meta.alt).filter { it.isNotBlank() }.joinToString(" "))
    }

    /** The lines of the notes of the last releases (the first one, and the three newest), each cut and the whole capped, to be searched (FD8). */
    internal fun recentNews(notes: List<String>): String =
        notes.map { it.trim().take(NEWS_EACH) }.filter { it.isNotEmpty() }.distinct().joinToString(" ").take(NEWS_ALL)

    private const val NEWS_EACH = 500
    private const val NEWS_ALL = 1500

    /** The newest release of the stable channel that runs here; else the newest that does not (shown with its reason); else, when there is only a beta, that. */
    internal fun chooseCurrent(releases: List<Release>): Release? {
        val stable = releases.filter { !it.beta }.ifEmpty { releases }
        return stable.filter { it.compat.isEmpty() }.maxByOrNull { it.code } ?: stable.maxByOrNull { it.code }
    }

    private fun readMeta(json: JsonReader, wanted: List<String>, env: FdEnv, meta: Meta) {
        val alt = LinkedHashSet<String>()
        val langs = HashSet<String>()
        val donate = ArrayList<String>()
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "name" -> meta.name = pick(texts(json, wanted, env, alt), wanted)
                "summary" -> { val t = texts(json, wanted, env, alt); meta.summary = pick(t, wanted); meta.localized = meta.localized || hasLocale(t, env) }
                "description" -> { val t = texts(json, wanted, keys = langs); meta.description = pick(t, wanted).trim().take(MAX_LONG); meta.localized = meta.localized || hasLocale(t, env) }
                "icon" -> meta.icon = readIcon(json, wanted)
                "categories" -> meta.categories = strings(json)
                "lastUpdated" -> meta.updated = long(json)
                "added" -> meta.added = long(json)
                "license" -> meta.license = string(json)
                "authorName" -> meta.author = string(json)
                "webSite" -> meta.web = string(json)
                "sourceCode" -> meta.source = string(json)
                "issueTracker" -> meta.issues = string(json)
                "changelog" -> meta.changelog = string(json)
                "donate" -> donate += strings(json).filter { it.startsWith("https://") || it.startsWith("http://") }
                "liberapay" -> string(json).takeIf { it.isNotEmpty() }?.let { donate += "https://liberapay.com/" + it.filter { c -> c.isLetterOrDigit() || c in "_-." } }
                "openCollective" -> string(json).takeIf { it.isNotEmpty() }?.let { donate += "https://opencollective.com/" + it.filter { c -> c.isLetterOrDigit() || c in "_-." } }
                "bitcoin" -> string(json).takeIf { it.isNotEmpty() }?.let { donate += "bitcoin:" + it.filter { c -> c.isLetterOrDigit() } }
                "translation" -> meta.translation = string(json)
                "featureGraphic" -> meta.feature = readIcon(json, wanted)
                "screenshots" -> meta.shots = readShots(json, wanted)
                else -> json.skipValue()
            }
        }
        json.endObject()
        meta.donate = donate.distinct().joinToString("\n")
        meta.langs = langs.sorted()
        meta.alt = alt.joinToString(" ").take(MAX_ALT)
    }

    private fun hasLocale(map: Map<String, String>, env: FdEnv): Boolean {
        val own = env.locales.firstOrNull()?.substringBefore('-') ?: return true
        // English phone: the English text is the one of the phone.
        return map.keys.any { it.substringBefore('-') == own } || (own == "en" && map.isNotEmpty())
    }

    /** A map of language to text. Only the languages in [wanted] are kept, or all of them when [env] asks (their texts go to [alt] too, for the search). */
    private fun texts(json: JsonReader, wanted: List<String>, env: FdEnv? = null, alt: MutableSet<String>? = null, keys: MutableSet<String>? = null): Map<String, String> {
        if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); return emptyMap() }
        val map = HashMap<String, String>()
        json.beginObject()
        while (json.hasNext()) {
            val key = json.nextName()
            if (json.peek() != JsonToken.STRING) { json.skipValue(); continue }
            val value = json.nextString()
            keys?.add(key.substringBefore('-'))
            if (key in wanted) map[key] = value else if (env?.allLanguages == true && alt != null && alt.size < 40) alt += value.take(120)
        }
        json.endObject()
        return map
    }

    private fun pick(map: Map<String, String>, wanted: List<String>): String = wanted.firstNotNullOfOrNull { map[it] }.orEmpty()

    private fun readIcon(json: JsonReader, wanted: List<String>): String {
        if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); return "" }
        val map = HashMap<String, String>()
        json.beginObject()
        while (json.hasNext()) {
            val key = json.nextName()
            if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); continue }
            json.beginObject()
            while (json.hasNext()) if (json.nextName() == "name" && json.peek() == JsonToken.STRING) map[key] = json.nextString() else json.skipValue()
            json.endObject()
        }
        json.endObject()
        return pick(map, wanted).ifEmpty { map.values.firstOrNull().orEmpty() }
    }

    /** `{"phone": {"en-US": [{"name": "/x/en-US/phoneScreenshots/1.png"}]}}` as the paths of the phone ones in the best language (F131). */
    private fun readShots(json: JsonReader, wanted: List<String>): List<String> {
        if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); return emptyList() }
        val byLang = HashMap<String, List<String>>()
        json.beginObject()
        while (json.hasNext()) {
            if (json.nextName() != "phone" || json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); continue }
            json.beginObject()
            while (json.hasNext()) {
                val lang = json.nextName()
                if (json.peek() != JsonToken.BEGIN_ARRAY) { json.skipValue(); continue }
                val names = ArrayList<String>()
                json.beginArray()
                while (json.hasNext()) {
                    if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); continue }
                    json.beginObject()
                    while (json.hasNext()) if (json.nextName() == "name" && json.peek() == JsonToken.STRING) json.nextString().let { if (names.size < MAX_SHOTS && it.startsWith("/") && !it.contains("..")) names += it } else json.skipValue()
                    json.endObject()
                }
                json.endArray()
                byLang[lang] = names
            }
            json.endObject()
        }
        json.endObject()
        return wanted.firstNotNullOfOrNull { byLang[it]?.takeIf { l -> l.isNotEmpty() } } ?: byLang.values.firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    // ---- a release ----

    private fun readRelease(json: JsonReader, wanted: List<String>, env: FdEnv): Release? {
        var name = ""
        var versionName = ""
        var sha = ""
        var size = 0L
        var code = 0L
        var added = 0L
        var minSdk = 0
        var maxSdk = Int.MAX_VALUE
        var native = emptyList<String>()
        var permissions = emptyList<String>()
        var beta = false
        var anti = emptyList<String>()
        var antiText = emptyMap<String, String>()
        var news = ""
        var target = 0
        var signer = ""
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "added" -> added = long(json)
                "file" -> {
                    json.beginObject()
                    while (json.hasNext()) when (json.nextName()) {
                        "name" -> name = string(json)
                        "sha256" -> sha = string(json)
                        "size" -> size = long(json)
                        else -> json.skipValue()
                    }
                    json.endObject()
                }
                "manifest" -> {
                    json.beginObject()
                    while (json.hasNext()) when (json.nextName()) {
                        "versionCode" -> code = long(json)
                        "versionName" -> versionName = string(json)
                        "maxSdkVersion" -> maxSdk = long(json).toInt()
                        "usesSdk" -> {
                            json.beginObject()
                            while (json.hasNext()) when (json.nextName()) { "minSdkVersion" -> minSdk = long(json).toInt(); "targetSdkVersion" -> target = long(json).toInt(); else -> json.skipValue() }
                            json.endObject()
                        }
                        "signer" -> signer = readSigner(json)
                        "nativecode" -> native = strings(json)
                        "usesPermission" -> permissions = permissionNames(json)
                        else -> json.skipValue()
                    }
                    json.endObject()
                    permissions = permissions.take(MAX_PERMISSIONS)
                }
                "releaseChannels" -> beta = strings(json).isNotEmpty()
                "antiFeatures" -> { val m = antiTexts(json, wanted); anti = m.keys.toList(); antiText = m.filterValues { it.isNotEmpty() } }
                "whatsNew" -> news = pick(texts(json, wanted), wanted).trim().take(MAX_NEWS)
                else -> json.skipValue()
            }
        }
        json.endObject()
        if (name.isEmpty() || sha.length != 64 || code <= 0) return null
        val compat = when {
            minSdk > env.sdk || env.sdk > maxSdk -> "sdk"
            native.isNotEmpty() && native.none { it in env.abis } -> "abi"
            else -> ""
        }
        return Release(code, versionName, name, sha.lowercase(), size, minSdk, added, beta, anti, compat, permissions, news, target, signer, native.take(8), antiText)
    }

    private fun permissionNames(json: JsonReader): List<String> {
        val out = ArrayList<String>()
        if (json.peek() != JsonToken.BEGIN_ARRAY) { json.skipValue(); return out }
        json.beginArray()
        while (json.hasNext()) {
            if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); continue }
            json.beginObject()
            while (json.hasNext()) if (json.nextName() == "name" && json.peek() == JsonToken.STRING) out += json.nextString().removePrefix("android.permission.") else json.skipValue()
            json.endObject()
        }
        json.endArray()
        return out
    }

    /** `{"sha256": ["ab…"]}`: the certificate of the release, empty when there are two (an app signed twice has no one answer). */
    private fun readSigner(json: JsonReader): String {
        if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); return "" }
        var out = ""
        json.beginObject()
        while (json.hasNext()) if (json.nextName() == "sha256") strings(json).singleOrNull()?.lowercase()?.takeIf { it.length == 64 }?.let { out = it } else json.skipValue()
        json.endObject()
        return out
    }

    /** `{"Ads": {"en-US": "what it shows"}}`: each anti-feature of a release, with what the repository says of it in the language of the phone ("" when nothing). */
    private fun antiTexts(json: JsonReader, wanted: List<String>): Map<String, String> {
        if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); return emptyMap() }
        val out = LinkedHashMap<String, String>()
        json.beginObject()
        while (json.hasNext()) { val id = json.nextName(); out[id] = pick(texts(json, wanted), wanted).take(300) }
        json.endObject()
        return out
    }

    private fun keys(json: JsonReader): List<String> {
        if (json.peek() != JsonToken.BEGIN_OBJECT) { json.skipValue(); return emptyList() }
        val out = ArrayList<String>()
        json.beginObject()
        while (json.hasNext()) { out += json.nextName(); json.skipValue() }
        json.endObject()
        return out
    }

    private fun strings(json: JsonReader): List<String> {
        val out = ArrayList<String>()
        if (json.peek() != JsonToken.BEGIN_ARRAY) { json.skipValue(); return out }
        json.beginArray()
        while (json.hasNext()) if (json.peek() == JsonToken.STRING) out += json.nextString() else json.skipValue()
        json.endArray()
        return out
    }

    private fun string(json: JsonReader): String = if (json.peek() == JsonToken.STRING) json.nextString() else { json.skipValue(); "" }

    private fun long(json: JsonReader): Long = if (json.peek() == JsonToken.NUMBER) json.nextLong() else { json.skipValue(); 0L }

    /** The description of the index may carry tags and many blank lines: plain text, short. */
    internal fun clean(text: String): String =
        text.replace(Regex("<[^>]*>"), "").replace(Regex("\n{3,}"), "\n\n").trim().take(MAX_DESCRIPTION)

    /** The locales to prefer, in order, for the language of the phone: `it-IT`, then `it`. */
    fun localesOf(locale: java.util.Locale): List<String> = listOfNotNull(
        locale.language.takeIf { locale.country.isNotEmpty() }?.let { "$it-${locale.country}" }, locale.language.takeIf { it.isNotEmpty() },
    )

    // ---- the old format (F17) ----

    /**
     * `index-v1.json`, for a repository that has no v2. It is read whole (JSON of the platform), so it is only for the small ones:
     * the caller refuses a file over [V1_MAX] bytes. The same line per app as the v2 reader gives.
     */
    fun parseV1(text: String, env: FdEnv, onApp: (FdParsed) -> Unit): FdRepoInfo {
        val root = JSONObject(text)
        val wanted = (env.locales + FALLBACK).distinct()
        val repo = root.optJSONObject("repo")
        val mirrors = repo?.optJSONArray("mirrors")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty().filter { it.startsWith("https://") }.map { it.trimEnd('/') }
        val packages = root.optJSONObject("packages")
        val apps = root.optJSONArray("apps")
        for (i in 0 until (apps?.length() ?: 0)) {
            val a = apps!!.getJSONObject(i)
            val id = a.optString("packageName").ifEmpty { continue }
            val local = a.optJSONObject("localized")
            fun loc(field: String): String {
                for (l in wanted) local?.optJSONObject(l)?.optString(field)?.takeIf { it.isNotEmpty() }?.let { return it }
                return a.optString(field)
            }
            val releases = ArrayList<Release>()
            val list = packages?.optJSONArray(id)
            for (j in 0 until (list?.length() ?: 0)) {
                val p = list!!.getJSONObject(j)
                val file = p.optString("apkName")
                val sha = p.optString("hash")
                val code = p.optLong("versionCode")
                if (file.isEmpty() || sha.length != 64 || code <= 0 || p.optString("hashType", "sha256") != "sha256") continue
                val native = p.optJSONArray("nativecode")?.let { n -> List(n.length()) { n.optString(it) } }.orEmpty()
                val minSdk = p.optInt("minSdkVersion")
                val perms = p.optJSONArray("uses-permission")?.let { n -> List(n.length()) { k -> n.optJSONArray(k)?.optString(0).orEmpty().removePrefix("android.permission.") } }.orEmpty()
                val compat = when {
                    minSdk > env.sdk || env.sdk > p.optInt("maxSdkVersion", Int.MAX_VALUE) -> "sdk"
                    native.isNotEmpty() && native.none { it in env.abis } -> "abi"
                    else -> ""
                }
                val anti = p.optJSONArray("antiFeatures")?.let { n -> List(n.length()) { n.optString(it) } }.orEmpty()
                releases += Release(code, p.optString("versionName"), "/$file", sha.lowercase(), p.optLong("size"), minSdk, p.optLong("added"), false, anti, compat, perms.filter { it.isNotEmpty() }.take(MAX_PERMISSIONS), "")
            }
            val best = chooseCurrent(releases) ?: continue
            val icon = a.optString("icon").takeIf { it.isNotEmpty() }?.let { "/icons-640/$it" }.orEmpty()
            val cats = a.optJSONArray("categories")?.let { n -> List(n.length()) { n.optString(it) } }.orEmpty()
            val description = clean(loc("description"))
            val app = FdApp(
                id = id, name = loc("name").take(MAX_NAME).ifBlank { id }, summary = loc("summary").take(MAX_NAME), description = description, icon = icon, categories = cats,
                updated = a.optLong("lastUpdated"), versionName = best.name, versionCode = best.code, apk = best.apk, sha256 = best.sha, size = best.size,
                permissions = best.permissions, added = a.optLong("added"), license = a.optString("license"), author = a.optString("authorName"), anti = best.anti,
                minSdk = best.minSdk, compat = best.compat, localized = true, web = a.optString("webSite"), source = a.optString("sourceCode"),
                issues = a.optString("issueTracker"), changelog = a.optString("changelog"), donate = a.optString("donate"),
            )
            onApp(FdParsed(app, releases.sortedByDescending { it.code }.take(MAX_VERSIONS).map { FdVersion(it.code, it.name, it.apk, it.sha, it.size, it.minSdk, it.added, false, it.anti, it.compat) }, description))
        }
        return FdRepoInfo(name = repo?.optString("name").orEmpty(), stamp = repo?.optLong("timestamp") ?: 0, mirrors = mirrors, format = 1)
    }

    const val V1_MAX = 25L * 1024 * 1024
}
