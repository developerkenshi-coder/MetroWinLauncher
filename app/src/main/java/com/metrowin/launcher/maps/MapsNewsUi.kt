package com.metrowin.launcher.maps

import androidx.compose.ui.res.pluralStringResource

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.LocalAppTitle
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroType
import com.metrowin.launcher.ui.components.PivotHeader
import com.metrowin.launcher.ui.components.pageSide
import com.metrowin.launcher.ui.components.pullToRefresh
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.onAccent
import com.metrowin.launcher.ui.theme.pageBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * The page "News" of the lines of your city: the city (kept in [MapsStore]), what was read about it and the state of the reading. The reading is one to three
 * requests, made when the page opens or is pulled down (never in a loop), and an answer lives five minutes.
 */
internal class NewsSession(private val store: MapsStore) {
    var city by mutableStateOf(store.special("city"))
        private set
    var digest by mutableStateOf<NewsDigest?>(null)

    /** 0 not read yet, 1 reading, 2 read, 3 the server could not be reached, 4 the day's requests are used. */
    var state by mutableIntStateOf(0)
    var picking by mutableStateOf(false)

    fun pickCity(place: Place?) { store.setSpecial("city", place); city = place; digest = null; state = 0 }

    /** Blocking inside. Reads the news again unless what is held is less than five minutes old. */
    suspend fun load(context: Context, servers: MapsServers) {
        val c = city ?: return
        val held = digest
        if (state == 1 || (held != null && System.currentTimeMillis() - held.at < News.FRESH_MS)) return
        state = 1
        try {
            val r = netIo { NewsLoader.load(context, store, servers, c) }
            r.digest?.let { d -> digest = d; store.markNewsSeen(d.items.map { it.key }) }
            state = when { r.digest != null -> 2; r.capped -> 4; else -> 3 }
        } finally {
            // Leaving the page cancels the load: "loading" must not stay, or the next visit shows the skeleton for ever.
            if (state == 1) state = 0
        }
    }
}

private fun readable(color: Int) = Color(onAccentInt(color))

@Composable
private fun sinceText(ms: Long): String {
    val context = LocalContext.current
    val flags = when {
        DateUtils.isToday(ms) -> DateUtils.FORMAT_SHOW_TIME
        ms < System.currentTimeMillis() - 86_400_000L -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_NUMERIC_DATE
        else -> DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
    }
    return stringResource(R.string.mp12_since, DateUtils.formatDateTime(context, ms, flags))
}

/** The title and the text of a notice: the company's own words for an alert, ours (from the numbers) for runs cancelled or late. */
@Composable
private fun titleOf(i: NewsItem): String = when (i.kind) {
    NewsItem.CANCELLED -> stringResource(R.string.mp12_cancel_title, i.lines.firstOrNull().orEmpty())
    NewsItem.DELAYED -> stringResource(R.string.mp12_delay_title, i.lines.firstOrNull().orEmpty())
    else -> i.title
}

@Composable
private fun textOf(i: NewsItem): String {
    val context = LocalContext.current
    return when (i.kind) {
        NewsItem.CANCELLED -> stringResource(R.string.mp12_cancel_text, i.count, i.stop, clock(context, i.from))
        NewsItem.DELAYED -> stringResource(R.string.mp12_delay_text, i.minutes, i.stop, i.count)
        else -> i.text
    }
}

/** A name of a line in a box: the colors of the tile turned round when the tile has the line's own color. */
@Composable
private fun LineTag(text: String, back: Color, ink: Color) {
    Box(Modifier.heightIn(min = 28.dp).widthIn(min = 40.dp).background(back).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        MetroText(text, size = 14.sp, color = ink, maxLines = 1, weight = FontWeight.Normal)
    }
}

/** One notice as a flat tile: the first ones are big and take the color of the line, the others sit by a bar of it; a touch opens the whole text. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NewsTile(item: NewsItem, big: Boolean, tag: String, compact: Boolean = false) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val line = Color(item.color)
    val ink = if (big) readable(item.color) else LocalMetroColors.current.foreground
    val title = titleOf(item)
    val body = textOf(item)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(if (big) line else LocalMetroColors.current.subtle.copy(alpha = 0.16f)).metroPress(onClick = { open = !open }).testTag(tag),
        ) {
            if (!big) Box(Modifier.width(8.dp).fillMaxHeight().background(line))
            Column(Modifier.weight(1f).padding(horizontal = if (compact) 10.dp else 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // The sign of the kind of notice (MG84) and the lines it is about.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Glyph(NewsIcon.of(item), if (big) 36.dp else 28.dp, if (big) ink else line)
                    item.lines.take(5).forEach { LineTag(it, if (big) ink else line, if (big) line else readable(item.color)) }
                    if (item.lines.size > 5) MetroText(stringResource(R.string.mp12_lines_more, item.lines.size - 5), size = 14.sp, color = ink, maxLines = 1)
                }
                MetroText(title, size = if (big) 28.sp else if (compact) 16.sp else 20.sp, color = ink, maxLines = if (open) 12 else if (big) 4 else if (compact) 10 else 3)
                if (item.from > 0) MetroText(sinceText(item.from), size = 14.sp, color = ink, maxLines = 2, weight = FontWeight.Normal)
                // In a half-width tile the body shows only when the tile is opened.
                if (body.isNotBlank() && (open || !compact)) MetroText(body, size = 16.sp, color = ink, maxLines = if (open) 40 else if (big) 5 else 3, lineHeight = 21.sp)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (item.url.isNotEmpty()) PageChip(stringResource(R.string.mp12_more_info), false, "$tag:url") { openUrl(context, item.url) }
            if (item.agencyUrl.isNotEmpty()) PageChip(stringResource(R.string.mp12_site, item.agency.ifEmpty { Transit.web(item.agencyUrl).substringAfter("://").substringBefore('/') }), false, "$tag:site") { openUrl(context, item.agencyUrl) }
        }
    }
}

/** What stands in place of the tiles while the answer is on its way: flat blocks, not a spinner. */
@Composable
internal fun NewsSkeleton() {
    val pulse = rememberInfiniteTransition(label = "news").animateFloat(0.12f, 0.28f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "news")
    val grey = LocalMetroColors.current.subtle.copy(alpha = if (LocalReduceMotion.current) 0.2f else pulse.value)
    Column(Modifier.fillMaxWidth().testTag("maps:news:skeleton"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().height(150.dp).background(grey))
        repeat(3) { Box(Modifier.fillMaxWidth().height(84.dp).background(grey)) }
    }
}

/** The page of one column: it scrolls, and pulled down from its top it reads again. */
@Composable
private fun NewsColumn(onRefresh: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().pullToRefresh(onRefresh).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        content()
        TransitCredit()
        Box(Modifier.height(24.dp))
    }
}

/** What stands before the news are there: the skeleton while reading, the reason when they cannot be read. With the news, [content] draws them under the time of the reading. */
@Composable
private fun ColumnScope.NewsGate(news: NewsSession, onLoad: () -> Unit, content: @Composable ColumnScope.(NewsDigest) -> Unit) {
    val d = news.digest
    val context = LocalContext.current
    when {
        d == null && news.state == 1 -> NewsSkeleton()
        d == null -> {
            PageNote(stringResource(when (news.state) { 3 -> R.string.mp5_failed; 4 -> R.string.mp12_capped; else -> R.string.mp12_idle }), Modifier.testTag("maps:news:state"))
            if (news.state != 4) PageChip(stringResource(R.string.mp12_refresh), false, "maps:news:refresh") { onLoad() }
        }
        else -> {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                PageNote(stringResource(R.string.mp12_updated, clock(context, d.at)), Modifier.weight(1f).testTag("maps:news:updated"))
                if (news.state == 1) PageNote(stringResource(R.string.mp5_loading)) else PageChip(stringResource(R.string.mp12_refresh), false, "maps:news:refresh") { onLoad() }
            }
            if (news.state == 3) PageNote(stringResource(R.string.mp5_failed))
            if (news.state == 4 || d.capped) PageNote(stringResource(R.string.mp12_capped))
            if (d.runs == 0) PageNote(stringResource(R.string.mp12_no_transit, news.city?.name.orEmpty()), Modifier.testTag("maps:news:empty")) else content(d)
        }
    }
}

/** "Today": the notices by weight (the first in a big tile), or, when the companies have published nothing, the plain words and the sites to look at. */
@Composable
internal fun ColumnScope.NewsToday(news: NewsSession, onLoad: () -> Unit) = NewsGate(news, onLoad) { d ->
    if (d.items.isEmpty()) {
        val context = LocalContext.current
        MetroText(stringResource(R.string.mp12_none_title), size = 26.sp, maxLines = 3, modifier = Modifier.testTag("maps:news:none"))
        PageNote(stringResource(R.string.mp12_none_note))
        d.agencies.take(4).forEachIndexed { i, a ->
            if (a.url.isNotEmpty()) PageChip(stringResource(R.string.mp12_site, a.name), false, "maps:news:none:site:$i") { openUrl(context, a.url) }
        }
    } else {
        // The main notice in a big tile, the others two to a row (MG83); one to a row with large text or when a word is too long for half a screen.
        NewsTile(d.items[0], true, "maps:news:tile:0")
        val rest = d.items.drop(1)
        val perRow = if (LocalDensity.current.fontScale <= 1.15f && rest.all { r -> (titleOf(r) + " " + textOf(r)).split(' ').all { it.length <= 11 } }) 2 else 1
        rest.chunked(perRow).forEachIndexed { r, chunk ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chunk.forEachIndexed { k, item -> Box(Modifier.weight(1f)) { NewsTile(item, false, "maps:news:tile:${1 + r * perRow + k}", compact = perRow > 1) } }
                if (chunk.size < perRow) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Three squares one over the other, red, amber, green (MG85): the one that says how the line stands is lit (red for runs cancelled or an alert, amber for delays, green when all is well and the feed has live times); none when nothing is known. */
@Composable
private fun TrafficLight(state: Int, live: Boolean) {
    val lit = when { state >= 2 -> 0; state == 1 -> 1; live -> 2; else -> -1 }
    Column(Modifier.testTag("maps:news:light:$lit"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(MapsStyle.Red, MapsStyle.Amber, MapsStyle.Green).forEachIndexed { i, c -> Box(Modifier.size(14.dp).background(if (i == lit) Color(c) else LocalMetroColors.current.subtle.copy(alpha = 0.25f))) }
    }
}

/** "Lines": the lines of the city with their color and how they stand. Regular is said only where the feed gives real times. */
@Composable
internal fun ColumnScope.NewsLines(news: NewsSession, onLoad: () -> Unit) = NewsGate(news, onLoad) { d ->
    PageNote(stringResource(R.string.mp12_lines_note))
    d.lines.forEachIndexed { i, l ->
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("maps:news:line:$i"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TrafficLight(l.state, l.live)
            LineBox(l.name, Color(l.color), Modifier.widthIn(min = 56.dp))
            Column(Modifier.weight(1f)) {
                val late = l.state != 0
                MetroText(
                    stringResource(
                        when (l.state) { 3 -> R.string.mp12_line_cancel; 2 -> R.string.mp12_line_alerts; 1 -> R.string.mp12_line_late; else -> if (l.live) R.string.mp12_line_ok else R.string.mp12_line_noinfo },
                        when (l.state) { 3 -> l.cancelled; 2 -> l.alerts; else -> l.delayed },
                    ),
                    size = 18.sp, maxLines = 3, color = if (late) LATE else LocalMetroColors.current.foreground,
                )
                if (l.agency.isNotEmpty()) PageNote(l.agency)
            }
        }
    }
}

/** "Companies": who runs the lines, with a link to each one's site (where the fares and the full news are). */
@Composable
internal fun ColumnScope.NewsCompanies(news: NewsSession, onLoad: () -> Unit) = NewsGate(news, onLoad) { d ->
    val context = LocalContext.current
    PageNote(stringResource(R.string.mp12_company_note))
    d.agencies.forEachIndexed { i, a ->
        Column(Modifier.fillMaxWidth().background(LocalMetroColors.current.subtle.copy(alpha = 0.16f)).padding(14.dp).testTag("maps:news:company:$i"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MetroText(a.name, size = 22.sp, maxLines = 3, color = LocalAccent.current)
            PageNote(pluralStringResource(R.plurals.mp12_company_lines, a.lines, a.lines))
            if (a.url.isNotEmpty()) PageChip(stringResource(R.string.mp12_site, a.name), false, "maps:news:company:$i:site") { openUrl(context, a.url) }
        }
    }
}

/** The page News, full screen over the map: "NEWS" large and light, the city in the accent under it, then the three columns of a pivot. */
@Composable
internal fun NewsPage(news: NewsSession, onLoad: () -> Unit, onCity: () -> Unit) {
    val pager = rememberPagerState { 3 }
    Column(Modifier.fillMaxSize().pageBackground().pointerInput(Unit) { detectTapGestures { } }.padding(horizontal = pageSide(24.dp)).testTag("maps:news")) {
        MetroText(stringResource(R.string.mp12_news).uppercase(Locale.getDefault()), size = MetroType.Pivot, maxLines = 1, modifier = Modifier.padding(top = 12.dp))
        val city = news.city
        MetroText(city?.name ?: stringResource(R.string.mp12_pick_title), size = 22.sp, color = LocalAccent.current, maxLines = 2, modifier = Modifier.testTag("maps:news:city").metroPress(onClick = onCity))
        if (city == null) Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PageNote(stringResource(R.string.mp12_pick))
            Wide(stringResource(R.string.mp12_pick_button), ButtonRole.Primary, "maps:news:pick") { onCity() }
            TransitCredit()
        } else {
            // The small line with the name of the app over the pivot is left out: the page already says it.
            CompositionLocalProvider(LocalAppTitle provides null) {
                PivotHeader(listOf(stringResource(R.string.mp12_tab_today), stringResource(R.string.mp12_tab_lines), stringResource(R.string.mp12_tab_company)), pager, Modifier.padding(top = 4.dp, bottom = 8.dp), size = 30.sp)
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().testTag("maps:news:pager"), beyondViewportPageCount = 0) { page ->
                NewsColumn(onLoad) {
                    when (page) {
                        0 -> NewsToday(news, onLoad)
                        1 -> NewsLines(news, onLoad)
                        else -> NewsCompanies(news, onLoad)
                    }
                }
            }
        }
    }
}

/** The tile of the page Go (with public transport): the news of the city, flat in the accent, with the number of notices once they have been read. */
@Composable
internal fun NewsGoTile(city: String?, count: Int?, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val ink = onAccent()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).background(accent).metroPress(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp).testTag("maps:go:news"),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            MetroText(stringResource(R.string.mp12_news), size = 26.sp, color = ink, maxLines = 2)
            MetroText(city ?: stringResource(R.string.mp12_pick_title), size = 15.sp, color = ink, maxLines = 2, weight = FontWeight.Normal)
        }
        if (count != null) MetroText(count.toString(), size = 44.sp, color = ink, maxLines = 1, modifier = Modifier.testTag("maps:go:news:count"))
    }
}

/** Where the news are about: a search of the place (one request to the search server when asked) and a touch on a result keeps it. */
@Composable
internal fun CityDialog(store: MapsStore, onPick: (Place) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Place>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val language = Locale.getDefault().toLanguageTag()
    fun go() {
        val q = text.trim()
        if (q.length < 2 || busy) return
        val servers = store.servers
        scope.launch {
            busy = true
            val result = netIo { MapsNet.search(q, language, null, servers) }
            found = result?.take(6)
            failed = result == null
            busy = false
        }
    }
    Panel(onClose, stringResource(R.string.mp12_city_title)) {
        PageNote(stringResource(R.string.mp12_city_note))
        MetroTextField(text, { text = it.take(80) }, stringResource(R.string.mp12_city_hint), Modifier.fillMaxWidth().testTag("maps:city:field"), onSearch = ::go)
        Wide(stringResource(R.string.mp12_city_search), ButtonRole.Primary, "maps:city:go") { go() }
        if (busy) SkeletonRows(2)
        if (failed) PageNote(stringResource(R.string.mp5_failed))
        found?.let { list ->
            if (list.isEmpty() && !failed) PageNote(stringResource(R.string.mp12_city_none))
            list.forEachIndexed { i, p -> PlaceRow(p, null, false, index = i) { onPick(p) } }
        }
    }
}
