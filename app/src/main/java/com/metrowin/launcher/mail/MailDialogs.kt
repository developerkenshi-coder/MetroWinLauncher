package com.metrowin.launcher.mail

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.metrowin.launcher.ui.components.describe
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.panel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/** A list of things to pick from over the page: a touch does one and closes. [note] sits under the list. */
@Composable
internal fun MailChoices(title: String, items: List<Pair<String, () -> Unit>>, onCancel: () -> Unit, note: String? = null) {
    val colors = LocalMetroColors.current
    BackHandler(onBack = onCancel)
    Box(
        Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.85f)).pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.fillMaxWidth().padding(24.dp).panel().pointerInput(Unit) { detectTapGestures { } }.padding(20.dp).testTag("mail:choices"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MetroText(title, size = 22.sp)
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(items) { (label, action) ->
                    MetroText(label, size = 18.sp, modifier = Modifier.fillMaxWidth().metroPress(onClick = action).padding(vertical = 10.dp))
                }
            }
            note?.let { PageNote(it) }
            MetroButton(stringResource(android.R.string.cancel), Modifier.fillMaxWidth(), onClick = onCancel)
        }
    }
}

/** A line of text to write over the page (a name for a folder). */
@Composable
internal fun MailPrompt(title: String, initial: String, onOk: (String) -> Unit, onCancel: () -> Unit) {
    val colors = LocalMetroColors.current
    var text by remember { mutableStateOf(initial) }
    BackHandler(onBack = onCancel)
    Box(
        Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.85f)).pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.fillMaxWidth().padding(24.dp).panel().pointerInput(Unit) { detectTapGestures { } }.padding(20.dp).testTag("mail:prompt"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroText(title, size = 22.sp)
            MetroTextField(text, { text = it }, title, Modifier.testTag("mail:prompt:text"))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroButton(stringResource(android.R.string.ok), Modifier.weight(1f).testTag("mail:prompt:ok")) { if (text.isNotBlank()) onOk(text.trim()) }
                MetroButton(stringResource(android.R.string.cancel), Modifier.weight(1f), onClick = onCancel)
            }
        }
    }
}

/** The messages kept as drafts and the ones held to be sent later: a touch opens one to write again. */
@Composable
internal fun DraftsDialog(
    drafts: List<MailDrafts.Stored>, waiting: List<MailOutbox.Waiting>, onDraft: (MailDrafts.Stored) -> Unit, onDelete: (MailDrafts.Stored) -> Unit,
    onWaiting: (MailOutbox.Waiting) -> Unit, onCancel: () -> Unit,
) {
    val colors = LocalMetroColors.current
    val format = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT) }
    BackHandler(onBack = onCancel)
    Box(
        Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.85f)).pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.fillMaxWidth().padding(24.dp).panel().pointerInput(Unit) { detectTapGestures { } }.padding(20.dp).testTag("mail:drafts"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MetroText(stringResource(R.string.mail_drafts), size = 22.sp)
            if (drafts.isEmpty() && waiting.isEmpty()) PageNote(stringResource(R.string.mail_drafts_none))
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(waiting, key = { "w" + it.id }) { w ->
                    Column(Modifier.fillMaxWidth().metroPress(onClick = { onWaiting(w) }).padding(vertical = 8.dp)) {
                        MetroText(w.draft.subject.ifBlank { w.draft.to }, size = 18.sp, maxLines = 1)
                        MetroText(stringResource(R.string.mail_scheduled_for, format.format(java.util.Date(w.at))), size = 13.sp, weight = FontWeight.Normal, color = LocalAccent.current)
                    }
                }
                items(drafts, key = { "d" + it.id }) { d ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).metroPress(onClick = { onDraft(d) }).padding(vertical = 8.dp)) {
                            MetroText(d.draft.subject.ifBlank { d.draft.to.ifBlank { d.draft.text.take(40) } }.ifBlank { "—" }, size = 18.sp, maxLines = 1)
                            MetroText(format.format(java.util.Date(d.at)), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle)
                        }
                        MetroText("✕", size = 20.sp, modifier = Modifier.metroPress(onClick = { onDelete(d) }).padding(12.dp).describe(stringResource(R.string.a11y_delete_draft)).testTag("mail:draft:delete"))
                    }
                }
            }
            MetroButton(stringResource(android.R.string.cancel), Modifier.fillMaxWidth(), onClick = onCancel)
        }
    }
}

/** The inbox of all the accounts in one list: the colour of the account on each line, and a filter for one account. */
@Composable
internal fun UnifiedInboxView(accounts: List<MailAccount>, repository: MailRepository, look: MailLook, onOpen: (MailMessage) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    BackHandler(onBack = onBack)
    var lists by remember { mutableStateOf<Map<String, List<MailMessage>>?>(null) }
    var only by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(accounts) {
        val snooze = withContext(Dispatchers.IO) { MailSnooze.load(context) }
        lists = coroutineScope {
            accounts.map { a ->
                async(Dispatchers.IO) {
                    val client = repository.client(a)
                    val found = try {
                        client?.let { runCatching { MailListing.firstPage(it, "INBOX", 30, "", null) }.getOrNull() }.orEmpty()
                    } finally {
                        client?.close()
                    }
                    a.id to snooze.apply(found, a.id, System.currentTimeMillis())
                }
            }.awaitAll().toMap()
        }
    }
    val shown = lists?.let { MailUnified.merge(it, only) }
    MiniFrame {
        MetroText(stringResource(R.string.mail_unified), size = 34.sp, weight = FontWeight.Light, modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 8.dp))
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroText(stringResource(R.string.mail_all_accounts), size = 14.sp, color = if (only == null) LocalAccent.current else colors.subtle, modifier = Modifier.metroPress(onClick = { only = null }).padding(vertical = 6.dp).testTag("mail:unified:all"))
            accounts.forEachIndexed { i, a ->
                Row(Modifier.metroPress(onClick = { only = a.id }).padding(vertical = 6.dp).testTag("mail:unified:${a.id}"), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.padding(end = 4.dp).size(10.dp).background(Color(MailUnified.colorOf(i))))
                    MetroText(a.email.substringBefore('@'), size = 14.sp, color = if (only == a.id) LocalAccent.current else colors.subtle, maxLines = 1)
                }
            }
        }
        if (shown == null) MetroProgressBar(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        else if (shown.isEmpty()) PageNote(stringResource(R.string.mail_empty_inbox), Modifier.padding(24.dp))
        else LazyColumn(Modifier.weight(1f).padding(horizontal = 24.dp).testTag("mail:unified")) {
            items(shown, key = { it.accountId + "/" + it.id }) { m ->
                val color = Color(MailUnified.colorOf(accounts.indexOfFirst { it.id == m.accountId }))
                val who = m.senderName.ifBlank { m.senderAddress }
                Row(Modifier.fillMaxWidth().metroPress(onClick = { onOpen(m) }).padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(end = 12.dp).size(width = 6.dp, height = 44.dp).background(color))
                    Column(Modifier.weight(1f)) {
                        MetroText(who, size = (20 * look.scale).sp, weight = if (m.isUnread) FontWeight.SemiBold else FontWeight.Light, maxLines = 1)
                        MetroText(m.subject, size = (15 * look.scale).sp, weight = if (m.isUnread) FontWeight.SemiBold else FontWeight.Normal, color = if (m.isUnread) LocalAccent.current else colors.subtle, maxLines = 1)
                    }
                    MetroText(mailWhen(m.timestamp), size = 12.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        MetroButton(stringResource(R.string.mail_back), Modifier.fillMaxWidth().padding(24.dp), onClick = onBack)
    }
}
