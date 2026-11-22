package com.metrowin.launcher.fdroid

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.data.DeviceAuth
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything the mini app keeps, thrown away (F312). */
object FdData {
    fun wipe(context: Context) {
        FdTransfers.clearKept(context)
        FdImages.clear(context)
        java.io.File(context.cacheDir, "fdroid").deleteRecursively()
        val db = FdDb.of(context)
        db.repos().filter { !it.builtin }.forEach { db.removeRepo(it.id) }
        db.clear()
        db.repos().forEach { db.setEnabled(it.id, it.id == 1L) }
        FdStore(context).wipe()
        runCatching { ShortcutManagerCompat.removeAllDynamicShortcuts(context) }
        FdAuto.schedule(context)
        FdBackground.schedule(context)
    }
}

/** Opens the mini app only after the owner proved who they are, when the switch is on and the phone has a lock (F314). It locks again when the app is left. */
@Composable
fun FdLockGate(store: FdStore, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val keyguard = context.getSystemService(KeyguardManager::class.java)
    val need = store.on(FdOption.Lock) && keyguard?.isDeviceSecure == true
    var open by rememberSaveable { mutableStateOf(!need) }
    val waiting = remember { booleanArrayOf(false) }
    val credential = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { waiting[0] = false; if (it.resultCode == Activity.RESULT_OK) open = true }
    fun ask() {
        val title = context.getString(R.string.fd_lock_title)
        if (DeviceAuth.canPrompt) DeviceAuth.prompt(context, title) { open = true }
        else keyguard?.createConfirmDeviceCredentialIntent(title, null)?.let { waiting[0] = true; credential.launch(it) }
    }
    LaunchedEffect(need) { if (!need) open = true else if (!open) ask() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (need && !waiting[0]) open = false }
    if (open) { content(); return }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.Start) {
        MetroText(stringResource(R.string.stock_fdroid).lowercase(), size = 62.sp)
        PageNote(stringResource(R.string.fd_lock_note))
        MetroButton(stringResource(R.string.fd_lock_open), Modifier.fillMaxWidth().padding(top = 12.dp).testTag("fd:lock:open"), ButtonRole.Primary) { ask() }
    }
}

/** The address a link of a description really goes to, shown before the browser opens (F308, F309). */
@Composable
fun FdLinkSheet(url: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val clean = FdGuard.cleanUrl(url)
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_link_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(R.string.fd_link_body))
            MetroText(FdGuard.hostOf(clean), size = 22.sp, maxLines = 2, modifier = Modifier.testTag("fd:link:host"))
            MetroText(clean, size = 13.sp, weight = FontWeight.Normal, maxLines = 6)
            if (clean != url) PageNote(stringResource(R.string.fd_link_cleaned))
            MetroButton(stringResource(R.string.fd_link_open), Modifier.fillMaxWidth().testTag("fd:link:open"), ButtonRole.Primary) { openUrl(context, clean); onClose() }
            MetroButton(stringResource(R.string.fd_copy_address), Modifier.fillMaxWidth()) { copyText(context, clean); onClose() }
            MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

/** The browser that links open in: the one of the phone, or one of those installed (F310). */
@Composable
fun FdBrowserSheet(store: FdStore, onClose: () -> Unit) {
    val context = LocalContext.current
    val pm = context.packageManager
    val browsers = remember {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org/")).addCategory(Intent.CATEGORY_BROWSABLE)
        runCatching { pm.queryIntentActivities(probe, android.content.pm.PackageManager.MATCH_ALL) }.getOrDefault(emptyList())
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
    }
    var chosen by remember { mutableStateOf(store.browser) }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_browser_title)) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PageNote(stringResource(R.string.fd_browser_note))
            PageChip(stringResource(R.string.fd_browser_default), chosen.isEmpty(), "fd:browser:default") { chosen = ""; store.browser = "" }
            browsers.forEachIndexed { i, (pkg, label) -> PageChip(label, chosen == pkg, "fd:browser:$i") { chosen = pkg; store.browser = pkg } }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth(), ButtonRole.Primary) { onClose() }
        }
    }
}

/** The question before everything the mini app keeps is thrown away (F312). */
@Composable
fun FdWipeSheet(onDone: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_wipe_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(R.string.fd_wipe_body))
            MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth(), ButtonRole.Primary) { onClose() }
            MetroButton(stringResource(R.string.fd_wipe_go), Modifier.fillMaxWidth().testTag("fd:wipe:go")) { FdData.wipe(context); onDone(); onClose() }
        }
    }
}

/**
 * The installed apps in the orders and checks of F321 to F324 and F353 to F356: by name, by category, by last use, by space, the ones not used for
 * months, the ones with more permissions than their category, the ones with an anti-feature, the ones with another key than the catalog's.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdInstalledList(
    list: List<FdApp>, catalog: List<FdApp>, ui: FdUi, store: FdStore, db: FdDb, mode: Int, onMode: (Int) -> Unit, onApp: (FdApp, List<FdApp>) -> Unit, onVerify: () -> Unit,
) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val names = listOf(R.string.fd_s_name, R.string.fd_i_category, R.string.fd_i_use, R.string.fd_i_space, R.string.fd_i_unused, R.string.fd_i_heavy, R.string.fd_i_anti, R.string.fd_i_key, R.string.fd_i_gone)
    FlowRow(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        names.forEachIndexed { i, n -> PageChip(stringResource(n), mode == i, "fd:inst:mode:$i") { onMode(i) } }
    }
    if (store.installedCount > 0) PageNote(stringResource(R.string.fd_i_count, store.installedCount))
    // The guard as a light, and the room the packages of these apps take, in a flat bar cut by app (FG82, FG74).
    if (mode == 0 && list.isNotEmpty()) {
        FdGuardLight(remember(list) { list.filter { (it.permissions.isNotEmpty() || it.anti.isNotEmpty()) && FdGuard.privacyGrade(it.permissions, it.anti) in "DE" } }) { onApp(it, list) }
        val parts = remember(list) { FdG2.spaceParts(list.map { it.size }) }
        if (parts.isNotEmpty()) {
            FdSpaceBar(parts, Modifier.testTag("fd:spacebar"))
            PageNote(stringResource(R.string.fd_space_used, Formatter.formatShortFileSize(context, list.sumOf { it.size })), Modifier.padding(bottom = 6.dp))
        }
    }
    val usage by produceState<Map<String, Long>?>(null, mode, list.size) { value = if (mode == 2 || mode == 4) withContext(Dispatchers.IO) { FdInstall.usageAll(context) } else null }
    val sizes by produceState<Map<String, Long>>(emptyMap(), mode, list.size) {
        value = if (mode == 3) withContext(Dispatchers.IO) { list.mapNotNull { a -> FdInstall.sizeOf(context, a.id)?.let { a.id to it } }.toMap() } else emptyMap()
    }
    val keys by produceState<List<String>?>(null, mode, list.size, store.on(FdOption.VerifyInstalled)) {
        value = if (mode == 7 && store.on(FdOption.VerifyInstalled)) withContext(Dispatchers.IO) {
            FdGuard.otherKey(list.associate { a -> a.id to FdInstall.signersOf(FdInstall.installed(context, a.id)) }, db.signers(list.map { it.id }))
        } else null
    }
    // The apps from F-Droid that the catalog no longer lists (F492): found off the main thread, only when the page is open.
    val gone by produceState<List<Pair<String, String>>?>(null, mode, list.size) { value = if (mode == 8) withContext(Dispatchers.IO) { FdGone.find(context, db, store) } else null }
    @Composable
    fun usageNote(): Boolean {
        if (usage != null || (mode != 2 && mode != 4)) return false
        PageNote(stringResource(R.string.fd_i_no_usage), Modifier.padding(top = 8.dp))
        MetroButton(stringResource(R.string.fd_i_usage_open), Modifier.fillMaxWidth().testTag("fd:inst:usage")) { runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        return true
    }
    val byName = compareBy<FdApp> { FdText.fold(it.name) }
    val empty = stringResource(R.string.fd_i_none)
    when (mode) {
        0 -> FdList(sectioned(list, FdSort.Name, ::dayText), ui, { onApp(it, list) }, Modifier, rail = true, empty = stringResource(R.string.fd_no_installed), emptyGlyph = "✓")
        1 -> FdList(
            list.sortedWith(byName).groupBy { it.categories.firstOrNull() ?: "" }.toSortedMap(compareBy { if (it.isEmpty()) "~" else ui.category(it).lowercase() }).flatMap { (c, apps) ->
                listOf<FdItem>(FdItem.Head(if (c.isEmpty()) stringResource(R.string.fd_i_no_category) else ui.category(c))) + apps.map { FdItem.Row(it) }
            },
            ui, { onApp(it, list) }, Modifier, empty = stringResource(R.string.fd_no_installed), emptyGlyph = "✓",
        )
        2, 4 -> if (!usageNote()) {
            val u = usage.orEmpty()
            val heads = listOf(R.string.fd_i_b_week, R.string.fd_i_b_month, R.string.fd_i_b_quarter, R.string.fd_i_b_old).map { stringResource(it) }
            val shown = if (mode == 4) list.filter { FdGuard.useBucket(u[it.id] ?: 0L, now) == 3 } else list
            FdList(
                shown.sortedWith(compareByDescending<FdApp> { u[it.id] ?: 0L }.then(byName)).groupBy { FdGuard.useBucket(u[it.id] ?: 0L, now) }.toSortedMap().flatMap { (g, apps) -> listOf<FdItem>(FdItem.Head(heads[g])) + apps.map { FdItem.Row(it) } },
                ui, { onApp(it, shown) }, Modifier, empty = empty,
            )
        }
        3 -> {
            val heads = listOf(R.string.fd_i_size_big, R.string.fd_i_size_mid, R.string.fd_i_size_small).map { stringResource(it) }
            val known = list.filter { it.id in sizes }
            if (known.isEmpty()) PageNote(stringResource(R.string.fd_i_no_usage), Modifier.padding(top = 8.dp))
            // A bar of the colour of the accent behind each row, as long as its part of the biggest (FG75).
            FdList(
                known.sortedByDescending { sizes[it.id] ?: 0L }.groupBy { FdGuard.sizeBucket(sizes[it.id] ?: 0L) }.toSortedMap().flatMap { (g, apps) -> listOf<FdItem>(FdItem.Head(heads[g])) + apps.map { FdItem.Row(it) } },
                ui.withExtras(bars = FdG2.fractions(sizes)), { onApp(it, known) }, Modifier, empty = empty,
            )
        }
        5 -> { val l = FdGuard.heavy(list, catalog).sortedWith(byName); PageNote(stringResource(R.string.fd_i_heavy_note)); FdList(l.map { FdItem.Row(it) }, ui, { onApp(it, l) }, Modifier, empty = empty) }
        6 -> { val l = FdGuard.withAnti(list).sortedWith(byName); PageNote(stringResource(R.string.fd_i_anti_note)); FdList(l.map { FdItem.Row(it) }, ui, { onApp(it, l) }, Modifier, empty = empty) }
        8 -> {
            PageNote(stringResource(R.string.fd_i_gone_note), Modifier.padding(top = 8.dp))
            val g = gone
            if (g == null) PageNote(stringResource(R.string.fd_updating)) else if (g.isEmpty()) PageNote(stringResource(R.string.fd_diag_gone_none))
            g.orEmpty().forEach { (id, label) ->
                MetroText(label, size = 20.sp, maxLines = 2, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).metroPress(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }).padding(vertical = 10.dp))
            }
            if (!g.isNullOrEmpty()) PageNote(stringResource(R.string.fd_i_gone_open))
        }
        else -> if (!store.on(FdOption.VerifyInstalled)) {
            PageNote(stringResource(R.string.fd_i_key_off), Modifier.padding(top = 8.dp))
            MetroButton(stringResource(R.string.fd_i_key_on), Modifier.fillMaxWidth().testTag("fd:inst:keyon")) { store.set(FdOption.VerifyInstalled, true); onVerify() }
        } else {
            val bad = keys
            PageNote(stringResource(R.string.fd_i_key_note))
            val l = list.filter { bad?.contains(it.id) == true }
            FdList(l.map { FdItem.Row(it) }, ui, { onApp(it, l) }, Modifier, empty = if (bad == null) stringResource(R.string.fd_updating) else empty)
        }
    }
}
