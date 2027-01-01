package com.metrowin.launcher.music

import androidx.compose.foundation.layout.fillMaxHeight
import com.metrowin.launcher.ui.tablet.tabletWide
import com.metrowin.launcher.ui.anim.LaunchedWhileStarted
import com.metrowin.launcher.ui.pages.PermissionAsk
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.metrowin.launcher.player.PlayCounts
import com.metrowin.launcher.player.PlayerPrefs
import com.metrowin.launcher.player.PlayItems
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.player.PlayItem
import com.metrowin.launcher.player.PlayerEngine
import com.metrowin.launcher.player.clock
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.anim.flipIn
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.apps.JumpList
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.DialogButtons
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.HubPager
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.start.Transport
import com.metrowin.launcher.ui.start.TransportButton
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SIDE = 24.dp

private enum class MusicPage { History, New, MusicSection, Videos }

private enum class MusicSection(val title: Int) {
    Artists(R.string.music_artists), Albums(R.string.music_albums), Songs(R.string.music_songs), Genres(R.string.music_genres), Playlists(R.string.music_playlists),
    MostPlayed(R.string.music_most_played), NeverPlayed(R.string.music_never_played), Folders(R.string.music_folders), Duplicates(R.string.music_duplicates),
}

/** What the hub asks of the activity besides the songs: the videos, what was played, the queue, and the line of what plays now. All empty by default, for the tests. */
class MusicExtras(
    val videos: List<VideoItem>? = null,
    val videosAllowed: Boolean = true,
    val onAllowVideos: () -> Unit = {},
    val onPlayVideo: (VideoItem, List<VideoItem>) -> Unit = { _, _ -> },
    /** Puts a video after the one that plays (true) or at the end of the queue (false): the long touch on a video of the list. */
    val onQueueVideo: (VideoItem, Boolean) -> Unit = { _, _ -> },
    val history: List<PlayItem> = emptyList(),
    val onPlayPlayed: (PlayItem, List<PlayItem>) -> Unit = { _, _ -> },
    /** Puts a song after the one that plays (true) or at the end of the queue (false); null when the songs are not played by the player of the launcher. */
    val onQueue: ((Track, Boolean) -> Unit)? = null,
    val onShuffleAll: () -> Unit = {},
    val onOpenNow: () -> Unit = {},
    /** More entries for the menu of the bar (the way songs are played, forgetting the history). */
    val menu: List<AppBarItem> = emptyList(),
    /** The folders of the user (addresses), the songs and videos found in the one that is open (null while it is read), and what to do with them. */
    val folders: List<String> = emptyList(),
    val folderFiles: List<FolderFile>? = null,
    val onAddFolder: () -> Unit = {},
    val onOpenFolder: (String?) -> Unit = {},
    val onRemoveFolder: (String) -> Unit = {},
    val onPlayFolderFile: (List<FolderFile>, Int) -> Unit = { _, _ -> },
    /** The order of the songs and the albums. */
    val sort: SortBy = SortBy.Name,
    /** How many times each song was played, and the minutes of music heard today (both only while the history is on). */
    val counts: PlayCounts = PlayCounts(),
    val todayMinutes: Int = 0,
    /** The song of the queue that was saved before the process went, to go on from the line over the bar (null: nothing to go on). */
    val resume: PlayItem? = null,
    val onResume: () -> Unit = {},
    /** The options of the player (see [MusicOptionsDialog]). */
    val showOptions: Boolean = false,
    val onCloseOptions: () -> Unit = {},
    /** The playlist [name] goes to a file the user picks; a file is picked to become a playlist. */
    val onExport: (String) -> Unit = {},
    val onImport: () -> Unit = {},
    /** Plays [PlayItem]s of a playlist that holds files of folders, from the place. */
    val onPlayItems: (List<PlayItem>, Int) -> Unit = { _, _ -> },
    val onOpenFiles: () -> Unit = {},
    /** Moves on when the activity changed the playlists itself (an import). */
    val refresh: Int = 0,
)

/**
 * The Music + Videos hub, as in Windows Phone: a big title and a panorama of sections, "history" (what was played last), "new" (the albums and
 * the videos added last), "collection" (artists, albums, songs and playlists, with the songs shuffled from there) and "videos". A touch on an artist
 * opens its albums, on an album its songs, on a song plays it; a long touch on a song offers the playlists and the queue. [tracks] is null while
 * it is being read. What plays now shows in a line over the bar, which opens Now Playing.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MusicScreen(
    tracks: List<Track>?,
    needsPermission: Boolean,
    onAllow: () -> Unit,
    playlists: MusicPlaylists,
    onPlay: (Track, List<Track>) -> Unit,
    onPlayAlbum: (MusicAlbum) -> Unit,
    extras: MusicExtras = MusicExtras(),
) {
    val context = LocalContext.current
    val pages = MusicPage.entries
    val pager = rememberPagerState { pages.size }
    var collection by remember { mutableStateOf<MusicSection?>(null) }
    var artist by remember { mutableStateOf<String?>(null) }
    var album by remember { mutableStateOf<String?>(null) }
    // The page an album was opened on: only that page shows its songs, the ones beside it (the next one peeks in) keep their own content.
    var albumPage by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf<Addable?>(null) }
    var card by remember { mutableStateOf<Addable?>(null) }
    var genre by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var folderOpen by remember { mutableStateOf<String?>(null) }
    // The playlists are in a file: this number makes the lists below read it again after a change.
    var version by remember { mutableIntStateOf(0) }

    val shown = remember(tracks, query) { tracks?.let { MusicLibrary.search(it, query) } }
    val sort = extras.sort
    val shownVideos = remember(extras.videos, query) { extras.videos?.let { VideoLibrary.search(it, query) } }
    BackHandler(enabled = album != null || artist != null || list != null || genre != null || folderOpen != null || collection != null || searching) {
        when {
            album != null -> album = null
            list != null -> list = null
            genre != null -> genre = null
            folderOpen != null -> { folderOpen = null; extras.onOpenFolder(null) }
            artist != null -> artist = null
            collection != null -> collection = null
            else -> { searching = false; query = "" }
        }
    }
    val titles = listOf(R.string.music_history, R.string.music_new, R.string.music_collection, R.string.music_videos).map { stringResource(it) }

    Box(Modifier.fillMaxSize()) {
        // A wide tablet shows the library and what plays at once.
        val side = tabletWide() && PlayerEngine.state.item != null
        MiniFrame(panes = side) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.weight(0.6f).fillMaxHeight()) {
            HubPager(
                stringResource(R.string.music_hub_title), titles, pager,
                userScrollEnabled = !needsPermission && tracks != null, titleTag = "music:title", pagerTag = "music:pager",
            ) { index ->
                when {
                    needsPermission -> if (index == 0) PermissionAsk(stringResource(R.string.music_allow_why), "music:allow", onAllow, Modifier.padding(horizontal = SIDE).testTag("music:permission"))
                    shown == null -> if (index == 0) MetroText(stringResource(R.string.music_loading), Modifier.padding(horizontal = SIDE).testTag("music:loading"), size = 18.sp, color = LocalMetroColors.current.subtle)
                    else -> {
                        val all = tracks.orEmpty()
                        val albumsOf = remember(shown, sort) { MusicLibrary.albums(shown, sort) }
                        val openAlbum = albumsOf.firstOrNull { it.key == album && index == albumPage }
                        when {
                            // An album shows its songs on the page it was opened on.
                            openAlbum != null -> AlbumSongs(openAlbum, { t -> onPlay(t, openAlbum.tracks) }, onPlayAlbum, onMore = { adding = addable(it) })
                            pages[index] == MusicPage.History -> HistoryPage(extras.history, extras.onPlayPlayed)
                            pages[index] == MusicPage.New -> NewPage(shown, shownVideos, onOpenAlbum = { album = it.key; albumPage = pager.currentPage }, onPlayVideo = extras.onPlayVideo)
                            pages[index] == MusicPage.Videos -> VideosPage(shownVideos, extras.videosAllowed, extras.onAllowVideos, extras.onPlayVideo, extras.onQueueVideo)
                            else -> when (val inside = collection) {
                                null -> CollectionPage(shown, albumsOf.size, playlists.names().size, extras.folders.size, extras, remember(shown) { MusicLibrary.duplicates(shown).size }) { collection = it }
                                else -> Column(Modifier.fillMaxSize()) {
                                    MetroText(stringResource(inside.title), Modifier.padding(start = SIDE, bottom = 4.dp).testTag("music:collection:title"), size = 27.sp, color = LocalAccent.current)
                                    Box(Modifier.weight(1f)) {
                                        when (inside) {
                                            MusicSection.Artists -> {
                                                val open = artist
                                                if (open == null) ArtistList(remember(shown) { MusicLibrary.artists(shown) }) { artist = it }
                                                else AlbumList(albumsOf.filter { it.artist == open }, "music:artist-albums") { album = it.key; albumPage = pager.currentPage }
                                            }
                                            MusicSection.Albums -> AlbumList(albumsOf, "music:albums") { album = it.key; albumPage = pager.currentPage }
                                            MusicSection.Songs -> SongList(MusicLibrary.songs(shown, sort), "music:songs", onPlay, onMore = { adding = addable(it) }, letters = sort == SortBy.Name)
                                            MusicSection.Genres -> {
                                                val open = genre
                                                if (open == null) GenreList(remember(shown) { MusicLibrary.genres(shown) }) { genre = it }
                                                else SongList(remember(shown, open) { MusicLibrary.songsOfGenre(shown, open) }, "music:genre-songs", onPlay, onMore = { adding = addable(it) })
                                            }
                                            MusicSection.MostPlayed -> {
                                                val rows = remember(shown, extras.counts) { MusicLibrary.mostPlayed(shown, extras.counts) }
                                                if (rows.isEmpty()) Empty("music:most:empty", R.string.music_counter_empty)
                                                else SongList(rows, "music:most", onPlay, onMore = { adding = addable(it) }, countOf = { extras.counts.count(it.id.toString()) })
                                            }
                                            MusicSection.NeverPlayed -> {
                                                val rows = remember(shown, extras.counts) { MusicLibrary.neverPlayed(shown, extras.counts) }
                                                SongList(rows, "music:never", onPlay, onMore = { adding = addable(it) })
                                            }
                                            MusicSection.Duplicates -> DuplicatesPage(remember(shown) { MusicLibrary.duplicates(shown) }, extras.onOpenFiles)
                                            MusicSection.Folders -> FoldersView(
                                                extras.folders, folderOpen, extras.folderFiles,
                                                onAdd = extras.onAddFolder, onOpen = { folderOpen = it; extras.onOpenFolder(it) }, onRemove = extras.onRemoveFolder, onPlay = extras.onPlayFolderFile,
                                                onMore = { f -> adding = Addable(f.title, f.uri, null, Uri.parse(f.uri)) },
                                            )
                                            MusicSection.Playlists -> PlaylistPage(
                                                playlists, version + extras.refresh, list, all, query, extras, onOpen = { list = it }, onNew = { creating = true },
                                                onPlay = onPlay, onDelete = { playlists.delete(it); list = null; version++ }, onChanged = { version++ }, onRenamed = { list = it },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
            if (side) NowSide(extras.onOpenNow, Modifier.weight(0.4f).fillMaxHeight())
            }
            if (!needsPermission && tracks != null) {
                if (searching) MetroTextField(query, { query = it }, stringResource(R.string.music_search_hint), Modifier.padding(horizontal = SIDE, vertical = 6.dp).testTag("music:search"))
                if (!side) NowStrip(extras.onOpenNow, extras.resume, extras.onResume)
                AppBar(
                    buildList {
                        add(AppBarItem(Mark.Search, stringResource(R.string.music_search)) { searching = !searching; if (!searching) query = "" }.marked(searching))
                        if (tracks.isNotEmpty()) add(AppBarItem(Mark.Swap, stringResource(R.string.music_shuffle_all), extras.onShuffleAll))
                    },
                    menu = extras.menu,
                )
            }
        }
        adding?.let { song ->
            SongDialog(song, playlists, extras.onQueue, onChanged = { version++ }, onNewList = { adding = null; creating = true }, onCard = { card = song; adding = null }, onClose = { adding = null })
        }
        card?.let { CardDialog(it) { card = null } }
        if (extras.showOptions) MusicOptionsDialog(extras.onCloseOptions)
        if (creating) NewPlaylistDialog(onCancel = { creating = false }) { name ->
            if (playlists.create(name)) { version++; creating = false } else android.widget.Toast.makeText(context, R.string.music_list_exists, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun NewPlaylistDialog(onCancel: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    DialogFrame(onCancel = onCancel) {
        MetroText(stringResource(R.string.music_new_list), size = 22.sp)
        MetroTextField(name, { name = it.take(MusicPlaylists.MAX_NAME) }, stringResource(R.string.music_list_name), Modifier.fillMaxWidth().testTag("music:new:name"), onSearch = { onCreate(name) })
        DialogButtons({ onCreate(name) }, onCancel, "music:new:ok", "music:new:cancel", okText = stringResource(R.string.music_create))
    }
}

/** What plays now beside the library of a tablet: cover, names, transport and the queue; a touch on the cover opens Now Playing. */
@Composable
private fun NowSide(onOpen: () -> Unit, modifier: Modifier) {
    val state = PlayerEngine.state
    val item = state.item ?: return
    val ink = LocalMetroColors.current.foreground
    Column(modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp).testTag("music:side")) {
        Box(Modifier.size(220.dp).background(LocalAccent.current).metroPress(onClick = onOpen), contentAlignment = Alignment.Center) {
            val art = state.art
            if (art == null) MetroText("♪", size = 72.sp) else Image(art.asImageBitmap(), item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        MetroText(item.title, size = 24.sp, maxLines = 2, modifier = Modifier.padding(top = 8.dp))
        MetroText(item.artist.ifBlank { item.album }, size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TransportButton(Transport.Previous, "music:side:prev", ink, stringResource(R.string.np_previous), 56.dp) { PlayerEngine.previous() }
            TransportButton(if (state.playing) Transport.Pause else Transport.Play, "music:side:toggle", ink, stringResource(if (state.playing) R.string.np_pause else R.string.np_play), 56.dp) { PlayerEngine.toggle() }
            TransportButton(Transport.Next, "music:side:next", ink, stringResource(R.string.np_next), 56.dp) { PlayerEngine.next() }
        }
        com.metrowin.launcher.player.QueueList(state, Modifier.weight(1f), ink = ink, faint = LocalMetroColors.current.subtle)
    }
}

/** What plays now, in a line over the bar: its picture, its name, and previous, play or pause, next; a touch opens Now Playing. Nothing when nothing plays. */
@Composable
private fun NowStrip(onOpen: () -> Unit, resume: PlayItem?, onResume: () -> Unit) {
    val state = PlayerEngine.state
    val item = state.item?.takeUnless { state.failed }
    // Nothing plays but the queue of the last time was kept: one line to go on from where it was.
    if (item == null) {
        if (resume != null) {
            MetroText(
                stringResource(R.string.music_resume_queue, resume.title), Modifier.fillMaxWidth().padding(top = 4.dp).background(LocalMetroColors.current.background).metroPress(onClick = onResume).padding(horizontal = SIDE, vertical = 12.dp).testTag("music:resume"),
                size = 18.sp, color = LocalAccent.current, maxLines = 1,
            )
        }
        return
    }
    var now by remember { mutableLongStateOf(PlayerEngine.positionNow()) }
    LaunchedWhileStarted(item.uri) { while (true) { now = PlayerEngine.positionNow(); delay(500) } }
    val fraction = if (state.duration > 0) (now.toFloat() / state.duration).coerceIn(0f, 1f) else 0f
    val accent = LocalAccent.current
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp).background(LocalMetroColors.current.background)
            // A thin line of where the item is, at the top of the strip.
            .drawBehind { drawRect(accent, Offset.Zero, androidx.compose.ui.geometry.Size(size.width * fraction, 2.dp.toPx())) }
            .metroPress(onClick = onOpen).padding(start = SIDE, end = 8.dp)
            .semantics { contentDescription = item.title }.testTag("music:now"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).background(accent), contentAlignment = Alignment.Center) {
            val art = state.art
            if (art == null) MetroText(if (item.video) "▶" else "♪", size = 22.sp)
            else Image(art.asImageBitmap(), null, Modifier.size(52.dp), contentScale = ContentScale.Crop)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            MetroText(item.title, size = 18.sp, maxLines = 1, modifier = Modifier.testTag("music:now:title"))
            MetroText(item.artist.ifBlank { item.album }, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
        }
        TransportButton(Transport.Previous, "music:now:prev", LocalMetroColors.current.foreground, stringResource(R.string.np_previous), 44.dp) { PlayerEngine.previous() }
        TransportButton(if (state.playing) Transport.Pause else Transport.Play, "music:now:toggle", LocalMetroColors.current.foreground, stringResource(if (state.playing) R.string.np_pause else R.string.np_play), 44.dp) { PlayerEngine.toggle() }
        TransportButton(Transport.Next, "music:now:next", LocalMetroColors.current.foreground, stringResource(R.string.np_next), 44.dp) { PlayerEngine.next() }
    }
}

@Composable
private fun Empty(tag: String, text: Int = R.string.music_empty) {
    MetroText(stringResource(text), Modifier.padding(horizontal = SIDE).testTag(tag), size = 18.sp, color = LocalMetroColors.current.subtle)
}

@Composable
private fun name(text: String) = text.ifEmpty { stringResource(R.string.music_unknown) }

@Composable
private fun Row2(title: String, subtitle: String, modifier: Modifier, lead: @Composable () -> Unit = {}, trail: String = "", accent: Boolean = false) {
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = SIDE), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        lead()
        Column(Modifier.weight(1f)) {
            MetroText(title, size = 20.sp, maxLines = 1, color = if (accent) LocalAccent.current else LocalMetroColors.current.foreground)
            if (subtitle.isNotEmpty()) MetroText(subtitle, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
        }
        if (trail.isNotEmpty()) MetroText(trail, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, tabular = true)
    }
}

/** A square of the accent that shows a picture when [load] gives one (off the main thread), and [glyph] until then or when there is none. */
@Composable
private fun Art(key: Any, modifier: Modifier, glyph: String = "♪", glyphSize: Int = 24, load: (android.content.Context, Int) -> android.graphics.Bitmap?) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { 200.dp.roundToPx() }
    val bitmap by produceState<android.graphics.Bitmap?>(null, key) { value = withContext(Dispatchers.IO) { load(context, px) } }
    Box(modifier.background(LocalAccent.current), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image == null) MetroText(glyph, size = glyphSize.sp)
        else Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** The cover of an album, loaded off the main thread; a square in the accent with a note until it is there (or when there is none). */
@Composable
private fun Cover(track: Track, size: Int = 48) = Art(track.albumId to track.id, Modifier.size(size.dp), glyphSize = size / 2) { context, px -> MusicCovers.load(context, track, px) }

/** The hub starts with what was played last, as tiles that turn in: a touch plays it again, with the same list after it. */
@Composable
private fun HistoryPage(history: List<PlayItem>, onPlay: (PlayItem, List<PlayItem>) -> Unit) {
    if (history.isEmpty()) return Empty("music:history:empty", R.string.music_history_empty)
    LazyVerticalGrid(
        GridCells.Fixed(2), Modifier.fillMaxSize().testTag("music:history"), contentPadding = PaddingValues(start = SIDE, end = SIDE, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(history, key = { _, it -> it.uri }) { i, item ->
            Column(Modifier.flipIn(i).metroPress(onClick = { onPlay(item, history) }).testTag("music:played:$i")) {
                if (item.video) Art(item.mediaId, Modifier.fillMaxWidth().aspectRatio(1f), "▶", 40) { c, px -> VideoThumbs.load(c, item.mediaId, px) }
                else Art(item.albumId to item.mediaId, Modifier.fillMaxWidth().aspectRatio(1f), "♪", 40) { c, px -> MusicCovers.load(c, Track(item.mediaId, item.title, albumId = item.albumId), px) }
                MetroText(item.title, size = 17.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                MetroText(item.artist.ifBlank { item.album }, size = 13.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
            }
        }
    }
}

/** The albums added last as big tiles, and under them the newest videos. */
@Composable
private fun NewPage(tracks: List<Track>, videos: List<VideoItem>?, onOpenAlbum: (MusicAlbum) -> Unit, onPlayVideo: (VideoItem, List<VideoItem>) -> Unit) {
    val albums = remember(tracks) { MusicLibrary.newAlbums(tracks) }
    val fresh = remember(videos) { videos?.let { VideoLibrary.newest(it, 6) }.orEmpty() }
    if (albums.isEmpty() && fresh.isEmpty()) return Empty("music:new:empty")
    LazyVerticalGrid(
        GridCells.Fixed(2), Modifier.fillMaxSize().testTag("music:new-page"), contentPadding = PaddingValues(start = SIDE, end = SIDE, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(albums, key = { _, a -> "album:${a.key}" }) { i, album ->
            Column(Modifier.flipIn(i).metroPress(onClick = { onOpenAlbum(album) }).testTag("music:newalbum:${album.name}")) {
                Art(album.albumId to album.tracks.first().id, Modifier.fillMaxWidth().aspectRatio(1f), "♪", 40) { c, px -> MusicCovers.load(c, album.tracks.first(), px) }
                MetroText(name(album.name), size = 17.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                MetroText(name(album.artist), size = 13.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
            }
        }
        if (fresh.isNotEmpty()) {
            item(key = "videos:header", span = { GridItemSpan(maxLineSpan) }) {
                MetroText(stringResource(R.string.music_videos), Modifier.padding(top = 12.dp), size = 27.sp, color = LocalAccent.current)
            }
            itemsIndexed(fresh, key = { _, v -> "video:${v.id}" }) { i, video ->
                Column(Modifier.flipIn(i).metroPress(onClick = { onPlayVideo(video, fresh) }).testTag("music:newvideo:${video.id}")) {
                    Art(video.id, Modifier.fillMaxWidth().aspectRatio(16f / 9f), "▶", 36) { c, px -> VideoThumbs.load(c, video.id, px) }
                    MetroText(video.title, size = 15.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

/** The collection: the lists as big words, with how much is in each, the songs shuffled from the first row, and a line of numbers over them. */
@Composable
private fun CollectionPage(tracks: List<Track>, albums: Int, playlists: Int, folders: Int, extras: MusicExtras, dupes: Int, onOpen: (MusicSection) -> Unit) {
    val resources = LocalContext.current.resources
    val artists = remember(tracks) { MusicLibrary.artists(tracks).size }
    val genres = remember(tracks) { MusicLibrary.genres(tracks).size }
    val most = remember(tracks, extras.counts) { MusicLibrary.mostPlayed(tracks, extras.counts).size }
    val never = remember(tracks, extras.counts) { tracks.count { extras.counts.count(it.id.toString()) == 0 } }
    val sub = mapOf(
        MusicSection.Artists to resources.getQuantityString(R.plurals.music_artists_count, artists, artists),
        MusicSection.Albums to resources.getQuantityString(R.plurals.music_albums_count, albums, albums),
        MusicSection.Songs to resources.getQuantityString(R.plurals.music_songs_count, tracks.size, tracks.size),
        MusicSection.Genres to resources.getQuantityString(R.plurals.music_genres_count, genres, genres),
        MusicSection.Playlists to resources.getQuantityString(R.plurals.music_playlists_count, playlists, playlists),
        MusicSection.MostPlayed to resources.getQuantityString(R.plurals.music_songs_count, most, most),
        MusicSection.NeverPlayed to resources.getQuantityString(R.plurals.music_songs_count, never, never),
        MusicSection.Folders to resources.getQuantityString(R.plurals.music_folders_count, folders, folders),
        MusicSection.Duplicates to resources.getQuantityString(R.plurals.music_dupes_count, dupes, dupes),
    )
    val visible = MusicSection.entries.filter { (it != MusicSection.Genres || genres > 0) && (it != MusicSection.Duplicates || dupes > 0) }
    LazyColumn(Modifier.fillMaxSize().testTag("music:collection"), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (tracks.isNotEmpty()) item(key = "numbers") {
            val today = extras.todayMinutes.takeIf { it > 0 }?.let { " · " + resources.getString(R.string.music_minutes_today, it) }.orEmpty()
            MetroText(sub.getValue(MusicSection.Songs) + today, Modifier.padding(horizontal = SIDE).testTag("music:numbers"), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
        }
        if (tracks.isNotEmpty()) item(key = "shuffle") {
            MetroText(
                stringResource(R.string.music_shuffle_all), Modifier.featherIn(0).fillMaxWidth().metroPress(onClick = extras.onShuffleAll).padding(horizontal = SIDE, vertical = 8.dp).testTag("music:shuffle"),
                size = 34.sp, color = LocalAccent.current, maxLines = 1,
            )
        }
        itemsIndexed(visible, key = { _, it -> it.name }) { i, entry ->
            Column(Modifier.featherIn(i + 1).fillMaxWidth().metroPress(onClick = { onOpen(entry) }).padding(horizontal = SIDE, vertical = 6.dp).testTag("music:collection:${entry.name}")) {
                MetroText(stringResource(entry.title), size = 40.sp, maxLines = 1)
                MetroText(sub.getValue(entry), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
            }
        }
    }
}

@Composable
private fun GenreList(genres: List<Pair<String, Int>>, onOpen: (String) -> Unit) {
    if (genres.isEmpty()) return Empty("music:genres:empty")
    val resources = LocalContext.current.resources
    LazyColumn(Modifier.fillMaxSize().testTag("music:genres"), contentPadding = PaddingValues(bottom = 16.dp)) {
        itemsIndexed(genres, key = { _, g -> g.first }) { i, (name, count) ->
            Row2(name, resources.getQuantityString(R.plurals.music_songs_count, count, count), Modifier.featherIn(i, name).metroPress(onClick = { onOpen(name) }).testTag("music:genre:$name"))
        }
    }
}

/** Songs that look like the same one, in groups, with the folder and the size of each copy; the launcher deletes nothing, it opens Files. */
@Composable
private fun DuplicatesPage(groups: List<List<Track>>, onOpenFiles: () -> Unit) {
    val context = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().testTag("music:dupes"), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "hint") {
            Column(Modifier.padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MetroText(stringResource(R.string.music_dupes_hint), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE)
                MetroButton(stringResource(R.string.music_open_files), Modifier.fillMaxWidth().testTag("music:dupes:files"), onClick = onOpenFiles)
            }
        }
        if (groups.isEmpty()) item(key = "none") { MetroText(stringResource(R.string.music_dupes_empty), Modifier.padding(horizontal = SIDE, vertical = 8.dp), size = 18.sp, color = LocalMetroColors.current.subtle) }
        groups.forEachIndexed { g, copies ->
            item(key = "g$g") { Row2(name(copies.first().title), listOf(copies.first().artist, MusicLibrary.duration(copies.first().durationMs)).filter { it.isNotEmpty() }.joinToString(" · "), Modifier.testTag("music:dupe:$g")) }
            itemsIndexed(copies, key = { _, t -> "c$g:${t.id}" }) { _, t ->
                val size = if (t.size > 0) android.text.format.Formatter.formatShortFileSize(context, t.size) else ""
                MetroText(listOf(t.folder.trimEnd('/').ifEmpty { "/" }, size).filter { it.isNotEmpty() }.joinToString(" · "), Modifier.padding(horizontal = SIDE * 2, vertical = 2.dp), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 2)
            }
        }
    }
}

/** The folders the user picked, and the songs and videos inside the one that is open; a touch plays from it with the folder as the queue, a long touch takes a folder out of the list. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FoldersView(
    folders: List<String>, open: String?, files: List<FolderFile>?, onAdd: () -> Unit, onOpen: (String) -> Unit, onRemove: (String) -> Unit, onPlay: (List<FolderFile>, Int) -> Unit,
    onMore: (FolderFile) -> Unit = {},
) {
    if (open != null) {
        when {
            files == null -> MetroText(stringResource(R.string.music_folder_reading), Modifier.padding(horizontal = SIDE).testTag("music:folder:loading"), size = 18.sp, color = LocalMetroColors.current.subtle)
            files.isEmpty() -> Empty("music:folder:empty", R.string.music_folder_empty)
            else -> LazyColumn(Modifier.fillMaxSize().testTag("music:folder-files"), contentPadding = PaddingValues(bottom = 16.dp)) {
                itemsIndexed(files, key = { _, f -> f.uri }) { i, file ->
                    Row2(
                        file.title, file.folder.trim('/'), Modifier.featherIn(i, file.uri).metroPress(onClick = { onPlay(files, i) }, onLongClick = { onMore(file) }).testTag("music:folder-file:$i"),
                        lead = { Box(Modifier.size(40.dp).background(LocalAccent.current), contentAlignment = Alignment.Center) { MetroText(if (file.video) "▶" else "♪", size = 18.sp) } },
                    )
                }
            }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("music:folders"), contentPadding = PaddingValues(bottom = 16.dp)) {
        item { MetroButton(stringResource(R.string.music_folder_add), Modifier.padding(horizontal = SIDE, vertical = 4.dp).fillMaxWidth().testTag("music:folder-add"), onClick = onAdd) }
        if (folders.isEmpty()) item { MetroText(stringResource(R.string.music_folders_hint), Modifier.padding(horizontal = SIDE, vertical = 8.dp).testTag("music:folders:empty"), size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE) }
        else item { MetroText(stringResource(R.string.music_folder_remove_hint), Modifier.padding(horizontal = SIDE, vertical = 4.dp), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle) }
        itemsIndexed(folders, key = { _, f -> f }) { i, tree ->
            Row2(FolderRules.label(tree), "", Modifier.featherIn(i, tree).metroPress(onClick = { onOpen(tree) }, onLongClick = { onRemove(tree) }).testTag("music:folder:$i"))
        }
    }
}
@Composable
private fun VideosPage(videos: List<VideoItem>?, allowed: Boolean, onAllow: () -> Unit, onPlay: (VideoItem, List<VideoItem>) -> Unit, onQueue: (VideoItem, Boolean) -> Unit) {
    val context = LocalContext.current
    val book = remember(videos) { PlayerPrefs(context).resumeBook() }
    val watched = remember(videos) { PlayerPrefs(context).watchedBook() }
    var onlyNew by remember { mutableStateOf(false) }
    var queuing by remember { mutableStateOf<VideoItem?>(null) }
    queuing?.let { video ->
        DialogFrame(onCancel = { queuing = null }) {
            MetroText(video.title.ifEmpty { stringResource(R.string.music_unknown) }, size = 22.sp, maxLines = 2)
            MetroButton(stringResource(R.string.music_play_next), Modifier.fillMaxWidth().testTag("music:video:queue-next")) { onQueue(video, true); queuing = null }
            MetroButton(stringResource(R.string.music_add_queue), Modifier.fillMaxWidth().padding(top = 8.dp).testTag("music:video:queue-end")) { onQueue(video, false); queuing = null }
        }
    }
    when {
        !allowed -> PermissionAsk(stringResource(R.string.music_videos_allow_why), "music:videos:allow", onAllow, Modifier.padding(horizontal = SIDE).testTag("music:videos:permission"))
        videos == null -> MetroText(stringResource(R.string.music_loading), Modifier.padding(horizontal = SIDE).testTag("music:videos:loading"), size = 18.sp, color = LocalMetroColors.current.subtle)
        videos.isEmpty() -> Empty("music:videos:empty", R.string.music_videos_empty)
        else -> LazyColumn(Modifier.fillMaxSize().testTag("music:videos"), contentPadding = PaddingValues(bottom = 16.dp)) {
            item { MetroButton(stringResource(if (onlyNew) R.string.pl_filter_all else R.string.pl_filter_unwatched), Modifier.padding(horizontal = SIDE, vertical = 4.dp).fillMaxWidth().testTag("music:videos:filter")) { onlyNew = !onlyNew } }
            val shown = if (onlyNew) videos.filter { VideoReader.uriOf(it.id).toString() !in watched } else videos
            itemsIndexed(shown, key = { _, v -> v.id }) { i, video ->
                val seenText = if (VideoReader.uriOf(video.id).toString() in watched) stringResource(R.string.pl_watched) else ""
                val sub = listOf(video.folder, VideoLibrary.quality(video.height), clock(video.durationMs).takeIf { video.durationMs > 0 }.orEmpty(), seenText).filter { it.isNotEmpty() }.joinToString(" · ")
                Row2(
                    video.title.ifEmpty { stringResource(R.string.music_unknown) }, sub,
                    Modifier.featherIn(i, video.id).metroPress(onClick = { onPlay(video, shown) }, onLongClick = { queuing = video }, longClickLabel = stringResource(R.string.music_add_queue)).testTag("music:video:${video.id}"),
                    lead = {
                        Box {
                            Art(video.id, Modifier.width(96.dp).aspectRatio(16f / 9f), "▶", 20) { c, px -> VideoThumbs.load(c, video.id, px) }
                            // The part already watched, as a thin white line under the picture.
                            val seen = if (video.durationMs > 0) book[VideoReader.uriOf(video.id).toString()].toFloat() / video.durationMs else 0f
                            if (seen > 0f) Box(Modifier.align(Alignment.BottomStart).width(96.dp * seen.coerceAtMost(1f)).height(3.dp).background(Color.White))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ArtistList(artists: List<MusicArtist>, onOpen: (String) -> Unit) {
    if (artists.isEmpty()) return Empty("music:artists:empty")
    val resources = LocalContext.current.resources
    Lettered(artists.groupBy { MusicLibrary.letterOf(it.name) }.toList(), "music:artists", { it.name }) { artist, i ->
        Row2(
            name(artist.name), "${resources.getQuantityString(R.plurals.music_albums_count, artist.albums, artist.albums)} · ${resources.getQuantityString(R.plurals.music_songs_count, artist.tracks, artist.tracks)}",
            Modifier.featherIn(i, artist.name).metroPress(onClick = { onOpen(artist.name) }).testTag("music:artist:${artist.name}"),
        )
    }
}

@Composable
private fun AlbumList(albums: List<MusicAlbum>, tag: String, onOpen: (MusicAlbum) -> Unit) {
    if (albums.isEmpty()) return Empty("$tag:empty")
    val resources = LocalContext.current.resources
    LazyColumn(Modifier.fillMaxSize().testTag(tag), contentPadding = PaddingValues(bottom = 16.dp)) {
        itemsIndexed(albums, key = { _, it -> it.key }) { i, album ->
            Row2(
                name(album.name), "${name(album.artist)} · ${resources.getQuantityString(R.plurals.music_songs_count, album.tracks.size, album.tracks.size)}",
                Modifier.featherIn(i, album.key).metroPress(onClick = { onOpen(album) }).testTag("music:album:${album.name}"),
                lead = { Cover(album.tracks.first()) },
            )
        }
    }
}

@Composable
private fun AlbumSongs(album: MusicAlbum, onPlay: (Track) -> Unit, onPlayAlbum: (MusicAlbum) -> Unit, onMore: (Track) -> Unit) {
    Column(Modifier.fillMaxSize().testTag("music:album-songs")) {
        Row(Modifier.padding(horizontal = SIDE).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(album.tracks.first(), 72)
            Column(Modifier.weight(1f)) {
                MetroText(name(album.name), size = 22.sp, maxLines = 2)
                MetroText(listOf(name(album.artist), album.year.takeIf { it > 0 }?.toString().orEmpty()).filter { it.isNotEmpty() }.joinToString(" · "), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
            }
        }
        MetroButton(stringResource(R.string.music_play_album), Modifier.padding(horizontal = SIDE, vertical = 4.dp).fillMaxWidth().testTag("music:play-album")) { onPlayAlbum(album) }
        SongList(album.tracks, "music:album-tracks", { t, _ -> onPlay(t) }, onMore, numbered = true)
    }
}

/** Songs in a column. With [letters] (the whole collection) they are under their letter, and a touch on a letter opens the jump list. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongList(
    tracks: List<Track>, tag: String, onPlay: (Track, List<Track>) -> Unit, onMore: (Track) -> Unit, numbered: Boolean = false,
    onLong: ((Track) -> Unit)? = null, letters: Boolean = false, countOf: ((Track) -> Int)? = null,
) {
    if (tracks.isEmpty()) return Empty("$tag:empty")
    @Composable
    fun row(track: Track, i: Int) {
        val sub = if (numbered) "" else listOf(track.artist, track.album).filter { it.isNotEmpty() }.joinToString(" · ")
        Row2(
            (if (numbered && track.number > 0) "${track.number}  " else "") + name(track.title), sub,
            Modifier.featherIn(i, track.id).metroPress(onClick = { onPlay(track, tracks) }, onLongClick = { (onLong ?: onMore)(track) }).testTag("music:song:${track.id}"),
            trail = countOf?.let { "×${it(track)}" } ?: MusicLibrary.duration(track.durationMs),
            // The song that plays now is in the accent colour.
            accent = PlayerEngine.state.item?.let { !it.video && it.mediaId == track.id } == true,
        )
    }
    if (letters && tracks.size > LETTERS_FROM) Lettered(tracks.groupBy { MusicLibrary.letterOf(it.title) }.toList(), tag, { it.id }) { t, i -> row(t, i) }
    else LazyColumn(Modifier.fillMaxSize().testTag(tag), contentPadding = PaddingValues(bottom = 16.dp)) {
        itemsIndexed(tracks, key = { _, it -> it.id }) { i, track -> row(track, i) }
    }
}

/** From this many songs on the collection has letters (a short list does not need a jump list). */
private const val LETTERS_FROM = 12

/** A column of rows under accent letters; a touch on a letter opens the jump list of Windows Phone, whose letter takes the list there. */
@Composable
private fun <T> Lettered(groups: List<Pair<String, List<T>>>, tag: String, key: (T) -> Any, row: @Composable (T, Int) -> Unit) {
    val state: LazyListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var jump by remember { mutableStateOf(false) }
    val starts = remember(groups) { var at = 0; groups.associate { (letter, list) -> letter to at.also { at += list.size + 1 } } }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag(tag), state = state, contentPadding = PaddingValues(bottom = 16.dp)) {
            groups.forEach { (letter, list) ->
                item(key = "letter:$letter") {
                    MetroText(letter.lowercase(), Modifier.padding(start = SIDE, top = 8.dp).metroPress(onClick = { jump = true }).testTag("music:letter:$letter"), size = 32.sp, color = LocalAccent.current)
                }
                itemsIndexed(list, key = { _, it -> key(it) }) { i, item -> row(item, i) }
            }
        }
        if (jump) {
            val keys = remember(groups) { ('A'..'Z').map { it.toString() } + groups.map { it.first }.filter { it != "#" && it[0] !in 'A'..'Z' } + "#" }
            JumpList(keys, groups.map { it.first }.toSet(), onPick = { letter -> jump = false; scope.launch { state.scrollToItem(starts[letter] ?: 0) } }, onDismiss = { jump = false }, showRecent = false)
        }
    }
}

/** A line of a playlist: a song of the phone or a file of a picked folder, with what it is played as. */
private class PlaylistRow(val key: String, val title: String, val sub: String, val track: Track?, val item: PlayItem)

@Composable
private fun PlaylistPage(
    playlists: MusicPlaylists, version: Int, open: String?, all: List<Track>, query: String, extras: MusicExtras,
    onOpen: (String) -> Unit, onNew: () -> Unit, onPlay: (Track, List<Track>) -> Unit, onDelete: (String) -> Unit, onChanged: () -> Unit, onRenamed: (String) -> Unit,
) {
    val context = LocalContext.current
    val names = remember(version) { playlists.names() }
    val resources = context.resources
    val favorites = stringResource(R.string.music_favorites)
    val isFavorites = open == MusicPlaylists.FAVORITES
    if (open != null && (open in names || isFavorites)) {
        val byId = remember(all) { all.associateBy { it.id } }
        val keys = remember(version, open) { playlists.entriesOf(open) }
        val unknown = stringResource(R.string.music_unknown)
        val rows = remember(keys, all, query) {
            keys.mapNotNull { key ->
                val id = key.toLongOrNull()
                if (id != null) byId[id]?.let { t -> PlaylistRow(key, t.title.ifEmpty { unknown }, listOf(t.artist, t.album).filter { it.isNotEmpty() }.joinToString(" · "), t, PlayItems.of(context, t)) }
                else PlaylistRow(key, entryName(key), "", null, PlayItem(key, entryName(key)))
            }.filter { query.isBlank() || it.title.contains(query.trim(), true) || it.sub.contains(query.trim(), true) }
        }
        var reorder by remember(open) { mutableStateOf(false) }
        var renaming by remember(open) { mutableStateOf(false) }
        var copying by remember(open) { mutableStateOf(false) }
        fun play(row: PlaylistRow) {
            // A list of songs of the phone only goes the way the songs always went (the player of the launcher or the music app); files of folders need the player of the launcher.
            if (rows.all { it.track != null }) onPlay(row.track!!, rows.map { it.track!! }) else extras.onPlayItems(rows.map { it.item }, rows.indexOf(row))
        }
        Column(Modifier.fillMaxSize().testTag("music:playlist")) {
            MetroText(if (isFavorites) favorites else open, Modifier.padding(horizontal = SIDE), size = 22.sp, maxLines = 2)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = SIDE, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isFavorites) {
                    MetroButton(stringResource(R.string.music_rename_list), Modifier.testTag("music:rename-list")) { renaming = true }
                    MetroButton(stringResource(R.string.music_duplicate_list), Modifier.testTag("music:duplicate-list")) { copying = true }
                }
                MetroButton(stringResource(if (reorder) R.string.music_reorder_done else R.string.music_reorder), Modifier.testTag("music:reorder")) { reorder = !reorder }
                MetroButton(stringResource(R.string.music_export_list), Modifier.testTag("music:export-list")) { extras.onExport(open) }
                if (!isFavorites) MetroButton(stringResource(R.string.music_delete_list), Modifier.testTag("music:delete-list")) { onDelete(open) }
            }
            MetroText(stringResource(R.string.music_remove_hint), Modifier.padding(horizontal = SIDE, vertical = 4.dp), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
            if (rows.isEmpty()) Empty("music:playlist-songs:empty")
            else LazyColumn(Modifier.fillMaxSize().testTag("music:playlist-songs"), contentPadding = PaddingValues(bottom = 16.dp)) {
                itemsIndexed(rows, key = { _, r -> r.key }) { i, row ->
                    val at = keys.indexOf(row.key)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row2(
                            row.title, row.sub, Modifier.weight(1f).featherIn(i, row.key).metroPress(onClick = { play(row) }, onLongClick = { playlists.removeEntry(open, row.key); onChanged() }).testTag("music:song:${row.key}"),
                            trail = MusicLibrary.duration(row.track?.durationMs ?: 0L),
                            accent = PlayerEngine.state.item?.let { cur -> !cur.video && row.item.uri == cur.uri } == true,
                        )
                        if (reorder) {
                            val up = stringResource(R.string.music_move_up)
                            val down = stringResource(R.string.music_move_down)
                            MetroButton("↑", Modifier.padding(end = 4.dp).semantics { contentDescription = up }.testTag("music:up:$i")) { playlists.move(open, at, at - 1); onChanged() }
                            MetroButton("↓", Modifier.padding(end = SIDE).semantics { contentDescription = down }.testTag("music:down:$i")) { playlists.move(open, at, at + 1); onChanged() }
                        }
                    }
                }
            }
        }
        if (renaming) NameDialog(R.string.music_rename_list, open, "music:rename", { renaming = false }) { name ->
            if (playlists.rename(open, name)) { renaming = false; onRenamed(MusicPlaylists.clean(name)); onChanged() }
            else android.widget.Toast.makeText(context, R.string.music_list_exists, android.widget.Toast.LENGTH_SHORT).show()
        }
        if (copying) NameDialog(R.string.music_duplicate_list, stringResource(R.string.music_copy_of, open), "music:copy", { copying = false }) { name ->
            val made = playlists.duplicate(open, name)
            if (made != null) { copying = false; onRenamed(made); onChanged() }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("music:playlists"), contentPadding = PaddingValues(bottom = 16.dp)) {
        item { MetroButton(stringResource(R.string.music_new_list), Modifier.padding(horizontal = SIDE, vertical = 4.dp).fillMaxWidth().testTag("music:new"), onClick = onNew) }
        item { MetroButton(stringResource(R.string.music_import_list), Modifier.padding(horizontal = SIDE, vertical = 4.dp).fillMaxWidth().testTag("music:import-list"), onClick = extras.onImport) }
        item(key = "favorites") {
            val count = playlists.entriesOf(MusicPlaylists.FAVORITES).size
            Row2(favorites, resources.getQuantityString(R.plurals.music_songs_count, count, count), Modifier.metroPress(onClick = { onOpen(MusicPlaylists.FAVORITES) }).testTag("music:list:favorites"))
        }
        itemsIndexed(names, key = { _, it -> it }) { i, listName ->
            val count = playlists.entriesOf(listName).size
            Row2(listName, resources.getQuantityString(R.plurals.music_songs_count, count, count), Modifier.featherIn(i, listName).metroPress(onClick = { onOpen(listName) }).testTag("music:list:$listName"))
        }
    }
}
