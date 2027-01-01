package com.metrowin.launcher.ui.apps

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ClockFormat
import com.metrowin.launcher.data.LockText
import com.metrowin.launcher.data.NearPlace
import com.metrowin.launcher.data.TodayAction
import com.metrowin.launcher.data.TodayInfo
import com.metrowin.launcher.data.TodayPart
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.anim.screenTurnstile
import com.metrowin.launcher.ui.components.GlyphIcon
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.litFill
import com.metrowin.launcher.ui.theme.panel
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * The card above the search box: the day, the weather, the next event of the calendar, the reminders that come and the next
 * alarm, then four places to look for around the user. Every line opens what it talks about ([onAction]); a line that has
 * nothing to tell (no event, no alarm) is not there. It is drawn from what the launcher already holds, so showing it costs nothing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TodayCard(
    info: TodayInfo,
    index: Int,
    listState: LazyListState,
    openedAt: Long,
    exiting: Boolean,
    onAction: (TodayAction) -> Unit,
) {
    val colors = LocalMetroColors.current
    val reduced = LocalReduceMotion.current
    val away = rememberRowAway(index, listState, openedAt, exiting)
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val zone = ZoneId.systemDefault()
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val today = Instant.ofEpochMilli(info.nowMillis).atZone(zone).toLocalDate()
    val date = remember(today, locale) { ClockFormat.date(today, locale) }
    val shape = LocalStyle.current.innerShape
    // Closed, the card is its first two lines; it stays as it was left.
    val prefs = remember { context.getSharedPreferences("today_card", android.content.Context.MODE_PRIVATE) }
    var closed by remember { mutableStateOf(prefs.getBoolean("closed", false)) }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag("today")
            .screenTurnstile(reduced) { away.value }
            .panel(shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // The caption keeps the room of its word; the weather has what is left, and says less of itself when that is not much.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            val toggle = stringResource(if (closed) R.string.today_open else R.string.today_close)
            MetroText(
                stringResource(R.string.today_title) + if (closed) "  ▸" else "  ▾", size = 12.sp, weight = FontWeight.Normal, color = LocalAccent.current, maxLines = 1,
                modifier = Modifier.testTag("today:toggle").semantics { contentDescription = toggle }
                    .metroPress(enabled = !exiting, onClick = { closed = !closed; prefs.edit().putBoolean("closed", closed).apply() })
                    .padding(end = 10.dp, top = 6.dp, bottom = 6.dp),
            )
            info.weather?.let { weather ->
                Row(
                    Modifier.weight(1f, fill = false).testTag("today:weather")
                        .metroPress(enabled = !exiting, onClick = { onAction(TodayAction.Weather) }, onLongClick = { onAction(TodayAction.Hide(TodayPart.Weather)) })
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlyphIcon(Glyph.Weather, 22.dp)
                    MetroText(
                        "${weather.temperature}° · " + stringResource(weather.condition.label), size = 15.sp, weight = FontWeight.Normal, maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        }
        if (info.showDate) {
            MetroText(
                date, size = 26.sp, maxLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("today:date")
                    .metroPress(enabled = !exiting, onClick = { onAction(TodayAction.Calendar) }, onLongClick = { onAction(TodayAction.Hide(TodayPart.Date)) }),
            )
        }

        if (closed) return@Column
        info.event?.let { event ->
            TodayLine(Glyph.Calendar, LockText.event(event, info.nowMillis, zone, is24, locale), "today:event", exiting) { onAction(TodayAction.Calendar) }
        }
        info.reminders.forEach { reminder ->
            val at = LockText.alarm(reminder.at, info.nowMillis, zone, is24, locale)
            TodayLine(Glyph.Bell, "$at · ${reminder.text}", "today:reminder:${reminder.id}", exiting) { onAction(TodayAction.Reminders) }
        }
        if (info.missed > 0) {
            TodayLine(
                Glyph.Bell, pluralStringResource(R.plurals.today_missed, info.missed, info.missed), "today:missed", exiting,
                accent = true,
            ) { onAction(TodayAction.Reminders) }
        }
        info.note?.let { note ->
            TodayLine(Glyph.Notes, note.title.ifBlank { stringResource(R.string.today_note_untitled) }, "today:note", exiting) { onAction(TodayAction.Note(note.id)) }
        }
        info.alarmMillis?.let { alarm ->
            TodayLine(
                Glyph.Alarm, stringResource(R.string.today_alarm, LockText.alarm(alarm, info.nowMillis, zone, is24, locale)), "today:alarm", exiting,
                onLongClick = { onAction(TodayAction.Hide(TodayPart.Alarm)) },
            ) { onAction(TodayAction.Clock) }
        }

        info.tip.takeIf { it >= 0 }?.let { tip ->
            val tips = androidx.compose.ui.res.stringArrayResource(R.array.tips)
            Row(Modifier.fillMaxWidth().testTag("today:tip"), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlyphIcon(Glyph.Star, 22.dp, color = LocalAccent.current)
                MetroText(stringResource(R.string.today_tip, tips[tip.coerceIn(tips.indices)]), size = 15.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 4, modifier = Modifier.weight(1f))
                val off = stringResource(R.string.today_tip_off)
                MetroText(
                    "✕", size = 18.sp, weight = FontWeight.Normal, color = colors.subtle,
                    modifier = Modifier.testTag("today:tip:off").semantics { contentDescription = off }
                        .metroPress(enabled = !exiting, onClick = { onAction(TodayAction.Hide(TodayPart.Tip)) }).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        if (info.showNear) MetroText(
            stringResource(R.string.today_near), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle,
            modifier = Modifier.testTag("today:near:title").metroPress(enabled = !exiting, onClick = {}, onLongClick = { onAction(TodayAction.Hide(TodayPart.Near)) }),
        )
        if (info.showNear) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NearPlace.entries.forEach { place ->
                val label = stringResource(place.label)
                Box(
                    Modifier
                        .testTag("today:near:${place.name}")
                        .metroPress(enabled = !exiting, onClick = { onAction(TodayAction.Near(label)) }, onLongClick = { onAction(TodayAction.Hide(TodayPart.Near)) })
                        .litFill(false)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MetroText(label, size = 16.sp, weight = FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

/** One line of the card: a small glyph, what it says, and what a touch on it opens. */
@Composable
private fun TodayLine(glyph: Glyph, text: String, tag: String, exiting: Boolean, accent: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val colors = LocalMetroColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(tag)
            .metroPress(enabled = !exiting, onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlyphIcon(glyph, 22.dp, color = if (accent) LocalAccent.current else colors.subtle)
        MetroText(text, size = 17.sp, weight = FontWeight.Normal, maxLines = 3, modifier = Modifier.weight(1f))
    }
}
