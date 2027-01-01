package com.metrowin.launcher.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.mini.DateTimeDialog
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

private fun unitName(freq: String) = when (freq) {
    "DAILY" -> R.string.cal_unit_days
    "WEEKLY" -> R.string.cal_unit_weeks
    "MONTHLY" -> R.string.cal_unit_months
    else -> R.string.cal_unit_years
}

/** "every 2 weeks on Mon, Wed, 5 times": the rule of a repeating event in words, or null when the rule says more than the form can say. */
@Composable
fun repeatSummary(rule: String): String? {
    val spec = Rrule.parse(rule) ?: return null
    val base = if (spec.interval == 1) stringResource(when (spec.freq) { "DAILY" -> R.string.cal_repeat_daily; "WEEKLY" -> R.string.cal_repeat_weekly; "MONTHLY" -> R.string.cal_repeat_monthly; else -> R.string.cal_repeat_yearly })
    else stringResource(when (spec.freq) { "DAILY" -> R.string.cal_rr_every_days; "WEEKLY" -> R.string.cal_rr_every_weeks; "MONTHLY" -> R.string.cal_rr_every_months; else -> R.string.cal_rr_every_years }, spec.interval)
    val days = if (spec.days.isEmpty()) "" else " " + stringResource(R.string.cal_rr_on, spec.days.sortedBy { it.value }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) })
    val end = when {
        spec.count > 0 -> ", " + stringResource(R.string.cal_rr_times, spec.count)
        spec.until != null -> ", " + stringResource(R.string.cal_rr_until, spec.until.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
        else -> ""
    }
    return base + days + end
}

/** The form of a repeat of its own: every N days, weeks, months or years, on which days of the week, and when it stops. */
@Composable
fun RepeatDialog(zone: ZoneId, onChoose: (RepeatSpec) -> Unit, onClose: () -> Unit) {
    var number by remember { mutableStateOf("1") }
    var freq by remember { mutableStateOf("WEEKLY") }
    var days by remember { mutableStateOf(emptySet<DayOfWeek>()) }
    var end by remember { mutableIntStateOf(0) }
    var times by remember { mutableStateOf("10") }
    var until by remember { mutableStateOf(LocalDate.now().plusMonths(1)) }
    var picking by remember { mutableStateOf(false) }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.cal_repeat_custom)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroTextField(number, { number = it.filter(Char::isDigit).take(2) }, stringResource(R.string.cal_rr_every), Modifier.testTag("cal:rr:number"), keyboardType = KeyboardType.Number)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Rrule.FREQS) { f -> PageChip(stringResource(unitName(f)), freq == f, "cal:rr:freq:$f") { freq = f } }
            }
            if (freq == "WEEKLY") LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(DayOfWeek.entries) { d -> PageChip(d.getDisplayName(TextStyle.SHORT, Locale.getDefault()), d in days, "cal:rr:day:${d.value}") { days = if (d in days) days - d else days + d } }
            }
            PageNote(stringResource(R.string.cal_rr_end))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PageChip(stringResource(R.string.cal_rr_never), end == 0, "cal:rr:end:never") { end = 0 }
                PageChip(stringResource(R.string.cal_rr_after), end == 1, "cal:rr:end:count") { end = 1 }
                PageChip(stringResource(R.string.cal_rr_on_date), end == 2, "cal:rr:end:date") { end = 2 }
            }
            if (end == 1) MetroTextField(times, { times = it.filter(Char::isDigit).take(3) }, stringResource(R.string.cal_rr_times_hint), Modifier.testTag("cal:rr:times"), keyboardType = KeyboardType.Number)
            if (end == 2) PageChip(until.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), true, "cal:rr:until") { picking = true }
            MetroButton(stringResource(R.string.todo_save), Modifier.fillMaxWidth().testTag("cal:rr:ok")) {
                onChoose(RepeatSpec(freq, number.toIntOrNull()?.coerceAtLeast(1) ?: 1, if (freq == "WEEKLY") days else emptySet(), if (end == 1) times.toIntOrNull() ?: 0 else 0, until.takeIf { end == 2 }))
            }
        }
    }
    if (picking) DateTimeDialog(until.atStartOfDay(zone).toInstant().toEpochMilli(), dateOnly = true, onChoose = { until = Instant.ofEpochMilli(it).atZone(zone).toLocalDate(); picking = false }, onCancel = { picking = false })
}

/** The other calendars that accept events: touching one moves the event there. The guests are not told by the launcher. */
@Composable
fun MoveDialog(targets: List<CalendarInfo>, onPick: (Long) -> Unit, onClose: () -> Unit) {
    DialogFrame(onCancel = onClose, title = stringResource(R.string.cal_move)) {
        PageNote(stringResource(R.string.cal_move_note))
        if (targets.isEmpty()) PageNote(stringResource(R.string.cal_move_none), Modifier.padding(top = 6.dp))
        Column(Modifier.height(260.dp).padding(top = 8.dp)) {
            LazyColumn { items(targets) { c -> PageChip(c.name.ifBlank { c.account }, false, "cal:move:${c.id}", Modifier.padding(bottom = 4.dp).fillMaxWidth()) { onPick(c.id) } } }
        }
    }
}

/** The events that the one being saved overlaps: save it anyway, or go back to change it. */
@Composable
fun ConflictDialog(titles: List<String>, onSave: () -> Unit, onClose: () -> Unit) {
    DialogFrame(onCancel = onClose, title = stringResource(R.string.cal_conflict)) {
        PageNote(stringResource(R.string.cal_conflict_note))
        Column(Modifier.padding(vertical = 8.dp)) { titles.take(6).forEach { PageNote("• " + it.ifBlank { stringResource(R.string.cal_untitled) }) }; if (titles.size > 6) PageNote("+${titles.size - 6}") }
        MetroButton(stringResource(R.string.cal_conflict_save), Modifier.fillMaxWidth().testTag("cal:conflict:save")) { onSave() }
    }
}

/** Which countries' public holidays are shown (the switch for them is in the options). */
@Composable
fun HolidaysDialog(options: CalendarOptions, onClose: () -> Unit) {
    DialogFrame(onCancel = onClose, title = stringResource(R.string.cal_holidays_countries)) {
        PageNote(stringResource(R.string.cal_holidays_note))
        Column(Modifier.padding(top = 8.dp)) {
            Holidays.COUNTRIES.forEach { code ->
                MetroToggle(Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.getDefault()), code in options.holidayCountries, { options.toggleCountry(code) }, Modifier.testTag("cal:hol:$code"))
            }
        }
        if (!options[Option.PublicHolidays]) PageNote(stringResource(R.string.cal_holidays_off), Modifier.padding(top = 8.dp))
    }
}

/** The phone numbers and addresses found in the text of an event, as buttons that open the Phone and the Mail. */
@Composable
fun LinkButtons(links: List<FoundLink>, onPhone: (String) -> Unit, onMail: (String) -> Unit) {
    if (links.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        links.forEach { l ->
            val phone = l.kind == FoundLink.Kind.Phone
            MetroButton((if (phone) stringResource(R.string.cal_call_n, l.value) else stringResource(R.string.cal_mail_to, l.value)), Modifier.fillMaxWidth().testTag("cal:link:${l.value}")) { if (phone) onPhone(l.value) else onMail(l.value) }
        }
    }
}

/** The work hours and the length of the free time that is looked for. */
@Composable
fun WorkDialog(options: CalendarOptions, onClose: () -> Unit) {
    DialogFrame(onCancel = onClose, title = stringResource(R.string.cal_work_hours)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(R.string.cal_work_from))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(6, 7, 8, 9, 10, 12)) { h -> PageChip("$h:00", options.workFrom == h * 60, "cal:work:from:$h") { options.chooseWork(h * 60, options.workTo, options.slotMinutes) } }
            }
            PageNote(stringResource(R.string.cal_work_to))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(16, 17, 18, 19, 20, 22)) { h -> PageChip("$h:00", options.workTo == h * 60, "cal:work:to:$h") { options.chooseWork(options.workFrom, h * 60, options.slotMinutes) } }
            }
            PageNote(stringResource(R.string.cal_free_length))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf(15, 30, 45, 60, 90, 120)) { m -> PageChip(stringResource(R.string.cal_minutes_n, m), options.slotMinutes == m, "cal:work:len:$m") { options.chooseWork(options.workFrom, options.workTo, m) } }
            }
        }
    }
}
