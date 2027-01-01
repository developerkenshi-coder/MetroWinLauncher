package com.metrowin.launcher.photos

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import com.metrowin.launcher.ui.anim.turnToPage
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import com.metrowin.launcher.ui.tablet.tabletWide
import com.metrowin.launcher.ui.pages.PermissionAsk
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.theme.LocalAccent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import com.metrowin.launcher.ui.theme.pageBackground
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.ChoiceRow
import com.metrowin.launcher.ui.components.HubPager
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.PageSwitch
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val SIDE = 24.dp

/** What the hub asks of the activity: the things that need the system (the share sheet, the dialogs that mark, the picker of files). Do nothing by default, for the tests. */
class PhotoActions(
    val share: (List<Photo>) -> Unit = {},
    val delete: (List<Photo>) -> Unit = {},
    val favorite: (List<Photo>, Boolean) -> Unit = { _, _ -> },
    /** Reads the next page of pictures; null when there is no more. */
    val loadMore: (() -> Unit)? = null,
    val partial: Boolean = false,
    val selectMore: () -> Unit = {},
    /** Opens the system picker of photos; what is chosen is copied into the album with this id. */
    val pickInto: (String) -> Unit = {},
    /** Saves the trash and the vault in a file the person picks, sealed with the passphrase; and puts such a file back. */
    val backup: (String) -> Unit = {},
    val restoreBackup: (String) -> Unit = {},
    /** Opens the camera to take a picture (false) or a video (true) straight into the vault. */
    val shootToVault: (Boolean) -> Unit = {},
    /** Scans the pictures for similar ones and places (asks to see the location of the pictures first, on Android 10 and later). */
    val scan: (List<Photo>) -> Unit = {},
    val allowLocation: () -> Unit = {},
)

@Composable
fun rememberPhotoPrefs(): PhotoPrefs {
    val context = LocalContext.current
    return remember { PhotoPrefs(context) }
}

private enum class Page { Albums, Date, Favorites, Memories, Duplicates, Bursts }

/** The pages that take the place of the hub (they turn in as a page of Windows Phone does). */
private enum class SubPage { Import, Folders, Trash, Vault, Clean, Similar, Places, Swipe, Limbo, LimboSwipe, Quality, Revisit, Mirror }

private sealed interface Naming {
    class New(val kind: AlbumKind) : Naming
    class Rename(val album: HubAlbum) : Naming
}

/** The passphrase being asked, and for what. */
private enum class Pass { Backup, Restore }

/** What the album chosen in the box of albums is for. */
private sealed interface Target {
    class Photos(val photos: List<Photo>) : Target
    object Cloud : Target
}

private fun monthName(month: Int): String = java.time.Month.of(month).getDisplayName(TextStyle.FULL, Locale.getDefault())

/** The filter of the hub: everything, only pictures, only videos, only GIFs. */
@Composable
private fun CategoryRow(prefs: PhotoPrefs) {
    val labels = listOf(R.string.hf_cat_all, R.string.hf_cat_photos, R.string.hf_cat_videos, R.string.hf_cat_gifs).map { stringResource(it) }
    ChoiceRow(labels, prefs.category.ordinal, { prefs.category = PhotoCategory.entries[it] }, Modifier.padding(horizontal = SIDE).padding(bottom = 6.dp).testTag("photos:category"))
}

/**
 * The Photo hub: the title, a pivot with the pages (albums, date, favourites, and when there are some memories and duplicates) and a grid of
 * small pictures on each. [photos] is null while they are being read; with [needsPermission] the page asks for the access instead. A tap
 * opens the picture in the viewer, which grows out of the small picture ([onOpen] gets where that was, in window pixels); a long press picks
 * pictures to share, mark or delete ([actions]: the activity does it, through the dialogs of Android). The "…" menu leads to the albums of the hub,
 * the import of albums of other apps, the folders left out, the trash and the vault ([hub] keeps them).
 */
@Composable
fun PhotosScreen(
    photos: List<Photo>?,
    needsPermission: Boolean,
    onAllow: () -> Unit,
    onOpen: (Photo, Rect) -> Unit,
    prefs: PhotoPrefs = rememberPhotoPrefs(),
    actions: PhotoActions = PhotoActions(),
    today: LocalDate = LocalDate.now(),
    hub: PhotoHub = rememberPhotoHub(),
) {
    // The open album is kept here, not in the page: the pager drops the page that is swiped away.
    var album by rememberSaveable { mutableStateOf(if (prefs[PhotoOption.RememberPlace]) prefs.lastAlbum else null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var options by rememberSaveable { mutableStateOf(false) }
    var sub by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf<Naming?>(null) }
    var target by remember { mutableStateOf<Target?>(null) }
    var commands by remember { mutableStateOf<HubAlbum?>(null) }
    var moreItems by remember { mutableStateOf<List<BarItem>?>(null) }   // the commands of the picked pictures that do not fit in the bar
    var forgetting by remember { mutableStateOf<HubAlbum?>(null) }
    var noting by remember { mutableStateOf<HubAlbum?>(null) }
    var merging by remember { mutableStateOf<HubAlbum?>(null) }
    var asking by remember { mutableStateOf<Pass?>(null) }
    var smartBox by remember { mutableStateOf(false) }
    var trimming by remember { mutableStateOf<Photo?>(null) }
    var editingVideo by remember { mutableStateOf<Photo?>(null) }
    val selection = remember { Selection() }
    var comparing by remember { mutableStateOf<Pair<Photo, Photo>?>(null) }
    var collaging by remember { mutableStateOf<List<Photo>?>(null) }
    var scanning by remember { mutableStateOf<List<Photo>?>(null) }
    var gifing by remember { mutableStateOf<List<Photo>?>(null) }
    var framing by remember { mutableStateOf<Photo?>(null) }
    var dating by remember { mutableStateOf<List<Photo>?>(null) }
    var tagging by remember { mutableStateOf<List<Photo>?>(null) }
    var booking by remember { mutableStateOf<Pair<String, List<Photo>>?>(null) }
    val context = LocalContext.current
    val subPage = sub?.let { name -> runCatching { SubPage.valueOf(name) }.getOrNull() }
    BackHandler(enabled = album != null) { album = null }
    BackHandler(enabled = searching) { prefs.searched(query); searching = false; query = "" }
    BackHandler(enabled = selection.mode) { selection.clear() }

    // The lists of the pages are made once. Up to a few hundred pictures it is done on the spot; with more it is done on another thread, and the page keeps the lists it has until the new ones are ready.
    val category = prefs.category
    val memoriesOn = prefs[PhotoOption.Memories]
    val duplicatesOn = prefs[PhotoOption.Duplicates]
    val cameraFirst = prefs[PhotoOption.CameraFirst]
    val granularity = prefs.granularity
    val albumSort = prefs.albumSort
    val burstsOn = prefs[PhotoOption.Bursts]
    val burstGap = prefs.burstGap.toLong()
    val weekMemories = prefs[PhotoOption.WeekMemories]
    // The words of the main colour of each picture the scan has seen, in English and in the language of the phone, so that "red" or "rosso" finds red pictures.
    val colors = hub.scanned?.colors.orEmpty()
    val colorWords = remember(colors, hub.tags) {
        val fromColor = colors.mapValues { (_, i) -> "${PhotoColors.NAMES.getOrElse(i) { "" }} ${context.getString(colorLabel(i))}" }
        // The labels put by hand are words of the search too.
        (fromColor.keys + hub.tags.keys).associateWith { k -> "${fromColor[k].orEmpty()} ${hub.tags[k].orEmpty().joinToString(" ")}" }
    }
    LaunchedEffect(searching) { if (searching) photos?.let { hub.loadScan(it) } }
    val derived: Derived? = if (photos == null) null else if (photos.size <= PhotoPaging.SYNC_MAX) {
        remember(photos, hub.excluded, hub.albums, category, query, today, memoriesOn, duplicatesOn, cameraFirst, granularity, albumSort, colorWords, burstsOn, burstGap, weekMemories) {
            derive(photos, hub.excluded, hub.albums, category, query, today, memoriesOn, duplicatesOn, cameraFirst, granularity, albumSort, colorWords, burstsOn, burstGap, weekMemories, ::monthName)
        }
    } else {
        val made by produceState<Derived?>(null, photos, hub.excluded, hub.albums, category, query, today, memoriesOn, duplicatesOn, cameraFirst, granularity, albumSort, colorWords, burstsOn, burstGap, weekMemories) {
            value = withContext(Dispatchers.Default) { derive(photos, hub.excluded, hub.albums, category, query, today, memoriesOn, duplicatesOn, cameraFirst, granularity, albumSort, colorWords, burstsOn, burstGap, weekMemories, ::monthName) }
        }
        made
    }
    LaunchedEffect(photos) { photos?.let(hub::reconcile) }
    LaunchedEffect(subPage) {
        hub.onVaultPage = subPage == SubPage.Vault
        if (subPage == SubPage.Trash) hub.refreshTrash()
        if (subPage != SubPage.Vault) hub.lock()
    }
    val memories = derived?.memories.orEmpty()
    val bursts = derived?.bursts.orEmpty()
    val duplicates = derived?.duplicates.orEmpty()
    val pages = buildList { add(Page.Albums); add(Page.Date); add(Page.Favorites); if (memories.isNotEmpty()) add(Page.Memories); if (duplicates.isNotEmpty()) add(Page.Duplicates); if (bursts.isNotEmpty()) add(Page.Bursts) }
    val titles = pages.map {
        when (it) {
            Page.Albums -> stringResource(R.string.photos_albums); Page.Date -> stringResource(R.string.photos_date); Page.Favorites -> stringResource(R.string.photos_favorites)
            Page.Memories -> stringResource(R.string.ph_memories); Page.Duplicates -> stringResource(R.string.ph_duplicates); Page.Bursts -> stringResource(R.string.ph_bursts)
        }
    }
    val pager = rememberPagerState(if (prefs[PhotoOption.RememberPlace]) prefs.lastPage.coerceIn(0, pages.lastIndex) else 0) { pages.size }
    // Where the hub was left is kept, so that it opens there again.
    LaunchedEffect(pager.currentPage, album) { if (prefs[PhotoOption.RememberPlace]) { prefs.lastPage = pager.currentPage; prefs.lastAlbum = album } }
    val ctx = GridContext(prefs, selection, onOpen)
    val picked = remember(photos, selection.ids) { photos.orEmpty().filter { it.key in selection.ids } }
    val mine = album?.takeIf { it.startsWith("hub:") }?.let { key -> hub.albums.firstOrNull { it.id == key.removePrefix("hub:") } }
    // A folder of the phone, or an album of the hub that follows exactly one folder, can have a tile of its own on Start: the MediaStore number of the folder and its name.
    val pinTarget: Pair<String, String>? = run {
        val d = derived ?: return@run null
        val folder = d.folders.firstOrNull { it.key == album }
        val list = when {
            folder != null -> folder.photos
            mine != null && mine.follows.size == 1 && mine.members.isEmpty() && mine.smart == null -> d.albumPhotos[mine.id]
            else -> null
        }
        list?.firstOrNull { it.bucketId != 0L }?.let { it.bucketId.toString() to (mine?.name ?: folder?.name.orEmpty()) }
    }

    fun said(text: String) = MetroToast.show(context, text)
    fun addTo(into: HubAlbum, list: List<Photo>) {
        hub.addTo(into.id, list)
        said(context.resources.getQuantityString(R.plurals.hf_added_to, list.size, list.size, into.name))
        selection.clear()
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Beside the viewer the hub has only part of the window: the albums column would leave the pictures a sliver.
        val roomy = maxWidth >= 600.dp
        PageSwitch(
            subPage, onBack = { sub = null },
            list = {
                val latest = remember(photos, hub.excluded) { photos?.let { list -> Folders.visible(list, hub.excluded).filter { !it.video }.maxByOrNull { it.takenAt } } }
                MiniFrame(panes = tabletWide(), backdrop = {
                    val page = LocalMetroColors.current.background
                    val image = latest?.takeIf { prefs[PhotoOption.Backdrop] }?.let { PhotoThumbs.load(it) }
                    pageBackground().then(if (image == null) Modifier else Modifier.drawBehind {
                        // Cut to the width, faded into the page so that the title and the pictures stay readable.
                        val height = (size.width * 0.75f).toInt()
                        val cut = minOf(image.width, image.height * 4 / 3)
                        drawImage(image, srcOffset = IntOffset((image.width - cut) / 2, 0), srcSize = IntSize(cut, minOf(image.height, cut * 3 / 4)), dstSize = IntSize(size.width.toInt(), height), alpha = 0.3f)
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, page), endY = height.toFloat()), size = size.copy(height = height.toFloat()))
                    })
                }) {
                    // A wide tablet keeps the albums at the side; the first page is then the dense grid of everything, or of the album picked.
                    val tree = tabletWide() && roomy && !needsPermission && derived != null
                    val turn = rememberCoroutineScope()
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                    if (tree) derived?.let { d ->
                        Box(Modifier.width(300.dp).fillMaxHeight().padding(top = 8.dp).testTag("photos:tree")) {
                            AlbumsPage(
                                d, null, ctx, hub, onAlbum = { album = it; turn.launch { pager.turnToPage(pages.indexOf(Page.Albums).coerceAtLeast(0)) } },
                                onNew = { naming = Naming.New(AlbumKind.Album) }, onMenu = { commands = it }, onPick = { actions.pickInto(it.id) },
                            )
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                    HubPager(
                        stringResource(R.string.stock_photohub), titles, pager,
                        userScrollEnabled = !needsPermission && photos != null, titleTag = "photos:title", pagerTag = "photos:pager",
                    ) { page ->
                        when {
                            // Only on the first page: the next one peeks in at the edge and would ask twice.
                            needsPermission -> if (page == 0) PermissionAsk(stringResource(R.string.photos_allow_why), "photos:allow", onAllow, Modifier.padding(horizontal = SIDE).testTag("photos:permission"))
                            derived == null -> Loading("photos:loading")
                            else -> when (pages.getOrElse(page) { Page.Albums }) {
                                Page.Albums -> if (tree && album == null) PhotoList(photos.orEmpty(), ctx, "photos:everything") else AlbumsPage(
                                    derived, album, ctx, hub, onAlbum = { album = it }, onNew = { naming = Naming.New(AlbumKind.Album) }, onMenu = { commands = it },
                                    onPick = { actions.pickInto(it.id) },
                                )
                                Page.Date -> Column(Modifier.fillMaxSize()) { CategoryRow(prefs); Box(Modifier.weight(1f)) { DatePage(derived.sections, ctx) } }
                                Page.Favorites -> Column(Modifier.fillMaxSize()) { CategoryRow(prefs); Box(Modifier.weight(1f)) { PhotoList(derived.favorites, ctx, "photos:favorites") } }
                                Page.Memories -> MemoriesPage(memories, ctx)
                                Page.Duplicates -> DuplicatesPage(duplicates, ctx)
                                Page.Bursts -> BurstsPage(bursts, ctx, hub.scanned, onKeepBest = { hub.delete(it) })
                            }
                        }
                    }
                    }
                    }
                    if (!needsPermission && photos != null) {
                        if (actions.partial) Notice(stringResource(R.string.ph_partial), stringResource(R.string.ph_partial_more), onAction = actions.selectMore)
                        actions.loadMore?.let { more -> Notice(stringResource(R.string.ph_more_note, photos.size), stringResource(R.string.ph_more), onAction = more) }
                        if (hub.justTrashed.isNotEmpty()) {
                            // Seconds to change one's mind; the trash of the hub keeps them for a month in any case.
                            LaunchedEffect(hub.justTrashed) { delay(8_000); hub.justTrashed = emptyList() }
                            Notice(
                                context.resources.getQuantityString(R.plurals.ph_trashed, hub.justTrashed.size, hub.justTrashed.size) + " · " + android.text.format.Formatter.formatShortFileSize(context, hub.justTrashed.sumOf { it.bytes }), stringResource(R.string.ph_undo),
                                onAction = { hub.restore(hub.justTrashed) },
                            )
                        }
                        hub.justMoved?.let { moved ->
                            LaunchedEffect(moved) { delay(8_000); hub.justMoved = null }
                            Notice(stringResource(R.string.hf_moved, moved.shifts.size), stringResource(R.string.ph_undo), onAction = hub::undoMove)
                        }
                        if (searching) MetroTextField(query, { query = it }, stringResource(R.string.ph_search_hint), Modifier.padding(horizontal = SIDE, vertical = 6.dp).testTag("photos:search"))
                        // Nothing typed yet: the last searches and the most used labels, one touch each.
                        if (searching && query.isEmpty()) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = SIDE), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            (prefs.recentSearches + PhotoTags.all(hub.tags).take(8)).distinct().forEach { word ->
                                MetroText(word, size = 17.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.metroPress(onClick = { query = word }).padding(vertical = 8.dp).testTag("photos:suggest:$word"))
                            }
                        }
                        if (selection.mode) {
                            Notice(context.resources.getQuantityString(R.plurals.ph_selected, picked.size, picked.size) + if (picked.isEmpty()) "" else " · " + android.text.format.Formatter.formatShortFileSize(context, picked.sumOf { it.bytes }), stringResource(R.string.ph_cancel), onAction = selection::clear)
                            val all = buildList {
                                    if (picked.isNotEmpty()) add(BarItem(PhotoIcon.Share, stringResource(R.string.pv_share), tag = "photos:bar:share", main = true) { actions.share(picked); selection.clear() })
                                    if (picked.isNotEmpty() && prefs[PhotoOption.FavoriteEdit] && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        val unmark = picked.all { it.favorite }
                                        add(BarItem(PhotoIcon.Heart, stringResource(if (unmark) R.string.ph_fav_remove else R.string.ph_fav_add), on = !unmark, main = true) { actions.favorite(picked, !unmark); selection.clear() })
                                    }
                                    if (picked.size == 1 && picked.first().video) add(BarItem(PhotoIcon.Cut, stringResource(R.string.hf_edit), tag = "photos:bar:edit-video") { editingVideo = picked.first(); selection.clear() })
                                    if (picked.size == 1 && picked.first().video) add(BarItem(PhotoIcon.Play, stringResource(R.string.hf_trim_short), tag = "photos:bar:trim") { trimming = picked.first(); selection.clear() })
                                    if (picked.isNotEmpty()) add(BarItem(PhotoIcon.Album, stringResource(R.string.hf_add_short), tag = "photos:bar:album", main = true) { target = Target.Photos(picked) })
                                    if (picked.size == 1 && mine != null) add(BarItem(PhotoIcon.Album, stringResource(R.string.hf_cover_short), tag = "photos:bar:cover") { hub.setCover(mine.id, picked.first().key); selection.clear() })
                                    if (picked.isNotEmpty() && mine != null) add(BarItem(PhotoIcon.Remove, stringResource(R.string.hf_remove_short), tag = "photos:bar:remove") { hub.removeFrom(mine.id, picked); selection.clear() })
                                    if (picked.isNotEmpty()) add(BarItem(PhotoIcon.Lock, stringResource(R.string.hf_vault_short), tag = "photos:bar:vault") { hub.moveToVault(picked); selection.clear() })
                                    if (picked.size in 2..200 && picked.none { it.video }) add(BarItem(PhotoIcon.Scan, stringResource(R.string.hf_book_bar), tag = "photos:bar:book") { booking = context.getString(R.string.hf_book_default) to picked.toList(); selection.clear() })
                                    if (picked.isNotEmpty()) add(BarItem(PhotoIcon.Album, stringResource(R.string.hf_tags_bar), tag = "photos:bar:tags") { tagging = picked.toList() })
                                    if (picked.isNotEmpty()) add(BarItem(PhotoIcon.Clock, stringResource(R.string.hf_dates_bar), tag = "photos:bar:dates") { dating = picked.toList(); selection.clear() })
                                    if (picked.size in 2..30 && picked.none { it.video }) add(BarItem(PhotoIcon.Play, stringResource(R.string.hf_gif), tag = "photos:bar:gif") { gifing = picked.sortedBy { it.takenAt }; selection.clear() })
                                    if (picked.size == 1 && picked[0].video) add(BarItem(PhotoIcon.Zoom, stringResource(R.string.hf_frames), tag = "photos:bar:frames") { framing = picked[0]; selection.clear() })
                                    if (picked.size in 1..20 && picked.none { it.video }) add(BarItem(PhotoIcon.Scan, stringResource(R.string.hf_docs), tag = "photos:bar:docs") { scanning = picked.toList(); selection.clear() })
                                    if (picked.size in 2..9 && picked.none { it.video }) add(BarItem(PhotoIcon.Collage, stringResource(R.string.hf_collage), tag = "photos:bar:collage") { collaging = picked.toList(); selection.clear() })
                                    if (picked.size == 2 && picked.none { it.video }) add(BarItem(PhotoIcon.Compare, stringResource(R.string.ph_compare)) { comparing = picked[0] to picked[1]; selection.clear() })
                                    if (picked.isNotEmpty()) add(BarItem(PhotoIcon.Trash, stringResource(R.string.pv_delete), tag = "photos:bar:delete", main = true) { actions.delete(picked); selection.clear() })
                                    // What the page holds: the open album or folder, else everything.
                                    val here = mine?.let { derived?.albumPhotos?.get(it.id) } ?: derived?.folders?.firstOrNull { it.key == album }?.photos ?: photos.orEmpty()
                                    add(BarItem(PhotoIcon.Select, stringResource(R.string.hf_pick_all), tag = "photos:bar:all") { selection.ids = here.mapTo(HashSet()) { it.key } })
                                    add(BarItem(PhotoIcon.Select, stringResource(R.string.hf_select_invert), tag = "photos:bar:invert") { selection.ids = here.mapNotNullTo(HashSet()) { p -> p.key.takeIf { it !in selection.ids } } })
                            }
                            // Many commands in one row are small and crowded: the main ones stay, the rest are in a list of large buttons behind "more".
                            val rest = if (all.size > 5) all.filter { !it.main } else emptyList()
                            PhotoBar(if (rest.isEmpty()) all else all.filter { it.main } + BarItem(PhotoIcon.Options, stringResource(R.string.ph_bar_more), tag = "photos:bar:more") { moreItems = rest })
                        } else PhotoBar(
                            buildList {
                                if (prefs[PhotoOption.Search]) add(BarItem(PhotoIcon.Search, stringResource(R.string.ph_search), on = searching, tag = "photos:bar:search") { searching = !searching; if (!searching) { prefs.searched(query); query = "" } })
                                if (prefs[PhotoOption.Select]) add(BarItem(PhotoIcon.Select, stringResource(R.string.ph_select), tag = "photos:bar:select") { selection.mode = true })
                                if (mine != null) add(BarItem(PhotoIcon.Album, stringResource(R.string.hf_album_commands), tag = "photos:bar:commands") { commands = mine })
                                if (pinTarget != null) add(BarItem(PhotoIcon.Add, stringResource(R.string.hf_pin_start), tag = "photos:bar:pin") { runCatching { context.startActivity(com.metrowin.launcher.data.StartPin.album(context, pinTarget.first, pinTarget.second)) } })
                                add(BarItem(PhotoIcon.Options, stringResource(R.string.ph_options), tag = "photos:bar:options") { menu = true })
                            },
                        )
                    }
                }
            },
            detail = { which ->
                when (which) {
                    SubPage.Import -> ImportPage(
                        photos.orEmpty(), imported = hub.albums.flatMapTo(HashSet()) { it.follows }, partial = actions.partial, prefs = prefs, onSelectMore = actions.selectMore,
                        onCloud = { target = Target.Cloud },
                        onImport = { folders, copy ->
                            hub.import(folders, photos.orEmpty(), copy) { r ->
                                said(context.resources.getQuantityString(R.plurals.hf_imported, r.created.size, r.created.size) + if (r.skipped.isNotEmpty()) " " + context.getString(R.string.hf_import_skipped, r.skipped.size) else "")
                            }
                            sub = null
                            album = null
                        },
                    )
                    SubPage.Folders -> FoldersPage(photos.orEmpty(), hub.excluded) { key, out -> hub.exclude(key, out) }
                    SubPage.Trash -> TrashPage(hub)
                    SubPage.Similar -> {
                        LaunchedEffect(Unit) { hub.loadScan(photos.orEmpty()) }
                        SimilarPage(photos.orEmpty(), hub.scanned, ctx, onScan = { actions.scan(Folders.visible(photos.orEmpty(), hub.excluded)) }, onDelete = { hub.delete(it) })
                    }
                    SubPage.Places -> {
                        LaunchedEffect(Unit) { hub.loadScan(photos.orEmpty()) }
                        PlacesPage(hub.scanned, ctx, onScan = { actions.scan(Folders.visible(photos.orEmpty(), hub.excluded)) }, onAllow = actions.allowLocation)
                    }
                    SubPage.Quality -> {
                        LaunchedEffect(Unit) { hub.loadScan(photos.orEmpty()) }
                        QualityPage(Folders.visible(photos.orEmpty(), hub.excluded), hub.scanned, ctx, onScan = { actions.scan(Folders.visible(photos.orEmpty(), hub.excluded)) }, onDelete = { hub.delete(it) }, onLimbo = { l -> l.forEach { hub.swipe.toLimbo(it.key) }; sub = SubPage.Limbo.name })
                    }
                    SubPage.Revisit -> {
                        LaunchedEffect(Unit) { hub.loadScan(photos.orEmpty()) }
                        RevisitPage(hub.scanned, ctx, onScan = { actions.scan(Folders.visible(photos.orEmpty(), hub.excluded)) }, onAllow = actions.allowLocation)
                    }
                    SubPage.Mirror -> MirrorPage(Folders.visible(photos.orEmpty(), hub.excluded), hub)
                    SubPage.Swipe -> SwipePage(Folders.visible(photos.orEmpty(), hub.excluded), hub.swipe, false, hub::delete) { sub = null }
                    SubPage.LimboSwipe -> SwipePage(Folders.visible(photos.orEmpty(), hub.excluded), hub.swipe, true, hub::delete) { sub = SubPage.Limbo.name }
                    SubPage.Limbo -> LimboPage(Folders.visible(photos.orEmpty(), hub.excluded).filter { it.key in hub.swipe.limbo }, ctx, { sub = SubPage.LimboSwipe.name }, { hub.swipe.clearLimbo() })
                    SubPage.Clean -> CleanPage(Folders.visible(photos.orEmpty(), hub.excluded)) { hub.delete(it) }
                    SubPage.Vault -> VaultPage(hub, onUnlock = { hub.unlock() }, onShoot = actions.shootToVault)
                }
            },
        )
        hub.work?.let { WorkBar(it, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 64.dp)) }
        if (menu) HubMenu(
            buildList {
                add(MenuItem(stringResource(R.string.hf_menu_new_album), "photos:menu:new-album") { naming = Naming.New(AlbumKind.Album) })
                add(MenuItem(stringResource(R.string.hf_menu_new_category), "photos:menu:new-category") { naming = Naming.New(AlbumKind.Category) })
                add(MenuItem(stringResource(R.string.hf_menu_new_smart), "photos:menu:new-smart") { smartBox = true })
                add(MenuItem(stringResource(R.string.hf_menu_swipe), "photos:menu:swipe") { sub = SubPage.Swipe.name })
                add(MenuItem(stringResource(R.string.hf_menu_limbo, hub.swipe.limbo.size), "photos:menu:limbo") { sub = SubPage.Limbo.name })
                add(MenuItem(stringResource(R.string.hf_menu_quality), "photos:menu:quality") { sub = SubPage.Quality.name })
                add(MenuItem(stringResource(R.string.hf_menu_clean), "photos:menu:clean") { sub = SubPage.Clean.name })
                add(MenuItem(stringResource(R.string.hf_menu_similar), "photos:menu:similar") { sub = SubPage.Similar.name })
                add(MenuItem(stringResource(R.string.hf_menu_revisit), "photos:menu:revisit") { sub = SubPage.Revisit.name })
                add(MenuItem(stringResource(R.string.hf_menu_places), "photos:menu:places") { sub = SubPage.Places.name })
                add(MenuItem(stringResource(R.string.hf_menu_import), "photos:menu:import") { sub = SubPage.Import.name })
                add(MenuItem(stringResource(R.string.hf_menu_folders), "photos:menu:folders") { sub = SubPage.Folders.name })
                add(MenuItem(stringResource(R.string.hf_menu_trash, hub.trash.size), "photos:menu:trash") { sub = SubPage.Trash.name })
                add(MenuItem(stringResource(R.string.hf_menu_vault), "photos:menu:vault") { sub = SubPage.Vault.name })
                add(MenuItem(stringResource(R.string.hf_menu_mirror), "photos:menu:mirror") { sub = SubPage.Mirror.name })
                add(MenuItem(stringResource(R.string.hf_menu_backup), "photos:menu:backup") { asking = Pass.Backup })
                add(MenuItem(stringResource(R.string.hf_menu_restore), "photos:menu:restore") { asking = Pass.Restore })
                add(MenuItem(stringResource(R.string.ph_options), "photos:menu:options") { options = true })
            },
            onDismiss = { menu = false },
        )
        naming?.let { n ->
            when (n) {
                is Naming.New -> NameBox(stringResource(if (n.kind == AlbumKind.Album) R.string.hf_new_album else R.string.hf_new_category), "", { name -> hub.create(name, n.kind); naming = null }, { naming = null })
                is Naming.Rename -> NameBox(stringResource(R.string.hf_rename), n.album.name, { name -> hub.rename(n.album.id, name); naming = null }, { naming = null })
            }
        }
        target?.let { use ->
            TargetBox(
                hub.albums.filter { it.smart == null }.sortedByDescending { it.id == prefs.lastTarget },
                onChosen = { chosen ->
                    prefs.lastTarget = chosen.id
                    when (use) {
                        is Target.Photos -> addTo(chosen, use.photos)
                        Target.Cloud -> actions.pickInto(chosen.id)
                    }
                    target = null
                },
                onNew = { name, kind ->
                    val made = hub.create(name, kind)
                    when (use) {
                        is Target.Photos -> addTo(made, use.photos)
                        Target.Cloud -> actions.pickInto(made.id)
                    }
                    target = null
                },
                onCancel = { target = null },
            )
        }
        moreItems?.let { rest ->
            HubDialog({ moreItems = null }, "photos:more") {
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rest.forEach { item -> MetroButton(item.label, Modifier.fillMaxWidth().testTag(item.tag?.let { "$it:more" } ?: "photos:more:item")) { moreItems = null; item.onClick() } }
                }
            }
        }
        commands?.let { a ->
            HubDialog({ commands = null }, "photos:commands") {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MetroText(a.name, size = 22.sp, maxLines = 1)
                var rotates by remember(a.id) { mutableStateOf(StartRotation.album(context) == a.id) }
                MetroToggle(stringResource(R.string.hf_rotate_start), rotates, { rotates = it; StartRotation.set(context, if (it) a.id else "") }, Modifier.testTag("photos:commands:rotate"))
                MetroButton(stringResource(R.string.hf_book_album), Modifier.fillMaxWidth().testTag("photos:commands:book")) {
                    val list = derived?.albumPhotos?.get(a.id).orEmpty().filter { !it.video }.take(200)
                    if (list.isNotEmpty()) booking = a.name to list
                    commands = null
                }
                MetroButton(stringResource(R.string.hf_album_share), Modifier.fillMaxWidth().testTag("photos:commands:share")) {
                    // Android refuses a very long list of files in one share.
                    derived?.albumPhotos?.get(a.id)?.takeIf { it.isNotEmpty() }?.let { actions.share(it.take(200)) }
                    commands = null
                }
                MetroButton(stringResource(R.string.hf_rename), Modifier.fillMaxWidth().testTag("photos:commands:rename")) { naming = Naming.Rename(a); commands = null }
                val now = hub.albums.firstOrNull { it.id == a.id } ?: a
                MetroToggle(stringResource(R.string.hf_album_big), now.big, { on -> hub.change(a.id) { it.copy(big = on) } }, Modifier.testTag("photos:commands:big"))
                MetroButton(stringResource(R.string.hf_album_note), Modifier.fillMaxWidth().testTag("photos:commands:note")) { noting = now; commands = null }
                val next = AlbumOrder.entries[(now.order.ordinal + 1) % AlbumOrder.entries.size]
                MetroButton(stringResource(R.string.hf_album_order, stringResource(orderLabel(now.order))), Modifier.fillMaxWidth().testTag("photos:commands:order")) { hub.change(a.id) { it.copy(order = next) } }
                MetroButton(stringResource(R.string.hf_album_first), Modifier.fillMaxWidth().testTag("photos:commands:first")) { hub.shiftAlbum(a.id, -Int.MAX_VALUE); commands = null }
                MetroButton(stringResource(R.string.hf_album_earlier), Modifier.fillMaxWidth().testTag("photos:commands:earlier")) { hub.shiftAlbum(a.id, -1); commands = null }
                MetroButton(stringResource(R.string.hf_album_later), Modifier.fillMaxWidth().testTag("photos:commands:later")) { hub.shiftAlbum(a.id, 1); commands = null }
                if (a.smart == null && hub.albums.any { it.id != a.id && it.smart == null }) {
                    MetroButton(stringResource(R.string.hf_album_merge), Modifier.fillMaxWidth().testTag("photos:commands:merge")) { merging = a; commands = null }
                }
                MetroButton(stringResource(R.string.hf_album_delete), Modifier.fillMaxWidth().testTag("photos:commands:delete"), role = ButtonRole.Danger) { forgetting = a; commands = null }
            }
            }
        }
        // Albums made before they were folders: asked once, then their files move.
        val toMove = remember(photos, hub.albums) { if (Build.VERSION.SDK_INT >= 29) AlbumFolders.plan(hub.albums, photos.orEmpty()).size else 0 }
        if (toMove > 0 && !hub.moveAsked) {
            ConfirmBox(stringResource(R.string.hf_move_ask, toMove), stringResource(R.string.hf_move_yes), { hub.intoFolders() }, { hub.moveAsked = true })
        }
        noting?.let { a -> NameBox(stringResource(R.string.hf_album_note), a.note, { text -> hub.change(a.id) { it.copy(note = text.trim()) }; noting = null }, { noting = null }) }
        merging?.let { from ->
            TargetBox(
                hub.albums.filter { it.smart == null && it.id != from.id },
                onChosen = { into -> hub.merge(from.id, into.id, derived?.albumPhotos?.get(from.id).orEmpty()); if (album == "hub:${from.id}") album = null; merging = null },
                onNew = { name, kind -> val made = hub.create(name, kind); hub.merge(from.id, made.id, derived?.albumPhotos?.get(from.id).orEmpty()); merging = null },
                onCancel = { merging = null },
            )
        }
        forgetting?.let { a ->
            ConfirmBox(stringResource(R.string.hf_album_delete_ask, a.name), stringResource(R.string.hf_album_delete), { hub.remove(a.id); if (album == "hub:${a.id}") album = null; forgetting = null }, { forgetting = null })
        }
        trimming?.let { VideoTrimBox(it) { trimming = null } }
        editingVideo?.let { com.metrowin.launcher.photos.video.VideoEditorPage(it, hub) { editingVideo = null } }
        if (smartBox) SmartBox({ name, rule -> hub.createSmart(name, rule); smartBox = false }, { smartBox = false })
        asking?.let { what ->
            PassBox(
                stringResource(if (what == Pass.Backup) R.string.hf_pass_title_backup else R.string.hf_pass_title_restore),
                stringResource(if (what == Pass.Backup) R.string.hf_pass_note_backup else R.string.hf_pass_note_restore),
                onOk = { pass -> asking = null; if (what == Pass.Backup) actions.backup(pass) else actions.restoreBackup(pass) },
                onCancel = { asking = null },
            )
        }
        if (options) OptionsPanel(prefs) { options = false }
        comparing?.let { (a, b) -> PhotoCompare(a, b) { comparing = null } }
        collaging?.let { PhotoCollagePage(it) { collaging = null } }
        scanning?.let { PhotoDocsPage(it) { scanning = null } }
        gifing?.let { PhotoGifPage(it) { gifing = null } }
        framing?.let { VideoFramesPage(it) { framing = null } }
        dating?.let { DatesPage(it, hub) { dating = null } }
        booking?.let { (name, list) -> PhotoBookPage(list, name) { booking = null } }
        tagging?.let { TagBox(it, hub) { tagging = null; selection.clear() } }
    }
}

/** The pictures of an album, of the favourites: one run, no headings. */
@Composable
internal fun PhotoList(photos: List<Photo>, ctx: GridContext, tag: String) {
    if (photos.isEmpty()) return EmptyNote("$tag:empty")
    PhotoSections(listOf(GridSection(tag, null, photos)), tag, ctx)
}

@Composable
private fun DatePage(raw: List<Section>, ctx: GridContext) {
    val granularity = ctx.prefs.granularity
    val today = LocalDate.now()
    val todayLabel = stringResource(R.string.ph_today)
    val yesterdayLabel = stringResource(R.string.ph_yesterday)
    val sections = remember(raw, granularity) {
        raw.map { s ->
            val title = when (granularity) {
                Granularity.Day -> when (s.date) { today -> todayLabel; today.minusDays(1) -> yesterdayLabel; else -> day(s.date) }
                Granularity.Month -> s.date.format(DateTimeFormatter.ofPattern("LLLL yyyy"))
                Granularity.Year -> s.date.year.toString()
            }
            GridSection(s.key, title, s.photos)
        }
    }
    if (sections.isEmpty()) return EmptyNote("photos:date:empty")
    PhotoSections(sections, "photos:date", ctx, scrubber = true)
}

@Composable
private fun MemoriesPage(memories: List<Pair<Int, List<Photo>>>, ctx: GridContext) {
    val resources = LocalContext.current.resources
    val sections = remember(memories) { memories.map { (years, list) -> GridSection("memory:$years", resources.getQuantityString(R.plurals.ph_years_ago, years, years), list) } }
    PhotoSections(sections, "photos:memories", ctx)
}

@Composable
private fun DuplicatesPage(groups: List<List<Photo>>, ctx: GridContext) {
    val context = LocalContext.current
    val sections = remember(groups) {
        groups.mapIndexed { i, g -> GridSection("dup:$i", context.getString(R.string.ph_dup_group, g.size, android.text.format.Formatter.formatShortFileSize(context, g.first().bytes)), g) }
    }
    PhotoSections(sections, "photos:duplicates", ctx)
}

@Composable
private fun BurstsPage(groups: List<List<Photo>>, ctx: GridContext, scanned: ScanResult?, onKeepBest: (List<Photo>) -> Unit) {
    val context = LocalContext.current
    val sections = remember(groups) {
        groups.mapIndexed { i, g -> GridSection("burst:$i", context.getString(R.string.ph_burst_group, g.size, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(g.first().takenAt))), g) }
    }
    // The most defined shot of each burst stays; the others are the ones to delete. Needs the scan (it reads the sharpness).
    val extras = remember(groups, scanned) { scanned?.let { s -> groups.filter { g -> PhotoQuality.best(g, s.sharp) != null }.flatMap { g -> g - PhotoQuality.best(g, s.sharp)!! } }.orEmpty() }
    var asking by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        if (extras.isNotEmpty()) MetroButton(stringResource(R.string.ph_burst_keep_best, extras.size), Modifier.padding(horizontal = SIDE, vertical = 6.dp).testTag("photos:bursts:best")) { asking = true }
        Box(Modifier.weight(1f)) { PhotoSections(sections, "photos:bursts", ctx) }
    }
    if (asking) ConfirmBox(stringResource(R.string.ph_burst_keep_best_ask, extras.size), stringResource(R.string.pv_delete), { onKeepBest(extras); asking = false }, { asking = false })
}

private fun orderLabel(order: AlbumOrder): Int = when (order) {
    AlbumOrder.Newest -> R.string.hf_order_newest
    AlbumOrder.Oldest -> R.string.hf_order_oldest
    AlbumOrder.Largest -> R.string.hf_order_largest
    AlbumOrder.Name -> R.string.hf_order_name
}
