package com.metrowin.launcher.fdroid

import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Box
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The summary of an update of many apps: how far it is, then how it ended with the names that failed (F218). */
@Composable
fun FdBatchCard(modifier: Modifier = Modifier) {
    val b = FdTransfers.batch ?: return
    Column(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (b.done < b.total) {
            MetroProgressBar(Modifier.fillMaxWidth(), progress = b.done / b.total.toFloat())
            PageNote(stringResource(R.string.fd_batch_running, b.done, b.total))
        } else {
            MetroText("✓ " + stringResource(R.string.fd_batch_done, b.ok, b.total), size = 15.sp, weight = FontWeight.Normal, color = if (b.failed.isEmpty()) FdColors.fresh else FdColors.update, maxLines = 3)
            if (b.failed.isNotEmpty()) MetroText(stringResource(R.string.fd_batch_failed, b.failed.joinToString()), size = 14.sp, weight = FontWeight.Normal, color = FdColors.warn, maxLines = 6)
            PageChip(stringResource(R.string.fd_close), false, "fd:batch:close") { FdTransfers.batch = null }
        }
    }
}

private fun upSort(i: Int) = when (i) { 0 -> FdUpSort.Security; 1 -> FdUpSort.Name; else -> FdUpSort.Size }

@Composable
private fun reasonText(u: FdUpdate): String = if (u.warnPerms.isEmpty() && u.newAnti.isEmpty()) "" else
    (if (u.warnPerms.isNotEmpty()) stringResource(R.string.fd_up_perms, u.warnPerms.joinToString { it.substringAfterLast('.') }) else "") +
        (if (u.newAnti.isNotEmpty()) (if (u.warnPerms.isNotEmpty()) "\n" else "") + stringResource(R.string.fd_up_anti, u.newAnti.joinToString()) else "")

@OptIn(ExperimentalLayoutApi::class)
/** One update in its row: the versions and the weight (F243, F244, F275), what to be careful about (F241, F250, F252 to F255), the progress when it is on its way. */
@Composable
private fun FdUpdateRow(u: FdUpdate, selecting: Boolean, selected: Boolean, onClick: () -> Unit, onLong: () -> Unit) {
    val context = LocalContext.current
    val job = FdTransfers.jobs[u.app.id]
    Row(
        Modifier.fillMaxWidth().metroPress(onClick = onClick, onLongClick = onLong).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) MetroText(if (selected) "☑" else "☐", size = 24.sp, color = LocalAccent.current)
        FdIcon(u.app, 52)
        Column(Modifier.weight(1f)) {
            MetroText(u.app.name, size = 20.sp, maxLines = 1)
            // The version on the phone, an arrow, the new one, and what the download weighs (FG70).
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                MetroText(u.haveName.ifBlank { u.have.toString() }, size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
                MetroText("→", size = 16.sp, color = accentText(), maxLines = 1)
                MetroText(u.app.versionName.ifBlank { u.app.versionCode.toString() }, size = 16.sp, weight = FontWeight.SemiBold, maxLines = 1)
                FdPill(Formatter.formatShortFileSize(context, u.app.size), FdStyle.muted)
            }
            if (u.cached) PageNote(stringResource(R.string.fd_up_ready))
            val tags = ArrayList<Pair<String, Color>>()
            if (u.security) tags += stringResource(R.string.fd_up_security) to FdColors.warn
            if (u.signature) tags += stringResource(R.string.fd_up_sig) to FdColors.warn
            reasonText(u).takeIf { it.isNotEmpty() }?.let { tags += it to FdColors.update }
            u.source?.let { tags += stringResource(R.string.fd_up_from, it) to LocalMetroColors.current.subtle }
            u.failed?.let { tags += stringResource(R.string.fd_up_failed, resultText(it)) to FdColors.warn }
            u.hide.takeIf { it != FdHide.None }?.let { tags += stringResource(when (it) { FdHide.Ignored -> R.string.fd_up_h_ignored; FdHide.Skipped -> R.string.fd_up_h_skipped; else -> R.string.fd_up_h_snoozed }) to LocalMetroColors.current.subtle }
            tags.forEach { (text, color) -> MetroText(text, size = 13.sp, weight = FontWeight.Normal, color = color, maxLines = 4) }
            if (job != null && job.active) {
                MetroProgressBar(Modifier.fillMaxWidth().padding(top = 4.dp), progress = job.percent / 100f)
                PageNote(jobText(job))
            }
        }
    }
}

/**
 * The page of updates (F231 to F275): the apps with a newer release, what each adds and costs, the buttons to update them all or the chosen ones, and what the
 * user put away. Nothing starts without a look at the count, the weight and the warnings.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdUpdatesPage(
    base: List<FdApp>?, installed: Map<String, Long>, system: Set<String>, ui: FdUi, db: FdDb, store: FdStore, version: Int, tick: Int, askAll: Boolean, onAskDone: () -> Unit,
    guide: FdGuide, askData: (Long, () -> Unit) -> Unit, onApp: (FdApp, List<FdApp>) -> Unit, onChanged: () -> Unit,
) {
    val context = LocalContext.current
    var local by remember { mutableIntStateOf(0) }
    val updates by produceState<List<FdUpdate>?>(null, base, installed, tick, version, local) {
        value = base?.let { list -> withContext(Dispatchers.IO) { FdUpdates.analyze(context, db, store, updatable(list, installed).filter { it.id !in system }, installed) } }
    }
    val blocked by produceState(emptyList<FdDb.Blocked>(), installed, version) {
        value = withContext(Dispatchers.IO) { db.blocked(installed.filterKeys { it !in system }) }
    }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<String>() }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var actions by remember { mutableStateOf<FdUpdate?>(null) }
    var confirm by remember { mutableStateOf<List<FdUpdate>?>(null) }
    var changes by remember { mutableStateOf(false) }
    var why by remember { mutableStateOf<FdUpdate?>(null) }
    var travel by remember { mutableStateOf(store.on(FdOption.Travel)) }
    val all = updates.orEmpty()
    val visible = FdUpdates.sorted(all.filter { it.hide == FdHide.None }, upSort(sort))
    val hidden = all.filter { it.hide != FdHide.None }
    val doable = visible.filter { !it.signature && it.app.compat.isEmpty() }
    fun refresh() { local++; onChanged() }

    // The count for the tile of Start (F256, F257): what this page just found.
    LaunchedEffect(updates) { updates?.let { u -> u.filter { it.hide == FdHide.None && !it.signature }.let { v -> store.setUpdates(v.map { it.app }) } } }
    LaunchedEffect(askAll, updates) { if (askAll && updates != null) { if (doable.isNotEmpty()) confirm = doable; onAskDone() } }

    fun start(list: List<FdUpdate>) {
        guide.require(context) {
            askData(list.filter { !it.cached }.sumOf { it.app.size }) {
                FdTransfers.batch = FdBatch(list.size)
                list.forEach { FdTransfers.start(context, it.app, batch = true) { j -> report(context, j) } }
                selecting = false; selected.clear()
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item("head") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                FdBatchCard()
                // "Updates available" with the number big, and "Update all" at the top (FG69).
                Row(Modifier.fillMaxWidth().testTag("fd:up:title"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    MetroText(stringResource(R.string.fd_up_title), size = 24.sp, maxLines = Int.MAX_VALUE, modifier = Modifier.weight(1f))
                    MetroText("${visible.size}", size = 42.sp, color = accentText(), maxLines = 1)
                }
                if (doable.isNotEmpty() && !store.on(FdOption.CatalogOnly)) {
                    if (selecting && selected.isNotEmpty()) MetroButton(stringResource(R.string.fd_up_selected, selected.size), Modifier.fillMaxWidth().testTag("fd:up:selected"), ButtonRole.Primary) { confirm = doable.filter { it.app.id in selected } }
                    else MetroButton(stringResource(R.string.fd_up_all, doable.size), Modifier.fillMaxWidth().testTag("fd:up:all-go"), ButtonRole.Primary) { confirm = doable }
                }
                PageNote(stringResource(R.string.fd_up_summary, visible.size, Formatter.formatShortFileSize(context, FdUpdates.totalSize(visible))), Modifier.testTag("fd:up:summary"))
                PageNote(stringResource(R.string.fd_up_no_delta))
                val month = FdLedger.monthKey(System.currentTimeMillis())
                val done = remember(tick, local, FdTransfers.batch?.done) { store.downloads().count { it.kind == "update" && it.result == "ok" && FdLedger.monthKey(it.time) == month } }
                PageNote(stringResource(R.string.fd_up_month, done))
                PageNote(stringResource(FdShizuku.line(context, store)))
                if (travel) MetroText("⚠ " + stringResource(R.string.fd_up_travel_on), size = 14.sp, weight = FontWeight.Normal, color = FdColors.update, maxLines = 3)
                val (used, metered) = store.dataUsed(FdLedger.monthKey(System.currentTimeMillis()))
                PageNote(stringResource(R.string.fd_up_data, Formatter.formatShortFileSize(context, used), Formatter.formatShortFileSize(context, metered)) + if (store.dataLimitMb > 0) " · " + stringResource(R.string.fd_up_data_limit, "${store.dataLimitMb} MB") else "")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(R.string.fd_up_sort_sec, R.string.fd_s_name, R.string.fd_s_size).forEachIndexed { i, l -> PageChip(stringResource(l), sort == i, "fd:up:sort:$i") { sort = i } }
                    PageChip(stringResource(R.string.fd_up_select), selecting, "fd:up:select") { selecting = !selecting; if (!selecting) selected.clear() }
                    PageChip(stringResource(R.string.fd_up_changes), false, "fd:up:changes") { changes = true }
                    PageChip(stringResource(R.string.fd_up_export), false, "fd:up:export") {
                        val text = FdUpdates.exportText(visible) { Formatter.formatShortFileSize(context, it) }
                        runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    PageChip(stringResource(R.string.fd_up_travel), travel, "fd:up:travel") { travel = !travel; store.set(FdOption.Travel, travel); FdBackground.schedule(context) }
                }
                if (selecting) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageChip(stringResource(R.string.fd_up_select_all), selected.size == doable.size, "fd:up:all") { if (selected.size == doable.size) selected.clear() else { selected.clear(); selected.addAll(doable.map { it.app.id }) } }
                }
            }
        }
        if (updates != null && visible.isEmpty()) item("none") { FdEmpty("↑", stringResource(R.string.fd_no_updates)) }
        items(visible, key = { "u:" + it.app.id }) { u ->
            FdUpdateRow(u, selecting, u.app.id in selected, onClick = {
                if (selecting) { if (u.app.id in selected) selected.remove(u.app.id) else if (!u.signature) selected.add(u.app.id) } else onApp(u.app, visible.map { it.app })
            }, onLong = { actions = u })
        }
        if (hidden.isNotEmpty()) item("hidden") {
            PageChip(stringResource(R.string.fd_up_hidden, hidden.size), showHidden, "fd:up:hidden", Modifier.padding(top = 10.dp)) { showHidden = !showHidden }
        }
        if (showHidden) items(hidden, key = { "h:" + it.app.id }) { u -> Box(Modifier.alpha(0.55f)) { FdUpdateRow(u, false, false, onClick = { onApp(u.app, hidden.map { it.app }) }, onLong = { actions = u }) } }
        if (blocked.isNotEmpty()) {
            item("blocked") { MetroText(stringResource(R.string.fd_up_blocked, blocked.size), size = 15.sp, color = LocalAccent.current, maxLines = 2, modifier = Modifier.padding(top = 12.dp)) }
            items(blocked, key = { "b:" + it.id }) { b ->
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    MetroText(b.name, size = 18.sp, maxLines = 1)
                    PageNote(b.version + " · " + if (b.compat == "sdk") stringResource(R.string.fd_incompat_sdk, b.minSdk) else stringResource(R.string.fd_incompat_abi))
                }
            }
        }
    }

    confirm?.let { list ->
        val care = list.filter { it.needsCare }
        val silent = FdShizuku.silent(context, store)
        DialogFrame(onCancel = { confirm = null }, title = stringResource(R.string.fd_up_confirm_title)) {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PageNote(stringResource(R.string.fd_up_confirm, list.size, Formatter.formatShortFileSize(context, list.filter { !it.cached }.sumOf { it.app.size })))
                if (care.isNotEmpty()) {
                    MetroText(stringResource(R.string.fd_up_confirm_care), size = 15.sp, color = LocalAccent.current, maxLines = 2)
                    care.forEach { u -> MetroText("• " + u.app.name + "\n" + reasonText(u), size = 14.sp, weight = FontWeight.Normal, color = FdColors.update, maxLines = 6) }
                }
                val skipped = visible.filter { it.signature }
                if (skipped.isNotEmpty()) PageNote(stringResource(R.string.fd_up_confirm_sig, skipped.joinToString { it.app.name }))
                if (silent) {
                    PageNote(stringResource(R.string.fd_cmds_note))
                    list.forEach { MetroText(FdShizukuRules.describe(FdShizukuRules.install(it.app.size, context.packageName, FdShizuku.myUser(), store.on(FdOption.ShizukuGrant), false)) + " # " + it.app.id, size = 12.sp, weight = FontWeight.Normal, maxLines = 3) }
                } else PageNote(stringResource(R.string.fd_up_confirm_android))
                MetroButton(stringResource(R.string.fd_up_start), Modifier.fillMaxWidth().testTag("fd:up:start"), ButtonRole.Primary) { confirm = null; start(list) }
                MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { confirm = null }
            }
        }
    }

    actions?.let { u ->
        val id = u.app.id
        DialogFrame(onCancel = { actions = null }, title = u.app.name) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PageNote(FdUpdates.fromTo(u))
                MetroButton(stringResource(R.string.fd_q_open), Modifier.fillMaxWidth(), ButtonRole.Primary) { actions = null; onApp(u.app, emptyList()) }
                if (u.hide == FdHide.None) {
                    if (!u.signature && !store.on(FdOption.CatalogOnly)) MetroButton(stringResource(R.string.fd_update), Modifier.fillMaxWidth()) { actions = null; confirm = listOf(u) }
                    MetroButton(stringResource(R.string.fd_up_skip), Modifier.fillMaxWidth().testTag("fd:up:skip")) { store.skip(id, u.app.versionCode); actions = null; refresh() }
                    MetroButton(stringResource(R.string.fd_up_snooze), Modifier.fillMaxWidth().testTag("fd:up:snooze")) { store.snooze(id, System.currentTimeMillis() + 7 * 86_400_000L); actions = null; refresh() }
                    MetroButton(stringResource(R.string.fd_up_ignore), Modifier.fillMaxWidth().testTag("fd:up:ignore")) { store.toggleIgnored(id); actions = null; refresh() }
                } else MetroButton(stringResource(R.string.fd_up_unhide), Modifier.fillMaxWidth().testTag("fd:up:unhide")) {
                    store.unskip(id); store.unsnooze(id); if (id in store.ignored()) store.toggleIgnored(id); actions = null; refresh()
                }
                MetroButton(stringResource(if (id in store.important()) R.string.fd_up_not_important else R.string.fd_up_important), Modifier.fillMaxWidth()) { store.toggleImportant(id); actions = null; refresh() }
                MetroButton(stringResource(R.string.fd_why_title), Modifier.fillMaxWidth()) { actions = null; why = u }
                MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { actions = null }
            }
        }
    }

    why?.let { u ->
        val versions = remember(u) { db.versions(u.app.id) }
        FdWhySheet(u.app, u.have, versions, u.app.id in system, u.signature, store) { why = null }
    }

    if (changes) {
        val notes by produceState<List<Triple<FdUpdate, List<FdVersion>, Int>>>(emptyList()) {
            value = withContext(Dispatchers.IO) { visible.map { u -> Triple(u, db.versions(u.app.id).filter { it.code > u.have && it.code <= u.app.versionCode && it.whatsNew.isNotBlank() }.take(3), 0) } }
        }
        DialogFrame(onCancel = { changes = false }, title = stringResource(R.string.fd_up_changes_title)) {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (notes.isEmpty()) PageNote(stringResource(R.string.fd_no_updates))
                notes.forEach { (u, vs, _) ->
                    Column {
                        MetroText(u.app.name + " · " + FdUpdates.fromTo(u), size = 16.sp, maxLines = 2, color = if (u.security) FdColors.warn else LocalMetroColors.current.foreground)
                        if (vs.isEmpty()) PageNote(stringResource(R.string.fd_up_no_notes))
                        vs.forEach { v -> PageNote(v.name); FdNotes(v.whatsNew.take(600), "chg:" + u.app.id + ":" + v.code) }
                    }
                }
                MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { changes = false }
            }
        }
    }
}
