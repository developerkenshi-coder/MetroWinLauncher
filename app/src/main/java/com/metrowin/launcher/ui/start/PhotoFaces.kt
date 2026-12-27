package com.metrowin.launcher.ui.start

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
            Image(bitmap = photos[shown], contentDescription = null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low, modifier = Modifier.fillMaxSize().kenBurns(shown))
        }
        PhotoLabel(item.label, Modifier.align(Alignment.BottomStart))
    }
}


internal const val CYCLE_MS = 4_500L

/** The slow zoom of a photo on a tile while it stays (the Ken Burns effect): it starts again whenever [key] (the photo) changes. Still with reduced motion or while saving battery. */
@Composable
internal fun Modifier.kenBurns(key: Any): Modifier {
    val still = LocalReduceMotion.current || LocalPowerSaving.current
    val zoom = remember(key) { Animatable(1f) }
    LaunchedWhileStarted(key to still) {
        if (still) return@LaunchedWhileStarted
        zoom.snapTo(1f)
        zoom.animateTo(KEN_BURNS_ZOOM, tween(KEN_BURNS_MS, easing = LinearEasing))
    }
    return graphicsLayer { scaleX = zoom.value; scaleY = zoom.value }
}

private const val KEN_BURNS_ZOOM = 1.08f
private const val KEN_BURNS_MS = 9_000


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
                    modifier = Modifier.fillMaxSize().kenBurns(face),
                )
                PhotoLabel(item.label, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}


@Composable
internal fun PeopleFace(item: AppItem, size: TileSize, width: Dp, height: Dp, live: LiveTileData, seed: Int) {
    val people = live.people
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
