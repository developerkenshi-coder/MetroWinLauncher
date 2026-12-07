package com.metrowin.launcher.dialer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.metrowin.launcher.R
import com.metrowin.launcher.calls.DialerRole
import com.metrowin.launcher.data.ContactImporter
import com.metrowin.launcher.data.LivePermissions
import com.metrowin.launcher.data.PeopleReader
import com.metrowin.launcher.data.PhoneCalls
import com.metrowin.launcher.data.RecentCall
import com.metrowin.launcher.messages.MessagesActivity
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.anim.rememberCountUp
import com.metrowin.launcher.ui.anim.rememberGrow
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.PivotHeader
import com.metrowin.launcher.ui.components.centeredContent
import com.metrowin.launcher.ui.components.scrollIndicator
import com.metrowin.launcher.ui.components.sectionHeader
import com.metrowin.launcher.ui.components.topBarsPadding
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.pageBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * The Call history app: a pivot with the latest calls, the missed ones and the statistics. The calls are small tiles (the picture of the contact, who, how
 * and when) that come in one after the other, grouped by day; a touch calls back, a long touch opens what can be done with the number. [onPlaced] is told
 * when a call was handed to Android, so the screen can go.
 */
@Composable
fun CallHistoryScreen(onPlaced: () -> Unit) {
    val context = LocalContext.current
    var hasCallLog by remember { mutableStateOf(LivePermissions.isGranted(context, LivePermissions.calls)) }
    var canCall by remember { mutableStateOf(LivePermissions.isGranted(context, PhoneCalls.permission)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        hasCallLog = result[LivePermissions.calls] ?: hasCallLog
        canCall = result[PhoneCalls.permission] ?: canCall
    }
    // What the page reads is asked for when it opens (the tile on Start says it needs the permission); the contacts and the call are optional.
    var asked by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val missing = listOf(LivePermissions.calls, LivePermissions.contacts, PhoneCalls.permission).filter { !LivePermissions.isGranted(context, it) }
        if (!asked && missing.isNotEmpty()) { asked = true; ask.launch(missing.toTypedArray()) }
    }
    var fresh by remember { mutableIntStateOf(0) }
    var started by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (started) { fresh++; hasCallLog = LivePermissions.isGranted(context, LivePermissions.calls) } else started = true
    }
    val calls by produceState<List<RecentCall>?>(null, hasCallLog, fresh) {
        value = if (hasCallLog) withContext(Dispatchers.IO) { PeopleReader(context.applicationContext).recentCalls(SCAN) } else emptyList()
    }
    var query by rememberSaveable { mutableStateOf("") }
    var target by remember { mutableStateOf<RecentCall?>(null) }
    fun call(number: String) {
        DialerRole.call(context, number, canCall)
        onPlaced()
    }
    val titles = listOf(R.string.calls3_tab_recent, R.string.calls3_tab_missed, R.string.calls3_tab_stats).map { stringResource(it) }
    val pager = rememberPagerState { titles.size }
    Box(Modifier.fillMaxSize().pageBackground()) {
        Column(Modifier.fillMaxSize().topBarsPadding().navigationBarsPadding().centeredContent()) {
            PivotHeader(titles, pager, Modifier.padding(start = 24.dp, top = 20.dp, bottom = 8.dp))
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1) { page ->
                Box(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                    when {
                        !hasCallLog -> Denied { ask.launch(arrayOf(LivePermissions.calls)) }
                        page == 2 -> StatsPage(calls)
                        else -> Column(Modifier.fillMaxSize()) {
                            MetroTextField(query, { query = it }, stringResource(R.string.calls3_search_hint), Modifier.fillMaxWidth().padding(bottom = 8.dp).testTag("calls:search"))
                            CallList(calls, query, missedOnly = page == 1, onCall = { call(it.number) }, onMore = { target = it })
                        }
                    }
                }
            }
            AppBar(
                listOf(AppBarItem("#", stringResource(R.string.dialer_tab_keypad)) { runCatching { context.startActivity(Intent(context, DialerActivity::class.java).putExtra("page", PAGE_KEYPAD)) } }),
                Modifier.testTag("calls:bar"),
            )
        }
        target?.let { call ->
            CallActions(call, onCall = { target = null; call(it) }, onDismiss = { target = null })
        }
    }
}

/** The page when the call log cannot be read: why, and the two ways out (ask again, or the settings of the app when Android no longer asks). */
@Composable
private fun Denied(onAllow: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(top = 24.dp).testTag("calls:denied"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        com.metrowin.launcher.ui.components.GlyphIcon(Glyph.CallHistory, 64.dp, color = LocalMetroColors.current.subtle.copy(alpha = 0.7f))
        com.metrowin.launcher.ui.pages.PageNote(stringResource(R.string.page_needs_calls))
        MetroButton(stringResource(R.string.page_allow), Modifier.fillMaxWidth().testTag("calls:allow"), onClick = onAllow)
        MetroButton(stringResource(R.string.calls3_app_settings), Modifier.fillMaxWidth()) {
            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}

/** The calls as tiles, a heading for each day; with nothing to show, a word that says why (no calls, no missed ones, nothing found) instead of an empty page. */
@Composable
private fun CallList(calls: List<RecentCall>?, query: String, missedOnly: Boolean, onCall: (RecentCall) -> Unit, onMore: (RecentCall) -> Unit) {
    val colors = LocalMetroColors.current
    if (calls == null) {
        com.metrowin.launcher.ui.pages.PageNote(stringResource(R.string.calls3_loading), Modifier.testTag("calls:loading"))
        return
    }
    val groups = NumberBook.group(CallHistory.search(if (missedOnly) calls.filter { it.missed } else calls, query))
    if (groups.isEmpty()) {
        val text = when {
            query.isNotBlank() -> R.string.calls3_no_match
            missedOnly -> R.string.calls3_empty_missed
            else -> R.string.dialer_no_history
        }
        EmptyState(Glyph.CallHistory, stringResource(text), Modifier.testTag("calls:empty"))
        return
    }
    val state = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().scrollIndicator(state).testTag("calls:list"), state = state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        var place = 0
        CallHistory.byDay(groups).forEach { (day, ofDay) ->
            sectionHeader("d$day") { MetroText(dayLabel(day), size = 16.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.padding(vertical = 4.dp)) }
            val first = place
            place += ofDay.size
            itemsIndexed(ofDay, key = { _, g -> g.latest.id.takeIf { it > 0 } ?: (g.latest.date to g.latest.number) }) { i, group ->
                CallTile(group, Modifier.featherIn((first + i).coerceAtMost(CASCADE), key = group.latest.date), { onCall(group.latest) }, { onMore(group.latest) })
            }
        }
    }
}

/** A call as a small tile: the picture of the contact, who, the arrow of the way it went, the time and the length; a missed one is in red, a run of the same ones has a count. */
@Composable
private fun CallTile(group: CallGroup, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val colors = LocalMetroColors.current
    val item = group.latest
    val tint = if (item.missed) CallRed else colors.subtle
    val base = if (item.missed) CallRed else LocalAccent.current
    Row(
        modifier.fillMaxWidth().background(base.copy(alpha = 0.16f)).metroPress(onClick = onClick, onLongClick = onLongClick).testTag("calls:call:${item.date}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ContactAvatar(item.name, number = item.number, size = 56.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 6.dp)) {
            MetroText(if (item.name == item.number) prettyNumber(item.number) else item.name, size = 20.sp, color = if (item.missed) CallRed else colors.foreground, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                CallKindIcon(kindOf(item), tint, 16.dp, Modifier.padding(end = 6.dp))
                MetroText(com.metrowin.launcher.ui.start.whenText(item.date), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                if (item.duration > 0) MetroText(" · " + clock(item.duration), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
            }
        }
        if (group.count > 1) {
            MetroText(group.count.toString(), size = 14.sp, weight = FontWeight.SemiBold, color = Color.White, modifier = Modifier.padding(end = 12.dp).background(tint).padding(horizontal = 7.dp, vertical = 2.dp))
        }
    }
}

/** What can be done with the number of a call: call, write, open the contact (or add it when nobody has it), copy the number, block it. */
@Composable
private fun CallActions(call: RecentCall, onCall: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val known = call.name != call.number
    val contact by produceState<Uri?>(null, call.number) { value = if (known) withContext(Dispatchers.IO) { contactOf(context, call.number) } else null }
    DialogFrame(onCancel = onDismiss) {
        MetroText(call.name, size = 22.sp, maxLines = 1)
        if (known) MetroText(prettyNumber(call.number), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(stringResource(R.string.calls3_call), Modifier.weight(1f).testTag("calls:act:call")) { onCall(call.number) }
            MetroButton(stringResource(R.string.dialer_send_sms), Modifier.weight(1f).testTag("calls:act:sms")) {
                onDismiss()
                runCatching { context.startActivity(Intent(context, MessagesActivity::class.java).putExtra(MessagesActivity.EXTRA_ADDRESS, call.number).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
        if (known) {
            contact?.let { uri ->
                MetroButton(stringResource(R.string.calls3_open_contact), Modifier.fillMaxWidth().testTag("calls:act:contact")) {
                    onDismiss()
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
        } else {
            MetroButton(stringResource(R.string.dialer_add_contact), Modifier.fillMaxWidth().testTag("calls:act:add")) {
                onDismiss()
                runCatching { context.startActivity(ContactImporter.createInsertIntent(number = call.number)) }
            }
        }
        MetroButton(stringResource(R.string.calls3_copy), Modifier.fillMaxWidth().testTag("calls:act:copy")) {
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(call.number, call.number))
            MetroToast.show(context, R.string.calls3_copied)
            onDismiss()
        }
        if (DialerRole.canBlock(context)) {
            MetroButton(stringResource(R.string.dialer_block), Modifier.fillMaxWidth().testTag("calls:act:block")) { DialerRole.block(context, call.number); onDismiss() }
        }
    }
}

/** The contact that has [number], as the address the contacts app opens; null when nobody has it or the contacts cannot be read. Blocking. */
private fun contactOf(context: android.content.Context, number: String): Uri? {
    if (!LivePermissions.isGranted(context, LivePermissions.contacts)) return null
    return runCatching {
        context.contentResolver.query(
            Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
            arrayOf(ContactsContract.PhoneLookup._ID, ContactsContract.PhoneLookup.LOOKUP_KEY), null, null, null,
        )?.use { if (it.moveToFirst()) ContactsContract.Contacts.getLookupUri(it.getLong(0), it.getString(1)) else null }
    }.getOrNull()
}

/** The numbers of the log, as tiles that count up and bars that grow: the totals, the talk of the day and of the week, the calls of each of the last days, the busiest hour, who was called most. */
@Composable
private fun StatsPage(calls: List<RecentCall>?) {
    if (calls == null) {
        com.metrowin.launcher.ui.pages.PageNote(stringResource(R.string.calls3_loading))
        return
    }
    if (calls.isEmpty()) {
        EmptyState(Glyph.CallHistory, stringResource(R.string.dialer_no_history), Modifier.testTag("calls:empty"))
        return
    }
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val stats = remember(calls) { CallHistory.stats(calls, top = TOP) }
    val days = remember(calls) { CallHistory.perDay(calls, DAYS) }
    val hours = remember(calls) { CallHistory.byHour(calls) }
    val busiest = CallHistory.busiestHour(hours)
    val today = remember(calls) { CallHistory.talkSecondsToday(calls) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("calls:stats"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatTile(stats.total, stringResource(R.string.calls3_total), accent, 0, Modifier.weight(1f))
            StatTile(stats.missed, stringResource(R.string.dialer_filter_missed), CallRed, 1, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatTile(stats.received, stringResource(R.string.dialer_filter_received), CallGreen, 2, Modifier.weight(1f))
            StatTile(stats.sent, stringResource(R.string.dialer_filter_sent), accent, 3, Modifier.weight(1f))
        }
        Heading(stringResource(R.string.calls3_talk))
        MetroText(stringResource(R.string.calls3_talk_today, clock(today.toInt())), size = 18.sp, weight = FontWeight.Normal)
        MetroText(stringResource(R.string.calls3_talk_week, clock(days.sumOf { it.seconds }.toInt())), size = 18.sp, weight = FontWeight.Normal)
        Heading(stringResource(R.string.calls3_per_day))
        val most = days.maxOf { it.calls }.coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().height(BAR_AREA + 40.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            days.forEachIndexed { i, d ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    MetroText(d.calls.toString(), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle)
                    Box(Modifier.fillMaxWidth().height(BAR_AREA * rememberGrow(d.calls.toFloat() / most, i * BAR_STEP_MS)).background(accent))
                    MetroText(d.day.dayOfWeek.initial(), size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        busiest?.let { hour ->
            Heading(stringResource(R.string.calls3_busiest))
            MetroText("%02d:00 – %02d:59".format(hour, hour), size = 18.sp, weight = FontWeight.Normal)
            val peak = hours.max().coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(HOUR_AREA), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                hours.forEachIndexed { h, n ->
                    Box(Modifier.weight(1f).height(HOUR_AREA * rememberGrow(n.toFloat() / peak, h * HOUR_STEP_MS).coerceAtLeast(0.02f)).background(if (h == hour) accent else accent.copy(alpha = 0.35f)))
                }
            }
        }
        if (stats.top.isNotEmpty()) {
            Heading(stringResource(R.string.calls3_top))
            val best = stats.top.first().second.coerceAtLeast(1)
            stats.top.forEachIndexed { i, (name, n) ->
                Column {
                    Row(Modifier.fillMaxWidth()) { MetroText(name, size = 18.sp, maxLines = 1, modifier = Modifier.weight(1f)); MetroText(pluralStringResource(R.plurals.calls3_n_calls, n, n), size = 14.sp, weight = FontWeight.Normal, color = colors.subtle) }
                    Box(Modifier.padding(top = 2.dp).fillMaxWidth(rememberGrow(n.toFloat() / best, i * BAR_STEP_MS)).height(6.dp).background(accent))
                }
            }
        }
        Box(Modifier.height(16.dp))
    }
}

@Composable
private fun StatTile(value: Int, label: String, color: Color, index: Int, modifier: Modifier) {
    Column(modifier.background(color.copy(alpha = 0.85f)).padding(12.dp).testTag("calls:stat:$index")) {
        MetroText(rememberCountUp(value, delayMs = index * BAR_STEP_MS).toString(), size = 36.sp, color = Color.White, maxLines = 1)
        MetroText(label, size = 14.sp, weight = FontWeight.Normal, color = Color.White.copy(alpha = 0.9f), maxLines = 1)
    }
}

@Composable
private fun Heading(text: String) {
    MetroText(text, size = 14.sp, weight = FontWeight.SemiBold, color = LocalAccent.current, modifier = Modifier.padding(top = 6.dp))
}

private fun DayOfWeek.initial(): String = getDisplayName(TextStyle.NARROW, Locale.getDefault())

private const val SCAN = 2000
private const val DAYS = 7
private const val TOP = 3
private const val CASCADE = 12
private const val BAR_STEP_MS = 70
private const val HOUR_STEP_MS = 25
private val BAR_AREA = 110.dp
private val HOUR_AREA = 60.dp
