package com.metrowin.launcher.ui.actioncenter

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.metrowin.launcher.ui.components.metroItem
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.metrowin.launcher.ui.theme.MetroAccents
import androidx.compose.ui.semantics.heading
import com.metrowin.launcher.ui.components.centeredContent
import com.metrowin.launcher.ui.components.topBarsPadding
import com.metrowin.launcher.ui.theme.frame
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.metrowin.launcher.ui.anim.metroTween
import com.metrowin.launcher.notifications.Mute
import androidx.compose.animation.core.animateFloatAsState
import com.metrowin.launcher.ui.theme.pageBackground
import com.metrowin.launcher.ui.theme.squareClip
import android.text.format.DateUtils
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.platform.LocalConfiguration
import com.metrowin.launcher.calendar.CalendarLogic
import com.metrowin.launcher.data.CenterSide
import com.metrowin.launcher.data.TabletCenter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.metrowin.launcher.notifications.NotifAction
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.anim.metroCollapse
import com.metrowin.launcher.ui.anim.metroExpand
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.anim.flipIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.metrowin.launcher.data.SimReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.notifications.NotificationGroups
import com.metrowin.launcher.notifications.NotificationItem
import com.metrowin.launcher.ui.components.FontScaleAtMost
import com.metrowin.launcher.notifications.HistoryFilter
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.cutoutSidesPadding
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ConnectionPanel
import com.metrowin.launcher.data.QuickAction
import com.metrowin.launcher.data.ScreenTimeouts
import com.metrowin.launcher.data.RingerMode
import com.metrowin.launcher.ui.components.MetroSlider
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.notifications.NotificationEntry
import com.metrowin.launcher.notifications.Snooze
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppSquare
import com.metrowin.launcher.ui.components.GlyphIcon
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.gesture.PullPanel
import androidx.compose.ui.platform.LocalDensity
import com.metrowin.launcher.ui.gesture.PullRules
import com.metrowin.launcher.ui.gesture.pushUpConnection
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.litFill
import com.metrowin.launcher.ui.theme.onAccent
import kotlinx.coroutines.launch
import com.metrowin.launcher.notifications.MessageLine
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import android.text.format.DateFormat
import androidx.compose.ui.platform.LocalContext
import com.metrowin.launcher.data.ClockFormat
import com.metrowin.launcher.data.ClockHours
import com.metrowin.launcher.data.ProfileState
import com.metrowin.launcher.data.QuickProfile
import com.metrowin.launcher.notifications.MediaInfo
import com.metrowin.launcher.notifications.rememberMediaInfo
import com.metrowin.launcher.ui.anim.LaunchedWhileStarted
import com.metrowin.launcher.ui.start.Transport
import com.metrowin.launcher.ui.start.TransportButton
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.abs

/**
 * The Windows Phone Action Center, pulled down from the top of Start: four quick buttons that open out to
 * the rest, a link to all settings, and the notifications, each of which swipes away to the right.
 *
 * [panel] says how far it is pulled down (0 hidden, 1 fully open). It follows the finger one to one, and
 * a drag up anywhere on it, including past the end of the notifications, pushes it back up.
 */
@Composable
fun ActionCenter(
    slots: List<QuickAction>,
    states: Map<QuickAction, Boolean?>,
    notifications: List<NotificationEntry>,
    appsByPackage: Map<String, AppItem>,
    hasNotificationAccess: Boolean,
    panel: PullPanel,
    onAction: (QuickAction) -> Unit,
    onAllSettings: () -> Unit,
    onOpenNotification: (NotificationEntry) -> Unit,
    onDismissNotification: (NotificationEntry) -> Unit,
    onClearAll: () -> Unit,
    onTurnOnNotificationAccess: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** The length of the screen timeout, in milliseconds: the button of it says it instead of its name. */
    timeout: Int? = null,
    /** Sends the typed answer to a notification that can be answered; says whether it went. Null: no reply link. */
    onReply: ((NotificationEntry, String) -> Boolean)? = null,
    /** The notifications of an app with several show as one line that opens. */
    groupConversations: Boolean = false,
    /** The volume, the brightness and the sound mode under the buttons; null leaves them out. */
    controls: ActionControls? = null,
    /** Puts a notification away for a while (a long press on it shows the way); null leaves the choice out. */
    onSnooze: ((NotificationEntry, Snooze.Option) -> Unit)? = null,
    /** Opens the notification settings of the app a notification came from. */
    onAppNotificationSettings: ((NotificationEntry) -> Unit)? = null,
    /** Silences the app of a notification for a while (a long press on it shows the way); null leaves the choice out. */
    onMute: ((NotificationEntry, Mute.Option) -> Unit)? = null,
    /** What the button an app put on a notification does (archive, mark as read…); null leaves those buttons out. */
    onNotificationAction: ((NotificationEntry, NotifAction) -> Unit)? = null,
    /** What was dismissed lately, to look at and open again; empty leaves that part out. */
    history: List<NotificationEntry> = emptyList(),
    onClearHistory: (() -> Unit)? = null,
    /** The room to leave for the bars and the camera cut-out when the window does not get the insets itself (a window over other apps); null takes them from the window. */
    contentPadding: PaddingValues? = null,
    connections: ConnectionPanel = ConnectionPanel(),
    onConnectionList: ((QuickAction) -> Unit)? = null,
    onAllowConnections: ((QuickAction) -> Unit)? = null,
    /** A long press on any other button: it opens the screen of its own (see [QuickAction.holdScreen]); null leaves those buttons without one. */
    onHoldAction: ((QuickAction) -> Unit)? = null,
    /** Every button in the order the user gave them (the first four on top); null: the four of [slots], and the rest as they come. */
    order: List<QuickAction>? = null,
    /** Keeps a new order, made in the arrange mode of the panel; null leaves that mode out. */
    onOrder: ((List<QuickAction>) -> Unit)? = null,
    /** How the time at the top of the panel is written. */
    clockHours: ClockHours = ClockHours.System,
    /** The messages of the conversations that have more than one, by the key of their notification: the earlier ones are under the newest, one touch away. */
    messageLines: Map<String, List<MessageLine>> = emptyMap(),
    /** The quick profiles of the settings (home, work, night) that hold something, with the one on now; null or none saved leaves the row out. */
    quickProfiles: ProfileState? = null,
    onProfile: ((QuickProfile) -> Unit)? = null,
    /** On a tablet the panel is at one side and shows one of its two halves; [CenterSide.Full] is the panel of the phone. */
    side: CenterSide = CenterSide.Full,
    /** The apps silenced from the panel and until when, with the way to let one speak again; null leaves the list out. */
    muted: Map<String, Long> = emptyMap(),
    onUnmute: ((String) -> Unit)? = null,
    /** On a phone, the half of the top edge the panel was pulled from, used when the options ask for it. */
    openedFrom: CenterSide? = null,
) {
    val context = LocalContext.current
    val options = remember { AcOptions(AcOptions.prefs(context)) }
    var optionsOpen by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var search by remember { mutableStateOf("") }
    // From the room the panel has, not from the way the phone is held: a narrow window of a phone on its side keeps one column.
    var landscape by remember { mutableStateOf(false) }
    // The half on screen: the one the finger asked for, and the other by the link at the top (the only way without a swipe).
    var zone by remember(side) { mutableStateOf(side) }
    val tablet = side != CenterSide.Full
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val panelWidth = minOf(screenWidth, if (zone == CenterSide.Controls) TabletCenter.CONTROLS_DP else TabletCenter.NOTIFICATIONS_DP)
    val twoColumns = zone == CenterSide.Notifications && panelWidth >= TabletCenter.TWO_COLUMNS_DP
    val currentClose by rememberUpdatedState(onClose)
    // The music that plays in any app, with its buttons, while the panel is up.
    val media = rememberMediaInfo(true)
    val colors = LocalMetroColors.current
    var expanded by remember { mutableStateOf(false) }
    // The open list, and the last one opened, which stays drawn while it closes.
    var openList by remember { mutableStateOf<QuickAction?>(null) }
    var lastList by remember { mutableStateOf(QuickAction.Wifi) }
    // The strength of the flashlight is chosen in a strip that a long press on its button opens.
    var torchOpen by remember { mutableStateOf(false) }
    // The arrange mode: a touch picks a button, the next touch on another puts the first one in its place.
    var arranging by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<QuickAction?>(null) }
    val every = order ?: (slots + QuickAction.entries.filter { it !in slots })
    // While arranging every button is there to be moved, the hidden ones too.
    val all = if (arranging) every else every.filter { it.id !in options.hiddenButtons }
    val columns = options.columns
    val topFour = all.take(columns)
    val holdButton: ((QuickAction) -> Unit)? = if (arranging || (onConnectionList == null && onHoldAction == null)) null else { action ->
        val hasList = action == QuickAction.Wifi || action == QuickAction.Bluetooth
        if (action == QuickAction.Flashlight && controls != null && controls.torchLevels > 1) {
            torchOpen = !torchOpen
        } else if (!hasList) {
            onHoldAction?.invoke(action)
        } else {
            val look = onConnectionList ?: {}
            if (openList == action) {
                openList = null
            } else {
                openList = action
                lastList = action
                look(action)
            }
        }
    }
    // A radio takes a moment: its button shows a bar until the state changes, or for three seconds.
    var busy by remember { mutableStateOf<Pair<QuickAction, Boolean?>?>(null) }
    LaunchedEffect(busy, states) {
        val waiting = busy ?: return@LaunchedEffect
        if (states[waiting.first] != waiting.second) busy = null
    }
    LaunchedEffect(busy) { if (busy != null) { delay(3_000); busy = null } }
    val view = androidx.compose.ui.platform.LocalView.current
    val tap: (QuickAction) -> Unit = { action ->
        if (!arranging) {
            if (options.haptic) view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            if (action in SLOW && states[action] != null) busy = action to states[action]
            onAction(action)
        } else {
            val current = picked
            when {
                current == null -> picked = action
                current == action -> picked = null
                else -> {
                    onOrder?.invoke(QuickAction.move(every, every.indexOf(current), every.indexOf(action)))
                    picked = null
                }
            }
        }
    }
    val shownStates = if (arranging) QuickAction.entries.associateWith { it == picked } else states
    // A tablet always puts the notifications of an app together.
    val grouped = groupConversations || tablet
    // Swiped away but not gone yet: a few seconds to take it back. Gone when the panel goes.
    val leaving = remember { androidx.compose.runtime.mutableStateListOf<NotificationEntry>() }
    var stamp by remember { mutableStateOf(0) }
    val commit by rememberUpdatedState {
        val going = leaving.toList()
        leaving.clear()
        going.forEach(onDismissNotification)
    }
    LaunchedEffect(stamp) { if (stamp > 0) { delay(4_000); commit() } }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { commit() } }
    val dismiss: (NotificationEntry) -> Unit = { entry ->
        if (options.undo) { leaving.removeAll { it.key == entry.key }; leaving += entry; stamp++ } else onDismissNotification(entry)
    }
    val pinned = options.pinned
    val here = notifications.filter { n -> leaving.none { it.key == n.key } }
    val wanted = if (search.isBlank()) here else HistoryFilter.apply(here, search, null) { appsByPackage[it]?.label ?: it }
    // The pinned ones stay on top, alone: a group would hide them.
    val listed = remember(wanted, grouped, pinned) {
        wanted.filter { it.key in pinned }.map(NotificationItem::Single) + NotificationGroups.build(wanted.filter { it.key !in pinned }, grouped)
    }
    var openGroups by remember { mutableStateOf(emptySet<String>()) }
    // Pulled from the right half: every button; from the left half: the notifications.
    val scroll = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(openedFrom, panel.isShown) {
        if (!panel.isShown || tablet || !options.sides) return@LaunchedEffect
        if (openedFrom == CenterSide.Controls) expanded = true
        if (openedFrom == CenterSide.Notifications) scroll.scrollToItem(1)
    }
    val dead = PullRules.PUSH_UP_DEAD_DP * LocalDensity.current.density
    // A second pull down on the open panel opens all the buttons.
    val again = dead * 4
    val pullAgain = remember(panel, again) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            var sum = 0f
            override fun onPostScroll(consumed: Offset, available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput && available.y > 0f && panel.progress >= 1f) {
                    sum += available.y
                    if (sum > again) { expanded = true; sum = 0f }
                } else if (available.y < 0f) sum = 0f
                return Offset.Zero
            }
        }
    }
    val pushUp = remember(panel, dead) { pushUpConnection(panel, dead) }
    val ac = remember(options, onClose) {
        AcScope(options, { viewing = it }, onClose)
    }
    ac.notifications = here
    ac.dismiss = dismiss
    ac.snooze = onSnooze
    ac.mute = onMute
    CompositionLocalProvider(LocalMessageLines provides messageLines, LocalWideReply provides tablet, LocalAc provides ac) {
    Box(
        modifier
            .fillMaxSize()
            // The only place the progress is read, and in the draw phase: pulling never recomposes the panel.
            .graphicsLayer { translationY = -(1f - panel.progress.coerceIn(0f, 1f)) * size.height }
            .then(
                when {
                    tablet -> Modifier
                    options.opacity >= 100 -> Modifier.pageBackground()
                    else -> Modifier.background(colors.background.copy(alpha = options.opacity / 100f))
                },
            )
            .nestedScroll(pushUp)
            .nestedScroll(pullAgain)
            // Dragging on the buttons and the headings, which do not scroll, moves the panel too.
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta -> panel.dragByPx(delta) },
                onDragStopped = { velocity -> panel.release(velocity) },
            )
            // Swallow touches so Start underneath does not react. On a tablet a touch beside the panel puts it away.
            .pointerInput(tablet) { detectTapGestures { if (tablet) currentClose() } },
    ) {
        Column(
            Modifier
                .onSizeChanged { landscape = it.width > it.height }
                .then(
                    if (!tablet) Modifier.fillMaxSize() else Modifier
                        .align(if (zone == CenterSide.Notifications) Alignment.TopStart else Alignment.TopEnd)
                        .width(panelWidth.dp).fillMaxHeight()
                        .pageBackground()
                        .pointerInput(Unit) { detectTapGestures { } }
                        .testTag("ac:side:${zone.name}"),
                )
                .then(if (contentPadding != null) Modifier.padding(contentPadding) else Modifier.topBarsPadding().navigationBarsPadding().cutoutSidesPadding())
                .then(if (tablet) Modifier else Modifier.centeredContent()),
        ) {
            // The buttons, the sliders and the notifications are one list that scrolls together: on a short screen or with big
            // text the notifications are reached by scrolling, not squeezed out of the panel.
            val reducedMotion = com.metrowin.launcher.ui.theme.LocalReduceMotion.current
            var clearing by remember { mutableStateOf(false) }
            LaunchedEffect(clearing) {
                if (!clearing) return@LaunchedEffect
                kotlinx.coroutines.delay(CLEAR_ALL_MS)
                onClearAll()
                clearing = false
            }
            val quickItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                item(key = "quick") {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        PanelClock(clockHours, Modifier.padding(horizontal = 4.dp), onClose)
                        // As on 8.1 the closed panel says little: the rest is read once it is opened.
                        if (expanded || tablet) {
                            HeadInfo(options, panel.isShown, onClose)
                            SimOperators(panel.isShown)
                        }
                        if (tablet) {
                            val other = if (zone == CenterSide.Controls) CenterSide.Notifications else CenterSide.Controls
                            Box(Modifier.testTag("ac:switch").metroPress(onClick = { zone = other }).padding(horizontal = 12.dp, vertical = 8.dp)) {
                                MetroText(
                                    stringResource(if (other == CenterSide.Controls) R.string.tablet_ac_controls else R.string.tablet_ac_notifications),
                                    size = 17.sp, weight = FontWeight.Normal, color = LocalAccent.current,
                                )
                            }
                        }
                        if (zone != CenterSide.Notifications) {
                        val (mobile, hotspot) = dataCaptions(panel.isShown)
                        val extra = mapOf(QuickAction.MobileData to mobile, QuickAction.Hotspot to hotspot)
                        QuickRow(topFour, shownStates, tap, timeout, connections = connections, onHold = holdButton, columns = columns, captions = extra, busy = busy?.first)
                        AnimatedVisibility(
                            openList != null,
                            enter = metroExpand,
                            exit = metroCollapse,
                        ) {
                            ConnectionList(
                                action = lastList, panel = connections, on = states[lastList],
                                onAllow = { onAllowConnections?.invoke(lastList) },
                                // The screen of Android, never the button itself: that switches the radio.
                                onOpenSettings = { onHoldAction?.invoke(lastList) },
                                onLeave = { panel.close() },
                                onClose = { openList = null },
                            )
                        }
                        AnimatedVisibility(
                            torchOpen && controls != null,
                            enter = metroExpand,
                            exit = metroCollapse,
                        ) {
                            controls?.let { TorchPanel(it) }
                        }
                        // The rest of the buttons open out, and turn in one after the other like the tiles of Start.
                        AnimatedVisibility(
                            expanded || arranging || tablet,
                            enter = expandVertically(metroTween(durationMillis = 180, easing = Motion.Decelerate)) + fadeIn(metroTween(120)),
                            exit = metroCollapse,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val others = all.drop(columns)
                                others.chunked(columns).forEachIndexed { rowIndex, row ->
                                    QuickRow(row, shownStates, tap, timeout, firstIndex = rowIndex * columns, connections = connections, onHold = holdButton, columns = columns, captions = extra, busy = busy?.first)
                                }
                            }
                        }
                        if (arranging) {
                            MetroText(
                                stringResource(R.string.ac_arrange_hint), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = Int.MAX_VALUE,
                                modifier = Modifier.testTag("ac:arrange:hint"),
                            )
                        }
                        // A tablet has the room: every volume and the brightness together.
                        if (controls != null && (expanded || tablet)) ControlsBlock(controls, expanded || tablet, options, states[QuickAction.AutoBrightness]) { onAction(QuickAction.AutoBrightness) }
                        val sessions = mediaSessions(panel.isShown)
                        var picked2 by remember { mutableStateOf<String?>(null) }
                        val playing = sessions.firstOrNull { it.packageName == picked2 } ?: media
                        if (playing != null) {
                            MediaCard(playing, large = tablet)
                            MediaExtras(playing, sessions, { picked2 = it }, onClose)
                        }
                        if (tablet) MonthCalendar()
                        if (quickProfiles != null && quickProfiles.saved.isNotEmpty() && onProfile != null) ProfileChips(quickProfiles, onProfile)
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            // As on the phone: the link to all the settings on the left, the arrow that opens the rest of the buttons on the right.
                            Row(
                                Modifier.weight(1f).testTag("ac:allsettings").metroPress(onClick = onAllSettings).padding(horizontal = 4.dp, vertical = 10.dp),
                            ) {
                                MetroText(stringResource(R.string.ac_all_settings).uppercase(), size = 14.sp, weight = FontWeight.SemiBold, color = LocalAccent.current)
                            }
                            val full = expanded || arranging || tablet || optionsOpen
                            if (onOrder != null && full) {
                                Box(
                                    Modifier.testTag("ac:arrange").metroPress(onClick = {
                                        arranging = !arranging
                                        picked = null
                                        torchOpen = false
                                        openList = null
                                    }).padding(horizontal = 8.dp, vertical = 8.dp),
                                ) {
                                    MetroText(
                                        stringResource(if (arranging) R.string.ac_arrange_done else R.string.ac_arrange).uppercase(),
                                        size = 14.sp, weight = FontWeight.SemiBold, color = LocalAccent.current,
                                    )
                                }
                            }
                            val optionsLabel = stringResource(R.string.ac_options)
                            // A gear and not a word: in the longer languages there is no room for one next to the two other links.
                            if (full) Box(
                                Modifier.testTag("ac:options:open").semantics { contentDescription = optionsLabel }
                                    .metroPress(onClick = { optionsOpen = !optionsOpen }).padding(horizontal = 10.dp, vertical = 8.dp),
                            ) { GlyphIcon(Glyph.Settings, 22.dp, color = LocalAccent.current) }
                            if (!tablet) ExpandChevron(expanded) { expanded = !expanded }
                        }
                        if (optionsOpen) OptionsBlock(options)
                        }
                    }
                }
            }
            val noteItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                if (zone != CenterSide.Controls) {
                item(key = "heading") {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(colors.foreground.copy(alpha = 0.2f)))
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MetroText(
                            stringResource(R.string.ac_notifications).uppercase() + if (here.isNotEmpty()) " (${here.size})" else "", size = 13.sp, weight = FontWeight.SemiBold, color = colors.subtle,
                            modifier = Modifier.weight(1f).padding(vertical = 10.dp).semantics { heading() },
                        )
                        if (notifications.isNotEmpty()) {
                            Box(Modifier.metroPress(onClick = {
                                // With the undo each one is only set aside; the whole list goes when the time is up.
                                if (options.undo) here.forEach(dismiss) else if (reducedMotion) onClearAll() else clearing = true
                            }).padding(8.dp)) {
                                MetroText(stringResource(R.string.ac_clear_all).uppercase(), size = 13.sp, weight = FontWeight.SemiBold, color = LocalAccent.current)
                            }
                        }
                    }
                }
                if (leaving.isNotEmpty()) item(key = "undo") {
                    AcLink(stringResource(R.string.ac_undo, leaving.size), Modifier.padding(horizontal = 12.dp).testTag("ac:undo")) { leaving.clear() }
                }
                if (here.size > 4 || search.isNotEmpty()) item(key = "search") {
                    MetroTextField(search, { search = it }, stringResource(R.string.notif_history_search), Modifier.padding(horizontal = 12.dp, vertical = 4.dp).testTag("ac:search"))
                }
                if (hasNotificationAccess && options.ongoing) item(key = "ongoing") { Ongoing(panel.isShown, appsByPackage, onOpenNotification) }
                when {
                    !hasNotificationAccess -> item(key = "access") {
                        Column(
                            Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            MetroText(
                                stringResource(R.string.ac_access_needed),
                                size = 16.sp, weight = FontWeight.Normal, color = colors.subtle, lineHeight = 22.sp,
                            )
                            MetroButton(stringResource(R.string.ac_turn_on), onClick = onTurnOnNotificationAccess)
                        }
                    }
                    here.isEmpty() -> item(key = "empty") {
                        MetroText(
                            stringResource(R.string.ac_empty),
                            size = 17.sp, weight = FontWeight.Normal, color = colors.subtle,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                        )
                    }
                    else -> itemsIndexed(listed.chunked(if (twoColumns) 2 else 1), key = { _, row -> row.first().key }) { index, row ->
                        // New ones come in as they arrive, and the others move over to make room.
                        Row(metroItem()) {
                        row.forEach { item ->
                        val enter = Modifier.weight(1f).featherIn(index, item.key)
                        when (item) {
                            is NotificationItem.Single ->
                                NotificationRow(
                                    item.entry, appsByPackage[item.entry.appKey], onOpenNotification, dismiss, onReply, onSnooze,
                                    onAppNotificationSettings, onNotificationAction, enter, onMute = onMute,
                                )
                            is NotificationItem.Group -> {
                                val open = item.packageName in openGroups
                                Column(enter) {
                                    GroupRow(
                                        item, appsByPackage[item.latest.appKey], open,
                                        onToggle = { openGroups = if (open) openGroups - item.packageName else openGroups + item.packageName },
                                        onDismiss = { item.entries.forEach(dismiss) },
                                    )
                                    // The notifications of the app open out under its line, and come in one after the other.
                                    AnimatedVisibility(
                                        open,
                                        enter = metroExpand,
                                        exit = metroCollapse,
                                    ) {
                                        Column(Modifier.testTag("notification:group:list:${item.packageName}")) {
                                            item.entries.forEachIndexed { slot, entry ->
                                                Box(Modifier.padding(start = 24.dp).featherIn(slot, entry.key)) {
                                                    NotificationRow(entry, null, onOpenNotification, dismiss, onReply, onSnooze, onAppNotificationSettings, onNotificationAction, onMute = onMute)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }
                        if (twoColumns && row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                if (hasNotificationAccess) item(key = "snoozed") { Snoozed(panel.isShown, appsByPackage, onOpenNotification) }
                if (onUnmute != null) item(key = "muted") { Muted(muted, onUnmute) }
                if (history.isNotEmpty()) {
                    item(key = "history") { HistoryBlock(history, appsByPackage, onOpenNotification, onClearHistory) }
                }
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalClearing provides clearing) {
            // A phone on its side has room for two columns: the buttons, and the notifications.
            if (!tablet && landscape) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyColumn(Modifier.weight(1f).fillMaxHeight().testTag("ac:left"), content = quickItems)
                    LazyColumn(Modifier.weight(1f).fillMaxHeight().testTag("ac:right"), content = noteItems)
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), scroll) {
                    quickItems()
                    noteItems()
                }
            }
            }

            PullUpHandle(onClose)
        }
        viewing?.let { PictureViewer(it) { viewing = null } }
    }
    }
}

/** What the rows of the notifications need of the panel. */
private class AcScope(val options: AcOptions, val view: (android.graphics.Bitmap) -> Unit, val leave: () -> Unit) {
    var notifications: List<NotificationEntry> = emptyList()
    var dismiss: (NotificationEntry) -> Unit = {}
    var snooze: ((NotificationEntry, Snooze.Option) -> Unit)? = null
    var mute: ((NotificationEntry, Mute.Option) -> Unit)? = null
}

private val LocalAc = staticCompositionLocalOf<AcScope> { error("no action center") }

/** The buttons whose work takes a moment to show. */
private val SLOW = setOf(QuickAction.Wifi, QuickAction.Bluetooth, QuickAction.Airplane, QuickAction.MobileData, QuickAction.Location, QuickAction.Nfc)

@Composable
private fun Ongoing(shown: Boolean, apps: Map<String, AppItem>, onOpen: (NotificationEntry) -> Unit) {
    val context = LocalContext.current
    val list by produceState<List<NotificationEntry>>(emptyList(), shown) {
        while (shown) {
            value = com.metrowin.launcher.notifications.NotificationHub.ongoing()
            delay(1_000)
        }
    }
    if (list.isEmpty()) return
    Section(stringResource(R.string.ac_ongoing), list.size, "ac:ongoing", startOpen = list.any { it.progress != null }) {
        list.forEach { e ->
            SectionRow(listOf(apps[e.appKey]?.label ?: appName(context, e.packageName), e.title).filter { it.isNotBlank() }.joinToString(": "), e.text, null, e.progress, { onOpen(e) })
        }
    }
}

@Composable
private fun Snoozed(shown: Boolean, apps: Map<String, AppItem>, onOpen: (NotificationEntry) -> Unit) {
    val context = LocalContext.current
    val list by produceState<List<NotificationEntry>>(emptyList(), shown) {
        while (shown) {
            value = com.metrowin.launcher.notifications.NotificationHub.snoozed()
            delay(2_000)
        }
    }
    if (list.isEmpty()) return
    val wake = stringResource(R.string.ac_wake)
    Section(stringResource(R.string.ac_snoozed), list.size, "ac:snoozed") {
        list.forEach { e ->
            SectionRow(apps[e.appKey]?.label ?: appName(context, e.packageName), e.title.ifBlank { e.text }, wake, onOpen = { onOpen(e) }) {
                com.metrowin.launcher.notifications.NotificationHub.wake(e.key)
            }
        }
    }
}

@Composable
private fun Muted(muted: Map<String, Long>, onUnmute: (String) -> Unit) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val list = muted.filterValues { it > now }.toList()
    if (list.isEmpty()) return
    val unmute = stringResource(R.string.ac_unmute)
    Section(stringResource(R.string.ac_muted), list.size, "ac:muted") {
        list.forEach { (pkg, until) ->
            SectionRow(appName(context, pkg), DateUtils.getRelativeTimeSpanString(until, now, DateUtils.MINUTE_IN_MILLIS).toString(), unmute, onOpen = {}) { onUnmute(pkg) }
        }
    }
}

/** The messages of the notifications that hold several (see [ActionCenter]); read by each row. */
private val LocalMessageLines = staticCompositionLocalOf<Map<String, List<MessageLine>>> { emptyMap() }

/** True on a tablet: the answer to a notification has its wide field there already. */
private val LocalWideReply = staticCompositionLocalOf { false }

/** The month of today, with today lit, as the calendar of the panel of a tablet. */
@Composable
private fun MonthCalendar() {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val locale = Locale.getDefault()
    var today by remember { mutableStateOf(java.time.LocalDate.now()) }
    LaunchedWhileStarted(Unit) { today = java.time.LocalDate.now() }
    val first = java.time.temporal.WeekFields.of(locale).firstDayOfWeek
    val weeks = remember(today, first) { CalendarLogic.weeks(java.time.YearMonth.from(today), first) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("ac:calendar"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MetroText(
            today.format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", locale)), size = 18.sp, weight = FontWeight.Normal,
            modifier = Modifier.padding(start = 6.dp).semantics { heading() },
        )
        Row(Modifier.fillMaxWidth()) {
            weeks.first().forEach { day ->
                MetroText(
                    day.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, locale), size = 13.sp, weight = FontWeight.Normal,
                    color = colors.subtle, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        weeks.forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    val now = day == today
                    MetroText(
                        "${day.dayOfMonth}", size = 15.sp, weight = FontWeight.Normal, textAlign = TextAlign.Center,
                        color = if (now) onAccent() else if (day.month == today.month) colors.foreground else colors.subtle.copy(alpha = 0.5f),
                        modifier = Modifier.weight(1f).then(if (now) Modifier.background(accent) else Modifier).padding(vertical = 4.dp),
                    )
                }
            }
        }
    }
}

/** The operator of each SIM under the clock, read each time the panel comes up (it needs the phone permission; without it the line is left out). */
@Composable
private fun SimOperators(shown: Boolean) {
    val context = LocalContext.current
    val line by produceState<String?>(null, shown) {
        if (shown) value = withContext(Dispatchers.IO) { SimReader.operatorLine(SimReader.operators(context)) }
    }
    line?.let {
        MetroText(it, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp).testTag("ac:operators"))
    }
}

/** The status line at the top of the panel, as on Windows Phone 8.1: the time, and the date at the other end; redrawn when the minute changes. */
@Composable
private fun PanelClock(hours: ClockHours, modifier: Modifier = Modifier, onLeave: () -> Unit = {}) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedWhileStarted(Unit) {
        while (true) {
            val current = LocalDateTime.now()
            now = current
            delay((60 - current.second) * 1_000L - current.nano / 1_000_000 + 50)
        }
    }
    val locale = Locale.getDefault()
    val is24 = hours.is24(DateFormat.is24HourFormat(context))
    val meridiem = ClockFormat.meridiem(now.toLocalTime(), is24, locale)
    Row(modifier.fillMaxWidth().testTag("ac:clock"), verticalAlignment = Alignment.Bottom) {
        MetroText(ClockFormat.time(now.toLocalTime(), is24, locale), size = 26.sp, modifier = Modifier.testTag("ac:time").metroPress(onClick = { openClock(context); onLeave() }))
        if (meridiem.isNotEmpty()) MetroText(meridiem, size = 13.sp, weight = FontWeight.Normal, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
        MetroText(
            ClockFormat.date(now.toLocalDate(), locale), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle,
            textAlign = TextAlign.End, maxLines = Int.MAX_VALUE, modifier = Modifier.weight(1f).testTag("ac:date").metroPress(onClick = { openCalendar(context); onLeave() }).padding(start = 12.dp, bottom = 3.dp),
        )
    }
}

/** The song that plays in any app: its picture, its name and who plays it, with previous, play or pause, and next. */
@Composable
private fun MediaCard(media: MediaInfo, large: Boolean = false) {
    val colors = LocalMetroColors.current
    val background = colors.containers.getOrElse(0) { colors.surface }
    if (large) {
        // A tablet: the picture, the names under it, and big buttons.
        Column(Modifier.fillMaxWidth().testTag("ac:music").background(background).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (media.art != null) Image(media.art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(200.dp))
            MetroText(media.title, size = 24.sp, maxLines = 2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp).testTag("ac:music:title"))
            if (media.artist.isNotBlank()) MetroText(media.artist, size = 16.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                val big = Modifier.graphicsLayer { scaleX = LARGE_BUTTON; scaleY = LARGE_BUTTON }
                Box(big) { TransportButton(Transport.Previous, "ac:music:prev", colors.foreground) { media.previous() } }
                Box(big) { TransportButton(if (media.playing) Transport.Pause else Transport.Play, "ac:music:toggle", colors.foreground) { media.playPause() } }
                Box(big) { TransportButton(Transport.Next, "ac:music:next", colors.foreground) { media.next() } }
            }
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().testTag("ac:music").background(background).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (media.art != null) {
            Image(media.art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp))
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            MetroText(media.title, size = 18.sp, maxLines = 1, modifier = Modifier.testTag("ac:music:title"))
            if (media.artist.isNotBlank()) MetroText(media.artist, size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
        }
        TransportButton(Transport.Previous, "ac:music:prev", colors.foreground) { media.previous() }
        TransportButton(if (media.playing) Transport.Pause else Transport.Play, "ac:music:toggle", colors.foreground) { media.playPause() }
        TransportButton(Transport.Next, "ac:music:next", colors.foreground) { media.next() }
    }
}

/** What the sliders and the sound buttons of the panel show, and what they do. */
class ActionControls(
    /** 0 to 1, or null when the phone has no volume to read. */
    val volume: Float?,
    val ringer: RingerMode?,
    val brightness: Float?,
    /** False until the user gives the access that changing the brightness needs. */
    val canSetBrightness: Boolean,
    val onVolume: (Float) -> Unit,
    val onRinger: (RingerMode) -> Unit,
    val onBrightness: (Float) -> Unit,
    val onAllowBrightness: () -> Unit,
    /** How strong the flashlight shines, 0 to 1; null while it is off or has only one strength. */
    val torch: Float? = null,
    val onTorch: (Float) -> Unit = {},
    /** How many strengths the flashlight has (1: only on and off) and the one the user chose for when it is switched on, 0 to 1. */
    val torchLevels: Int = 1,
    val torchPreferred: Float = 1f,
    /** The volume of the ringtone and of the alarms, 0 to 1, shown when the panel is opened out; null leaves one out. */
    val ringVolume: Float? = null,
    val alarmVolume: Float? = null,
    val onRingVolume: (Float) -> Unit = {},
    val onAlarmVolume: (Float) -> Unit = {},
    /** The names of the volume presets, shown as buttons under the sound modes, and what a touch on one does. */
    val profiles: List<String> = emptyList(),
    val onProfile: (Int) -> Unit = {},
)

/** The strength the flashlight is lit at, chosen with a slider; moving it lights the flashlight at that strength, and it is kept for the next time. */
@Composable
private fun TorchPanel(controls: ActionControls) {
    val colors = LocalMetroColors.current
    Column(Modifier.fillMaxWidth().testTag("ac:torchpanel"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(Glyph.Flashlight, 26.dp, color = colors.subtle)
            Box(Modifier.weight(1f).padding(start = 12.dp).testTag("ac:torchpanel:slider")) {
                MetroSlider(controls.torch ?: controls.torchPreferred, controls.onTorch, stringResource(R.string.ac_torch))
            }
        }
        MetroText(stringResource(R.string.ac_torch_hint), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = Int.MAX_VALUE)
    }
}

/** The volume and the brightness as sliders (the ones chosen, in the order chosen), and the three sound modes as buttons. */
@Composable
private fun ControlsBlock(controls: ActionControls, expanded: Boolean, options: AcOptions, auto: Boolean?, onAuto: () -> Unit) {
    val colors = LocalMetroColors.current
    Column(Modifier.padding(top = 6.dp).testTag("ac:controls"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        @Composable
        fun row(value: Float, onChange: (Float) -> Unit, label: Int, tag: String, glyph: Glyph, tail: @Composable () -> Unit = {}) =
            SliderRow(value, onChange, stringResource(label), tag, { GlyphIcon(glyph, 26.dp, color = colors.subtle) }, tail)
        options.sliders().filter { it.name !in options.hiddenSliders }.forEach { slider ->
            when (slider) {
                AcSlider.Volume -> controls.volume?.let { row(it, controls.onVolume, R.string.ac_volume, "ac:volume", Glyph.Bell) }
                // The ringtone and the alarms come out when the panel is opened out.
                AcSlider.Ring -> if (expanded) controls.ringVolume?.let { row(it, controls.onRingVolume, R.string.ac_ring_volume, "ac:ringvolume", Glyph.Phone) }
                AcSlider.Alarm -> if (expanded) controls.alarmVolume?.let { row(it, controls.onAlarmVolume, R.string.ac_alarm_volume, "ac:alarmvolume", Glyph.Alarm) }
                AcSlider.Brightness -> controls.brightness?.let { brightness ->
                    if (controls.canSetBrightness) {
                        row(brightness, controls.onBrightness, R.string.ac_brightness, "ac:brightness", Glyph.Brightness) {
                            AcChip("A", Modifier.padding(start = 8.dp).testTag("ac:autobrightness"), auto == true, onAuto)
                        }
                    } else {
                        Box(Modifier.testTag("ac:brightness:allow").metroPress(onClick = controls.onAllowBrightness).padding(vertical = 10.dp)) {
                            MetroText(stringResource(R.string.ac_brightness_allow), size = 16.sp, weight = FontWeight.Normal, color = LocalAccent.current)
                        }
                    }
                }
                AcSlider.Torch -> controls.torch?.let { row(it, controls.onTorch, R.string.ac_torch, "ac:torch", Glyph.Flashlight) }
            }
        }
        if (controls.profiles.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp).horizontalScroll(rememberScrollState()).testTag("ac:profiles"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                controls.profiles.forEachIndexed { index, name ->
                    Box(
                        Modifier
                            .height(36.dp)
                            .testTag("ac:profile:$index")
                            .metroPress(onClick = { controls.onProfile(index) })
                            .frame(2.dp, colors.subtle, LocalStyle.current.cardShape)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        MetroText(name, size = 15.sp, weight = FontWeight.Normal, maxLines = 1)
                    }
                }
            }
        }
        controls.ringer?.let { ringer ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                RingerMode.entries.forEach { mode ->
                    val lit = mode == ringer
                    Box(
                        Modifier
                            .weight(1f)
                            .height(40.dp)
                            .testTag("ac:ringer:${mode.name}")
                            .metroPress(onClick = { controls.onRinger(mode) })
                            .litFill(lit, LocalStyle.current.cardShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        MetroText(stringResource(mode.label), size = 15.sp, weight = FontWeight.Normal, color = if (lit) onAccent() else colors.foreground)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickRow(
    actions: List<QuickAction>,
    states: Map<QuickAction, Boolean?>,
    onAction: (QuickAction) -> Unit,
    timeout: Int?,
    /** The place of the first button among those that turn in when the row appears; negative for a row that is always there. */
    firstIndex: Int = -1,
    connections: ConnectionPanel = ConnectionPanel(),
    onHold: ((QuickAction) -> Unit)? = null,
    columns: Int = QuickAction.SLOTS,
    captions: Map<QuickAction, String?> = emptyMap(),
    busy: QuickAction? = null,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        actions.forEachIndexed { column, action ->
            // Fast: a dozen buttons are all there in under a third of a second.
            val turn = if (firstIndex >= 0) Modifier.flipIn(firstIndex + column, stepMs = 10, durationMs = 180) else Modifier
            Box(Modifier.weight(1f)) {
            QuickButton(
                action, states[action], onAction, Modifier.fillMaxWidth().then(turn),
                detail = if (action == QuickAction.ScreenTimeout) timeout else null,
                // Only while it is on: off, the button says what it is.
                caption = if (states[action] == true) connections.captionFor(action) ?: captions[action] else null,
                onLongClick = if (onHold != null) ({ onHold(action) }) else null,
            )
            if (busy == action) com.metrowin.launcher.ui.components.MetroProgressBar(Modifier.fillMaxWidth().testTag("quick:busy:${action.id}"))
            }
        }
        repeat(columns - actions.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** A button of the Action Center: in the accent colour when what it controls is on, grey when it is off. */
@Composable
fun QuickButton(
    action: QuickAction,
    on: Boolean?,
    onClick: (QuickAction) -> Unit,
    modifier: Modifier = Modifier,
    detail: Int? = null,
    /** Said under the picture in place of the name. */
    caption: String? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = LocalMetroColors.current
    val lit = on == true
    // As on Windows Phone 8.1: a flat tile wider than tall, the picture in the middle and the name small in the bottom left corner.
    FontScaleAtMost(QUICK_FONT_SCALE) {
        Column(
            modifier
                .flatter(QUICK_MAX_HEIGHT)
                .testTag("quick:${action.id}")
                .metroPress(
                    onClick = { onClick(action) },
                    onLongClick = onLongClick,
                    longClickLabel = if (onLongClick != null) stringResource(R.string.ac_conn_list_label) else null,
                )
                .litFill(lit, LocalStyle.current.cardShape)
                .padding(horizontal = 5.dp, vertical = 4.dp),
            // The corner is for the square tiles: in a round one the name would be cut, so it stays in the middle.
            horizontalAlignment = if (LocalStyle.current.isClassic) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            // The picture takes what the name leaves: they can never lie one over the other.
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                GlyphIcon(action.glyph, 28.dp, color = if (lit) onAccent() else colors.foreground)
            }
            MetroText(
                // The screen timeout says how long it is now ("30 s"); the others say what they are.
                detail?.let { timeoutText(it) } ?: caption ?: stringResource(action.label),
                size = 11.sp, weight = FontWeight.Normal, minScale = 0.55f,
                color = if (lit) onAccent() else colors.foreground,
            )
        }
    }
}

/** "30 s", "2 min": a screen timeout in the words of the button. */
@Composable
private fun timeoutText(millis: Int): String {
    // A day or more is how phones store "never" (Int.MAX): not a number of minutes to read.
    if (millis >= 86_400_000) return stringResource(R.string.qa_timeout_never)
    val (value, seconds) = ScreenTimeouts.parts(millis)
    return stringResource(if (seconds) R.string.qa_timeout_seconds else R.string.qa_timeout_minutes, value)
}

/** The names of the buttons are not drawn bigger than this, however big the text is: they would not fit the square. */
private const val QUICK_FONT_SCALE = 1.3f
private const val LARGE_BUTTON = 1.4f

/** A button is not taller than this: on a wide screen, a phone on its side, the buttons stay buttons and do not become slabs. */
private val QUICK_MAX_HEIGHT = 76.dp

/** As wide as it is given, and four fifths as tall, but never taller than [max]. */
private fun Modifier.flatter(max: Dp): Modifier = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val height = minOf(width * 4 / 5, max.roundToPx())
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
}

@Composable
private fun ExpandChevron(expanded: Boolean, onClick: () -> Unit) {
    val color = LocalMetroColors.current.foreground
    // The arrow turns over as the part it opens comes out.
    val turn by animateFloatAsState(if (expanded) 1f else 0f, metroTween(durationMillis = 240, easing = Motion.Decelerate), label = "chevron")
    val description = stringResource(if (expanded) R.string.ac_a11y_collapse else R.string.ac_a11y_expand)
    Box(Modifier.testTag("ac:expand").size(48.dp).metroPress(onClick = onClick).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(18.dp, 10.dp)) {
            val stroke = 2.4.dp.toPx()
            val tipY = size.height * (1f - turn)
            val baseY = size.height - tipY
            drawLine(color, Offset(0f, baseY), Offset(size.width / 2, tipY), stroke, StrokeCap.Round)
            drawLine(color, Offset(size.width, baseY), Offset(size.width / 2, tipY), stroke, StrokeCap.Round)
        }
    }
}

/** The bar at the bottom of the panel: tap it to put the panel away (dragging it is handled by the whole panel). */
@Composable
private fun PullUpHandle(onClose: () -> Unit) {
    val colors = LocalMetroColors.current
    val currentClose by rememberUpdatedState(onClose)
    val description = stringResource(R.string.ac_a11y_close)
    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics { contentDescription = description; role = Role.Button; onClick(label = description) { currentClose(); true } }
            .pointerInput(Unit) { detectTapGestures { currentClose() } },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(48.dp, 4.dp).background(colors.subtle))
    }
}

/** The line that stands for several notifications of one app: its icon, how many there are, and the newest one. */
@Composable
private fun GroupRow(group: NotificationItem.Group, app: AppItem?, open: Boolean, onToggle: () -> Unit, onDismiss: () -> Unit) {
    val colors = LocalMetroColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .testTag("notification:group:${group.packageName}")
            .swipeToDismiss(onDismiss)
            .metroPress(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (app != null) {
            AppSquare(app, 44.dp)
        } else {
            Box(Modifier.size(44.dp).squareClip().background(colors.surface), contentAlignment = Alignment.Center) {
                GlyphIcon(Glyph.Bell, 26.dp, color = colors.subtle)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            MetroText((app?.label ?: group.latest.title).uppercase(), size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1)
            MetroText(
                pluralStringResource(R.plurals.notif_group_count, group.entries.size, group.entries.size),
                size = 15.sp, color = LocalAccent.current,
                modifier = Modifier.testTag("notification:group:count:${group.packageName}"),
            )
            AnimatedVisibility(!open, enter = expandVertically(metroTween(260)) + fadeIn(metroTween(200)), exit = shrinkVertically(metroTween(200)) + fadeOut(metroTween(120))) {
                val latest = group.latest
                MetroText(listOf(latest.title, latest.text).filter { it.isNotBlank() }.joinToString(": "), size = 15.sp, color = colors.subtle, maxLines = 2)
            }
        }
        ExpandChevron(open, onToggle)
    }
}

/** The colour of the bar of an app's notifications: one of the accents, the same one every time for the same app. */
internal fun appBarColor(packageName: String): Color = MetroAccents[Math.floorMod(packageName.hashCode(), MetroAccents.size)]

@Composable
private fun NotificationRow(
    entry: NotificationEntry,
    app: AppItem?,
    onOpen: (NotificationEntry) -> Unit,
    onDismiss: (NotificationEntry) -> Unit,
    onReply: ((NotificationEntry, String) -> Boolean)? = null,
    onSnooze: ((NotificationEntry, Snooze.Option) -> Unit)? = null,
    onAppSettings: ((NotificationEntry) -> Unit)? = null,
    onAction: ((NotificationEntry, NotifAction) -> Unit)? = null,
    modifier: Modifier = Modifier,
    onMute: ((NotificationEntry, Mute.Option) -> Unit)? = null,
) {
    val colors = LocalMetroColors.current
    val barColor = remember(entry.packageName) { appBarColor(entry.packageName) }
    // A long press shows what else can be done with it: put it away for a while, or open the settings of its app.
    var more by remember { mutableStateOf(false) }
    // A long text is read in full by a touch on the link under it.
    var wholeText by remember { mutableStateOf(false) }
    var earlier by remember { mutableStateOf(false) }
    val ac = LocalAc.current
    var revealed by remember { mutableStateOf(false) }
    val covered = entry.packageName in ac.options.hiddenContent && !revealed
    val compact = ac.options.compact
    val pinned = entry.key in ac.options.pinned
    val canExpand = !covered && (entry.longText != null || entry.text.length > LONG_TEXT)
    val leftSwipe: (() -> Unit)? = when (ac.options.swipeLeft) {
        SwipeLeft.Snooze.name -> onSnooze?.let { put -> { put(entry, Snooze.Option.Hour) } }
        SwipeLeft.Mute.name -> ac.mute?.let { quiet -> { quiet(entry, Mute.Option.Hour) } }
        else -> null
    }
    // The part that opens the notification is one button for TalkBack; the reply, which has controls of its own, is
    // below it and not inside it, so that those controls can be reached.
    Column(
        modifier
            .fillMaxWidth()
            // Whatever opens or closes in the notification (the whole text, the options, the answer) takes the room smoothly.
            .animateContentSize(metroTween(durationMillis = 280, easing = Motion.Decelerate))
            .testTag("notification:${entry.key}")
            .swipeToDismiss({ onDismiss(entry) }, leftSwipe),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .metroPress(
                    onClick = { if (covered) revealed = true else onOpen(entry) },
                    onLongClick = { more = !more },
                    longClickLabel = stringResource(R.string.a11y_more_options),
                )
                // The bar at the left is in the colour of the app, as in the Action Center of Windows Phone.
                .drawBehind { drawRect(barColor, size = Size(3.dp.toPx(), size.height)) }
                .padding(start = 12.dp, end = 12.dp, top = if (compact) 3.dp else 8.dp, bottom = if (compact) 3.dp else 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (app != null) {
                AppSquare(app, if (compact) 32.dp else 44.dp)
            } else {
                Box(Modifier.size(if (compact) 32.dp else 44.dp).squareClip().background(colors.surface), contentAlignment = Alignment.Center) {
                    GlyphIcon(Glyph.Bell, 26.dp, color = colors.subtle)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                val context = LocalContext.current
                Row(verticalAlignment = Alignment.Top) {
                    if (entry.title.isNotBlank() || covered) MetroText((if (pinned) "★ " else "") + if (covered) app?.label ?: appName(context, entry.packageName) else entry.title, size = 18.sp, weight = FontWeight.Normal, modifier = Modifier.weight(1f))
                    else Spacer(Modifier.weight(1f))
                    // The time is on the right of the first line.
                    MetroText(
                        text = DateUtils.getRelativeTimeSpanString(
                            entry.postTime, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE,
                        ).toString(),
                        size = 12.sp, weight = FontWeight.Normal, color = colors.subtle,
                        modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                    )
                }
                if (covered) {
                    MetroText(stringResource(R.string.ac_covered), size = 15.sp, color = colors.subtle, modifier = Modifier.testTag("notification:covered:${entry.key}"))
                } else if (entry.text.isNotBlank()) {
                    MetroText(
                        if (wholeText) entry.longText ?: entry.text else entry.text, size = 15.sp, color = colors.subtle,
                        maxLines = if (wholeText) Int.MAX_VALUE else if (compact) 1 else 2, modifier = Modifier.animateContentSize(metroTween(Motion.COLLAPSE_MS)),
                    )
                }
                entry.progress?.let { ProgressLine(it, Modifier.testTag("notification:progress:${entry.key}")) }
                entry.picture?.takeIf { !covered && !compact }?.let { picture ->
                    Image(
                        picture.asImageBitmap(), contentDescription = stringResource(R.string.cd_notification_picture), contentScale = ContentScale.Crop,
                        modifier = Modifier.padding(top = 6.dp).fillMaxWidth().heightIn(max = 160.dp).testTag("notification:picture:${entry.key}").metroPress(onClick = { ac.view(picture) }),
                    )
                }
            }
        }
        // A conversation with several messages says so under the newest one, and the earlier ones open out below it.
        if (!covered) FoundChips(entry, Modifier.padding(start = 12.dp + 44.dp + 14.dp, end = 12.dp, bottom = 6.dp), ac.leave)
        val lines = if (covered) emptyList() else LocalMessageLines.current[entry.key].orEmpty()
        if (lines.size > 1) {
            Box(
                Modifier.padding(start = 12.dp + 44.dp + 14.dp).testTag("notification:earlier:${entry.key}")
                    .metroPress(onClick = { earlier = !earlier }).padding(vertical = 6.dp, horizontal = 2.dp),
            ) {
                MetroText(
                    if (earlier) stringResource(R.string.notif_earlier_hide) else pluralStringResource(R.plurals.notif_earlier, lines.size - 1, lines.size - 1),
                    size = 14.sp, weight = FontWeight.Normal, color = LocalAccent.current,
                )
            }
            if (earlier) {
                Column(Modifier.padding(start = 12.dp + 44.dp + 14.dp, end = 12.dp, bottom = 6.dp).testTag("notification:earlier:list:${entry.key}")) {
                    lines.dropLast(1).asReversed().forEach { line ->
                        MetroText(
                            if (line.sender.isBlank()) line.text else "${line.sender}: ${line.text}", size = 15.sp, weight = FontWeight.Normal, color = colors.subtle,
                            maxLines = 3, modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                }
            }
        }
        if (canExpand) {
            Box(
                Modifier.padding(start = 12.dp + 44.dp + 14.dp).testTag("notification:expand:${entry.key}")
                    .metroPress(onClick = { wholeText = !wholeText }).padding(vertical = 6.dp, horizontal = 2.dp),
            ) {
                MetroText(
                    stringResource(if (wholeText) R.string.notif_less_text else R.string.notif_more_text),
                    size = 14.sp, weight = FontWeight.Normal, color = LocalAccent.current,
                )
            }
        }
        if (onAction != null && entry.actions.isNotEmpty()) {
            Row(
                Modifier.padding(start = 12.dp + 44.dp + 14.dp, end = 12.dp, bottom = 6.dp).testTag("notification:actions:${entry.key}"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                entry.actions.forEachIndexed { slot, action ->
                    Box(
                        Modifier
                            .testTag("notification:action:$slot:${entry.key}")
                            .metroPress(onClick = { onAction(entry, action) })
                            .litFill(false, LocalStyle.current.cardShape)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { MetroText(action.title, size = 14.sp, weight = FontWeight.Normal, maxLines = 1) }
                }
            }
        }
        if (entry.reply != null && onReply != null) {
            Box(Modifier.padding(start = 12.dp + 44.dp + 14.dp, end = 12.dp, bottom = 6.dp)) { ReplyBox(entry, onReply) }
        }
        AnimatedVisibility(
            more,
            enter = expandVertically(metroTween(durationMillis = 280, easing = Motion.Decelerate)) + fadeIn(metroTween(200)),
            exit = shrinkVertically(metroTween(durationMillis = 200, easing = Motion.Accelerate)) + fadeOut(metroTween(120)),
        ) {
            Column(Modifier.padding(start = 12.dp + 44.dp + 14.dp, end = 12.dp, bottom = 6.dp).testTag("notification:more:${entry.key}")) {
                if (onSnooze != null) {
                    MetroText(stringResource(R.string.notif_snooze), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Snooze.Option.entries.forEach { option ->
                            Box(
                                Modifier
                                    .testTag("notification:snooze:${option.name}:${entry.key}")
                                    .metroPress(onClick = { onSnooze(entry, option) })
                                    .litFill(false, LocalStyle.current.cardShape)
                                    .padding(horizontal = 9.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) { MetroText(stringResource(option.label), size = 14.sp, weight = FontWeight.Normal, maxLines = 1) }
                        }
                    }
                }
                if (onMute != null) {
                    MetroText(stringResource(R.string.notif_mute), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Mute.Option.entries.forEach { option ->
                            Box(
                                Modifier
                                    .testTag("notification:mute:${option.name}:${entry.key}")
                                    .metroPress(onClick = { onMute(entry, option) })
                                    .litFill(false, LocalStyle.current.cardShape)
                                    .padding(horizontal = 9.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) { MetroText(stringResource(option.label), size = 14.sp, weight = FontWeight.Normal, maxLines = 1) }
                        }
                    }
                }
                val context = LocalContext.current
                MoreChips(entry, ac.options, app?.label ?: appName(context, entry.packageName), {
                    ac.notifications.filter { it.packageName == entry.packageName }.forEach(ac.dismiss)
                }, ac.leave)
                if (onAppSettings != null) {
                    Box(Modifier.testTag("notification:appsettings:${entry.key}").metroPress(onClick = { onAppSettings(entry) }).padding(vertical = 10.dp)) {
                        MetroText(stringResource(R.string.notif_app_settings), size = 16.sp, weight = FontWeight.Normal, color = LocalAccent.current)
                    }
                }
            }
        }
    }
}

/** What was dismissed lately: a line that opens out into the list, each of which opens what it was; a link clears them. */
@Composable
private fun HistoryBlock(
    history: List<NotificationEntry>,
    appsByPackage: Map<String, AppItem>,
    onOpen: (NotificationEntry) -> Unit,
    onClear: (() -> Unit)?,
) {
    val colors = LocalMetroColors.current
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var only by remember { mutableStateOf<String?>(null) }
    Column(Modifier.padding(top = 10.dp).testTag("ac:history")) {
        Row(
            Modifier.fillMaxWidth().testTag("ac:history:toggle").metroPress(onClick = { open = !open }).padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MetroText(stringResource(R.string.notif_history, history.size), size = 18.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.weight(1f))
            ExpandChevron(open) { open = !open }
        }
        AnimatedVisibility(
            open,
            enter = expandVertically(metroTween(durationMillis = 300, easing = Motion.Decelerate)) + fadeIn(metroTween(220)),
            exit = shrinkVertically(metroTween(durationMillis = 200, easing = Motion.Accelerate)) + fadeOut(metroTween(140)),
        ) {
            Column {
                // Many entries are hard to scan: a search box, and one chip for each app that is in the list.
                val labelOf = { pkg: String -> appsByPackage[pkg]?.label ?: pkg }
                if (history.size > 4) {
                    MetroTextField(
                        query, { query = it }, stringResource(R.string.notif_history_search),
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).testTag("ac:history:search"),
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        history.map { it.packageName }.distinct().forEach { pkg ->
                            Box(Modifier.testTag("ac:history:app:$pkg").metroPress(onClick = { only = if (only == pkg) null else pkg }).padding(vertical = 8.dp)) {
                                MetroText(labelOf(pkg), size = 15.sp, weight = FontWeight.Normal, color = if (only == pkg) LocalAccent.current else colors.subtle, maxLines = 1)
                            }
                        }
                    }
                }
                val shown = HistoryFilter.apply(history, query, only, labelOf)
                if (shown.isEmpty()) {
                    MetroText(stringResource(R.string.notif_history_none), size = 15.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp).testTag("ac:history:none"))
                }
                var lastDay = ""
                shown.forEachIndexed { index, entry ->
                    val day = DateUtils.getRelativeTimeSpanString(entry.postTime, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString()
                    if (day != lastDay) {
                        lastDay = day
                        MetroText(day, size = 13.sp, weight = FontWeight.SemiBold, color = colors.subtle, modifier = Modifier.padding(start = 12.dp, top = 8.dp))
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .featherIn(index, entry.key)
                            .testTag("ac:history:${entry.key}")
                            .metroPress(onClick = { onOpen(entry) })
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        appsByPackage[entry.appKey]?.let { AppSquare(it, 32.dp) } ?: Box(Modifier.size(32.dp).squareClip().background(colors.surface))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            MetroText(listOf(entry.title, entry.text).filter { it.isNotBlank() }.joinToString(": "), size = 15.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
                            MetroText(
                                DateUtils.getRelativeTimeSpanString(entry.postTime, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString(),
                                size = 12.sp, weight = FontWeight.Normal, color = colors.subtle,
                            )
                        }
                    }
                }
                if (onClear != null) {
                    Box(Modifier.padding(start = 12.dp).testTag("ac:history:clear").metroPress(onClick = onClear).padding(horizontal = 12.dp, vertical = 10.dp)) {
                        MetroText(stringResource(R.string.notif_history_clear), size = 16.sp, weight = FontWeight.Normal, color = LocalAccent.current)
                    }
                }
            }
        }
    }
}

/** The "reply" link of a notification that can be answered; it opens a line to type in and a button to send. */
@Composable
private fun ReplyBox(entry: NotificationEntry, onReply: (NotificationEntry, String) -> Boolean) {
    val colors = LocalMetroColors.current
    var typing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    fun send() {
        if (text.isBlank()) return
        if (onReply(entry, text)) {
            typing = false
            text = ""
            failed = false
        } else {
            failed = true
        }
    }
    if (LocalWideReply.current) {
        Column(Modifier.padding(top = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetroTextField(
                    text, { text = it; failed = false }, stringResource(R.string.notif_reply_hint),
                    Modifier.weight(1f).testTag("notification:replyfield:${entry.key}"), onSearch = ::send,
                )
                MetroButton(stringResource(R.string.notif_send), Modifier.testTag("notification:send:${entry.key}")) { send() }
            }
            if (failed) {
                MetroText(stringResource(R.string.notif_reply_failed), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.testTag("notification:replyfailed:${entry.key}"))
            }
        }
        return
    }
    if (!typing) {
        Box(
            Modifier.metroPress(onClick = { typing = true }).padding(vertical = 8.dp).testTag("notification:reply:${entry.key}"),
        ) {
            MetroText(stringResource(R.string.notif_reply), size = 16.sp, weight = FontWeight.Normal, color = LocalAccent.current)
        }
    }
    AnimatedVisibility(
        typing,
        enter = expandVertically(metroTween(durationMillis = 260, easing = Motion.Decelerate)) + fadeIn(metroTween(200)),
        exit = shrinkVertically(metroTween(durationMillis = 180)) + fadeOut(metroTween(120)),
    ) {
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroTextField(
                text, { text = it; failed = false }, stringResource(R.string.notif_reply_hint),
                Modifier.testTag("notification:replyfield:${entry.key}"), onSearch = ::send,
            )
            if (failed) {
                MetroText(stringResource(R.string.notif_reply_failed), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.testTag("notification:replyfailed:${entry.key}"))
            }
            MetroButton(stringResource(R.string.notif_send), Modifier.testTag("notification:send:${entry.key}")) { send() }
        }
    }
}

/** Swipe to the right and the row slides off, and [onDismissed] is called. A short swipe springs back. */
@Composable
private fun Modifier.swipeToDismiss(onDismissed: () -> Unit, onLeft: (() -> Unit)? = null): Modifier {
    val currentLeft by rememberUpdatedState(onLeft)
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableFloatStateOf(1f) }
    val currentDismissed by rememberUpdatedState(onDismissed)
    val dismissLabel = stringResource(R.string.a11y_dismiss)
    val clearing = LocalClearing.current
    val reduced = com.metrowin.launcher.ui.theme.LocalReduceMotion.current
    var top by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clearing) {
        if (!clearing || reduced) return@LaunchedEffect
        kotlinx.coroutines.delay((top / CLEAR_PX_PER_MS).toLong().coerceIn(0L, CLEAR_STAGGER_MAX_MS))
        offset.animateTo(width, metroTween(durationMillis = 180, easing = com.metrowin.launcher.ui.anim.Motion.ExpoIn))
    }
    return this
        .onGloballyPositioned { top = it.positionInWindow().y }
        // The swipe is not the only way: TalkBack and the switch controls offer it among the actions of the row.
        .semantics { dismiss(label = dismissLabel) { currentDismissed(); true } }
        .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
        .draggable(
            orientation = Orientation.Horizontal,
            state = rememberDraggableState { delta ->
                scope.launch { offset.snapTo((offset.value + delta).coerceAtLeast(if (currentLeft != null) -width * 0.6f else -width * 0.15f)) }
            },
            onDragStopped = { velocity ->
                if (offset.value > width * SWIPE_FRACTION || velocity > SWIPE_VELOCITY) {
                    // Dismissed even when a new touch cuts the slide short: a row left half way, neither gone nor back, cannot be swiped again.
                    try {
                        offset.animateTo(width, metroTween(durationMillis = 180))
                    } finally {
                        currentDismissed()
                    }
                } else {
                    val left = currentLeft?.takeIf { offset.value < -width * SWIPE_FRACTION || velocity < -SWIPE_VELOCITY }
                    offset.animateTo(0f, metroTween(durationMillis = 200, easing = Motion.ExpoOut))
                    left?.invoke()
                }
            },
        )
        // After the drag, which must follow the finger in the window's coordinates and not in those of a row that moves.
        .graphicsLayer {
            translationX = offset.value
        }
}

/** A text longer than this gets the link that reads it in full. */
private const val LONG_TEXT = 90

private const val SWIPE_FRACTION = 0.35f
private const val SWIPE_VELOCITY = 1_500f
private const val CLEAR_PX_PER_MS = 8f
private const val CLEAR_STAGGER_MAX_MS = 220L
private const val CLEAR_ALL_MS = 420L

/** True while "clear all" sends the rows away. */
private val LocalClearing = androidx.compose.runtime.staticCompositionLocalOf { false }

/** One chip for each quick profile that was saved; the one on now is lit, a touch on another puts its settings on. */
@Composable
private fun ProfileChips(state: ProfileState, onPick: (QuickProfile) -> Unit) {
    val colors = LocalMetroColors.current
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("ac:profiles"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        QuickProfile.entries.filter { it in state.saved }.forEach { profile ->
            val on = profile == state.active
            Box(
                Modifier
                    .weight(1f)
                    .testTag("ac:profile:${profile.id}")
                    .litFill(on)
                    .metroPress(onClick = { onPick(profile) })
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                MetroText(stringResource(profile.label), size = 16.sp, weight = FontWeight.Normal, color = if (on) onAccent() else colors.foreground, maxLines = 1)
            }
        }
    }
}
