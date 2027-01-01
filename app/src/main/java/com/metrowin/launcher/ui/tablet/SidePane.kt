package com.metrowin.launcher.ui.tablet

import com.metrowin.launcher.ui.components.LocalBottomTaken
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.LiveEvent
import com.metrowin.launcher.data.SideKind
import com.metrowin.launcher.data.TodayAction
import com.metrowin.launcher.data.TodayInfo
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.notifications.NotificationEntry
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppSquare
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.topBarsPadding
import com.metrowin.launcher.ui.start.ClockHeader
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import java.text.DateFormat
import java.util.Date

/** The bar between the panels: dragged to widen one of them, touched to put them the other way round. */
@Composable
fun PanelDivider(onDrag: (deltaPx: Float) -> Unit, onDragEnd: () -> Unit, onSwap: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.tablet_divider)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onDragEnd)
    Box(
        modifier
            .width(24.dp)
            .fillMaxHeight()
            .testTag("panel:divider")
            .pointerHoverIcon(PointerIcon(android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW))
            .semantics { contentDescription = description }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { end() }) { change, delta ->
                    change.consume()
                    drag(delta)
                }
            }
            .metroPress(onClick = onSwap),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(4.dp, 56.dp).background(LocalMetroColors.current.subtle))
    }
}

/** The choice of what the second panel shows, under it: the app list keeps its own room at the top. */
@Composable
fun SidePane(kind: SideKind, onKind: (SideKind) -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().consumeWindowInsets(WindowInsets.navigationBars)) {
            CompositionLocalProvider(LocalBottomTaken provides true) { content() }
        }
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SideKind.entries.forEach { entry ->
                val label = stringResource(
                    when (entry) {
                        SideKind.Apps -> R.string.tablet_side_apps
                        SideKind.Today -> R.string.tablet_side_today
                        SideKind.Notifications -> R.string.tablet_side_notifications
                    },
                )
                MetroText(
                    label, size = 18.sp, color = if (entry == kind) LocalAccent.current else LocalMetroColors.current.subtle, maxLines = 1,
                    modifier = Modifier.testTag("side:${entry.name}").metroPress(onClick = { onKind(entry) }).padding(vertical = 12.dp),
                )
            }
        }
    }
}

/** "Today", always in view: the clock, the next events, the weather and the reminders. */
@Composable
fun TodayPane(info: TodayInfo, events: List<LiveEvent>, hours: com.metrowin.launcher.data.ClockHours, onAction: (TodayAction) -> Unit) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val time = android.text.format.DateFormat.getTimeFormat(context)
    val day = DateFormat.getDateInstance(DateFormat.MEDIUM)
    LazyColumn(Modifier.fillMaxSize().topBarsPadding().testTag("side:todaypane")) {
        item {
            ClockHeader(
                hours = hours, showAlarm = true, showWeek = true,
                onTimeClick = { onAction(TodayAction.Clock) }, onDateClick = { onAction(TodayAction.Calendar) },
            )
        }
        info.weather?.let { weather ->
            item {
                SideRow(
                    "${weather.temperature}° · " + stringResource(weather.condition.label), "",
                    { onAction(TodayAction.Weather) },
                )
            }
        }
        item { SideTitle(stringResource(R.string.tablet_today_agenda)) }
        if (events.isEmpty()) item { MetroText(stringResource(R.string.tablet_big_no_events), Modifier.padding(horizontal = 16.dp), size = 15.sp, color = colors.subtle) }
        items(events.take(5)) { event ->
            val at = Date(event.startMillis)
            SideRow(event.title, day.format(at) + if (event.allDay) "" else " · " + time.format(at)) { onAction(TodayAction.Calendar) }
        }
        item { SideTitle(stringResource(R.string.tablet_today_reminders)) { onAction(TodayAction.Reminders) } }
        items(info.reminders) { reminder ->
            val at = Date(reminder.at)
            SideRow(reminder.text, day.format(at) + " · " + time.format(at)) { onAction(TodayAction.Reminders) }
        }
    }
}

/** The notifications, newest first; a touch opens one. */
@Composable
fun NotificationsPane(entries: List<NotificationEntry>, access: Boolean, onOpen: (NotificationEntry) -> Unit, onAccess: () -> Unit) {
    val shown = entries.filterNot { it.summary }.sortedByDescending { it.postTime }
    if (shown.isEmpty()) {
        Column(Modifier.topBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroText(stringResource(R.string.tablet_side_none), size = 16.sp, color = LocalMetroColors.current.subtle)
            if (!access) MetroButton(stringResource(R.string.tablet_side_access), onClick = onAccess)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().topBarsPadding().testTag("side:notifications")) {
        items(shown, key = { it.key }) { entry -> SideRow(entry.title.ifBlank { entry.packageName }, entry.text) { onOpen(entry) } }
    }
}

/** While a tile is being edited: what can be put on Start, a touch pins it on the screen in view. */
@Composable
fun LibraryPane(apps: List<AppItem>, onPin: (AppItem) -> Unit, onWidget: () -> Unit, onSupertile: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().topBarsPadding().navigationBarsPadding().testTag("side:library")) {
        item { SideTitle(stringResource(R.string.tablet_library)) }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroButton(stringResource(R.string.tablet_library_widget), Modifier.testTag("library:widget"), onClick = onWidget)
                MetroButton(stringResource(R.string.tablet_library_supertile), Modifier.testTag("library:supertile"), onClick = onSupertile)
            }
        }
        items(apps, key = { it.id }) { app ->
            Row(
                Modifier.fillMaxWidth().testTag("library:${app.id}").metroPress(onClick = { onPin(app) }).padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppSquare(app, 40.dp)
                MetroText(app.label, size = 18.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SideTitle(text: String, onClick: (() -> Unit)? = null) = MetroText(
    text, size = 20.sp, color = LocalAccent.current,
    modifier = (if (onClick != null) Modifier.metroPress(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 10.dp),
)

@Composable
private fun SideRow(title: String, detail: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().metroPress(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp)) {
        MetroText(title, size = 18.sp, weight = FontWeight.Normal, maxLines = 2)
        if (detail.isNotBlank()) MetroText(detail, size = 14.sp, color = LocalMetroColors.current.subtle, maxLines = 3)
    }
}
