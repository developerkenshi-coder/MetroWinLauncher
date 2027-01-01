package com.metrowin.launcher.fdroid

import androidx.core.content.pm.PackageInfoCompat

import com.metrowin.launcher.ui.components.Mark
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.speech.RecognizerIntent
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.HubPager
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.TurnstileHost
import com.metrowin.launcher.ui.components.isWide
import com.metrowin.launcher.ui.components.pullToRefresh
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the screen knows of the fetch of the catalog that is under way, or of how the last one ended. */
private class SyncUi(val busy: Boolean = false, val done: Long = 0, val total: Long = 0, val error: FdError = FdError.None, val detail: String = "", val since: Long = 0)

/** The panels that open over the screen. */
private sealed class Sheet {
    object Filters : Sheet()
    object Sort : Sheet()
    object Status : Sheet()
    object Proxy : Sheet()
    object AddRepo : Sheet()
    class Folder(val uri: android.net.Uri, val fingerprint: String) : Sheet()
    class Metered(val policy: FdPolicy, val bytes: Long, val go: () -> Unit) : Sheet()
    class Quick(val app: FdApp) : Sheet()
    object Options : Sheet()
    object Tour : Sheet()
    object Privacy : Sheet()
    object Shizuku : Sheet()
    object Adopt : Sheet()
    object Lists : Sheet()
    object Browser : Sheet()
    object Wipe : Sheet()
    object Diag : Sheet()
    object Blog : Sheet()
    class Confirm(val bytes: Long, val go: () -> Unit) : Sheet()
    class Key(val repo: FdRepo, val shown: String) : Sheet()
    class Remove(val apps: List<FdApp>) : Sheet()
}

private const val INDEX_BYTES = 74L * 1024 * 1024

/** Runs [block] off the main thread whenever one of [keys] changes; the last result stays on screen while the next is made. */
@Composable
private fun <T> produceIO(vararg keys: Any?, wait: Long = 0, block: () -> T): State<T?> = produceState<T?>(null, *keys) {
    // A short pause while the typing goes on: a key that comes before it ends cancels this run and no query is made for it (F428, F429).
    if (wait > 0) kotlinx.coroutines.delay(wait)
    value = withContext(Dispatchers.IO) { block() }
}

@Composable
fun FdroidScreen(start: FdStart? = null) {
    val context = LocalContext.current
    val store = remember { FdStore(context) }
    FdLockGate(store) { FdroidBody(start, store) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FdroidBody(start: FdStart?, store: FdStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { FdDb.of(context) }
    val wide = isWide()
    // What the lists and the buttons need to know without a store at hand: the icons, the install buttons (F453, F500).
    androidx.compose.runtime.SideEffect { FdImages.icons = store.on(FdOption.Icons); FdTransfers.catalogOnly = store.on(FdOption.CatalogOnly) }

    var version by remember { mutableIntStateOf(0) }
    // When the mini app was left last time: the apps added after it carry "New" (FG93). It is read once and written when the screen stops.
    val since = remember { store.lastVisit }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (!store.on(FdOption.PrivateMode)) store.lastVisit = System.currentTimeMillis() }
    var query by rememberSaveable { mutableStateOf(start?.query ?: if (start?.search == true) "" else null) }
    var filter by remember { mutableStateOf(store.filter) }
    var sort by remember { mutableStateOf(store.sort) }
    var reverse by remember { mutableStateOf(store.reverse) }
    var chosen by rememberSaveable { mutableStateOf(start?.pkg) }
    // The apps of the list the page was opened from, and the pages left behind by opening a related app: kept through a turn of the screen (F120).
    var neighbors by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    var trail by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    var installed by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var system by remember { mutableStateOf<Set<String>>(emptySet()) }
    var tick by remember { mutableIntStateOf(0) }
    var favKey by rememberSaveable { mutableStateOf(start?.list?.let { "list:$it" } ?: "fav") }
    var instMode by rememberSaveable { mutableIntStateOf(0) }
    var updateAll by remember { mutableStateOf(start?.updateAll == true) }
    LaunchedEffect(start) {
        start?.let { s ->
            if (s.pkg != null) { chosen = s.pkg; neighbors = ArrayList(); trail = ArrayList() }
            if (s.query != null) query = s.query else if (s.search) query = ""
            if (s.updateAll) updateAll = true
            if (s.list != null) favKey = "list:" + s.list
        }
    }
    var favorites by remember { mutableStateOf(store.favorites().toSet()) }
    var saved by remember { mutableStateOf(store.savedFilters()) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var sync by remember { mutableStateOf(SyncUi()) }
    var latestMode by rememberSaveable { mutableIntStateOf(0) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var best by rememberSaveable { mutableStateOf(true) }
    val guide = remember { FdGuide() }
    var picking by rememberSaveable { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<String>() }
    // FD7: the place in the home list is kept when the mini app is left, and found again when it is opened.
    val homeList = rememberLazyListState(store.scroll("home").first, store.scroll("home").second)
    val resultsList = rememberLazyListState()
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { store.setScroll("home", homeList.firstVisibleItemIndex, homeList.firstVisibleItemScrollOffset) }

    fun setFilter(f: FdFilter) { filter = f; store.filter = f }

    // ---- the fetch of the catalog ----
    fun refresh(force: Boolean, confirmed: Boolean = false) {
        if (sync.busy) return
        val policy = FdNet.policy(context)
        if (!confirmed && policy != FdPolicy.Ok && store.on(FdOption.AskMetered)) { sheet = Sheet.Metered(policy, INDEX_BYTES) { refresh(force, true) }; return }
        val t0 = System.currentTimeMillis()
        sync = SyncUi(busy = true, since = t0)
        scope.launch {
            val results = withContext(Dispatchers.IO) { FdSync.refreshAll(context, force) { _, d, t -> sync = SyncUi(true, d, t, since = t0) } }
            val failed = results.firstOrNull { !it.second.ok }?.second
            sync = SyncUi(error = failed?.error ?: FdError.None, detail = failed?.detail.orEmpty())
            if (results.any { it.second.updated }) {
                FdImages.trim(context, store.imageMb); version++
                // An app of the phone that F-Droid has taken out of the catalog is told once (F493).
                val gone = withContext(Dispatchers.IO) { runCatching { FdGone.find(context, db, store) }.getOrDefault(emptyList()) }
                val sig = gone.joinToString(",") { it.first }
                if (gone.isNotEmpty() && sig != store.goneSig) MetroToast.show(context, context.resources.getQuantityString(R.plurals.fd_gone_toast, gone.size, gone.size))
                store.goneSig = sig
            }
            else if (results.any { it.second.detail == "stopped" }) MetroToast.show(context, R.string.fd_stopped)
            else if (failed == null) MetroToast.show(context, R.string.fd_up_to_date)
        }
    }
    LaunchedEffect(Unit) {
        if (!store.seen("tour") && start?.pkg == null) { store.markSeen("tour"); sheet = Sheet.Tour }
        val empty = withContext(Dispatchers.IO) { !db.hasCatalog() }
        // The first fetch waits for the user when the switch says so: nothing goes to the network before it is asked for (F326).
        if (empty && !store.on(FdOption.AskFirst)) refresh(false)
        // Opening only shows what is kept (F430): the jobs and the cleaning wait until the first screen is up, and run off the main thread.
        kotlinx.coroutines.delay(1_000)
        withContext(Dispatchers.IO) {
            FdAuto.schedule(context)
            FdBackground.schedule(context)
            FdTransfers.clean(context, store); FdTransfers.restore(context)
            FdImages.trim(context, store.imageMb)
        }
        // FD9: the language of the phone changed: the descriptions are read again at the first use, on a network that costs nothing.
        if (!empty && store.on(FdOption.LangRefresh) && FdSync.staleLanguage(context, store) && FdNet.policy(context) == FdPolicy.Ok) refresh(false, confirmed = true)
    }

    fun reload() {
        scope.launch {
            val (map, sys) = withContext(Dispatchers.IO) { runCatching { installedVersions(context) }.getOrDefault(emptyMap<String, Long>() to emptySet()) }
            installed = map; system = sys
            // A download that was handed to Android and has landed is no longer news (F172).
            FdTransfers.jobs.entries.filter { (id, j) -> j.phase == FdPhase.Done && (map[id] ?: 0L) >= j.code }.forEach { FdTransfers.dismiss(it.key) }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { reload(); FdTransfers.permissionGiven(context) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                // An app that came from here and is now gone is kept in "tried and removed", so it is not suggested again (F349).
                val gone = intent.takeIf { it.action == Intent.ACTION_PACKAGE_REMOVED && !it.getBooleanExtra(Intent.EXTRA_REPLACING, false) }?.data?.schemeSpecificPart
                if (gone != null && store.downloads().any { it.id == gone && (it.kind == "install" || it.kind == "update") && it.result == "ok" }) store.markRemoved(gone)
                reload()
            }
        }
        val intents = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REPLACED); addAction(Intent.ACTION_PACKAGE_REMOVED); addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, receiver, intents, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    // A new stage of a download is said out loud, once, for TalkBack (F405).
    val view = androidx.compose.ui.platform.LocalView.current
    val stages = FdTransfers.jobs.values.map { it.app.id to it.phase }
    val said = remember { HashMap<String, FdPhase>().apply { FdTransfers.jobs.forEach { (id, j) -> put(id, j.phase) } } }
    LaunchedEffect(stages) {
        FdTransfers.jobs.values.toList().forEach { j ->
            if (said[j.app.id] != j.phase) { said[j.app.id] = j.phase; announceText(context, j)?.let { view.announceForAccessibility(j.app.name + ". " + it) } }
        }
    }

    // ---- what is on the screen, read off the main thread ----
    val labels by produceIO(version) { db.labels("cats") to db.labels("anti") }
    val repos by produceIO(version, sheet) { db.repos() }
    val reread by produceIO(version, sync.busy) { db.needsReread() }
    val moreRepos = store.on(FdOption.MoreRepos)
    // The name of the repository next to the title when it is not only the main one (F116).
    val repoTitle = repos?.filter { it.enabled }?.joinToString(", ") { it.name }.orEmpty()
    val appTitle = stringResource(R.string.stock_fdroid).let { if (repoTitle.isEmpty() || repoTitle == "F-Droid") it else "$it · $repoTitle" }
    // The apps with the anti-features chosen in the options stay out of every list (F452).
    val hidden = if (store.on(FdOption.HideAnti)) store.hiddenAnti else emptySet()
    fun request(q: String?, f: FdFilter, s: FdSort, r: Boolean) = FdDb.Request(
        query = q?.let { FdQuery.parse(it, labels?.first.orEmpty()) }, filter = f.copy(state = FdState.Any, noAnti = f.noAnti + hidden), sort = s, reverse = r, deep = store.on(FdOption.DeepSearch),
        incompatible = store.on(FdOption.ShowIncompat), iconOnly = store.on(FdOption.IconOnly),
    )
    val all by produceIO(version, sync.busy, tick) { db.list(request(null, FdFilter(), FdSort.Updated, false)) }
    // Without a filter the list is the whole catalog already read: it is not read twice (F421).
    val plain = filter.copy(state = FdState.Any) == FdFilter()
    val narrowed by produceIO(version, filter, sync.busy, tick, plain) { if (plain) null else db.list(request(null, filter, FdSort.Updated, false)) }
    val base = remember(all, narrowed, plain, filter.state, installed) { (if (plain) all else narrowed)?.let { byState(it, filter.state, installed) } }
    val results by produceIO(version, query, filter, sort, reverse, installed, tick, wait = if (query.isNullOrBlank()) 0L else 160L) {
        query?.let { q ->
            val t = System.nanoTime()
            byState(db.list(request(q, filter, sort, reverse)), filter.state, installed).also { if (q.isNotBlank()) FdDiag.time("search", (System.nanoTime() - t) / 1_000_000, keep = false) }
        }
    }
    LaunchedEffect(all != null) { if (all != null) FdDiag.listReady() }
    // The list starts at its top when it has been read (else the skeleton rows leave it scrolled past the header).
    LaunchedEffect(base == null) { if (base != null) homeList.scrollToItem(0) }
    val ignored = remember(tick, chosen, sheet) { store.ignored() }
    val removed = remember(tick, chosen) { store.tried().toSet() }
    // The apps looked at stay in the list of the viewed (F351); the last two are shortcuts of the app in the launcher (F366, see MiniShortcuts).
    LaunchedEffect(chosen) {
        chosen?.let { store.view(it) }
    }
    fun toggleIgnored(id: String) { store.toggleIgnored(id); tick++ }
    fun toggleFavorite(id: String) { store.toggleFavorite(id); favorites = store.favorites().toSet() }
    fun askData(bytes: Long, go: () -> Unit) {
        val policy = FdNet.policy(context)
        // Only a download as big as the user said is asked about on a network that costs (F191).
        if (policy != FdPolicy.Ok && store.on(FdOption.AskMetered) && bytes >= store.bigMb * 1024L * 1024L) sheet = Sheet.Metered(policy, bytes, go)
        else if (store.on(FdOption.ConfirmInstall)) sheet = Sheet.Confirm(bytes, go)
        else go()
    }
    fun quickInstall(app: FdApp) {
        guide.require(context) { askData(app.size) { FdTransfers.start(context, app) { report(context, it) } } }
    }

    // The words of the index win; the table of the launcher fills what it does not have (F409, F414).
    val categoryNames = remember(labels) { FdNames.categories() + labels?.first.orEmpty() }
    val antiNames = remember(labels) { FdNames.anti(context) + labels?.second.orEmpty() }
    val ui = FdUi(
        installed, categoryNames, antiNames, favorites, query?.let { FdQuery.parse(it, labels?.first.orEmpty()).shown }.orEmpty(),
        system = system, ignored = ignored, density = if (store.on(FdOption.SimpleMode)) 2 else store.density, summary = store.on(FdOption.RowSummary), version = store.on(FdOption.RowVersion), size = store.on(FdOption.RowSize),
        grid = store.on(FdOption.Grid), cols = store.gridCols, swipe = store.on(FdOption.SwipeRows), simple = store.on(FdOption.SimpleMode), showAnti = store.on(FdOption.ShowAnti), onLong = { sheet = Sheet.Quick(it); store.markSeen("hint") },
        onSwipeRow = { app, right -> if (right) toggleFavorite(app.id) else toggleIgnored(app.id) }, onInstall = { quickInstall(it) }, since = since,
        repoNames = FdG2.repoNames(repos.orEmpty()),
    )
    val counts by produceIO(version, filter) { db.categoryCounts(request(null, filter.copy(state = FdState.Any), FdSort.Name, false)).sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }) }
    val licenses by produceIO(version) { db.licenseFamilies() }
    val hints by produceIO(query, wait = if (query.isNullOrBlank()) 0L else 160L) { query?.let { db.suggest(it) }.orEmpty() }

    fun open(app: FdApp, from: List<FdApp>) {
        query?.let { store.remember(it) }
        neighbors = ArrayList(from.map { it.id })
        trail = ArrayList()
        chosen = app.id
    }
    fun closeDetail() { if (trail.isNotEmpty()) { chosen = trail.last(); trail = ArrayList(trail.dropLast(1)) } else chosen = null }
    fun step(by: Int) {
        val at = neighbors.indexOf(chosen)
        if (at >= 0) neighbors.getOrNull(at + by)?.let { chosen = it }
    }
    BackHandler(enabled = query != null || category != null) { if (query != null) query = null else category = null }
    BackHandler(enabled = chosen != null) { closeDetail() }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { query = it.take(60) }
    }

    // The list on the screen as a file for a spreadsheet (F497).
    var csvApps by remember { mutableStateOf<List<FdApp>>(emptyList()) }
    // FD15: a repository in a folder of the phone; the key that signed its index is shown before it is trusted.
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch {
            val key = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    FdLocal.fingerprint(context, uri)
                }.getOrNull()
            }
            if (key != null) sheet = Sheet.Folder(uri, key) else MetroToast.show(context, R.string.fd_folder_bad)
        }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            val n = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(FdCsv.of(csvApps).toByteArray(Charsets.UTF_8)) } ?: error("no stream"); csvApps.size }.getOrNull() }
            if (n != null) MetroToast.show(context, context.getString(R.string.fd_csv_done, n)) else MetroToast.show(context, R.string.fd_csv_fail)
        }
    }

    val pageCount = if (moreRepos) 7 else 6
    val pager = rememberPagerState(initialPage = (start?.page ?: if (start?.list != null) 4 else if (store.startPage >= 0) store.startPage else store.page).coerceIn(0, pageCount - 1)) { pageCount }
    LaunchedEffect(pager.currentPage) { store.page = pager.currentPage }
    LaunchedEffect(start) { (start?.page ?: if (start?.list != null) 4 else null)?.let { if (it < pageCount) pager.scrollToPage(it) } }
    val titles = listOfNotNull(
        R.string.fd_latest, R.string.fd_categories, R.string.fd_updates, R.string.fd_installed, R.string.fd_favorites, R.string.fd_downloads, if (moreRepos) R.string.fd_repos else null,
    ).map { stringResource(it) }.toMutableList()
    // A number beside the titles that have something waiting: the updates and the downloads under way (FG25).
    val waiting = remember(all, installed, system, ignored) { updatable(all.orEmpty(), installed).count { it.id !in system && it.id !in ignored } }
    val running = FdTransfers.jobs.values.count { it.active }
    if (waiting > 0) titles[2] = titles[2] + " " + waiting
    if (running > 0) titles[5] = titles[5] + " " + running

    @Composable
    fun Detail(modifier: Modifier, inPane: Boolean) {
        val id = chosen ?: return
        FdAppPage(
            id, ui, db, store, version, onBack = { closeDetail() },
            onFavorite = { toggleFavorite(id) }, onSwipe = { step(it) }, onOther = { a -> chosen?.let { trail = ArrayList(trail + it) }; neighbors = ArrayList(); chosen = a.id },
            askData = ::askData, guide = guide, onRemove = { sheet = Sheet.Remove(listOf(it)) }, modifier = modifier, wide = inPane,
        )
    }

    // How the fetch stands: how far it is, or what went wrong and a way to try again on the spot.
    @Composable
    fun Notes() {
        val state = sync
        if (state.busy) {
            val pct = if (state.total > 0) (state.done * 100 / state.total).toInt() else 0
            if (state.total > 0) MetroProgressBar(Modifier.padding(vertical = 6.dp).testTag("fd:loading"), progress = pct / 100f) else MetroProgressBar(Modifier.padding(vertical = 6.dp).testTag("fd:loading"))
            // The band is the colour of the accent and says how far and how fast (FG23).
            val seconds = (System.currentTimeMillis() - state.since) / 1000
            PageNote(
                if (state.total > 0 && seconds >= 2 && state.done > 0) stringResource(R.string.fd_progress_speed, Formatter.formatShortFileSize(context, state.done), Formatter.formatShortFileSize(context, state.total), pct, Formatter.formatShortFileSize(context, state.done / seconds))
                else if (state.total > 0) stringResource(R.string.fd_progress, Formatter.formatShortFileSize(context, state.done), Formatter.formatShortFileSize(context, state.total), pct)
                else stringResource(R.string.fd_updating),
            )
            // The fetch can be stopped: what was fetched stays to be carried on (F431).
            MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("fd:stop")) { FdSync.stopRequested = true }
        }
        if (state.error != FdError.None) {
            PageNote(stringResource(errorRes(state.error)) + state.detail.let { if (it.isEmpty()) "" else " ($it)" })
            MetroButton(stringResource(R.string.fd_retry), Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("fd:retry")) { refresh(false) }
        }
    }

    // When the catalog is from, and a word if it is old or was read in another language.
    @Composable
    fun CatalogLine() {
        if (store.on(FdOption.PrivateMode)) PageNote(stringResource(R.string.fd_private_on))
        val main = repos?.firstOrNull { it.enabled } ?: return
        if (main.fetched > 0) MetroText(stringResource(R.string.fd_catalog, dayTime(main.fetched), all?.size ?: 0), size = 14.sp, weight = androidx.compose.ui.text.font.FontWeight.Normal, color = accentText(), maxLines = Int.MAX_VALUE)
        // The last try failed for want of a connection: a sign and the age of what is on the phone (FG99).
        if (main.fetched > 0 && sync.error in setOf(FdError.Offline, FdError.Dns, FdError.Slow)) Row(Modifier.padding(vertical = 4.dp).testTag("fd:offline"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FdOfflineMark(20.dp, FdColors.update.readable())
            MetroText(stringResource(R.string.fd_old_data, agoText(main.fetched, System.currentTimeMillis())), size = 14.sp, weight = androidx.compose.ui.text.font.FontWeight.Normal, color = FdColors.update.readable(), maxLines = Int.MAX_VALUE, modifier = Modifier.weight(1f))
        }
        val days = ((System.currentTimeMillis() - main.fetched) / 86_400_000L).toInt()
        if (main.fetched > 0 && days >= main.maxAgeDays) PageNote(stringResource(R.string.fd_stale_warn, days))
        if (FdSync.staleLanguage(context, store)) PageNote(stringResource(R.string.fd_lang_changed))
        if (reread == true) PageNote(stringResource(R.string.fd_reread))
    }

    @Composable
    fun Panel(modifier: Modifier) = FdFilterPanel(
        filter, ::setFilter, ui, counts.orEmpty(), licenses.orEmpty(), saved, { store.saveFilter(it, filter); saved = store.savedFilters() },
        { setFilter(it) }, { store.deleteFilter(it); saved = store.savedFilters() }, modifier,
    )

    @Composable
    fun pull(): Modifier = when {
        // With "one hand" a pull down opens the search, which is at the thumb, instead of reading the catalog again (FG98); the arrow turns into dots going round (FG92).
        store.on(FdOption.OneHand) -> Modifier.pullToRefresh({ query = "" }, orbit = true)
        store.on(FdOption.PullRefresh) -> Modifier.pullToRefresh({ refresh(false) }, orbit = true)
        else -> Modifier
    }

    val body: @Composable ColumnScope.() -> Unit = {
        val hasCatalog = all?.isNotEmpty() == true
        when {
            !hasCatalog && sync.busy -> Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroText(stringResource(R.string.stock_fdroid).lowercase(), size = 62.sp)
                Notes()
                PageNote(stringResource(R.string.fd_first))
            }
            !hasCatalog && all != null -> Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroText(stringResource(R.string.stock_fdroid).lowercase(), size = 62.sp)
                Notes()
                val waiting = sync.error == FdError.None && store.on(FdOption.AskFirst)
                if (sync.error == FdError.None) PageNote(stringResource(if (waiting) R.string.fd_ask_first else R.string.fd_offline))
                MetroButton(stringResource(if (waiting) R.string.fd_fetch_catalog else R.string.fd_retry), Modifier.fillMaxWidth().testTag("fd:fetch")) { refresh(false) }
            }
            query != null -> Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) {
                if (wide) Panel(Modifier.width(300.dp).padding(end = 16.dp))
                Column(Modifier.weight(1f)) {
                    MetroText(stringResource(R.string.stock_fdroid).lowercase(), size = 62.sp)
                    // Ordered by size, each row has a bar behind it as long as its part of the biggest (FG75).
                    val bars = remember(results, sort) { if (sort == FdSort.Size) FdG2.fractions(results.orEmpty().associate { it.id to it.size }) else emptyMap() }
                    SearchResults(query.orEmpty(), results, hints.orEmpty(), store, if (bars.isEmpty()) ui else ui.withExtras(bars = bars), filter, resultsList, { query = it }, { setFilter(FdFilter()) }, { app, list -> open(app, list) }, all.orEmpty(),
                        { setFilter(filter.copy(categories = filter.categories + it)) }, { name -> query = "by:" + FdText.fold(name).split(' ').filter { it.length >= 2 }.maxByOrNull { it.length }.orEmpty() }, { store.set(FdOption.Grid, !ui.grid); tick++ }, ::setFilter)
                }
            }
            else -> HubPager(appTitle, titles, pager) { page ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                    Notes()
                    when (page) {
                        0 -> Column(pull()) {
                            CatalogLine()
                            var hint by remember { mutableStateOf(!store.seen("hint")) }
                            if (hint) { PageNote(stringResource(R.string.fd_hint_long)); LaunchedEffect(Unit) { store.markSeen("hint") } }
                            FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(R.string.fd_new, R.string.fd_recent, R.string.fd_foryou, R.string.fd_stale).forEachIndexed { i, label -> FdChip(stringResource(label), latestMode == i, "fd:latest:$i") { latestMode = i } }
                                FdChip(stringResource(if (ui.grid) R.string.fd_v_list else R.string.fd_v_grid), ui.grid, "fd:view") { store.set(FdOption.Grid, !ui.grid); tick++ }
                            }
                            FdFilterSummary(filter, ui, { setFilter(FdFilter()) }, onChange = ::setFilter)
                            val shown = remember(base, all, latestMode, installed, ignored) {
                                val b = base.orEmpty()
                                when (latestMode) {
                                    0 -> b.filter { it.id !in ignored }.sortedByDescending { it.added }.take(200)
                                    1 -> b.filter { it.id !in ignored }.sortedByDescending { it.updated }.take(200)
                                    2 -> forYou(all.orEmpty().filter { it.id !in ignored && it.id !in removed }, installed)
                                    else -> b.filter { yearsSince(it.updated, System.currentTimeMillis()) > 0 }.sortedBy { it.updated }.take(200)
                                }
                            }
                            // The headings of the days are words (today, yesterday, this week), then months (FG41).
                            val (sToday, sYesterday, sWeek) = Triple(stringResource(R.string.fd_day_today), stringResource(R.string.fd_day_yesterday), stringResource(R.string.fd_day_week))
                            val items = remember(shown, latestMode, sToday) {
                                val now = System.currentTimeMillis()
                                sectioned(shown, if (latestMode == 0) FdSort.Added else if (latestMode == 1) FdSort.Updated else FdSort.Relevance) { ms ->
                                    when (FdStyle.day(ms, now)) { FdStyle.Day.Today -> sToday; FdStyle.Day.Yesterday -> sYesterday; FdStyle.Day.Week -> sWeek; else -> FdStyle.month(ms) }
                                }
                            }
                            // The app of the day and two rows of icons come before the list, when nothing narrows it (FG39, FG40); "for you" says why (FG42).
                            val fresh = remember(base, ignored) { base.orEmpty().filter { it.id !in ignored }.let { b -> b.sortedByDescending { it.added }.take(14) to b.sortedByDescending { it.updated }.take(14) } }
                            val star = remember(fresh) { ofTheDay(fresh.first, System.currentTimeMillis()) }
                            val reasons = remember(shown, installed, latestMode) { if (latestMode == 2) reasonsFor(shown, all.orEmpty(), installed) else emptyMap() }
                            FdList(items, if (latestMode == 2) ui.withWhy(reasons) else ui, { open(it, shown) }, Modifier.weight(1f, fill = false), homeList, empty = stringResource(if (latestMode == 2) R.string.fd_foryou_empty else R.string.fd_no_results), loading = base == null, emptyGlyph = "☆", header = {
                                if (latestMode <= 1 && !filter.active && base != null) {
                                    star?.let { FdAppOfTheDay(it) { a -> open(a, fresh.first) } }
                                    FdCarousel(stringResource(R.string.fd_car_added), fresh.first, "fd:car:added") { a -> open(a, fresh.first) }
                                    FdCarousel(stringResource(R.string.fd_car_updated), fresh.second, "fd:car:updated") { a -> open(a, fresh.second) }
                                }
                            })
                        }
                        1 -> Categories(category, base.orEmpty(), counts.orEmpty(), ui, best, { best = it }, { category = it }, { app, list -> open(app, list) })
                        2 -> Column(pull()) {
                            FdFilterSummary(filter, ui, { setFilter(FdFilter()) }, onChange = ::setFilter)
                            FdUpdatesPage(base, installed, system, ui, db, store, version, tick, updateAll, { updateAll = false }, guide, ::askData, { app, list -> open(app, list) }, { tick++ })
                        }
                        3 -> {
                            val list = remember(base, installed) { base.orEmpty().filter { it.id in installed }.sortedBy { FdText.fold(it.name) } }
                            FdFilterSummary(filter, ui, { setFilter(FdFilter()) }, onChange = ::setFilter)
                            Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FdChip(stringResource(R.string.fd_up_select), picking, "fd:inst:select") { picking = !picking; if (!picking) picked.clear() }
                                if (picking && picked.isNotEmpty()) FdChip(stringResource(R.string.fd_un_selected, picked.size), false, "fd:inst:remove") { sheet = Sheet.Remove(list.filter { it.id in picked && it.id !in system }) }
                                if (store.on(FdOption.Adopt)) FdChip(stringResource(R.string.fd_adopt_title), false, "fd:inst:adopt") { sheet = Sheet.Adopt }
                            }
                            val pickUi = ui.picking(picking, picked.toSet()) { a -> if (a.id in picked) picked.remove(a.id) else if (a.id !in system) picked.add(a.id) }.withExtras(health = true)
                            FdInstalledList(list, all.orEmpty(), pickUi, store, db, instMode, { instMode = it }, { app, l -> open(app, l) }, { tick++ })
                        }
                        4 -> FdFavoritesPage(store, ui, db, all.orEmpty(), favKey, { favKey = it }, { favorites = store.favorites().toSet(); tick++ }, { app, list -> open(app, list) }) { sheet = Sheet.Lists }
                        5 -> FdDownloadsPage(store, ui, { id -> chosen = id; neighbors = ArrayList(); trail = ArrayList() }, version, guide)
                        else -> FdReposPage(
                            repos.orEmpty(),
                            onToggle = { r ->
                                scope.launch {
                                    withContext(Dispatchers.IO) { db.setEnabled(r.id, !r.enabled) }
                                    version++
                                    if (!r.enabled && r.apps == 0) {
                                        sync = SyncUi(busy = true)
                                        val o = withContext(Dispatchers.IO) { FdSync.refresh(context, db.repo(r.id) ?: r) { d, t -> sync = SyncUi(true, d, t) } }
                                        sync = SyncUi(error = o.error, detail = o.detail)
                                        version++
                                    }
                                }
                            },
                            onMove = { r, up -> scope.launch { withContext(Dispatchers.IO) { db.move(r.id, up) }; version++ } },
                            onRemove = { r ->
                                if (FdLocal.isLocal(r.url) && !r.builtin) runCatching { context.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(r.url), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                                scope.launch { withContext(Dispatchers.IO) { db.removeRepo(r.id) }; version++ }
                            },
                            onAdd = { sheet = Sheet.AddRepo },
                            onAddFolder = { runCatching { folder.launch(null) } },
                        )
                    }
                }
            }
        }
        // The field of the search sits above the bar, lifted by the keyboard.
        query?.let { text ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp).imePadding(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MetroText("⌕", size = 24.sp, color = LocalAccent.current, maxLines = 1)
                Box(Modifier.weight(1f)) { MetroTextField(text, { query = it.take(60) }, stringResource(R.string.fd_search_hint), Modifier.testTag("fd:search")) }
                val speech = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                if (speech.resolveActivity(context.packageManager) != null) FdChip(stringResource(R.string.fd_voice), false, "fd:voice") { runCatching { voice.launch(speech) } }
            }
        }
    }

    val bar: @Composable () -> Unit = {
        AppBar(
            listOf(
                AppBarItem(Mark.Search, stringResource(R.string.fd_search)) { query = if (query == null) "" else null }.marked(query != null),
                AppBarItem(Mark.Refresh, stringResource(R.string.fd_refresh)) { refresh(false) },
                AppBarItem(Mark.Sort, stringResource(R.string.fd_sort)) { sheet = Sheet.Sort },
                AppBarItem(Mark.Menu, stringResource(R.string.fd_filter)) { sheet = Sheet.Filters }.marked(filter.active),
            ),
            menu = listOf(
                AppBarItem("", stringResource(R.string.fd_status)) { sheet = Sheet.Status },
                AppBarItem("", stringResource(R.string.fd_diag_title)) { sheet = Sheet.Diag },
                AppBarItem("", stringResource(R.string.fd_csv_export)) { csvApps = (if (query != null) results else base).orEmpty(); csv.launch("fdroid-list.csv") },
                AppBarItem("", stringResource(R.string.fd_blog_menu)) { sheet = Sheet.Blog },
                AppBarItem("", stringResource(R.string.fd_full_update)) { refresh(true) },
                AppBarItem("", stringResource(R.string.fd_options)) { sheet = Sheet.Options },
                AppBarItem("", stringResource(R.string.fd_l_manage)) { sheet = Sheet.Lists },
                AppBarItem("", stringResource(R.string.fd_priv_title)) { sheet = Sheet.Privacy },
                AppBarItem("", stringResource(R.string.fd_browser_title)) { sheet = Sheet.Browser },
                AppBarItem("", stringResource(R.string.fd_wipe_title)) { sheet = Sheet.Wipe },
                AppBarItem("", stringResource(R.string.fd_sz_title)) { sheet = Sheet.Shizuku },
                AppBarItem("", stringResource(R.string.fd_report_app)) { openUrl(context, "https://gitlab.com/fdroid/rfp/-/issues") },
                AppBarItem("", stringResource(R.string.fd_surprise)) {
                    val pool = base.orEmpty().filter { it.id !in installed && it.id !in ignored && it.id !in removed && it.compat.isEmpty() }
                    if (pool.isEmpty()) MetroToast.show(context, R.string.fd_no_results) else open(pool.random(), emptyList())
                },
            ),
        )
    }

    // Keys for a keyboard on a tablet (F123): / or Ctrl+F search, Esc back, Alt+arrows the app before or after, Ctrl+R refresh.
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val keys = Modifier.focusRequester(focus).focusable().onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when {
            e.key == Key.Escape && chosen != null -> { closeDetail(); true }
            e.key == Key.Escape && query != null -> { query = null; true }
            (e.key == Key.F && e.isCtrlPressed) || (e.key == Key.Slash && query == null && chosen == null) -> { query = query ?: ""; true }
            e.key == Key.DirectionLeft && e.isAltPressed && chosen != null -> { step(-1); true }
            e.key == Key.DirectionRight && e.isAltPressed && chosen != null -> { step(1); true }
            e.key == Key.R && e.isCtrlPressed -> { refresh(false); true }
            else -> false
        }
    }
    if (wide) {
        MiniFrame(keys, ime = true, panes = true) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.weight(if (chosen != null) 0.45f else 1f).fillMaxSize()) { body() }
                if (chosen != null) Detail(Modifier.weight(0.55f), true)
            }
            bar()
        }
    } else {
        Box(Modifier.fillMaxSize().then(keys)) {
            MiniFrame(ime = true) { Column(Modifier.weight(1f)) { body() }; bar() }
            TurnstileHost(show = chosen != null, Modifier.fillMaxSize()) { MiniFrame { Detail(Modifier.weight(1f), false) } }
        }
    }

    FdGuideHost(guide)
    when (val s = sheet) {
        Sheet.Filters -> FdFullPage(stringResource(R.string.fd_filter), (if (query != null) results else base)?.let { stringResource(R.string.fd_f_show, it.size) } ?: stringResource(R.string.fd_close), { sheet = null }) { Panel(Modifier.fillMaxSize()) }
        Sheet.Sort -> FdSortSheet(if (query == null && sort == FdSort.Relevance) FdSort.Name else sort, reverse, query != null, { sort = it; store.sort = it }, { reverse = !reverse; store.reverse = reverse }, { sheet = null })
        Sheet.Status -> FdStatusSheet(
            repos.orEmpty(), all?.size ?: 0, store,
            onFull = { refresh(true) }, onClear = { scope.launch { withContext(Dispatchers.IO) { db.clear() }; version++ } },
            onProxy = { sheet = Sheet.Proxy }, onImages = {}, onKey = { r, shown -> sheet = Sheet.Key(r, shown) }, onClose = { sheet = null },
        )
        Sheet.Proxy -> FdProxySheet(store) { sheet = null }
        Sheet.AddRepo -> FdAddRepoSheet(
            onAdd = { name, url, key ->
                val problem = repoProblem(name, url, key)
                if (problem != null) return@FdAddRepoSheet context.getString(problem)
                val clean = key.replace(":", "").replace(" ", "")
                val id = runCatching { db.addRepo(name.trim(), url.trim(), clean) }.getOrNull() ?: return@FdAddRepoSheet context.getString(R.string.fd_repo_bad_url)
                version++
                scope.launch { withContext(Dispatchers.IO) { db.repo(id)?.let { FdSync.refresh(context, it) } }; version++ }
                null
            },
            onClose = { sheet = null },
        )
        is Sheet.Folder -> FdFolderSheet(FdLocal.nameOf(s.uri), s.fingerprint, {
            val id = runCatching { db.addRepo(FdLocal.nameOf(s.uri), s.uri.toString(), s.fingerprint) }.getOrNull()
            version++
            if (id != null) scope.launch { withContext(Dispatchers.IO) { db.repo(id)?.let { FdSync.refresh(context, it) } }; version++ }
        }) { sheet = null }
        is Sheet.Metered -> FdMeteredSheet(s.policy, s.bytes, s.go) { sheet = null }
        is Sheet.Quick -> FdQuickSheet(
            s.app, ui, store, { toggleFavorite(s.app.id) }, { toggleIgnored(s.app.id) }, { quickInstall(s.app) }, { open(s.app, emptyList()) }, { sheet = null },
        )
        Sheet.Options -> FdOptionsSheet(store, { tick++ }, { sheet = Sheet.Tour }) { sheet = null }
        Sheet.Tour -> FdTourSheet { sheet = null }
        Sheet.Privacy -> FdPrivacySheet(store) { sheet = null }
        Sheet.Shizuku -> FdShizukuSheet(store) { sheet = null }
        Sheet.Adopt -> FdAdoptSheet(all.orEmpty(), installed, system, FdShizuku.tools(context, store), { app -> open(app, emptyList()) }) { sheet = null }
        is Sheet.Key -> FdKeySheet(s.repo, s.shown, store.on(FdOption.KeyRotation), {
            scope.launch { withContext(Dispatchers.IO) { db.pin(s.repo.id, s.shown) }; version++; refresh(true) }
        }) { sheet = null }
        Sheet.Lists -> FdListsSheet(store, all.orEmpty(), installed, system, guide, ::askData, { favorites = store.favorites().toSet(); tick++ }) { sheet = null }
        Sheet.Browser -> FdBrowserSheet(store) { sheet = null }
        Sheet.Diag -> FdDiagSheet(store) { sheet = null }
        Sheet.Blog -> FdBlogSheet { sheet = null }
        is Sheet.Confirm -> FdConfirmInstallSheet(s.bytes, s.go) { sheet = null }
        Sheet.Wipe -> FdWipeSheet({ favorites = emptySet(); filter = FdFilter(); saved = emptyMap(); version++; tick++ }) { sheet = null }
        is Sheet.Remove -> FdUninstallSheet(s.apps, store, { picked.clear(); picking = false; reload(); tick++ }) { sheet = null }
        null -> Unit
    }
}

private fun dayTime(ms: Long): String = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(ms))

/** What is installed on the phone, by package: the version code of each. */
private fun installedVersions(context: Context): Pair<Map<String, Long>, Set<String>> {
    val all = context.packageManager.getInstalledPackages(0)
    // An app that comes with the phone is shown but is not installed from here (F179).
    return all.associate { it.packageName to PackageInfoCompat.getLongVersionCode(it) } to all.filter { it.applicationInfo?.let { a -> a.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0 && a.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0 } == true }.map { it.packageName }.toSet()
}

/** The page of the categories: the list of them with how many apps each holds (and "all"), or one category, with the best apps first (F77, F78). */
@Composable
private fun Categories(
    category: String?, base: List<FdApp>, counts: List<Pair<String, Int>>, ui: FdUi, best: Boolean, onBest: (Boolean) -> Unit, onCategory: (String?) -> Unit, onApp: (FdApp, List<FdApp>) -> Unit,
) {
    if (category != null) {
        val list = remember(base, category, best) {
            val inside = if (category.isEmpty()) base else base.filter { category in it.categories }
            // "Best": free of anti-features and kept up to date; F-Droid has no stars to count, so this is what it can say.
            if (best) inside.sortedWith(compareBy<FdApp> { it.anti.isNotEmpty() }.thenByDescending { it.updated }) else inside.sortedBy { FdText.fold(it.name) }
        }
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FdChip(stringResource(R.string.fd_cat_best), best, "fd:cat:best") { onBest(true) }
            FdChip(stringResource(R.string.fd_s_name), !best, "fd:cat:name") { onBest(false) }
        }
        FdList(sectioned(list, if (best) FdSort.Relevance else FdSort.Name, ::dayText), ui, { onApp(it, list) }, Modifier, rail = !best)
        return
    }
    FdCategoryTiles(counts, base.size, remember(base) { newestByCategory(base) }, ui, onCategory)
}

/** The search: the recent searches and hints before there is a word, then the count and the apps found (F46, F47, F69). */
@Composable
private fun ColumnScope.SearchResults(
    text: String, results: List<FdApp>?, hints: List<String>, store: FdStore, ui: FdUi, filter: FdFilter, state: LazyListState,
    onQuery: (String) -> Unit, onReset: () -> Unit, onApp: (FdApp, List<FdApp>) -> Unit, catalog: List<FdApp>, onCategory: (String) -> Unit, onAuthor: (String) -> Unit, onView: () -> Unit, onFilter: (FdFilter) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var cleared by remember { mutableIntStateOf(0) }
    val history = remember(cleared, text) { if (store.on(FdOption.SearchHistory)) store.history() else emptyList() }
    FdFilterSummary(filter, ui, onReset, onChange = onFilter)
    if (text.trim().length < FdQuery.MIN && !filter.active) {
        if (history.isNotEmpty()) {
            PageNote(stringResource(R.string.fd_history), Modifier.padding(top = 8.dp))
            history.forEach { h -> MetroText(h, size = 20.sp, maxLines = 1, modifier = Modifier.fillMaxWidth().metroPress(onClick = { onQuery(h) }).padding(vertical = 8.dp)) }
            FdChip(stringResource(R.string.fd_history_clear), false, "fd:history:clear") { store.clearHistory(); cleared++ }
        } else PageNote(stringResource(R.string.fd_search_help), Modifier.padding(top = 8.dp))
        // The apps looked at last come first when nothing is typed yet (F352).
        val viewed = remember(cleared, catalog) { store.viewed().take(5).mapNotNull { id -> catalog.firstOrNull { it.id == id } } }
        if (viewed.isNotEmpty()) {
            PageNote(stringResource(R.string.fd_l_viewed), Modifier.padding(top = 8.dp))
            viewed.forEach { FdRow(it, ui, false) { a -> onApp(a, viewed) } }
        }
        return
    }
    if (hints.isNotEmpty()) FlowRowHints(hints, onQuery)
    val list = results.orEmpty()
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        PageNote(pluralStringResource(R.plurals.fd_results, list.size, list.size), Modifier.weight(1f).testTag("fd:count"))
        FdChip(stringResource(if (ui.grid) R.string.fd_v_list else R.string.fd_v_grid), ui.grid, "fd:view") { onView() }
        if (list.size > 12) MetroText(stringResource(R.string.fd_top), size = 14.sp, color = accentText(), maxLines = 1, modifier = Modifier.metroPress(onClick = { scope.launch { state.animateScrollToItem(0) } }).padding(8.dp))
    }
    // The categories and the developers the words name come first, then the apps (FG30).
    FdList(list.map { FdItem.Row(it) }, ui, { onApp(it, list) }, Modifier.weight(1f), state, empty = stringResource(R.string.fd_no_results), loading = results == null, emptyGlyph = "⌕", header = { FdSearchGroups(ui.marks, ui, list, onCategory, onAuthor) })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowHints(hints: List<String>, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        hints.take(4).forEachIndexed { i, h -> FdChip("⌕ " + h, false, "fd:hint:$i") { onPick(h) } }
    }
}
