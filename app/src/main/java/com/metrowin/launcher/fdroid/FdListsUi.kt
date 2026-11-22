package com.metrowin.launcher.fdroid

import android.content.Context
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.metrowin.launcher.data.MiniLink
import com.metrowin.launcher.data.StartPin
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The colour of a label (F346). */
fun labelColor(store: FdStore, label: String): Color = Color(FdLists.COLORS[(store.labelColors()[label] ?: 0).coerceIn(0, FdLists.COLORS.lastIndex)])

/** What a text file chosen by the user holds, up to [max] bytes; null when it cannot be read or is longer (F335, F360). */
fun readText(context: Context, uri: Uri, max: Int = 4_000_000): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { s ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = s.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > max) return null
        }
        out.toString("UTF-8")
    }
}.getOrNull()

private fun writeText(context: Context, uri: Uri, text: String): Boolean = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null }.getOrDefault(false)

/** What the user keeps, as it is now (F334, F338, F340). */
fun keptNow(store: FdStore, installed: List<String> = emptyList()) = FdKept(store.favorites(), store.toTry(), store.ignored().toList(), store.lists(), store.labels(), store.ratings(), installed)

/** The page of the lists: favourites, to try, ignored, the apps looked at, the ones put away, the lists the user made, the labels, the saved filters (F331 to F357). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdFavoritesPage(
    store: FdStore, ui: FdUi, db: FdDb, all: List<FdApp>, key: String, onKey: (String) -> Unit, onChanged: () -> Unit, onApp: (FdApp, List<FdApp>) -> Unit, onManage: () -> Unit,
) {
    val context = LocalContext.current
    var ordering by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val byId = remember(all) { all.associateBy { it.id } }
    val lists = store.lists()
    val labels = store.labels()
    val saved = store.savedFilters()
    val offline = FdFilter(noInternet = true, age = FdAge.Year)
    fun idsOf(k: String): List<String> = when {
        k == "fav" -> store.favorites()
        k == "try" -> store.toTry()
        k == "ign" -> store.ignored().toList()
        k == "viewed" -> store.viewed()
        k == "removed" -> store.tried()
        k.startsWith("list:") -> lists.firstOrNull { it.name == k.removePrefix("list:") }?.ids.orEmpty()
        k.startsWith("label:") -> FdLists.withLabel(labels, k.removePrefix("label:"))
        else -> emptyList()
    }
    val upWords = stringResource(R.string.fd_a11y_up)
    val downWords = stringResource(R.string.fd_a11y_down)
    val smartFilter = when {
        key == "smart:#offline" -> offline
        key.startsWith("smart:") -> saved[key.removePrefix("smart:")]
        else -> null
    }
    val smart by produceState<List<FdApp>?>(null, key, smartFilter) {
        value = smartFilter?.let { f -> withContext(Dispatchers.IO) { db.list(FdDb.Request(filter = f.copy(state = FdState.Any), sort = FdSort.Updated)).filter { it.id !in ui.ignored }.take(200) } }
    }
    val apps = if (smartFilter != null) smart.orEmpty() else idsOf(key).mapNotNull { byId[it] }
    val movable = key == "fav" || key.startsWith("list:")

    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PageChip(stringResource(R.string.fd_favorites), key == "fav", "fd:fav:0") { onKey("fav") }
                PageChip(stringResource(R.string.fd_to_try), key == "try", "fd:fav:1") { onKey("try") }
                PageChip(stringResource(R.string.fd_ignored), key == "ign", "fd:fav:2") { onKey("ign") }
                PageChip(stringResource(R.string.fd_l_viewed), key == "viewed", "fd:fav:viewed") { onKey("viewed") }
                PageChip(stringResource(R.string.fd_l_removed), key == "removed", "fd:fav:removed") { onKey("removed") }
                lists.forEachIndexed { i, l -> PageChip(l.name, key == "list:" + l.name, "fd:fav:list:$i") { onKey("list:" + l.name) } }
                PageChip("＋ " + stringResource(R.string.fd_l_new), false, "fd:fav:new") { name = ""; naming = "" }
                PageChip(stringResource(R.string.fd_l_manage), false, "fd:fav:manage") { onManage() }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FdLists.labelCounts(labels).forEachIndexed { i, (label, n) ->
                    MetroText("● $label · $n", size = 15.sp, color = if (key == "label:$label") LocalAccent.current else labelColor(store, label), maxLines = 1, modifier = Modifier.testTag("fd:fav:label:$i").metroPress(onClick = { onKey("label:$label") }).padding(horizontal = 6.dp, vertical = 8.dp))
                }
                PageChip(stringResource(R.string.fd_l_smart_offline), key == "smart:#offline", "fd:fav:smart:offline") { onKey("smart:#offline") }
                saved.keys.forEachIndexed { i, n -> PageChip("⌕ $n", key == "smart:$n", "fd:fav:smart:$i") { onKey("smart:$n") } }
            }
            // What can be done with the list on show: order it, rename it, share it, keep it on Start, clean it (F331, F336, F351, F358).
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (movable && apps.size > 1) PageChip(stringResource(R.string.fd_l_order), ordering, "fd:fav:order") { ordering = !ordering }
                if (key.startsWith("list:")) {
                    val n = key.removePrefix("list:")
                    PageChip(stringResource(R.string.fd_l_rename), false, "fd:fav:rename") { name = n; renaming = true; naming = n }
                    PageChip(stringResource(R.string.fd_l_delete), false, "fd:fav:delete") { store.saveLists(FdLists.delete(lists, n)); onKey("fav"); onChanged() }
                    PageChip(stringResource(R.string.fd_l_pin), false, "fd:fav:pin") { runCatching { context.startActivity(StartPin.intent(context, MiniLink.fdroidList(n), n)) } }
                }
                if ((key == "fav" || key == "try" || key.startsWith("list:") || key.startsWith("label:")) && apps.isNotEmpty()) PageChip(stringResource(R.string.fd_share), false, "fd:fav:share") {
                    val title = if (key.startsWith("list:")) key.removePrefix("list:") else if (key.startsWith("label:")) key.removePrefix("label:") else context.getString(if (key == "fav") R.string.fd_favorites else R.string.fd_to_try)
                    shareList(context, title, apps)
                }
                if (key == "viewed") PageChip(stringResource(R.string.fd_l_viewed_clear), false, "fd:fav:clearviewed") { store.clearViewed(); onChanged() }
            }
            if (key.startsWith("label:")) {
                val label = key.removePrefix("label:")
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FdLists.COLORS.forEachIndexed { i, c -> MetroText("●", size = 26.sp, color = Color(c), maxLines = 1, modifier = Modifier.testTag("fd:fav:color:$i").metroPress(onClick = { store.setLabelColor(label, i); onChanged() }).padding(4.dp)) }
                }
            }
            if (key == "removed") PageNote(stringResource(R.string.fd_l_removed_note), Modifier.padding(top = 6.dp))
            if (smartFilter != null) PageNote(stringResource(R.string.fd_l_smart_note), Modifier.padding(top = 6.dp))
            if (apps.isNotEmpty()) PageNote(pluralStringResource(R.plurals.fd_l_apps, apps.size, apps.size), Modifier.padding(top = 6.dp))
        }
        if (apps.isEmpty()) item { FdEmpty("♡", stringResource(if (key == "fav") R.string.fd_no_favorites else R.string.fd_no_marked)) }
        if (ordering && movable) {
            items(apps, key = { "o:" + it.id }) { a ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MetroText("▲", size = 22.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.testTag("fd:fav:up:${a.id}").semantics { contentDescription = upWords }.metroPress(onClick = { move(store, key, a.id, true); onChanged() }).padding(12.dp))
                    MetroText("▼", size = 22.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.testTag("fd:fav:down:${a.id}").semantics { contentDescription = downWords }.metroPress(onClick = { move(store, key, a.id, false); onChanged() }).padding(12.dp))
                    Column(Modifier.weight(1f)) { FdRow(a, ui, false) { onApp(it, apps) } }
                }
            }
        } else {
            items(apps, key = { "a:" + it.id }) { a -> FdRow(a, ui, false) { onApp(it, apps) } }
        }
    }
    naming?.let { start ->
        DialogFrame(onCancel = { naming = null; renaming = false }, title = stringResource(if (renaming) R.string.fd_l_rename else R.string.fd_l_new)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MetroTextField(name, { name = it.take(FdLists.MAX_NAME) }, stringResource(R.string.fd_l_name_hint), Modifier.testTag("fd:list:name"))
                MetroButton(stringResource(R.string.fd_save), Modifier.fillMaxWidth().testTag("fd:list:save"), ButtonRole.Primary) {
                    val next = if (renaming) FdLists.rename(lists, start, name) else FdLists.create(lists, name)
                    if (next !== lists) { store.saveLists(next); FdLists.clean(name)?.let { onKey("list:$it") }; onChanged() }
                    naming = null; renaming = false
                }
            }
        }
    }
}

private fun move(store: FdStore, key: String, id: String, up: Boolean) {
    if (key == "fav") store.setFavorites(FdLists.move(store.favorites(), id, up))
    else store.saveLists(store.lists().map { if ("list:" + it.name == key) FdList(it.name, FdLists.move(it.ids, id, up)) else it })
}

fun shareList(context: Context, title: String, apps: List<FdApp>) {
    val text = FdLists.shareText(title, apps.map { it.name to it.id })
    runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Lists with a name, labels and a note for an app, in its page (F332, F333, F341, F344, F346). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdListMarks(id: String, store: FdStore, onChanged: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var label by remember { mutableStateOf("") }
    var list by remember { mutableStateOf("") }
    val lists = remember(tick) { store.lists() }
    val labels = remember(tick) { store.labels() }
    MetroText(stringResource(R.string.fd_l_in_lists), size = 14.sp, color = LocalAccent.current, maxLines = 1)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lists.forEachIndexed { i, l -> PageChip(l.name, id in l.ids, "fd:mark:list:$i") { store.saveLists(FdLists.toggle(store.lists(), l.name, id)); tick++; onChanged() } }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { MetroTextField(list, { list = it.take(FdLists.MAX_NAME) }, stringResource(R.string.fd_l_name_hint), Modifier.testTag("fd:mark:newlist")) }
        PageChip(stringResource(R.string.fd_l_create), false, "fd:mark:createlist") {
            val made = FdLists.create(store.lists(), list)
            FdLists.clean(list)?.let { n -> store.saveLists(FdLists.toggle(made, n, id)); list = ""; tick++; onChanged() }
        }
    }
    MetroText(stringResource(R.string.fd_l_labels), size = 14.sp, color = LocalAccent.current, maxLines = 1)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        labels[id].orEmpty().forEach { l -> MetroText("● $l ✕", size = 15.sp, color = labelColor(store, l), maxLines = 1, modifier = Modifier.metroPress(onClick = { store.saveLabels(FdLists.toggleLabel(store.labels(), id, l)); tick++; onChanged() }).padding(vertical = 8.dp)) }
        FdLists.labelCounts(labels).map { it.first }.filter { l -> labels[id].orEmpty().none { it.equals(l, true) } }.take(6).forEach { l ->
            MetroText("○ $l", size = 15.sp, color = labelColor(store, l), maxLines = 1, modifier = Modifier.metroPress(onClick = { store.saveLabels(FdLists.toggleLabel(store.labels(), id, l)); tick++; onChanged() }).padding(vertical = 8.dp))
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { MetroTextField(label, { label = it.take(FdLists.MAX_LABEL) }, stringResource(R.string.fd_l_label_hint), Modifier.testTag("fd:mark:newlabel")) }
        PageChip(stringResource(R.string.fd_l_label_add), false, "fd:mark:addlabel") {
            if (FdLists.cleanLabel(label) != null && labels[id].orEmpty().none { it.equals(label.trim(), true) }) { store.saveLabels(FdLists.toggleLabel(store.labels(), id, label)); label = ""; tick++; onChanged() }
        }
    }
}

/** Files and texts of the lists: export, import, a text with packages, the apps of this phone for a new one, the restore with one queue (F334 to F340). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdListsSheet(store: FdStore, all: List<FdApp>, installed: Map<String, Long>, system: Set<String>, guide: FdGuide, askData: (Long, () -> Unit) -> Unit, onChanged: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val byId = remember(all) { all.associateBy { it.id } }
    var pending by remember { mutableStateOf("") }
    var pasted by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<FdApp>?>(null) }
    var missing by remember { mutableIntStateOf(0) }
    var restore by remember { mutableStateOf<List<FdApp>>(emptyList()) }
    val ours = remember(all, installed) { all.filter { it.id in installed && it.id !in system && it.repo == 1L }.map { it.id } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) MetroToast.show(context, if (writeText(context, uri, pending)) R.string.fd_l_exported else R.string.fd_export_failed)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val kept = uri?.let { readText(context, it) }?.let { FdLists.fromJson(it) }
        if (uri == null) return@rememberLauncherForActivityResult
        if (kept == null) { MetroToast.show(context, R.string.fd_l_import_bad); return@rememberLauncherForActivityResult }
        val merged = FdLists.merge(keptNow(store), kept)
        store.setFavorites(merged.favorites); store.setToTry(merged.toTry); store.setIgnored(merged.ignored); store.saveLists(merged.lists); store.saveLabels(merged.labels)
        merged.ratings.forEach { (id, r) -> if (store.rating(id) == (0 to "")) store.setRating(id, r.first, r.second) }
        restore = kept.installed.filter { it !in installed }.mapNotNull { byId[it] }.filter { it.compat.isEmpty() }
        missing = kept.installed.count { it !in installed && byId[it] == null }
        MetroToast.show(context, R.string.fd_l_imported)
        onChanged()
    }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_l_manage)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(R.string.fd_l_files_note))
            MetroButton(stringResource(R.string.fd_l_export), Modifier.fillMaxWidth().testTag("fd:lists:export")) { pending = FdLists.toJson(keptNow(store)); save.launch("metrowin-fdroid-lists.json") }
            MetroButton(stringResource(R.string.fd_l_export_installed, ours.size), Modifier.fillMaxWidth().testTag("fd:lists:installed")) { pending = FdLists.toJson(keptNow(store, ours)); save.launch("metrowin-fdroid-phone.json") }
            MetroButton(stringResource(R.string.fd_l_import), Modifier.fillMaxWidth().testTag("fd:lists:import")) { open.launch(arrayOf("application/json", "text/plain", "*/*")) }
            if (restore.isNotEmpty() || missing > 0) {
                MetroText(stringResource(R.string.fd_l_restore_title), size = 15.sp, color = LocalAccent.current, maxLines = 1)
                PageNote(pluralStringResource(R.plurals.fd_l_apps, restore.size, restore.size) + if (missing > 0) " · " + stringResource(R.string.fd_l_paste_missing, missing) else "")
                if (restore.isNotEmpty()) {
                    val total = restore.sumOf { it.size }
                    MetroButton(stringResource(R.string.fd_l_restore_go, Formatter.formatShortFileSize(context, total)), Modifier.fillMaxWidth().testTag("fd:lists:restore"), ButtonRole.Primary) {
                        guide.require(context) { askData(total) { restore.forEach { a -> FdTransfers.start(context, a) { j -> report(context, j) } } } }
                        onClose()
                    }
                }
            }
            MetroText(stringResource(R.string.fd_l_paste_title), size = 15.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
            MetroTextField(pasted, { pasted = it.take(20_000) }, stringResource(R.string.fd_l_paste_hint), Modifier.testTag("fd:lists:paste"))
            MetroButton(stringResource(R.string.fd_l_paste_go), Modifier.fillMaxWidth().testTag("fd:lists:find")) {
                val ids = FdLists.packagesIn(pasted)
                found = ids.mapNotNull { byId[it] }
                missing = ids.size - found!!.size
            }
            found?.let { list ->
                PageNote(stringResource(R.string.fd_l_paste_found, list.size, missing))
                if (list.isNotEmpty()) MetroButton(stringResource(R.string.fd_l_paste_add), Modifier.fillMaxWidth().testTag("fd:lists:addtry"), ButtonRole.Primary) {
                    store.setToTry((store.toTry() + list.map { it.id }).distinct().take(FdLists.MAX_APPS)); onChanged(); found = null; pasted = ""
                }
            }
        }
    }
}
