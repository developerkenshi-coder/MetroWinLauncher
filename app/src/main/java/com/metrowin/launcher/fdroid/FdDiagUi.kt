package com.metrowin.launcher.fdroid

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private fun whenText(ms: Long): String = if (ms <= 0) "–" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

/** What the page reads once, off the main thread. */
private class DiagData(val repos: List<FdRepo>, val events: List<FdNetEvent>, val error: FdNetEvent?, val times: Map<String, Long>, val installer: List<Pair<Long, String>>, val stats: FdDiag.Stats)

/**
 * The page "About and diagnostics": the version, the catalog and the repositories with the licences (F470); the last request to the network with its
 * HTTP code, how long it took and its size, and the last error (F486); the times of the main things (F444); how much the packed index saved (F434);
 * the errors of the installer with the code of Android (F488); what was done from here (F494); a button that copies all of it without any personal
 * data (F487); the comparison with the server (F490); and the check of the apps that F-Droid no longer lists (F491 to F493).
 */
@Composable
fun FdDiagSheet(store: FdStore, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val data by produceState<DiagData?>(null) {
        value = withContext(Dispatchers.IO) {
            val log = store.downloads()
            DiagData(
                FdDb.of(context).repos(), listOfNotNull("entry", "index", "apk").mapNotNull { FdDiag.last(it) }, FdDiag.lastError(),
                listOf("open", "fetch", "parse", "search").mapNotNull { k -> FdDiag.time(k)?.let { k to it } }.toMap(), FdDiag.installerErrors(log), FdDiag.stats(log, store.installedCount),
            )
        }
    }
    var compare by remember { mutableStateOf<String?>(null) }
    var gone by remember { mutableStateOf<String?>(null) }
    val about = remember {
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
        "MetroWin Launcher $version, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}"
    }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_diag_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val d = data
            if (d == null) { PageNote(stringResource(R.string.fd_updating)); return@Column }
            MetroText(stringResource(R.string.fd_diag_about), size = 17.sp, color = LocalAccent.current, maxLines = 1)
            PageNote(about)
            d.repos.filter { it.enabled }.forEach { r ->
                PageNote(r.name + " · " + r.host)
                PageNote(stringResource(R.string.fd_st_repo, r.apps, "v" + r.format, whenText(r.stamp), whenText(r.fetched)))
            }
            PageNote(stringResource(R.string.fd_diag_license))

            MetroText(stringResource(R.string.fd_diag_net), size = 17.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
            if (d.events.isEmpty()) PageNote(stringResource(R.string.fd_diag_last_none))
            d.events.forEach { e ->
                MetroText(FdDiag.eventText(e), size = 14.sp, weight = FontWeight.Normal, maxLines = 3)
                // A packed answer: what came over the network and what it became (F434).
                if (e.kind == "index" && FdDiag.savedPercent(e.wire, e.unpacked) > 0) {
                    PageNote(stringResource(R.string.fd_diag_saved, Formatter.formatShortFileSize(context, e.wire), Formatter.formatShortFileSize(context, e.unpacked), FdDiag.savedPercent(e.wire, e.unpacked)))
                    FdBars(listOf(Triple(Formatter.formatShortFileSize(context, e.wire), e.wire.toFloat() / e.unpacked.coerceAtLeast(1), ""), Triple(Formatter.formatShortFileSize(context, e.unpacked), 1f, "")))
                }
            }
            val failure = d.error
            if (failure == null) PageNote(stringResource(R.string.fd_diag_no_error))
            else {
                PageNote(stringResource(R.string.fd_diag_error, whenText(failure.time), FdDiag.eventText(failure)))
                PageNote(stringResource(errorRes(parseError(failure.error).first)))
            }

            MetroText(stringResource(R.string.fd_diag_times), size = 17.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
            if (d.times.isEmpty()) PageNote(stringResource(R.string.fd_diag_last_none))
            // Each time is a flat bar as long as its part of the slowest (FG83).
            val fractions = FdG2.fractions(d.times)
            FdBars(listOf("open" to R.string.fd_diag_t_open, "fetch" to R.string.fd_diag_t_fetch, "parse" to R.string.fd_diag_t_parse, "search" to R.string.fd_diag_t_search).mapNotNull { (k, r) ->
                d.times[k]?.let { Triple(context.getString(r, it), fractions[k] ?: 0.01f, "") }
            }, Modifier.testTag("fd:diag:bars"))

            MetroText(stringResource(R.string.fd_diag_installer), size = 17.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
            if (d.installer.isEmpty()) PageNote(stringResource(R.string.fd_diag_installer_none))
            d.installer.forEach { (time, text) -> PageNote(whenText(time) + " · " + text) }
            PageNote(stringResource(R.string.fd_diag_stats, d.stats.installed, d.stats.updated, d.stats.removed, d.stats.failed))

            // The answers are read out as they come (F405).
            compare?.let { PageNote(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("fd:diag:compare:result")) }
            MetroButton(stringResource(R.string.fd_diag_compare), Modifier.fillMaxWidth().testTag("fd:diag:compare")) {
                compare = context.getString(R.string.fd_diag_compare_busy)
                scope.launch {
                    compare = withContext(Dispatchers.IO) {
                        val repo = d.repos.firstOrNull { it.enabled } ?: return@withContext context.getString(R.string.fd_diag_cmp_none)
                        runCatching { FdSync.peek(context, repo) }.fold(
                            { server ->
                                when (FdDiag.compare(repo.stamp, server.stamp)) {
                                    FdDiag.Compare.Same -> context.getString(R.string.fd_diag_cmp_same, server.apps, whenText(server.stamp))
                                    FdDiag.Compare.ServerNewer -> context.getString(R.string.fd_diag_cmp_old, whenText(server.stamp), server.apps, whenText(repo.stamp), repo.apps)
                                    FdDiag.Compare.PhoneNewer -> context.getString(R.string.fd_diag_cmp_ahead, whenText(server.stamp), whenText(repo.stamp))
                                }
                            },
                            { context.getString(R.string.fd_diag_cmp_fail, context.getString(errorRes(FdNet.classify(it, context)))) },
                        )
                    }
                }
            }
            gone?.let { PageNote(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("fd:diag:gone:result")) }
            MetroButton(stringResource(R.string.fd_diag_gone), Modifier.fillMaxWidth().testTag("fd:diag:gone")) {
                gone = context.getString(R.string.fd_diag_compare_busy)
                scope.launch {
                    gone = withContext(Dispatchers.IO) {
                        val list = FdGone.find(context, FdDb.of(context), store)
                        if (list.isEmpty()) context.getString(R.string.fd_diag_gone_none) else context.getString(R.string.fd_diag_gone_list, list.joinToString { it.second })
                    }
                }
            }
            val copied = stringResource(R.string.fd_diag_copied)
            MetroButton(stringResource(R.string.fd_diag_copy), Modifier.fillMaxWidth().testTag("fd:diag:copy"), ButtonRole.Primary) {
                val text = FdDiag.report(
                    about, d.repos.map { FdDiag.RepoFact(it.host, it.builtin, it.enabled, it.apps, it.format, it.stamp, it.fetched, it.error) }, d.events, d.error, d.times,
                    d.installer.map { it.second }, d.stats,
                )
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("MetroWin F-Droid", text))
                MetroToast.show(context, copied)
            }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

/** The blog of F-Droid goes to the sources of News, after the user said yes (F498). */
@Composable
fun FdBlogSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_blog_menu)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(R.string.fd_blog_body))
            MetroButton(stringResource(R.string.fd_blog_go), Modifier.fillMaxWidth().testTag("fd:blog:go"), ButtonRole.Primary) {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { FdBlog.add(context) }.getOrDefault(false) }
                    if (ok) runCatching { context.startActivity(android.content.Intent(context, com.metrowin.launcher.news.NewsActivity::class.java)) }
                    else MetroToast.show(context, R.string.fd_csv_fail)
                    onClose()
                }
            }
            MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

/** The question before an install, with the weight of the download, when the switch asks for it (F458). */
@Composable
fun FdConfirmInstallSheet(bytes: Long, onGo: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_cinst_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(R.string.fd_confirm_body, Formatter.formatShortFileSize(context, bytes)))
            MetroButton(stringResource(R.string.fd_confirm_go), Modifier.fillMaxWidth().testTag("fd:confirm:go"), ButtonRole.Primary) { onGo(); onClose() }
            MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}
