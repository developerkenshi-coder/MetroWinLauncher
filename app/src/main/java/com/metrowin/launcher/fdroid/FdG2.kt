package com.metrowin.launcher.fdroid

/**
 * The small rules behind the drawing of the second half of F-Droid (FG51 to FG100), kept apart from the screens so a test can check them: the
 * segments of the risk bar, the health of an installed app, the length of the bars, what is new since the last visit, what a QR code of a repository says.
 */
object FdG2 {
    /** How many of the three squares of the risk bar are lit: one for a low risk, two for a medium one, three for a high one (FG52). */
    fun riskSegments(worst: FdRisk): Int = when (worst) { FdRisk.Low -> 1; FdRisk.Medium -> 2; FdRisk.High -> 3 }

    /** How an installed app stands from the day it was last updated: active under a year, slow under two, abandoned after (FG73). */
    enum class Health { Active, Slow, Abandoned }

    fun health(updated: Long, now: Long): Health? = when {
        updated <= 0 -> null
        now - updated < 365 * DAY -> Health.Active
        now - updated < 730 * DAY -> Health.Slow
        else -> Health.Abandoned
    }

    /** The length of each bar, 0 to 1, as a part of the biggest (FG74, FG75, FG83); nothing is drawn for a value that is not above zero. */
    fun fractions(values: Map<String, Long>): Map<String, Float> {
        val top = values.values.maxOrNull()?.takeIf { it > 0 } ?: return emptyMap()
        return values.filterValues { it > 0 }.mapValues { (it.value.toFloat() / top).coerceIn(0f, 1f) }
    }

    /** An app added after the last visit is new (FG93); the first visit has nothing to compare with. */
    fun isNewSince(added: Long, since: Long): Boolean = since > 0 && added > since

    /** The address and the fingerprint a QR code of a repository holds: `https://host/repo?fingerprint=AB12…` or the same with `fdroidrepos://` (FG78); null when it is neither. */
    fun parseRepoQr(text: String): Pair<String, String>? {
        val raw = text.trim()
        val scheme = raw.substringBefore("://", "").lowercase()
        if (scheme != "https" && scheme != "fdroidrepos") return null
        val rest = raw.substringAfter("://").substringBefore('#')
        val path = rest.substringBefore('?')
        if (path.isBlank() || path.startsWith("/") || ' ' in path) return null
        val fingerprint = rest.substringAfter('?', "").split('&').firstOrNull { it.substringBefore('=').equals("fingerprint", true) }
            ?.substringAfter('=', "")?.replace(":", "")?.replace("%3A", "", true)?.trim().orEmpty()
        return "https://" + path.trimEnd('/') to fingerprint
    }

    /** The ids in [order] after [id] moved one place up or down; as they were at the ends or when [id] is not there (FG67). */
    fun moved(order: List<String>, id: String, up: Boolean): List<String> {
        val i = order.indexOf(id)
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in order.indices) return order
        return order.toMutableList().also { java.util.Collections.swap(it, i, j) }
    }

    /** The share of the packages of the installed apps that the biggest [top] hold, and what is left for the rest, as lengths that add up to 1 (FG74). */
    fun spaceParts(sizes: List<Long>, top: Int = 5): List<Float> {
        val sorted = sizes.filter { it > 0 }.sortedDescending()
        val total = sorted.sum().toFloat()
        if (total <= 0f) return emptyList()
        val head = sorted.take(top).map { it / total }
        val rest = 1f - head.sum()
        return if (rest > 0.001f) head + rest else head
    }

    /** How many times the size of the APK an install takes: the middle of what this phone showed (at least 3 installs), else 2.5 (FD12). */
    fun spaceFactor(ratios: List<Double>): Double =
        if (ratios.size < 3) 2.5 else ratios.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }.coerceIn(1.2, 6.0)

    /** The names of the repositories in use, to tell them in the rows; empty when one is enough (FD10). */
    fun repoNames(repos: List<FdRepo>): Map<Long, String> = repos.filter { it.enabled }.let { on -> if (on.size > 1) on.associate { it.id to it.name } else emptyMap() }

    /** The groups of the options window, in the order they are shown (FG79). */
    enum class Group { Look, Search, Downloads, Updates, Shizuku, Privacy, More }

    fun group(option: FdOption): Group = when (option) {
        FdOption.Grid, FdOption.RowSummary, FdOption.RowVersion, FdOption.RowSize, FdOption.PullRefresh, FdOption.SwipeRows, FdOption.Screenshots, FdOption.Translate, FdOption.Icons,
        FdOption.IconOnly, FdOption.SimpleMode, FdOption.ShowAnti, FdOption.OneHand -> Group.Look
        FdOption.DeepSearch, FdOption.AllLanguages, FdOption.ShowIncompat, FdOption.SearchHistory, FdOption.SearchGlobal, FdOption.HideAnti -> Group.Search
        FdOption.AskMetered, FdOption.WifiBig, FdOption.KeepApk, FdOption.AutoRetry, FdOption.DoneFeedback, FdOption.OpenAfter, FdOption.ConfirmInstall, FdOption.PauseScreenOff,
        FdOption.Proxy, FdOption.WhenIdle, FdOption.ResumeNotice -> Group.Downloads
        FdOption.AutoUpdate, FdOption.BgUpdates, FdOption.BgWifi, FdOption.BgCharge, FdOption.BatteryGuard, FdOption.Predownload, FdOption.Night, FdOption.Travel,
        FdOption.NotifyTry, FdOption.NotifyUpdates, FdOption.TileExtra, FdOption.LangRefresh -> Group.Updates
        FdOption.ShizukuInstall, FdOption.ShizukuGrant, FdOption.ShizukuTools -> Group.Shizuku
        FdOption.PrivateMode, FdOption.Lock, FdOption.ConfirmLinks, FdOption.AskFirst, FdOption.VerifyInstalled, FdOption.KeyRotation -> Group.Privacy
        FdOption.MoreRepos, FdOption.Adopt, FdOption.OriginLists, FdOption.RecentShortcuts, FdOption.CatalogOnly -> Group.More
    }

    private const val DAY = 86_400_000L
}
