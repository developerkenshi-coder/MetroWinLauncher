package com.metrowin.launcher.recents

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.MetroCatalog
import com.metrowin.launcher.data.MiniApps
import com.metrowin.launcher.data.RecentTasks
import com.metrowin.launcher.data.ShizukuRadio
import com.metrowin.launcher.data.ShizukuShell
import com.metrowin.launcher.data.UsageAccess
import com.metrowin.launcher.gestures.LockAccessibilityService
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.notifications.overlayAppItem
import com.metrowin.launcher.shizukuservice.TaskThumbs
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppArt
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MarkIcon
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.mini.MiniLeave
import com.metrowin.launcher.ui.mini.PageTurn
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A card as the screen draws it: what it is, its name, and the Metro glyph of a mini app (null for an app of the phone, which has its own icon). */
internal class RecentEntry(val card: RecentTasks.Card, val label: String, val glyph: Glyph? = null, val note: String? = null, val locked: Boolean = false) {
    val key get() = card.key
}

private fun label(context: Context, packageName: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
}.getOrDefault(packageName)

/** The card, named: a mini app by the name and the glyph of its stock app, any other by the label Android gives its package. */
private fun entry(context: Context, card: RecentTasks.Card, locks: Set<String>): RecentEntry {
    val stock = card.miniId?.let { id -> MetroCatalog.apps.firstOrNull { it.id == id } }
    // A drive going on is said on the card: it is the app that stays open whatever happens.
    val locked = card.key in locks
    return if (stock != null) RecentEntry(card, context.getString(stock.label), stock.glyph, if (MiniLeave.keepsOpen(stock.id)) context.getString(R.string.rc_drive_on) else null, locked) else RecentEntry(card, label(context, card.packageName ?: card.miniId.orEmpty()), locked = locked)
}

/** Brings the app of [entry] to the front: a mini app is an activity of the launcher (the open one comes up as it was), any other is launched. */
private fun open(context: Context, entry: RecentEntry) {
    RecentTasks.launch(context, entry.card)
}

private const val EVERY_CARD = 200
private const val SWIPE_FAR = 0.35f
private const val SWIPE_FLING_MIN = 0.1f
private const val SWIPE_FLING = 1_500f
private const val SWIPE_MS = 160

@Composable
fun RecentsScreen(finish: () -> Unit) {
    val context = LocalContext.current
    val cards = remember { mutableStateListOf<RecentEntry>() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    // The usage access can be given while this screen is up (the settings of Android are in front of it): looked at again when it comes back.
    var usage by remember { mutableStateOf(UsageAccess.granted(context)) }
    // Shizuku too: its window asks for the permission over this screen, and the notes under the cards must follow the answer.
    var shizuku by remember { mutableStateOf(ShizukuShell.ready()) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { usage = UsageAccess.granted(context); shizuku = ShizukuShell.ready() }
    LaunchedEffect(usage, shizuku) {
        val read = withContext(Dispatchers.IO) { RecentsOptions.locked(context).let { locks -> RecentTasks.read(context).map { entry(context, it, locks) } } }
        cards.clear()
        cards.addAll(read)
        loaded = true
    }
    // The real pictures of the apps (Shizuku, and only when the user switched them on): kept in memory, thrown away when this screen closes.
    var previewsOn by remember { mutableStateOf(TaskThumbs.enabled(context)) }
    var previews by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    LaunchedEffect(previewsOn, loaded) {
        previews = if (previewsOn && loaded) withContext(Dispatchers.IO) { TaskThumbs.load(context) + TaskThumbs.loadMini(context, OpenMiniApps.tasks()) } else emptyMap()
    }
    DisposableEffect(Unit) { onDispose { TaskThumbs.clear() } }
    MiniFrame {
        RecentsContent(
            cards, loaded, previews, previewsOn, usage || shizuku, shizuku,
            onOpen = { open(context, it); finish() },
            onLock = { entry ->
                RecentsOptions.setLocked(context, entry.key, !entry.locked)
                cards.indexOf(entry).takeIf { it >= 0 }?.let { cards[it] = RecentEntry(entry.card, entry.label, entry.glyph, entry.note, !entry.locked) }
            },
            onClose = { entry ->
                if (entry.locked) return@RecentsContent MetroToast.show(context, R.string.rc_locked_note)
                cards.remove(entry)
                RecentTasks.close(context, entry.card) { stopped -> if (!stopped && entry.card.miniId == null) MetroToast.show(context, if (ShizukuShell.ready()) R.string.rc_close_failed else R.string.rc_close_no_shizuku) }
            },
            // A drive going on is not closed by "close all" (the route would be lost): only its own cross closes it.
            // The cards on screen are twelve at most: every app the list has (the locked ones, and a drive going on, excepted) is closed, on the main thread (a mini app ends there).
            onCloseAll = {
                cards.removeAll { it.note == null && !it.locked }
                scope.launch {
                    val all = withContext(Dispatchers.IO) { RecentsOptions.locked(context).let { locks -> RecentTasks.read(context, EVERY_CARD).map { entry(context, it, locks) } } }
                    all.filter { it.note == null && !it.locked }.forEach { RecentTasks.close(context, it.card) }
                }
            },
            onPreviews = {
                when {
                    previewsOn -> { TaskThumbs.setEnabled(context, false); previewsOn = false }
                    // The pictures come through Shizuku: without it the switch stays off and the user is told why.
                    // Shizuku runs but has not allowed the launcher: its dialog comes up now, and the user touches the button again.
                    !ShizukuShell.ready() && ShizukuRadio.running() -> { ShizukuRadio.requestPermission(); MetroToast.show(context, R.string.rc_previews_allow) }
                    !ShizukuShell.ready() -> MetroToast.show(context, R.string.rc_previews_no_shizuku)
                    else -> { TaskThumbs.setEnabled(context, true); previewsOn = true; MetroToast.show(context, R.string.rc_previews_hint) }
                }
            },
            onAndroid = {
                // Without the service there is nothing to ask: the cards stay, and the user is told why and taken to where it is switched on.
                if (LockAccessibilityService.systemRecents()) finish() else {
                    MetroToast.show(context, R.string.rc_no_service)
                    runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            },
            onUsage = { UsageAccess.openSettings(context) },
        )
    }
}

/**
 * The cards and the bar under the title. Without the usage access the cards are the open mini apps only, and a line says what the access adds;
 * without Shizuku the cross of an app takes it off the list and stops what Android lets an app stop, and there are no pictures: a line says so.
 */
@Composable
internal fun ColumnScope.RecentsContent(
    cards: List<RecentEntry>,
    loaded: Boolean,
    previews: Map<String, Bitmap>,
    previewsOn: Boolean,
    usageAllowed: Boolean,
    shizuku: Boolean,
    onOpen: (RecentEntry) -> Unit,
    onClose: (RecentEntry) -> Unit,
    onCloseAll: () -> Unit,
    onPreviews: () -> Unit,
    onAndroid: () -> Unit,
    onUsage: () -> Unit,
    onLock: (RecentEntry) -> Unit = {},
) {
    val colors = LocalMetroColors.current
    val close = stringResource(R.string.rc_close)
    val lock = stringResource(R.string.rc_lock)
    val unlock = stringResource(R.string.rc_unlock)
    val accent = com.metrowin.launcher.ui.theme.LocalAccent.current
    MetroText(stringResource(R.string.rc_title), size = 44.sp, modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp))
    if (loaded && cards.isEmpty()) PageNote(stringResource(R.string.rc_empty), Modifier.padding(horizontal = 24.dp))
    LazyVerticalGrid(
        GridCells.Fixed(2), Modifier.weight(1f).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(cards, key = { it.key }) { entry ->
            val tag = entry.key
            val slide = remember { Animatable(0f) }
            val scope = rememberCoroutineScope()
            var width by remember { mutableFloatStateOf(1f) }
            Box(
                Modifier.fillMaxWidth().aspectRatio(0.8f).onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
                    .offset { IntOffset(slide.value.roundToInt(), 0) }.graphicsLayer { alpha = 1f - 0.7f * (abs(slide.value) / width).coerceIn(0f, 1f) }
                    // A swipe to either side ends the card (a locked one springs back and says so).
                    .draggable(
                        rememberDraggableState { delta -> scope.launch { slide.snapTo(slide.value + delta) } }, Orientation.Horizontal,
                        onDragStopped = { velocity ->
                            val far = abs(slide.value) > width * SWIPE_FAR || (abs(slide.value) > width * SWIPE_FLING_MIN && abs(velocity) > SWIPE_FLING)
                            if (far && !entry.locked) {
                                slide.animateTo(if (slide.value < 0) -width else width, tween(SWIPE_MS))
                                onClose(entry)
                            } else {
                                slide.animateTo(0f, tween(SWIPE_MS))
                                if (far) onClose(entry)
                            }
                        },
                    )
                    .testTag("recents:$tag").background(colors.surface).metroPress(onClick = { onOpen(entry) }, onLongClick = { onLock(entry) }),
            ) {
                val picture = previews[entry.key]
                if (picture != null) Image(picture.asImageBitmap(), null, Modifier.matchParentSize().testTag("recents:preview:$tag"), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                else Box(Modifier.align(Alignment.Center)) {
                    AppArt(
                        AppItem(id = "recent:$tag", label = entry.label, launch = Launch.Link(""), glyph = entry.glyph, packageName = entry.card.packageName, pinOnly = true),
                        72.dp,
                    )
                }
                MetroText(
                    listOfNotNull(entry.label, entry.note).joinToString("\n"), size = 16.sp, weight = FontWeight.Normal, maxLines = 3,
                    modifier = Modifier.align(Alignment.BottomStart).then(if (picture != null) Modifier.background(colors.background.copy(alpha = 0.7f)) else Modifier).padding(10.dp),
                )
                Box(
                    Modifier.align(Alignment.TopEnd).padding(4.dp).testTag("recents:close:$tag").semantics { contentDescription = close }
                        .metroPress(onClick = { onClose(entry) }).padding(10.dp),
                ) { MarkIcon(Mark.Close, 16.dp) }
                Box(
                    Modifier.align(Alignment.TopStart).padding(4.dp).testTag("recents:lock:$tag").semantics { contentDescription = if (entry.locked) unlock else lock }
                        .metroPress(onClick = { onLock(entry) }).padding(10.dp),
                ) { MarkIcon(Mark.Pin, 16.dp, color = if (entry.locked) accent else colors.foreground.copy(alpha = 0.4f)) }
            }
        }
    }
    if (!usageAllowed) PageNote(stringResource(R.string.rc_no_usage), Modifier.padding(horizontal = 24.dp, vertical = 6.dp).testTag("recents:note:usage"))
    if (!shizuku) PageNote(stringResource(R.string.rc_no_shizuku_note), Modifier.padding(horizontal = 24.dp, vertical = 6.dp).testTag("recents:note:shizuku"))
    AppBar(
        buildList {
            add(AppBarItem(Mark.Close, stringResource(R.string.rc_close_all), onCloseAll))
            add(AppBarItem(Mark.Reading, stringResource(R.string.rc_previews), onPreviews).marked(previewsOn))
            add(AppBarItem(Mark.Window, stringResource(R.string.rc_android), onAndroid))
            if (!usageAllowed) add(AppBarItem(Mark.Gear, stringResource(R.string.rc_usage_allow), onUsage))
        },
    )
}
