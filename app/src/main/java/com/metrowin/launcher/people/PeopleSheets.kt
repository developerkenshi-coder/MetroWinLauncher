package com.metrowin.launcher.people

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.DeviceAuth
import com.metrowin.launcher.data.LivePermissions
import com.metrowin.launcher.messages.SmsRepository
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The sheets of the People hub that are not the quick actions or the options: what to save, the check, the hidden people, the labels, a text to a group, the preview of a file. */

private const val LIST_MAX = 30

/** The most people that one text to a group goes to: every one is a text that the plan charges. */
internal const val GROUP_TEXT_MAX = 50

@Composable
private fun Title(text: String) = MetroText(text, size = 24.sp, color = LocalAccent.current, maxLines = 2, modifier = Modifier.padding(bottom = 8.dp))

@Composable
private fun Note(text: String) = MetroText(text, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(bottom = 8.dp))

/** The date of a contact that is not the birthday, with the word that tells what it is. */
@Composable
internal fun eventLabel(e: PersonEvent): String = when {
    e.type == android.provider.ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY -> stringResource(R.string.pp_event_anniversary)
    e.type == android.provider.ContactsContract.CommonDataKinds.Event.TYPE_CUSTOM && e.label.isNotBlank() -> e.label
    else -> stringResource(R.string.pp_event_other)
}

/** What to save: all, the favourites, one group, the results of the search. */
@Composable
internal fun ExportSheet(people: List<Person>, groups: Map<Long, String>, favourites: Set<String>, query: String, onPick: (List<Person>) -> Unit, onClose: () -> Unit) {
    val options = buildList {
        add(stringResource(R.string.pp_export_all, people.size) to people)
        PeopleTools.select(people, ExportScope.Favourites, favourites).takeIf { it.isNotEmpty() }?.let { add(stringResource(R.string.pp_export_fav, it.size) to it) }
        groups.forEach { (id, title) -> PeopleTools.select(people, ExportScope.Group(id), favourites).takeIf { it.isNotEmpty() }?.let { add(stringResource(R.string.pp_export_group, title, it.size) to it) } }
        if (query.isNotBlank()) PeopleTools.select(people, ExportScope.Search(query), favourites).takeIf { it.isNotEmpty() }?.let { add(stringResource(R.string.pp_export_search, it.size) to it) }
    }
    Sheet(onClose, Modifier.testTag("people:export")) {
        Title(stringResource(R.string.pp_export_title))
        options.forEach { (label, list) -> MetroButton(label, Modifier.padding(bottom = 8.dp)) { onPick(list) } }
    }
}

/** The check of the book, in read only: contacts with nothing to reach them by, numbers with no country code, a number kept by two people. */
@Composable
internal fun AuditSheet(people: List<Person>, onOpen: (Person) -> Unit, onClose: () -> Unit) {
    val audit = remember(people) { PeopleTools.audit(people) }
    @Composable
    fun Block(title: String, list: List<Person>) {
        if (list.isEmpty()) return
        MetroText(title + " (${list.size})", size = 18.sp, color = LocalAccent.current, modifier = Modifier.padding(top = 10.dp))
        list.take(LIST_MAX).forEach { p -> MetroText(p.name, size = 18.sp, maxLines = 1, modifier = Modifier.heightIn(min = 40.dp).metroPress(onClick = { onOpen(p) })) }
    }
    Sheet(onClose, Modifier.testTag("people:audit")) {
        Title(stringResource(R.string.pp_check))
        Note(stringResource(R.string.pp_check_note))
        if (audit.isClean) MetroText(stringResource(R.string.pp_check_clean), size = 16.sp, color = LocalMetroColors.current.subtle)
        Block(stringResource(R.string.pp_check_empty), audit.empty)
        Block(stringResource(R.string.pp_check_prefix), audit.noPrefix)
        if (audit.shared.isNotEmpty()) MetroText(stringResource(R.string.pp_check_shared) + " (${audit.shared.size})", size = 18.sp, color = LocalAccent.current, modifier = Modifier.padding(top = 10.dp))
        audit.shared.take(LIST_MAX).forEach { (number, list) ->
            Column(Modifier.padding(bottom = 6.dp)) {
                MetroText(number, size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
                list.forEach { p -> MetroText(p.name, size = 18.sp, maxLines = 1, modifier = Modifier.heightIn(min = 40.dp).metroPress(onClick = { onOpen(p) })) }
            }
        }
    }
}

/** The people kept out of the lists: shown only after the fingerprint or the screen lock. */
@Composable
internal fun HiddenSheet(all: List<Person>, prefs: PeoplePrefs, onOpen: (Person) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var unlocked by remember { mutableStateOf(false) }
    val hidden = all.filter { it.key in prefs.hidden }
    Sheet(onClose, Modifier.testTag("people:hidden")) {
        Title(stringResource(R.string.pp_hidden_title))
        Note(stringResource(R.string.pp_hidden_note))
        if (!unlocked) MetroButton(stringResource(R.string.pp_hidden_unlock), Modifier.testTag("people:hidden:unlock")) { if (DeviceAuth.canPrompt) DeviceAuth.prompt(context, context.getString(R.string.pp_hidden_title)) { unlocked = true } }
        else if (hidden.isEmpty()) MetroText(stringResource(R.string.pp_hidden_none), size = 16.sp, color = LocalMetroColors.current.subtle)
        else hidden.forEach { p ->
            MetroText(p.name, size = 20.sp, maxLines = 1, modifier = Modifier.heightIn(min = 44.dp).metroPress(onClick = { onOpen(p) }))
            MetroButton(stringResource(R.string.pp_unhide), Modifier.padding(bottom = 8.dp)) { prefs.toggleHidden(p.key) }
        }
    }
}

/** The labels of the user on one person: a switch for each label there is, and a field for a new one. */
@Composable
internal fun LabelSheet(person: Person, prefs: PeoplePrefs, onClose: () -> Unit) {
    var fresh by remember { mutableStateOf("") }
    val all = PeopleTools.labels(prefs.labels)
    Sheet(onClose, Modifier.testTag("people:labels")) {
        Title(stringResource(R.string.pp_labels_btn))
        Note(stringResource(R.string.pp_label_note))
        all.forEach { label -> MetroToggle(label, PeopleTools.hasLabel(prefs.labels, person.key, label), { prefs.toggleLabel(person.key, label) }) }
        MetroTextField(fresh, { fresh = it }, stringResource(R.string.pp_label_new), Modifier.padding(top = 8.dp).testTag("people:label:field"))
        MetroButton(stringResource(R.string.pp_label_add), Modifier.padding(top = 8.dp).testTag("people:label:add")) { if (fresh.isNotBlank()) { prefs.toggleLabel(person.key, fresh); fresh = "" } }
    }
}

/** A text to everyone of a group, one by one as separate texts: the sheet says how many texts that is before anything goes. */
@Composable
internal fun GroupTextSheet(people: List<Person>, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val targets = remember(people) { people.mapNotNull { p -> p.numbers.firstOrNull()?.let { p to it } }.distinctBy { PeopleBook.tail(it.second) } }
    var text by remember { mutableStateOf("") }
    val perPerson = PeopleTools.smsParts(text)
    var allowed by remember { mutableStateOf(LivePermissions.isGranted(context, Manifest.permission.SEND_SMS)) }
    val send = {
        val repo = SmsRepository(context)
        val body = text.trim()
        scope.launch {
            val sent = withContext(Dispatchers.IO) { targets.count { repo.send(it.second, body) } }
            MetroToast.show(context, context.getString(R.string.pp_group_text_sent, sent))
            onClose()
        }
        Unit
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; if (it && text.isNotBlank()) send() }
    Sheet(onClose, Modifier.testTag("people:grouptext")) {
        Title(stringResource(R.string.pp_group_text, targets.size))
        if (targets.size > GROUP_TEXT_MAX) MetroText(stringResource(R.string.pp_group_text_many, GROUP_TEXT_MAX), size = 16.sp, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE)
        else {
            MetroTextField(text, { text = it }, stringResource(R.string.pp_group_text_hint), Modifier.testTag("people:grouptext:field"), singleLine = false)
            if (text.isNotBlank()) Note(stringResource(R.string.pp_group_text_cost, targets.size, targets.size * perPerson))
            MetroButton(stringResource(R.string.pp_group_text_send), Modifier.padding(top = 8.dp).testTag("people:grouptext:send")) {
                if (text.isNotBlank() && targets.isNotEmpty()) if (allowed) send() else ask.launch(Manifest.permission.SEND_SMS)
            }
        }
    }
}

/** What a vCard file holds, read before it goes to the contacts app: how many, which names, and who is already there. */
@Composable
internal fun ImportPreviewSheet(entries: List<VcfEntry>, snapshot: PeopleSnapshot, onImport: () -> Unit, onClose: () -> Unit) {
    Sheet(onClose, Modifier.testTag("people:importpreview")) {
        Title(stringResource(R.string.pp_import_preview))
        if (entries.isEmpty()) MetroText(stringResource(R.string.pp_import_none), size = 16.sp, color = LocalMetroColors.current.subtle)
        else {
            MetroText(pluralStringResource(R.plurals.pp_import_count, entries.size, entries.size), size = 18.sp, modifier = Modifier.padding(bottom = 6.dp))
            entries.take(LIST_MAX).forEach { e ->
                val known = PeopleTools.inBook(e, snapshot)
                MetroText(e.name.ifBlank { "?" } + if (known) " · " + stringResource(R.string.pp_import_known) else "", size = 17.sp, weight = FontWeight.Normal, maxLines = 2)
            }
            if (entries.size > LIST_MAX) Note(stringResource(R.string.pp_import_more, entries.size - LIST_MAX))
            MetroButton(stringResource(R.string.pp_import_go), Modifier.padding(top = 8.dp).testTag("people:importpreview:go")) { onImport() }
        }
    }
}

/** The question before a contact is taken out of the phone: it cannot be brought back, and it goes from every account that keeps it. */
@Composable
internal fun DeleteContactDialog(name: String, onYes: () -> Unit, onCancel: () -> Unit) {
    DialogFrame(onCancel) {
        Column(Modifier.padding(20.dp).testTag("people:delete")) {
            MetroText(stringResource(R.string.pp_delete_confirm, name), size = 18.sp, weight = FontWeight.Normal, maxLines = Int.MAX_VALUE)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetroButton(stringResource(R.string.pp_delete_yes), Modifier.weight(1f).testTag("people:delete:yes")) { onYes() }
                MetroButton(stringResource(R.string.messages_cancel), Modifier.weight(1f)) { onCancel() }
            }
        }
    }
}

/** What the SIM holds, before any of it goes to the contacts: each one can be left out, and the ones the contacts have already are left out to begin with. */
@Composable
internal fun SimImportSheet(entries: List<SimEntry>, snapshot: PeopleSnapshot, onImport: (List<SimEntry>) -> Unit, onClose: () -> Unit) {
    var chosen by remember { mutableStateOf(entries.filter { snapshot.personOf(it.number) == null }.toSet()) }
    Sheet(onClose, Modifier.testTag("people:sim")) {
        Title(stringResource(R.string.pp_sim_title))
        entries.forEach { e ->
            val known = snapshot.personOf(e.number) != null
            MetroToggle(e.name + " · " + e.number + if (known) " · " + stringResource(R.string.pp_import_known) else "", e in chosen, { on -> chosen = if (on) chosen + e else chosen - e })
        }
        MetroButton(stringResource(R.string.pp_sim_go, chosen.size), Modifier.padding(top = 8.dp).testTag("people:sim:go")) { if (chosen.isNotEmpty()) onImport(entries.filter { it in chosen }) }
    }
}
