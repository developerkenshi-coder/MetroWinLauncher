package com.metrowin.launcher.recents

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.AppSearch
import com.metrowin.launcher.data.MetroCatalog
import com.metrowin.launcher.data.MiniApps
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.settings.ActionSetting
import com.metrowin.launcher.ui.settings.SettingHeading
import com.metrowin.launcher.ui.settings.SettingHint
import com.metrowin.launcher.ui.settings.SettingsPage
import com.metrowin.launcher.ui.settings.ToggleSetting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SHOWN = 30

/** [block]'s answer, asked again when [tick] changes (a choice was written). */
@Composable
private inline fun <T> remembered(tick: Int, crossinline block: () -> T): T = remember(tick) { block() }

/** The apps of the phone that have a launcher icon (label and package), without this one. Blocking. */
private fun launchable(context: Context): List<Pair<String, String>> {
    val pm = context.packageManager
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
        .map { it.loadLabel(pm).toString() to it.activityInfo.packageName }.filter { it.second != context.packageName }.distinctBy { it.second }.sortedBy { it.first.lowercase() }
}

/**
 * The choices of the recent apps, on a page of their own (the same file as the lock and the question on leaving, see [RecentsOptions]): how far back
 * and how many cards, what a card says, the order, the pictures of the mini apps, the closing of idle apps, the apps left out, and what the
 * launcher saw of the overview of Android. What touches privacy, battery or other apps is off until it is turned on here.
 */
@Composable
internal fun RecentsOptionsPage() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val hours = remembered(tick) { RecentsOptions.windowHours(context) }
    val count = remembered(tick) { RecentsOptions.maxCards(context) }
    val miniThumbs = remembered(tick) { RecentsOptions.miniThumbs(context) }
    val auto = remembered(tick) { RecentsOptions.autoClose(context) }
    val idle = remembered(tick) { RecentsOptions.autoCloseHours(context) }
    val noMini = remembered(tick) { RecentsOptions.miniNoThumb(context) }
    val left = remembered(tick) { RecentsOptions.excluded(context) }
    val noPicture = remembered(tick) { RecentsOptions.noThumb(context) }
    val copied = stringResource(R.string.rcb_diag_copied)
    MetroText(stringResource(R.string.rcb_opt_title), size = 44.sp, modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp))
    SettingsPage {
        ActionSetting(stringResource(R.string.rcb_opt_window, hours), { RecentsOptions.setWindowHours(context, RecentsLogic.next(RecentsOptions.WINDOWS, hours)); tick++ }, tag = "recents:opt:window")
        ActionSetting(stringResource(R.string.rcb_opt_cards, count), { RecentsOptions.setMaxCards(context, RecentsLogic.next(RecentsOptions.COUNTS, count)); tick++ }, tag = "recents:opt:cards")
        ToggleSetting(stringResource(R.string.rcb_t_sort), remembered(tick) { RecentsOptions.sortByUse(context) }, { RecentsOptions.setSortByUse(context, it); tick++ }, hint = stringResource(R.string.rcb_t_sort_h), tag = "recents:opt:sort")
        ToggleSetting(stringResource(R.string.rcb_t_age), remembered(tick) { RecentsOptions.showAge(context) }, { RecentsOptions.setShowAge(context, it); tick++ }, hint = stringResource(R.string.rcb_t_age_h), tag = "recents:opt:age")
        ToggleSetting(stringResource(R.string.rcb_t_today), remembered(tick) { RecentsOptions.showToday(context) }, { RecentsOptions.setShowToday(context, it); tick++ }, hint = stringResource(R.string.rcb_t_today_h), tag = "recents:opt:today")
        ToggleSetting(stringResource(R.string.rcb_t_memory), remembered(tick) { RecentsOptions.showMemory(context) }, { RecentsOptions.setShowMemory(context, it); tick++ }, hint = stringResource(R.string.rcb_t_memory_h), tag = "recents:opt:memory")
        ToggleSetting(stringResource(R.string.rcb_t_bg), remembered(tick) { RecentsOptions.showBackground(context) }, { RecentsOptions.setShowBackground(context, it); tick++ }, hint = stringResource(R.string.rcb_t_bg_h), tag = "recents:opt:background")
        ToggleSetting(stringResource(R.string.rcb_t_minithumb), miniThumbs, { RecentsOptions.setMiniThumbs(context, it); tick++ }, hint = stringResource(R.string.rcb_t_minithumb_h), tag = "recents:opt:minithumb")
        if (miniThumbs) {
            MiniApps.activities.keys.mapNotNull { id -> MetroCatalog.apps.firstOrNull { it.id == id } }.forEach { stock ->
                ToggleSetting(stringResource(R.string.rcb_mini_nopic, stringResource(stock.label)), stock.id in noMini, { on -> RecentsOptions.setMiniNoThumb(context, stock.id, on); if (on) MiniThumbs.drop(stock.id); tick++ }, tag = "recents:opt:nopic:${stock.id}")
            }
        }
        ToggleSetting(
            stringResource(R.string.rcb_t_auto), auto, { RecentsOptions.setAutoClose(context, it); RecentsIdle.schedule(context); tick++ },
            hint = stringResource(R.string.rcb_t_auto_h), tag = "recents:opt:auto",
        )
        if (auto) ActionSetting(stringResource(R.string.rcb_opt_idle, idle), { RecentsOptions.setAutoCloseHours(context, RecentsLogic.next(RecentsOptions.IDLE_HOURS, idle)); tick++ }, tag = "recents:opt:idle")
        AppSet(stringResource(R.string.rcb_left_out, left.size), stringResource(R.string.rcb_left_out_h), left, "recents:opt:left") { pkg, on -> RecentsOptions.setExcluded(context, pkg, on); tick++ }
        AppSet(stringResource(R.string.rcb_nopic_apps, noPicture.size), stringResource(R.string.rcb_nopic_h), noPicture, "recents:opt:nopicapps") { pkg, on -> RecentsOptions.setNoThumb(context, pkg, on); tick++ }
        SettingHeading(stringResource(R.string.rcb_diag_title))
        val last = RecentsOptions.lastWindow
        SettingHint(stringResource(R.string.rcb_diag_last, last.ifEmpty { stringResource(R.string.rcb_diag_none) }), Modifier.testTag("recents:opt:last"))
        ActionSetting(stringResource(R.string.rcb_diag_copy), {
            if (last.isNotEmpty()) {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("window", last))
                MetroToast.show(context, copied)
            }
        }, enabled = last.isNotEmpty(), tag = "recents:opt:copy")
        var names by remember { mutableStateOf(RecentsOptions.extraNames(context).joinToString("\n")) }
        Column {
            MetroText(stringResource(R.string.rcb_diag_names), size = 16.sp)
            MetroTextField(names, { names = it; RecentsOptions.setExtraNames(context, it) }, stringResource(R.string.rcb_diag_names), Modifier.fillMaxWidth().testTag("recents:opt:names"), singleLine = false)
            SettingHint(stringResource(R.string.rcb_diag_hint), Modifier.padding(top = 6.dp))
        }
        SettingHint(stringResource(R.string.rcb_tip_keys))
    }
}

/** A list of apps the user chooses, closed until it is touched; a search finds any app, the ones already chosen are always on top. */
@Composable
private fun AppSet(title: String, hint: String, chosen: Set<String>, tag: String, onToggle: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    ActionSetting(title, { open = !open }, hint = hint, tag = "$tag:header")
    if (!open) return
    val apps by produceState(emptyList<Pair<String, String>>()) { value = withContext(Dispatchers.IO) { launchable(context) } }
    MetroTextField(query, { query = it }, stringResource(R.string.search_apps), Modifier.testTag("$tag:query"))
    val items = remember(apps, query) { apps.map { (label, pkg) -> AppItem(id = pkg, label = label, launch = Launch.Link(""), packageName = pkg) } }
    val shown = remember(items, query, chosen) { (items.filter { it.packageName in chosen } + AppSearch.filter(items, query).filter { it.packageName !in chosen }).take(SHOWN) }
    shown.forEach { app ->
        val pkg = app.packageName ?: return@forEach
        ToggleSetting(app.label, pkg in chosen, { onToggle(pkg, it) }, tag = "$tag:$pkg")
    }
}
