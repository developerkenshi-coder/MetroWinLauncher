package com.metrowin.launcher.ui.tablet

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.AppShortcut
import com.metrowin.launcher.data.TabletApps
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.notifications.NotificationEntry
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppSquare
import com.metrowin.launcher.ui.components.MenuItem
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.topBarsPadding
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The apps under the name Android gives their category, the ones with none last; names in order. Pure but for [name]. */
fun byCategory(apps: List<AppItem>, other: String, name: (AppItem) -> String?): List<Pair<String, List<AppItem>>> =
    apps.groupBy { name(it) ?: other }.toList().sortedWith(compareBy<Pair<String, List<AppItem>>> { it.first == other }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.first })

private fun categoryName(context: Context, item: AppItem): String? {
    if (Build.VERSION.SDK_INT < 26) return null
    val pkg = item.packageName?.takeIf { it != context.packageName } ?: return null
    return runCatching {
        ApplicationInfo.getCategoryTitle(context, context.packageManager.getApplicationInfo(pkg, 0).category)?.toString()
    }.getOrNull()
}

/** What the app takes on the phone: all of it with the usage access, else the installed package alone. Blocking. */
private fun sizeOf(context: Context, packageName: String): Long? {
    if (Build.VERSION.SDK_INT >= 26) {
        runCatching {
            val stats = context.getSystemService(StorageStatsManager::class.java).queryStatsForPackage(StorageManager.UUID_DEFAULT, packageName, Process.myUserHandle())
            return stats.appBytes + stats.dataBytes
        }
    }
    return runCatching {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        (listOf(info.sourceDir) + info.splitSourceDirs.orEmpty()).sumOf { java.io.File(it).length() }
    }.getOrNull()
}

/** One column for each category, scrolling sideways. */
@Composable
fun CategoryColumns(apps: List<AppItem>, onOpen: (AppItem) -> Unit, onLongPress: (AppItem) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val other = stringResource(R.string.tablet_category_other)
    val groups by produceState(emptyList<Pair<String, List<AppItem>>>(), apps, other) {
        value = withContext(Dispatchers.IO) { byCategory(apps, other) { categoryName(context, it) } }
    }
    Row(modifier.fillMaxSize().topBarsPadding().navigationBarsPadding().horizontalScroll(rememberScrollState()).testTag("apps:categories")) {
        groups.forEach { (title, list) ->
            Column(Modifier.width(TabletApps.COLUMN_DP.dp).fillMaxHeight().padding(horizontal = 8.dp)) {
                MetroText(title, size = 22.sp, color = LocalAccent.current, modifier = Modifier.padding(vertical = 8.dp))
                LazyColumn {
                    items(list, key = { it.id }) { item -> AppLine(item, { onOpen(item) }, { onLongPress(item) }) }
                }
            }
        }
    }
}

@Composable
private fun AppLine(item: AppItem, onOpen: () -> Unit, onLongPress: (() -> Unit)? = null, tag: String = "cat") {
    Row(
        Modifier.fillMaxWidth().testTag("$tag:${item.id}").metroPress(onClick = onOpen, onLongClick = onLongPress).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppSquare(item, 40.dp)
        Spacer(Modifier.width(10.dp))
        MetroText(item.label, size = 17.sp)
    }
}

/** What the card of an app shows and does. */
class AppCard(
    val item: AppItem,
    val shortcuts: List<AppShortcut>,
    val notifications: List<NotificationEntry>,
    val actions: List<Pair<String, () -> Unit>>,
    val onShortcut: (AppShortcut) -> Unit,
    val onNotification: (NotificationEntry) -> Unit,
    val onClose: () -> Unit,
)

/**
 * The column beside the app list of a tablet: the apps used last and most, or the card of the app asked for. On top, the switch between
 * the list by letter and the columns by category.
 */
@Composable
fun AppsSide(
    recent: List<AppItem>,
    frequent: List<AppItem>,
    card: AppCard?,
    categories: Boolean,
    onCategories: (Boolean) -> Unit,
    onOpen: (AppItem) -> Unit,
    onDetails: (AppItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    Column(
        modifier.width(TabletApps.SIDE_DP.dp).fillMaxHeight().background(colors.background).topBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).testTag("apps:side"),
    ) {
        MetroText(
            stringResource(if (categories) R.string.tablet_by_letter else R.string.tablet_by_category), size = 16.sp, color = accent,
            modifier = Modifier.testTag("apps:sort").metroPress(onClick = { onCategories(!categories) }).padding(vertical = 10.dp),
        )
        if (card == null) {
            if (recent.isNotEmpty()) MetroText(stringResource(R.string.list_recent), size = 20.sp, color = colors.subtle)
            recent.forEach { AppLine(it, { onOpen(it) }, { onDetails(it) }, "side:recent") }
            val more = frequent.filter { it !in recent }
            if (more.isNotEmpty()) MetroText(stringResource(R.string.list_frequent), size = 20.sp, color = colors.subtle, modifier = Modifier.padding(top = 10.dp))
            more.forEach { AppLine(it, { onOpen(it) }, { onDetails(it) }, "side:frequent") }
            return@Column
        }
        Box(Modifier.padding(vertical = 8.dp)) { AppSquare(card.item, 72.dp) }
        MetroText(card.item.label, size = 24.sp, maxLines = 2)
        val pkg = card.item.packageName?.takeIf { it != context.packageName }
        val size by produceState<String?>(null, pkg) {
            value = pkg?.let { p -> withContext(Dispatchers.IO) { sizeOf(context, p) }?.let { Formatter.formatShortFileSize(context, it) } }
        }
        size?.let { MetroText(stringResource(R.string.tablet_card_size, it), size = 14.sp, color = colors.subtle) }
        card.actions.forEach { (name, action) -> MenuItem(name, action) }
        card.shortcuts.forEach { shortcut -> MenuItem(shortcut.label, { card.onShortcut(shortcut) }, color = accent) }
        val shown = remember(card.notifications) { card.notifications.filterNot { it.summary }.sortedByDescending { it.postTime } }
        shown.forEach { entry ->
            Column(Modifier.fillMaxWidth().metroPress(onClick = { card.onNotification(entry) }).padding(vertical = 6.dp)) {
                MetroText(entry.title.ifBlank { entry.text }, size = 15.sp)
                MetroText(entry.text, size = 13.sp, color = colors.subtle, maxLines = 2)
            }
        }
        MenuItem(stringResource(R.string.tablet_float_close), card.onClose, Modifier.testTag("apps:card:close"))
    }
}
