package com.metrowin.launcher.fdroid

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The app that stands for the day: one of [apps], the same all day long, another tomorrow (FG39). Null when there are none. */
fun ofTheDay(apps: List<FdApp>, now: Long): FdApp? = apps.filter { it.icon.isNotEmpty() && it.anti.isEmpty() && it.compat.isEmpty() }.let { c -> if (c.isEmpty()) null else c[((now / 86_400_000L) % c.size).toInt()] }

/** For each category the three apps that come first in [apps], to show as tiny icons in its tile (FG38). The key "" is the whole catalog. */
fun newestByCategory(apps: List<FdApp>): Map<String, List<FdApp>> {
    val out = HashMap<String, ArrayList<FdApp>>()
    for (a in apps) {
        val all = out.getOrPut("") { ArrayList(3) }
        if (all.size < 3) all += a
        for (c in a.categories) { val l = out.getOrPut(c) { ArrayList(3) }; if (l.size < 3) l += a }
    }
    return out
}

/** The reason of each suggestion: the installed app it is like (FG42). */
fun reasonsFor(shown: List<FdApp>, all: List<FdApp>, installed: Map<String, Long>): Map<String, String> {
    val mine = all.filter { it.id in installed }
    return shown.mapNotNull { a -> FdStyle.likeness(a, mine)?.let { a.id to it.name } }.toMap()
}

/** The app of the day, big, on the colour of its icon (FG39): there is no picture behind it, because a picture would be one more request. */
@Composable
fun FdAppOfTheDay(app: FdApp, onApp: (FdApp) -> Unit) {
    val context = LocalContext.current
    val tone by produceState(FdImages.toneOf(context, app.iconUrl), app.iconUrl) {
        if (value == null && app.icon.isNotEmpty() && FdImages.icons) value = withContext(Dispatchers.IO) { runCatching { FdImages.load(context, app.iconUrl, 288)?.let { FdImages.tone(context, app.iconUrl, it) } }.getOrNull() }
    }
    val fill = FdStyle.tint(tone, app.id)
    val ink = FdStyle.ink(fill)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).background(fill).metroPress(onClick = { onApp(app) }).padding(12.dp).testTag("fd:today"),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        FdIcon(app, 72)
        Column(Modifier.weight(1f)) {
            MetroText(stringResource(R.string.fd_today), size = 12.sp, weight = FontWeight.Normal, color = ink.copy(alpha = 0.85f), maxLines = 1)
            MetroText(app.name, size = 24.sp, color = ink, maxLines = 2)
            if (app.summary.isNotBlank()) MetroText(app.summary, size = 14.sp, weight = FontWeight.Normal, color = ink, maxLines = 2)
        }
    }
}

/** A row of big icons that slides to the side, under a title (FG40). */
@Composable
fun FdCarousel(title: String, apps: List<FdApp>, tag: String, onApp: (FdApp) -> Unit) {
    if (apps.isEmpty()) return
    MetroText(title, size = 15.sp, color = accentText(), maxLines = 1, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
    LazyRow(Modifier.fillMaxWidth().testTag(tag), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        rowItems(apps, key = { it.id }) { a ->
            Column(Modifier.width(76.dp).semantics(mergeDescendants = true) { contentDescription = a.name }.metroPress(onClick = { onApp(a) }), horizontalAlignment = Alignment.CenterHorizontally) {
                FdIcon(a, 72)
                MetroText(a.name, size = 12.sp, weight = FontWeight.Normal, maxLines = 2, textAlign = TextAlign.Center, minScale = 0.7f)
            }
        }
    }
}

/** The categories as big tiles of colour, two to a row, "all" across both; each with its sign, its name, how many apps, and the three newest as tiny icons (FG35 to FG38). */
@Composable
fun FdCategoryTiles(counts: List<Pair<String, Int>>, total: Int, newest: Map<String, List<FdApp>>, ui: FdUi, onCategory: (String) -> Unit) {
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxWidth().testTag("fd:cats"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item(key = "all", span = { GridItemSpan(maxLineSpan) }) { CategoryTile("", stringResource(R.string.fd_cat_all), total, newest[""].orEmpty(), FdStyle.categoryColor("*"), "■", onCategory) }
        items(counts, key = { it.first }) { (id, n) -> CategoryTile(id, ui.category(id), n, newest[id].orEmpty(), FdStyle.categoryColor(id), FdStyle.categoryGlyph(id), onCategory) }
    }
}

@Composable
private fun CategoryTile(id: String, name: String, count: Int, newest: List<FdApp>, fill: Color, glyph: String, onCategory: (String) -> Unit) {
    val ink = FdStyle.ink(fill)
    Column(
        Modifier.fillMaxWidth().heightIn(min = 104.dp).background(fill).semantics(mergeDescendants = true) { contentDescription = "$name, $count" }.metroPress(onClick = { onCategory(id) }).padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        MetroText(glyph, size = 28.sp, color = ink, maxLines = 1)
        MetroText(name, size = 20.sp, color = ink, maxLines = 2, minScale = 0.6f)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            MetroText(count.toString(), size = 14.sp, weight = FontWeight.Normal, color = ink, maxLines = 1, modifier = Modifier.weight(1f))
            newest.forEach { FdIcon(it, 20) }
        }
    }
}

/** The apps found in a search with, before them, the categories and the developers the words name (FG30): a touch narrows to one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdSearchGroups(words: List<String>, ui: FdUi, results: List<FdApp>, onCategory: (String) -> Unit, onAuthor: (String) -> Unit) {
    val cats = remember(words, ui.categories) { if (words.isEmpty()) emptyList() else ui.categories.filter { (id, name) -> words.any { w -> FdText.fold(name).contains(w) || FdText.fold(id).contains(w) } }.entries.take(6).map { it.key } }
    val authors = remember(words, results) { if (words.isEmpty()) emptyList() else results.asSequence().map { it.author }.filter { a -> a.isNotBlank() && words.any { w -> FdText.fold(a).contains(w) } }.distinct().take(6).toList() }
    if (cats.isNotEmpty()) {
        FdGroupTitle(stringResource(R.string.fd_categories))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { cats.forEachIndexed { i, c -> PageChip(FdStyle.categoryGlyph(c) + " " + ui.category(c), false, "fd:g:cat:$i") { onCategory(c) } } }
    }
    if (authors.isNotEmpty()) {
        FdGroupTitle(stringResource(R.string.fd_g_devs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { authors.forEachIndexed { i, a -> PageChip(a, false, "fd:g:dev:$i") { onAuthor(a) } } }
    }
    if ((cats.isNotEmpty() || authors.isNotEmpty()) && results.isNotEmpty()) FdGroupTitle(stringResource(R.string.fd_g_apps))
}

@Composable
private fun FdGroupTitle(text: String) = MetroText(text, size = 15.sp, color = accentText(), maxLines = 1, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))

/** A page over the whole screen with a big title, what it holds, and at the foot a button that says what will be shown; the back key closes it (FG32). */
@Composable
fun FdFullPage(title: String, button: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    BackHandler(onBack = onClose)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Column(Modifier.fillMaxSize().background(LocalMetroColors.current.background).padding(horizontal = 24.dp).testTag("fd:fullpage")) {
            MetroText(title, size = 32.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.padding(top = 24.dp, bottom = 8.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
            MetroButton(button, Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("fd:fullpage:show"), ButtonRole.Primary) { onClose() }
        }
    }
}
