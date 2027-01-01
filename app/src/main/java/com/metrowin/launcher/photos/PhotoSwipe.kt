package com.metrowin.launcher.photos

import com.metrowin.launcher.ui.anim.metroTween
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ChoiceRow
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * What the swipe cleanup remembers: the pictures kept (not shown again) and the ones in the limbo (put aside to think about). Both are sets of [Photo.key]. They are read in composition
 * and change on the spot; they live in a small file of preferences of the app.
 */
class SwipeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("photo_swipe", Context.MODE_PRIVATE)
    var limbo by mutableStateOf(read("limbo")); private set
    var kept by mutableStateOf(read("kept")); private set

    private fun read(name: String): Set<Long> = prefs.getStringSet(name, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
    private fun write() { prefs.edit().putStringSet("limbo", limbo.map { it.toString() }.toSet()).putStringSet("kept", kept.map { it.toString() }.toSet()).apply() }

    fun keep(key: Long) { kept = kept + key; limbo = limbo - key; write() }
    fun toLimbo(key: Long) { limbo = limbo + key; kept = kept - key; write() }
    /** Takes [keys] out of both sets: what was deleted, or what an undo gives back. */
    fun forget(keys: Collection<Long>) { limbo = limbo - keys.toSet(); kept = kept - keys.toSet(); write() }
    fun clearLimbo() { kept = kept + limbo; limbo = emptySet(); write() }
}

/** What the swipe goes through, as plain functions so that it is tested without a phone. */
object SwipeQueue {
    /** The pictures still to look at: those not kept and not in the limbo, of the [kind], oldest first (or newest first). */
    fun candidates(photos: List<Photo>, kept: Set<Long>, limbo: Set<Long>, kind: PhotoCategory, oldestFirst: Boolean): List<Photo> {
        val list = photos.filter { it.key !in kept && it.key !in limbo && when (kind) { PhotoCategory.Videos -> it.video; PhotoCategory.Photos -> !it.video; else -> true } }
        return if (oldestFirst) list.sortedBy { it.takenAt } else list.sortedByDescending { it.takenAt }
    }

    /** What a drag that ended at [dx], [dy] (pixels) in a card [width] by [height] means: [Swipe.Delete] to the left, [Swipe.Keep] to the right, [Swipe.Limbo] up; null when it did not go far enough. */
    fun verdict(dx: Float, dy: Float, width: Float, height: Float): Swipe? {
        val sideways = abs(dx) / (width * 0.3f)
        val upwards = if (dy < 0) abs(dy) / (height * 0.18f) else 0f
        if (sideways < 1f && upwards < 1f) return null
        return if (upwards > sideways) Swipe.Limbo else if (dx < 0) Swipe.Delete else Swipe.Keep
    }
}

enum class Swipe { Delete, Keep, Limbo }

private class Step(val photo: Photo, val what: Swipe)

/**
 * The swipe cleanup: one picture or video at a time on the whole screen. A drag to the left marks it for deleting, to the right keeps it, up puts it in the limbo (in the limbo
 * itself, up means "later"); the three buttons do the same. What is marked is deleted all at once, with the one question of the system, when "delete" is touched or when the page is left:
 * the pictures go to the trash of the hub, where they stay 30 days and can be put back. [onDelete] runs that and tells which were deleted.
 */
@Composable
internal fun SwipePage(
    photos: List<Photo>, store: SwipeStore, fromLimbo: Boolean, onDelete: (List<Photo>, (List<Photo>) -> Unit) -> Unit, onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var started by remember { mutableStateOf(fromLimbo) }
    var oldestFirst by remember { mutableStateOf(true) }
    var kind by remember { mutableIntStateOf(0) }
    val order = remember(started, photos) { if (!started) emptyList() else if (fromLimbo) photos.filter { it.key in store.limbo }.sortedBy { it.takenAt } else SwipeQueue.candidates(photos, store.kept, store.limbo, listOf(PhotoCategory.All, PhotoCategory.Photos, PhotoCategory.Videos)[kind], oldestFirst) }
    var index by remember(order) { mutableIntStateOf(0) }
    val pending = remember { mutableStateListOf<Photo>() }
    val history = remember { mutableStateListOf<Step>() }
    var deleting by remember { mutableStateOf(false) }
    val drag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    fun applyDelete(then: () -> Unit = {}) {
        if (pending.isEmpty() || deleting) return then()
        deleting = true
        val batch = pending.toList()
        onDelete(batch) { gone ->
            store.forget(gone.map { it.key })
            pending.removeAll(gone.toSet())
            history.removeAll { it.photo in gone }
            deleting = false
            then()
        }
    }
    BackHandler { if (pending.isNotEmpty()) applyDelete { onClose() } else onClose() }

    // The card flies off the way of the verdict, then the picture is dealt with and the next one comes.
    fun decide(photo: Photo, v: Swipe) {
        scope.launch {
            val far = 1200f
            drag.animateTo(when (v) { Swipe.Delete -> Offset(-far, drag.value.y); Swipe.Keep -> Offset(far, drag.value.y); Swipe.Limbo -> Offset(drag.value.x, -far) }, metroTween(160))
            history += Step(photo, v)
            when (v) {
                Swipe.Delete -> pending += photo
                Swipe.Keep -> store.keep(photo.key)
                Swipe.Limbo -> if (!fromLimbo) store.toLimbo(photo.key)
            }
            index++
            drag.snapTo(Offset.Zero)
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().testTag("photos:swipe")) {
        if (!started) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroText(stringResource(R.string.hf_swipe_title), size = 40.sp)
                MetroText(stringResource(R.string.hf_swipe_intro), size = 16.sp, color = Color.Gray)
                ChoiceRow(listOf(R.string.hf_swipe_oldest, R.string.hf_swipe_newest).map { stringResource(it) }, if (oldestFirst) 0 else 1, { oldestFirst = it == 0 }, Modifier.testTag("photos:swipe:order"))
                ChoiceRow(listOf(R.string.hf_cat_all, R.string.hf_cat_photos, R.string.hf_cat_videos).map { stringResource(it) }, kind, { kind = it }, Modifier.testTag("photos:swipe:kind"))
                val n = SwipeQueue.candidates(photos, store.kept, store.limbo, listOf(PhotoCategory.All, PhotoCategory.Photos, PhotoCategory.Videos)[kind], oldestFirst).size
                MetroText(context.resources.getQuantityString(R.plurals.hf_swipe_to_see, n, n), size = 18.sp)
                MetroButton(stringResource(R.string.hf_swipe_start), Modifier.fillMaxWidth().testTag("photos:swipe:start")) { started = true }
            }
            return@Column
        }
        val photo = order.getOrNull(index)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            MetroText(stringResource(R.string.hf_swipe_count, (index + 1).coerceAtMost(order.size), order.size), size = 16.sp, color = Color.Gray)
            if (pending.isNotEmpty()) MetroText(
                stringResource(R.string.hf_swipe_apply, pending.size), size = 18.sp, color = Color(0xFFE51400),
                modifier = Modifier.metroPress(onClick = { applyDelete() }).padding(8.dp).testTag("photos:swipe:apply"),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp)) {
            if (photo == null) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroText(stringResource(if (order.isEmpty()) R.string.hf_swipe_nothing else R.string.hf_swipe_done), size = 24.sp)
                if (pending.isNotEmpty()) MetroButton(stringResource(R.string.hf_swipe_apply, pending.size), Modifier.testTag("photos:swipe:apply-end")) { applyDelete() }
                MetroButton(stringResource(R.string.ph_done), Modifier.testTag("photos:swipe:close")) { if (pending.isNotEmpty()) applyDelete { onClose() } else onClose() }
            } else key(photo.key) { SwipeCard(photo, drag) { v -> decide(photo, v) } }
        }
        PhotoBar(
            buildList {
                add(BarItem(PhotoIcon.Restore, stringResource(R.string.hf_swipe_undo), tag = "photos:swipe:undo") {
                    val last = history.removeLastOrNull() ?: return@BarItem
                    when (last.what) { Swipe.Delete -> pending.remove(last.photo); Swipe.Keep -> if (fromLimbo) store.toLimbo(last.photo.key) else store.forget(listOf(last.photo.key)); Swipe.Limbo -> if (!fromLimbo) store.forget(listOf(last.photo.key)) }
                    if (index > 0) index--
                })
                add(BarItem(PhotoIcon.Trash, stringResource(R.string.hf_swipe_delete), tag = "photos:swipe:delete") { if (photo != null) decide(photo, Swipe.Delete) })
                add(BarItem(PhotoIcon.Clock, stringResource(if (fromLimbo) R.string.hf_swipe_later else R.string.hf_swipe_limbo), tag = "photos:swipe:limbo") { if (photo != null) decide(photo, Swipe.Limbo) })
                add(BarItem(PhotoIcon.Check, stringResource(R.string.hf_swipe_keep), tag = "photos:swipe:keep") { if (photo != null) decide(photo, Swipe.Keep) })
            },
        )
    }
}

@Composable
private fun SwipeCard(photo: Photo, drag: Animatable<Offset, *>, onVerdict: (Swipe) -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val thumb = PhotoThumbs.load(photo)
    val full by produceState<ImageBitmap?>(FullCache.get(photo.id).takeIf { !photo.video }, photo.id) {
        if (!photo.video && value == null) value = withContext(Dispatchers.IO) { decodeFull(context, photo.id) }?.also { FullCache.put(photo.id, it) }
    }
    val shown = full ?: thumb
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val d = drag.value
    val verdict = SwipeQueue.verdict(d.x, d.y, size.width.toFloat(), size.height.toFloat())
    Box(
        Modifier.fillMaxSize().onSizeChanged { size = it }
            .graphicsLayer { translationX = d.x; translationY = d.y; rotationZ = d.x / 60f }
            .pointerInput(photo.key) {
                detectDragGestures(
                    onDragEnd = { SwipeQueue.verdict(drag.value.x, drag.value.y, size.width.toFloat(), size.height.toFloat())?.let(onVerdict) ?: scope.launch { drag.animateTo(Offset.Zero, metroTween(160)) } },
                    onDragCancel = { scope.launch { drag.animateTo(Offset.Zero, metroTween(160)) } },
                ) { change, amount -> change.consume(); scope.launch { drag.snapTo(drag.value + amount) } }
            }
            .metroPress(onClick = { if (photo.video) PhotoVideo.play(context, listOf(photo), 0) }),
    ) {
        shown?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        if (photo.video) PhotoIconView(PhotoIcon.Play, Modifier.align(Alignment.Center), 64.dp, Color.White)
        MetroText(describe(photo), size = 14.sp, color = Color.White, modifier = Modifier.align(Alignment.BottomStart).background(Color(0x99000000)).padding(6.dp))
        verdict?.let { v ->
            val (label, color) = when (v) { Swipe.Delete -> R.string.hf_swipe_delete to Color(0xFFE51400); Swipe.Keep -> R.string.hf_swipe_keep to Color(0xFF60A917); Swipe.Limbo -> R.string.hf_swipe_limbo to Color(0xFF1BA1E2) }
            MetroText(stringResource(label).uppercase(), size = 36.sp, color = color, modifier = Modifier.align(Alignment.Center).background(Color(0x99000000)).padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
}

/** The limbo: what was put aside to think about. Look at it one by one again, or keep it all (it leaves the limbo and is not asked about again). */
@Composable
internal fun LimboPage(photos: List<Photo>, ctx: GridContext, onReview: () -> Unit, onKeepAll: () -> Unit) {
    Column(Modifier.fillMaxSize().testTag("photos:limbo")) {
        MetroText(stringResource(R.string.hf_limbo_title).lowercase(), size = 44.sp, modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 8.dp))
        if (photos.isEmpty()) EmptyNote("photos:limbo:empty") else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroButton(stringResource(R.string.hf_limbo_review), Modifier.testTag("photos:limbo:review")) { onReview() }
                MetroButton(stringResource(R.string.hf_limbo_clear), Modifier.testTag("photos:limbo:clear")) { onKeepAll() }
            }
            Box(Modifier.weight(1f)) { PhotoList(photos, ctx, "photos:limbo:list") }
        }
    }
}
