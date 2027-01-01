package com.metrowin.launcher.fdroid

import com.metrowin.launcher.ui.anim.metroTween
import androidx.compose.ui.graphics.drawscope.Stroke
import com.metrowin.launcher.ui.components.describe
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.text.format.Formatter
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import java.text.DateFormat
import java.util.Date

private fun whenText(ms: Long): String = if (ms <= 0) "–" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

/** A small row of choices, one lit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(title: Int, options: List<Pair<String, T>>, selected: T, tag: String, onPick: (T) -> Unit) {
    MetroText(stringResource(title), size = 15.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, (label, value) -> FdChip(label, value == selected, "$tag:$i") { onPick(value) } }
    }
}

/** The same, to turn on and off several (categories, licences, anti-features). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Many(title: Int, options: List<Pair<String, String>>, selected: Set<String>, tag: String, onChange: (Set<String>) -> Unit) {
    if (options.isEmpty()) return
    MetroText(stringResource(title), size = 15.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, (label, key) -> FdChip(label, key in selected, "$tag:$i") { onChange(if (key in selected) selected - key else selected + key) } }
    }
}

/**
 * Everything the catalog can be narrowed by, in one panel (F48 to F58, F61, F63): in a dialog on a phone, at the side of the results on a tablet.
 * Each change applies at once.
 */
@Composable
fun FdFilterPanel(
    filter: FdFilter, onChange: (FdFilter) -> Unit, ui: FdUi, categoryCounts: List<Pair<String, Int>>, licenses: List<Pair<String, Int>>, saved: Map<String, FdFilter>,
    onSave: (String) -> Unit, onApply: (FdFilter) -> Unit, onDeleteSaved: (String) -> Unit, modifier: Modifier = Modifier,
) {
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (saved.isNotEmpty()) {
            MetroText(stringResource(R.string.fd_f_saved), size = 15.sp, color = LocalAccent.current, maxLines = 1)
            saved.forEach { (n, f) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MetroText(n, size = 17.sp, maxLines = 1, modifier = Modifier.weight(1f).metroPress(onClick = { onApply(f) }).padding(vertical = 8.dp))
                    MetroText("✕", size = 17.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.describe(stringResource(R.string.a11y_delete_saved_search)).metroPress(onClick = { onDeleteSaved(n) }).padding(12.dp))
                }
            }
        }
        Choice(R.string.fd_f_state, listOf(stringResource(R.string.fd_any) to FdState.Any, stringResource(R.string.fd_f_not_installed) to FdState.NotInstalled, stringResource(R.string.fd_installed) to FdState.Installed, stringResource(R.string.fd_updates) to FdState.Updatable), filter.state, "fd:f:state") { onChange(filter.copy(state = it)) }
        Many(R.string.fd_f_categories, categoryCounts.map { (c, n) -> "${ui.category(c)} ($n)" to c }, filter.categories, "fd:f:cat") { onChange(filter.copy(categories = it)) }
        Many(R.string.fd_f_license, licenses.take(10).map { (l, n) -> "$l ($n)" to l }, filter.licenses, "fd:f:lic") { onChange(filter.copy(licenses = it)) }
        FdSwitch(stringResource(R.string.fd_f_free), filter.onlyFree, { onChange(filter.copy(onlyFree = it)) })
        Many(R.string.fd_f_anti, ui.antiFeatures.entries.map { it.value to it.key }, filter.noAnti, "fd:f:anti") { onChange(filter.copy(noAnti = it)) }
        FdSwitch(stringResource(R.string.fd_f_no_internet), filter.noInternet, { onChange(filter.copy(noInternet = it)) })
        FdSwitch(stringResource(R.string.fd_f_no_location), filter.noLocation, { onChange(filter.copy(noLocation = it)) })
        FdSwitch(stringResource(R.string.fd_f_no_contacts), filter.noContacts, { onChange(filter.copy(noContacts = it)) })
        Choice(R.string.fd_f_size, listOf(stringResource(R.string.fd_any) to 0, "5 MB" to 5, "20 MB" to 20, "50 MB" to 50, "100 MB" to 100), filter.maxSizeMb, "fd:f:size") { onChange(filter.copy(maxSizeMb = it)) }
        Choice(R.string.fd_f_age, listOf(stringResource(R.string.fd_any) to FdAge.Any, stringResource(R.string.fd_f_age_month) to FdAge.Month, stringResource(R.string.fd_f_age_year) to FdAge.Year, stringResource(R.string.fd_f_age_stale) to FdAge.Stale), filter.age, "fd:f:age") { onChange(filter.copy(age = it)) }
        Choice(R.string.fd_f_sdk_to, listOf(stringResource(R.string.fd_any) to 0, "Android 8" to 26, "Android 10" to 29, "Android 12" to 31, "Android 14" to 34), filter.sdkUpTo, "fd:f:sdkto") { onChange(filter.copy(sdkUpTo = it)) }
        Choice(R.string.fd_f_sdk_from, listOf(stringResource(R.string.fd_any) to 0, "Android 8" to 26, "Android 10" to 29, "Android 12" to 31, "Android 14" to 34), filter.sdkFrom, "fd:f:sdkfrom") { onChange(filter.copy(sdkFrom = it)) }
        FdSwitch(stringResource(R.string.fd_f_local), filter.localized, { onChange(filter.copy(localized = it)) })
        if (naming) {
            MetroTextField(name, { name = it.take(40) }, stringResource(R.string.fd_f_name), Modifier.padding(top = 8.dp).testTag("fd:f:name"))
            MetroButton(stringResource(R.string.fd_save), Modifier.fillMaxWidth(), ButtonRole.Primary) { if (name.isNotBlank()) { onSave(name); naming = false; name = "" } }
        } else if (filter.active) {
            MetroButton(stringResource(R.string.fd_f_save), Modifier.fillMaxWidth().padding(top = 8.dp)) { naming = true }
        }
        MetroButton(stringResource(R.string.fd_f_reset), Modifier.fillMaxWidth().testTag("fd:f:reset")) { onChange(FdFilter()) }
    }
}

/** The filters that are on as chips; a touch on one takes that filter away, and "clear" takes them all (F62, F63, FG33). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdFilterSummary(filter: FdFilter, ui: FdUi, onReset: () -> Unit, modifier: Modifier = Modifier, onChange: ((FdFilter) -> Unit)? = null) {
    if (!filter.active) return
    val parts = ArrayList<Pair<String, (FdFilter) -> FdFilter>>()
    filter.categories.forEach { c -> parts += ui.category(c) to { f -> f.copy(categories = f.categories - c) } }
    filter.licenses.forEach { l -> parts += l to { f -> f.copy(licenses = f.licenses - l) } }
    if (filter.onlyFree) parts += stringResource(R.string.fd_f_free_short) to { f -> f.copy(onlyFree = false) }
    filter.noAnti.forEach { a -> parts += ("−" + ui.anti(a)) to { f -> f.copy(noAnti = f.noAnti - a) } }
    if (filter.noInternet) parts += stringResource(R.string.fd_f_no_internet_short) to { f -> f.copy(noInternet = false) }
    if (filter.noLocation) parts += stringResource(R.string.fd_f_no_location_short) to { f -> f.copy(noLocation = false) }
    if (filter.noContacts) parts += stringResource(R.string.fd_f_no_contacts_short) to { f -> f.copy(noContacts = false) }
    if (filter.maxSizeMb > 0) parts += "≤ ${filter.maxSizeMb} MB" to { f -> f.copy(maxSizeMb = 0) }
    when (filter.age) { FdAge.Month -> stringResource(R.string.fd_f_age_month); FdAge.Year -> stringResource(R.string.fd_f_age_year); FdAge.Stale -> stringResource(R.string.fd_f_age_stale); else -> null }?.let { parts += it to { f: FdFilter -> f.copy(age = FdAge.Any) } }
    if (filter.sdkUpTo > 0) parts += "SDK ≤ ${filter.sdkUpTo}" to { f -> f.copy(sdkUpTo = 0) }
    if (filter.sdkFrom > 0) parts += "SDK ≥ ${filter.sdkFrom}" to { f -> f.copy(sdkFrom = 0) }
    if (filter.localized) parts += stringResource(R.string.fd_f_local_short) to { f -> f.copy(localized = false) }
    when (filter.state) { FdState.NotInstalled -> stringResource(R.string.fd_f_not_installed); FdState.Installed -> stringResource(R.string.fd_installed); FdState.Updatable -> stringResource(R.string.fd_updates); else -> null }?.let { parts += it to { f: FdFilter -> f.copy(state = FdState.Any) } }
    val fill = LocalAccent.current
    Column(modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            parts.forEachIndexed { i, (label, remove) ->
                val chip = Modifier.heightIn(min = 36.dp).background(fill).padding(horizontal = 10.dp, vertical = 6.dp).testTag("fd:f:chip:$i")
                MetroText("$label  ✕", size = 14.sp, weight = FontWeight.Normal, color = FdStyle.ink(fill), maxLines = 2, modifier = if (onChange != null) Modifier.metroPress(onClick = { onChange(remove(filter)) }).then(chip) else chip)
            }
        }
        MetroText(stringResource(R.string.fd_f_clear), size = 14.sp, color = accentText(), maxLines = 1, modifier = Modifier.metroPress(onClick = onReset).padding(vertical = 10.dp, horizontal = 2.dp).testTag("fd:f:clear"))
    }
}

/** How to order a list, and the other way round with one touch (F59, F60). */
@Composable
fun FdSortSheet(sort: FdSort, reverse: Boolean, searching: Boolean, onSort: (FdSort) -> Unit, onReverse: () -> Unit, onClose: () -> Unit) {
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_sort)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val options = listOfNotNull(
                if (searching) R.string.fd_s_relevance to FdSort.Relevance else null, R.string.fd_s_name to FdSort.Name, R.string.fd_s_updated to FdSort.Updated,
                R.string.fd_s_added to FdSort.Added, R.string.fd_s_size to FdSort.Size,
            )
            options.forEach { (label, value) -> FdChip(stringResource(label), sort == value, "fd:sort:${value.name}", Modifier.fillMaxWidth()) { onSort(value); onClose() } }
            // The arrow of the order turns over when the order does (FG34).
            val turn by animateFloatAsState(if (reverse) 180f else 0f, if (LocalReduceMotion.current) snap() else metroTween(200), label = "order")
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).metroPress(onClick = onReverse).testTag("fd:sort:reverse"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                MetroText("↑", size = 24.sp, color = accentText(), maxLines = 1, modifier = Modifier.graphicsLayer { rotationZ = turn })
                MetroText(stringResource(R.string.fd_s_reverse), size = 17.sp, weight = FontWeight.Normal, maxLines = 2, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** The state of the catalog (F31): what is kept, from when, how big, the last error, with the ways to read it again or throw it away. */
@Composable
fun FdStatusSheet(
    repos: List<FdRepo>, apps: Int, store: FdStore, onFull: () -> Unit, onClear: () -> Unit, onProxy: () -> Unit, onImages: () -> Unit, onKey: (FdRepo, String) -> Unit, onClose: () -> Unit,
) {
    val context = LocalContext.current
    val db = remember { FdDb.of(context) }
    var images by remember { mutableStateOf(FdImages.size(context)) }
    var limit by remember { mutableStateOf(store.imageMb) }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_st_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PageNote(pluralStringResource(R.plurals.fd_st_apps, apps, apps))
            repos.filter { it.enabled }.forEach { r ->
                MetroText(r.name, size = 17.sp, maxLines = 1)
                PageNote(stringResource(R.string.fd_st_repo, r.apps, "v" + r.format, whenText(r.stamp), whenText(r.fetched)))
                if (r.error.isNotEmpty()) PageNote(stringResource(R.string.fd_st_error, stringResource(errorRes(parseError(r.error).first)) + parseError(r.error).second.let { if (it.isEmpty()) "" else " ($it)" }))
                // The key of the repository is not the one kept: it can be compared and, if the user allowed it, accepted (F300).
                parseError(r.error).let { (kind, shown) -> if (kind == FdError.Fingerprint && shown.length == 64) MetroButton(stringResource(R.string.fd_key_compare), Modifier.fillMaxWidth().testTag("fd:st:key")) { onKey(r, shown) } }
            }
            PageNote(stringResource(R.string.fd_st_size, Formatter.formatShortFileSize(context, db.fileSize())))
            PageNote(stringResource(R.string.fd_st_images, Formatter.formatShortFileSize(context, images)))
            Choice(R.string.fd_st_image_limit, listOf(20, 50, 100, 200).map { "$it MB" to it }, limit, "fd:st:img") { limit = it; store.imageMb = it; FdImages.trim(context, it); images = FdImages.size(context) }
            MetroButton(stringResource(R.string.fd_full_update), Modifier.fillMaxWidth().testTag("fd:st:full")) { onFull(); onClose() }
            MetroButton(stringResource(R.string.fd_st_clear_images), Modifier.fillMaxWidth()) { FdImages.clear(context); images = 0; onImages() }
            MetroButton(stringResource(R.string.fd_st_clear), Modifier.fillMaxWidth(), ButtonRole.Danger) { onClear(); onClose() }
            if (store.on(FdOption.Proxy)) MetroButton(stringResource(R.string.fd_proxy_title), Modifier.fillMaxWidth()) { onProxy() }
        }
    }
}

/** The address of the proxy and its kind (F39). */
@Composable
fun FdProxySheet(store: FdStore, onClose: () -> Unit) {
    var address by remember { mutableStateOf(store.proxy) }
    var kind by remember { mutableStateOf(store.proxyKind) }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_proxy_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroTextField(address, { address = it.take(80) }, stringResource(R.string.fd_proxy_addr), Modifier.testTag("fd:proxy"))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FdChip("HTTP", kind == "http", "fd:proxy:http") { kind = "http" }
                FdChip("SOCKS", kind == "socks", "fd:proxy:socks") { kind = "socks" }
            }
            PageNote(stringResource(R.string.fd_proxy_note))
            MetroButton(stringResource(R.string.fd_save), Modifier.fillMaxWidth(), ButtonRole.Primary) { store.proxy = address; store.proxyKind = kind; onClose() }
        }
    }
}

/** Before a big download on a network that costs (F36, F37). */
@Composable
fun FdMeteredSheet(policy: FdPolicy, bytes: Long, onGo: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_metered_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(if (policy == FdPolicy.DataSaver) R.string.fd_saver_body else R.string.fd_metered_body, Formatter.formatShortFileSize(context, bytes)))
            MetroButton(stringResource(R.string.fd_go), Modifier.fillMaxWidth().testTag("fd:metered:go"), ButtonRole.Primary) { onGo(); onClose() }
            MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

// ---- the pages of the pivot ----

/** The downloads under way, with how far each is and the buttons that fit, and the ones done, with how they ended and the hash that was checked (F88, F172, F194). */
@Composable
fun FdDownloadsPage(store: FdStore, ui: FdUi, onApp: (String) -> Unit, version: Int, guide: FdGuide) {
    var cleared by remember { mutableStateOf(0) }
    var only by remember { mutableStateOf(0) }
    // In the order of the queue; the ones that wait can be moved up or down (FG67).
    val jobs = FdTransfers.jobs.values.sortedBy { it.rank }
    val upWord = stringResource(R.string.fd_repo_up)
    val downWord = stringResource(R.string.fd_repo_down)
    val log = remember(version, cleared, jobs.size, jobs.count { it.phase == FdPhase.Done || it.phase == FdPhase.Failed }) { store.downloads() }
    // The log of installs (F220) and the updates done, from one version to the next (F259, F269).
    val shown = when (only) { 1 -> log.filter { it.kind == "install" || it.kind == "file" || it.kind == "remove" }; 2 -> log.filter { it.kind == "update" && it.result == "ok" }; else -> log }
    LazyColumn(Modifier.fillMaxWidth()) {
        item {
            FdBatchCard()
            FdFileTools(guide, onApp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(R.string.fd_any, R.string.fd_log_installs, R.string.fd_log_updates).forEachIndexed { i, l -> FdChip(stringResource(l), only == i, "fd:log:$i") { only = i } }
            }
        }
        if (jobs.isEmpty() && shown.isEmpty()) item { PageNote(stringResource(R.string.fd_no_downloads), Modifier.padding(top = 8.dp)) }
        items(jobs, key = { "a:" + it.app.id }) { job ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    MetroText(job.app.name, size = 18.sp, maxLines = 1, modifier = Modifier.weight(1f).metroPress(onClick = { onApp(job.app.id) }))
                    if (job.phase == FdPhase.Queued || job.phase == FdPhase.Paused) {
                        FdChip("▲", false, "fd:q:up:${job.app.id}", Modifier.semantics { contentDescription = upWord }) { FdTransfers.move(job.app.id, true) }
                        FdChip("▼", false, "fd:q:down:${job.app.id}", Modifier.semantics { contentDescription = downWord }) { FdTransfers.move(job.app.id, false) }
                    }
                }
                FdJobBlock(job)
            }
        }
        items(shown, key = { "l:" + it.time + it.id }) { d ->
            Column(Modifier.fillMaxWidth().metroPress(onClick = { onApp(d.id) }).padding(vertical = 8.dp)) {
                MetroText(d.name + if (d.version.isNotEmpty()) " · " + (if (d.from.isNotEmpty() && d.kind == "update") d.from + " → " else "") + d.version else "", size = 18.sp, maxLines = 1)
                val result = resultText(d.result)
                PageNote(whenText(d.time) + " · " + result)
                if (d.hash.isNotEmpty()) PageNote(stringResource(R.string.fd_ph_hash, d.hash.take(16)))
            }
        }
        if (shown.isNotEmpty()) item { MetroButton(stringResource(R.string.fd_dl_clear), Modifier.fillMaxWidth().padding(top = 8.dp)) { store.clearDownloads(); cleared++ } }
    }
}

/** What a long touch on a row offers: open, install or update, favourite, ignore, share, the page on the web (F105). */
@Composable
fun FdQuickSheet(app: FdApp, ui: FdUi, store: FdStore, onFavorite: () -> Unit, onIgnore: () -> Unit, onInstall: () -> Unit, onOpen: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val have = ui.installed[app.id]
    val fav = app.id in ui.favorites
    val ignored = app.id in ui.ignored
    DialogFrame(onCancel = onClose, title = app.name) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // The icon big, and what the app is, before the choices (FG13).
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                FdIcon(app, 96)
                MetroText(app.summary, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 5, modifier = Modifier.weight(1f))
            }
            MetroButton(stringResource(R.string.fd_q_open), Modifier.fillMaxWidth().testTag("fd:q:open"), ButtonRole.Primary) { onOpen(); onClose() }
            if (app.compat.isEmpty() && app.id !in ui.system && (have == null || app.versionCode > have) && !FdTransfers.catalogOnly) MetroButton(stringResource(if (have == null) R.string.fd_install else R.string.fd_update), Modifier.fillMaxWidth().testTag("fd:q:install")) { onInstall(); onClose() }
            MetroButton(stringResource(if (fav) R.string.fd_fav_del else R.string.fd_fav_add), Modifier.fillMaxWidth().testTag("fd:q:fav")) { onFavorite(); onClose() }
            MetroButton(stringResource(if (ignored) R.string.fd_unignore else R.string.fd_ignore), Modifier.fillMaxWidth().testTag("fd:q:ignore")) { onIgnore(); onClose() }
            MetroButton(stringResource(R.string.fd_share), Modifier.fillMaxWidth()) {
                val text = app.name + "\n" + if (app.repo == 1L) "https://f-droid.org/packages/${app.id}/" else app.id
                runCatching { context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), null).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                onClose()
            }
            if (app.repo == 1L) MetroButton(stringResource(R.string.fd_q_web), Modifier.fillMaxWidth()) { openUrl(context, "https://f-droid.org/packages/${app.id}/"); onClose() }
        }
    }
}

/** Every switch of the mini app and the choices that are not switches, inside the app too (F117, F102, F190, F191, F199). */
@Composable
fun FdOptionsSheet(store: FdStore, onChanged: () -> Unit, onTour: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var density by remember { mutableStateOf(store.density) }
    var cols by remember { mutableStateOf(store.gridCols) }
    var big by remember { mutableStateOf(store.bigMb) }
    var days by remember { mutableStateOf(store.apkDays) }
    var kept by remember { mutableStateOf(FdTransfers.keptSize(context)) }
    var startPage by remember { mutableStateOf(store.startPage) }
    var hidden by remember { mutableStateOf(store.hiddenAnti) }
    val state = remember { mutableStateMapOf<String, Boolean>().apply { FdOption.entries.forEach { put(it.key, store.on(it)) } } }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_options)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // The switches in groups, each group with a big light title and, under each switch, the first sentence of what it does (FG79).
            FdG2.Group.entries.forEach { g ->
                MetroText(stringResource(groupTitle(g)), size = 24.sp, color = accentText(), maxLines = Int.MAX_VALUE, modifier = Modifier.padding(top = 16.dp).testTag("fd:opt:group:${g.name}"))
                FdOption.entries.filter { FdG2.group(it) == g }.forEach { o ->
                    FdSwitch(stringResource(o.label), state[o.key] == true, { store.set(o, it); state[o.key] = it; if (o == FdOption.AutoUpdate) FdAuto.schedule(context) else FdBackground.schedule(context); onChanged() }, Modifier.testTag("fd:opt:${o.key}"))
                    com.metrowin.launcher.ui.settings.MiniInfoTable.of("mini.fdroid." + o.key)?.let { PageNote(FdG2Text.split(stringResource(it)).first, Modifier.padding(bottom = 10.dp)) }
                }
                when (g) {
                    FdG2.Group.Look -> {
                        Choice(R.string.fd_o_density, listOf(stringResource(R.string.fd_o_compact) to 0, stringResource(R.string.fd_o_normal) to 1, stringResource(R.string.fd_o_roomy) to 2), density, "fd:o:density") { density = it; store.density = it; onChanged() }
                        Choice(R.string.fd_o_cols, listOf(2, 3, 4).map { "$it" to it }, cols, "fd:o:cols") { cols = it; store.gridCols = it; onChanged() }
                    }
                    FdG2.Group.Search -> if (state[FdOption.HideAnti.key] == true) {
                        // Which anti-features the switch "leave out" applies to (F452).
                        MetroText(stringResource(R.string.fd_o_hide_anti), size = 15.sp, color = LocalAccent.current, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(top = 8.dp))
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FdNames.antiIds.forEachIndexed { i, id ->
                                FdChip(stringResource(FdNames.antiName(id) ?: R.string.fd_any), id in hidden, "fd:o:anti:$i") { hidden = if (id in hidden) hidden - id else hidden + id; store.hiddenAnti = hidden; onChanged() }
                            }
                        }
                    }
                    FdG2.Group.Downloads -> {
                        Choice(R.string.fd_o_big, listOf(0, 10, 20, 50, 100).map { (if (it == 0) stringResource(R.string.fd_any) else "$it MB") to it }, big, "fd:o:big") { big = it; store.bigMb = it; onChanged() }
                        Choice(R.string.fd_o_apk_days, listOf(1, 7, 30).map { "$it" to it }, days, "fd:o:days") { days = it; store.apkDays = it; onChanged() }
                        FdLimitChoices(store, onChanged)
                        PageNote(stringResource(R.string.fd_o_kept, Formatter.formatShortFileSize(context, kept)))
                        MetroButton(stringResource(R.string.fd_o_clear_kept), Modifier.fillMaxWidth()) { FdTransfers.clearKept(context); kept = FdTransfers.keptSize(context) }
                    }
                    // The page the mini app opens on (F463).
                    FdG2.Group.More -> Choice(R.string.fd_o_start, listOf(stringResource(R.string.fd_o_last) to -1) + listOf(R.string.fd_latest, R.string.fd_categories, R.string.fd_updates, R.string.fd_installed, R.string.fd_favorites, R.string.fd_downloads).mapIndexed { i, r -> stringResource(r) to i }, startPage, "fd:o:start") { startPage = it; store.startPage = it; onChanged() }
                    else -> Unit
                }
            }
            MetroButton(stringResource(R.string.fd_tour_again), Modifier.fillMaxWidth().padding(top = 16.dp)) { onTour() }
            // Every switch back to what it is at the start (F381): the lists, the notes and the downloads stay.
            MetroButton(stringResource(R.string.fd_o_reset), Modifier.fillMaxWidth().testTag("fd:opt:reset")) {
                store.resetOptions(); FdOption.entries.forEach { state[it.key] = store.on(it) }; FdAuto.schedule(context); FdBackground.schedule(context); onChanged()
            }
        }
    }
}

private fun groupTitle(g: FdG2.Group): Int = when (g) {
    FdG2.Group.Look -> R.string.fd_g_look
    FdG2.Group.Search -> R.string.fd_g_search
    FdG2.Group.Downloads -> R.string.fd_g_downloads
    FdG2.Group.Updates -> R.string.fd_g_updates
    FdG2.Group.Shizuku -> R.string.fd_g_shizuku
    FdG2.Group.Privacy -> R.string.fd_g_privacy
    FdG2.Group.More -> R.string.fd_g_more
}

/**
 * The first start: a welcome with four tiles that put themselves together and one button, "Start" (FG81), then the short tour of what the pages are, what a long
 * touch does, where the options are (F126), each page with a flat picture and a square for each page at the bottom (FG80).
 */
@Composable
fun FdTourSheet(onClose: () -> Unit) {
    var page by remember { mutableStateOf(0) }
    val pages = listOf(R.string.fd_tour_1 to R.string.fd_tour_1_t, R.string.fd_tour_2 to R.string.fd_tour_2_t, R.string.fd_tour_3 to R.string.fd_tour_3_t)
    DialogFrame(onCancel = onClose, title = if (page == 0) stringResource(R.string.stock_fdroid) else stringResource(pages[page - 1].second)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (page == 0) {
                FdWelcomeTiles()
                PageNote(stringResource(R.string.fd_welcome_text))
                MetroButton(stringResource(R.string.fd_start), Modifier.fillMaxWidth().testTag("fd:tour:start"), ButtonRole.Primary) { page = 1 }
            } else {
                FdTourArt(page - 1)
                PageNote(stringResource(pages[page - 1].first))
                FdSteps(pages.size, page - 1, side = 10.dp)
                if (page < pages.size) MetroButton(stringResource(R.string.fd_tour_next), Modifier.fillMaxWidth().testTag("fd:tour:next"), ButtonRole.Primary) { page++ }
                else MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth().testTag("fd:tour:done"), ButtonRole.Primary) { onClose() }
                if (page < pages.size) MetroButton(stringResource(R.string.fd_tour_skip), Modifier.fillMaxWidth().testTag("fd:tour:skip")) { onClose() }
            }
        }
    }
}

/** Four tiles that come in one after the other from the corners and settle into a square; still when the animations are off (FG81). */
@Composable
private fun FdWelcomeTiles() {
    val reduce = LocalReduceMotion.current
    val colors = remember { listOf(com.metrowin.launcher.maps.MapsStyle.Cobalt, com.metrowin.launcher.maps.MapsStyle.Teal, com.metrowin.launcher.maps.MapsStyle.Orange, com.metrowin.launcher.maps.MapsStyle.Lime) }
    val marks = listOf("↓", "⌕", "✓", "★")
    val t = remember { List(4) { androidx.compose.animation.core.Animatable(if (reduce) 1f else 0f) } }
    androidx.compose.runtime.LaunchedEffect(Unit) { t.forEachIndexed { i, a -> if (a.value < 1f) { kotlinx.coroutines.delay(i * 140L); a.animateTo(1f, metroTween(320)) } } }
    Column(Modifier.fillMaxWidth().testTag("fd:welcome"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(2) { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(2) { c ->
                    val i = r * 2 + c
                    val fill = androidx.compose.ui.graphics.Color(colors[i])
                    Box(
                        Modifier.size(72.dp).graphicsLayer { val v = t[i].value; alpha = v; scaleX = 0.4f + 0.6f * v; scaleY = 0.4f + 0.6f * v; translationX = (if (c == 0) -1 else 1) * (1f - v) * 60.dp.toPx(); translationY = (if (r == 0) -1 else 1) * (1f - v) * 60.dp.toPx() }.background(fill),
                        contentAlignment = Alignment.Center,
                    ) { MetroText(marks[i], size = 32.sp, color = FdStyle.ink(fill), maxLines = 1) }
                }
            }
        }
    }
}

/** A flat picture for each page of the tour, drawn with squares and bars: pages side by side, a list with a long touch, a tick in a square (FG80). */
@Composable
private fun FdTourArt(index: Int) {
    val accent = LocalAccent.current
    val ink = LocalMetroColors.current.subtle
    Canvas(Modifier.fillMaxWidth().height(96.dp).testTag("fd:tour:art:$index")) {
        val u = size.height / 96f
        when (index) {
            0 -> listOf(0.4f, 1f, 0.7f).forEachIndexed { i, h ->
                drawRect(if (i == 1) accent else ink.copy(alpha = 0.5f), Offset(size.width / 2 + (i - 1) * 76 * u - 32 * u, (96 - 80 * h) * u / 2 + 8 * u), Size(64 * u, 80 * h * u))
            }
            1 -> repeat(3) { i ->
                val y = 8 * u + i * 30 * u
                drawRect(if (i == 1) accent else ink.copy(alpha = 0.5f), Offset(size.width / 2 - 96 * u, y), Size(24 * u, 24 * u))
                drawRect(ink.copy(alpha = 0.6f), Offset(size.width / 2 - 64 * u, y + 2 * u), Size(120 * u, 8 * u))
                drawRect(ink.copy(alpha = 0.3f), Offset(size.width / 2 - 64 * u, y + 14 * u), Size(80 * u, 6 * u))
            }
            else -> {
                drawRect(accent, Offset(size.width / 2 - 36 * u, 10 * u), Size(72 * u, 76 * u), style = Stroke(4 * u))
                val tick = Path().apply { moveTo(size.width / 2 - 20 * u, 50 * u); lineTo(size.width / 2 - 4 * u, 66 * u); lineTo(size.width / 2 + 22 * u, 30 * u) }
                drawPath(tick, accent, style = Stroke(6 * u))
            }
        }
    }
}

/** The repositories: which are on, in what order they win, the key of each, the way to add one of your own (F12 to F16). Each has a square with its state: green when it works, red when the last fetch failed, grey when it is off (FG76). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FdReposPage(repos: List<FdRepo>, onToggle: (FdRepo) -> Unit, onMove: (FdRepo, Boolean) -> Unit, onRemove: (FdRepo) -> Unit, onAdd: () -> Unit, onAddFolder: () -> Unit = {}) {
    LazyColumn(Modifier.fillMaxWidth()) {
        item { PageNote(stringResource(R.string.fd_repo_note), Modifier.padding(bottom = 6.dp)) }
        items(repos, key = { it.id }) { r ->
            val fill = when { !r.enabled -> FdStyle.muted; r.error.isNotEmpty() -> FdColors.warn; else -> FdColors.fresh }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(48.dp).background(fill), contentAlignment = Alignment.Center) { MetroText(r.name.firstOrNull { it.isLetterOrDigit() }?.uppercase().orEmpty(), size = 24.sp, color = FdStyle.ink(fill), maxLines = 1) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FdSwitch(r.name, r.enabled, { onToggle(r) })
                    MetroText(
                        stringResource(when { !r.enabled -> R.string.fd_repo_off; r.error.isNotEmpty() -> R.string.fd_repo_bad; else -> R.string.fd_repo_ok }) + if (r.fetched > 0) " · " + stringResource(R.string.fd_repo_when, agoText(r.fetched, System.currentTimeMillis())) else "",
                        size = 14.sp, weight = FontWeight.Normal, color = fill.readable(), maxLines = Int.MAX_VALUE,
                    )
                    PageNote(r.url)
                    PageNote(pluralStringResource(R.plurals.fd_repo_apps, r.apps, r.apps) + " · " + stringResource(R.string.fd_repo_key, if (r.fingerprint.isEmpty()) "–" else r.fingerprint.take(16).uppercase() + "…"))
                    if (r.error.isNotEmpty()) PageNote(stringResource(errorRes(parseError(r.error).first)))
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FdChip(stringResource(R.string.fd_repo_up), false, "fd:repo:up:${r.id}") { onMove(r, true) }
                        FdChip(stringResource(R.string.fd_repo_down), false, "fd:repo:down:${r.id}") { onMove(r, false) }
                        if (!r.builtin) FdChip(stringResource(R.string.fd_repo_remove), false, "fd:repo:rm:${r.id}") { onRemove(r) }
                    }
                }
            }
        }
        item { MetroButton(stringResource(R.string.fd_repo_add), Modifier.fillMaxWidth().padding(top = 8.dp).testTag("fd:repo:add")) { onAdd() } }
        item { MetroButton(stringResource(R.string.fd_folder_add), Modifier.fillMaxWidth().padding(top = 8.dp).testTag("fd:repo:folder")) { onAddFolder() } }
    }
}

/** A repository in a folder of the phone (FD15): the key that signed its index is shown, and the folder is added only when the user says it is the one they know. */
@Composable
fun FdFolderSheet(name: String, fingerprint: String, onAdd: () -> Unit, onClose: () -> Unit) {
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_folder_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroText(name, size = 20.sp, maxLines = 2)
            MetroText("⚠ " + stringResource(R.string.fd_folder_warn), size = 14.sp, weight = FontWeight.Normal, color = FdColors.warn, maxLines = Int.MAX_VALUE)
            MetroText(stringResource(R.string.fd_key_shown), size = 14.sp, color = LocalAccent.current, maxLines = 1)
            PageNote(fingerprint.uppercase().chunked(8).joinToString(" "), Modifier.testTag("fd:folder:key"))
            MetroButton(stringResource(R.string.fd_folder_trust), Modifier.fillMaxWidth().testTag("fd:folder:ok"), ButtonRole.Primary) { onAdd(); onClose() }
            MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

/**
 * A repository of your own, in three steps with a square for each (FG77): its name and address (HTTPS), the fingerprint of its key if you have it, and a last look
 * before it is added; without a fingerprint, the key of the first fetch is kept (F13). A QR code of a repository fills the address and the fingerprint at once, with the
 * camera view the wallet has (FG78).
 */
@Composable
fun FdAddRepoSheet(onAdd: (String, String, String) -> String?, onClose: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://") }
    var key by remember { mutableStateOf("") }
    var step by remember { mutableStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val steps = listOf(R.string.fd_add_step1, R.string.fd_add_step2, R.string.fd_add_step3)
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_repo_add)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                FdSteps(steps.size, step)
                MetroText(stringResource(steps[step]), size = 16.sp, maxLines = Int.MAX_VALUE, modifier = Modifier.weight(1f))
            }
            when (step) {
                0 -> {
                    PageNote(stringResource(R.string.fd_repo_warn))
                    MetroTextField(name, { name = it.take(40) }, stringResource(R.string.fd_repo_name), Modifier.testTag("fd:repo:name"))
                    MetroTextField(url, { url = it.take(200) }, stringResource(R.string.fd_repo_url), Modifier.testTag("fd:repo:url"), keyboardType = KeyboardType.Uri)
                    MetroButton(stringResource(R.string.fd_repo_scan), Modifier.fillMaxWidth().testTag("fd:repo:scan")) { scanning = true }
                }
                1 -> {
                    MetroTextField(key, { key = it.take(80) }, stringResource(R.string.fd_repo_fingerprint), Modifier.testTag("fd:repo:key"))
                }
                else -> {
                    MetroText(name, size = 20.sp, maxLines = Int.MAX_VALUE)
                    PageNote(url)
                    PageNote(stringResource(R.string.fd_repo_key, key.ifBlank { "–" }))
                }
            }
            problem?.let { PageNote(it) }
            if (step < 2) MetroButton(stringResource(R.string.fd_tour_next), Modifier.fillMaxWidth().testTag("fd:repo:next"), ButtonRole.Primary) {
                // The address is looked at before the next step, the fingerprint before the last (F13).
                problem = repoProblem(name, url, if (step == 1) key else "")?.let { context.getString(it) }
                if (problem == null) step++
            } else MetroButton(stringResource(R.string.fd_repo_add), Modifier.fillMaxWidth().testTag("fd:repo:ok"), ButtonRole.Primary) {
                problem = onAdd(name, url, key)
                if (problem == null) onClose()
            }
            if (step > 0) MetroButton(stringResource(R.string.fd_add_back), Modifier.fillMaxWidth().testTag("fd:repo:back")) { step--; problem = null }
        }
    }
    if (scanning) com.metrowin.launcher.wallet.CodeScanDialog(
        onUse = { text, _ ->
            scanning = false
            val found = FdG2.parseRepoQr(text)
            if (found == null) problem = context.getString(R.string.fd_repo_qr_bad)
            else {
                url = found.first; key = found.second
                if (name.isBlank()) name = FdG2Text.host(found.first).take(40)
                problem = null
                step = 2
            }
        },
        onCancel = { scanning = false }, motion = !LocalReduceMotion.current,
    )
}

/** What is checked before a repository of your own is added: HTTPS, a name, a fingerprint that is 64 hex digits or nothing. Null when it is fine. */
fun repoProblem(name: String, url: String, key: String): Int? = when {
    name.isBlank() -> R.string.fd_repo_bad_name
    !Regex("https://[A-Za-z0-9.-]+(:\\d+)?(/[A-Za-z0-9._~/-]*)?").matches(url.trim()) -> R.string.fd_repo_bad_url
    key.isNotBlank() && !Regex("[0-9A-Fa-f]{64}").matches(key.replace(":", "").replace(" ", "")) -> R.string.fd_repo_bad_key
    else -> null
}
