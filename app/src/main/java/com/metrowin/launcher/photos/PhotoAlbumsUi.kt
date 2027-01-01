package com.metrowin.launcher.photos

import com.metrowin.launcher.ui.anim.metroTween
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.LaunchedWhileStarted
import com.metrowin.launcher.ui.anim.LocalPowerSaving
import com.metrowin.launcher.ui.anim.flipIn
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.start.rememberTouchExploration
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay

private val SIDE = 24.dp
private const val FLIP_MS = 220

/**
 * One picture of a tile that turns over to the next one, like a live tile of Windows Phone: every few seconds (a different moment for each tile and each slot of a mosaic) the face
 * swings round its horizontal axis and the next picture of the album turns in. It stands still with reduced motion, while saving battery, with TalkBack on and with the hub out of sight.
 */
@Composable
private fun LiveThumb(photos: List<Photo>, slot: Int, slots: Int, prefs: PhotoPrefs, modifier: Modifier) {
    var round by remember(photos.size) { mutableIntStateOf(0) }
    val still = LocalReduceMotion.current || LocalPowerSaving.current || rememberTouchExploration()
    if (!still && photos.size > slots) LaunchedWhileStarted(photos.size) {
        delay(3_500L + slot * 450L + photos.first().key.mod(7L) * 350L)
        while (true) {
            round++
            delay(9_000L)
        }
    }
    AnimatedContent(((slot + round * slots) % photos.size), modifier, transitionSpec = { EnterTransition.None togetherWith ExitTransition.None }, label = "live-thumb") { index ->
        val turn by transition.animateFloat(
            transitionSpec = { if (targetState == EnterExitState.Visible) metroTween(FLIP_MS, delayMillis = FLIP_MS) else metroTween(FLIP_MS) },
            label = "flip",
        ) { state -> when (state) { EnterExitState.PreEnter -> -90f; EnterExitState.Visible -> 0f; EnterExitState.PostExit -> 90f } }
        Box(Modifier.fillMaxSize().graphicsLayer { rotationX = turn; cameraDistance = 12f * density }) {
            Thumb(photos[index % photos.size], Modifier.fillMaxSize(), prefs, fill = true)
        }
    }
}

/** The face of an album tile: its pictures, one or a mosaic of four, turning over. An album with no picture is a block of the accent colour with the sign of an album. */
@Composable
private fun TileFace(photos: List<Photo>, prefs: PhotoPrefs) {
    val shown = remember(photos) { photos.take(12) }
    when {
        shown.isEmpty() -> Box(Modifier.fillMaxSize().background(LocalAccent.current), contentAlignment = Alignment.Center) { PhotoIconView(PhotoIcon.Album, size = 48.dp, color = Color.White) }
        prefs[PhotoOption.Mosaic] && shown.size >= 4 -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (row in 0..1) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (col in 0..1) LiveThumb(shown, row * 2 + col, 4, prefs, Modifier.weight(1f).fillMaxHeight())
            }
        }
        else -> LiveThumb(shown, 0, 1, prefs, Modifier.fillMaxSize())
    }
}

/** A tile of the albums page: the live face, and the name and the count over a dark band at the foot, as the tiles of the Photos hub of Windows Phone. */
@Composable
internal fun AlbumTile(label: String, count: String, photos: List<Photo>, prefs: PhotoPrefs, tag: String, index: Int, onClick: () -> Unit, onLongClick: (() -> Unit)? = null, longLabel: String? = null, ratio: Float = 1f) {
    Box(
        Modifier.aspectRatio(ratio).flipIn(minOf(index, 10)).metroPress(onClick = onClick, onLongClick = onLongClick, longClickLabel = longLabel)
            .semantics { contentDescription = "$label, $count" }.testTag(tag),
    ) {
        TileFace(photos, prefs)
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))).padding(start = 8.dp, end = 8.dp, top = 18.dp, bottom = 6.dp),
        ) {
            MetroText(label, size = 17.sp, weight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
            MetroText(count, size = 12.sp, weight = FontWeight.Normal, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
        }
    }
}

/** The tile that starts a new album. */
@Composable
private fun NewAlbumTile(index: Int, onClick: () -> Unit) {
    val colors = LocalMetroColors.current
    Box(
        Modifier.aspectRatio(1f).flipIn(index).metroPress(onClick = onClick).background(colors.surface).testTag("photos:new-album"),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PhotoIconView(PhotoIcon.Add, size = 40.dp)
            MetroText(stringResource(R.string.hf_new_album), size = 16.sp, color = colors.subtle, maxLines = 1)
        }
    }
}

/** The pictures of an album of the hub, with its name over them and a way in for more. */
@Composable
private fun HubAlbumPage(album: HubAlbum, list: List<Photo>, ctx: GridContext, onPick: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = SIDE, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                MetroText(album.name, size = 22.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.testTag("photos:album:name"))
                if (album.note.isNotEmpty()) MetroText(album.note, size = 15.sp, weight = FontWeight.Normal, maxLines = 3)
                MetroText(context.resources.getQuantityString(R.plurals.ph_count, list.size, list.size) + if (album.kind == AlbumKind.Category) " · " + stringResource(R.string.hf_category_tag) else "", size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
            }
            Box(Modifier.metroPress(onClick = onPick).padding(8.dp).semantics { contentDescription = context.getString(R.string.hf_pick_more) }.testTag("photos:album:pick")) { PhotoIconView(PhotoIcon.Add) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (list.isEmpty()) Column(Modifier.fillMaxWidth().padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                EmptyNote("photos:album:empty", stringResource(if (album.follows.isNotEmpty()) R.string.hf_album_empty_followed else R.string.hf_album_empty))
                MetroButton(stringResource(R.string.hf_pick_more), onClick = onPick)
            } else PhotoList(list, ctx, "photos:album")
        }
    }
}

/**
 * The first page of the hub: the albums of the hub (and categories) and the folders of the phone, as tiles that turn over. A tile of a folder opens its pictures; one of the hub
 * has a long press for its commands. [open] is "hub:id" for an album of the hub, the key of a folder otherwise.
 */
@Composable
internal fun AlbumsPage(
    derived: Derived, open: String?, ctx: GridContext, hub: PhotoHub,
    onAlbum: (String?) -> Unit, onNew: () -> Unit, onMenu: (HubAlbum) -> Unit, onPick: (HubAlbum) -> Unit,
) {
    val prefs = ctx.prefs
    val folders = derived.folders
    val mine = open?.takeIf { it.startsWith("hub:") }?.let { key -> hub.albums.firstOrNull { it.id == key.removePrefix("hub:") } }
    if (mine != null) return HubAlbumPage(mine, remember(derived, mine.id, mine.order) { mine.order.sort(derived.albumPhotos[mine.id].orEmpty()) }, ctx) { onPick(mine) }
    val inside = folders.firstOrNull { it.key == open }
    if (inside != null) return PhotoList(inside.photos, ctx, "photos:album")
    if (folders.isEmpty() && hub.albums.isEmpty()) return EmptyNote("photos:albums:empty")
    val other = stringResource(R.string.photos_other)
    val context = LocalContext.current
    val count = { n: Int -> context.resources.getQuantityString(R.plurals.ph_count, n, n) }
    val longLabel = stringResource(R.string.hf_album_commands)
    // Two albums of the same name on different storages keep the storage in the label.
    // The folder the hub made for an album is that album: not listed a second time under the folders of the phone.
    val mineFolders = hub.albums.flatMapTo(HashSet()) { AlbumFolders.own(it) }
    val listed = folders.filterNot { f -> f.photos.all { it.folder in mineFolders } }
    val repeated = remember(folders) { folders.groupingBy { it.name }.eachCount().filterValues { it > 1 }.keys }
    val category = stringResource(R.string.hf_category_tag)
    val mineSorted = remember(hub.albums, derived, prefs.albumSort) { AlbumSorts.hub(hub.albums, derived.albumPhotos, prefs.albumSort) }
    LazyVerticalGrid(
        GridCells.Adaptive(130.dp), Modifier.fillMaxSize().testTag("photos:albums"), contentPadding = PaddingValues(start = SIDE, end = SIDE, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(mineSorted, key = { "hub:${it.id}" }, span = { GridItemSpan(if (it.big) maxLineSpan else 1) }) { album ->
            val list = AlbumSorts.coverFirst(derived.albumPhotos[album.id].orEmpty(), album.cover)
            AlbumTile(
                album.name, count(list.size) + years(list) + if (album.kind == AlbumKind.Category) " · $category" else if (album.smart != null) " · ${stringResource(R.string.hf_smart_tag)}" else "", list, prefs, "hub-album:${album.name}", 1,
                onClick = { onAlbum("hub:${album.id}") }, onLongClick = { onMenu(album) }, longLabel = longLabel, ratio = if (album.big) 2f else 1f,
            )
        }
        item(key = "new") { NewAlbumTile(0, onNew) }
        if (hub.albums.isNotEmpty()) item(key = "folders", span = { GridItemSpan(maxLineSpan) }) {
            MetroText(stringResource(R.string.hf_on_phone), size = 20.sp, color = LocalAccent.current, modifier = Modifier.padding(top = 8.dp))
        }
        items(listed, key = { it.key }) { album ->
            val label = album.name.ifEmpty { other } + if (album.name in repeated && album.volume.isNotEmpty()) " · ${album.volume}" else ""
            AlbumTile(label, count(album.photos.size), album.photos, prefs, "album:${album.name}", 2, onClick = { onAlbum(album.key) })
        }
    }
}

/** " · 2019–2025": the years an album spans. */
private fun years(list: List<Photo>): String {
    if (list.isEmpty()) return ""
    val from = PhotoLibrary.dayOf(list.minBy { it.takenAt }).year
    val to = PhotoLibrary.dayOf(list.maxBy { it.takenAt }).year
    return " · " + if (from == to) "$from" else "$from–$to"
}
