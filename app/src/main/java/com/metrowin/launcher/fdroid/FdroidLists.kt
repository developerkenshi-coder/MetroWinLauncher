package com.metrowin.launcher.fdroid

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableFloatStateOf
import com.metrowin.launcher.ui.components.MetroProgressBar
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.scrollIndicator
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** What the lists need to know besides the apps: the phone's apps, the words in the language of the phone, what is on its way, what to mark. */
class FdUi(
    val installed: Map<String, Long>,
    val categories: Map<String, String>,
    val antiFeatures: Map<String, String>,
    val favorites: Set<String>,
    /** The folded words of the search, to mark them in the rows (F68). */
    val marks: List<String> = emptyList(),
    val now: Long = System.currentTimeMillis(),
    /** Apps that come with the phone (no install from here, F179) and the ones the user ignores (F162). */
    val system: Set<String> = emptySet(),
    val ignored: Set<String> = emptySet(),
    /** How the rows look (F101 to F103): 0 compact, 1 normal, 2 roomy; what each shows; a grid of icons. */
    val density: Int = 1,
    val summary: Boolean = true,
    val version: Boolean = false,
    val size: Boolean = false,
    val grid: Boolean = false,
    /** Rows slide to the side for favourite or ignore (F106). */
    val swipe: Boolean = false,
    /** The first lines of the notes of the new version under each row (F125). */
    val news: Boolean = false,
    val onLong: (FdApp) -> Unit = {},
    val onSwipeRow: (FdApp, Boolean) -> Unit = { _, _ -> },
    /** The list is in the mode that picks apps (to remove several together, F215): a touch marks instead of opening. */
    val selecting: Boolean = false,
    val selected: Set<String> = emptySet(),
    val onToggle: (FdApp) -> Unit = {},
    /** What the action "install" of a row does, for TalkBack (F398). */
    val onInstall: (FdApp) -> Unit = {},
    /** Simple mode: one column, big rows with the name and the state only (F419). The anti-features of an app are told in its row (F451). */
    val simple: Boolean = false,
    val showAnti: Boolean = false,
    /** The columns of the grid, 2 to 4 (FG17), and for each app of "for you" the installed app it is like (FG42). */
    val cols: Int = 3,
    val why: Map<String, String> = emptyMap(),
    /** When the user last left the mini app: an app added after it carries "New" (FG93); 0 before the first visit. */
    val since: Long = 0,
    /** The health of the app (active, slow, abandoned) in its row, for the installed ones (FG73), and the bars of a list by size (FG75). */
    val health: Boolean = false,
    val bars: Map<String, Float> = emptyMap(),
) {
    /** The same, with the notes of the new version under each row (the page of the updates, F125). */
    fun withNews() = FdUi(installed, categories, antiFeatures, favorites, marks, now, system, ignored, density, summary, version, size, grid, swipe, true, onLong, onSwipeRow, selecting, selected, onToggle, onInstall, simple, showAnti, cols, why, since, health, bars)

    /** The same, with the reason of each suggestion (FG42). */
    fun withWhy(reasons: Map<String, String>) = FdUi(installed, categories, antiFeatures, favorites, marks, now, system, ignored, density, summary, version, size, grid, swipe, news, onLong, onSwipeRow, selecting, selected, onToggle, onInstall, simple, showAnti, cols, reasons, since, health, bars)

    /** The same, with the choice of apps on or off. */
    fun picking(on: Boolean, chosen: Set<String>, toggle: (FdApp) -> Unit) = FdUi(installed, categories, antiFeatures, favorites, marks, now, system, ignored, density, summary, version, size, grid, swipe, news, onLong, onSwipeRow, on, chosen, toggle, onInstall, simple, showAnti, cols, why, since, health, bars)

    /** The same, with the health of the apps (FG73) and the bars of the sizes (FG75). */
    fun withExtras(health: Boolean = this.health, bars: Map<String, Float> = this.bars) = FdUi(installed, categories, antiFeatures, favorites, marks, now, system, ignored, density, summary, version, size, grid, swipe, news, onLong, onSwipeRow, selecting, selected, onToggle, onInstall, simple, showAnti, cols, why, since, health, bars)

    fun category(id: String) = categories[id] ?: id
    fun anti(id: String) = antiFeatures[id] ?: id
}

/** A line of a list: a heading (a letter, a day) or an app. */
sealed class FdItem {
    class Head(val text: String) : FdItem()
    class Row(val app: FdApp) : FdItem()
}

/** The apps with a heading before each group: the first letter when ordered by name (F94), the day when by date (F74). */
fun sectioned(list: List<FdApp>, by: FdSort, format: (Long) -> String): List<FdItem> {
    val out = ArrayList<FdItem>(list.size + 30)
    var last = ""
    for (a in list) {
        val head = when (by) {
            FdSort.Name -> a.name.firstOrNull { it.isLetterOrDigit() }?.let { FdText.fold(it.toString()).uppercase().let { c -> if (c[0].isLetter()) c else "#" } } ?: "#"
            FdSort.Added -> format(a.added)
            FdSort.Updated -> format(a.updated)
            else -> ""
        }
        if (head != last) { if (head.isNotEmpty()) out += FdItem.Head(head); last = head }
        out += FdItem.Row(a)
    }
    return out
}

fun dayText(ms: Long): String = if (ms <= 0) "" else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

/** The state of an app on the phone, for the filter of F57. */
fun byState(list: List<FdApp>, state: FdState, installed: Map<String, Long>): List<FdApp> = when (state) {
    FdState.Any -> list
    FdState.NotInstalled -> list.filter { it.id !in installed }
    FdState.Installed -> list.filter { it.id in installed }
    FdState.Updatable -> updatable(list, installed)
}

/** The apps of [apps] with a newer version in the catalog than the one on the phone. */
fun updatable(apps: List<FdApp>, installed: Map<String, Long>): List<FdApp> =
    apps.filter { app -> app.compat.isEmpty() && installed[app.id]?.let { app.versionCode > it } == true }

/** How many whole years ago [ms] was, 0 when less than two (an app not touched for years is shown as such, F76). */
fun yearsSince(ms: Long, now: Long): Int = if (ms <= 0) 0 else ((now - ms) / (365.25 * 86_400_000)).toInt().let { if (it >= 2) it else 0 }

/** Suggestions made on the phone alone (F73): not installed apps in the categories of the installed ones, the most common categories first, the freshest first. */
fun forYou(all: List<FdApp>, installed: Map<String, Long>, limit: Int = 60): List<FdApp> {
    val mine = all.filter { it.id in installed }.flatMap { it.categories }.groupingBy { it }.eachCount()
    if (mine.isEmpty()) return emptyList()
    return all.filter { it.id !in installed && it.compat.isEmpty() && it.anti.isEmpty() && it.categories.any { c -> c in mine } }
        .sortedWith(compareByDescending<FdApp> { a -> a.categories.sumOf { mine[it] ?: 0 } }.thenByDescending { it.updated }).take(limit)
}

// ---- the list ----

/**
 * A list of apps. With [rail] the rows have headings and, when long, a rail of letters to jump by (F93); the rows come in with a short slide
 * the first time they are seen, unless the user asked for fewer animations (F96). While [loading] grey rows stand in (F113); far down a
 * button takes back to the top (F129); with [FdUi.grid] the apps are icons in a grid of 2 to 4 columns (F101, FG17). Every other row is a little
 * darker (FG14). The empty list says so with a big sign, [emptyGlyph] (FG22).
 */
@Composable
fun FdList(
    items: List<FdItem>, ui: FdUi, onApp: (FdApp) -> Unit, modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), rail: Boolean = false,
    empty: String? = null, header: @Composable () -> Unit = {}, loading: Boolean = false, emptyGlyph: String = "∅",
) {
    val seen = remember { HashSet<String>() }
    val scope = rememberCoroutineScope()
    val stripe = LocalMetroColors.current.subtle.copy(alpha = 0.07f)
    Box(modifier.fillMaxWidth()) {
        if (ui.grid && !ui.simple && !loading) {
            val apps = remember(items) { items.filterIsInstance<FdItem.Row>().map { it.app } }
            val grid = rememberLazyGridState()
            LazyVerticalGrid(GridCells.Fixed(ui.cols.coerceIn(2, 4)), Modifier.fillMaxWidth().testTag("fd:grid"), grid, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item(key = "header", span = { GridItemSpan(maxLineSpan) }) { Column(Modifier.fillMaxWidth()) { header() } }
                if (apps.isEmpty() && empty != null) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { FdEmpty(emptyGlyph, empty) }
                gridItems(apps, key = { it.id }) { a -> FdCell(a, ui, onApp) }
            }
            if (showTop({ grid.firstVisibleItemIndex }, { grid.layoutInfo.visibleItemsInfo.size }, { grid.isScrollInProgress })) ToTop(Modifier.align(Alignment.BottomEnd)) { scope.launch { grid.animateScrollToItem(0) } }
            return@Box
        }
        LazyColumn(Modifier.fillMaxWidth().scrollIndicator(state), state = state) {
            item(key = "header") { header() }
            if (loading) items(8, key = { "s$it" }) { FdSkeleton() }
            else if (items.isEmpty() && empty != null) item(key = "empty") { FdEmpty(emptyGlyph, empty) }
            if (!loading) itemsIndexed(items, key = { _, it -> if (it is FdItem.Row) "a:" + it.app.id else "h:" + (it as FdItem.Head).text }) { i, item ->
                when (item) {
                    is FdItem.Head -> MetroText(item.text, size = if (item.text.length <= 2) 32.sp else 24.sp, color = accentText(), maxLines = 1, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
                    is FdItem.Row -> {
                        // The first twelve rows of a list come in one after the other, 50 ms apart (FG89); a row that scrolls in later slides in on its own (F96).
                        val order = seen.size
                        val first = seen.add(item.app.id)
                        Box((if (i % 2 == 1) Modifier.background(stripe) else Modifier).cascadeIn(first && order < 12, order)) { FdRow(item.app, ui, first && order >= 12, onApp) }
                    }
                }
            }
        }
        val letters = remember(items) { items.filterIsInstance<FdItem.Head>().map { it.text } }
        if (rail && letters.size > 3 && items.size > 40) LetterRail(letters, state, items, Modifier.align(Alignment.CenterEnd))
        if (state.showTop()) ToTop(Modifier.align(Alignment.BottomEnd)) { scope.launch { state.animateScrollToItem(0) } }
    }
}

/** A big sign and a few words where a list has nothing to show (FG22). */
@Composable
fun FdEmpty(glyph: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 24.dp).testTag("fd:empty"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MetroText(glyph, size = 72.sp, color = LocalMetroColors.current.subtle.copy(alpha = 0.6f), maxLines = 1)
        MetroText(text, size = 15.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, textAlign = TextAlign.Center, maxLines = Int.MAX_VALUE)
    }
}

/** The button that takes a long list back to its top (F129): a square of the accent with an arrow, 48 dp, shown after three screens and gone while the list is flung fast (FG91). */
@Composable
private fun ToTop(modifier: Modifier, onClick: () -> Unit) {
    val topWords = stringResource(R.string.fd_top)
    val accent = LocalAccent.current
    Box(modifier.padding(8.dp).size(48.dp).testTag("fd:top").semantics { contentDescription = topWords }.background(accent).metroPress(onClick = onClick), contentAlignment = Alignment.Center) {
        MetroText("▲", size = 20.sp, color = FdStyle.ink(accent), maxLines = 1)
    }
}

/** A grey row while the list is being read (F113): a lighter band slides across it slowly (FG21); still when the user asked for fewer animations. */
@Composable
private fun FdSkeleton() {
    val shift: State<Float> = if (LocalReduceMotion.current) remember { mutableFloatStateOf(0f) } else rememberInfiniteTransition(label = "skeleton").animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "shift")
    val subtle = LocalMetroColors.current.subtle
    val band = Modifier.drawBehind {
        val w = size.width
        val start = -w + shift.value * 2 * w
        drawRect(Brush.horizontalGradient(listOf(subtle.copy(alpha = 0.2f), subtle.copy(alpha = 0.38f), subtle.copy(alpha = 0.2f)), startX = start, endX = start + w))
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("fd:skeleton"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).then(band))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.width(180.dp).height(16.dp).then(band)); Box(Modifier.width(260.dp).height(12.dp).then(band)) }
    }
}

/** An app as a square tile with a big icon and its name, in the grid; its state is a small sign in the corner (F101, FG16). */
@Composable
fun FdCell(app: FdApp, ui: FdUi, onApp: (FdApp) -> Unit) {
    val job = FdTransfers.jobs[app.id]
    // The state is a word for TalkBack and a sign you can read, as well as a coloured line (F404).
    val state = stateWords(app, ui)
    val sign = when { state.isEmpty() -> ""; ui.installed[app.id]?.let { app.versionCode > it && app.compat.isEmpty() } == true -> "▲"; ui.installed[app.id] != null -> "✓"; else -> "★" }
    val color = stateColor(app, ui)
    Column(
        Modifier.fillMaxWidth().background(LocalMetroColors.current.subtle.copy(alpha = 0.07f)).semantics(mergeDescendants = true) { contentDescription = listOf(app.name, state).filter { it.isNotBlank() }.joinToString(". ") }
            .metroPress(onClick = { onApp(app) }, onLongClick = { ui.onLong(app) }).padding(bottom = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1.1f), contentAlignment = Alignment.Center) {
            FdIcon(app, minOf(maxWidth - 16.dp, 96.dp).value.toInt().coerceAtLeast(40))
            if (color != null) MetroText(sign, size = 12.sp, weight = FontWeight.Normal, color = FdStyle.ink(color), maxLines = 1, modifier = Modifier.align(Alignment.TopEnd).background(color).padding(horizontal = 5.dp, vertical = 1.dp))
        }
        MetroText(app.name, size = 12.sp, weight = FontWeight.Normal, maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 4.dp))
        if (job != null && job.active) MetroProgressBar(Modifier.width(56.dp).padding(top = 2.dp), progress = job.percent / 100f)
    }
}

/**
 * A column of letters at the edge: a touch or a drag on it jumps to the first app of that letter (F93); the letter under the finger is filled with
 * the accent and a big square beside it says which it is (FG19, FG20).
 */
@Composable
private fun LetterRail(letters: List<String>, state: LazyListState, items: List<FdItem>, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    var height by remember { mutableIntStateOf(1) }
    var active by remember { mutableIntStateOf(-1) }
    val where = remember(items) { letters.associateWith { l -> items.indexOfFirst { it is FdItem.Head && it.text == l } + 1 } }
    val accent = LocalAccent.current
    fun jump(y: Float) {
        val i = (y / height * letters.size).toInt().coerceIn(0, letters.lastIndex)
        active = i
        scope.launch { state.scrollToItem(where.getValue(letters[i])) }
    }
    Box(modifier.fillMaxHeight().width(26.dp)) {
        Column(
            Modifier.fillMaxHeight().width(26.dp).onSizeChanged { height = it.height.coerceAtLeast(1) }
                .pointerInput(letters) { detectDragGestures(onDragStart = { jump(it.y) }, onDragEnd = { active = -1 }, onDragCancel = { active = -1 }) { change, _ -> jump(change.position.y) } }
                .pointerInput(letters) { detectTapGestures(onPress = { jump(it.y); tryAwaitRelease(); active = -1 }) },
            verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            letters.forEachIndexed { i, l ->
                MetroText(l, size = 11.sp, color = if (i == active) FdStyle.ink(accent) else accentText(), maxLines = 1, modifier = if (i == active) Modifier.background(accent).padding(horizontal = 3.dp) else Modifier)
            }
        }
        if (active in letters.indices) {
            Box(Modifier.align(Alignment.Center).offset(x = (-76).dp).size(64.dp).background(accent), contentAlignment = Alignment.Center) {
                MetroText(letters[active], size = 42.sp, color = FdStyle.ink(accent), maxLines = 1, minScale = 0.4f)
            }
        }
    }
}

/** The colour of the state of an app on the phone: an update, installed, new in the catalog, ignored (F107); null when it has none. */
@Composable
private fun stateColor(app: FdApp, ui: FdUi): Color? {
    val have = ui.installed[app.id]
    return when {
        have != null && app.versionCode > have && app.compat.isEmpty() -> FdColors.update
        have != null -> LocalAccent.current
        app.added > 0 && ui.now - app.added < 30 * 86_400_000L -> FdColors.fresh
        else -> null
    }
}

/** A flat pill with a word in it: the state of an app, in the colour of the state with the ink that reads on it (FG7). */
@Composable
fun FdPill(text: String, fill: Color, maxLines: Int = 1) {
    MetroText(text, size = 12.sp, weight = FontWeight.Normal, color = FdStyle.ink(fill), maxLines = maxLines, modifier = Modifier.background(fill).padding(horizontal = 6.dp, vertical = 2.dp))
}

/** The letter of the privacy profile in a square of its colour (FG11). */
@Composable
fun FdGrade(letter: Char, modifier: Modifier = Modifier) {
    val fill = FdStyle.grade(letter)
    Box(modifier.defaultMinSize(24.dp, 24.dp).background(fill).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        MetroText(letter.toString(), size = 14.sp, weight = FontWeight.Normal, color = FdStyle.ink(fill), maxLines = 1)
    }
}

/** One app of a list: a picture (a coloured letter while it loads), the name with the words found marked, the summary, and how it stands on the phone (F101 to F107, F114, FG6 to FG11). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdRow(app: FdApp, ui: FdUi, animate: Boolean, onApp: (FdApp) -> Unit) {
    val reduce = LocalReduceMotion.current
    val slide = remember { Animatable(if (animate && !reduce) 1f else 0f) }
    LaunchedEffect(Unit) { if (slide.value > 0f) slide.animateTo(0f, androidx.compose.animation.core.tween(220)) }
    var drag by remember { mutableFloatStateOf(0f) }
    val job = FdTransfers.jobs[app.id]
    // The icon and the height of the row go together: 52, 64 or 72 dp (FG15).
    val icon = if (ui.simple) 64 else when (ui.density) { 0 -> 36; 2 -> 56; else -> 48 }
    val high = if (ui.simple) 72 else when (ui.density) { 0 -> 52; 2 -> 72; else -> 64 }
    val swipe = if (ui.swipe) Modifier.pointerInput(app.id) {
        detectHorizontalDragGestures(onDragEnd = { if (drag > 140f) ui.onSwipeRow(app, true) else if (drag < -140f) ui.onSwipeRow(app, false); drag = 0f }, onDragCancel = { drag = 0f }) { _, d -> drag = (drag + d).coerceIn(-200f, 200f) }
    } else Modifier
    // TalkBack reads a row as "name, summary, state" and offers favourite, ignore and install as actions (F396, F398).
    val have = ui.installed[app.id]
    val stateWords = stateWords(app, ui)
    // The stage of a download is part of what the row says when TalkBack reaches it (F405).
    val jobWords = job?.takeIf { it.active }?.let { jobText(it) }.orEmpty()
    val bigText = LocalDensity.current.fontScale > 1.15f
    val favWord = stringResource(if (app.id in ui.favorites) R.string.fd_fav_del else R.string.fd_fav_add)
    val ignoreWord = stringResource(if (app.id in ui.ignored) R.string.fd_unignore else R.string.fd_ignore)
    val installWord = stringResource(if (have == null) R.string.fd_install else R.string.fd_update)
    val canInstall = app.compat.isEmpty() && app.id !in ui.system && (have == null || app.versionCode > have) && !FdTransfers.catalogOnly
    val grade = remember(app.id, app.permissions, app.anti) { if (app.permissions.isNotEmpty() || app.anti.isNotEmpty()) FdGuard.privacyGrade(app.permissions, app.anti) else null }
    val gradeWords = grade?.let { stringResource(R.string.fd_d_privacy) + " " + it }.orEmpty()
    val spoken = Modifier.semantics(mergeDescendants = true) {
        contentDescription = listOf(app.name, app.summary, stateWords, gradeWords, jobWords).filter { it.isNotBlank() }.joinToString(". ")
        customActions = listOfNotNull(
            CustomAccessibilityAction(favWord) { ui.onSwipeRow(app, true); true },
            CustomAccessibilityAction(ignoreWord) { ui.onSwipeRow(app, false); true },
            if (canInstall) CustomAccessibilityAction(installWord) { ui.onInstall(app); true } else null,
        )
    }
    val updating = have != null && app.versionCode > have && app.compat.isEmpty()
    val bar = ui.bars[app.id]
    val barColor = LocalAccent.current.copy(alpha = 0.16f)
    Box(Modifier.fillMaxWidth().then(if (bar != null) Modifier.drawBehind { drawRect(barColor, size = androidx.compose.ui.geometry.Size(size.width * bar, size.height)) } else Modifier)) {
        // What the row leaves behind as it slides: a star to the right, a stop sign to the left, growing with the finger (FG12).
        if (ui.swipe) {
            MetroText("★", size = 24.sp, color = accentText(), maxLines = 1, modifier = Modifier.align(Alignment.CenterStart).graphicsLayer { val t = (drag / 140f).coerceIn(0f, 1f); scaleX = t; scaleY = t; alpha = t })
            MetroText("⊘", size = 24.sp, color = LocalMetroColors.current.subtle, maxLines = 1, modifier = Modifier.align(Alignment.CenterEnd).graphicsLayer { val t = (-drag / 140f).coerceIn(0f, 1f); scaleX = t; scaleY = t; alpha = t })
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = high.dp).graphicsLayer { translationX = slide.value * 48.dp.toPx() + drag * 0.4f; alpha = 1f - slide.value }.then(swipe).then(spoken)
                .metroPress(onClick = { if (ui.selecting) ui.onToggle(app) else onApp(app) }, onLongClick = { ui.onLong(app) })
                // A bar of the colour of the update stands at the left of a row that has one (FG8).
                .drawBehind { if (updating) drawRect(FdColors.update, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }.padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (ui.selecting) MetroText(if (app.id in ui.selected) "☑" else "☐", size = 24.sp, color = LocalAccent.current)
            FdIcon(app, icon)
            Column(Modifier.weight(1f)) {
                MetroText(app.name, size = if (ui.simple) 24.sp else if (ui.density == 0) 16.sp else 20.sp, maxLines = if (ui.simple || bigText) 2 else 1, highlight = firstMark(app.name, ui.marks))
                if (ui.summary && ui.density > 0 && !ui.simple) MetroText(app.summary, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = if (ui.density == 2) 3 else 2, highlight = firstMark(app.summary, ui.marks))
                ui.why[app.id]?.let { if (!ui.simple) PageNote(stringResource(R.string.fd_why_like, it)) }
                // How long ago it was touched, and the version and the size when the user asked for them (FG10).
                val ago = if (app.updated > 0 && ui.density > 0 && !ui.simple) "◷ " + agoText(app.updated, ui.now) else null
                val meta = listOfNotNull(ago, app.versionName.takeIf { ui.version && it.isNotEmpty() }, formatSize(LocalContext.current, app.size).takeIf { ui.size && app.size > 0 }).joinToString(" · ")
                if (meta.isNotEmpty() && !ui.simple) PageNote(meta)
                if (ui.news && app.whatsNew.isNotBlank() && !ui.simple) PageNote(app.whatsNew.replace('\n', ' '))
                val tags = tagsOf(app, ui)
                if (tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    tags.forEach { t -> if (t.pill) FdPill(t.text, t.color, if (bigText) 3 else 1) else MetroText(t.text, size = 13.sp, weight = FontWeight.Normal, color = t.color.readable(), maxLines = if (bigText) 3 else 1) }
                }
                if (job != null && job.active) {
                    MetroProgressBar(Modifier.fillMaxWidth().padding(top = 4.dp), progress = job.percent / 100f)
                    PageNote(jobText(job))
                }
            }
            if (grade != null && !ui.simple) FdGrade(grade, Modifier.testTag("fd:grade"))
        }
    }
}

/** The words for the state of an app on the phone, for TalkBack and for the cells of the grid, where a colour alone would say it (F404). */
@Composable
fun stateWords(app: FdApp, ui: FdUi): String {
    val have = ui.installed[app.id]
    return when {
        have != null && app.versionCode > have && app.compat.isEmpty() -> stringResource(R.string.fd_update_available)
        have != null -> stringResource(R.string.fd_is_installed)
        FdG2.isNewSince(app.added, ui.since) || (app.added > 0 && ui.now - app.added < 30 * 86_400_000L) -> stringResource(R.string.fd_tag_new)
        else -> ""
    }
}

/** The size in the units and the number format of the phone (F407). */
private fun formatSize(context: android.content.Context, bytes: Long): String = android.text.format.Formatter.formatShortFileSize(context, bytes)

/** A word about an app in its row: [pill] for the states, flat text for the rest. */
private class Tag(val text: String, val color: Color, val pill: Boolean = false)

/** What is worth saying about an app in its row: its state on the phone as pills (FG7), new, no internet, why it cannot be installed, that it has not been touched for years, that it tracks (F104, F107, FG9). */
@Composable
private fun tagsOf(app: FdApp, ui: FdUi): List<Tag> {
    val have = ui.installed[app.id]
    val out = ArrayList<Tag>()
    if (have != null) out += if (app.versionCode > have && app.compat.isEmpty()) Tag(stringResource(R.string.fd_update_available), FdColors.update, true) else Tag(stringResource(R.string.fd_is_installed), LocalAccent.current, true)
    else if (FdG2.isNewSince(app.added, ui.since)) out += Tag(stringResource(R.string.fd_tag_new), LocalAccent.current, true)
    else if (app.added > 0 && ui.now - app.added < 30 * 86_400_000L) out += Tag(stringResource(R.string.fd_tag_new), FdColors.fresh, true)
    if (ui.health && have != null) FdG2.health(app.updated, ui.now)?.let { h ->
        out += Tag(stringResource(when (h) { FdG2.Health.Active -> R.string.fd_health_active; FdG2.Health.Slow -> R.string.fd_health_slow; FdG2.Health.Abandoned -> R.string.fd_health_dead }), when (h) { FdG2.Health.Active -> FdColors.fresh; FdG2.Health.Slow -> FdColors.update; FdG2.Health.Abandoned -> FdColors.warn }, true)
    }
    if (app.id in ui.ignored) out += Tag(stringResource(R.string.fd_ignored), FdStyle.muted, true)
    if (app.permissions.isNotEmpty() && app.permissions.none { it in FdPermissions.network }) out += Tag("✓ " + stringResource(R.string.fd_tag_offline), FdColors.fresh)
    when (app.compat) {
        "sdk" -> out += Tag(stringResource(R.string.fd_incompat_sdk, app.minSdk), FdColors.warn, true)
        "abi" -> out += Tag(stringResource(R.string.fd_incompat_abi), FdColors.warn, true)
    }
    val years = yearsSince(app.updated, ui.now)
    if (years > 0 && !ui.simple) out += Tag(stringResource(R.string.fd_stale_years, years), LocalMetroColors.current.subtle)
    // The anti-features, in words and with a triangle, not by colour alone (F404, F451, FG9): all of them when asked, else the first and how many more.
    if (app.anti.isNotEmpty()) out += Tag("⚠ " + if (ui.showAnti) app.anti.joinToString(", ") { ui.anti(it) } else ui.anti(app.anti[0]) + if (app.anti.size > 1) " +${app.anti.size - 1}" else "", Color(com.metrowin.launcher.maps.MapsStyle.Orange))
    return out
}

/** The first place of [text] that holds one of the folded [words], as written in the text, to set in the accent colour (F68); "" when none. */
private fun firstMark(text: String, words: List<String>): String =
    FdRank.marks(text, words).firstOrNull()?.let { text.substring(it.first, minOf(it.last + 1, text.length)) }.orEmpty()

/**
 * The icon of an app on a ground of its own colour with a sharp edge (FG1, FG4, FG5); it comes in with a fade and a small bounce when it has just
 * arrived (FG3). While it loads, or when there is none, a square with the first letter, big, and the sign of its category (F95, FG2).
 */
@Composable
fun FdIcon(app: FdApp, size: Int) {
    val context = LocalContext.current
    val reduce = LocalReduceMotion.current
    val shown = app.icon.isNotEmpty() && FdImages.icons
    val loaded = remember(app.iconUrl, shown) {
        mutableStateOf(if (!shown) null else FdImages.peek(app.iconUrl, size * 3)?.let { it to FdImages.toneOf(context, app.iconUrl) })
    }
    val fresh = loaded.value == null
    LaunchedEffect(app.iconUrl, shown) {
        if (shown && loaded.value == null) loaded.value = withContext(Dispatchers.IO) { runCatching { FdImages.load(context, app.iconUrl, size * 3)?.let { it to FdImages.tone(context, app.iconUrl, it) } }.getOrNull() }
    }
    val arrive = remember(app.iconUrl, shown) { Animatable(if (fresh && !reduce) 0f else 1f) }
    LaunchedEffect(loaded.value != null) { if (loaded.value != null && arrive.value < 1f) arrive.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 500f)) }
    val box = Modifier.size(size.dp)
    val bitmap = loaded.value
    if (bitmap != null) {
        val tint = FdStyle.tint(bitmap.second, app.id)
        Box(box.background(tint.copy(alpha = 0.28f)).then(if (size >= 32) Modifier.border(1.dp, tint.copy(alpha = 0.7f)) else Modifier)) {
            Image(bitmap.first.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { val t = arrive.value; alpha = t.coerceIn(0f, 1f); scaleX = 0.9f + 0.1f * t; scaleY = 0.9f + 0.1f * t })
        }
    } else {
        val tile = placeholderColor(app.id)
        Box(box.background(tile), contentAlignment = Alignment.Center) {
            MetroText(app.name.firstOrNull { it.isLetterOrDigit() }?.uppercase().orEmpty(), size = (size * 0.5f).sp, color = Color.White, maxLines = 1, minScale = 0.3f)
            if (size >= 40) app.categories.firstOrNull()?.let { MetroText(FdStyle.categoryGlyph(it), size = (size * 0.22f).sp, color = Color.White.copy(alpha = 0.75f), maxLines = 1, minScale = 0.3f, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.dp)) }
        }
    }
}

/** The same colour for the same app, in the range of the Windows Phone accents. */
fun placeholderColor(id: String): Color = Color.hsv((id.hashCode() and 0x7fffffff) % 360f, 0.55f, 0.55f)
