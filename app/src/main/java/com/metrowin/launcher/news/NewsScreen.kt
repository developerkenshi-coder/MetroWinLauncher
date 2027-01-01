package com.metrowin.launcher.news

import com.metrowin.launcher.ui.anim.turnToPage
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.anim.metroPress
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import com.metrowin.launcher.ui.components.Mark
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.metrowin.launcher.R
import com.metrowin.launcher.data.Feeds
import com.metrowin.launcher.data.NewsData
import com.metrowin.launcher.data.NewsItem
import com.metrowin.launcher.data.NewsSources
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.pullToRefresh
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.HubPager
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Locale

/** At most this many sources are read at once: the pager can have several pages going and a slow line should not be shared by all of them. */
private val gate = Semaphore(2)

private const val ALL = "local:all"
private const val SAVED = "local:saved"
private const val FOLDER = "folder:"
private const val TOPIC = "topic:"

private fun topicRes(topic: String): Int? = when (topic) {
    "WORLD" -> R.string.nws_topic_short_WORLD
    "NATION" -> R.string.nws_topic_short_NATION
    "BUSINESS" -> R.string.nws_topic_short_BUSINESS
    "TECHNOLOGY" -> R.string.nws_topic_short_TECHNOLOGY
    "ENTERTAINMENT" -> R.string.nws_topic_short_ENTERTAINMENT
    "SPORTS" -> R.string.nws_topic_short_SPORTS
    "SCIENCE" -> R.string.nws_topic_short_SCIENCE
    "HEALTH" -> R.string.nws_topic_short_HEALTH
    else -> null
}

private sealed interface NewsDialog {
    data object Sources : NewsDialog

    data object Options : NewsDialog

    data object Muted : NewsDialog

    class Actions(val item: NewsItem) : NewsDialog
}

/** Everything a page of headlines needs from the screen. */
private class NewsEnv(
    val hub: NewsHub,
    val images: NewsPictures,
    val opts: NewsOpts,
    val read: Set<String>,
    val now: Long,
    val query: String,
    val muted: List<String>,
    /** The refreshes already taken up, by source and number: a page that is composed again does not read again for a refresh it already did. */
    val handled: MutableSet<Pair<String, Int>>,
    val onOpen: (NewsItem) -> Unit,
    val onLong: (NewsItem) -> Unit,
)

@Composable
fun NewsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hub = remember { NewsHub(context) }
    var sources by remember { mutableStateOf<List<NewsSourceDef>?>(null) }
    val data = remember { mutableStateMapOf<String, NewsData>() }
    val failed = remember { mutableStateMapOf<String, NewsResult.Failed>() }
    val handled = remember { HashSet<Pair<String, Int>>() }
    var refresh by remember { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<NewsDialog?>(null) }
    var reading by remember { mutableStateOf<NewsItem?>(null) }
    val images = remember { NewsImages(context) }
    var opts by remember { mutableStateOf(hub.options) }
    var read by remember { mutableStateOf<Set<String>>(emptySet()) }
    var saved by remember { mutableStateOf<List<NewsItem>>(emptyList()) }
    var tile by remember { mutableStateOf(hub.tileSource) }
    var notify by remember { mutableStateOf(hub.notifyIds()) }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var topics by remember { mutableStateOf<List<String>>(emptyList()) }
    var readingList by remember { mutableStateOf<List<NewsItem>>(emptyList()) }
    // The ages under the headlines move on by themselves.
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(60_000); value = System.currentTimeMillis() } }
    val topicNames = NewsSources.TOPICS.associateWith { topicRes(it)?.let(context::getString) ?: it }
    LaunchedEffect(Unit) {
        val (list, kept, later) = withContext(Dispatchers.IO) {
            val legacy = SettingsStore.of(context).load()
            Triple(hub.sources(legacy.newsSource, legacy.newsUrl) { topicNames[it].orEmpty() }, hub.readLinks(), hub.saved())
        }
        read = kept
        saved = later
        topics = withContext(Dispatchers.IO) { hub.topics() }
        sources = list
        NewsRefresh.schedule(context, opts)
    }
    val list = sources.orEmpty()
    val allName = stringResource(R.string.nws_all)
    val savedName = stringResource(R.string.nws_saved)
    val folders = NewsSourceList.folders(list)
    val pages = list + folders.map { NewsSourceDef(FOLDER + it, it, "local") } + listOfNotNull(
        if (opts.allPage && list.isNotEmpty()) NewsSourceDef(ALL, allName, "local") else null,
        if (saved.isNotEmpty()) NewsSourceDef(SAVED, savedName, "local") else null,
    ) + topics.map { NewsSourceDef(TOPIC + it, it, "local") }
    val pager = rememberPagerState { maxOf(pages.size, 1) }
    BackHandler(enabled = dialog != null || reading != null || query != null) { if (dialog != null) dialog = null else if (reading != null) reading = null else query = null }
    val muted = remember(opts.muted) { NewsFilter.words(opts.muted) }

    // The headlines of every source together (and of a folder, and of a saved search): what is kept, no new request.
    val stamp = data.values.sumOf { it.fetchedAt }
    val needPool = opts.allPage || folders.isNotEmpty() || topics.isNotEmpty()
    val pool by produceState(emptyMap<String, List<NewsItem>>(), list, needPool, stamp) {
        value = if (!needPool) emptyMap() else withContext(Dispatchers.IO) { list.associate { it.id to hub.cached(it.id)?.items.orEmpty() } }
    }
    val merged = remember(pool, list, folders, topics, muted, opts.allOrder, opts.allPerSource, opts.allPage) {
        fun of(of: List<NewsSourceDef>, limit: Int = 60, cap: Int = opts.allPerSource, bySource: Boolean = opts.allOrder == 1) =
            NewsMerge.combine(of.map { it.name to NewsFilter.hide(pool[it.id].orEmpty(), muted) }, limit, cap, bySource)
        buildMap<String, NewsMerged> {
            if (opts.allPage) put(ALL, of(list))
            folders.forEach { f -> put(FOLDER + f, of(list.filter { it.folder == f })) }
            if (topics.isNotEmpty()) {
                val everything = of(list, 400, 0, false)
                topics.forEach { t -> put(TOPIC + t, NewsMerged(NewsRows.search(everything.items, t), everything.also)) }
            }
        }
    }

    /** The headlines on [page] as the user sees them: without the muted words, only the unread ones when asked, and what the search found. */
    fun shownOn(page: NewsSourceDef?): List<NewsItem> {
        val raw = when {
            page == null -> emptyList()
            page.id == SAVED -> saved
            else -> merged[page.id]?.items ?: data[page.id]?.items.orEmpty()
        }
        return filtered(raw, opts, muted, read, query.orEmpty(), page?.id != SAVED)
    }

    fun browse(item: NewsItem) {
        openLink(context, item.link)
        if (opts.trackRead) scope.launch { read = withContext(Dispatchers.IO) { hub.setRead(item.link, true) } }
    }

    /** A touch on a headline: the reading page of the app when that is on, else the browser. */
    fun open(item: NewsItem) {
        if (!opts.readMode) return browse(item)
        readingList = shownOn(pages.getOrNull(pager.currentPage))
        reading = item
        if (opts.trackRead) scope.launch { read = withContext(Dispatchers.IO) { hub.setRead(item.link, true) } }
    }

    /** The next (1) or the previous (-1) headline of the list the article was opened from. */
    fun step(by: Int) {
        val next = readingList.getOrNull(readingList.indexOfFirst { it.link == reading?.link } + by) ?: return
        reading = next
        if (opts.trackRead) scope.launch { read = withContext(Dispatchers.IO) { hub.setRead(next.link, true) } }
    }

    val env = NewsEnv(
        hub, images, opts, read, now, query.orEmpty(), muted, handled,
        onOpen = ::open,
        onLong = { dialog = NewsDialog.Actions(it) },
    )

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/xml")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(NewsOpml.encode(list).toByteArray()) } }.isSuccess
            }
            MetroToast.show(context, context.getString(if (ok) R.string.nws_opml_saved else R.string.nws_opml_error))
        }
    }
    val savedExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(NewsMarkdown.of(savedName, saved).toByteArray()) } }.isSuccess
            }
            MetroToast.show(context, context.getString(if (ok) R.string.nws_opml_saved else R.string.nws_opml_error))
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { readBounded(context, uri) }.getOrNull() }
            if (text == null) { MetroToast.show(context, context.getString(R.string.nws_opml_error)); return@launch }
            var next = list
            var added = 0
            NewsOpml.parse(text).forEach { (name, url) -> NewsSourceList.addFeed(next, name, url)?.let { next = it; added++ } }
            if (added == 0) MetroToast.show(context, context.getString(R.string.nws_opml_none))
            else {
                sources = next
                withContext(Dispatchers.IO) { hub.saveSources(next) }
                MetroToast.show(context, context.getString(R.string.nws_opml_done, added))
            }
        }
    }

    // A very wide tablet: the sources, the headlines and the article side by side.
    val columns = com.metrowin.launcher.data.TabletOptions.on && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= COLUMNS_DP
    val article: @Composable (NewsItem) -> Unit = { item ->
        NewsReader(
            item, images, opts, now, load = hub::article,
            onSize = { size -> opts = opts.copy(readPercent = size).also { hub.options = it } },
            onBrowser = { browse(item) },
            onShare = { share(context, item) },
            onStep = ::step,
            hasPrevious = readingList.indexOfFirst { it.link == item.link } > 0,
            hasNext = readingList.indexOfFirst { it.link == item.link }.let { it >= 0 && it < readingList.lastIndex },
        )
}
    MiniFrame(panes = columns) {
        if (!columns) reading?.let { item ->
            article(item)
            return@MiniFrame
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
        if (columns) LazyColumn(Modifier.width(200.dp).fillMaxHeight().testTag("nws:sources")) {
            itemsIndexed(pages) { index, source ->
                MetroText(source.name, size = 18.sp, maxLines = 2, color = if (index == pager.currentPage) LocalAccent.current else LocalMetroColors.current.foreground,
                    modifier = Modifier.fillMaxWidth().metroPress(onClick = { scope.launch { pager.turnToPage(index) } }).padding(horizontal = 16.dp, vertical = 10.dp))
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
        HubPager(
            stringResource(R.string.stock_news),
            pages.map { (if (it.id == tile) "★ " else "") + it.name }.ifEmpty { listOf(stringResource(R.string.stock_news)) },
            pager,
        ) { page ->
            val source = pages.getOrNull(page)
            when {
                source == null -> Unit
                source.id == SAVED -> LocalPage(saved, env, muting = false)
                source.id in merged -> LocalPage(merged.getValue(source.id).items, env, merged.getValue(source.id).also)
                source.id == ALL || source.id.startsWith(FOLDER) || source.id.startsWith(TOPIC) -> LocalPage(emptyList(), env)
                else -> SourcePage(source, env, data[source.id], failed[source.id], refresh,
                    onLoaded = { data[source.id] = it; failed.remove(source.id) },
                    onFailed = { failed[source.id] = it },
                    onRetry = { refresh++ })
            }
        }
        }
        if (columns) reading?.let { item -> Box(Modifier.weight(1.4f).fillMaxHeight()) { Column { article(item) } } }
        }
        query?.let { text ->
            Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp).imePadding()) {
                MetroTextField(text, { query = it.take(60) }, stringResource(R.string.nws_search_hint), Modifier.testTag("nws:search"))
            }
        }
        val current = pages.getOrNull(pager.currentPage)
        AppBar(
            listOf(
                AppBarItem(Mark.Refresh, stringResource(R.string.messages_refresh)) { refresh++ },
                AppBarItem(Mark.StarFill, stringResource(R.string.nws_tile)) {
                    list.firstOrNull { it.id == current?.id }?.let {
                        hub.tileSource = it.id
                        tile = it.id
                        MetroToast.show(context, context.getString(R.string.nws_tile_set, it.name))
                    }
                }.marked(current != null && current.id == tile),
                AppBarItem(Mark.Gear, stringResource(R.string.nws_sources)) { dialog = NewsDialog.Sources },
            ),
            menu = listOf(
                AppBarItem("≡", stringResource(R.string.nws_options)) { dialog = NewsDialog.Options },
                AppBarItem(Mark.Search, stringResource(R.string.nws_search)) { query = if (query == null) "" else null },
            ) + listOfNotNull(
                // A search worth keeping becomes a page of its own.
                query?.trim()?.takeIf { it.isNotEmpty() && topics.size < NewsHub.MAX_TOPICS && topics.none { t -> t.equals(it, ignoreCase = true) } }?.let { word ->
                    AppBarItem(Mark.Pin, stringResource(R.string.nws_pin)) {
                        topics = (topics + word.take(30)).also { hub.setTopics(it) }
                        query = null
                        MetroToast.show(context, context.getString(R.string.nws_pinned, word))
                    }
                },
                if (opts.trackRead) AppBarItem(Mark.Check, stringResource(R.string.nws_mark_all)) {
                    val links = shownOn(current).map { it.link }
                    scope.launch {
                        read = withContext(Dispatchers.IO) { hub.setReadAll(links) }
                        MetroToast.show(context, context.getString(R.string.nws_marked_all, links.size))
                    }
                } else null,
                if (saved.isNotEmpty()) AppBarItem(Mark.Upload, stringResource(R.string.nws_export_saved)) { savedExporter.launch("metrowin-news-saved.md") } else null,
            ) + listOf(
                AppBarItem(Mark.Upload, stringResource(R.string.nws_export)) { exporter.launch("metrowin-news.opml") },
                AppBarItem(Mark.Download, stringResource(R.string.nws_import)) { importer.launch(arrayOf("*/*")) },
            ),
        )
    }
    when (val d = dialog) {
        null -> Unit
        NewsDialog.Sources -> SourcesDialog(
            list, topicNames,
            onChange = { next -> sources = next; hub.saveSources(next) },
            onRemove = { id ->
                hub.forget(id)
                notify = hub.notifyIds()
                val next = NewsSourceList.remove(list, id)
                sources = next
                hub.saveSources(next)
                if (hub.tileSource == id) { hub.tileSource = ""; tile = "" }
            },
            showImages = opts.images,
            onImages = { value -> opts = opts.copy(images = value).also { hub.options = it }; if (!value) images.clear() },
            onClose = { dialog = null },
            tile = tile,
            presets = NewsPresets.ordered(Locale.getDefault().country),
            onFind = if (opts.discover) ({ typed -> findFeed(typed, opts.anySite) }) else null,
            health = remember(list) { list.associate { it.id to hub.health(it.id) } },
            now = now,
            searches = topics,
            onSearchRemove = { t -> topics = (topics - t).also { hub.setTopics(it) } },
            notify = notify,
            onNotify = { id, on ->
                scope.launch {
                    notify = withContext(Dispatchers.IO) { hub.setNotify(id, on); hub.notifyIds() }
                    NewsRefresh.schedule(context, opts, replace = true)
                }
            },
        )
        NewsDialog.Options -> NewsOptionsDialog(
            opts,
            onChange = { next ->
                if (next.bgRefresh != opts.bgRefresh || next.bgHour != opts.bgHour) NewsRefresh.schedule(context, next, replace = true)
                opts = next
                hub.options = next
            },
            onClose = { dialog = null },
            usage = remember { NewsUsage.total() },
            onMuted = { dialog = NewsDialog.Muted },
        )
        NewsDialog.Muted -> MutedDialog(opts.muted, onChange = { raw -> opts = opts.copy(muted = raw).also { hub.options = it } }, onClose = { dialog = NewsDialog.Options })
        is NewsDialog.Actions -> NewsActionsDialog(
            d.item, images, opts.images, saved = saved.any { it.link == d.item.link }, read = d.item.link in read, trackRead = opts.trackRead, now = now,
            onOpen = { dialog = null; browse(d.item) },
            onShare = { dialog = null; share(context, d.item) },
            onSave = {
                val was = saved.any { it.link == d.item.link }
                scope.launch {
                    saved = withContext(Dispatchers.IO) { hub.toggleSaved(d.item) }
                    // To read in the train: the text (and the main pictures) of what was just saved, when the user asked for it.
                    if (!was && opts.offlineSaved) withContext(Dispatchers.IO) { hub.keepArticle(d.item, if (opts.images) images else null) }
                }
                dialog = null
            },
            onNote = {
                dialog = null
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { NewsSend.toNote(context, d.item) }
                    MetroToast.show(context, context.getString(if (ok) R.string.nws_note_done else R.string.nws_note_failed))
                }
            },
            onLater = {
                dialog = null
                val prefix = context.getString(R.string.nws_later_prefix)
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { NewsSend.readLater(context, d.item, prefix) }
                    MetroToast.show(context, context.getString(if (ok) R.string.nws_later_done else R.string.nws_note_failed))
                }
            },
            onRead = { scope.launch { read = withContext(Dispatchers.IO) { hub.setRead(d.item.link, d.item.link !in read) } }; dialog = null },
            onClose = { dialog = null },
        )
    }
}

/** A page of the app that is not a source: the saved headlines, or all the sources together. */
@Composable
private fun LocalPage(items: List<NewsItem>, env: NewsEnv, also: Map<String, List<String>> = emptyMap(), muting: Boolean = true) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) { NewsBody(items, true, false, null, env, {}, also = also, muting = muting) }
}

/** [items] as a page shows them: without the muted words ([muting]), only the unread ones when that is asked (and read marks are kept), and what the search found. */
private fun filtered(items: List<NewsItem>, opts: NewsOpts, muted: List<String>, read: Set<String>, query: String, muting: Boolean = true): List<NewsItem> {
    val visible = if (muting) NewsFilter.hide(items, muted) else items
    val unread = if (opts.unreadOnly && opts.trackRead) NewsFilter.unread(visible, read) else visible
    return NewsRows.search(unread, query)
}

@Composable
private fun SourcePage(
    source: NewsSourceDef,
    env: NewsEnv,
    shown: NewsData?,
    failure: NewsResult.Failed?,
    refresh: Int,
    onLoaded: (NewsData) -> Unit,
    onFailed: (NewsResult.Failed) -> Unit,
    onRetry: () -> Unit,
) {
    var loading by remember(source.id) { mutableStateOf(false) }
    var fresh by remember(source.id) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(source.id, refresh) {
        // A refresh is taken up once, by the first page that sees it: coming back to a page does not read it again.
        val forced = refresh > 0 && env.handled.add(source.id to refresh)
        val kept = shown ?: withContext(Dispatchers.IO) { env.hub.cached(source.id) }?.also(onLoaded)
        fresh = withContext(Dispatchers.IO) { env.hub.fresh(source.id) }
        if (forced || kept == null || System.currentTimeMillis() - kept.fetchedAt > env.opts.freshMs) {
            loading = true
            val result = gate.withPermit { withContext(Dispatchers.IO) { env.hub.load(source, force = forced) } }
            loading = false
            when (result) {
                is NewsResult.Ok -> { onLoaded(result.data); fresh = withContext(Dispatchers.IO) { env.hub.fresh(source.id) } }
                is NewsResult.Failed -> onFailed(result)
            }
        }
    }
    Column(Modifier.fillMaxSize().pullToRefresh(onRetry).padding(horizontal = 24.dp)) {
        if (loading) MetroProgressBar(Modifier.padding(vertical = 6.dp).testTag("nws:loading"))
        NewsBody(shown?.items.orEmpty(), shown != null, loading, failure, env, onRetry, fresh)
    }
}

/** The page under a pivot title: a skeleton while the first read goes, the problem and a retry when there is nothing to show, else the headlines. */
@Composable
private fun NewsBody(
    items: List<NewsItem>,
    hasData: Boolean,
    loading: Boolean,
    failure: NewsResult.Failed?,
    env: NewsEnv,
    onRetry: () -> Unit,
    fresh: Set<String> = emptySet(),
    also: Map<String, List<String>> = emptyMap(),
    muting: Boolean = true,
) {
    when {
        loading && !hasData -> NewsSkeleton()
        !hasData && failure != null -> Problem(failure, onRetry, Modifier.testTag("nws:offline"), big = true)
        else -> {
            if (failure != null && !loading) {
                // What is on the page is the last copy; say why it is not newer.
                Problem(failure, onRetry, Modifier.padding(bottom = 6.dp).testTag("nws:stale"), big = false)
            }
            val shown = filtered(items, env.opts, env.muted, env.read, env.query, muting)
            if (hasData && shown.isEmpty()) PageNote(stringResource(if (env.query.isBlank()) R.string.nws_empty else R.string.nws_empty_search), Modifier.testTag("nws:empty"))
            NewsList(shown, env.images, env.opts.images, NewsView(env.opts, env.read, fresh, env.now, env.query.trim(), also), env.onLong, env.onOpen)
        }
    }
}

@Composable
internal fun failureText(why: NewsFailure, code: Int): String = when (why) {
    NewsFailure.Offline -> stringResource(R.string.nws_offline)
    NewsFailure.Http -> stringResource(R.string.nws_err_http, code)
    NewsFailure.Parse -> stringResource(R.string.nws_err_parse)
    NewsFailure.Blocked -> stringResource(R.string.nws_err_blocked)
    NewsFailure.TooBig -> stringResource(R.string.nws_err_toobig)
    NewsFailure.Metered -> stringResource(R.string.nws_err_metered)
    NewsFailure.Address -> stringResource(R.string.nws_err_address)
}

@Composable
private fun Problem(failure: NewsResult.Failed, onRetry: () -> Unit, modifier: Modifier, big: Boolean) {
    val text = failureText(failure.why, failure.code)
    if (big) {
        Column(modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val ink = LocalMetroColors.current.subtle
            // A circle with a bar across: nothing could be read.
            Canvas(Modifier.size(56.dp)) {
                drawCircle(ink, size.minDimension / 2 - 2.dp.toPx(), style = Stroke(width = 3.dp.toPx()))
                drawLine(ink, Offset(size.width * 0.2f, size.height * 0.8f), Offset(size.width * 0.8f, size.height * 0.2f), strokeWidth = 3.dp.toPx())
            }
            PageNote(text)
            MetroButton(stringResource(R.string.nws_retry), Modifier.testTag("nws:retry")) { onRetry() }
        }
    } else {
        Column(modifier.fillMaxWidth()) {
            PageNote(stringResource(R.string.nws_stale) + " " + text)
            MetroButton(stringResource(R.string.nws_retry), Modifier.testTag("nws:retry")) { onRetry() }
        }
    }
}

/** Opens [link] in the browser, when it is a web page (http or https); nothing else is ever opened. */
private fun openLink(context: Context, link: String) {
    val safe = Feeds.safeLink(link)?.let(NewsLinks::clean) ?: return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, safe.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)) }
}

private fun share(context: Context, item: NewsItem) {
    val safe = Feeds.safeLink(item.link)?.let(NewsLinks::clean) ?: return
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${item.title}\n$safe")
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** The text of the file at [uri], or null when it is longer than 256 KB (an OPML of feeds is far shorter). */
private fun readBounded(context: Context, uri: android.net.Uri): String? = context.contentResolver.openInputStream(uri)?.use { input ->
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        if (out.size() + n > 256 * 1024) return null
        out.write(buffer, 0, n)
    }
    out.toString(Charsets.UTF_8.name())
}

/**
 * The address of a feed for what the user typed: the address itself when it is a feed, else the first feed that the web page there
 * offers and that can be read. Reads the network (a few requests), so only when the user asks for it with the option on.
 */
private suspend fun findFeed(typed: String, anySite: Boolean): String? = withContext(Dispatchers.IO) {
    val page = NewsSources.customUrl(typed) ?: return@withContext null
    val reply = NewsHttp.get(page, NewsSources.hosts(page), anySite) as? NewsReply.Body ?: return@withContext null
    if (Feeds.parse(reply.text) != null) return@withContext page
    val pageHost = runCatching { java.net.URI(page).host }.getOrNull()
    Feeds.feedLinks(reply.text, page).firstOrNull { candidate ->
        val host = runCatching { java.net.URI(candidate).host }.getOrNull() ?: return@firstOrNull false
        // The page decides these addresses, not the user: only public hosts (or the page's own).
        (host == pageHost || NewsHttp.isPublicHost(host)) &&
            (NewsHttp.get(candidate, NewsSources.hosts(candidate), anySite) as? NewsReply.Body)?.let { Feeds.parse(it.text) } != null
    }
}

private const val COLUMNS_DP = 1000
