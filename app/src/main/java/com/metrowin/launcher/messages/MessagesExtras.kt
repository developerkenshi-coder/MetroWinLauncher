package com.metrowin.launcher.messages

import android.app.DatePickerDialog
import com.metrowin.launcher.ui.components.describe
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.SimInfo
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.start.whenText
import com.metrowin.launcher.ui.theme.LocalMetroColors
import java.text.DateFormat as JavaDateFormat
import java.util.Calendar
import java.util.Date

/** One line of a sheet of actions. */
internal class SheetAction(val label: String, val onClick: () -> Unit)

/** A list of actions over the page: a tap does one and closes the sheet. */
@Composable
internal fun ActionSheet(actions: List<SheetAction>, onClose: () -> Unit) {
    DialogFrame(onClose) {
        Column(Modifier.padding(vertical = 8.dp).testTag("messages:sheet")) {
            actions.forEach { a ->
                MetroText(a.label, size = 20.sp, weight = FontWeight.Normal, modifier = Modifier.fillMaxWidth().metroPress(onClick = { onClose(); a.onClick() }).padding(horizontal = 20.dp, vertical = 12.dp))
            }
        }
    }
}

/** The details of one message: the exact time, when it was sent by the other phone, how it went, the SIM, and what kind and how big it is. */
@Composable
internal fun DetailsDialog(sms: Sms, sims: List<SimInfo>, onClose: () -> Unit) {
    val context = LocalContext.current
    val full = remember { JavaDateFormat.getDateTimeInstance(JavaDateFormat.MEDIUM, JavaDateFormat.MEDIUM) }
    val state = stateLabels().getValue(MessagesLogic.state(sms))
    val kind = if (sms.mms) stringResource(R.string.messages_ty_mms, Formatter.formatShortFileSize(context, sms.size)) else stringResource(R.string.messages_ty_sms, MessagesLogic.parts(sms.body).first, sms.body.length)
    DialogFrame(onClose, title = stringResource(R.string.messages_details)) {
        Column(Modifier.padding(20.dp).testTag("messages:details"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MetroText(stringResource(R.string.messages_d_time, full.format(Date(sms.date))), size = 16.sp, weight = FontWeight.Normal)
            if (!sms.outgoing && sms.dateSent > 0) MetroText(stringResource(R.string.messages_d_sent, full.format(Date(sms.dateSent))), size = 16.sp, weight = FontWeight.Normal)
            MetroText(stringResource(R.string.messages_d_status, state), size = 16.sp, weight = FontWeight.Normal)
            sims.firstOrNull { it.subId == sms.sub }?.let { MetroText(stringResource(R.string.messages_d_sim, it.label), size = 16.sp, weight = FontWeight.Normal) }
            MetroText(stringResource(R.string.messages_d_type, kind), size = 16.sp, weight = FontWeight.Normal)
        }
    }
}

/** The page of codes: the received messages with a one-time code, the code large; a tap copies it (marked as sensitive, so Android hides it in its preview). */
@Composable
internal fun CodesPage(codes: List<CodeMessage>?, onCopy: (CodeMessage) -> Unit) {
    val colors = LocalMetroColors.current
    if (codes?.isEmpty() == true) PageNote(stringResource(R.string.messages_codes_empty), Modifier.padding(horizontal = 24.dp).testTag("messages:codes:empty"))
    LazyColumn(Modifier.padding(horizontal = 24.dp).testTag("messages:codes")) {
        items(codes.orEmpty(), key = { it.id }) { c ->
            Column(Modifier.fillMaxWidth().metroPress(onClick = { onCopy(c) }).padding(vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MetroText(c.name ?: c.address, size = 16.sp, weight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                    MetroText(whenText(c.date), size = 12.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
                }
                MetroText(c.code, size = 32.sp, weight = FontWeight.Light, tabular = true)
                MetroText(c.body, size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 2)
            }
        }
    }
}

/** Puts [code] on the clipboard as a sensitive text (Android 13 hides it in the preview of the copy). */
internal fun copyCode(context: Context, code: String) {
    val clip = ClipData.newPlainText("code", code)
    if (android.os.Build.VERSION.SDK_INT >= 33) clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

/** The texts that wait for their time, each with a cross that takes it back. */
@Composable
internal fun ScheduledDialog(list: List<Scheduled>, onCancel: (Scheduled) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    DialogFrame(onClose, title = stringResource(R.string.messages_scheduled)) {
        Column(Modifier.padding(20.dp).testTag("messages:scheduled")) {
            if (list.isEmpty()) PageNote(stringResource(R.string.messages_schedule_none))
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(list, key = { it.id }) { item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            MetroText(item.address + " · " + android.text.format.DateUtils.formatDateTime(context, item.at, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME or android.text.format.DateUtils.FORMAT_ABBREV_ALL), size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1)
                            MetroText(item.body, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 2)
                        }
                        MetroText("✕", size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.describe(stringResource(R.string.a11y_cancel_scheduled)).metroPress(onClick = { onCancel(item) }).padding(8.dp))
                    }
                }
            }
            PageNote(stringResource(R.string.messages_schedule_note), Modifier.padding(top = 8.dp))
        }
    }
}

/** Save the text messages to a file, or put them back from one. */
@Composable
internal fun BackupDialog(onSave: () -> Unit, onRestore: () -> Unit, onClose: () -> Unit) {
    DialogFrame(onClose, title = stringResource(R.string.messages_backup)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(R.string.messages_backup_note))
            MetroButton(stringResource(R.string.messages_backup_save), Modifier.fillMaxWidth().testTag("messages:backup:save")) { onClose(); onSave() }
            MetroButton(stringResource(R.string.messages_backup_restore), Modifier.fillMaxWidth().testTag("messages:backup:restore")) { onClose(); onRestore() }
        }
    }
}

/** The rules of blocking beside the numbers: a prefix of a number, the name of a sender made of letters, a word in the text. */
@Composable
internal fun BlockRules(options: MessagesOptions) {
    var tick by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf("") }
    val rules = remember(tick) { options.rules() }
    fun add(kind: Char) { options.rule(kind, text, true); text = ""; tick++ }
    Column(Modifier.testTag("messages:rules")) {
        PageNote(stringResource(R.string.messages_blocked_note))
        MetroTextField(text, { text = it }, stringResource(R.string.messages_rule_hint), Modifier.padding(top = 6.dp).testTag("messages:rule:field"))
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MetroButton(stringResource(R.string.messages_rule_prefix), Modifier.weight(1f)) { add('p') }
            MetroButton(stringResource(R.string.messages_rule_sender), Modifier.weight(1f)) { add('a') }
            MetroButton(stringResource(R.string.messages_rule_word), Modifier.weight(1f)) { add('w') }
        }
        rules.forEach { r ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                MetroText(stringResource(when (r[0]) { 'p' -> R.string.messages_rule_prefix; 'a' -> R.string.messages_rule_sender; else -> R.string.messages_rule_word }) + ": " + r.drop(2), size = 14.sp, weight = FontWeight.Normal, maxLines = 1, modifier = Modifier.weight(1f))
                MetroText("✕", size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.describe(stringResource(R.string.a11y_remove_rule, r.drop(2))).metroPress(onClick = { options.rule(r[0], r.drop(2), false); tick++ }).padding(8.dp))
            }
        }
    }
}

/** Asks for a day and a time with the dialogs of Android, and tells the moment in milliseconds (the dialog of the day does not allow the past). */
internal fun pickMoment(context: Context, onPicked: (Long) -> Unit) {
    val now = Calendar.getInstance()
    DatePickerDialog(context, { _, y, m, d ->
        TimePickerDialog(
            context,
            { _, h, min -> onPicked(Calendar.getInstance().apply { set(y, m, d, h, min, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis) },
            now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), DateFormat.is24HourFormat(context),
        ).show()
    }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).apply { datePicker.minDate = now.timeInMillis - 1000 }.show()
}

/** The activity that holds [this] context (the context of a screen can be wrapped), or null. */
internal tailrec fun Context.hostActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.hostActivity()
    else -> null
}

/** How a message went, in words, for each state. */
@Composable
internal fun stateLabels(): Map<MessagesLogic.State, String> = MessagesLogic.State.entries.associateWith {
    stringResource(
        when (it) {
            MessagesLogic.State.Failed -> R.string.messages_st_failed
            MessagesLogic.State.Pending -> R.string.messages_st_pending
            MessagesLogic.State.Delivered -> R.string.messages_st_delivered
            MessagesLogic.State.Sent -> R.string.messages_st_sent
            MessagesLogic.State.Received -> R.string.messages_st_received
        },
    )
}
