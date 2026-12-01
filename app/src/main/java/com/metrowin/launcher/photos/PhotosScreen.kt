package com.metrowin.launcher.photos

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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

private enum class Page { Albums, Date, Favorites, Memories, Duplicates }

/** The pages that take the place of the hub (they turn in as a page of Windows Phone does). */
private enum class SubPage { Import, Folders, Trash, Vault, Clean, Similar, Places }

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
    var forgetting by remember { mutableStateOf<HubAlbum?>(null) }
    var asking by remember { mutableStateOf<Pass?>(null) }
    var smartBox by remember { mutableStateOf(false) }
    var trimming by remember { mutableStateOf<Photo?>(null) }
    val selection = remember { Selection() }
    var comparing by remember { mutableStateOf<Pair<Photo, Photo>?>(null) }
    val context = LocalContext.current
    val subPage = sub?.let { name -> runCatching { SubPage.valueOf(name) }.getOrNull() }
    BackHandler(enabled = album != null) { album = null }
    BackHandler(enabled = searching) { searching = false; query = "" }
    BackHandler(enabled = selection.mode) { selection.clear() }

    // The lists of the pages are made once. Up to a few hundred pictures it is done on the spot; with more it is done on another thread, and the page keeps the lists it has until the new ones are ready.
    val category = prefs.category
    val memoriesOn = prefs[PhotoOption.Memories]
    val duplicatesOn = prefs[PhotoOption.Duplicates]
    val cameraFirst = prefs[PhotoOption.CameraFirst]
    val granularity = prefs.granularity
    val albumSort = prefs.albumSort
    val derived: Derived? = if (photos == null) null else if (photos.size <= PhotoPaging.SYNC_MAX) {
        remember(photos, hub.excluded, hub.albums, category, query, today, memoriesOn, duplicatesOn, cameraFirst, granularity, albumSort) {
            derive(photos, hub.excluded, hub.albums, category, query, today, memoriesOn, duplicatesOn, cameraFirst, granularity, albumSort, ::monthName)
        }
    } else {
        val made by produceState<Derived?>(null, photos, hub.excluded, hub.albums, category, query, today, memoriesOn, duplicatesOn, cameraFirst, granularity, albumSort) {
            value = withContext(Dispatchers.Default) { derive(photos, hub.excluded, hub.albums, category, query, today, memoriesOn, duplicatesOn, cameraFirst, granularity, albumSort, ::monthName) }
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
    val duplicates = derived?.duplicates.orEmpty()
    val pages = buildList { add(Page.Albums); add(Page.Date); add(Page.Favorites); if (memories.isNotEmpty()) add(Page.Memories); if (duplicates.isNotEmpty()) add(Page.Duplicates) }
    val titles = pages.map {
        when (it) {
            Page.Albums -> stringResource(R.string.photos_albums); Page.Date -> stringResource(R.string.photos_date); Page.Favorites -> stringResource(R.string.photos_favorites)
            Page.Memories -> stringResource(R.string.ph_memories); Page.Duplicates -> stringResource(R.string.ph_duplicates)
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

    Box(Modifier.fillMaxSize()) {
        PageSwitch(
            subPage, onBack = { sub = null },
            list = {
                MiniFrame {
                    HubPager(
                        stringResource(R.string.stock_photohub), titles, pager,
                        userScrollEnabled = !needsPermission && photos != null, titleTag = "photos:title", pagerTag = "photos:pager",
                    ) { page ->
                        when {
                            // Only on the first page: the next one peeks in at the edge and would ask twice.
                            needsPermission -> if (page == 0) Column(Modifier.fillMaxWidth().padding(horizontal = SIDE).testTag("photos:permission"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                MetroText(stringResource(R.string.photos_allow_why), size = 18.sp, color = LocalMetroColors.current.subtle)
                                MetroButton(stringResource(R.string.photos_allow), Modifier.testTag("photos:allow"), onClick = onAllow)
                            }
                            derived == null -> Loading("photos:loading")
                            else -> when (pages.getOrElse(page) { Page.Albums }) {
                                Page.Albums -> AlbumsPage(
                                    derived, album, ctx, hub, onAlbum = { album = it }, onNew = { naming = Naming.New(AlbumKind.Album) }, onMenu = { commands = it },
                                    onPick = { actions.pickInto(it.id) },
                                )
                                Page.Date -> Column(Modifier.fillMaxSize()) { CategoryRow(prefs); Box(Modifier.weight(1f)) { DatePage(derived.sections, ctx) } }
                                Page.Favorites -> Column(Modifier.fillMaxSize()) { CategoryRow(prefs); Box(Modifier.weight(1f)) { PhotoList(derived.favorites, ctx, "photos:favorites") } }
                                Page.Memories -> MemoriesPage(memories, ctx)
                                Page.Duplicates -> DuplicatesPage(duplicates, ctx)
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
                                context.resources.getQuantityString(R.plurals.ph_trashed, hub.justTrashed.size, hub.justTrashed.size), stringResource(R.string.ph_undo),
                                onAction = { hub.restore(hub.justTrashed) },
                            )
                        }
                        if (searching) MetroTextField(query, { query = it }, stringResource(R.string.ph_search_hint), Modifier.padding(horizontal = SIDE, vertical = 6.dp).testTag("photos:search"))
                        if (selection.mode) {
                            Notice(context.resources.getQuantityString(R.plurals.ph_selected, picked.size, picked.size), stringResource(R.string.ph_cancel), onAction = selection::clear)
                            PhotoBar(
                                buildList {
                                    if (picked.isNotEmpty()) add(BarItem(PhotoIcon.Share, stringResource(R.string.pv_share), tag = "photos:bar:share") { actions.share(picked); selection.clear() })
                                    if (picked.isNotEmpty() && prefs[PhotoOption.FavoriteEdit] && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        val unmark = picked.all { it.favorite }
                                        add(BarItem(PhotoIcon.Heart, stringResource(if (unmark) R.string.ph_fav_remove else R.string.ph_fav_add), on = !unmark) { actions.favorite(picked, !unmark); selection.clear() })
                                    }
                                    if (picked.size == 1 && picked.first().video) add(BarItem(PhotoIcon.Play, stringResource(R.string.hf_trim_short), tag = "photos:bar:trim") { trimming = picked.first(); selection.clear() })
                                    if (picked.isNotEmpty()) add(BarItem(PhotoIcon.Album, stringResource(R.string.hf_add_short), tag = "photos:bar:album") { target = Target.Photos(picked) })
                                    if (picked.size == 1 && mine != null) add(BarItem(PhotoIcon.Album, stringResource(R.string.hf_cover_short), tag = "photos:bar:cover") { hub.setCover(mine.id, picked.first().key); selection.clear() })
                                    if (picked.isNotEmpty() && mine != null) add(BarItem(PhotoIcon.Remove, stringResource(R.string.hf_remove_short), tag = "photos:bar:remove") { hub.removeFrom(mine.id, picked); selection.clear() })
                                    if (picked.isNotEmpty()) add(BarItem(PhotoIcon.Lock, stringResource(R.string.hf_vault_short), tag = "photos:bar:vault") { hub.moveToVault(picked); selection.clear() })
                                    if (picked.size == 2 && picked.none { it.video }) add(BarItem(PhotoIcon.Compare, stringResource(R.string.ph_compare)) { comparing = picked[0] to picked[1]; selection.clear() })
                                    if (picked.isNotEmpty()) add(BarItem(PhotoIcon.Trash, stringResource(R.string.pv_delete), tag = "photos:bar:delete") { actions.delete(picked); selection.clear() })
                                },
                            )
                        } else PhotoBar(
                            buildList {
                                if (prefs[PhotoOption.Search]) add(BarItem(PhotoIcon.Search, stringResource(R.string.ph_search), on = searching, tag = "photos:bar:search") { searching = !searching; if (!searching) query = "" })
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
                add(MenuItem(stringResource(R.string.hf_menu_clean), "photos:menu:clean") { sub = SubPage.Clean.name })
                add(MenuItem(stringResource(R.string.hf_menu_similar), "photos:menu:similar") { sub = SubPage.Similar.name })
                add(MenuItem(stringResource(R.string.hf_menu_places), "photos:menu:places") { sub = SubPage.Places.name })
                add(MenuItem(stringResource(R.string.hf_menu_import), "photos:menu:import") { sub = SubPage.Import.name })
                add(MenuItem(stringResource(R.string.hf_menu_folders), "photos:menu:folders") { sub = SubPage.Folders.name })
                add(MenuItem(stringResource(R.string.hf_menu_trash, hub.trash.size), "photos:menu:trash") { sub = SubPage.Trash.name })
                add(MenuItem(stringResource(R.string.hf_menu_vault), "photos:menu:vault") { sub = SubPage.Vault.name })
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
                hub.albums.filter { it.smart == null },
                onChosen = { chosen ->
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
        commands?.let { a ->
            HubDialog({ commands = null }, "photos:commands") {
                MetroText(a.name, size = 22.sp, maxLines = 1)
                MetroButton(stringResource(R.string.hf_rename), Modifier.fillMaxWidth().testTag("photos:commands:rename")) { naming = Naming.Rename(a); commands = null }
                MetroButton(stringResource(R.string.hf_album_delete), Modifier.fillMaxWidth().testTag("photos:commands:delete"), role = ButtonRole.Danger) { forgetting = a; commands = null }
            }
        }
        forgetting?.let { a ->
            ConfirmBox(stringResource(R.string.hf_album_delete_ask, a.name), stringResource(R.string.hf_album_delete), { hub.remove(a.id); if (album == "hub:${a.id}") album = null; forgetting = null }, { forgetting = null })
        }
        trimming?.let { VideoTrimBox(it) { trimming = null } }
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
