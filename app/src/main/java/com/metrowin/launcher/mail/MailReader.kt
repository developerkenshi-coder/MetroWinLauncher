package com.metrowin.launcher.mail

import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.actioncenter.MetroToast
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import com.metrowin.launcher.calendar.CalendarInfo
import com.metrowin.launcher.calendar.CalendarRepository
import com.metrowin.launcher.calendar.Ics
import com.metrowin.launcher.calendar.IcsEvent
import com.metrowin.launcher.calendar.ImportDialog
import com.metrowin.launcher.data.LivePermissions
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.start.whenText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the buttons of the reader do. Each is one line of the screen of the mail. */
class ReaderActions(
    val onBack: () -> Unit,
    val onReply: () -> Unit,
    val onReplyAll: () -> Unit,
    val onForward: () -> Unit,
    val onDelete: () -> Unit,
    val onFlag: () -> Unit,
    val onUnread: () -> Unit,
    /** The bytes of the file number [MailAttachment.index] of the open message. */
    val fetchAttachment: suspend (Int) -> Result<Triple<String, String, ByteArray>>,
    /** Archive, junk and move: null where the account has no such folder or the user turned them off. */
    val onArchive: (() -> Unit)? = null,
    val onSpam: (() -> Unit)? = null,
    val onMove: (() -> Unit)? = null,
    /** Opens a message that came as a file `.eml` with this one. */
    val onOpenEml: (ByteArray) -> Unit = {},
    /** The message goes to sleep and comes back later (null: not in the inbox, or no way to ask). */
    val onSnooze: (() -> Unit)? = null,
    val onTodo: () -> Unit = {},
    val onNote: () -> Unit = {},
    /** The sender goes to the list of the blocked ones and the message to the junk folder. */
    val onBlock: (() -> Unit)? = null,
    /** The whole message as the server holds it (null for a message that was opened from a file). */
    val raw: (suspend () -> Result<ByteArray>)? = null,
    /** Opens the page to write with this message (the `mailto:` of "Unsubscribe"). */
    val onCompose: (Draft) -> Unit = {},
)

/** How the reader looks by the choices of the user (see [MailOption]). */
class MailLook(
    val rows: Boolean = true, val compact: Boolean = false, val bigText: Boolean = false, val darkPages: Boolean = true,
    val transitions: Boolean = true, val move: Boolean = true, val twoPanes: Boolean = true, val contacts: Boolean = false, val swipe: Boolean = true,
    val fold: Boolean = true,
) {
    /** Text of the messages and of the list, a quarter bigger for the user who asked for large text. */
    val scale get() = if (bigText) 1.25f else 1f

    companion object {
        fun load(context: Context) = MailLook(
            MailOptions.on(context, MailOption.Rows), MailOptions.on(context, MailOption.Compact), MailOptions.on(context, MailOption.BigText),
            MailOptions.on(context, MailOption.DarkPages), MailOptions.on(context, MailOption.Transitions), MailOptions.on(context, MailOption.Move),
            MailOptions.on(context, MailOption.TwoPanes), MailOptions.on(context, MailOption.Contacts), MailOptions.on(context, MailOption.Swipe),
            MailOptions.on(context, MailOption.FoldQuotes),
        )
    }
}

/**
 * A message, as the mail of Windows Phone shows it: the subject, who wrote it (the first letter on the accent colour), who it was written
 * to, when, the files that came with it, and then the message itself. A message with a page is shown as a page, with its own pictures
 * inside it; the pictures that live on other servers are not loaded until [R.string.mail_show_images] is touched, because they tell the
 * sender that the message was read.
 */
@Composable
fun MessageReaderView(message: MailMessage, body: MailBody?, failure: String?, actions: ReaderActions, look: MailLook = MailLook(), modifier: Modifier = Modifier) {
    val colors = LocalMetroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Pictures from other servers wait for a touch, unless the user said "always" (in the options, or for this sender).
    var images by remember(message.id) { mutableStateOf(MailOptions.on(context, MailOption.RemoteImages)) }
    LaunchedEffect(message.id) {
        if (!images && message.senderAddress.isNotBlank() && withContext(Dispatchers.IO) { message.senderAddress.lowercase() in MailImageSenders.list(context) }) images = true
    }
    var invite by remember(message.id) { mutableStateOf<List<IcsEvent>?>(null) }
    val html = body?.html
    val hasRemoteImages = html != null && REMOTE_IMAGE.containsMatchIn(html)
    // The header (subject, who, to, files) scrolls and never takes more than two fifths of the screen: in landscape it no longer squeezes the message to nothing.
    val headerMax = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.4f).dp
    val dark = colors.dark && look.darkPages
    val quoteLabel = stringResource(R.string.mail_quoted_show)
    Box(modifier) {
        MiniFrame {
            Column(
                Modifier.heightIn(max = headerMax).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetroText(message.subject.ifBlank { "—" }, size = (24 * look.scale).sp, weight = FontWeight.Normal, maxLines = 3, lineHeight = (29 * look.scale).sp, modifier = Modifier.testTag("mail:subject"))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(LocalAccent.current), contentAlignment = Alignment.Center) {
                        MetroText(message.senderName.firstOrNull { it.isLetterOrDigit() }?.uppercase().orEmpty(), size = 22.sp, color = Color.White)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        MetroText(message.senderName.ifBlank { message.senderAddress }, size = 18.sp, weight = FontWeight.SemiBold, color = LocalAccent.current)
                        MetroText(message.senderAddress, size = 13.sp, weight = FontWeight.Normal, color = colors.subtle)
                    }
                    MetroText(whenText(message.timestamp), size = 12.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
                }
                body?.let { b ->
                    if (b.to.isNotEmpty()) PeopleLine(stringResource(R.string.mail_to), b.to, "mail:to")
                    if (b.cc.isNotEmpty()) PeopleLine(stringResource(R.string.mail_cc), b.cc, "mail:cc")
                    if (b.attachments.isNotEmpty()) Attachments(b.attachments, context, scope, actions.fetchAttachment, actions.onOpenEml) { invite = it }
                }
                if (hasRemoteImages && !images) {
                    MetroButton(stringResource(R.string.mail_show_images), Modifier.fillMaxWidth().testTag("mail:showimages")) { images = true }
                    if (message.senderAddress.isNotBlank()) MetroButton(stringResource(R.string.mail_images_always), Modifier.fillMaxWidth().testTag("mail:alwaysimages")) {
                        images = true
                        scope.launch(Dispatchers.IO) { MailImageSenders.add(context, message.senderAddress) }
                    }
                }
                // A date or an hour said in the message: the form of the calendar opens with it filled in.
                val said = remember(body) { body?.let { com.metrowin.launcher.data.DateInText.find(message.subject + "\n" + it.text, System.currentTimeMillis()) } }
                said?.let { found ->
                    MetroButton(stringResource(R.string.mail_to_calendar), Modifier.fillMaxWidth().testTag("mail:tocalendar")) {
                        runCatching { context.startActivity(com.metrowin.launcher.data.DateInText.intent(context, found, message.subject, body?.text.orEmpty())) }
                    }
                }
                // The newsletter says how to leave it: a message to write (a `mailto:`, sent by the user) or its page in the browser. Nothing is asked of any server from here.
                body?.unsubscribe?.let { u ->
                    MetroButton(stringResource(R.string.mail_unsubscribe), Modifier.fillMaxWidth().testTag("mail:unsubscribe")) {
                        val draft = u.mailto?.let(Mailto::parse)
                        if (draft != null) actions.onCompose(draft)
                        else u.link?.let { link -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { MetroToast.show(context, R.string.mail_unsubscribe_failed) } }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    body == null && failure == null -> MetroText(stringResource(R.string.mail_loading), size = 16.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.padding(24.dp))
                    failure != null -> PageNote(stringResource(R.string.mail_error, failure), Modifier.padding(24.dp))
                    html != null -> HtmlBody(html, images, dark, look.scale, if (look.fold) quoteLabel else null, Modifier.fillMaxSize().testTag("mail:html"))
                    else -> androidx.compose.foundation.text.selection.SelectionContainer {
                        QuotedText(
                            body?.text.orEmpty().ifBlank { "—" }, look.fold, (16 * look.scale).sp, colors.foreground, LocalAccent.current,
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp).testTag("mail:text"),
                        )
                    }
                }
            }
            AppBar(
                listOf(
                    AppBarItem(Mark.Undo, stringResource(R.string.mail_reply), actions.onReply),
                    AppBarItem(Mark.ReplyAll, stringResource(R.string.mail_reply_all), actions.onReplyAll),
                    AppBarItem(Mark.Redo, stringResource(R.string.mail_forward), actions.onForward),
                    AppBarItem(Mark.Close, stringResource(R.string.mail_delete), actions.onDelete),
                ),
                menu = listOfNotNull(
                    AppBarItem(if (message.isFlagged) "⚐" else "⚑", stringResource(R.string.mail_flag), actions.onFlag),
                    AppBarItem(Mark.Mail, stringResource(R.string.mail_mark_unread), actions.onUnread),
                    actions.onArchive?.let { AppBarItem(Mark.Archive, stringResource(R.string.mail_archive), it) },
                    actions.onSpam?.let { AppBarItem("⊘", stringResource(R.string.mail_spam), it) },
                    actions.onMove?.let { AppBarItem(Mark.Arrow, stringResource(R.string.mail_move), it) },
                    actions.onSnooze?.let { AppBarItem(Mark.Mail, stringResource(R.string.mail_snooze), it) },
                    AppBarItem(Mark.Add, stringResource(R.string.mail_to_todo), actions.onTodo),
                    AppBarItem(Mark.Add, stringResource(R.string.mail_to_note), actions.onNote),
                    actions.onBlock?.let { AppBarItem("⊘", stringResource(R.string.mail_block_sender), it) },
                    if (body != null) AppBarItem(Mark.Menu, stringResource(R.string.mail_print)) {
                        val page = if (html != null) mailPage(html, images, false, 1f, null)
                        else "<pre style=\"white-space:pre-wrap;font-family:sans-serif\">${body.text.replace("&", "&amp;").replace("<", "&lt;")}</pre>"
                        printPage(context, message.subject.ifBlank { "mail" }, page)
                    } else null,
                    actions.raw?.let { raw ->
                        AppBarItem(Mark.Menu, stringResource(R.string.mail_save_eml)) {
                            scope.launch {
                                raw().onSuccess { bytes -> runCatching { shareEml(context, message.subject, bytes) } }.onFailure { MetroToast.show(context, R.string.mail_download_failed) }
                            }
                        }
                    },
                    AppBarItem(Mark.Back, stringResource(R.string.mail_back), actions.onBack),
                ),
            )
        }
        invite?.let { events -> InviteDialog(events) { invite = null } }
    }
}

private val REMOTE_IMAGE = Regex("""(?i)<img[^>]+src\s*=\s*["']?\s*https?:""")

@Composable
private fun PeopleLine(label: String, people: List<MailAddress>, tag: String) {
    MetroText(
        "$label  " + people.joinToString(", ") { it.shown }, size = 13.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle,
        maxLines = 3, modifier = Modifier.testTag(tag),
    )
}

/** What an invitation found in a file `.ics` offers: the events and the calendar to write them in (the calendar permissions are asked on the way). */
@Composable
private fun InviteDialog(events: List<IcsEvent>, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { CalendarRepository(context) }
    fun granted() = LivePermissions.isGranted(context, Manifest.permission.READ_CALENDAR) && LivePermissions.isGranted(context, Manifest.permission.WRITE_CALENDAR)
    var canUse by remember { mutableStateOf(granted()) }
    var calendars by remember { mutableStateOf(emptyList<CalendarInfo>()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { canUse = granted() }
    LaunchedEffect(canUse) {
        if (!canUse) ask.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
        else calendars = withContext(Dispatchers.IO) { repository.writableCalendars() }
    }
    if (!canUse) return
    ImportDialog(
        events, calendars,
        onImport = { id ->
            scope.launch {
                val n = withContext(Dispatchers.IO) { repository.insertAll(events, id) }
                MetroToast.show(context, if (n > 0) context.getString(R.string.cal_imported, n, events.size) else context.getString(R.string.cal_save_failed))
                onClose()
            }
        },
        onCreateLocal = {
            scope.launch {
                withContext(Dispatchers.IO) { repository.createLocalCalendar(context.getString(R.string.cal_local_name), 0xFF1BA1E2.toInt()) }
                calendars = withContext(Dispatchers.IO) { repository.writableCalendars() }
            }
        },
        onClose = onClose,
    )
}

/** Above this a file is opened only after a question: a big file takes time and data. */
private const val BIG_FILE = 10L * 1024 * 1024

/**
 * The files that came with the message: a touch fetches one into a private copy (not in the Downloads, where every app sees it) and opens it;
 * "save" asks where to put it; an invitation can go to the Calendar and a message that came as a file can be read here.
 */
@Composable
private fun Attachments(
    files: List<MailAttachment>,
    context: Context,
    scope: kotlinx.coroutines.CoroutineScope,
    fetch: suspend (Int) -> Result<Triple<String, String, ByteArray>>,
    onEml: (ByteArray) -> Unit,
    onInvite: (List<IcsEvent>) -> Unit,
) {
    var big by remember { mutableStateOf<MailAttachment?>(null) }
    var toSave by remember { mutableStateOf<Triple<String, String, ByteArray>?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val file = toSave
        toSave = null
        if (uri != null && file != null) scope.launch {
            val done = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(file.third) } != null }.getOrDefault(false) }
            MetroToast.show(context, if (done) context.getString(R.string.mail_saved_as, file.first) else context.getString(R.string.mail_download_failed))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.testTag("mail:attachments")) {
        files.forEach { file ->
            var busy by remember(file.index) { mutableStateOf(false) }
            fun run(then: suspend (Triple<String, String, ByteArray>) -> Unit) {
                if (busy) return
                busy = true
                scope.launch {
                    fetch(file.index).onSuccess { then(it) }.onFailure { MetroToast.show(context, R.string.mail_download_failed) }
                    busy = false
                }
            }
            fun open() = run { (name, mime, bytes) ->
                val uri = withContext(Dispatchers.IO) { runCatching { privateCopy(context, name, bytes) }.getOrNull() }
                if (uri == null) MetroToast.show(context, R.string.mail_download_failed)
                else runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            Row(
                Modifier.fillMaxWidth().testTag("mail:attachment:${file.index}").metroPress(onClick = { if (file.size > BIG_FILE) big = file else open() }).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AttachmentThumb(file, fetch)
                MetroText(file.name, size = 15.sp, weight = FontWeight.Normal, color = LocalAccent.current, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
                if (busy) MetroProgressBar(Modifier.width(48.dp), patient = false) else MetroText(sizeText(file.size), size = 12.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                MetroText(
                    stringResource(R.string.mail_save_as), size = 13.sp, weight = FontWeight.Normal, color = LocalAccent.current,
                    modifier = Modifier.testTag("mail:attachment:save:${file.index}").metroPress(onClick = { run { f -> toSave = f; save.launch(f.first) } }).padding(vertical = 2.dp),
                )
                val lower = file.name.lowercase()
                if (lower.endsWith(".ics") || file.mime.equals("text/calendar", true)) MetroText(
                    stringResource(R.string.mail_add_calendar), size = 13.sp, weight = FontWeight.Normal, color = LocalAccent.current,
                    modifier = Modifier.testTag("mail:attachment:ics:${file.index}").metroPress(onClick = {
                        run { (_, _, bytes) ->
                            val found = withContext(Dispatchers.IO) { runCatching { Ics.parse(Ics.readBounded(java.io.ByteArrayInputStream(bytes))) }.getOrDefault(emptyList()) }
                            if (found.isEmpty()) MetroToast.show(context, R.string.mail_no_events) else onInvite(found)
                        }
                    }).padding(vertical = 2.dp),
                )
                if (lower.endsWith(".eml") || file.mime.equals("message/rfc822", true)) MetroText(
                    stringResource(R.string.mail_open_eml), size = 13.sp, weight = FontWeight.Normal, color = LocalAccent.current,
                    modifier = Modifier.testTag("mail:attachment:eml:${file.index}").metroPress(onClick = { run { (_, _, bytes) -> onEml(bytes) } }).padding(vertical = 2.dp),
                )
            }
        }
    }
    big?.let { file ->
        MailConfirm(stringResource(R.string.mail_big_file, sizeText(file.size)), stringResource(R.string.mail_open), onYes = { big = null; fetchAndOpen(context, scope, fetch, file) }, onNo = { big = null })
    }
}

private fun fetchAndOpen(context: Context, scope: kotlinx.coroutines.CoroutineScope, fetch: suspend (Int) -> Result<Triple<String, String, ByteArray>>, file: MailAttachment) {
    scope.launch {
        fetch(file.index).onSuccess { (name, mime, bytes) ->
            val uri = withContext(Dispatchers.IO) { runCatching { privateCopy(context, name, bytes) }.getOrNull() }
            if (uri == null) MetroToast.show(context, R.string.mail_download_failed)
            else runCatching { context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }.onFailure { MetroToast.show(context, R.string.mail_download_failed) }
    }
}

private fun sizeText(bytes: Long): String = when {
    bytes < 0 -> ""
    bytes < 1_024 -> "$bytes B"
    bytes < 1_048_576 -> "${bytes / 1_024} KB"
    else -> "%.1f MB".format(bytes / 1_048_576.0)
}

private fun safeName(name: String, fallback: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifBlank { fallback }

/**
 * A copy of the file in the cache of the app (the previous copies are removed first), handed to the program that opens it: no other app can
 * see it, and it is not left in the Downloads. The user saves one for good with "save".
 */
private fun privateCopy(context: Context, name: String, bytes: ByteArray): Uri {
    val dir = java.io.File(context.cacheDir, "shared/mail").apply { deleteRecursively(); mkdirs() }
    val file = java.io.File(dir, safeName(name, "attachment")).apply { writeBytes(bytes) }
    return androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
}

/** Offers the whole message as a file `.eml` to the program the user picks (mail, a cloud folder, a messenger). */
private fun shareEml(context: Context, subject: String, bytes: ByteArray) {
    val uri = privateCopy(context, safeName(subject, "message").take(60) + ".eml", bytes)
    val send = Intent(Intent.ACTION_SEND).setType("message/rfc822").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** The page a message is shown (or printed) in: no script, a policy that lets pictures from other servers in only when [allowRemoteImages]. A [foldLabel] folds the quoted text. */
internal fun mailPage(html: String, allowRemoteImages: Boolean, dark: Boolean, scale: Float, foldLabel: String?): String {
    val images = if (allowRemoteImages) "data: https: http:" else "data:"
    // On a dark page the whole message is turned over (light to dark, hue kept), and the pictures are turned back so that they look as they are.
    val darken = if (dark) "html{background:#fff;filter:invert(1) hue-rotate(180deg)}img,video{filter:invert(1) hue-rotate(180deg)}" else ""
    val shown = if (foldLabel != null) MailQuotes.foldHtml(html, foldLabel) else html
    return """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src $images; style-src 'unsafe-inline'; font-src data:">
<style>body{margin:12px;word-wrap:break-word;font-family:sans-serif;font-size:${16 * scale}px}img{max-width:100%;height:auto}table{max-width:100%}summary{color:#888;cursor:pointer}$darken</style>
</head><body>$shown</body></html>"""
}

/** Hands a page to the print service of Android (which also saves as PDF); nothing leaves the phone unless the user picks a printer. */
private fun printPage(context: Context, title: String, page: String) {
    val web = WebView(context)
    web.settings.javaScriptEnabled = false
    web.settings.allowFileAccess = false
    web.settings.allowContentAccess = false
    var printed = false
    web.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            if (printed) return
            printed = true
            runCatching { context.getSystemService(android.print.PrintManager::class.java).print(title, view.createPrintDocumentAdapter(title), android.print.PrintAttributes.Builder().build()) }
        }
    }
    web.loadDataWithBaseURL(null, page, "text/html", "utf-8", null)
}

/**
 * A message that is a page. No script runs in it, no file of the phone can be read by it, and a link goes to the browser, not into the
 * page; a link that shows one site and goes to another asks first, naming the real one, and a long press copies a link. The pictures that
 * live on other servers load only when [allowRemoteImages] says so (the page itself says it in the header it is given, which the browser
 * obeys): they tell the sender that the message was read.
 */
@Composable
private fun HtmlBody(html: String, allowRemoteImages: Boolean, dark: Boolean, scale: Float, foldLabel: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val page = remember(html, allowRemoteImages, dark, scale, foldLabel) { mailPage(html, allowRemoteImages, dark, scale, foldLabel) }
    val anchors by rememberUpdatedState(remember(html) { MailLinks.anchors(html) })
    var ask by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    fun go(uri: Uri) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.domStorageEnabled = false
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    setBackgroundColor(if (dark) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                    setOnLongClickListener { v ->
                        val hit = (v as WebView).hitTestResult
                        val link = hit.extra?.takeIf { (hit.type == WebView.HitTestResult.SRC_ANCHOR_TYPE || hit.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) && it.startsWith("http") }
                        if (link == null) false else {
                            ctx.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("link", link))
                            MetroToast.show(ctx, R.string.mail_link_copied)
                            true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val uri = request.url
                            if (uri.scheme in setOf("http", "https", "mailto", "tel")) {
                                val real = if (uri.scheme == "http" || uri.scheme == "https") MailLinks.warning(anchors, uri.toString()) else null
                                if (real != null) ask = uri to real else go(uri)
                            }
                            return true
                        }
                    }
                }
            },
            update = { view ->
                if (view.tag != page) {
                    view.tag = page
                    view.loadDataWithBaseURL(null, page, "text/html", "utf-8", null)
                }
            },
            onRelease = { it.destroy() },
        )
        ask?.let { (uri, real) ->
            MailConfirm(stringResource(R.string.mail_link_real, real), stringResource(R.string.mail_open), onYes = { ask = null; go(uri) }, onNo = { ask = null })
        }
    }
}

private val LINK = Regex("""(?i)\b(https?://[^\s<>"]+|www\.[^\s<>"]+|[\w.+-]+@[\w-]+(\.[\w-]+)+)""")

/** The text of a message, with the quoted lines folded behind "show the quoted text" when [fold] is on (a touch opens one). */
@Composable
private fun QuotedText(text: String, fold: Boolean, size: androidx.compose.ui.unit.TextUnit, color: Color, link: Color, modifier: Modifier) {
    val pieces = remember(text, fold) { if (fold) MailQuotes.split(text) else listOf(MailQuotes.Piece(text, false)) }
    Column(modifier) {
        pieces.forEachIndexed { i, piece ->
            var open by remember(text, i) { mutableStateOf(false) }
            if (!piece.quoted || open) LinkedText(piece.text, size, if (piece.quoted) color.copy(alpha = 0.7f) else color, link, Modifier.fillMaxWidth())
            else MetroText(
                stringResource(R.string.mail_quoted_lines, piece.text.count { it == '\n' } + 1), size = 14.sp, weight = FontWeight.Normal, color = link,
                modifier = Modifier.testTag("mail:quoted").metroPress(onClick = { open = true }).padding(vertical = 8.dp),
            )
        }
    }
}

/** The text of a message as it was written, with the web addresses and the mail addresses in it touchable (they open in the browser or the mail program). */
@Composable
private fun LinkedText(text: String, size: androidx.compose.ui.unit.TextUnit, color: Color, link: Color, modifier: Modifier) {
    val style = com.metrowin.launcher.ui.theme.LocalStyle.current
    val annotated = remember(text, link) {
        androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            LINK.findAll(text).forEach { m ->
                val target = m.value.trimEnd('.', ',', ')', ';', ':', '!', '?')
                val url = when {
                    target.contains("@") && !target.startsWith("http") -> "mailto:$target"
                    target.startsWith("www.", true) -> "https://$target"
                    else -> target
                }
                addLink(
                    androidx.compose.ui.text.LinkAnnotation.Url(url, androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(color = link, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))),
                    m.range.first, m.range.first + target.length,
                )
            }
        }
    }
    androidx.compose.foundation.text.BasicText(
        annotated, modifier,
        style = androidx.compose.ui.text.TextStyle(color = color, fontSize = size, fontWeight = style.weight(FontWeight.Normal), fontFamily = style.font, lineHeight = size * 1.4f),
    )
}
