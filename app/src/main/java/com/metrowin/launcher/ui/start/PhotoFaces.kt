package com.metrowin.launcher.ui.start

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.data.LiveTileData
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.people.PeopleRepo
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.ui.anim.FlipContainer
import com.metrowin.launcher.ui.anim.LaunchedWhileStarted
import com.metrowin.launcher.ui.anim.LocalPowerSaving
import com.metrowin.launcher.ui.anim.metroTween
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext






/** Windows Phone's Cycle template: photos fading into one another, one after the other. */
@Composable
internal fun CycleFace(item: AppItem, photos: List<ImageBitmap>, seed: Int) {
    var index by remember { mutableIntStateOf(0) }
    val reduced = LocalReduceMotion.current
    val saving = LocalPowerSaving.current
    LaunchedWhileStarted(photos.size to (reduced || saving)) {
        // With reduced motion, or while saving battery, the tile keeps its photo.
        if (photos.size < 2 || reduced || saving) return@LaunchedWhileStarted
        // Tiles start at different moments, so the whole screen does not change at once.
        delay(1_000L + seed.mod(16) * 300L)
        while (true) {
            delay(CYCLE_MS)
            index = (index + 1) % photos.size
        }
    }
    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = index % photos.size, animationSpec = metroTween(durationMillis = 900), label = "cycle") { shown ->
            Image(bitmap = photos[shown], contentDescription = null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low, modifier = Modifier.fillMaxSize().slowZoom(shown))
        }
        PhotoLabel(item.label, Modifier.align(Alignment.BottomStart))
    }
}


internal const val CYCLE_MS = 4_500L


/** The tile of a contact: the person's photo over the whole tile, the name on it. Until the photo is read, the glyph. */
@Composable
internal fun PhotoShortcutFace(item: AppItem, size: TileSize, width: Dp, height: Dp, version: Int = 0) {
    val path = item.photoPath
    // Read at the width of the screen or a little more (never over twice of it), not at the size of the file.
    val side = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics.widthPixels
    val photo by produceState<ImageBitmap?>(null, path, side, version) {
        value = path?.let { withContext(Dispatchers.IO) { runCatching { PeopleRepo.decodeSampled({ java.io.File(it).inputStream() }, side)?.asImageBitmap() }.getOrNull() } }
    }
    val bitmap = photo
    if (bitmap == null) {
        StaticFace(item, size, width, height)
    } else {
        Box(Modifier.fillMaxSize()) {
            Image(bitmap = bitmap, contentDescription = null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low, modifier = Modifier.fillMaxSize())
            if (size != TileSize.Small) PhotoLabel(item.label, Modifier.align(Alignment.BottomStart))
        }
    }
}


@Composable
internal fun PhotosFace(item: AppItem, size: TileSize, width: Dp, height: Dp, live: LiveTileData, seed: Int) {
    val photos = live.photos
    if (size != TileSize.Small && photos.isNotEmpty() && com.metrowin.launcher.ui.theme.LocalStyle.current.isClassic) {
        PhotoPeekFace(item, size, width, height, photos, seed)
        return
    }
    FlipContainer(if (size == TileSize.Small) 1 else 1 + photos.size, seed) { face ->
        if (face == 0 || photos.isEmpty()) {
            StaticFace(item, size, width, height)
        } else {
            Box(Modifier.fillMaxSize()) {
                Image(
                    bitmap = photos[(face - 1) % photos.size],
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize(),
                )
                PhotoLabel(item.label, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}

/**
 * The "peek" of Windows Phone: the picture comes down from above over half of the tile (the icon and the name stay in sight below),
 * then over all of it, where the pictures fade into one another, and at last goes back up.
 */
@Composable
private fun PhotoPeekFace(item: AppItem, size: TileSize, width: Dp, height: Dp, photos: List<ImageBitmap>, seed: Int) {
    // How far up the picture is, in heights of the tile: -1 out of sight, -0.5 half, 0 the whole tile.
    val offset = remember { Animatable(-1f) }
    var index by remember { mutableIntStateOf(0) }
    val still = LocalReduceMotion.current || LocalPowerSaving.current
    LaunchedWhileStarted(photos.size to still) {
        if (still) return@LaunchedWhileStarted
        delay(1_000L + seed.mod(16) * 300L)
        while (true) {
            offset.animateTo(-0.5f, metroTween(PEEK_MS))
            delay(CYCLE_MS)
            offset.animateTo(0f, metroTween(PEEK_MS))
            delay(CYCLE_MS)
            if (photos.size > 1) {
                index = (index + 1) % photos.size
                delay(CYCLE_MS)
            }
            offset.animateTo(-1f, metroTween(PEEK_MS))
            index = (index + 1) % photos.size
            delay(CYCLE_MS)
        }
    }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        StaticFace(item, size, width, height)
        val shownAtAll by remember { derivedStateOf { offset.value > -1f } }
        if (shownAtAll) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationY = offset.value * this.size.height }.clipToBounds()) {
                Crossfade(index % photos.size, animationSpec = metroTween(durationMillis = 900), label = "peek") { shown ->
                    Image(photos[shown], null, Modifier.fillMaxSize().slowZoom(shown), contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
                }
                PhotoLabel(item.label, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}

/** The slow zoom of the Photos tile: the picture comes closer while it is shown. It stops at the end, and does not start with reduced motion or saving. */
@Composable
private fun Modifier.slowZoom(key: Any): Modifier {
    val zoom = remember(key) { Animatable(1f) }
    val still = LocalReduceMotion.current || LocalPowerSaving.current
    LaunchedWhileStarted(key to still) {
        if (!still) zoom.animateTo(1.12f, tween((CYCLE_MS * 2).toInt(), easing = LinearEasing))
    }
    return graphicsLayer {
        scaleX = zoom.value
        scaleY = zoom.value
    }
}

private const val PEEK_MS = 500


@Composable
internal fun PeopleFace(item: AppItem, size: TileSize, width: Dp, height: Dp, live: LiveTileData, seed: Int) {
    val people = live.people
    if (size != TileSize.Small && people.isNotEmpty() && com.metrowin.launcher.ui.theme.LocalStyle.current.isClassic) {
        PeopleTileMosaic(item, people.map { it.photo }, if (size == TileSize.Wide) 6 else 3, seed)
        return
    }
    FlipContainer(if (size == TileSize.Small) 1 else 1 + people.size, seed) { face ->
        if (face == 0 || people.isEmpty()) {
            StaticFace(item, size, width, height)
        } else {
            val person = people[(face - 1) % people.size]
            Box(Modifier.fillMaxSize()) {
                Image(
                    bitmap = person.photo,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier.fillMaxSize(),
                )
                PhotoLabel(person.name, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}


/** Name over a photo: a soft shade at the bottom keeps it readable on any picture. */
@Composable
internal fun PhotoLabel(text: String, modifier: Modifier = Modifier) {
    if (!LocalTileNames.current) return
    Box(
        modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))),
    ) {
        TileLabel(text, Modifier.padding(top = 18.dp))
    }
}

/** The People tile of Windows Phone: a mosaic of little squares, faces and plain accent ones, that turn over one at a time. */
@Composable
private fun PeopleTileMosaic(item: AppItem, photos: List<ImageBitmap>, columns: Int, seed: Int) {
    val still = LocalReduceMotion.current || LocalPowerSaving.current
    // Which photo each square shows; -1 is a plain accent square (one in four, and all those there is nobody for).
    val cells = remember(photos.size, columns) {
        mutableStateListOf<Int>().apply { var next = 0; repeat(columns * 3) { add(if (it % 4 == 3 || next >= photos.size) -1 else next++) } }
    }
    LaunchedWhileStarted(Triple(photos.size, columns, still)) {
        if (still) return@LaunchedWhileStarted
        val random = java.util.Random(seed.toLong())
        var next = cells.count { it >= 0 }
        while (true) {
            delay(MOSAIC_MS)
            val at = random.nextInt(cells.size)
            cells[at] = if (cells[at] >= 0 && random.nextInt(4) == 0) -1 else next++ % photos.size
        }
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            repeat(3) { row ->
                Row(Modifier.weight(1f)) {
                    repeat(columns) { column -> MosaicSquare(photos.getOrNull(cells[row * columns + column]), still, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
        PhotoLabel(item.label, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun MosaicSquare(photo: ImageBitmap?, still: Boolean, modifier: Modifier) {
    val turn = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(photo) }
    LaunchedEffect(photo) {
        if (shown === photo) return@LaunchedEffect
        if (!still) turn.animateTo(90f, metroTween(200))
        shown = photo
        turn.snapTo(-90f)
        turn.animateTo(0f, metroTween(200))
    }
    Box(modifier.graphicsLayer { rotationX = turn.value }) {
        shown?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low) }
    }
}

private const val MOSAIC_MS = 1_500L
