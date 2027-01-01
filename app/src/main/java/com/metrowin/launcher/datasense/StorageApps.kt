package com.metrowin.launcher.datasense

import com.metrowin.launcher.ui.components.PageDialog
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ShizukuShell
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What is known of an app beside its sizes. */
internal data class AppFacts(val system: Boolean, val lastUsed: Long, val installed: Long, val updated: Long, val enabled: Boolean)

internal enum class AppOrder { Total, Cache, Data, App, Name, LastUsed }

internal enum class AppWho { All, User, System, Unused }

/** The orders and filters of the list of apps. Pure, so it is tested. */
internal object AppListMath {
    fun order(apps: List<AppSize>, by: AppOrder, lastUsed: (String) -> Long): List<AppSize> = when (by) {
        AppOrder.Total -> apps.sortedByDescending { it.total }
        AppOrder.Cache -> apps.sortedByDescending { it.cache }
        AppOrder.Data -> apps.sortedByDescending { it.data }
        AppOrder.App -> apps.sortedByDescending { it.app }
        AppOrder.Name -> apps.sortedBy { it.label.lowercase() }
        // Never used first: the ones that are the most forgotten.
        AppOrder.LastUsed -> apps.sortedBy { lastUsed(it.packageName) }
    }
}

/** Packages that are never disabled from here: without them the phone or this page stops working. */
internal fun untouchable(context: Context, packageName: String): Boolean =
    packageName == context.packageName || packageName == "android" || packageName == "moe.shizuku.privileged.api" ||
        packageName.startsWith("com.android.systemui") || packageName.startsWith("com.android.settings") || packageName.startsWith("com.android.phone") ||
        packageName.startsWith("com.android.providers") || packageName == "com.google.android.gms" || packageName == "com.google.android.packageinstaller" ||
        packageName == "com.android.packageinstaller"

private fun facts(context: Context, reader: UsageReader, apps: List<AppSize>): Map<String, AppFacts> {
    val pm = context.packageManager
    val last = reader.lastUsed(System.currentTimeMillis())
    return apps.associate { a ->
        val info = runCatching { pm.getPackageInfo(a.packageName, 0) }.getOrNull()
        a.packageName to AppFacts(
            reader.isSystem(a.packageName), last[a.packageName] ?: 0L, info?.firstInstallTime ?: 0L, info?.lastUpdateTime ?: 0L,
            info?.applicationInfo?.enabled ?: true,
        )
    }
}

private val DAYS = listOf(30, 90, 180)
private val WEIGHTS = listOf(0, 100, 500, 1000)

@Composable
internal fun StorageApps(reader: UsageReader) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    val apps by produceState<List<AppSize>?>(null, reload) { value = withContext(Dispatchers.IO) { reader.appSizes(limit = Int.MAX_VALUE, active = { isActive }) } }
    val known by produceState<Map<String, AppFacts>>(emptyMap(), apps) { value = withContext(Dispatchers.IO) { facts(context, reader, apps.orEmpty()) } }
    val before = remember(apps) { apps?.takeIf { it.isNotEmpty() }?.let { list -> StorageStore.appsBefore(context, list.associate { it.packageName to it.total }) }.orEmpty() }
    var query by remember { mutableStateOf("") }
    var order by remember { mutableStateOf(AppOrder.Total) }
    var who by remember { mutableStateOf(AppWho.All) }
    var days by remember { mutableIntStateOf(StorageStore.int(context, "st_unused_days", 90)) }
    var weight by remember { mutableIntStateOf(StorageStore.int(context, "st_unused_mb", 500)) }
    var ignored by remember { mutableStateOf(StorageStore.ignoredApps(context)) }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var open by remember { mutableStateOf<AppSize?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val shizuku = remember { ShizukuShell.ready() }

    // Several apps to remove: the screen of Android for one at a time, the next when it is closed.
    var queue by remember { mutableStateOf(emptyList<String>()) }
    val remover = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { _ ->
        queue = queue.drop(1)
        if (queue.isEmpty()) reload++
    }
    LaunchedEffect(queue) {
        queue.firstOrNull()?.let { pkg ->
            runCatching { remover.launch(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)).putExtra(Intent.EXTRA_RETURN_RESULT, true)) }.onFailure { queue = emptyList() }
        }
    }

    /** Runs commands of the shell and says how many went well. */
    fun shell(commands: List<Array<String>>) {
        busy = true
        scope.launch {
            val done = withContext(Dispatchers.IO) {
                commands.count { ShizukuShell.run(it, timeoutMs = 120_000L).let { r -> r.ok && !r.output.startsWith("Failure") && !r.output.startsWith("Error") } }
            }
            busy = false
            said = context.getString(R.string.stg_shell_done, done, commands.size)
            chosen = emptySet()
            reload++
        }
    }

    val all = apps
    if (all == null) { Skeleton(rows = 8); return }
    val list = remember(all, known, query, order, who, days, weight, ignored) {
        val now = System.currentTimeMillis()
        val filtered = all.filter { a ->
            val f = known[a.packageName]
            (query.isBlank() || a.label.contains(query, true) || a.packageName.contains(query, true)) && when (who) {
                AppWho.All -> true
                AppWho.User -> f?.system == false
                AppWho.System -> f?.system == true
                AppWho.Unused -> f != null && !f.system && a.packageName !in ignored && a.total >= weight * StorageEngine.MB &&
                    (f.lastUsed <= 0L || now - f.lastUsed >= days * StorageEngine.DAY)
            }
        }
        AppListMath.order(filtered, order) { known[it]?.lastUsed ?: 0L }
    }
    val biggest = list.maxOfOrNull { it.total }?.coerceAtLeast(1L) ?: 1L
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val options = LocalDsOptions.current
    val palette = rememberPalette()
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("st:apps")) {
            item {
                MetroTextField(query, { query = it }, stringResource(R.string.stg_search_apps), Modifier.fillMaxWidth().testTag("st:apps:search"))
                Chips(AppWho.entries.filter { it != AppWho.Unused || options[Opt.Unused] }, who, { stringResource(when (it) { AppWho.All -> R.string.stg_all; AppWho.User -> R.string.stg_user_apps; AppWho.System -> R.string.stg_system_apps; AppWho.Unused -> R.string.stg_unused_apps }) }, "st:who") { who = it; chosen = emptySet() }
                if (who == AppWho.Unused) {
                    Chips(DAYS, days, { pluralStringResource(R.plurals.stg_not_opened, it, it) }, "st:days") { days = it; StorageStore.setInt(context, "st_unused_days", it) }
                    Chips(WEIGHTS, weight, { if (it == 0) stringResource(R.string.stg_any_size) else "≥ ${bytes(it * StorageEngine.MB)}" }, "st:weight") { weight = it; StorageStore.setInt(context, "st_unused_mb", it) }
                }
                Chips(AppOrder.entries, order, {
                    stringResource(when (it) { AppOrder.Total -> R.string.stg_by_size; AppOrder.Cache -> R.string.stg_by_cache; AppOrder.Data -> R.string.stg_by_data; AppOrder.App -> R.string.stg_by_app; AppOrder.Name -> R.string.stg_by_name; AppOrder.LastUsed -> R.string.stg_by_used })
                }, "st:order") { order = it }
                MetroText(pluralStringResource(R.plurals.stg_apps_count, list.size, list.size, bytes(list.sumOf { it.total })), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle)
                said?.let { PageNote(it) }
                // The biggest apps as rectangles: a touch opens the app.
                if (options[Opt.Chart] && query.isEmpty() && list.size >= 3) {
                    val first = list.take(12)
                    Treemap(first.mapIndexed { i, a -> Triple(a.label, a.total, palette.parts[i % 4]) }, onClick = { open = first[it] })
                }
                if (busy) com.metrowin.launcher.ui.components.MetroProgressBar(Modifier.fillMaxWidth())
                if (shizuku) Link(stringResource(R.string.stg_all_caches), "st:trim", bytes(all.sumOf { it.cache })) {
                    asking = context.getString(R.string.stg_all_caches_ask) to { shell(listOf(arrayOf("pm", "trim-caches", "999999999999"))) }
                }
            }
            items(list, key = { it.packageName }) { a ->
                val f = known[a.packageName]
                val on = a.packageName in chosen
                Row(
                    Modifier.fillMaxWidth().testTag("st:app:${a.packageName}").metroPress(
                        onClick = { if (chosen.isEmpty()) open = a else chosen = if (on) chosen - a.packageName else chosen + a.packageName },
                        onLongClick = { chosen = if (on) chosen - a.packageName else chosen + a.packageName },
                        longClickLabel = stringResource(R.string.stg_select),
                    ).padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (chosen.isNotEmpty()) { Mark(on); Spacer(Modifier.width(10.dp)) }
                    AppIcon(a.packageName, 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row {
                            MetroText(a.label, size = 17.sp, weight = FontWeight.Normal, maxLines = 1, modifier = Modifier.weight(1f))
                            MetroText(bytes(a.total), size = 15.sp, weight = FontWeight.Normal, color = colors.subtle)
                        }
                        Box(Modifier.fillMaxWidth().padding(vertical = 3.dp).height(3.dp).background(colors.surface)) {
                            Box(Modifier.fillMaxWidth(DataPeriods.share(a.total, biggest)).height(3.dp).background(accent))
                        }
                        val grew = before[a.packageName]?.let { a.total - it }?.takeIf { it >= StorageEngine.MB }
                        MetroText(
                            listOfNotNull(
                                stringResource(R.string.ds_app_sizes, bytes(a.app), bytes(a.data), bytes(a.cache)),
                                grew?.let { "+${bytes(it)}" },
                                if (f?.enabled == false) stringResource(R.string.stg_disabled) else null,
                            ).joinToString(" · "),
                            size = 12.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 2,
                        )
                    }
                }
            }
        }
        if (chosen.isNotEmpty()) {
            val names = chosen.toList()
            MetroText(pluralStringResource(R.plurals.stg_apps_count, names.size, names.size, bytes(all.filter { it.packageName in chosen }.sumOf { it.total })), size = 15.sp, weight = FontWeight.Normal)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetroButton(stringResource(R.string.stg_uninstall), Modifier.testTag("st:uninstall")) { queue = names.filter { it != context.packageName }; chosen = emptySet() }
                if (shizuku && Build.VERSION.SDK_INT >= 34) MetroButton(stringResource(R.string.stg_clear_cache)) { shell(names.map { arrayOf("pm", "clear", "--user", "0", "--cache-only", it) }) }
                MetroButton(stringResource(R.string.stg_none)) { chosen = emptySet() }
            }
        }
    }

    open?.let { a ->
        val f = known[a.packageName]
        PageDialog {
            DialogFrame(onCancel = { open = null }) {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(a.packageName, 44.dp)
                        Spacer(Modifier.width(12.dp))
                        MetroText(a.label, size = 22.sp, maxLines = 2)
                    }
                    InfoRow(stringResource(R.string.stg_total), bytes(a.total), small = true)
                    InfoRow(stringResource(R.string.stg_by_app), bytes(a.app), small = true)
                    InfoRow(stringResource(R.string.stg_by_data), bytes(a.data), small = true)
                    InfoRow(stringResource(R.string.stg_by_cache), bytes(a.cache), small = true)
                    before[a.packageName]?.let { InfoRow(stringResource(R.string.stg_growth), (if (a.total >= it) "+" else "−") + bytes(kotlin.math.abs(a.total - it)), small = true) }
                    if (f != null) {
                        if (f.installed > 0) InfoRow(stringResource(R.string.stg_installed), dayOf(f.installed), small = true)
                        if (f.updated > 0) InfoRow(stringResource(R.string.stg_updated), dayOf(f.updated), small = true)
                        InfoRow(stringResource(R.string.stg_by_used), if (f.lastUsed > 0) dayOf(f.lastUsed) else "—", small = true)
                    }
                    Link(stringResource(R.string.stg_open_info), "st:info") { start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.packageName, null))) }
                    // Its own settings, where a music or video app keeps the offline files.
                    val own = remember(a.packageName) {
                        Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(a.packageName).takeIf { context.packageManager.resolveActivity(it, 0) != null }
                    }
                    own?.let { Link(stringResource(R.string.stg_own_settings), "st:own") { start(context, it) } }
                    Link(stringResource(R.string.stg_uninstall), "st:remove") { open = null; queue = listOf(a.packageName) }
                    val gone = a.packageName in ignored
                    Link(stringResource(if (gone) R.string.stg_unignore else R.string.stg_ignore), "st:ignore") {
                        StorageStore.ignoreApp(context, a.packageName, !gone)
                        ignored = StorageStore.ignoredApps(context)
                    }
                    if (shizuku && !untouchable(context, a.packageName)) {
                        if (Build.VERSION.SDK_INT >= 34) Link(stringResource(R.string.stg_clear_cache), "st:cache") { open = null; shell(listOf(arrayOf("pm", "clear", "--user", "0", "--cache-only", a.packageName))) }
                        if (f?.enabled == false) Link(stringResource(R.string.stg_enable), "st:enable") { open = null; shell(listOf(arrayOf("pm", "enable", a.packageName))) }
                        else Link(stringResource(R.string.stg_disable), "st:disable") {
                            asking = context.getString(if (f?.system == true) R.string.stg_disable_system_ask else R.string.stg_disable_ask, a.label) to { open = null; shell(listOf(arrayOf("pm", "disable-user", "--user", "0", a.packageName))) }
                        }
                        if (Build.VERSION.SDK_INT >= 35 && f?.system == false) Link(stringResource(R.string.stg_archive), "st:archive") {
                            asking = context.getString(R.string.stg_archive_ask, a.label) to { open = null; shell(listOf(arrayOf("pm", "archive", a.packageName))) }
                        }
                    } else if (!shizuku) PageNote(stringResource(R.string.stg_needs_shizuku))
                }
                MetroButton(stringResource(R.string.dsx_close), Modifier.fillMaxWidth()) { open = null }
            }
        }
    }
    asking?.let { (text, act) -> ConfirmDialog(text, stringResource(R.string.stg_ok), { asking = null; act() }, { asking = null }) }
}

private fun start(context: Context, intent: Intent) {
    runCatching { context.startActivity(if (context is Activity) intent else intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
