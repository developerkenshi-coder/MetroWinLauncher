package com.metrowin.launcher.music

import android.Manifest
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.files.FilesActivity
import com.metrowin.launcher.player.ListenTime
import com.metrowin.launcher.player.PlayCounts
import com.metrowin.launcher.player.PlayItem
import com.metrowin.launcher.player.PlayItems
import com.metrowin.launcher.player.PlayerEngine
import com.metrowin.launcher.player.PlayerPrefs
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.mini.MiniActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The Music + Videos hub: the songs and the videos of the phone, and playlists of its own, read from MediaStore. It only reads. A song or a video
 * is played by the player of the launcher (see [PlayerEngine]), unless the user chose to hand the songs to a music app (see [MusicPlay]).
 */
class MusicActivity : MiniActivity() {
    @Composable
    override fun Content() {
        val context = LocalContext.current
        var allowed by remember { mutableStateOf(hasAccess(context, audioPermission())) }
        var videosAllowed by remember { mutableStateOf(hasAccess(context, videoPermission())) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = hasAccess(context, audioPermission()) }
        val askVideos = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { videosAllowed = hasAccess(context, videoPermission()) }
        var tracks by remember { mutableStateOf<List<Track>?>(null) }
        var videos by remember { mutableStateOf<List<VideoItem>?>(null) }
        var reload by remember { mutableIntStateOf(0) }
        var reloadVideos by remember { mutableIntStateOf(0) }
        val playlists = remember { MusicPlaylists(context) }
        val prefs = remember { PlayerPrefs(context) }
        var integrated by remember { mutableStateOf(prefs.integrated) }
        var history by remember { mutableStateOf(emptyList<PlayItem>()) }
        var counts by remember { mutableStateOf(PlayCounts()) }
        var todayMinutes by remember { mutableIntStateOf(0) }
        var resume by remember { mutableStateOf<PlayItem?>(null) }
        var sort by remember { mutableStateOf(SortBy.entries.getOrElse(prefs.musicSort) { SortBy.Name }) }
        var options by remember { mutableStateOf(false) }
        var refresh by remember { mutableIntStateOf(0) }
        var exporting by remember { mutableStateOf<String?>(null) }
        val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(M3u.MIME)) { uri ->
            val name = exporting
            exporting = null
            if (uri != null && name != null) {
                val text = M3u.export(
                    playlists.entriesOf(name).mapNotNull { key ->
                        val id = key.toLongOrNull()
                        if (id == null) M3uLine(entryName(key), entryName(key)) else tracks?.firstOrNull { it.id == id }?.let { M3uLine(M3u.pathOf(it), it.title, it.artist) }
                    },
                )
                val ok = runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null }.getOrDefault(false)
                Toast.makeText(context, if (ok) R.string.music_exported else R.string.music_import_failed, Toast.LENGTH_SHORT).show()
            }
        }
        val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().takeIf { b -> b.size <= M3U_MAX_BYTES }?.toString(Charsets.UTF_8) } }.getOrNull()
                val lines = text?.let(M3u::parse).orEmpty()
                if (lines.isEmpty()) Toast.makeText(context, R.string.music_import_failed, Toast.LENGTH_SHORT).show()
                else {
                    val match = M3u.match(lines, tracks.orEmpty())
                    val base = M3u.nameOf(PlayerEngine.displayName(context, uri).orEmpty()).ifBlank { context.getString(R.string.music_playlists) }
                    var name = base
                    var n = 2
                    while (!playlists.create(name) && n < 50) name = "$base $n".also { n++ }
                    match.found.forEach { playlists.add(name, it.id) }
                    refresh++
                    Toast.makeText(context, context.getString(R.string.music_imported, match.found.size, lines.size), Toast.LENGTH_LONG).show()
                }
            }
        }
        val folderStore = remember { MusicFolders(context) }
        var folders by remember { mutableStateOf(folderStore.list()) }
        var openFolder by remember { mutableStateOf<String?>(null) }
        var folderFiles by remember { mutableStateOf<List<FolderFile>?>(null) }
        val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null && folderStore.add(uri)) folders = folderStore.list()
        }
        // The folder that is open is read (off the main thread) each time another one is opened.
        LaunchedEffect(openFolder) {
            folderFiles = null
            openFolder?.let { tree -> folderFiles = withContext(Dispatchers.IO) { folderStore.scan(tree) } }
        }

        // A song that is added or removed while the hub is open shows up: the observer asks for a new reading, a moment after the last change.
        DisposableEffect(Unit) {
            val handler = Handler(Looper.getMainLooper())
            val songs = object : ContentObserver(handler) { override fun onChange(selfChange: Boolean) { reload++ } }
            val films = object : ContentObserver(handler) { override fun onChange(selfChange: Boolean) { reloadVideos++ } }
            context.contentResolver.registerContentObserver(MusicReader.uri, true, songs)
            context.contentResolver.registerContentObserver(VideoReader.uri, true, films)
            onDispose { context.contentResolver.unregisterContentObserver(songs); context.contentResolver.unregisterContentObserver(films) }
        }
        LaunchedEffect(allowed, reload) {
            if (!allowed) return@LaunchedEffect
            if (reload > 0) delay(400)
            tracks = withContext(Dispatchers.IO) { MusicReader.read(context) }
        }
        LaunchedEffect(videosAllowed, reloadVideos) {
            if (!videosAllowed) return@LaunchedEffect
            if (reloadVideos > 0) delay(400)
            videos = withContext(Dispatchers.IO) { VideoReader.read(context) }
        }
        // Listens that could not be sent (scrobbling, when the user turned it on) are tried again when the hub opens.
        LaunchedEffect(Unit) { Scrobbler.flush(context) }
        // What was played, the counters and the queue that was kept are read again each time the player moves on to another item.
        val playing = PlayerEngine.state.item?.uri
        LaunchedEffect(playing) {
            val read = withContext(Dispatchers.IO) {
                Remembered(prefs.played().map { it.item }, prefs.counts(), (prefs.listenedToday(ListenTime.today()) / 60_000L).toInt(), if (playing == null) prefs.savedQueue()?.current else null)
            }
            history = read.history
            counts = read.counts
            todayMinutes = read.minutes
            resume = read.resume
        }

        fun begin(items: List<PlayItem>, at: Int) = PlayItems.open(context, items, at, show = items.getOrNull(at)?.video == true)
        fun items(list: List<Track>) = list.map { PlayItems.of(context, it) }

        MusicScreen(
            tracks, needsPermission = !allowed, onAllow = { ask.launch(audioPermission()) }, playlists = playlists,
            onPlay = { track, list ->
                if (integrated) begin(items(list), list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)) else MusicPlay.song(context, track)
            },
            onPlayAlbum = { album ->
                if (integrated) begin(items(album.tracks), 0) else MusicPlay.album(context, album)
            },
            extras = MusicExtras(
                videos = videos, videosAllowed = videosAllowed, onAllowVideos = { askVideos.launch(videoPermission()) },
                onPlayVideo = { video, list -> begin(list.map(PlayItems::of), list.indexOf(video).coerceAtLeast(0)) },
                onQueueVideo = { video, next -> val item = PlayItems.of(video); if (PlayerEngine.active) PlayerEngine.enqueue(context, listOf(item), next) else begin(listOf(item), 0) },
                history = history, onPlayPlayed = { item, list -> begin(list, list.indexOf(item).coerceAtLeast(0)) },
                onQueue = if (integrated) { track, next -> PlayerEngine.enqueue(context, items(listOf(track)), next) } else null,
                sort = sort, counts = counts, todayMinutes = todayMinutes, resume = resume, onResume = { resume = null; PlayerEngine.restoreQueue(context) },
                showOptions = options, onCloseOptions = { options = false }, refresh = refresh,
                onExport = { name -> exporting = name; export.launch(MusicPlaylists.clean(name).ifEmpty { "playlist" } + ".m3u8") },
                onImport = { import.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl", "text/plain", "application/octet-stream")) },
                onPlayItems = { list, at -> begin(list, at) },
                onOpenFiles = { context.startActivity(Intent(context, FilesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                onShuffleAll = {
                    val all = tracks.orEmpty()
                    if (all.isNotEmpty()) {
                        val list = items(MusicLibrary.songs(all))
                        PlayItems.open(context, list, list.indices.random(), shuffle = true, show = false)
                    }
                },
                onOpenNow = {
                    val target = if (PlayerEngine.state.item?.video == true) com.metrowin.launcher.player.PlayerActivity::class.java else NowPlayingActivity::class.java
                    context.startActivity(Intent(context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                folders = folders, folderFiles = folderFiles, onAddFolder = { pickFolder.launch(null) }, onOpenFolder = { openFolder = it },
                onRemoveFolder = { folderStore.remove(it); folders = folderStore.list() },
                onPlayFolderFile = { files, at ->
                    begin(files.map { PlayItem(it.uri, it.title, album = it.folder.trim('/').substringAfterLast('/'), video = it.video) }, at)
                },
                menu = listOf(
                    AppBarItem(Mark.Play, stringResource(if (integrated) R.string.music_player_app else R.string.music_player_here)) { integrated = !integrated; prefs.integrated = integrated },
                    AppBarItem(Mark.Close, stringResource(R.string.music_forget_history)) { prefs.forgetPlayed(); history = emptyList(); counts = PlayCounts(); resume = null },
                    AppBarItem(Mark.Sort, stringResource(R.string.music_sort, stringResource(sortName(sort)))) { sort = SortBy.entries[(sort.ordinal + 1) % SortBy.entries.size]; prefs.musicSort = sort.ordinal },
                    AppBarItem(Mark.Open, stringResource(R.string.cast_to_tv)) { com.metrowin.launcher.player.CastLink.open(context) },
                    AppBarItem(Mark.Gear, stringResource(R.string.music_options)) { options = true },
                ),
            ),
        )
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) { MusicCovers.trim(); VideoThumbs.trim() }
    }

    /** What the hub reads from the preferences each time the player moves on. */
    private class Remembered(val history: List<PlayItem>, val counts: PlayCounts, val minutes: Int, val resume: PlayItem?)

    private companion object {
        const val M3U_MAX_BYTES = 8 * 1024 * 1024

        fun sortName(sort: SortBy): Int = when (sort) { SortBy.Name -> R.string.music_sort_name; SortBy.Added -> R.string.music_sort_added; SortBy.Year -> R.string.music_sort_year; SortBy.Length -> R.string.music_sort_length }

        fun audioPermission(): String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

        fun videoPermission(): String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_EXTERNAL_STORAGE

        fun hasAccess(context: Context, permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
}
