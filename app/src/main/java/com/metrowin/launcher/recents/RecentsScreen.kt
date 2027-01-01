package com.metrowin.launcher.recents

import android.content.ComponentName
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.zIndex
import androidx.compose.runtime.rememberUpdatedState
import com.metrowin.launcher.data.TabletOptions
import com.metrowin.launcher.data.MiniApps
import com.metrowin.launcher.gestures.MultiWindow
import com.metrowin.launcher.ui.anim.metroTween
import android.app.ActivityManager
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.telecom.TelecomManager
import android.text.format.Formatter
import com.metrowin.launcher.notifications.MediaSessions
import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.runtime.mutableIntStateOf
import androidx.activity.compose.BackHandler
import com.metrowin.launcher.data.StartPin
import com.metrowin.launcher.ui.apps.MenuAction
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MenuItem
import com.metrowin.launcher.ui.components.UndoBar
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
import com.metrowin.launcher.data.RecentTasks
import com.metrowin.launcher.data.ShizukuRadio
import com.metrowin.launcher.data.ShizukuShell
import com.metrowin.launcher.data.UsageAccess
import com.metrowin.launcher.gestures.LockAccessibilityService
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.model.Launch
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
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A card as the screen draws it: what it is, its name, and the Metro glyph of a mini app (null for an app of the phone, which has its own icon). */
internal class RecentEntry(
    val card: RecentTasks.Card, val label: String, val glyph: Glyph? = null, val note: String? = null, val locked: Boolean = false,
    /** Whole minutes the app was used today (0 when not asked for or not known). */
    val todayMinutes: Int = 0,
) {
    val key get() = card.key

    fun copy(locked: Boolean = this.locked) = RecentEntry(card, label, glyph, note, locked, todayMinutes)
}

/** An app that has a service in front, for the section "in the background". */
internal class BackgroundEntry(val packageName: String, val label: String)

private fun label(context: Context, packageName: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
}.getOrDefault(packageName)

/** The card, named: a mini app by the name and the glyph of its stock app, any other by the label Android gives its package. */
private fun entry(context: Context, card: RecentTasks.Card, locks: Set<String>, today: Map<String, Long> = emptyMap()): RecentEntry {
    val stock = card.miniId?.let { id -> MetroCatalog.apps.firstOrNull { it.id == id } }
    // A drive going on is said on the card: it is the app that stays open whatever happens.
    val locked = card.key in locks
    return if (stock != null) RecentEntry(card, context.getString(stock.label), stock.glyph, if (MiniLeave.keepsOpen(stock.id)) context.getString(R.string.rc_drive_on) else null, locked) else RecentEntry(card, label(context, card.packageName ?: card.miniId.orEmpty()), locked = locked, todayMinutes = RecentsLogic.minutes(today[card.packageName] ?: 0L))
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
private const val MEMORY_SETTLE_MS = 1_500L
private const val BACKGROUND_SHOWN = 6

/** The component that opens the card, for the split screen: of a mini app its activity, of an app its launcher one. */
private fun componentOf(context: Context, entry: RecentEntry): ComponentName? =
    entry.card.packageName?.let { context.packageManager.getLaunchIntentForPackage(it)?.component }
        ?: entry.card.miniId?.let { MiniApps.activities[it] }?.let { ComponentName(context, it) }

private fun availableMemory(context: Context): Long =
    ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(it) }.availMem

/** The apps "close all" must spare now: those that play, and in a call the phone app and the newest app card. Blocking (the sessions are asked of the system). */
private fun sparedNow(context: Context, newestApp: String?): Set<String> {
    val media = MediaSessions.active(context).map { it.packageName }.toSet()
    val mode = context.getSystemService(AudioManager::class.java)?.mode
    val inCall = mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    val dialer = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
    return RecentsLogic.spared(media, inCall, dialer, newestApp)
}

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
    // The choices of this screen, read again when the page of options closes; [reload] makes the cards be read again (an undo, an app left out).
    var optionsOpen by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val showAge = remember(reload, optionsOpen) { RecentsOptions.showAge(context) }
    val showMemory = remember(reload, optionsOpen) { RecentsOptions.showMemory(context) }
    val showBackground = remember(reload, optionsOpen) { RecentsOptions.showBackground(context) }
    var memory by remember { mutableStateOf<String?>(null) }
    var background by remember { mutableStateOf<List<BackgroundEntry>>(emptyList()) }
    // Cards closed that can come back (apps: the card, not the process), for the "undo" bar.
    var undo by remember { mutableStateOf<List<RecentEntry>>(emptyList()) }
    LaunchedEffect(usage, shizuku, reload, optionsOpen) {
        if (optionsOpen) return@LaunchedEffect
        val read = withContext(Dispatchers.IO) {
            val today = if (RecentsOptions.showToday(context)) RecentTasks.todayUsage(context) else emptyMap()
            RecentsOptions.locked(context).let { locks -> RecentTasks.read(context).map { entry(context, it, locks, today) } }
        }
        cards.clear()
        cards.addAll(read)
        loaded = true
        RecentsIdle.schedule(context)
        memory = if (showMemory) context.getString(R.string.rcb_mem_free, Formatter.formatShortFileSize(context, availableMemory(context))) else null
        background = if (showBackground) withContext(Dispatchers.IO) { RecentTasks.foregroundServices(context).map { BackgroundEntry(it, label(context, it)) } } else emptyList()
    }
    // The real pictures of the apps (Shizuku, and only when the user switched them on) and of the mini apps (the launcher's own, when asked): kept in memory, thrown away when this screen closes.
    var previewsOn by remember { mutableStateOf(TaskThumbs.enabled(context)) }
    var previews by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    LaunchedEffect(previewsOn, loaded, optionsOpen) {
        val own = RecentsOptions.miniThumbs(context)
        val noApp = RecentsOptions.noThumb(context)
        val noMini = RecentsOptions.miniNoThumb(context)
        previews = if ((previewsOn || own) && loaded) {
            val shot = if (previewsOn) withContext(Dispatchers.IO) { TaskThumbs.load(context) + TaskThumbs.loadMini(context, OpenMiniApps.tasks()) } else emptyMap()
            RecentsLogic.pictures((if (own) MiniThumbs.all() else emptyMap()) + shot, noApp, noMini)
        } else emptyMap()
    }
    DisposableEffect(Unit) { onDispose { TaskThumbs.clear() } }
    val tablet = remember { TabletOptions.active(context) }
    val columns = RecentsLogic.columns(LocalConfiguration.current.screenWidthDp, tablet)
    // A card dragged to one side of the screen: that app on that side, the one used before (another card) on the other.
    fun sideBySide(entry: RecentEntry, left: Boolean) {
        val mine = componentOf(context, entry)
        val other = cards.firstOrNull { it.key != entry.key && it.card.key !in RecentsOptions.locked(context) }?.let { componentOf(context, it) }
        if (mine == null || other == null) return MetroToast.show(context, R.string.tablet_side_failed)
        MultiWindow.group(context.applicationContext, if (left) listOf(mine, other) else listOf(other, mine))
        finish()
    }
    MiniFrame(panes = columns > 2) {
        if (optionsOpen) {
            BackHandler { optionsOpen = false }
            RecentsOptionsPage()
            return@MiniFrame
        }
        RecentsContent(
            cards, loaded, previews, previewsOn, usage || shizuku, shizuku,
            onOpen = { open(context, it); finish() },
            onLock = { entry ->
                RecentsOptions.setLocked(context, entry.key, !entry.locked)
                cards.indexOf(entry).takeIf { it >= 0 }?.let { cards[it] = entry.copy(locked = !entry.locked) }
            },
            onClose = { entry ->
                if (entry.locked) return@RecentsContent MetroToast.show(context, R.string.rc_locked_note)
                cards.remove(entry)
                if (entry.card.packageName != null) undo = undo + entry
                RecentTasks.close(context, entry.card) { stopped -> if (!stopped && entry.card.miniId == null) MetroToast.show(context, if (ShizukuShell.ready()) R.string.rc_close_failed else R.string.rc_close_no_shizuku) }
            },
            // A drive going on is not closed by "close all" (the route would be lost), nor an app that plays or is in a call: only its own cross closes it.
            // Every app the list has (the locked ones, and those, excepted) is closed, on the main thread (a mini app ends there).
            onCloseAll = {
                scope.launch {
                    val before = availableMemory(context)
                    val (all, spared) = withContext(Dispatchers.IO) {
                        val all = RecentsOptions.locked(context).let { locks -> RecentTasks.read(context, EVERY_CARD).map { entry(context, it, locks) } }
                        all to sparedNow(context, all.firstOrNull { it.card.packageName != null }?.key)
                    }
                    val targets = all.filter { RecentsLogic.closable(it.key, it.note != null, it.locked, spared) }
                    cards.removeAll { c -> targets.any { it.key == c.key } }
                    undo = undo + targets.filter { it.card.packageName != null }
                    targets.forEach { RecentTasks.close(context, it.card) }
                    // The processes end a moment later: what was freed is measured after that.
                    if (showMemory) {
                        kotlinx.coroutines.delay(MEMORY_SETTLE_MS)
                        val after = availableMemory(context)
                        memory = context.getString(R.string.rcb_mem_gain, Formatter.formatShortFileSize(context, after), Formatter.formatShortFileSize(context, RecentsLogic.gain(before, after)))
                    }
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
            columns = columns,
            large = tablet,
            onSide = if (tablet) ::sideBySide else null,
            onExit = finish,
            showAge = showAge,
            memoryLine = memory,
            background = background,
            onBackground = { pkg -> runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
            undoMessage = undo.takeIf { it.isNotEmpty() }?.let { if (it.size == 1) context.getString(R.string.rcb_undo_one, it.first().label) else context.getString(R.string.rcb_undo_all, it.size) },
            onUndo = { RecentTasks.undismiss(context, undo.map { it.key }); undo = emptyList(); reload++ },
            onUndoDone = { undo = emptyList() },
            onOptions = { optionsOpen = true },
            menu = { entry ->
                val pkg = entry.card.packageName
                buildList {
                    if (tablet) add(MenuAction(context.getString(R.string.tablet_side_by_side)) { sideBySide(entry, true) })
                    add(MenuAction(context.getString(if (entry.locked) R.string.rc_unlock else R.string.rc_lock)) {
                        RecentsOptions.setLocked(context, entry.key, !entry.locked)
                        cards.indexOf(entry).takeIf { it >= 0 }?.let { cards[it] = entry.copy(locked = !entry.locked) }
                    })
                    if (pkg != null) {
                        add(MenuAction(context.getString(R.string.rcb_menu_info)) { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
                        add(MenuAction(context.getString(R.string.rcb_menu_start)) { runCatching { context.startActivity(StartPin.pinPackage(context, pkg)) }; finish() })
                        add(MenuAction(context.getString(R.string.rcb_menu_uninstall)) { runCatching { context.startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } })
                        add(MenuAction(context.getString(R.string.rcb_menu_hide)) { RecentsOptions.setExcluded(context, pkg, true); cards.remove(entry) })
                    }
                    val hidden = if (pkg != null) pkg in RecentsOptions.noThumb(context) else entry.card.miniId in RecentsOptions.miniNoThumb(context)
                    add(MenuAction(context.getString(if (hidden) R.string.rcb_menu_pic else R.string.rcb_menu_nopic)) {
                        if (pkg != null) RecentsOptions.setNoThumb(context, pkg, !hidden) else entry.card.miniId?.let { RecentsOptions.setMiniNoThumb(context, it, !hidden) }
                        if (!hidden) previews = previews - entry.key else reload++
                    })
                }
            },
        )
    }
}

/**
 * The cards and the bar under the title. Without the usage access the cards are the open mini apps only, and a line says what the access adds;
 * without Shizuku the cross of an app takes it off the list and stops what Android lets an app stop, and there are no pictures: a line says so.
 * With [menu] a long press on a card opens its list of actions (lock, app info, add to Start, uninstall, leave out, no picture); without it a long press locks.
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
    columns: Int = RecentsLogic.columns(LocalConfiguration.current.screenWidthDp),
    onExit: () -> Unit = {},
    showAge: Boolean = false,
    now: Long = System.currentTimeMillis(),
    memoryLine: String? = null,
    background: List<BackgroundEntry> = emptyList(),
    onBackground: (String) -> Unit = {},
    undoMessage: String? = null,
    onUndo: () -> Unit = {},
    onUndoDone: () -> Unit = {},
    onOptions: (() -> Unit)? = null,
    menu: ((RecentEntry) -> List<MenuAction>)? = null,
    /** Tablets: landscape cards, and a card held and dragged to a side of the screen opens there. */
    large: Boolean = false,
    onSide: ((RecentEntry, left: Boolean) -> Unit)? = null,
) {
    val colors = LocalMetroColors.current
    val close = stringResource(R.string.rc_close)
    val lock = stringResource(R.string.rc_lock)
    val unlock = stringResource(R.string.rc_unlock)
    val openLabel = stringResource(R.string.rcb_open)
    val accent = com.metrowin.launcher.ui.theme.LocalAccent.current
    var menuFor by remember { mutableStateOf<RecentEntry?>(null) }
    MetroText(stringResource(R.string.rc_title), size = 44.sp, modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp))
    if (memoryLine != null) PageNote(memoryLine, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 6.dp).testTag("recents:memory"))
    if (loaded && cards.isEmpty()) PageNote(stringResource(R.string.rc_empty), Modifier.padding(horizontal = 24.dp))
    LazyVerticalGrid(
        GridCells.Fixed(columns), Modifier.weight(1f).padding(horizontal = 18.dp).onPreviewKeyEvent { e ->
            // Escape leaves from any card in focus.
            (e.type == KeyEventType.KeyDown && RecentsLogic.key(e.key.nativeKeyCode) == RecentsLogic.KeyAction.Exit).also { if (it) onExit() }
        },
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(cards, key = { it.key }) { entry ->
            val tag = entry.key
            val slide = remember { Animatable(0f) }
            val scope = rememberCoroutineScope()
            var width by remember { mutableFloatStateOf(1f) }
            var focused by remember { mutableStateOf(false) }
            val lockLabel = if (entry.locked) unlock else lock
            var held by remember { mutableStateOf(Offset.Zero) }
            var centerX by remember { mutableFloatStateOf(0f) }
            val screen = LocalContext.current.resources.displayMetrics.widthPixels.toFloat()
            val currentSide by rememberUpdatedState(onSide)
            val currentEntry by rememberUpdatedState(entry)
            Box(
                Modifier.zIndex(if (held != Offset.Zero) 1f else 0f)
                    .onGloballyPositioned { centerX = it.positionInWindow().x + it.size.width / 2f }
                    .offset { IntOffset(held.x.roundToInt(), held.y.roundToInt()) }
                    .fillMaxWidth().aspectRatio(if (large) 1.3f else 0.8f).onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
                    .offset { IntOffset(slide.value.roundToInt(), 0) }.graphicsLayer { alpha = 1f - 0.7f * (abs(slide.value) / width).coerceIn(0f, 1f) }
                    // A swipe to either side ends the card (a locked one springs back and says so).
                    .draggable(
                        rememberDraggableState { delta -> scope.launch { slide.snapTo(slide.value + delta) } }, Orientation.Horizontal,
                        onDragStopped = { velocity ->
                            val far = abs(slide.value) > width * SWIPE_FAR || (abs(slide.value) > width * SWIPE_FLING_MIN && abs(velocity) > SWIPE_FLING)
                            if (far && !entry.locked) {
                                slide.animateTo(if (slide.value < 0) -width else width, metroTween(SWIPE_MS))
                                onClose(entry)
                            } else {
                                slide.animateTo(0f, metroTween(SWIPE_MS))
                                if (far) onClose(entry)
                            }
                        },
                    )
                    // TalkBack: closing is a swipe and a small cross, so each action is also offered by name.
                    .semantics {
                        customActions = listOf(
                            CustomAccessibilityAction(openLabel) { onOpen(entry); true },
                            CustomAccessibilityAction(close) { onClose(entry); true },
                            CustomAccessibilityAction(lockLabel) { onLock(entry); true },
                        )
                    }
                    // A keyboard: the arrows move between the cards, Enter opens (the press), Delete closes; the card in focus has a frame.
                    .onFocusChanged { focused = it.isFocused }
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (RecentsLogic.key(e.key.nativeKeyCode)) {
                            RecentsLogic.KeyAction.Close -> { onClose(entry); true }
                            else -> false
                        }
                    }
                    .then(if (focused) Modifier.border(3.dp, accent) else Modifier)
                    .testTag("recents:$tag").background(colors.surface).focusable()
                    .then(
                        if (onSide == null) Modifier else Modifier.pointerInput(Unit) {
                            var total = Offset.Zero
                            detectDragGesturesAfterLongPress(
                                onDragStart = { total = Offset.Zero },
                                onDrag = { change, amount -> change.consume(); total += amount; held = total },
                                onDragCancel = { held = Offset.Zero },
                                onDragEnd = {
                                    held = Offset.Zero
                                    val side = RecentsLogic.side(centerX, total.x, width, screen)
                                    // Held and let go where it was: the menu of the card.
                                    if (side != 0) currentSide?.invoke(currentEntry, side < 0) else if (total.getDistance() < viewConfiguration.touchSlop) menuFor = currentEntry
                                },
                            )
                        },
                    )
                    .metroPress(onClick = { onOpen(entry) }, onLongClick = if (onSide != null) null else ({ if (menu != null) menuFor = entry else onLock(entry) })),
            ) {
                val picture = previews[entry.key]
                if (picture != null) Image(picture.asImageBitmap(), null, Modifier.matchParentSize().testTag("recents:preview:$tag"), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                else Box(Modifier.align(Alignment.Center)) {
                    AppArt(
                        AppItem(id = "recent:$tag", label = entry.label, launch = Launch.Link(""), glyph = entry.glyph, packageName = entry.card.packageName, pinOnly = true),
                        72.dp,
                    )
                }
                val age = if (showAge) RecentsLogic.age(entry.card.last, now) else null
                val ageText = age?.let {
                    when (it.scale) {
                        RecentsLogic.Scale.Now -> stringResource(R.string.rcb_age_now)
                        RecentsLogic.Scale.Minutes -> stringResource(R.string.rcb_age_min, it.count)
                        RecentsLogic.Scale.Hours -> stringResource(R.string.rcb_age_hour, it.count)
                        RecentsLogic.Scale.Days -> stringResource(R.string.rcb_age_day, it.count)
                    }
                }
                val todayText = entry.todayMinutes.takeIf { it > 0 }?.let { if (it < 60) stringResource(R.string.rcb_today_min, it) else stringResource(R.string.rcb_today_hm, it / 60, it % 60) }
                MetroText(
                    listOfNotNull(entry.label, entry.note, ageText, todayText).joinToString("\n"), size = 16.sp, weight = FontWeight.Normal, maxLines = 5,
                    modifier = Modifier.align(Alignment.BottomStart).then(if (picture != null) Modifier.background(colors.background.copy(alpha = 0.7f)) else Modifier).padding(10.dp),
                )
                Box(
                    Modifier.align(Alignment.TopEnd).padding(4.dp).testTag("recents:close:$tag").semantics { contentDescription = close }
                        .metroPress(onClick = { onClose(entry) }).padding(10.dp),
                ) { MarkIcon(Mark.Close, 16.dp) }
                Box(
                    Modifier.align(Alignment.TopStart).padding(4.dp).testTag("recents:lock:$tag").semantics { contentDescription = lockLabel }
                        .metroPress(onClick = { onLock(entry) }).padding(10.dp),
                ) { MarkIcon(Mark.Pin, 16.dp, color = if (entry.locked) accent else colors.foreground.copy(alpha = 0.4f)) }
            }
        }
        if (background.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "background:title") {
                MetroText(stringResource(R.string.rcb_bg_title), size = 26.sp, modifier = Modifier.padding(top = 12.dp).testTag("recents:background"))
            }
            items(background.take(BACKGROUND_SHOWN), key = { "background:" + it.packageName }, span = { GridItemSpan(maxLineSpan) }) { app ->
                MetroText(app.label, size = 18.sp, weight = FontWeight.Normal, modifier = Modifier.fillMaxWidth().testTag("recents:background:${app.packageName}").metroPress(onClick = { onBackground(app.packageName) }).padding(vertical = 8.dp))
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "background:hint") { PageNote(stringResource(R.string.rcb_bg_hint)) }
        }
    }
    if (!usageAllowed) PageNote(stringResource(R.string.rc_no_usage), Modifier.padding(horizontal = 24.dp, vertical = 6.dp).testTag("recents:note:usage"))
    if (!shizuku) PageNote(stringResource(R.string.rc_no_shizuku_note), Modifier.padding(horizontal = 24.dp, vertical = 6.dp).testTag("recents:note:shizuku"))
    if (undoMessage != null) UndoBar(undoMessage, onUndo, onUndoDone)
    AppBar(
        buildList {
            add(AppBarItem(Mark.Close, stringResource(R.string.rc_close_all), onCloseAll))
            add(AppBarItem(Mark.Reading, stringResource(R.string.rc_previews), onPreviews).marked(previewsOn))
            add(AppBarItem(Mark.Window, stringResource(R.string.rc_android), onAndroid))
            if (!usageAllowed) add(AppBarItem(Mark.Gear, stringResource(R.string.rc_usage_allow), onUsage))
        },
        menu = if (onOptions != null) listOf(AppBarItem(Mark.Gear, stringResource(R.string.rcb_options), onOptions)) else emptyList(),
    )
    menuFor?.let { entry ->
        val actions = menu?.invoke(entry).orEmpty()
        DialogFrame(onCancel = { menuFor = null }, title = entry.label) {
            Column(Modifier.testTag("recents:menu")) {
                actions.forEachIndexed { i, action -> MenuItem(action.label, { menuFor = null; action.onClick() }, Modifier.testTag("recents:menu:$i")) }
            }
        }
    }
}
