package com.metrowin.launcher.people

import com.metrowin.launcher.ui.tablet.Dragged
import com.metrowin.launcher.ui.tablet.dragOut
import com.metrowin.launcher.ui.anim.continuumFrom
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrowin.launcher.ui.pages.PermissionAsk
import com.metrowin.launcher.data.readAtMost
import com.metrowin.launcher.ui.components.PageSwitch
import com.metrowin.launcher.ui.components.windowClass
import com.metrowin.launcher.ui.actioncenter.MetroToast
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.metrowin.launcher.R
import com.metrowin.launcher.calls.DialerRole
import com.metrowin.launcher.data.ContactImporter
import com.metrowin.launcher.data.ContactSource
import com.metrowin.launcher.data.LivePermissions
import com.metrowin.launcher.data.PeopleReader
import com.metrowin.launcher.data.PhoneCalls
import com.metrowin.launcher.data.DeviceAuth
import com.metrowin.launcher.data.RecentCall
import com.metrowin.launcher.data.StartPin
import com.metrowin.launcher.messages.MessagesActivity
import com.metrowin.launcher.notifications.NotificationEntry
import com.metrowin.launcher.notifications.NotificationHub
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.apps.JumpList
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.HubPager
import com.metrowin.launcher.ui.components.LetterTile
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.cutoutSidesPadding
import com.metrowin.launcher.ui.components.pageSide
import com.metrowin.launcher.ui.components.topBarsPadding
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.start.ageText
import com.metrowin.launcher.ui.start.whenText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.pageBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** How wide the page has to be for the list and the card to stand side by side (a tablet, an unfolded phone, a phone held sideways in DeX). */

private val TargetSaver = Saver<Target?, List<String>>(
    save = { t -> t?.let { listOf(it.name, it.key.orEmpty(), it.number.orEmpty(), it.photoUri.orEmpty()) } },
    restore = { l -> Target(l[0], l[1].ifEmpty { null }, l[2].ifEmpty { null }, l[3].ifEmpty { null }) },
)

/**
 * The People hub of Windows Phone: a panorama that opens on the people met last (calls and texts, with a mosaic of faces over them and a
 * touch to call), then all the contacts under their letters (the letter opens the jump list, the strip at the edge takes the list to a
 * letter at once; a field and the chips of the places and the groups narrow them down), what is new (the birthdays, the people to call
 * back and the messages) and the favourites as photo tiles. A touch on a person opens the card; on a wide page the card stands beside the list.
 * A long touch gives the quick actions, among them a speed dial tile for Start; the favourites are the ones of the speed dial pages too.
 * The contacts are read again when they change, wherever they change. The options are in the "…" of the bar at the foot.
 * [openKey] is a contact, [openNumber] a number, whose card is asked for from outside; [onOpened] tells that it has been shown.
 */
@Composable
fun PeopleScreen(openKey: String? = null, openNumber: String? = null, pick: PeoplePicker? = null, vcf: android.net.Uri? = null, onOpened: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PeoplePrefs(context) }
    var allowed by remember { mutableStateOf(LivePermissions.isGranted(context, LivePermissions.contacts)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    var calls by remember { mutableStateOf(LivePermissions.isGranted(context, LivePermissions.calls)) }
    val askCalls = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { calls = it }
    var contactTick by remember { mutableIntStateOf(0) }
    var callTick by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(allowed) { if (allowed) PeopleRepo.contactChanges(context).collect { contactTick++ } }
    androidx.compose.runtime.LaunchedEffect(calls) { if (calls) PeopleRepo.callChanges(context).collect { callTick++ } }
    // Coming back from the contacts app (or any app) shows what changed there, even where the phone sent no notice.
    var started by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (started) { contactTick++; callTick++ } else started = true }
    val snapshot by produceState<PeopleSnapshot?>(PeopleRepo.cached, allowed, contactTick) {
        value = if (allowed) withContext(Dispatchers.IO) { PeopleRepo.read(context) } else PeopleSnapshot.Empty
    }
    val recentCalls by produceState<List<RecentCall>>(emptyList(), calls, callTick) { value = if (calls) withContext(Dispatchers.IO) { PeopleReader(context).recentCalls(RECENT_CALLS) } else emptyList() }
    val recentTexts by produceState<List<RecentText>>(emptyList(), callTick) { value = withContext(Dispatchers.IO) { PeopleRepo.recentTexts(context) } }
    val hidden = prefs.hidden
    // The people kept out of the lists are out of every page (and of the recent calls and texts); the card still opens them, from a tile or the hidden sheet.
    val view = remember(snapshot, hidden) { snapshot?.let { s -> if (hidden.isEmpty() && pick == null) s else PeopleSnapshot(s.people.filter { it.key !in hidden && (pick == null || PeoplePick.eligible(pick.kind, it)) }, s.groups) } }
    val recent = remember(recentCalls, recentTexts, snapshot, hidden) {
        PeopleRecents.merge(recentCalls, recentTexts, { (snapshot ?: PeopleSnapshot.Empty).personOf(it) }).filter { r -> r.person?.key?.let { it in hidden } != true }
    }
    val lastTouch = remember(recentCalls, recentTexts, snapshot) { PeopleRecents.lastTouch(recentCalls, recentTexts) { (snapshot ?: PeopleSnapshot.Empty).personOf(it) } }
    val coveredSince = remember(recentCalls, recentTexts) {
        PeopleTools.coveredSince(recentCalls.map { it.date }, RECENT_CALLS, recentTexts.map { it.date }, PeopleRepo.RECENT_TEXTS)
    }
    val news by NotificationHub.entries.collectAsStateWithLifecycle()
    var target by rememberSaveable(stateSaver = TargetSaver) { mutableStateOf<Target?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var quick by remember { mutableStateOf<Person?>(null) }
    var options by remember { mutableStateOf(false) }
    var dupes by remember { mutableStateOf(false) }
    var audit by remember { mutableStateOf(false) }
    var hiddenSheet by remember { mutableStateOf(false) }
    var exportSheet by remember { mutableStateOf(false) }
    var exportPeople by remember { mutableStateOf<List<Person>>(emptyList()) }
    var labelFor by remember { mutableStateOf<Person?>(null) }
    var groupText by remember { mutableStateOf<List<Person>?>(null) }
    var preview by remember { mutableStateOf<Pair<android.net.Uri, List<VcfEntry>>?>(null) }
    var simSheet by remember { mutableStateOf<List<SimEntry>?>(null) }
    val write = rememberWriteGate()
    val pager = rememberPagerState { PeopleRecents.PAGES }
    // A card asked for from outside (a long touch on a speed dial tile) opens once the contacts are known.
    androidx.compose.runtime.LaunchedEffect(openKey, openNumber, snapshot) {
        if (openKey == null && openNumber == null) return@LaunchedEffect
        val list = snapshot ?: return@LaunchedEffect
        if (openKey != null) {
            val key = PeopleBook.lookupKey(openKey)
            list.people.firstOrNull { PeopleBook.lookupKey(it.key) == key }?.let { target = Target(it.name, it.key, null, it.photoUri) }
        } else if (openNumber != null) {
            val person = list.personOf(openNumber)
            target = Target(person?.name ?: openNumber, person?.key, openNumber, person?.photoUri)
        }
        onOpened()
    }
    // A speed dial tile calls at once when the phone permission is given: it is asked here, once, before the tile is put on Start.
    var afterCallPermission by remember { mutableStateOf<(() -> Unit)?>(null) }
    val askCallPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { afterCallPermission?.invoke(); afterCallPermission = null }
    val speedDial: (String, String, String?) -> Unit = { name, number, key ->
        val pin = { runCatching { context.startActivity(StartPin.speedDial(context, number, name, key)) }; Unit }
        if (LivePermissions.isGranted(context, PhoneCalls.permission)) pin() else { afterCallPermission = pin; askCallPermission.launch(PhoneCalls.permission) }
    }

    // The file is read first, to show what is in it; the contacts app takes it only when the user says so.
    fun showVcf(uri: android.net.Uri) = scope.launch {
        val entries = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(uri)?.use { it.readAtMost(VCF_PREVIEW_MAX)?.toString(Charsets.UTF_8) }?.let(PeopleTools::parseVcf) }.getOrNull()
        }
        if (entries == null) runCatching { context.startActivity(ContactImporter.createVcfImportIntent(context, uri)) } else preview = uri to entries
    }
    val vcfPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) showVcf(uri) }
    androidx.compose.runtime.LaunchedEffect(vcf) { vcf?.let { showVcf(it); onOpened() } }
    val vcfSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-vcard")) { uri ->
        if (uri != null) scope.launch {
            val keys = exportPeople.mapNotNull { PeopleBook.lookupKey(it.key) }
            val n = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { PeopleActions.exportVcf(context, keys, it) } ?: 0 }.getOrDefault(0) }
            MetroToast.show(context, context.getString(R.string.pp_exported, n))
        }
    }

    BackHandler(enabled = target != null) { target = null }
    BackHandler(enabled = quick != null || options || dupes || audit || hiddenSheet || exportSheet || labelFor != null || groupText != null || preview != null || simSheet != null) {
        quick = null; options = false; dupes = false; audit = false; hiddenSheet = false; exportSheet = false; labelFor = null; groupText = null; preview = null; simSheet = null
    }

    val pages = remember(prefs.order) { PeopleRecents.pageOrder(prefs.order) }
    val names = listOf(stringResource(R.string.ppl_all), stringResource(R.string.peoplehub_whats_new), stringResource(R.string.peoplehub_favourites), stringResource(R.string.peoplehub_recent))
    // Asked to pick by another app: a touch gives the contact (or its only number or address) back; with several, the user chooses.
    var choices by remember { mutableStateOf<List<Pair<android.net.Uri, String>>?>(null) }
    val open: (Person) -> Unit = { p ->
        if (pick == null) target = Target(p.name, p.key, null, p.photoUri)
        else scope.launch {
            val rows = withContext(Dispatchers.IO) { PeoplePick.rows(context, pick.kind, p) }
            if (rows.size == 1) pick.done(rows[0].first) else if (rows.size > 1) choices = rows
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth.windowClass.isWide
        Row(Modifier.fillMaxSize()) {
            PageSwitch(page = target.takeIf { !wide }, onBack = { target = null }, modifier = Modifier.weight(1f).fillMaxSize(), detail = { t -> ContactCard(t, snapshot ?: PeopleSnapshot.Empty, prefs, onSpeedDial = { n -> speedDial(t.name, n, t.key) }, onLabels = { snapshot?.people?.firstOrNull { it.key == t.key }?.let { labelFor = it } }, onDeleted = { target = null; contactTick++ }) }, list = {
                Frame {
                    HubPager(stringResource(R.string.peoplehub_default_label), pages.map { names[it] }, pager, userScrollEnabled = allowed) { slot ->
                        if (!allowed) {
                            if (slot == 0) PermissionAsk(stringResource(R.string.page_needs_contacts), "people:allow", { ask.launch(LivePermissions.contacts) }, Modifier.padding(horizontal = pageSide(24.dp)).testTag("people:permission"))
                            return@HubPager
                        }
                        when (pages[slot]) {
                            0 -> AllPage(view, prefs, query, { query = it }, lastTouch, coveredSince, calls, open, onGroupText = { groupText = it }) { quick = it }
                            1 -> NewPage(view ?: PeopleSnapshot.Empty, news, prefs, lastTouch, coveredSince, calls) { target = it }
                            2 -> FavouritesPage(view, prefs, open) { quick = it }
                            else -> RecentPage(view, recent, calls, prefs, onAllowCalls = { askCalls.launch(LivePermissions.calls) }, onOpen = { target = it }) { quick = it }
                        }
                    }
                    if (allowed) AppBar(
                        listOf(AppBarItem(Mark.Add, stringResource(R.string.pp_add)) { runCatching { context.startActivity(ContactImporter.createInsertIntent()) } }),
                        Modifier.background(LocalMetroColors.current.background),
                        menu = listOf(
                            AppBarItem("≡", stringResource(R.string.pp_options)) { options = true },
                            AppBarItem("", stringResource(R.string.pp_import)) { vcfPicker.launch("text/x-vcard") }.icon(Mark.Down),
                            AppBarItem("", stringResource(R.string.pp_sim_import)) {
                                scope.launch {
                                    val found = withContext(Dispatchers.IO) { PeopleWrite.readSim(context) }
                                    if (found == null) MetroToast.show(context, R.string.pp_sim_error) else if (found.isEmpty()) MetroToast.show(context, R.string.pp_sim_empty) else simSheet = found
                                }
                            }.icon(Mark.Down),
                            AppBarItem("", stringResource(R.string.pp_export)) { exportSheet = true }.icon(Mark.Up),
                            AppBarItem("≈", stringResource(R.string.pp_duplicates)) { dupes = true },
                        ),
                    )
                }
            })
            if (wide) Box(Modifier.weight(1f).fillMaxSize().pageBackground().topBarsPadding().navigationBarsPadding()) {
                val t = target
                if (t == null) EmptyState(PeopleGlyph.Person, stringResource(R.string.pp_pick), Modifier.align(Alignment.Center))
                else ContactCard(t, snapshot ?: PeopleSnapshot.Empty, prefs, onSpeedDial = { n -> speedDial(t.name, n, t.key) }, onLabels = { snapshot?.people?.firstOrNull { it.key == t.key }?.let { labelFor = it } }, onDeleted = { target = null; contactTick++ })
            }
        }
        quick?.let { QuickSheet(it, prefs, onOpen = { p -> quick = null; open(p) }, onSpeedDial = { n -> speedDial(it.name, n, it.key) }, onLabels = { p -> quick = null; labelFor = p }, onClose = { quick = null }) }
        if (options) OptionsSheet(prefs, pager.currentPage.let { pages[it] }, onCheck = { options = false; audit = true }, onHidden = { options = false; hiddenSheet = true }) { options = false }
        if (dupes) DuplicatesSheet(view?.people.orEmpty(), onOpen = { p -> dupes = false; open(p) }) { dupes = false }
        if (audit) AuditSheet(view?.people.orEmpty(), onOpen = { p -> audit = false; open(p) }) { audit = false }
        if (hiddenSheet) HiddenSheet(snapshot?.people.orEmpty(), prefs, onOpen = { p -> hiddenSheet = false; open(p) }) { hiddenSheet = false }
        if (exportSheet) ExportSheet(view?.people.orEmpty(), view?.groups.orEmpty(), prefs.favourites, query, onPick = { list -> exportSheet = false; exportPeople = list; vcfSaver.launch("contacts.vcf") }) { exportSheet = false }
        labelFor?.let { LabelSheet(it, prefs) { labelFor = null } }
        simSheet?.let { list ->
            SimImportSheet(list, snapshot ?: PeopleSnapshot.Empty, onImport = { chosen ->
                simSheet = null
                write { scope.launch { val n = withContext(Dispatchers.IO) { PeopleWrite.importSim(context, chosen) }; contactTick++; MetroToast.show(context, context.getString(R.string.pp_sim_done, n)) } }
            }) { simSheet = null }
        }
        choices?.let { rows -> Sheet({ choices = null }) { rows.forEach { (uri, text) -> MetroButton(text, Modifier.padding(bottom = 8.dp)) { pick?.done?.invoke(uri) } } } }
        groupText?.let { GroupTextSheet(it) { groupText = null } }
        preview?.let { (uri, entries) -> ImportPreviewSheet(entries, snapshot ?: PeopleSnapshot.Empty, onImport = { preview = null; runCatching { context.startActivity(ContactImporter.createVcfImportIntent(context, uri)) } }) { preview = null } }
    }
}

/** The page of the hub: the colour of the look in use, clear of the bars and the camera hole, and lifted by the keyboard. */
@Composable
private fun Frame(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().pageBackground().topBarsPadding().navigationBarsPadding().cutoutSidesPadding().imePadding().padding(horizontal = pageSide(0.dp)), content = content)
}

/** How many calls the "recent" page reads from the log, and from how many people on the list the strip of letters comes up. */
private const val RECENT_CALLS = 60
private const val STRIP_MIN = 30

/** The days of silence that "not heard for a while" means when the favourites' own choice is "never". */
private const val QUIET_DAYS = 30

/** The days without a call or a text after which a favourite is listed as one to hear again; 0 is never. */
private val STALE_CHOICES = listOf(30, 60, 90, 14, 0)

/** How long "later" leaves a person out of the ones to hear again. */
private const val LATER_MS = 7 * 86_400_000L

/** The most of a vCard file that the preview reads. */
private const val VCF_PREVIEW_MAX = 5 * 1024 * 1024

private val SOURCE_COLOURS =mapOf(ContactSource.Google to Color(0xFF4285F4), ContactSource.Phone to Color(0xFF34A853), ContactSource.Sim to Color(0xFFFBBC05), ContactSource.Other to Color(0xFF9E9E9E))

@Composable
private fun AllPage(
    snapshot: PeopleSnapshot?, prefs: PeoplePrefs, query: String, onQuery: (String) -> Unit, last: Map<String, Long>, coveredSince: Long, hasCalls: Boolean, onOpen: (Person) -> Unit,
    onGroupText: (List<Person>) -> Unit, onQuick: (Person) -> Unit,
) {
    if (snapshot == null) return SkeletonRows()
    val side = pageSide(24.dp)
    val colors = LocalMetroColors.current
    var group by rememberSaveable { mutableStateOf<Long?>(null) }
    var label by rememberSaveable { mutableStateOf<String?>(null) }
    var org by rememberSaveable { mutableStateOf<String?>(null) }
    val labelList = PeopleTools.labels(prefs.labels)
    val labelMembers = remember(prefs.labels, label) { label?.let { PeopleTools.membersOf(prefs.labels, it) }.orEmpty() }
    val orgList = remember(snapshot, prefs.orgChips) { if (prefs.orgChips) PeopleTools.orgs(snapshot.people) else emptyList() }
    val surname = prefs.surnameFirst
    val byRecent = prefs.recentOrder
    val present = remember(snapshot) { ContactSource.entries.filter { s -> snapshot.people.any { ContactSource.has(it.sources, s) } } }
    val mask = prefs.sources
    // "Not heard for a while" (off unless the user turned the option on, and only when the call log can be read): the people with no call or text for the days of the option, the quietest first.
    val quietChip = prefs.lastHeard && hasCalls
    var quiet by rememberSaveable { mutableStateOf(false) }
    val quietOn = quiet && quietChip
    val shown = remember(snapshot, query, mask, group, label, labelMembers, org, surname, byRecent, last, quietOn, coveredSince, prefs.staleDays) {
        val kept = snapshot.people.filter { p ->
            (present.size < 2 || p.sources and mask != 0) && (group == null || group in p.groups) && (label == null || p.key in labelMembers) &&
                (org == null || p.org.trim() == org) && PeopleBook.matches(p, query)
        }
        if (quietOn) PeopleTools.toRecontact(kept, { true }, last, emptyMap(), System.currentTimeMillis(), prefs.staleDays.takeIf { it > 0 } ?: QUIET_DAYS, coveredSince).map { it.first }
        else if (byRecent) PeopleTools.byLastTouch(kept, last) else PeopleBook.sorted(kept, surname)
    }
    // Ordered by the last meeting there are no letters: one block without a heading.
    val groups = remember(shown, surname, byRecent, quietOn) { if (byRecent || quietOn) listOf("" to shown) else PeopleBook.grouped(shown) { PeopleBook.shownName(it, surname) } }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var jump by remember { mutableStateOf(false) }
    val showHint = !prefs.hintSeen && snapshot.people.isNotEmpty()
    val groupChips = prefs.groupChips && snapshot.groups.isNotEmpty()
    val chips = quietChip || present.size > 1 || groupChips || labelList.isNotEmpty() || orgList.isNotEmpty()
    val groupTextRow = group != null && shown.isNotEmpty()
    val lead = 1 + (if (chips) 1 else 0) + (if (groupTextRow) 1 else 0) + (if (showHint) 1 else 0)
    // Where each letter starts in the list: the rows above the people, then for each letter its header and its people.
    val starts = remember(groups, lead) { var at = lead; groups.associate { (letter, list) -> letter to at.also { at += list.size + (if (letter.isEmpty()) 0 else 1) } } }
    val dots = prefs.sourceDots && present.size > 1
    val line = colors.foreground.copy(alpha = 0.12f)
    val strip = !byRecent && !quietOn && shown.size > STRIP_MIN && groups.size > 1
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().scrollIndicator(state, colors.subtle.copy(alpha = 0.5f)).testTag("people:all"), state, contentPadding = PaddingValues(end = if (strip) 22.dp else 0.dp, bottom = 24.dp)) {
            item(key = "search") { MetroTextField(query, onQuery, stringResource(R.string.pp_search), Modifier.padding(horizontal = side, vertical = 4.dp).testTag("people:search")) }
            if (chips) item(key = "chips") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = side, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (quietChip) PageChip(stringResource(R.string.pp_not_heard), quiet, "people:quiet") { quiet = !quiet }
                    if (present.size > 1) present.forEach { s -> PageChip(stringResource(s.label), ContactSource.has(mask, s), "people:source:${s.name}") { prefs.sources = ContactSource.toggle(mask, s) } }
                    if (groupChips) snapshot.groups.forEach { (id, title) -> PageChip(title, group == id, "people:group:$id") { group = if (group == id) null else id } }
                    labelList.forEach { l -> PageChip(l, label == l, "people:label:$l") { label = if (label == l) null else l } }
                    orgList.forEach { o -> PageChip(o, org == o, "people:org:$o") { org = if (org == o) null else o } }
                }
            }
            if (groupTextRow) item(key = "grouptext") {
                MetroButton(stringResource(R.string.pp_group_text, shown.count { it.numbers.isNotEmpty() }), Modifier.padding(horizontal = side, vertical = 4.dp).testTag("people:grouptext:open")) { onGroupText(shown) }
            }
            if (showHint) item(key = "hint") {
                Column(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 8.dp).border(2.dp, LocalAccent.current).padding(12.dp).testTag("people:hint"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetroText(stringResource(R.string.pp_hint), size = 16.sp, weight = FontWeight.Normal, maxLines = Int.MAX_VALUE)
                    MetroButton(stringResource(R.string.pp_got_it)) { prefs.hintSeen = true }
                }
            }
            if (shown.isEmpty()) item(key = "empty") {
                EmptyState(PeopleGlyph.Person, stringResource(if (snapshot.people.isEmpty()) R.string.pp_empty else R.string.pp_no_match), tag = "people:empty")
            }
            groups.forEach { (letter, list) ->
                if (letter.isNotEmpty()) item(key = "letter:$letter") {
                    if (prefs.plainLetters) MetroText(letter.lowercase(), size = 32.sp, color = LocalAccent.current, modifier = Modifier.padding(start = side, top = 14.dp, bottom = 2.dp).metroPress(onClick = { jump = true }).testTag("people:letter:$letter"))
                    else LetterTile(letter, Modifier.padding(start = side, top = 8.dp, bottom = 4.dp).metroPress(onClick = { jump = true }).semantics { contentDescription = letter }.testTag("people:letter:$letter"))
                }
                itemsIndexed(list, key = { _, p -> p.key }) { index, person ->
                    PersonRow(person, query, prefs, dots, line, side, last[person.key], Modifier.featherIn(index, person.key), onOpen = { onOpen(person) }, onQuick = { onQuick(person) })
                }
            }
        }
        if (strip && !jump) AlphabetStrip(groups.map { it.first }, { letter -> scope.launch { state.scrollToItem(starts[letter] ?: 0) } }, Modifier.align(Alignment.CenterEnd))
        if (jump) {
            // The whole alphabet and the letters of other alphabets that are in the list; the letters that have people are the ones that answer.
            val keys = remember(groups) { ('A'..'Z').map { it.toString() } + groups.map { it.first }.filter { it != "#" && it[0] !in 'A'..'Z' } + "#" }
            JumpList(
                keys = keys, available = groups.map { it.first }.toSet(), showRecent = false,
                onPick = { letter -> jump = false; scope.launch { state.scrollToItem(starts[letter] ?: 0) } },
                onDismiss = { jump = false },
            )
        }
    }
}

@Composable
private fun PersonRow(person: Person, query: String, prefs: PeoplePrefs, dots: Boolean, line: Color, side: androidx.compose.ui.unit.Dp, heard: Long?, modifier: Modifier, onOpen: () -> Unit, onQuick: () -> Unit) {
    val colors = LocalMetroColors.current
    val context = LocalContext.current
    val favourite = person.starred || prefs.isFavourite(person.key)
    val shownName = PeopleBook.shownName(person, prefs.surnameFirst)
    val sub = person.org.ifBlank { person.numbers.firstOrNull() ?: person.emails.firstOrNull().orEmpty() }
    // The quick sheet opens only on a long press: TalkBack gets the same actions on the row.
    val number = person.numbers.firstOrNull()
    val callLabel = stringResource(R.string.ppl_call)
    val writeLabel = stringResource(R.string.ppl_message)
    val starLabel = stringResource(if (favourite) R.string.pp_unfavourite else R.string.pp_favourite)
    val actions = buildList {
        if (number != null) {
            add(CustomAccessibilityAction(callLabel) { DialerRole.call(context, number, direct = false); true })
            add(CustomAccessibilityAction(writeLabel) { runCatching { context.startActivity(Intent(context, MessagesActivity::class.java).putExtra(MessagesActivity.EXTRA_ADDRESS, number)) }; true })
        }
        add(CustomAccessibilityAction(starLabel) { prefs.toggleFavourite(person.key); true })
    }
    Row(
        modifier.dragOut { (person.emails.firstOrNull() ?: number)?.let { Dragged.text(it, it) } }.divider(prefs.dividers, line).continuumFrom().metroPress(onClick = onOpen, onLongClick = onQuick, longClickLabel = stringResource(R.string.pp_quick))
            .listRow(shownName, actions).padding(horizontal = side, vertical = 6.dp).testTag("people:person"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PhotoTile(person.name, rememberPhoto(person.photoUri), Modifier.size(56.dp), label = false)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            MetroText(shownName, size = 22.sp, maxLines = 2, highlight = query.trim().substringBefore(' '))
            if (sub.isNotBlank()) MetroText(sub, size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
            if (prefs.lastHeard && heard != null) MetroText(stringResource(R.string.pp_last, agoText(heard)), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1, modifier = Modifier.testTag("people:heard"))
        }
        if (dots) ContactSource.entries.firstOrNull { ContactSource.has(person.sources, it) }?.let {
            Box(Modifier.padding(start = 8.dp).size(8.dp).clip(CircleShape).background(SOURCE_COLOURS.getValue(it)))
        }
        if (favourite) PeopleIcon(PeopleGlyph.Star, 18.dp, Modifier.padding(start = 8.dp), color = LocalAccent.current)
    }
}

@Composable
private fun NewPage(
    snapshot: PeopleSnapshot, news: List<NotificationEntry>, prefs: PeoplePrefs, last: Map<String, Long>, coveredSince: Long, hasCalls: Boolean, onOpen: (Target) -> Unit,
) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val side = pageSide(24.dp)
    val today = remember { LocalDate.now() }
    val birthdays = remember(snapshot, prefs.birthdays) { if (prefs.birthdays) PeopleBook.upcomingEvents(snapshot.people, today).take(5) else emptyList() }
    val now = remember { System.currentTimeMillis() }
    // Without the call log the silence of a person cannot be told: nothing is listed.
    val stale = remember(snapshot, prefs.favourites, prefs.later, prefs.staleDays, last, coveredSince, hasCalls) {
        if (!hasCalls) emptyList() else PeopleTools.toRecontact(snapshot.people, { it.starred || it.key in prefs.favourites }, last, prefs.later, now, prefs.staleDays, coveredSince).take(5)
    }
    val callBack = prefs.callBack
    val toCall = remember(snapshot, callBack) { snapshot.people.filter { it.key in callBack }.sortedBy { callBack[it.key] } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = side).testTag("people:new")) {
        if (birthdays.isNotEmpty()) {
            MetroText(stringResource(R.string.pp_birthdays), size = 18.sp, color = colors.subtle, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            birthdays.forEach { (p, event, days) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).metroPress(onClick = { onOpen(Target(p.name, p.key, null, p.photoUri)) }), verticalAlignment = Alignment.CenterVertically) {
                    PeopleIcon(PeopleGlyph.Gift, 22.dp, Modifier.padding(end = 12.dp), color = LocalAccent.current)
                    Column(Modifier.weight(1f)) {
                        MetroText(p.name, size = 20.sp, maxLines = 1)
                        val inDays = if (days == 0) stringResource(R.string.live_today) else pluralStringResource(R.plurals.pp_in_days, days, days)
                        MetroText(if (event == null) inDays else eventLabel(event) + " · " + inDays, size = 13.sp, weight = FontWeight.Normal, color = colors.subtle)
                    }
                }
            }
        }
        if (stale.isNotEmpty()) {
            MetroText(stringResource(R.string.pp_hear_again), size = 18.sp, color = colors.subtle, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            stale.forEach { (p, date) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("people:stale"), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).metroPress(onClick = { onOpen(Target(p.name, p.key, null, p.photoUri)) })) {
                        MetroText(p.name, size = 20.sp, maxLines = 1)
                        MetroText(if (date == null) stringResource(R.string.pp_hear_never) else stringResource(R.string.pp_last, whenText(date)), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
                    }
                    p.numbers.firstOrNull()?.let { n ->
                        Box(Modifier.size(48.dp).metroPress(onClick = { DialerRole.call(context, n, direct = false) }).semantics { contentDescription = context.getString(R.string.ppl_call) }, contentAlignment = Alignment.Center) { PeopleIcon(PeopleGlyph.Phone, 24.dp) }
                    }
                    MetroText(stringResource(R.string.pp_later), size = 15.sp, weight = FontWeight.Normal, color = LocalAccent.current, modifier = Modifier.heightIn(min = 48.dp).metroPress(onClick = { prefs.putOff(p.key, System.currentTimeMillis() + LATER_MS) }).padding(horizontal = 8.dp, vertical = 12.dp))
                }
            }
        }
        if (toCall.isNotEmpty()) {
            MetroText(stringResource(R.string.pp_callback_list), size = 18.sp, color = colors.subtle, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            toCall.forEach { p ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).metroPress(onClick = { onOpen(Target(p.name, p.key, null, p.photoUri)) }), verticalAlignment = Alignment.CenterVertically) {
                    PeopleIcon(PeopleGlyph.Bell, 22.dp, Modifier.padding(end = 12.dp), color = LocalAccent.current)
                    MetroText(p.name, size = 20.sp, maxLines = 1)
                }
            }
        }
        MetroText(stringResource(R.string.peoplehub_whats_new), size = 18.sp, color = colors.subtle, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
        // Only the messages and calls, and only who they are from: the words of a notification are private and stay out unless the user turns them on.
        val shown = news.filter { it.urgent && !it.summary }.take(10)
        if (shown.isEmpty()) MetroText(stringResource(R.string.peoplehub_nothing_new), size = 16.sp, color = colors.subtle)
        shown.forEach { entry ->
            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).metroPress(onClick = { NotificationHub.open(context, entry) }).padding(bottom = 10.dp)) {
                MetroText(entry.title.ifBlank { entry.packageName }, size = 19.sp, maxLines = 1)
                if (prefs.newsText && entry.text.isNotBlank()) MetroText(entry.text, size = 15.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 2)
                ageText(entry.postTime)?.let { MetroText(it, size = 12.sp, weight = FontWeight.Normal, color = colors.subtle) }
            }
        }
    }
}

/**
 * The people met last, calls and texts as one line for each person: a mosaic of faces on top (the tiles turn into other faces), then who
 * and how it was (a missed call is in the accent colour, with how many), and a touch on the phone at the end of the line calls at once.
 */
@Composable
private fun RecentPage(
    snapshot: PeopleSnapshot?, recent: List<Recent>, hasCalls: Boolean, prefs: PeoplePrefs,
    onAllowCalls: () -> Unit, onOpen: (Target) -> Unit, onQuick: (Person) -> Unit,
) {
    if (snapshot == null) return SkeletonRows()
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val side = pageSide(24.dp)
    val pool = remember(snapshot, recent, prefs.favourites) { mosaicPool(snapshot.people, prefs.favourites, recent.mapNotNull { it.person }) }
    val line = colors.foreground.copy(alpha = 0.12f)
    LazyColumn(Modifier.fillMaxSize().testTag("people:recent"), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (pool.size >= 2) item(key = "mosaic") { PeopleMosaic(pool, { onOpen(Target(it.name, it.key, null, it.photoUri)) }, Modifier.padding(horizontal = side, vertical = 4.dp)) }
        if (recent.isEmpty() && hasCalls) item(key = "empty") { EmptyState(PeopleGlyph.Phone, stringResource(R.string.pp_no_recent), tag = "people:recent:empty") }
        itemsIndexed(recent, key = { _, r -> r.person?.key ?: r.number }) { index, r ->
            val accent = LocalAccent.current
            val missed = r.missed > 0
            val glyph = when (r.kind) {
                TouchKind.CallIn -> PeopleGlyph.CallIn
                TouchKind.CallOut -> PeopleGlyph.CallOut
                TouchKind.CallMissed -> PeopleGlyph.CallMissed
                else -> PeopleGlyph.Message
            }
            val what = stringResource(
                when (r.kind) {
                    TouchKind.CallIn -> R.string.pp_call_in
                    TouchKind.CallOut -> R.string.pp_call_out
                    TouchKind.CallMissed -> R.string.pp_call_missed
                    TouchKind.TextIn -> R.string.pp_text_in
                    else -> R.string.pp_text_out
                },
            ) + (if (r.missed > 1) " ×${r.missed}" else "")
            Row(
                Modifier.featherIn(index, r.number).divider(prefs.dividers, line)
                    .metroPress(
                        onClick = { onOpen(Target(r.name, r.person?.key, r.number, r.person?.photoUri)) },
                        onLongClick = r.person?.let { p -> { onQuick(p) } }, longClickLabel = stringResource(R.string.pp_quick),
                    )
                    .listRow(r.name).padding(start = side, end = 8.dp, top = 6.dp, bottom = 6.dp).testTag("people:recent:row"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PhotoTile(r.name, rememberPhoto(r.person?.photoUri), Modifier.size(56.dp), label = false)
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    MetroText(r.name, size = 22.sp, maxLines = 1, color = if (missed) accent else colors.foreground)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PeopleIcon(glyph, 14.dp, Modifier.padding(end = 6.dp), color = if (missed) accent else colors.subtle)
                        MetroText("$what · ${whenText(r.date)}", size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
                    }
                }
                Box(
                    Modifier.size(52.dp).metroPress(onClick = { DialerRole.call(context, r.number, direct = false) }).semantics { contentDescription = context.getString(R.string.ppl_call) }.testTag("people:recent:call"),
                    contentAlignment = Alignment.Center,
                ) { PeopleIcon(PeopleGlyph.Phone, 26.dp) }
            }
        }
        if (!hasCalls) item(key = "allow") {
            PermissionAsk(stringResource(R.string.page_needs_calls), "people:allowcalls", onAllowCalls, Modifier.padding(horizontal = side, vertical = 12.dp))
        }
    }
}

@Composable
private fun FavouritesPage(snapshot: PeopleSnapshot?, prefs: PeoplePrefs, onOpen: (Person) -> Unit, onQuick: (Person) -> Unit) {
    if (snapshot == null) return SkeletonRows(3)
    val side = pageSide(24.dp)
    val mine = prefs.favourites
    val favourites = remember(snapshot, mine) { snapshot.people.filter { it.starred || it.key in mine } }
    if (favourites.isEmpty()) return EmptyState(PeopleGlyph.StarOutline, stringResource(R.string.pp_no_favourites), tag = "people:favourites:empty")
    val min = when (prefs.tileSize) { 0 -> 90.dp; 2 -> 150.dp; else -> 110.dp }
    LazyVerticalGrid(
        GridCells.Adaptive(min), Modifier.fillMaxSize().testTag("people:favourites"), contentPadding = PaddingValues(start = side, end = side, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(favourites.size, key = { favourites[it].key }) { index ->
            val person = favourites[index]
            PhotoTile(
                person.name, rememberPhoto(person.photoUri),
                Modifier.featherIn(index, person.key).metroPress(onClick = { onOpen(person) }, onLongClick = { onQuick(person) }, longClickLabel = stringResource(R.string.pp_quick))
                    .semantics { contentDescription = person.name }.testTag("people:fav"),
            )
        }
    }
}

/** What a long touch on a person offers without opening the card. */
@Composable
private fun QuickSheet(person: Person, prefs: PeoplePrefs, onOpen: (Person) -> Unit, onSpeedDial: (String) -> Unit, onLabels: (Person) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val number = person.numbers.firstOrNull()
    Sheet(onClose, Modifier.testTag("people:quick")) {
        MetroText(person.name, size = 24.sp, color = LocalAccent.current, maxLines = 2, modifier = Modifier.padding(bottom = 8.dp))
        val gap = Modifier.padding(bottom = 8.dp)
        MetroButton(stringResource(R.string.pp_open), gap) { onOpen(person) }
        if (number != null) {
            MetroButton(stringResource(R.string.ppl_call), gap) { onClose(); DialerRole.call(context, number, direct = false) }
            MetroButton(stringResource(R.string.ppl_message), gap) { onClose(); runCatching { context.startActivity(Intent(context, MessagesActivity::class.java).putExtra(MessagesActivity.EXTRA_ADDRESS, number)) } }
            MetroButton(stringResource(R.string.pp_speed_dial), gap.testTag("people:quick:speeddial")) { onClose(); onSpeedDial(number) }
        }
        MetroButton(stringResource(if (person.starred || prefs.isFavourite(person.key)) R.string.pp_unfavourite else R.string.pp_favourite), gap) { prefs.toggleFavourite(person.key); onClose() }
        PeopleActions.share(person.key)?.let { share -> MetroButton(stringResource(R.string.pp_share), gap) { onClose(); runCatching { context.startActivity(Intent.createChooser(share, null)) } } }
        if (person.numbers.isNotEmpty()) MetroButton(stringResource(R.string.pp_share_text), gap) { onClose(); runCatching { context.startActivity(Intent.createChooser(PeopleActions.shareText(person.name, person.numbers), null)) } }
        MetroButton(stringResource(R.string.pp_labels_btn), gap) { onLabels(person) }
        if (DeviceAuth.canPrompt) MetroButton(stringResource(R.string.pp_hide), gap.testTag("people:quick:hide")) { prefs.toggleHidden(person.key); MetroToast.show(context, R.string.pp_hidden_toast); onClose() }
    }
}

/** The switches of the app, and the little things that are not a switch. */
@Composable
private fun OptionsSheet(prefs: PeoplePrefs, page: Int, onCheck: () -> Unit, onHidden: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    // Turning the reminders on asks for the right to post notifications (Android 13 and up) and sets the alarm; turning them off takes it away.
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun reminders(on: Boolean) {
        prefs.birthdayReminder = on
        if (on && android.os.Build.VERSION.SDK_INT >= 33 && !LivePermissions.isGranted(context, android.Manifest.permission.POST_NOTIFICATIONS)) askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        PeopleReminder.schedule(context)
    }
    Sheet(onClose, Modifier.testTag("people:options")) {
        MetroText(stringResource(R.string.pp_options), size = 24.sp, color = LocalAccent.current, modifier = Modifier.padding(bottom = 8.dp))
        MetroToggle(stringResource(R.string.pp_opt_birthdays), prefs.birthdays, { prefs.birthdays = it })
        MetroToggle(stringResource(R.string.pp_opt_news_text), prefs.newsText, { prefs.newsText = it })
        MetroToggle(stringResource(R.string.pp_opt_history_notes), prefs.historyNotifications, { prefs.historyNotifications = it })
        MetroToggle(stringResource(R.string.pp_opt_groups), prefs.groupChips, { prefs.groupChips = it })
        MetroToggle(stringResource(R.string.pp_opt_dividers), prefs.dividers, { prefs.dividers = it })
        MetroToggle(stringResource(R.string.pp_opt_plain_letters), prefs.plainLetters, { prefs.plainLetters = it })
        MetroToggle(stringResource(R.string.pp_opt_source_dots), prefs.sourceDots, { prefs.sourceDots = it })
        MetroToggle(stringResource(R.string.pp_opt_surname_first), prefs.surnameFirst, { prefs.surnameFirst = it })
        MetroToggle(stringResource(R.string.pp_opt_recent_order), prefs.recentOrder, { prefs.recentOrder = it })
        MetroToggle(stringResource(R.string.pp_opt_org_chips), prefs.orgChips, { prefs.orgChips = it })
        MetroToggle(stringResource(R.string.pp_opt_last_heard), prefs.lastHeard, { prefs.lastHeard = it }, Modifier.testTag("people:opt:lastheard"))
        MetroToggle(stringResource(R.string.pp_opt_tile_numbers), prefs.tileNumbers, { prefs.tileNumbers = it }, Modifier.testTag("people:opt:tilenumbers"))
        MetroToggle(stringResource(R.string.pp_opt_birthday_reminder), prefs.birthdayReminder, { reminders(it) }, Modifier.testTag("people:opt:reminder"))
        if (prefs.birthdayReminder) MetroToggle(stringResource(R.string.pp_opt_birthday_eve), prefs.birthdayEve, { prefs.birthdayEve = it; PeopleReminder.schedule(context) })
        val days = STALE_CHOICES[(STALE_CHOICES.indexOf(prefs.staleDays).takeIf { it >= 0 } ?: 0)]
        MetroButton(stringResource(R.string.pp_opt_stale, if (days == 0) stringResource(R.string.pp_stale_off) else pluralStringResource(R.plurals.pp_days_n, days, days)), Modifier.padding(top = 8.dp).testTag("people:opt:stale")) {
            prefs.staleDays = STALE_CHOICES[(STALE_CHOICES.indexOf(days) + 1) % STALE_CHOICES.size]
        }
        val size = stringResource(listOf(R.string.pp_size_small, R.string.pp_size_medium, R.string.pp_size_large)[prefs.tileSize.coerceIn(0, 2)])
        MetroButton(stringResource(R.string.pp_opt_tile_size, size), Modifier.padding(top = 8.dp)) { prefs.tileSize = (prefs.tileSize + 1) % 3 }
        MetroButton(stringResource(R.string.pp_check), Modifier.padding(top = 8.dp).testTag("people:opt:check")) { onCheck() }
        if (DeviceAuth.canPrompt) MetroButton(stringResource(R.string.pp_hidden_title), Modifier.padding(top = 8.dp).testTag("people:opt:hidden")) { onHidden() }
        MetroButton(stringResource(R.string.pp_opt_move_page), Modifier.padding(top = 8.dp)) { prefs.moveRight(page) }
        MetroButton(stringResource(R.string.pp_opt_hint_again), Modifier.padding(top = 8.dp, bottom = 8.dp)) { prefs.hintSeen = false; onClose() }
    }
}

/** The contacts that may be one person, for the user to join in the contacts app (the hub holds no right to change them). */
@Composable
private fun DuplicatesSheet(people: List<Person>, onOpen: (Person) -> Unit, onClose: () -> Unit) {
    val groups = remember(people) { PeopleBook.duplicates(people) }
    val colors = LocalMetroColors.current
    Sheet(onClose, Modifier.testTag("people:duplicates")) {
        MetroText(stringResource(R.string.pp_duplicates), size = 24.sp, color = LocalAccent.current, modifier = Modifier.padding(bottom = 4.dp))
        if (groups.isEmpty()) MetroText(stringResource(R.string.pp_no_duplicates), size = 16.sp, color = colors.subtle, maxLines = Int.MAX_VALUE)
        else MetroText(stringResource(R.string.pp_duplicates_note), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(bottom = 8.dp))
        groups.forEach { group ->
            Column(Modifier.padding(bottom = 12.dp)) {
                group.forEach { p -> MetroText(p.name + (p.numbers.firstOrNull()?.let { " · $it" } ?: ""), size = 18.sp, maxLines = 2, modifier = Modifier.heightIn(min = 40.dp).metroPress(onClick = { onOpen(p) })) }
            }
        }
    }
}
