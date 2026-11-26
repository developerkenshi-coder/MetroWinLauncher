package com.metrowin.launcher.fdroid

import androidx.core.content.pm.PackageInfoCompat

import android.content.Context

/** Why an update is not shown with the others: the user put it away (F237 to F239). */
enum class FdHide { None, Ignored, Skipped, Snoozed }

/** How the list of updates is ordered (F242). */
enum class FdUpSort { Security, Name, Size }

/** One update, with everything worth saying about it before it is installed. */
class FdUpdate(
    /** The release on offer. */
    val app: FdApp,
    val have: Long,
    val haveName: String,
    /** What the new release asks for and the old did not (F252), and the anti-features it adds (F253). */
    val newPerms: List<String> = emptyList(),
    val newAnti: List<String> = emptyList(),
    /** The notes of the releases in between speak of security (F241). */
    val security: Boolean = false,
    /** The key of the new release is not the one on the phone: it cannot be installed over (F254). */
    val signature: Boolean = false,
    /** The name of the other store the app was installed from, when it was (F255). */
    val source: String? = null,
    /** How the last try ended, when it failed (F250). */
    val failed: String? = null,
    /** The file is already on the phone (F248). */
    val cached: Boolean = false,
    val hide: FdHide = FdHide.None,
) {
    /** The permissions that matter in what the update adds (medium or high risk). */
    val warnPerms get() = newPerms.filter { FdPerms.risk(it) != FdRisk.Low }
    val needsCare get() = warnPerms.isNotEmpty() || newAnti.isNotEmpty() || signature
}

/** The rules of the page of updates, apart from the screens (F237 to F243, F275). */
object FdUpdates {
    private val SECURITY = Regex(
        "(?i)(security|vulnerab\\w*|\\bcve-\\d|exploit\\w*|sicurezza|vulnerabilit\\w*|sicherheit\\w*|schwachstelle\\w*|seguridad|sécurité|vulnérabilit\\w*|segurança)",
    )

    /** The notes speak of a security fix (F241). */
    fun security(text: String): Boolean = SECURITY.containsMatchIn(text)

    /** Where an update stands for the user: put away for good, this release skipped, or put off for a while (F237 to F239). */
    fun hide(id: String, code: Long, ignored: Set<String>, skipped: Map<String, Long>, snoozed: Map<String, Long>, now: Long): FdHide = when {
        id in ignored -> FdHide.Ignored
        (skipped[id] ?: 0L) >= code -> FdHide.Skipped
        (snoozed[id] ?: 0L) > now -> FdHide.Snoozed
        else -> FdHide.None
    }

    /** What [new] has that [old] has not; empty when [old] is not known (an index read before the list was kept). */
    fun added(old: List<String>?, new: List<String>): List<String> = if (old.isNullOrEmpty()) emptyList() else new.filterNot { it in old }

    fun sorted(list: List<FdUpdate>, by: FdUpSort): List<FdUpdate> = when (by) {
        FdUpSort.Security -> list.sortedWith(compareByDescending<FdUpdate> { it.security }.thenBy { FdText.fold(it.app.name) })
        FdUpSort.Name -> list.sortedBy { FdText.fold(it.app.name) }
        FdUpSort.Size -> list.sortedByDescending { it.app.size }
    }

    fun totalSize(list: List<FdUpdate>): Long = list.sumOf { it.app.size }

    /** "1.2 → 1.3" (F275). */
    fun fromTo(u: FdUpdate): String = (u.haveName.ifBlank { u.have.toString() }) + " → " + u.app.versionName.ifBlank { u.app.versionCode.toString() }

    /** The list as text to share: one app a line with the versions and the weight (F274). */
    fun exportText(list: List<FdUpdate>, size: (Long) -> String): String =
        list.joinToString("\n") { "${it.app.name} (${it.app.id}): ${fromTo(it)} · ${size(it.app.size)}" }

    /** When to tell the user: at most once a day, and not the same list again (F234). */
    fun shouldNotify(count: Int, day: Long, lastDay: Long, sig: String, lastSig: String): Boolean = count > 0 && day != lastDay && sig != lastSig

    /** The list as one short text, to know whether it changed. */
    fun signature(list: List<FdUpdate>): String = list.sortedBy { it.app.id }.joinToString(",") { it.app.id + ":" + it.app.versionCode }

    /** The hour is inside the window that begins at [start] and ends at [end] (it may go past midnight, F246). */
    fun inWindow(hour: Int, start: Int, end: Int): Boolean = if (start == end) false else if (start < end) hour in start until end else hour >= start || hour < end

    /** No work in the background while the phone is nearly flat or saves energy (F264, F265), nor in travel mode (F261). */
    fun backgroundAllowed(travel: Boolean, guard: Boolean, batteryPercent: Int, charging: Boolean, saver: Boolean): Boolean =
        !travel && (!guard || charging || (batteryPercent >= 20 && !saver))

    /** Which updates the job fetches ahead of time: those that are not put away and not on the phone as a file already. */
    fun toFetch(list: List<FdUpdate>): List<FdUpdate> = list.filter { it.hide == FdHide.None && !it.cached && !it.signature }

    // ---- why there is no update (F268) ----

    enum class Why { NotInstalled, NotInCatalog, System, Available, UpToDate, NeedsAndroid, NeedsProcessor, BetaOnly, Ignored, Skipped, Snoozed, Signature, Travel, CatalogOld, Repository }

    class Line(val why: Why, val arg: String = "")

    /** The facts that decide whether an update is offered, in the order of the check. */
    fun diagnose(
        app: FdApp?, installedCode: Long?, versions: List<FdVersion>, system: Boolean, signatureDiffers: Boolean, hide: FdHide, betaOn: Boolean, travel: Boolean, catalogDays: Int, maxAgeDays: Int,
    ): List<Line> {
        if (installedCode == null) return listOf(Line(Why.NotInstalled))
        if (app == null) return listOf(Line(Why.NotInCatalog))
        val out = ArrayList<Line>()
        if (system) out += Line(Why.System)
        out += Line(Why.Repository, app.repoName)
        if (catalogDays > maxAgeDays) out += Line(Why.CatalogOld, catalogDays.toString())
        if (app.versionCode > installedCode && app.compat.isEmpty()) {
            when (hide) { FdHide.Ignored -> out += Line(Why.Ignored); FdHide.Skipped -> out += Line(Why.Skipped); FdHide.Snoozed -> out += Line(Why.Snoozed); FdHide.None -> Unit }
            if (signatureDiffers) out += Line(Why.Signature)
            if (travel) out += Line(Why.Travel)
            out += Line(Why.Available, app.versionName)
        } else {
            val newer = versions.filter { it.code > installedCode }
            newer.firstOrNull { it.compat == "sdk" && !it.beta }?.let { out += Line(Why.NeedsAndroid, it.minSdk.toString()) }
            newer.firstOrNull { it.compat == "abi" && !it.beta }?.let { out += Line(Why.NeedsProcessor) }
            if (!betaOn && newer.any { it.beta && it.compat.isEmpty() }) out += Line(Why.BetaOnly)
            if (out.none { it.why == Why.NeedsAndroid || it.why == Why.NeedsProcessor || it.why == Why.BetaOnly }) out += Line(Why.UpToDate, installedCode.toString())
        }
        return out
    }

    // ---- reading the phone and the catalog ----

    /** Blocking, off the main thread. The updates among [apps] with what is known of each ([installed] is the version code of every package on the phone). */
    fun analyze(context: Context, db: FdDb, store: FdStore, apps: List<FdApp>, installed: Map<String, Long>, now: Long = System.currentTimeMillis()): List<FdUpdate> {
        val ignored = store.ignored()
        val skipped = store.skipped()
        val snoozed = store.snoozed()
        val failed = store.failed()
        return apps.mapNotNull { a ->
            val have = installed[a.id] ?: return@mapNotNull null
            val versions = db.versions(a.id)
            val old = versions.firstOrNull { it.code == have }
            val between = versions.filter { it.code in (have + 1)..a.versionCode }
            val info = FdInstall.installed(context, a.id)
            val from = FdInstall.source(context, a.id)?.first?.takeIf { it != context.packageName }
            FdUpdate(
                app = a, have = have, haveName = info?.versionName.orEmpty(),
                newPerms = added(old?.permissions, a.permissions), newAnti = added(old?.anti, a.anti),
                security = security(a.whatsNew + "\n" + between.joinToString("\n") { it.whatsNew }),
                signature = FdInstallCheck.differs(FdInstall.signersOf(info), a.signer),
                source = from?.let { FdInstall.sourceName(context, it) }, failed = failed[a.id],
                cached = FdTransfers.cached(context, a.id, a.versionCode).exists(),
                hide = hide(a.id, a.versionCode, ignored, skipped, snoozed, now),
            )
        }
    }

    /** What is on the phone: the version code of every package, and the ones that come with the system. */
    fun installedMap(context: Context): Map<String, Long> = context.packageManager.getInstalledPackages(0).associate { it.packageName to PackageInfoCompat.getLongVersionCode(it) }
}
