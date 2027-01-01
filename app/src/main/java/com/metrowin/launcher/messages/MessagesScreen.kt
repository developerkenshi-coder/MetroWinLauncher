package com.metrowin.launcher.messages

import androidx.compose.foundation.layout.width
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.metrowin.launcher.ui.components.PivotPager
import com.metrowin.launcher.ui.anim.continuumFrom
import com.metrowin.launcher.ui.anim.continuumTo
import com.metrowin.launcher.ui.components.metroItem
import com.metrowin.launcher.ui.pages.PermissionAsk
import com.metrowin.launcher.ui.components.pullToRefresh
import com.metrowin.launcher.ui.components.describe
import com.metrowin.launcher.ui.components.PageSwitch
import com.metrowin.launcher.ui.components.isWide
import com.metrowin.launcher.ui.theme.Danger
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.anim.swivel
import com.metrowin.launcher.ui.anim.rememberRowSwivel
import com.metrowin.launcher.ui.apps.anchor
import com.metrowin.launcher.ui.apps.RowBounds
import com.metrowin.launcher.ui.apps.MenuAction
import com.metrowin.launcher.ui.apps.LocalRowMenu
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.foundation.border
import com.metrowin.launcher.calls.DialerRole
import com.metrowin.launcher.people.PeopleActivity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ContactDirectory
import com.metrowin.launcher.data.DataChanges
import com.metrowin.launcher.data.DialEntry
import com.metrowin.launcher.data.LivePermissions
import com.metrowin.launcher.data.PhoneCalls
import com.metrowin.launcher.data.SimChoice
import com.metrowin.launcher.data.SimInfo
import com.metrowin.launcher.data.SimPrefs
import com.metrowin.launcher.data.SimReader
import com.metrowin.launcher.data.SimRouting
import com.metrowin.launcher.data.SimUse
import com.metrowin.launcher.ui.components.SimPickDialog
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.AppTitleLine
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.featherRow
import com.metrowin.launcher.ui.components.scrollIndicator
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import java.util.Date
import java.util.Locale
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.PivotHeader
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.start.whenText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.onAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val permissions = buildList {
    add(Manifest.permission.READ_SMS)
    add(Manifest.permission.SEND_SMS)
    add(Manifest.permission.RECEIVE_SMS)
    add(LivePermissions.contacts)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}

private val FAILED_RED = Danger

/** The messages of Windows Phone: the conversations, a conversation with its bubbles, and the box to write in. [address] is the open conversation. */
@Composable
fun MessagesScreen(address: String?, body: String, onAddress: (String?) -> Unit, onBody: (String) -> Unit, modifier: Modifier = Modifier, compose: Boolean = false) {
    val context = LocalContext.current
    val repository = remember { SmsRepository(context) }
    val options = remember { MessagesOptions(context) }
    val lists = remember { MessagesLists(context) }
    var allowed by remember { mutableStateOf(LivePermissions.isGranted(context, Manifest.permission.READ_SMS) && LivePermissions.isGranted(context, Manifest.permission.SEND_SMS)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = LivePermissions.isGranted(context, Manifest.permission.READ_SMS) && LivePermissions.isGranted(context, Manifest.permission.SEND_SMS)
    }
    val askPhone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (!granted) options.set(MessagesOptions.Key.Sims, false) }
    // No screenshots, and no picture of the messages among the recent apps, while the option is on.
    val secure = options.on(MessagesOptions.Key.Secure)
    DisposableEffect(secure) {
        val window = context.hostActivity()?.window
        if (secure) window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (secure) window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) }
    }
    var refresh by remember { mutableIntStateOf(0) }
    val conversations by produceState<List<Conversation>?>(null, allowed, refresh) {
        value = if (allowed) withContext(Dispatchers.IO) { repository.conversations() } else emptyList()
    }
    // The first resume is the start: the list is already being read. Later ones read it again; the names of the contacts are asked again
    // only after a while or when the contacts change (a contact may have been added or renamed meanwhile).
    var started by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (started) { repository.forgetOldNames(); refresh++ }; started = true }
    LaunchedEffect(allowed) { if (allowed) DataChanges.flow(context, DataChanges.Source.Contacts).collect { repository.forgetNames(); refresh++ } }
    // The list follows the messages of the phone as they change, a moment after the last change.
    val live = options.on(MessagesOptions.Key.Live)
    LaunchedEffect(allowed, live) { if (allowed && live) DataChanges.flow(context, DataChanges.Source.Messages).collect { refresh++ } }
    // A message being forwarded waits here until a conversation is chosen for it.
    var forward by remember { mutableStateOf<String?>(null) }
    val menu = optionItems(options) { if (it) askPhone.launch(Manifest.permission.READ_PHONE_STATE) }
    val wide = options.on(MessagesOptions.Key.Panes) && isWide()
    BackHandler(enabled = address != null) { onAddress(null); refresh++ }
    val openThread: @Composable (String) -> Unit = { a ->
        ThreadPage(a, body, onBody, repository, options, lists, menu, conversations.orEmpty(), onChanged = { refresh++ }, onForward = { forward = it; onAddress(null); refresh++ })
    }
    PageSwitch(
        page = address.takeIf { allowed && !wide },
        onBack = { onAddress(null); refresh++ },
        list = {
            MiniFrame(modifier, ime = true, panes = wide) {
                when {
                    !allowed -> PermissionAsk(stringResource(R.string.messages_need_sms), "messages:allow", { ask.launch(permissions.toTypedArray()) }, Modifier.padding(24.dp))
                    wide -> Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(0.4f).fillMaxHeight()) {
                            ListPage(conversations, repository, options, lists, menu, forward, address, onDropForward = { forward = null }, onOpen = { chosen -> forward?.let { onBody(it); forward = null }; onAddress(chosen) }, onRefresh = { refresh++ }, compose = compose)
                        }
                        Box(Modifier.weight(0.6f).fillMaxHeight()) {
                            if (address != null) openThread(address)
                            else PageNote(stringResource(R.string.messages_pick), Modifier.padding(24.dp))
                        }
                    }
                    else -> ListPage(conversations, repository, options, lists, menu, forward, null, onDropForward = { forward = null }, onOpen = { chosen -> forward?.let { onBody(it); forward = null }; onAddress(chosen) }, onRefresh = { refresh++ }, compose = compose)
                }
            }
        },
        detail = { a -> MiniFrame(modifier, ime = true) { openThread(a) } },
    )
}


/** The options of the "⋯" menu: each is a switch (marked when on); [onSims] is told when the SIM choice turns on, to ask for its permission. */
@Composable
private fun optionItems(options: MessagesOptions, onSims: (Boolean) -> Unit): List<AppBarItem> {
    val context = androidx.compose.ui.platform.LocalContext.current
    @Composable fun item(key: MessagesOptions.Key, label: Int) = AppBarItem(if (options.on(key)) "✓" else "○", stringResource(label)) {
        // The lock asks for the lock screen of the phone: without one there is nothing to ask.
        if (key == MessagesOptions.Key.AppLock && !options.on(key) && !com.metrowin.launcher.photos.VaultAuth.available(context)) {
            com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, R.string.mini_lock_none)
            return@AppBarItem
        }
        options.set(key, !options.on(key))
        if (key == MessagesOptions.Key.Sims) onSims(options.on(key))
    }.marked(options.on(key))
    return listOf(
        item(MessagesOptions.Key.Bubbles, R.string.messages_opt_bubbles), item(MessagesOptions.Key.Avatars, R.string.messages_opt_avatars),
        item(MessagesOptions.Key.Live, R.string.messages_opt_live), item(MessagesOptions.Key.Panes, R.string.messages_opt_panes),
        item(MessagesOptions.Key.Quick, R.string.messages_opt_quick), item(MessagesOptions.Key.Delivery, R.string.messages_opt_delivery),
        item(MessagesOptions.Key.Sims, R.string.messages_opt_sims), item(MessagesOptions.Key.Otp, R.string.messages_opt_otp), item(MessagesOptions.Key.Categories, R.string.messages_opt_categories),
        item(MessagesOptions.Key.Block, R.string.messages_opt_block), item(MessagesOptions.Key.Lock, R.string.messages_opt_lock),
        item(MessagesOptions.Key.AppLock, R.string.messages_opt_applock),
    )
}

/** A question with two answers over the page. */
@Composable
private fun Confirm(text: String, yes: String, onYes: () -> Unit, onCancel: () -> Unit) {
    DialogFrame(onCancel) {
        Column(Modifier.padding(20.dp)) {
            MetroText(text, size = 18.sp, weight = FontWeight.Normal)
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetroButton(yes, Modifier.weight(1f).testTag("messages:confirm")) { onYes() }
                MetroButton(stringResource(R.string.messages_cancel), Modifier.weight(1f)) { onCancel() }
            }
        }
    }
}

@Composable
private fun ListPage(
    conversations: List<Conversation>?, repository: SmsRepository, options: MessagesOptions, lists: MessagesLists, menuItems: List<AppBarItem>, forward: String?, current: String?,
    onDropForward: () -> Unit, onOpen: (String) -> Unit, onRefresh: () -> Unit, compose: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isDefault by remember { mutableStateOf(SmsRole.isDefault(context)) }
    val role = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { isDefault = SmsRole.isDefault(context) }
    val roleIntent = remember { SmsRole.requestIntent(context) }
    var composing by remember(forward) { mutableStateOf(forward != null || compose) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val bodyHits by produceState(emptyList<Conversation>(), query) {
        value = if (query.trim().length >= 2) withContext(Dispatchers.IO) { repository.search(query.trim()) } else emptyList()
    }
    // A name matches too, a text matches by what it says.
    val shown = if (query.isBlank()) conversations else (conversations.orEmpty().filter { it.title.contains(query.trim(), ignoreCase = true) } + bodyHits).distinctBy { it.threadId }
    val menu = LocalRowMenu.current
    val swivel = rememberRowSwivel()
    var number by remember { mutableStateOf("") }
    val pager = rememberPagerState { 4 }
    // What the list shows: 0 the conversations, 1 the archived ones, 2 the ones of blocked numbers.
    var view by rememberSaveable { mutableIntStateOf(0) }
    var bump by remember { mutableIntStateOf(0) }
    // The chip of the list that is on (promotions or banks); only with the option on.
    var category by rememberSaveable { mutableStateOf<MessagesCategories.Kind?>(null) }
    val categoriesOn = options.on(MessagesOptions.Key.Categories)
    LaunchedEffect(categoriesOn) { if (!categoriesOn) category = null }
    var showScheduled by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val directory = remember { ContactDirectory(context) }
    val suggestions by produceState(emptyList<DialEntry>(), number, composing) {
        value = if (composing && number.trim().length >= 2) withContext(Dispatchers.IO) { directory.suggest(number.trim()) } else emptyList()
    }
    val blockOn = options.on(MessagesOptions.Key.Block)
    LaunchedEffect(blockOn) { if (!blockOn && view == 2) view = 0 }
    val visible = remember(shown, view, bump) {
        shown?.let { all ->
            when (view) {
                1 -> all.filter { lists.has(MessagesLists.Flag.Archived, it.address) }
                2 -> all.filter { ',' !in it.address && options.isBlocked(it.address, it.snippet) }
                else -> MessagesLogic.pinnedFirst(all.filterNot { lists.has(MessagesLists.Flag.Archived, it.address) }) { lists.has(MessagesLists.Flag.Pinned, it.address) }
            }
        }
    }
    val pageCodes = pager.currentPage == 3
    val codes by produceState<List<CodeMessage>?>(null, conversations, pageCodes) {
        if (pageCodes) value = withContext(Dispatchers.IO) {
            if (options.on(MessagesOptions.Key.PurgeCodes) && SmsRole.isDefault(context)) repository.purgeCodes(DAY_MS)
            repository.codeMessages()
        }
    }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val count = withContext(Dispatchers.IO) {
                val items = repository.allTexts()
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(SmsBackup.encode(items).toByteArray()) } }
                items.size
            }
            note = context.getString(R.string.messages_backup_done, count)
        }
    }
    val loadBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            note = withContext(Dispatchers.IO) {
                val items = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.toString(Charsets.UTF_8) }.getOrNull()?.let(SmsBackup::decode)
                if (items == null) context.getString(R.string.messages_backup_bad)
                else repository.restore(items).let { context.getString(R.string.messages_restore_done, it, items.size - it) }
            }
            onRefresh()
        }
    }
    // The conversations picked with a long press: what is done to them (read, delete, block) is done to all.
    val selected: SnapshotStateList<Long> = rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver(save = { it.toList() }, restore = { it.toMutableStateList() })) { mutableListOf<Long>().toMutableStateList() }
    var asking by remember { mutableStateOf<(() -> Unit)?>(null) }
    var askText by remember { mutableStateOf("") }
    var askYes by remember { mutableStateOf("") }
    val landscape = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    var bannerOpen by rememberSaveable { mutableStateOf(!landscape) }
    BackHandler(enabled = composing || searching || selected.isNotEmpty() || view != 0) {
        if (selected.isNotEmpty()) selected.clear() else if (view != 0) view = 0 else { composing = false; searching = false; query = ""; onDropForward() }
    }
    val avatars = options.on(MessagesOptions.Key.Avatars)
    val hideCodes = options.on(MessagesOptions.Key.HideCodes)
    asking?.let { run -> Confirm(askText, askYes, { asking = null; run() }, { asking = null }) }
    if (showScheduled) {
        val schedule = remember { SmsSchedule(context) }
        var rows by remember { mutableStateOf(schedule.list()) }
        ScheduledDialog(rows, { schedule.remove(it.id); rows = schedule.list() }, { showScheduled = false })
    }
    if (showBackup) BackupDialog({ saveBackup.launch("sms.json") }, { if (isDefault) loadBackup.launch(arrayOf("application/json", "*/*")) else note = context.getString(R.string.messages_restore_need_role) }, { showBackup = false })
    Column(Modifier.fillMaxSize()) {
        PivotHeader(listOf(stringResource(R.string.cat_all), stringResource(R.string.mail_tab_unread), stringResource(R.string.messages_tab_unknown), stringResource(R.string.messages_tab_codes)), pager, Modifier.padding(start = 24.dp, top = 20.dp, bottom = 8.dp))
        Column(Modifier.weight(1f)) {
          Column(Modifier.padding(horizontal = 24.dp)) {
            if (!isDefault && roleIntent != null) {
                if (bannerOpen) {
                    PageNote(stringResource(R.string.messages_default_note), Modifier.metroPress(onClick = { bannerOpen = false }))
                    MetroButton(stringResource(R.string.messages_default_button), Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp).testTag("messages:default")) { role.launch(roleIntent) }
                } else {
                    MetroText(stringResource(R.string.messages_default_button) + " ▾", size = 14.sp, weight = FontWeight.SemiBold, color = LocalAccent.current, modifier = Modifier.metroPress(onClick = { bannerOpen = true }).padding(vertical = 6.dp).testTag("messages:default"))
                }
            }
            note?.let { PageNote(it, Modifier.padding(bottom = 6.dp).metroPress(onClick = { note = null }).testTag("messages:note")) }
            if (composing) {
                MetroTextField(number, { number = it }, stringResource(R.string.messages_to_hint), Modifier.padding(bottom = 6.dp).testTag("messages:to"))
                suggestions.forEach { entry ->
                    MetroText(
                        entry.name + " · " + entry.number, size = 16.sp, weight = FontWeight.Normal, maxLines = 1,
                        modifier = Modifier.fillMaxWidth().testTag("messages:suggest").metroPress(onClick = { composing = false; onOpen(entry.number.filter { it.isDigit() || it == '+' }); number = "" }).padding(vertical = 8.dp),
                    )
                }
                MetroButton(stringResource(R.string.messages_open), Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    val dial = number.filter { it.isDigit() || it == '+' }
                    if (dial.isNotEmpty() && number.none(Char::isLetter)) { composing = false; onOpen(dial); number = "" }
                }
            }
            if (categoriesOn) Row(Modifier.padding(bottom = 6.dp).testTag("messages:chips"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(MessagesCategories.Kind.Promo to R.string.messages_cat_promo, MessagesCategories.Kind.Bank to R.string.messages_cat_bank).forEach { (kind, label) ->
                    val on = category == kind
                    MetroText(
                        stringResource(label), size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1, color = if (on) onAccent() else LocalMetroColors.current.foreground,
                        modifier = Modifier.background(if (on) LocalAccent.current else LocalMetroColors.current.surface).metroPress(onClick = { category = if (on) null else kind }).padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
            if (searching) MetroTextField(query, { query = it }, stringResource(R.string.messages_search), Modifier.padding(bottom = 6.dp).testTag("messages:search"))
            if (view != 0) PageNote(stringResource(if (view == 1) R.string.messages_archived else R.string.messages_blocked_view), Modifier.padding(bottom = 6.dp))
            if (view == 2) {
                BlockRules(options)
                if (isDefault && visible?.isNotEmpty() == true) {
                    val all = visible
                    val deleteAll = stringResource(R.string.messages_delete_all)
                    val ask = stringResource(R.string.messages_delete_confirm, all.size)
                    MetroButton(deleteAll, Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("messages:delete_all")) {
                        askText = ask; askYes = deleteAll
                        asking = { scope.launch { withContext(Dispatchers.IO) { all.forEach { repository.delete(it.threadId) } }; onRefresh() } }
                    }
                }
            }
            if (visible?.isEmpty() == true && pager.currentPage != 3) {
                PageNote(stringResource(R.string.messages_empty), Modifier.testTag("messages:empty"))
                if (view == 0) PageNote(stringResource(R.string.messages_empty_hint), Modifier.padding(top = 4.dp))
            }
          }
            PivotPager(pager, Modifier.fillMaxSize()) { page ->
              if (page == 3) {
                CodesPage(codes) { c -> copyCode(context, c.code) }
              } else {
                val rows = when (page) {
                    1 -> visible.orEmpty().filter { it.unread > 0 }
                    2 -> visible.orEmpty().filter { it.name == null && ',' !in it.address }
                    else -> visible.orEmpty()
                }.let { all -> category?.let { k -> all.filter { MessagesCategories.of(it.address, it.snippet, it.name != null) == k } } ?: all }
                val listState = rememberLazyListState()
                LazyColumn(Modifier.fillMaxSize().pullToRefresh(onRefresh).padding(horizontal = 24.dp).scrollIndicator(listState).testTag("messages:list"), state = listState) {
                    // While the first read is on its way the lines are drawn empty, so the page does not jump.
                    if (shown == null) items(SKELETON_ROWS) { SkeletonRow() }
                    itemsIndexed(rows, key = { _, it -> it.threadId }) { index, item ->
                        val bounds = remember { RowBounds() }
                        val picked = item.threadId in selected
                        ConversationRow(
                            item, repository, avatars, picked || item.address == current, query.trim(),
                            Modifier.featherRow(index).anchor(bounds).swivel(swivel, item.threadId),
                            onClick = { if (selected.isNotEmpty()) { if (picked) selected.remove(item.threadId) else selected.add(item.threadId) } else swivel.open(item.threadId) { onOpen(item.address) } },
                            onLongClick = { if (picked) selected.remove(item.threadId) else selected.add(item.threadId) },
                            pinned = lists.has(MessagesLists.Flag.Pinned, item.address), muted = lists.has(MessagesLists.Flag.Muted, item.address), hideCodes = hideCodes,
                        )
                    }
                }
              }
            }
        }
        val chosen = conversations.orEmpty().filter { it.threadId in selected }
        if (selected.isNotEmpty()) {
            val delete = stringResource(R.string.messages_delete)
            val deleteAsk = stringResource(R.string.messages_delete_confirm, selected.size)
            val allPinned = chosen.all { lists.has(MessagesLists.Flag.Pinned, it.address) }
            val allMuted = chosen.all { lists.has(MessagesLists.Flag.Muted, it.address) }
            val allArchived = chosen.all { lists.has(MessagesLists.Flag.Archived, it.address) }
            fun flag(flag: MessagesLists.Flag, on: Boolean) { chosen.forEach { lists.set(flag, it.address, on) }; selected.clear(); bump++ }
            AppBar(
                buildList {
                    if (isDefault) add(AppBarItem(Mark.Close, delete) { askText = deleteAsk; askYes = delete; asking = { scope.launch { withContext(Dispatchers.IO) { chosen.forEach { repository.delete(it.threadId) } }; selected.clear(); onRefresh() } } })
                    add(AppBarItem(Mark.Check, stringResource(R.string.messages_read)) { scope.launch { withContext(Dispatchers.IO) { chosen.forEach { repository.markRead(it.threadId) } }; selected.clear(); onRefresh() } })
                    add(AppBarItem(Mark.Pin, stringResource(if (allPinned) R.string.messages_unpin else R.string.messages_pin)) { flag(MessagesLists.Flag.Pinned, !allPinned) })
                    if (options.on(MessagesOptions.Key.Block)) {
                        val allBlocked = chosen.all { options.isBlocked(it.address) }
                        add(AppBarItem("⊘", stringResource(if (allBlocked) R.string.messages_unblock else R.string.messages_block)) { chosen.filter { ',' !in it.address }.forEach { options.block(it.address, !allBlocked) }; selected.clear(); bump++ })
                    }
                },
                menu = buildList {
                    add(AppBarItem(Mark.Moon, stringResource(if (allMuted) R.string.messages_unmute else R.string.messages_mute)) { flag(MessagesLists.Flag.Muted, !allMuted) })
                    add(AppBarItem(Mark.Archive, stringResource(if (allArchived) R.string.messages_unarchive else R.string.messages_archive)) { flag(MessagesLists.Flag.Archived, !allArchived) })
                    // One conversation with one person goes on Start as a tile: its name and the number of unread texts, never a word of the texts.
                    chosen.singleOrNull()?.takeIf { ',' !in it.address }?.let { one ->
                        add(AppBarItem(Mark.Home, stringResource(R.string.pin_to_start)) {
                            runCatching { context.startActivity(com.metrowin.launcher.data.StartPin.intent(context, com.metrowin.launcher.data.MiniLink.sms(one.address), one.title)) }
                            selected.clear()
                        })
                    }
                },
            )
        } else {
            val extra = buildList {
                add(AppBarItem(Mark.Archive, stringResource(if (view == 1) R.string.cat_all else R.string.messages_archived)) { view = if (view == 1) 0 else 1 })
                if (blockOn) add(AppBarItem("⊘", stringResource(if (view == 2) R.string.cat_all else R.string.messages_blocked_view)) { view = if (view == 2) 0 else 2 })
                add(AppBarItem(Mark.Clock, stringResource(R.string.messages_scheduled)) { showScheduled = true })
                add(AppBarItem(Mark.Swap, stringResource(R.string.messages_backup)) { showBackup = true })
                val all = conversations.orEmpty()
                if (isDefault && all.isNotEmpty()) {
                    val deleteAll = stringResource(R.string.messages_delete_all)
                    val ask = stringResource(R.string.messages_delete_confirm, all.size)
                    add(AppBarItem(Mark.Trash, deleteAll) {
                        askText = ask; askYes = deleteAll
                        asking = { scope.launch { withContext(Dispatchers.IO) { all.forEach { repository.delete(it.threadId) } }; onRefresh() } }
                    })
                }
            }
            AppBar(
                listOf(
                    AppBarItem(Mark.Add, stringResource(R.string.messages_new)) { composing = !composing },
                    AppBarItem(Mark.Search, stringResource(R.string.messages_search)) { searching = !searching; if (!searching) query = "" },
                    AppBarItem(Mark.Refresh, stringResource(R.string.messages_refresh), onRefresh),
                ),
                menu = extra + menuItems,
            )
        }
    }
}

private const val DAY_MS = 24 * 60 * 60 * 1000L

private const val SKELETON_ROWS = 6

@Composable
private fun SkeletonRow() {
    val colors = LocalMetroColors.current
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth(0.5f).height(22.dp).background(colors.subtle.copy(alpha = 0.18f)))
        Box(Modifier.fillMaxWidth(0.8f).height(14.dp).background(colors.subtle.copy(alpha = 0.12f)))
    }
}

/** The face of a conversation: the photo of the contact when the phone has one, else its first letter (a number is a hash). */
@Composable
private fun Avatar(name: String, photo: String?, repository: SmsRepository, size: Dp) {
    val accent = LocalAccent.current
    val shape = if (LocalStyle.current.isClassic) RectangleShape else CircleShape
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, photo) { value = photo?.let { withContext(Dispatchers.IO) { repository.picture(it.toUri(), 160) } } }
    Box(Modifier.size(size).clip(shape).background(accent), contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: MetroText(name.firstOrNull { it.isLetter() }?.uppercase() ?: "#", size = (size.value * 0.5f).sp, weight = FontWeight.SemiBold, color = onAccent(), maxLines = 1)
    }
}

@Composable
private fun ConversationRow(
    item: Conversation, repository: SmsRepository, avatars: Boolean, lit: Boolean, query: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, onLongClick: (() -> Unit)? = null,
    pinned: Boolean = false, muted: Boolean = false, hideCodes: Boolean = false,
) {
    val colors = LocalMetroColors.current
    Row(
        modifier.fillMaxWidth().continuumFrom().testTag("messages:thread").then(if (lit) Modifier.background(LocalAccent.current.copy(alpha = 0.25f)) else Modifier)
            .then(if (onClick != null) Modifier.metroPress(onClick = onClick, onLongClick = onLongClick) else Modifier).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (avatars) {
            Avatar(item.title, item.photo, repository, 48.dp)
            Box(Modifier.size(10.dp))
        }
        Column(Modifier.weight(1f)) {
            MetroText((if (pinned) "▲ " else "") + item.title + (if (muted) " ◌" else ""), size = 22.sp, weight = if (item.unread > 0) FontWeight.SemiBold else FontWeight.Light, maxLines = 1, highlight = query)
            MetroText(if (hideCodes) MessagesLogic.maskCodes(item.snippet) else item.snippet, size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 2, highlight = query)
        }
        Column(horizontalAlignment = Alignment.End) {
            MetroText(whenText(item.date), size = 12.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
            if (item.unread > 0) {
                Box(Modifier.padding(top = 2.dp).heightIn(min = 22.dp).widthIn(min = 22.dp).clip(CircleShape).background(LocalAccent.current).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    MetroText(item.unread.toString(), size = 13.sp, weight = FontWeight.SemiBold, color = onAccent(), maxLines = 1)
                }
            }
        }
    }
}

/** What the box of a conversation shows of the text: the characters left in the part it ends, and the number of messages it will take. */
private fun counter(text: String): String? = if (text.length < 100) null else MessagesLogic.parts(text).let { (n, left) -> "$left / $n" }

@Composable
private fun ThreadPage(
    address: String, prefill: String, onBody: (String) -> Unit, repository: SmsRepository, options: MessagesOptions, lists: MessagesLists, menuItems: List<AppBarItem>,
    conversations: List<Conversation>, onChanged: () -> Unit, onForward: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val classic = LocalStyle.current.isClassic
    val rich = options.on(MessagesOptions.Key.Bubbles)
    val thread = repository.threadOf(address, conversations)
    var version by remember { mutableIntStateOf(0) }
    // The newest messages first; more are read when the top of the conversation is reached.
    var limit by rememberSaveable(address) { mutableIntStateOf(PAGE) }
    val messages by produceState(emptyList<Sms>(), thread, version, limit) {
        value = withContext(Dispatchers.IO) { repository.messages(thread?.threadId ?: -1, limit, address) }
    }
    val ordered = remember(messages) { messages.sortedByDescending { it.date } }
    var text by rememberSaveable(address) { mutableStateOf(prefill) }
    LaunchedEffect(address) { if (text.isEmpty()) text = withContext(Dispatchers.IO) { repository.draft(address) } }
    var failed by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    // One file goes with a message (a picture, a document); it is read and made to fit as soon as it is picked, so the preview is what is sent.
    var attachment by remember { mutableStateOf<MmsAttachment?>(null) }
    var attachNote by remember { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf<android.net.Uri?>(null) }
    var deleting by remember { mutableStateOf<Sms?>(null) }
    var details by remember { mutableStateOf<Sms?>(null) }
    var sheet by remember { mutableStateOf(false) }
    var finding by rememberSaveable(address) { mutableStateOf(false) }
    var found by rememberSaveable(address) { mutableStateOf("") }
    var hit by remember { mutableIntStateOf(0) }
    // The bubbles picked to be copied, forwarded, shared or deleted together (each by its key).
    val picks = remember(address) { mutableStateListOf<String>() }
    var deletingPicks by remember { mutableStateOf(false) }
    // A text that waits the few seconds in which it can still be taken back, and the seconds left.
    var undo by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var undoLeft by remember { mutableIntStateOf(0) }
    var exporting by remember { mutableStateOf<String?>(null) }
    val schedule = remember { SmsSchedule(context) }
    val listState = rememberLazyListState()
    val hits = remember(ordered, found) { MessagesLogic.matches(ordered, found) }
    LaunchedEffect(found) { hit = 0 }
    LaunchedEffect(hits, hit) { hits.getOrNull(hit)?.let { listState.animateScrollToItem(it) } }
    val stateLabels = stateLabels()
    // Two SIMs: the one picked in this conversation, else the one kept for the contact, else the default for texts, else the user is asked.
    // The permission to read the SIMs is asked once, and only on a phone built for two.
    var phoneOk by remember { mutableStateOf(LivePermissions.isGranted(context, android.Manifest.permission.READ_PHONE_STATE)) }
    val askPhone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> phoneOk = ok; if (!ok) options.set(MessagesOptions.Key.Sims, false) }
    LaunchedEffect(Unit) {
        @Suppress("DEPRECATION")
        val dual = context.getSystemService(android.telephony.TelephonyManager::class.java)?.phoneCount.let { it != null && it > 1 }
        if (dual && options.on(MessagesOptions.Key.Sims) && !phoneOk) askPhone.launch(android.Manifest.permission.READ_PHONE_STATE)
    }
    val simPrefs = remember { SimPrefs(context) }
    val sims by produceState(emptyList<SimInfo>(), options.on(MessagesOptions.Key.Sims), phoneOk) { value = if (options.on(MessagesOptions.Key.Sims)) withContext(Dispatchers.IO) { SimReader.read(context) } else emptyList() }
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    var choosing by remember { mutableStateOf<String?>(null) }
    val choice: SimChoice = picked?.let { slot -> sims.firstOrNull { it.slot == slot }?.let { SimChoice.Use(it) } }
        ?: SimRouting.choose(sims, simPrefs.forContact(SimUse.Sms, address), simPrefs.default(SimUse.Sms))
    val sub = (choice as? SimChoice.Use)?.sim?.subId ?: -1
    val report = options.on(MessagesOptions.Key.Delivery)
    fun attach(uri: android.net.Uri) {
        scope.launch {
            val max = MmsLimits.max(sub)
            val outcome = withContext(Dispatchers.IO) { MmsPrepare.read(context, uri, MmsLimits.budget(max, text.toByteArray().size)) }
            attachNote = when (outcome) {
                is MmsPrepare.Result.Ready -> { attachment = outcome.attachment; null }
                MmsPrepare.Result.TooBig -> context.getString(R.string.messages_attach_big, android.text.format.Formatter.formatShortFileSize(context, max.toLong()))
                MmsPrepare.Result.Unreadable -> context.getString(R.string.messages_attach_unreadable)
            }
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) attach(uri) }
    // The position and a contact go into the box as text: the user reads it and sends it (nothing is sent by itself).
    fun findHere() {
        attachNote = context.getString(R.string.messages_location_wait)
        whereAmI(context) { here ->
            attachNote = if (here == null) context.getString(R.string.messages_location_none) else null
            here?.let { text = addTo(text, com.metrowin.launcher.maps.Geo.osmLink(it.latitude, it.longitude)) }
        }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) findHere() else attachNote = context.getString(R.string.messages_location_denied)
    }
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val row = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && row != null) scope.launch {
            val card = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.query(row, arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) "${c.getString(0).orEmpty()}: ${c.getString(1).orEmpty()}" else null }
                }.getOrNull()
            }
            if (card == null) attachNote = context.getString(R.string.messages_contact_none) else text = addTo(text, card)
        }
    }
    val menu = LocalRowMenu.current
    val retryText = stringResource(R.string.messages_retry)
    val copyText = stringResource(R.string.messages_copy)
    val forwardText = stringResource(R.string.messages_forward)
    val eventText = stringResource(R.string.messages_to_event)
    val deleteText = stringResource(R.string.messages_delete_message)
    val detailsText = stringResource(R.string.messages_details)
    val selectText = stringResource(R.string.messages_select)
    val shareText = stringResource(R.string.messages_share)
    val youText = stringResource(R.string.messages_you)
    val findPrev = stringResource(R.string.messages_find_prev)
    val findNext = stringResource(R.string.messages_find_next)
    val isDefault = remember { SmsRole.isDefault(context) }
    val unread = thread?.unread ?: 0
    LaunchedEffect(thread?.threadId, unread) {
        thread?.let {
            if (unread > 0 || it.threadId > 0) withContext(Dispatchers.IO) { repository.markRead(it.threadId) }
            SmsReceiver.cancel(context, address)
        }
    }
    // The draft is kept when the screen goes away, and when the app goes to the background (the process can be ended there).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { repository.saveDraft(address, text) }
    DisposableEffect(address) { onDispose { repository.saveDraft(address, text); onBody("") } }
    val contact by produceState<Pair<String, String?>?>(null, address) { value = withContext(Dispatchers.IO) { repository.contactOf(address) } }
    val title = thread?.title ?: contact?.first ?: address
    deleting?.let { sms -> Confirm(stringResource(R.string.messages_delete_message_confirm), deleteText, { deleting = null; scope.launch { withContext(Dispatchers.IO) { repository.delete(sms) }; version++; onChanged() } }, { deleting = null }) }
    BackHandler(enabled = viewing != null) { viewing = null }
    BackHandler(enabled = picks.isNotEmpty() && viewing == null) { picks.clear() }
    details?.let { DetailsDialog(it, sims) { details = null } }
    if (deletingPicks) {
        val doomed = ordered.filter { "${it.mms}:${it.id}:${it.date}" in picks && it.id > 0 }
        Confirm(stringResource(R.string.messages_delete_picks_confirm, doomed.size), deleteText, { deletingPicks = false; picks.clear(); scope.launch { withContext(Dispatchers.IO) { doomed.forEach { repository.delete(it) } }; version++; onChanged() } }, { deletingPicks = false })
    }
    // What is waiting to be sent goes after the seconds that can take it back; leaving the conversation drops it (the text stays as a draft).
    undo?.let { (waiting, subId) ->
        LaunchedEffect(waiting, subId) {
            for (left in MessagesLogic.UNDO_SECONDS downTo 1) { undoLeft = left; kotlinx.coroutines.delay(1000) }
            undo = null
            val file = attachment
            val ok = withContext(Dispatchers.IO) { if (file != null) repository.sendMms(address, waiting, file, subId) else repository.send(address, waiting, subId, report) }
            failed = !ok
            if (ok) { text = ""; attachment = null; version++; onChanged() }
        }
    }
    val saveExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val body = exporting
        exporting = null
        if (uri != null && body != null) scope.launch(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(body.toByteArray()) } } }
    }
    suspend fun transcriptText(): String = withContext(Dispatchers.IO) {
        val stamp = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
        MessagesLogic.transcript(repository.messages(thread?.threadId ?: -1, 0, address), youText, { s -> if (',' in address) s.sender?.let { repository.nameOf(it) ?: it } ?: title else title }) { stamp.format(Date(it)) }
    }
    if (sheet) {
        val isGroup = ',' in address
        val pinned = lists.has(MessagesLists.Flag.Pinned, address)
        val muted = lists.has(MessagesLists.Flag.Muted, address)
        val archived = lists.has(MessagesLists.Flag.Archived, address)
        fun flag(f: MessagesLists.Flag, on: Boolean) { lists.set(f, address, on); onChanged() }
        ActionSheet(
            buildList {
                add(SheetAction(stringResource(R.string.messages_find)) { finding = true })
                if (!isGroup) {
                    add(SheetAction(stringResource(R.string.messages_send_location)) {
                        val fine = LivePermissions.isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION) || LivePermissions.isGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
                        if (fine) findHere() else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    })
                    add(SheetAction(stringResource(R.string.messages_share_contact)) {
                        runCatching { pickContact.launch(Intent(context, com.metrowin.launcher.people.PeoplePickActivity::class.java).setAction(Intent.ACTION_PICK).setType("vnd.android.cursor.item/phone_v2")) }
                    })
                    add(SheetAction(stringResource(R.string.messages_title_call)) { DialerRole.call(context, address, false, (choice as? SimChoice.Use)?.sim?.handle) })
                    add(SheetAction(stringResource(R.string.messages_title_card)) { runCatching { context.startActivity(Intent(context, PeopleActivity::class.java).putExtra(PeopleActivity.EXTRA_NUMBER, address)) } })
                    if (contact == null) add(SheetAction(stringResource(R.string.messages_title_add)) {
                        runCatching { context.startActivity(Intent(android.provider.ContactsContract.Intents.Insert.ACTION).setType(android.provider.ContactsContract.RawContacts.CONTENT_TYPE).putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, address)) }
                    })
                }
                add(SheetAction(stringResource(if (pinned) R.string.messages_unpin else R.string.messages_pin)) { flag(MessagesLists.Flag.Pinned, !pinned) })
                add(SheetAction(stringResource(if (muted) R.string.messages_unmute else R.string.messages_mute)) { flag(MessagesLists.Flag.Muted, !muted) })
                add(SheetAction(stringResource(if (archived) R.string.messages_unarchive else R.string.messages_archive)) { flag(MessagesLists.Flag.Archived, !archived) })
                add(SheetAction(stringResource(R.string.messages_export_save)) { scope.launch { exporting = transcriptText(); saveExport.launch("sms-${title.filter { it.isLetterOrDigit() }.ifEmpty { "chat" }}.txt") } })
                add(SheetAction(stringResource(R.string.messages_export_share)) {
                    scope.launch {
                        val body = transcriptText()
                        runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body).putExtra(Intent.EXTRA_SUBJECT, title), null)) }
                    }
                })
            },
            { sheet = false },
        )
    }
    // A very wide tablet has a third column: who it is and the pictures sent to each other.
    val third = com.metrowin.launcher.data.TabletOptions.on && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= THIRD_COLUMN_DP
    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).fillMaxSize()) {
        // A name that is not a number (a bank, a shop) cannot be called.
        val call: (() -> Unit)? = if (',' in address || PhoneCalls.clean(address).length < 3 || address.any { it.isLetter() }) null
            else ({ DialerRole.call(context, address, false, (choice as? SimChoice.Use)?.sim?.handle) })
        ThreadTitle(title, classic, if (options.on(MessagesOptions.Key.Avatars)) contact?.second ?: "" else null, repository, call) { sheet = true }
        if (finding) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { MetroTextField(found, { found = it }, stringResource(R.string.messages_find), Modifier.testTag("messages:find")) }
                MetroText(if (hits.isEmpty()) "0" else "${hit + 1} / ${hits.size}", size = 12.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(horizontal = 6.dp))
                MetroText("▲", size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.semantics { contentDescription = findPrev }.metroPress(onClick = { if (hits.isNotEmpty()) hit = (hit + 1) % hits.size }).padding(8.dp))
                MetroText("▼", size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.semantics { contentDescription = findNext }.metroPress(onClick = { if (hits.isNotEmpty()) hit = (hit - 1 + hits.size) % hits.size }).padding(8.dp))
                MetroText("✕", size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.describe(stringResource(R.string.a11y_close_search)).metroPress(onClick = { finding = false; found = "" }).padding(8.dp))
            }
        }
        val group = ',' in address
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp).testTag("messages:bubbles"), state = listState, reverseLayout = true, verticalArrangement = Arrangement.spacedBy(if (rich) 2.dp else 6.dp)) {
            itemsIndexed(ordered, key = { _, it -> "${it.mms}:${it.id}:${it.date}" }) { index, sms ->
                val bounds = remember { RowBounds() }
                val older = ordered.getOrNull(index + 1)
                val newer = ordered.getOrNull(index - 1)
                val firstOfDay = rich && (older == null || MessagesLogic.day(older.date) != MessagesLogic.day(sms.date))
                val startsRun = !rich || !MessagesLogic.continues(older, sms)
                val endsRun = !rich || !MessagesLogic.continues(sms, newer ?: sms.copy(outgoing = !sms.outgoing))
                val pickKey = "${sms.mms}:${sms.id}:${sms.date}"
                val picked = pickKey in picks
                val lit = picked || (hits.isNotEmpty() && hits.getOrNull(hit) == index)
                fun toggle() { if (picked) picks.remove(pickKey) else picks.add(pickKey) }
                val actions = buildList {
                    if (sms.failed && !sms.mms) add(MenuAction(retryText) { scope.launch { failed = !withContext(Dispatchers.IO) { repository.retry(address, sms, sub, report) }; version++; onChanged() } })
                    if (sms.body.isNotEmpty()) {
                        add(MenuAction(copyText) { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("sms", sms.body)) })
                        add(MenuAction(forwardText) { onForward(sms.body) })
                        add(MenuAction(eventText) {
                            // The first line is the title of the event, the whole text its notes.
                            val title = sms.body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(80)
                            // A date or an hour said in it fills the form in; with none, the form opens on the next hour.
                            val said = com.metrowin.launcher.data.DateInText.find(sms.body, System.currentTimeMillis())
                            runCatching {
                                if (said != null) context.startActivity(com.metrowin.launcher.data.DateInText.intent(context, said, title, sms.body)) else context.startActivity(
                                    Intent(context, com.metrowin.launcher.calendar.CalendarActivity::class.java)
                                        .putExtra(com.metrowin.launcher.calendar.CalendarActivity.EXTRA_NEW_TITLE, title)
                                        .putExtra(com.metrowin.launcher.calendar.CalendarActivity.EXTRA_NEW_NOTE, sms.body.trim()),
                                )
                            }
                        })
                    }
                    add(MenuAction(selectText) { picks.add(pickKey) })
                    add(MenuAction(detailsText) { details = sms })
                    if (isDefault && sms.id > 0) add(MenuAction(deleteText) { deleting = sms })
                }
                // A screen reader hears who wrote it, when, what it says and how it went, and gets the actions of the long press as actions.
                val spokenWho = if (sms.outgoing) youText else (if (group) sms.sender?.let { repository.nameOf(it) ?: it } else null) ?: title
                val spokenState = if (sms.outgoing) stateLabels[MessagesLogic.state(sms)] else if (sms.pending) stateLabels[MessagesLogic.State.Pending] else null
                val spokenText = MessagesLogic.spoken(spokenWho, DateFormat.getTimeFormat(context).format(Date(sms.date)), sms.body, spokenState)
                Column(
                    Modifier.featherRow(index).then(if (LocalReduceMotion.current) Modifier else metroItem()).padding(top = if (rich && startsRun) 6.dp else 0.dp)
                        .semantics(mergeDescendants = true) { contentDescription = spokenText; customActions = actions.map { a -> CustomAccessibilityAction(a.label) { a.onClick(); true } } },
                ) {
                    if (firstOfDay) DayHeader(sms.date)
                    BubbleRow(
                        sms, repository, rich, endsRun, if (group && !sms.outgoing && startsRun) sms.sender else null, Modifier.anchor(bounds),
                        onOpenPicture = { viewing = it },
                        lit = lit, find = found,
                        onFixed = {
                            when {
                                picks.isNotEmpty() -> toggle()
                                sms.failed && !sms.mms -> scope.launch { failed = !withContext(Dispatchers.IO) { repository.retry(address, sms, sub, report) }; version++; onChanged() }
                                sms.pending -> scope.launch { withContext(Dispatchers.IO) { repository.redownload(sms.id) } }
                            }
                        },
                    ) {
                        if (picks.isNotEmpty()) toggle() else menu.show(bounds, actions) { BubbleRow(sms, repository, rich, true, null, onOpenPicture = {}, onFixed = {}) }
                    }
                }
            }
            // The top of the list is the oldest message read so far: reaching it reads the next page.
            if (ordered.size >= limit) item(key = "more") { LaunchedEffect(limit) { limit += PAGE } }
        }
        if (failed) PageNote(stringResource(if (attachment != null) R.string.messages_attach_failed else R.string.messages_failed), Modifier.padding(horizontal = 24.dp))
        attachNote?.let { PageNote(it, Modifier.padding(horizontal = 24.dp)) }
        // The bubbles picked: what is done to them is done to all.
        if (picks.isNotEmpty()) {
            val chosen = ordered.filter { "${it.mms}:${it.id}:${it.date}" in picks }
            val asText = { MessagesLogic.transcript(chosen, youText, { s -> if (group) s.sender?.let { repository.nameOf(it) ?: it } ?: title else title }) { DateUtils.formatDateTime(context, it, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL) } }
            MetroText(stringResource(R.string.messages_selected, picks.size), size = 12.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(horizontal = 24.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("messages:picks"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetroButton(copyText, Modifier.weight(1f)) { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("sms", asText())); picks.clear() }
                MetroButton(forwardText, Modifier.weight(1f)) { onForward(asText()); picks.clear() }
                MetroButton(shareText, Modifier.weight(1f)) {
                    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, asText()), null)) }
                    picks.clear()
                }
                if (isDefault && chosen.any { it.id > 0 }) MetroButton(deleteText, Modifier.weight(1f)) { deletingPicks = true }
            }
        }
        // A group is read here: writing to it is a multimedia message, which this app does not send.
        if (',' !in address && picks.isEmpty()) {
            fun deliver(body: String, subId: Int) {
                if (body.isEmpty() && attachment == null || sending) return
                sending = true
                scope.launch {
                    val file = attachment
                    val ok = withContext(Dispatchers.IO) { if (file != null) repository.sendMms(address, body, file, subId) else repository.send(address, body, subId, report) }
                    sending = false
                    failed = !ok
                    if (ok) { text = ""; attachment = null; version++; onChanged() }
                }
            }
            // Two SIMs and no SIM said for this contact: the text waits for the answer, then goes.
            fun send() {
                val body = text.trim()
                if (body.isEmpty() && attachment == null || sending || undo != null) return
                if (choice == SimChoice.Ask) choosing = body else if (options.on(MessagesOptions.Key.Undo)) undo = body to sub else deliver(body, sub)
            }
            choosing?.let { body ->
                SimPickDialog(
                    SimUse.Sms, sims, SimRouting.key(address).isNotEmpty(),
                    { sim, keep ->
                        choosing = null
                        picked = sim.slot
                        if (keep) simPrefs.setForContact(SimUse.Sms, address, sim.slot)
                        if (options.on(MessagesOptions.Key.Undo)) undo = body to sim.subId else deliver(body, sim.subId)
                    },
                    { choosing = null },
                )
            }
            attachment?.let { file -> AttachmentPreview(file) { attachment = null } }
            undo?.let {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp).testTag("messages:undo"), verticalAlignment = Alignment.CenterVertically) {
                    MetroText(stringResource(R.string.messages_undo_sending, undoLeft), size = 14.sp, weight = FontWeight.Normal, modifier = Modifier.weight(1f))
                    MetroText(stringResource(R.string.messages_undo), size = 14.sp, weight = FontWeight.SemiBold, color = LocalAccent.current, modifier = Modifier.metroPress(onClick = { undo = null }).padding(8.dp).testTag("messages:undo:cancel"))
                }
            }
            if (options.on(MessagesOptions.Key.Quick)) QuickReplies { text = if (text.isBlank()) it else "${text.trimEnd()} $it" }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Box(Modifier.heightIn(max = 140.dp)) { MetroTextField(
                        text, { text = it }, stringResource(R.string.messages_hint),
                        // A keyboard on a tablet: Enter sends, Shift and Enter start a new line.
                        Modifier.testTag("messages:field").onPreviewKeyEvent { e ->
                            val send = com.metrowin.launcher.data.TabletOptions.on && e.key == Key.Enter && !e.isShiftPressed
                            if (send && e.type == KeyEventType.KeyDown) send()
                            send
                        },
                        singleLine = false,
                    ) }
                    counter(text)?.let { MetroText(it, size = 11.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(start = 4.dp, top = 2.dp)) }
                }
                if (sims.size > 1) {
                    // The SIM that will send; a tap asks again and changes it for this conversation (the question also offers to keep it for the contact).
                    MetroText(
                        (choice as? SimChoice.Use)?.sim?.label ?: stringResource(R.string.sim_choose), size = 12.sp, weight = FontWeight.SemiBold, maxLines = 1,
                        modifier = Modifier.padding(start = 8.dp).testTag("messages:sim").metroPress(onClick = { choosing = "" }).padding(8.dp),
                    )
                }
                MetroText(
                    stringResource(R.string.messages_schedule), size = 12.sp, weight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp).testTag("messages:schedule").metroPress(onClick = {
                        val body = text.trim()
                        if (body.isNotEmpty() && attachment == null) pickMoment(context) { at ->
                            if (at <= System.currentTimeMillis()) attachNote = context.getString(R.string.messages_schedule_past)
                            else {
                                schedule.add(address, body, sub, at)
                                text = ""
                                attachNote = context.getString(R.string.messages_schedule_done, DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL))
                            }
                        }
                    }).padding(8.dp),
                )
                MetroText(
                    stringResource(R.string.messages_attach), size = 12.sp, weight = FontWeight.SemiBold, maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp).testTag("messages:attach").metroPress(onClick = { attachNote = null; pickFile.launch(arrayOf("*/*")) }).padding(8.dp),
                )
                if (!classic) MetroButton(stringResource(R.string.messages_send), Modifier.padding(start = 8.dp).testTag("messages:send"), onClick = ::send)
            }
            // In Windows Phone sending is a button of the application bar, an arrow.
            if (classic) AppBar(listOf(AppBarItem(Mark.Arrow, stringResource(R.string.messages_send), ::send).icon(Mark.Arrow).primary()), menu = menuItems)
        }
    }
    if (third) LazyColumn(Modifier.width(240.dp).fillMaxSize().padding(horizontal = 12.dp).testTag("messages:details"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { MetroText(title, size = 22.sp, maxLines = 2, modifier = Modifier.padding(top = 12.dp)); MetroText(address, size = 13.sp, color = LocalMetroColors.current.subtle) }
        item { MetroButton(stringResource(R.string.messages_title_card), Modifier.fillMaxWidth()) { runCatching { context.startActivity(Intent(context, PeopleActivity::class.java).putExtra(PeopleActivity.EXTRA_NUMBER, address)) } } }
        items(ordered.mapNotNull { it.image }) { picture -> Picture(picture, repository, { viewing = it }, null) }
    }
    }
    viewing?.let { PictureViewer(it, repository) { viewing = null } }
    }
}

private const val PAGE = 100

@Composable
private fun QuickReplies(onPick: (String) -> Unit) {
    val classic = LocalStyle.current.isClassic
    val replies = listOf(R.string.messages_quick_1, R.string.messages_quick_2, R.string.messages_quick_3, R.string.messages_quick_4).map { stringResource(it) }
    androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(replies) { r ->
            // Windows Phone: the same outlined button as everywhere.
            if (classic) MetroButton(r) { onPick(r) }
            else MetroText(r, size = 14.sp, weight = FontWeight.Normal, maxLines = 1, modifier = Modifier.background(LocalMetroColors.current.surface).metroPress(onClick = { onPick(r) }).padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

/** The title of a conversation; the face of the contact is beside it when [photo] is not null (empty for the initial). */
@Composable
private fun ThreadTitle(title: String, classic: Boolean, photo: String?, repository: SmsRepository, onCall: (() -> Unit)?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().metroPress(onClick = onClick).padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 8.dp).testTag("messages:title"), verticalAlignment = Alignment.CenterVertically) {
        if (photo != null) {
            Avatar(title, photo.ifEmpty { null }, repository, 44.dp)
            Box(Modifier.size(12.dp))
        }
        if (classic) {
            // The page title of Windows Phone: the name of the app in small capitals, and the title lowercase and large under it.
            Column(Modifier.weight(1f)) {
                AppTitleLine()
                MetroText(title.lowercase(Locale.getDefault()), Modifier.continuumTo(), size = 40.sp, maxLines = 1)
            }
        } else {
            MetroText(title, Modifier.weight(1f), size = 30.sp, maxLines = 1)
        }
        if (onCall != null) MetroButton(stringResource(R.string.messages_title_call), Modifier.padding(start = 8.dp).testTag("messages:call"), onClick = onCall)
    }
}

@Composable
private fun DayHeader(millis: Long) {
    val context = LocalContext.current
    val today = MessagesLogic.day(System.currentTimeMillis())
    val day = MessagesLogic.day(millis)
    val text = when (day) {
        today -> stringResource(R.string.live_today)
        today.minusDays(1) -> stringResource(R.string.messages_yesterday)
        else -> DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL)
    }
    MetroText(text, size = 12.sp, weight = FontWeight.SemiBold, color = LocalMetroColors.current.subtle, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp))
}

/** The bubble of Windows Phone: square corners and a small tail under the side of whoever wrote it. */
private class BubbleShape(private val outgoing: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val tail = with(density) { TAIL.toPx() }
        val inset = with(density) { 10.dp.toPx() }
        val body = size.height - tail
        val path = Path().apply {
            addRect(Rect(0f, 0f, size.width, body))
            val edge = if (outgoing) size.width - inset else inset
            val toward = if (outgoing) -tail else tail
            moveTo(edge + toward, body)
            lineTo(edge, body)
            lineTo(edge, body + tail)
            close()
        }
        return Outline.Generic(path)
    }

    companion object {
        val TAIL = 8.dp
    }
}

/**
 * One bubble of a conversation, on the side it belongs to; a long press (when [onLongClick] is given) opens its menu. In the rich look
 * ([rich]) the width follows the screen, the time shows once under the last bubble of a run, the look follows the style, links open,
 * and [sender] names who wrote in a group. A failed message is red and a tap tries again; one to download says so and a tap fetches it ([onFixed]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BubbleRow(
    sms: Sms, repository: SmsRepository, rich: Boolean, showTime: Boolean, sender: String?, modifier: Modifier = Modifier,
    onOpenPicture: (android.net.Uri) -> Unit, onFixed: () -> Unit, lit: Boolean = false, find: String = "", onLongClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val style = LocalStyle.current
    val classic = style.isClassic
    val ink = onAccent()
    val width = if (rich) (LocalConfiguration.current.screenWidthDp * 0.8f).coerceIn(240f, 520f).dp else 280.dp
    val fill = if (sms.failed) FAILED_RED else if (sms.outgoing) accent else colors.surface
    val textColor = if (sms.failed) Color.White else if (sms.outgoing) ink else colors.foreground
    val faint = if (sms.failed) Color.White.copy(alpha = 0.85f) else if (sms.outgoing) ink.copy(alpha = 0.75f) else colors.subtle
    val shape: Shape = when {
        classic || !rich -> if (classic) BubbleShape(sms.outgoing) else RectangleShape
        sms.outgoing -> RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
        else -> RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
    }
    val tail = if (classic) BubbleShape.TAIL else 0.dp
    val time = if (rich) DateFormat.getTimeFormat(context).format(Date(sms.date)) else whenText(sms.date)
    val state = when {
        sms.failed -> stringResource(if (sms.mms) R.string.messages_attach_failed else R.string.messages_failed)
        sms.pending -> stringResource(R.string.messages_mms_pending)
        else -> time + if (sms.delivered) " ✓" else ""
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = if (sms.outgoing) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier.widthIn(max = width).background(fill, shape).then(if (lit) Modifier.border(2.dp, colors.foreground, shape) else Modifier)
                .then(if (onLongClick != null) Modifier.metroPress(onClick = { onFixed() }, onLongClick = onLongClick) else Modifier)
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp + tail),
        ) {
            sender?.let {
                // The contact is looked up off the main thread; the number shows until it is found.
                val who by produceState(it, it) { value = withContext(Dispatchers.IO) { repository.nameOf(it) } ?: it }
                MetroText(who, size = 12.sp, weight = FontWeight.SemiBold, color = textColor, maxLines = 1)
            }
            sms.image?.let { Picture(it, repository, onOpenPicture, onLongClick) }
            if (sms.pending) MetroText(stringResource(R.string.messages_mms_download), size = 16.sp, weight = FontWeight.Normal, color = textColor)
            sms.attachment?.let { MetroText(stringResource(R.string.messages_attachment, it), size = 14.sp, weight = FontWeight.Normal, color = textColor) }
            if (sms.body.isNotBlank()) BubbleText(sms.body, textColor, rich, find)
            if (showTime || sms.failed || sms.pending || !rich) MetroText(state, size = 11.sp, weight = FontWeight.Normal, color = faint)
            if (sms.failed && !sms.mms) MetroText(stringResource(R.string.messages_retry), size = 12.sp, weight = FontWeight.SemiBold, color = textColor, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** The text of a bubble; with [links] the web addresses, e-mails and numbers in it open. */
@Composable
private fun BubbleText(text: String, color: Color, links: Boolean, find: String = "") {
    val context = LocalContext.current
    val style = LocalStyle.current
    val found = remember(text, links) { if (links) MessagesLogic.links(text) else emptyList() }
    if (found.isEmpty()) {
        MetroText(text, size = 18.sp, weight = FontWeight.Normal, color = color, highlight = find.trim())
        return
    }
    val marks = remember(text, find) { MessagesLogic.findRanges(text, find) }
    val annotated = remember(text, found, marks) {
        buildAnnotatedString {
            append(text)
            marks.forEach { addStyle(SpanStyle(fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline), it.first, it.last + 1) }
            found.forEach { l ->
                addLink(
                    LinkAnnotation.Clickable(l.url, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline))) {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, l.url.toUri())) }
                    },
                    l.start, l.end,
                )
            }
        }
    }
    BasicText(annotated, style = TextStyle(color = color, fontSize = 18.sp, fontWeight = style.weight(FontWeight.Normal), fontFamily = style.font))
}

/** The file that goes with the message, before it is sent: a small picture or its name, how big it is, and a cross that takes it away. */
@Composable
private fun AttachmentPreview(file: MmsAttachment, onRemove: () -> Unit) {
    val context = LocalContext.current
    val thumb = remember(file) {
        if (file.type.startsWith("image/")) runCatching {
            android.graphics.BitmapFactory.decodeByteArray(file.data, 0, file.data.size, android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })?.asImageBitmap()
        }.getOrNull() else null
    }
    val removeText = stringResource(R.string.messages_attach_remove)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("messages:preview"), verticalAlignment = Alignment.CenterVertically) {
        thumb?.let { Image(it, stringResource(R.string.messages_image), Modifier.size(56.dp), contentScale = ContentScale.Crop) }
        Column(Modifier.weight(1f).padding(start = if (thumb != null) 8.dp else 0.dp)) {
            MetroText(file.name, size = 14.sp, weight = FontWeight.SemiBold, maxLines = 1)
            MetroText("${file.type} · ${android.text.format.Formatter.formatShortFileSize(context, file.data.size.toLong())}", size = 11.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 1)
        }
        MetroText("✕", size = 18.sp, weight = FontWeight.SemiBold, modifier = Modifier.semantics { contentDescription = removeText }.metroPress(onClick = onRemove).padding(8.dp))
    }
}

/** A picture of a multimedia message, read down to the size of a bubble; its place has the proportions of the picture from the start. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Picture(uri: android.net.Uri, repository: SmsRepository, onOpen: (android.net.Uri) -> Unit, onLongClick: (() -> Unit)?) {
    val size by produceState<Pair<Int, Int>?>(null, uri) { value = withContext(Dispatchers.IO) { repository.pictureSize(uri) } }
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, uri) { value = withContext(Dispatchers.IO) { repository.picture(uri, 560) } }
    val ratio = size?.let { it.first.toFloat() / it.second }?.coerceIn(0.5f, 2.5f) ?: 1.33f
    Box(Modifier.fillMaxWidth().padding(bottom = 4.dp).aspectRatio(ratio).background(LocalMetroColors.current.subtle.copy(alpha = 0.2f)).combinedClickable(onClick = { onOpen(uri) }, onLongClick = onLongClick)) {
        bitmap?.let { Image(it, stringResource(R.string.messages_image), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** A picture over the whole page, as large as the screen allows; a tap or Back closes it. */
@Composable
private fun PictureViewer(uri: android.net.Uri, repository: SmsRepository, onClose: () -> Unit) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, uri) { value = withContext(Dispatchers.IO) { repository.picture(uri, 1600) } }
    Box(Modifier.fillMaxSize().background(Color.Black).metroPress(onClick = onClose), contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it, stringResource(R.string.messages_image), Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

/** From this width (dp) the conversation has its own column of details. */
private const val THIRD_COLUMN_DP = 1000
