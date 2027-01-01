package com.metrowin.launcher.todo

import com.metrowin.launcher.ui.components.MarkIcon
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.isWide
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.metrowin.launcher.ui.kids.CheckSquare
import com.metrowin.launcher.ui.theme.LocalStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.mini.DateTimeDialog
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.start.whenText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.data.Reminders
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** The steps of an item as text ("1" or "0" for done, then the words), to be kept while the screen is recreated. */
private val SubsSaver = Saver<List<Sub>, List<String>>(
    save = { subs -> subs.map { (if (it.done) "1" else "0") + it.text } },
    restore = { saved -> saved.map { Sub(it.drop(1), it.startsWith("1")) } },
)

private val FilesSaver = androidx.compose.runtime.saveable.listSaver<List<String>, String>(save = { it }, restore = { it })

/** The fields of one item. It draws its parts one under the other and leaves the frame (a page or a dialog) to its caller. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditForm(item: TodoItem, names: List<String>, now: Long, onSave: (TodoItem) -> Unit, onDelete: () -> Unit, onPromote: (String) -> Unit = {}) {
    var text by rememberSaveable(item.id) { mutableStateOf(item.text) }
    var due by rememberSaveable(item.id) { mutableStateOf(item.due) }
    var star by rememberSaveable(item.id) { mutableStateOf(item.starred) }
    var listName by rememberSaveable(item.id) { mutableStateOf(item.list) }
    var note by rememberSaveable(item.id) { mutableStateOf(item.note) }
    var repeat by rememberSaveable(item.id) { mutableStateOf(item.repeat) }
    var subs by rememberSaveable(item.id, stateSaver = SubsSaver) { mutableStateOf(item.subs) }
    var newSub by rememberSaveable(item.id) { mutableStateOf("") }
    var priority by rememberSaveable(item.id) { mutableStateOf(item.priority) }
    var every by rememberSaveable(item.id) { mutableStateOf(item.every) }
    var days by rememberSaveable(item.id) { mutableStateOf(item.days) }
    var fromDone by rememberSaveable(item.id) { mutableStateOf(item.fromDone) }
    var early by rememberSaveable(item.id) { mutableStateOf(item.earlyMin) }
    var allDay by rememberSaveable(item.id) { mutableStateOf(item.allDay) }
    var files by rememberSaveable(item.id, stateSaver = FilesSaver) { mutableStateOf(item.files) }
    val addLabel = stringResource(R.string.todo_cd_add)
    var picking by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    MetroTextField(text, { text = it.take(Todos.MAX_TEXT) }, stringResource(R.string.todo_hint), Modifier.testTag("todo:edit:text"), singleLine = false)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        TodoChip(if (due == 0L) stringResource(R.string.todo_no_date) else whenText(due, now), due != 0L, "todo:edit:due") { picking = true }
        if (due != 0L) TodoChip("✕", false, "todo:edit:nodue", description = stringResource(R.string.todo_cd_clear_date)) { due = 0L; repeat = Repeat.None; allDay = false; early = 0 }
        if (due != 0L) TodoChip(stringResource(R.string.todo_all_day), allDay, "todo:edit:allday") {
            allDay = !allDay
            due = if (allDay) Todos.startOfDay(due) else Todos.morningOf(due)
            if (allDay) early = 0
        }
        TodoChip("★", star, "todo:edit:star", description = stringResource(R.string.todo_cd_star)) { star = !star }
    }
    // The times a touch gives, which also move a date that has passed (what "later" is for a reminder that rang).
    val quick = remember { Reminders.QuickTime.entries }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(quick) { which ->
            val at = Reminders.quickTime(which, LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            TodoChip(stringResource(quickName(which)), due == at, "todo:edit:quick:${which.name}") { due = at; allDay = false }
        }
    }
    PageNote(stringResource(R.string.todo_priority))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Priority.entries.forEach { p -> TodoChip(stringResource(priorityName(p)), priority == p, "todo:edit:priority:${p.name}") { priority = p } }
    }
    if (due != 0L) {
        PageNote(stringResource(R.string.todo_repeat))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Repeat.entries.forEach { r -> TodoChip(stringResource(repeatName(r)), repeat == r, "todo:edit:repeat:${r.name}") { repeat = r } }
        }
        if (repeat != Repeat.None) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TodoChip("−", false, "todo:edit:every:less", description = stringResource(R.string.todo_every_less)) { every = (every - 1).coerceAtLeast(1) }
                MetroText(stringResource(R.string.todo_every_n, every), size = 18.sp, weight = FontWeight.Normal)
                TodoChip("+", false, "todo:edit:every:more", description = stringResource(R.string.todo_every_more)) { every = (every + 1).coerceAtMost(Todos.MAX_EVERY) }
            }
            if (repeat == Repeat.Weekly) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayOfWeek.entries.forEach { d ->
                        val bit = 1 shl (d.value - 1)
                        TodoChip(d.getDisplayName(TextStyle.SHORT, Locale.getDefault()), days and bit != 0, "todo:edit:day:${d.value}") { days = days xor bit }
                    }
                    TodoChip(stringResource(R.string.todo_weekdays), days == Todos.WEEKDAYS, "todo:edit:weekdays") { days = if (days == Todos.WEEKDAYS) 0 else Todos.WEEKDAYS }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TodoChip(stringResource(R.string.todo_count_date), !fromDone, "todo:edit:from:date") { fromDone = false }
                TodoChip(stringResource(R.string.todo_count_done), fromDone, "todo:edit:from:done") { fromDone = true }
            }
        }
        if (!allDay) {
            PageNote(stringResource(R.string.todo_early))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                EARLY_CHOICES.forEach { m -> TodoChip(stringResource(earlyName(m)), early == m, "todo:edit:early:$m") { early = m } }
            }
        }
    }
    MetroTextField(listName, { listName = it.take(Todos.MAX_LIST) }, stringResource(R.string.todo_list_hint), Modifier.testTag("todo:edit:list"))
    if (names.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { items(names) { n -> TodoChip(n, listName == n, "todo:edit:pick:$n") { listName = n } } }
    MetroTextField(note, { note = it.take(Todos.MAX_NOTE) }, stringResource(R.string.todo_note_hint), Modifier.testTag("todo:edit:note"), singleLine = false)
    TodoAttachments(files) { files = it }
    subs.forEachIndexed { index, sub ->
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(48.dp).testTag("todo:edit:sub:$index").metroPress(onClick = { subs = subs.toMutableList().also { it[index] = sub.copy(done = !sub.done) } }), contentAlignment = Alignment.Center) {
                    if (LocalStyle.current.isClassic) CheckSquare(sub.done) else MarkIcon(if (sub.done) Mark.Checked else Mark.Box, 22.dp, color = LocalAccent.current)
                }
                Box(Modifier.weight(1f)) { MetroText(sub.text, size = 18.sp, color = if (sub.done) LocalMetroColors.current.subtle else LocalMetroColors.current.foreground) }
                TodoChip("✕", false, "todo:edit:subdel:$index", description = stringResource(R.string.todo_delete)) { subs = subs.toMutableList().also { it.removeAt(index) } }
            }
            Row(Modifier.padding(start = 56.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TodoChip("↑", false, "todo:edit:subup:$index", description = stringResource(R.string.todo_move_up)) { subs = Todos.moveSub(subs, index, -1) }
                TodoChip("↓", false, "todo:edit:subdown:$index", description = stringResource(R.string.todo_move_down)) { subs = Todos.moveSub(subs, index, 1) }
                TodoChip("↗", false, "todo:edit:subpromote:$index", description = stringResource(R.string.todo_sub_promote)) { onPromote(sub.text); subs = subs.toMutableList().also { it.removeAt(index) } }
            }
        }
    }
    if (subs.size < Todos.MAX_SUBS) {
        fun addSub() {
            val t = newSub.trim().take(Todos.MAX_SUB_TEXT)
            if (t.isNotEmpty()) { subs = subs + Sub(t); newSub = "" }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            MetroTextField(newSub, { newSub = it.take(Todos.MAX_SUB_TEXT) }, stringResource(R.string.todo_sub_hint), Modifier.weight(1f).testTag("todo:edit:newsub"), onSearch = ::addSub)
            MetroButton("＋", Modifier.semantics { contentDescription = addLabel }.testTag("todo:edit:addsub")) { addSub() }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetroButton(stringResource(R.string.todo_edit_save), Modifier.weight(1f).testTag("todo:edit:save")) {
            // A step typed and not added yet is added: leaving it out would lose what was written.
            val pending = newSub.trim().take(Todos.MAX_SUB_TEXT).takeIf { it.isNotEmpty() && subs.size < Todos.MAX_SUBS }
            Todos.clean(text)?.let {
                val dated = due != 0L
                onSave(
                    item.copy(
                        text = it, due = due, starred = star, list = Todos.cleanList(listName), note = Todos.cleanNote(note), repeat = if (dated) repeat else Repeat.None,
                        subs = if (pending != null) subs + Sub(pending) else subs, priority = priority, every = if (dated && repeat != Repeat.None) every else 1,
                        days = if (dated && repeat == Repeat.Weekly) days else 0, fromDone = dated && repeat != Repeat.None && fromDone,
                        earlyMin = if (dated && !allDay) early else 0, allDay = dated && allDay, files = files,
                    ),
                )
            }
        }
        MetroButton(stringResource(if (confirm) R.string.todo_delete_confirm else R.string.todo_delete), Modifier.weight(1f).testTag("todo:edit:delete"), role = if (confirm) ButtonRole.Danger else ButtonRole.Normal) {
            if (confirm) onDelete() else confirm = true
        }
    }
    if (picking) DateTimeDialog(
        if (due != 0L) due else now + Todos.DEFAULT_DUE_OFFSET_MS, dateOnly = allDay,
        onChoose = { due = if (allDay) Todos.startOfDay(it) else it; picking = false }, onCancel = { picking = false },
    )
}

private val EARLY_CHOICES = listOf(0, 30, 1440)

private fun earlyName(minutes: Int) = when (minutes) {
    30 -> R.string.todo_early_30
    1440 -> R.string.todo_early_day
    else -> R.string.todo_repeat_none
}

private fun priorityName(p: Priority) = when (p) {
    Priority.High -> R.string.todo_priority_high
    Priority.Normal -> R.string.todo_priority_normal
    Priority.Low -> R.string.todo_priority_low
}

fun quickName(which: Reminders.QuickTime) = when (which) {
    Reminders.QuickTime.InOneHour -> R.string.todo_in_one_hour
    Reminders.QuickTime.ThisEvening -> R.string.todo_this_evening
    Reminders.QuickTime.TomorrowMorning -> R.string.todo_tomorrow
}

private fun repeatName(r: Repeat) = when (r) {
    Repeat.None -> R.string.todo_repeat_none
    Repeat.Daily -> R.string.todo_repeat_daily
    Repeat.Weekly -> R.string.todo_repeat_weekly
    Repeat.Monthly -> R.string.todo_repeat_monthly
    Repeat.Yearly -> R.string.todo_repeat_yearly
}

/** The edit form on a page of its own, over the list. */
@Composable
fun EditPage(item: TodoItem, names: List<String>, now: Long, onSave: (TodoItem) -> Unit, onDelete: () -> Unit, onPromote: (String) -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().background(LocalMetroColors.current.background).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp).testTag("todo:edit:page"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { EditForm(item, names, now, onSave, onDelete, onPromote) }
}

/** The edit form in a dialog (the choice of those who like it better than a page). */
@Composable
fun EditDialog(item: TodoItem, names: List<String>, now: Long, onSave: (TodoItem) -> Unit, onDelete: () -> Unit, onCancel: () -> Unit, onPromote: (String) -> Unit = {}) {
    DialogFrame(onCancel = onCancel) { EditForm(item, names, now, onSave, onDelete, onPromote) }
}

// --- the panels of the menu

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OptionsPanel(o: TodoOptions, onChange: (TodoOptions) -> Unit, onClose: () -> Unit) {
    DialogFrame(onCancel = onClose, title = stringResource(R.string.todo_menu_options)) {
        Column(Modifier.testTag("todo:options"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PageNote(stringResource(R.string.todo_opt_group))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Todos.GroupBy.entries.forEach { g ->
                    TodoChip(stringResource(when (g) { Todos.GroupBy.Section -> R.string.todo_group_section; Todos.GroupBy.Day -> R.string.todo_group_day; Todos.GroupBy.List -> R.string.todo_group_list }), o.group == g, "todo:opt:group:${g.name}") { onChange(o.copy(group = g)) }
                }
            }
            PageNote(stringResource(R.string.todo_opt_view))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TodoOptions.View.entries.forEach { v ->
                    TodoChip(stringResource(when (v) { TodoOptions.View.Rows -> R.string.todo_view_rows; TodoOptions.View.Compact -> R.string.todo_view_compact; TodoOptions.View.Kanban -> R.string.todo_view_kanban }), o.view == v, "todo:opt:view:${v.name}") { onChange(o.copy(view = v)) }
                }
            }
            PageNote(stringResource(R.string.todo_opt_filter))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Todos.Filter.entries.forEach { f ->
                    TodoChip(stringResource(when (f) { Todos.Filter.All -> R.string.todo_filter_all; Todos.Filter.Starred -> R.string.todo_filter_starred; Todos.Filter.Late -> R.string.todo_filter_late; Todos.Filter.Dated -> R.string.todo_filter_dated }), o.filter == f, "todo:opt:filter:${f.name}") { onChange(o.copy(filter = f)) }
                }
            }
            MetroToggle(stringResource(R.string.todo_opt_counts), o.counts, { onChange(o.copy(counts = it)) })
            MetroToggle(stringResource(R.string.todo_opt_list_colors), o.listColors, { onChange(o.copy(listColors = it)) })
            MetroToggle(stringResource(R.string.todo_opt_preview), o.preview, { onChange(o.copy(preview = it)) })
            MetroToggle(stringResource(R.string.todo_opt_burst), o.burst, { onChange(o.copy(burst = it)) })
            MetroToggle(stringResource(R.string.todo_opt_edit_page), o.editPage, { onChange(o.copy(editPage = it)) })
            MetroToggle(stringResource(R.string.todo_opt_dashboard), o.dashboard, { onChange(o.copy(dashboard = it)) })
            MetroToggle(stringResource(R.string.todo_opt_swipe), o.swipe, { onChange(o.copy(swipe = it)) })
            MetroToggle(stringResource(R.string.todo_opt_large), o.large, { onChange(o.copy(large = it)) })
            MetroToggle(stringResource(R.string.todo_opt_contrast), o.contrast, { onChange(o.copy(contrast = it)) })
            MetroToggle(stringResource(R.string.todo_opt_dictation), o.dictation, { onChange(o.copy(dictation = it)) })
            PageNote(stringResource(R.string.todo_opt_dictation_note))
            MetroToggle(stringResource(R.string.todo_opt_allday_default), o.allDayDefault, { onChange(o.copy(allDayDefault = it)) })
            PageNote(stringResource(R.string.todo_opt_allday_hour))
            HourChips(o.allDayHour, listOf(-1, 7, 8, 9), "todo:opt:allday") { onChange(o.copy(allDayHour = it)) }
            PageNote(stringResource(R.string.todo_opt_purge))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 7, 30, 90).forEach { d ->
                    TodoChip(if (d == 0) stringResource(R.string.todo_repeat_none) else stringResource(R.string.todo_days_n, d), o.purgeDays == d, "todo:opt:purge:$d") { onChange(o.copy(purgeDays = d)) }
                }
            }
            PageNote(stringResource(R.string.todo_opt_snooze))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Snooze.entries.forEach { z ->
                    TodoChip(stringResource(when (z) { Snooze.Ten -> R.string.todo_snooze_ten; Snooze.Hour -> R.string.todo_snooze_hour; Snooze.Evening -> R.string.todo_this_evening; Snooze.Morning -> R.string.todo_tomorrow }), o.snooze == z, "todo:opt:snooze:${z.name}") { onChange(o.copy(snooze = z)) }
                }
            }
            PageNote(stringResource(R.string.todo_opt_digest))
            HourChips(o.digestHour, listOf(-1, 7, 8, 9), "todo:opt:digest") { onChange(o.copy(digestHour = it)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HourChips(current: Int, hours: List<Int>, tag: String, onPick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        hours.forEach { h -> TodoChip(if (h < 0) stringResource(R.string.todo_repeat_none) else "%d:00".format(h), current == h, "$tag:$h") { onPick(h) } }
    }
}

/** Rename, colour or delete the lists. A list that is deleted gives its items to the main list. */
@Composable
fun ListsPanel(
    names: List<String>, counts: (String) -> Int, colorOf: (String) -> Int, onRename: (String, String) -> Unit, onColor: (String, Int) -> Unit,
    onDelete: (String) -> Unit, onClose: () -> Unit,
) {
    DialogFrame(onCancel = onClose, title = stringResource(R.string.todo_menu_lists)) {
        Column(Modifier.testTag("todo:lists"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (names.isEmpty()) PageNote(stringResource(R.string.todo_lists_none))
            names.forEach { name -> ListEditor(name, counts(name), colorOf(name), onRename, onColor, onDelete) }
        }
    }
}

@Composable
private fun ListEditor(name: String, count: Int, color: Int, onRename: (String, String) -> Unit, onColor: (String, Int) -> Unit, onDelete: (String) -> Unit) {
    var text by remember(name) { mutableStateOf(name) }
    var confirm by remember(name) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MetroTextField(text, { text = it.take(Todos.MAX_LIST) }, name, Modifier.testTag("todo:lists:name:$name"))
        PageNote(stringResource(R.string.todo_lists_count, count))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 1..TodoOptionStore.COLORS) {
                val tint = paletteColor(i)
                val picked = (listTint(name, color) == tint)
                Box(
                    Modifier.size(32.dp).testTag("todo:lists:color:$name:$i").metroPress(onClick = { onColor(name, i) })
                        .drawBehind { drawRect(tint); if (picked) drawRect(androidx.compose.ui.graphics.Color.White, Offset(10.dp.toPx(), 10.dp.toPx()), Size(12.dp.toPx(), 12.dp.toPx())) },
                )
            }
        }
        val context = androidx.compose.ui.platform.LocalContext.current
        MetroButton(stringResource(R.string.pin_to_start), Modifier.fillMaxWidth().testTag("todo:lists:pin:$name")) {
            runCatching { context.startActivity(com.metrowin.launcher.data.StartPin.intent(context, com.metrowin.launcher.data.MiniLink.todoList(name), name)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(R.string.todo_rename), Modifier.weight(1f).testTag("todo:lists:rename:$name")) { if (Todos.cleanList(text).isNotEmpty() && text != name) onRename(name, text) }
            MetroButton(stringResource(if (confirm) R.string.todo_delete_confirm else R.string.todo_delete), Modifier.weight(1f).testTag("todo:lists:delete:$name"), role = if (confirm) ButtonRole.Danger else ButtonRole.Normal) {
                if (confirm) onDelete(name) else confirm = true
            }
        }
    }
}

/** How it went: the numbers, the days in a row, the last 7 or 30 days as bars and what was done in each list. */
@Composable
fun StatsPanel(items: List<TodoItem>, now: Long, onClose: () -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val zone = ZoneId.systemDefault()
    var days by remember { mutableStateOf(7) }
    val s = remember(items, now, days) { Todos.stats(items, now, days) }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.todo_menu_stats)) {
        Column(Modifier.testTag("todo:stats"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(7, 30).forEach { d -> TodoChip(stringResource(R.string.todo_days_n, d), days == d, "todo:stats:days:$d") { days = d } }
            }
            MetroText(stringResource(R.string.todo_stats_open, s.open), size = 20.sp)
            MetroText(stringResource(R.string.todo_stats_late, s.late), size = 20.sp, color = if (s.late > 0) accent else colors.foreground)
            MetroText(stringResource(R.string.todo_stats_done, s.done), size = 20.sp)
            MetroText(stringResource(if (days == 7) R.string.todo_stats_week else R.string.todo_stats_month, s.doneWeek), size = 20.sp)
            MetroText(stringResource(R.string.todo_stats_streak, s.streak), size = 20.sp, modifier = Modifier.testTag("todo:stats:streak"))
            val top = (s.perDay.maxOrNull() ?: 0).coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(110.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(if (days > 7) 2.dp else 6.dp), verticalAlignment = Alignment.Bottom) {
                s.perDay.forEachIndexed { i, n ->
                    val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays((s.perDay.size - 1 - i).toLong())
                    Column(Modifier.weight(1f).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        if (days <= 7) MetroText(n.toString(), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle)
                        Box(Modifier.fillMaxWidth().height((70f * n / top).dp.coerceAtLeast(2.dp)).background(if (n == 0) colors.subtle.copy(alpha = 0.3f) else accent))
                        if (days <= 7) MetroText(day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle)
                    }
                }
            }
            if (s.perList.isNotEmpty()) {
                PageNote(stringResource(R.string.todo_stats_by_list), Modifier.padding(top = 8.dp))
                val most = s.perList.maxOf { it.second }.coerceAtLeast(1)
                s.perList.forEach { (name, n) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetroText(name.ifEmpty { stringResource(R.string.todo_no_list) }, size = 14.sp, weight = FontWeight.Normal, modifier = Modifier.width(96.dp))
                        Box(Modifier.weight(1f)) { Box(Modifier.fillMaxWidth(n.toFloat() / most).height(10.dp).background(accent)) }
                        MetroText(n.toString(), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle)
                    }
                }
            }
        }
    }
}

/** What leaves the app as text, and what comes in: nothing is sent anywhere by the app itself, the file or the share sheet is the user's choice. */
@Composable
fun DataPanel(onShare: () -> Unit, onExport: (TodoFormats.Format) -> Unit, onImport: () -> Unit, onSealedSave: () -> Unit, onSealedOpen: () -> Unit, onClose: () -> Unit) {
    DialogFrame(onCancel = onClose, title = stringResource(R.string.todo_menu_share)) {
        Column(Modifier.testTag("todo:data"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MetroButton(stringResource(R.string.todo_share_text), Modifier.fillMaxWidth().testTag("todo:data:share")) { onShare() }
            MetroButton(stringResource(R.string.todo_export_md), Modifier.fillMaxWidth().testTag("todo:data:md")) { onExport(TodoFormats.Format.Markdown) }
            MetroButton(stringResource(R.string.todo_export_txt), Modifier.fillMaxWidth().testTag("todo:data:txt")) { onExport(TodoFormats.Format.TodoTxt) }
            MetroButton(stringResource(R.string.todo_export_csv), Modifier.fillMaxWidth().testTag("todo:data:csv")) { onExport(TodoFormats.Format.Csv) }
            MetroButton(stringResource(R.string.todo_export_ics), Modifier.fillMaxWidth().testTag("todo:data:ics")) { onExport(TodoFormats.Format.Ics) }
            MetroButton(stringResource(R.string.todo_import), Modifier.fillMaxWidth().testTag("todo:data:import")) { onImport() }
            MetroButton(stringResource(R.string.todo_seal_save), Modifier.fillMaxWidth().testTag("todo:data:seal")) { onSealedSave() }
            MetroButton(stringResource(R.string.todo_seal_open), Modifier.fillMaxWidth().testTag("todo:data:unseal")) { onSealedOpen() }
        }
    }
}

/** One thing at a time, large: the next one open, with "done" and "next", and a timer of 25 minutes of work and 5 of rest whose time is kept for the item. */
@Composable
fun FocusPage(items: List<TodoItem>, onDone: (TodoItem) -> Unit, onClose: () -> Unit, onSpent: (TodoItem, Long) -> Unit = { _, _ -> }) {
    var index by remember { mutableStateOf(0) }
    val colors = LocalMetroColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var working by remember { mutableStateOf(false) }
    var resting by remember { mutableStateOf(false) }
    var startedAt by remember { mutableStateOf(0L) }
    var endAt by remember { mutableStateOf(0L) }
    var tick by remember { mutableStateOf(System.currentTimeMillis()) }
    val current = items.getOrNull(index.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
    val currentItem by androidx.compose.runtime.rememberUpdatedState(current)
    val spent by androidx.compose.runtime.rememberUpdatedState(onSpent)
    /** Stops the timer and keeps the work time already done. */
    fun stop() {
        if (working && !resting) currentItem?.let { spent(it, Pomodoro.spent(startedAt, System.currentTimeMillis())) }
        working = false; resting = false
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { stop() } }
    androidx.compose.runtime.LaunchedEffect(working, resting, endAt) {
        while (working) {
            tick = System.currentTimeMillis()
            if (tick >= endAt) {
                if (!resting) {
                    currentItem?.let { spent(it, Pomodoro.WORK) }
                    com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, context.getString(R.string.todo_pomo_rest))
                    resting = true; startedAt = tick; endAt = tick + Pomodoro.REST * 1000L
                } else {
                    com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, context.getString(R.string.todo_pomo_work))
                    working = false; resting = false
                }
            }
            kotlinx.coroutines.delay(500L)
        }
    }
    Column(
        Modifier.fillMaxSize().background(colors.background).padding(24.dp).testTag("todo:focus"),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (current == null) {
            EmptyArt(done = true)
            MetroText(stringResource(R.string.todo_all_done), size = 26.sp, textAlign = TextAlign.Center)
        } else {
            val item = current
            PageNote(stringResource(R.string.todo_focus_counter, index.coerceIn(0, items.lastIndex) + 1, items.size))
            MetroText(item.text, size = 36.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            if (item.due != 0L) PageNote(whenText(item.due))
            if (item.spent >= 60L) PageNote(stringResource(R.string.todo_spent, (item.spent / 60L).toInt()))
            MetroText(Pomodoro.clock(if (working) Pomodoro.left(endAt, tick) else Pomodoro.WORK), size = 44.sp, modifier = Modifier.testTag("todo:focus:clock"))
            if (working) PageNote(stringResource(if (resting) R.string.todo_pomo_resting else R.string.todo_pomo_working))
            MetroButton(stringResource(if (working) R.string.todo_pomo_stop else R.string.todo_pomo_start), Modifier.fillMaxWidth().testTag("todo:focus:timer")) {
                if (working) stop() else { val t = System.currentTimeMillis(); startedAt = t; endAt = t + Pomodoro.WORK * 1000L; tick = t; resting = false; working = true }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                MetroButton(stringResource(R.string.todo_focus_done), Modifier.weight(1f).testTag("todo:focus:done")) { stop(); onDone(item); index = index.coerceAtMost((items.size - 2).coerceAtLeast(0)) }
                if (items.size > 1) MetroButton(stringResource(R.string.todo_focus_next), Modifier.weight(1f).testTag("todo:focus:next")) { stop(); index = (index + 1) % items.size }
            }
        }
        MetroButton(stringResource(R.string.todo_focus_close), Modifier.fillMaxWidth().testTag("todo:focus:close")) { onClose() }
    }
}

/** What the day holds, at the top of the page: how many are for today and late, and how much of it is done. */
@Composable
fun DashboardCard(day: Todos.Day, modifier: Modifier = Modifier) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    Column(modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("todo:dash"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MetroText(stringResource(R.string.todo_dash_today, day.open + day.late), size = 28.sp)
        MetroText(
            listOf(stringResource(R.string.todo_dash_late, day.late), stringResource(R.string.todo_dash_done, day.done)).joinToString("  ·  "),
            size = 14.sp, weight = FontWeight.Normal, color = colors.subtle,
        )
        Canvas(Modifier.fillMaxWidth().height(4.dp)) {
            drawRect(colors.subtle.copy(alpha = 0.3f))
            drawRect(accent, Offset.Zero, Size(size.width * day.progress, size.height))
        }
    }
}

/** The lists as columns of cards, side by side. A card opens and ticks like a row; to move it to another list, edit it. */
@Composable
fun KanbanBoard(groups: List<Todos.Group>, env: RowEnv, countOf: (Todos.Group) -> Int?, modifier: Modifier = Modifier) {
    LazyRow(modifier.testTag("todo:kanban"), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(groups, key = { it.key }) { group ->
            Column(Modifier.width(if (isWide()) 300.dp else 260.dp).fillMaxSize()) {
                GroupTitle(group, env.now, countOf(group), if (env.options.listColors) group.list?.let { env.colorOf(it) } else null)
                LazyColumn(Modifier.weight(1f)) {
                    items(group.items, key = { it.id }) { item -> TodoRow(item, env) }
                }
            }
        }
    }
}

/** Asks for a password (to seal a copy or to open one). */
@Composable
fun PasswordDialog(title: String, onChoose: (String) -> Unit, onCancel: () -> Unit) {
    var pw by remember { mutableStateOf("") }
    DialogFrame(onCancel = onCancel, title = title) {
        Column(Modifier.testTag("todo:password"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MetroTextField(pw, { pw = it.take(100) }, stringResource(R.string.todo_seal_hint), Modifier.testTag("todo:password:field"), password = true)
            MetroButton(stringResource(R.string.todo_edit_save), Modifier.fillMaxWidth().testTag("todo:password:ok")) { if (pw.isNotEmpty()) onChoose(pw) }
        }
    }
}

/** Picks the list the picked things go to: one of the lists, or a new name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListPickDialog(names: List<String>, onChoose: (String) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf("") }
    DialogFrame(onCancel = onCancel, title = stringResource(R.string.todo_move_to)) {
        Column(Modifier.testTag("todo:pick:list"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TodoChip(stringResource(R.string.todo_no_list), false, "todo:pick:none") { onChoose("") }
                names.forEach { n -> TodoChip(n, false, "todo:pick:$n") { onChoose(n) } }
            }
            MetroTextField(name, { name = it.take(Todos.MAX_LIST) }, stringResource(R.string.todo_list_hint), Modifier.testTag("todo:pick:new"), onSearch = { if (name.isNotBlank()) onChoose(name) })
        }
    }
}

/** What can be done to the picked rows together. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SelectBar(count: Int, onStar: () -> Unit, onDate: () -> Unit, onList: () -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp).testTag("todo:select")) {
        PageNote(stringResource(R.string.todo_picked, count))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (count > 0) {
                TodoChip("★", false, "todo:select:star", description = stringResource(R.string.todo_cd_star)) { onStar() }
                TodoChip(stringResource(R.string.todo_pick), false, "todo:select:date") { onDate() }
                TodoChip(stringResource(R.string.todo_move_to), false, "todo:select:list") { onList() }
                TodoChip(stringResource(R.string.todo_delete), false, "todo:select:delete") { onDelete() }
            }
            TodoChip(stringResource(R.string.todo_focus_close), false, "todo:select:close") { onClose() }
        }
    }
}
