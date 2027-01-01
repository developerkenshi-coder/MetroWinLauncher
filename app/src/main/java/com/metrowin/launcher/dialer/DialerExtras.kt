package com.metrowin.launcher.dialer

import android.provider.ContactsContract
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import com.metrowin.launcher.data.LivePermissions
import com.metrowin.launcher.ui.pages.PageChip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import com.metrowin.launcher.calls.DialerRole
import com.metrowin.launcher.data.RecentCall
import com.metrowin.launcher.data.SimPrefs
import com.metrowin.launcher.data.SimReader
import com.metrowin.launcher.data.SimUse
import com.metrowin.launcher.ui.components.SimSelector
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** The switches of the Phone app, with the three things the menu can open: the statistics, the blocked numbers, the texts for declining. */
@Composable
internal fun OptionsDialog(prefs: PhonePrefs, onTexts: () -> Unit, onDismiss: () -> Unit, onFilters: () -> Unit = {}) {
    val context = LocalContext.current
    var asking by remember { mutableStateOf<Int?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun clearNow() {
        scope.launch {
            val n = withContext(Dispatchers.IO) { clearCallLog(context.applicationContext) }
            com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, context.getString(R.string.dialer_clear_done, n))
        }
    }
    // The right to write the log is asked for at the first use; once it is given, the clearing goes on.
    val askWrite = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted -> if (granted && clearing) clearNow(); clearing = false }
    DialogFrame(onCancel = onDismiss, title = stringResource(R.string.dialer_options)) {
        Column(Modifier.testTag("dialer:options"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MetroToggle(stringResource(R.string.dialer_opt_confirm_quick), prefs.confirmQuickDial, { prefs.confirmQuickDial = it }, Modifier.testTag("dialer:opt:confirm"))
            MetroToggle(stringResource(R.string.dialer_opt_ask_sim), prefs.askSim, { prefs.askSim = it }, Modifier.testTag("dialer:opt:asksim"))
            SimDefaults()
            MetroToggle(stringResource(R.string.dialer_opt_quick_row), prefs.quickRow, { prefs.quickRow = it }, Modifier.testTag("dialer:opt:quickrow"))
            MetroToggle(stringResource(R.string.dialer_opt_key_tones), prefs.keyTones, { prefs.keyTones = it }, Modifier.testTag("dialer:opt:tones"))
            MetroToggle(stringResource(R.string.dialer_opt_day_headers), prefs.dayHeaders, { prefs.dayHeaders = it }, Modifier.testTag("dialer:opt:days"))
            MetroToggle(stringResource(R.string.dialer_opt_timeline), prefs.timeline, { prefs.timeline = it }, Modifier.testTag("dialer:opt:timeline"))
            MetroToggle(stringResource(R.string.dialer_opt_multi_select), prefs.multiSelect, { prefs.multiSelect = it }, Modifier.testTag("dialer:opt:multi"))
            MetroToggle(stringResource(R.string.dialer_opt_page_fade), prefs.pageFade, { prefs.pageFade = it }, Modifier.testTag("dialer:opt:fade"))
            MetroToggle(stringResource(R.string.dialer_opt_big_text), prefs.bigText, { prefs.bigText = it }, Modifier.testTag("dialer:opt:big"))
            MetroToggle(stringResource(R.string.dialer_opt_ring_animation), prefs.ringAnimation, { prefs.ringAnimation = it }, Modifier.testTag("dialer:opt:rings"))
            MetroToggle(stringResource(R.string.dialer_opt_audio_picker), prefs.audioPicker, { prefs.audioPicker = it }, Modifier.testTag("dialer:opt:audio"))
            MetroToggle(stringResource(R.string.dialer_opt_swipe_answer), prefs.swipeAnswer, { prefs.swipeAnswer = it }, Modifier.testTag("dialer:opt:swipe"))
            MetroToggle(stringResource(R.string.dialer_opt_car_mode), prefs.carMode, { prefs.carMode = it }, Modifier.testTag("dialer:opt:car"))
            MetroToggle(stringResource(R.string.dialer_opt_decline_message), prefs.declineMessage, { prefs.declineMessage = it }, Modifier.testTag("dialer:opt:declinetext"))
            MetroToggle(stringResource(R.string.dialer_opt_flip), prefs.flipSilence, { prefs.flipSilence = it }, Modifier.testTag("dialer:opt:flip"))
            MetroToggle(stringResource(R.string.dialer_opt_flash), prefs.ringFlash, { prefs.ringFlash = it }, Modifier.testTag("dialer:opt:flash"))
            MetroToggle(stringResource(R.string.dialer_opt_buzz), prefs.minuteBuzz, { prefs.minuteBuzz = it }, Modifier.testTag("dialer:opt:buzz"))
            MetroToggle(stringResource(R.string.dialer_opt_after_call), prefs.afterCall, { prefs.afterCall = it }, Modifier.testTag("dialer:opt:aftercall"))
            MetroToggle(stringResource(R.string.dialer_opt_voicemail), prefs.voicemailAlert, { prefs.voicemailAlert = it }, Modifier.testTag("dialer:opt:voicemail"))
            MetroToggle(stringResource(R.string.dialer_opt_backup_keys), prefs.backupKeys, { prefs.backupKeys = it }, Modifier.testTag("dialer:opt:backupkeys"))
        }
        // Old calls taken out every day: a choice of days, asked once before the first time.
        MetroText(stringResource(R.string.dialer_cleanup_title), size = 16.sp, color = LocalAccent.current, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.dialer_off), prefs.cleanupDays == 0, "dialer:cleanup:0") { prefs.cleanupDays = 0; CallCleanupWork.schedule(context.applicationContext, 0) }
            CallCleanup.CHOICES.forEach { days ->
                PageChip(stringResource(R.string.dialer_days, days), prefs.cleanupDays == days, "dialer:cleanup:$days") {
                    if (prefs.cleanupConfirmed) {
                        prefs.cleanupDays = days
                        if (!LivePermissions.isGranted(context, android.Manifest.permission.WRITE_CALL_LOG)) askWrite.launch(android.Manifest.permission.WRITE_CALL_LOG)
                        CallCleanupWork.schedule(context.applicationContext, days)
                    } else asking = days
                }
            }
        }
        // The minutes of talk of the billing period (the day is the one of Data Sense) that raise a notification.
        MetroText(stringResource(R.string.dialer_minutes_opt), size = 16.sp, color = LocalAccent.current, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.dialer_off), prefs.minutesLimit == 0, "dialer:minutes:0") { prefs.minutesLimit = 0 }
            listOf(100, 200, 300, 500, 1000).forEach { m -> PageChip(stringResource(R.string.dialer_minutes_value, m), prefs.minutesLimit == m, "dialer:minutes:$m") { prefs.minutesLimit = m } }
        }
        MetroButton(stringResource(R.string.dialer_clear_log), Modifier.fillMaxWidth().padding(top = 8.dp).testTag("dialer:clear"), role = com.metrowin.launcher.ui.components.ButtonRole.Danger) { asking = -1 }
        MetroButton(stringResource(R.string.dialer_opt_filters), Modifier.fillMaxWidth().padding(top = 8.dp).testTag("dialer:opt:filters"), onClick = onFilters)
        PageNote(stringResource(R.string.dialer_opt_decline_note))
        MetroButton(stringResource(R.string.dialer_opt_edit_texts), Modifier.fillMaxWidth().testTag("dialer:opt:edittexts"), onClick = onTexts)
    }
    if (asking == -1) {
        DialogFrame(onCancel = { asking = null }, title = stringResource(R.string.dialer_clear_title)) {
            PageNote(stringResource(R.string.dialer_clear_ask), Modifier.testTag("dialer:clear:ask"))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroButton(stringResource(R.string.dialer_clear_yes), Modifier.weight(1f).testTag("dialer:clear:yes"), role = com.metrowin.launcher.ui.components.ButtonRole.Danger) {
                    asking = null
                    if (LivePermissions.isGranted(context, android.Manifest.permission.WRITE_CALL_LOG)) clearNow() else { clearing = true; askWrite.launch(android.Manifest.permission.WRITE_CALL_LOG) }
                }
                MetroButton(stringResource(android.R.string.cancel), Modifier.weight(1f), onClick = { asking = null })
            }
        }
    }
    asking?.takeIf { it > 0 }?.let { days ->
        DialogFrame(onCancel = { asking = null }, title = stringResource(R.string.dialer_cleanup_ask_title)) {
            PageNote(stringResource(R.string.dialer_cleanup_ask, days), Modifier.testTag("dialer:cleanup:ask"))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroButton(stringResource(android.R.string.ok), Modifier.weight(1f).testTag("dialer:cleanup:yes")) {
                    prefs.cleanupConfirmed = true
                    prefs.cleanupDays = days
                    if (!LivePermissions.isGranted(context, android.Manifest.permission.WRITE_CALL_LOG)) askWrite.launch(android.Manifest.permission.WRITE_CALL_LOG)
                    CallCleanupWork.schedule(context.applicationContext, days)
                    asking = null
                }
                MetroButton(stringResource(android.R.string.cancel), Modifier.weight(1f), onClick = { asking = null })
            }
        }
    }
}

/** The filters of calls coming in: ring without sound for strangers (in the hours chosen), and refuse the numbers that start like a prefix of the list. */
@Composable
internal fun FiltersDialog(prefs: PhonePrefs, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var prefixes by remember { mutableStateOf(prefs.blockPrefixes.joinToString(", ")) }
    val role = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { }
    val roleIntent = remember {
        if (android.os.Build.VERSION.SDK_INT >= 29) context.getSystemService(android.app.role.RoleManager::class.java)?.takeIf { it.isRoleAvailable(android.app.role.RoleManager.ROLE_CALL_SCREENING) }
            ?.createRequestRoleIntent(android.app.role.RoleManager.ROLE_CALL_SCREENING) else null
    }
    DialogFrame(onCancel = { prefs.blockPrefixes = CallScreen.parsePrefixes(prefixes); onDismiss() }, title = stringResource(R.string.dialer_opt_filters)) {
        MetroToggle(stringResource(R.string.dialer_screen_unknown), prefs.silenceUnknown, { prefs.silenceUnknown = it }, Modifier.testTag("dialer:screen:unknown"))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Triple(R.string.dialer_screen_always, 0, 0), Triple(R.string.dialer_screen_night, 22, 7), Triple(R.string.dialer_screen_day, 7, 22)).forEach { (label, from, to) ->
                PageChip(stringResource(label), prefs.screenFrom == from && prefs.screenTo == to, "dialer:screen:$from") { prefs.screenFrom = from; prefs.screenTo = to }
            }
        }
        PageNote(stringResource(R.string.dialer_screen_note))
        MetroText(stringResource(R.string.dialer_screen_prefixes), size = 16.sp, color = LocalAccent.current, modifier = Modifier.padding(top = 8.dp))
        MetroTextField(prefixes, { prefixes = it.take(200) }, stringResource(R.string.dialer_screen_prefixes_hint), Modifier.testTag("dialer:screen:prefixes"))
        PageNote(stringResource(R.string.dialer_screen_prefixes_note))
        if (roleIntent != null && !DialerRole.isDefault(context)) MetroButton(stringResource(R.string.dialer_screen_role), Modifier.fillMaxWidth().testTag("dialer:screen:role")) { role.launch(roleIntent) }
        MetroButton(stringResource(android.R.string.ok), Modifier.fillMaxWidth().testTag("dialer:screen:ok")) { prefs.blockPrefixes = CallScreen.parsePrefixes(prefixes); onDismiss() }
    }
}

/** The texts offered when a call is declined with a message: three, edited here; a blank one is not offered, and emptying all of them gives the standard ones back. */
@Composable
internal fun DeclineTextsDialog(prefs: PhonePrefs, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val standard = remember { listOf(R.string.incall_text_busy, R.string.incall_text_later, R.string.incall_text_driving).map(context::getString) }
    val fields = remember { mutableStateOf((prefs.declineTexts ?: standard).let { list -> List(PhonePrefs.TEXT_COUNT) { list.getOrElse(it) { "" } } }) }
    DialogFrame(onCancel = onDismiss, title = stringResource(R.string.dialer_opt_edit_texts)) {
        fields.value.forEachIndexed { index, text ->
            MetroTextField(text, { value -> fields.value = fields.value.toMutableList().also { it[index] = value.take(MAX_TEXT) } }, stringResource(R.string.dialer_text_hint), Modifier.testTag("dialer:text:$index"))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(android.R.string.ok), Modifier.weight(1f).testTag("dialer:text:ok")) {
                val kept = fields.value.map { it.trim() }
                prefs.declineTexts = if (kept.all { it.isEmpty() }) null else kept
                onDismiss()
            }
            MetroButton(stringResource(android.R.string.cancel), Modifier.weight(1f), onClick = onDismiss)
        }
    }
}

/** The numbers of the last 30 days: how many, how long, with whom most. */
@Composable
internal fun StatsDialog(calls: List<RecentCall>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val stats = remember(calls) { CallHistory.stats(calls, System.currentTimeMillis() - TimeUnit.DAYS.toMillis(DAYS)) }
    DialogFrame(onCancel = onDismiss, title = stringResource(R.string.dialer_stats_title)) {
        Column(Modifier.testTag("dialer:stats"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PageNote(stringResource(R.string.dialer_stats_period, DAYS.toInt()))
            StatRow(stringResource(R.string.dialer_stats_total), stats.total.toString())
            StatRow(stringResource(R.string.dialer_stats_received), stats.received.toString())
            StatRow(stringResource(R.string.dialer_stats_sent), stats.sent.toString())
            StatRow(stringResource(R.string.dialer_stats_missed), stats.missed.toString())
            StatRow(stringResource(R.string.dialer_stats_talk), durationText(stats.talkSeconds))
            StatRow(stringResource(R.string.dialer_stats_longest), durationText(stats.longestSeconds.toLong()))
            val cycle = remember { billingCycleStart(context) }
            StatRow(stringResource(R.string.dialer_stats_billing), stringResource(R.string.dialer_minutes_value, MinutesAlert.minutes(calls, cycle).toInt()))
            if (stats.top.isNotEmpty()) {
                PageNote(stringResource(R.string.dialer_stats_top), Modifier.padding(top = 8.dp))
                stats.top.forEach { (name, count) -> StatRow(name, count.toString()) }
            }
        }
        MetroButton(stringResource(android.R.string.ok), Modifier.fillMaxWidth(), onClick = onDismiss)
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MetroText(label, size = 18.sp, weight = FontWeight.Normal, maxLines = 1, modifier = Modifier.weight(1f))
        MetroText(value, size = 18.sp, color = LocalAccent.current)
    }
}

/** The numbers on the blocklist of Android, each with a way to take it off. Only the phone app of the phone can keep that list. */
@Composable
internal fun BlockedDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var reload by remember { mutableStateOf(0) }
    val blocked by produceState<List<Pair<Long, String>>?>(null, reload) { value = withContext(Dispatchers.IO) { DialerRole.blocked(context) } }
    DialogFrame(onCancel = onDismiss, title = stringResource(R.string.dialer_blocked_title)) {
        val list = blocked
        when {
            list == null -> Unit
            list.isEmpty() -> PageNote(stringResource(if (DialerRole.canBlock(context)) R.string.dialer_blocked_none else R.string.dialer_blocked_not_default), Modifier.testTag("dialer:blocked:none"))
            else -> list.forEach { (id, number) ->
                Row(Modifier.fillMaxWidth().testTag("dialer:blocked:$id"), verticalAlignment = Alignment.CenterVertically) {
                    MetroText(prettyNumber(number), size = 20.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    MetroText(
                        stringResource(R.string.dialer_unblock), size = 16.sp, weight = FontWeight.Normal, color = LocalAccent.current,
                        modifier = Modifier.testTag("dialer:unblock:$id").metroPress(onClick = { DialerRole.unblock(context, id); reload++ }).padding(vertical = 12.dp, horizontal = 8.dp),
                    )
                }
            }
        }
        MetroButton(stringResource(android.R.string.ok), Modifier.fillMaxWidth(), onClick = onDismiss)
    }
}

/** A contact with several numbers: which one to call. [onPick] gets the chosen number. */
@Composable
internal fun NumberChooser(name: String, numbers: List<Pair<Int, String>>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    DialogFrame(onCancel = onDismiss, title = name) {
        numbers.forEach { (type, number) ->
            Column(Modifier.fillMaxWidth().testTag("dialer:choose:$number").metroPress(onClick = { onPick(number) }).padding(vertical = 8.dp)) {
                MetroText(prettyNumber(number), size = 22.sp)
                MetroText(
                    ContactsContract.CommonDataKinds.Phone.getTypeLabel(context.resources, type, "").toString(), size = 14.sp, weight = FontWeight.Normal,
                    color = LocalMetroColors.current.subtle,
                )
            }
        }
    }
}

/** The SIM for calls and the SIM for texts the phone uses when a contact has none of its own: "ask" or one of the two SIMs. Shown only with two SIMs. */
@Composable
internal fun SimDefaults() {
    val context = LocalContext.current
    val sims = remember { SimReader.read(context) }
    if (sims.size < 2) return
    val prefs = remember { SimPrefs(context) }
    var call by remember { mutableStateOf(prefs.default(SimUse.Call)) }
    var sms by remember { mutableStateOf(prefs.default(SimUse.Sms)) }
    Column(Modifier.testTag("sim:defaults")) {
        MetroText(stringResource(R.string.sim_default_title), size = 18.sp, color = LocalAccent.current, modifier = Modifier.padding(top = 8.dp))
        SimSelector(stringResource(R.string.sim_default_call), sims, call, { call = it; prefs.setDefault(SimUse.Call, it) }, "sim:default:call")
        SimSelector(stringResource(R.string.sim_default_sms), sims, sms, { sms = it; prefs.setDefault(SimUse.Sms, it) }, "sim:default:sms")
    }
}

/** A long press on a key of the keypad: asks before it calls the number kept on it. */
@Composable
internal fun QuickDialConfirm(label: String, number: String, onYes: () -> Unit, onDismiss: () -> Unit) {
    DialogFrame(onCancel = onDismiss, title = stringResource(R.string.dialer_quick_title)) {
        MetroText(label.ifBlank { prettyNumber(number) }, size = 24.sp)
        if (label.isNotBlank()) MetroText(prettyNumber(number), size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(R.string.dialer_call), Modifier.weight(1f).testTag("dialer:quick:yes"), onClick = onYes)
            MetroButton(stringResource(android.R.string.cancel), Modifier.weight(1f).testTag("dialer:quick:no"), onClick = onDismiss)
        }
    }
}

/** The length of a talk as the statistics show it: hours and minutes, or seconds for a short one. */
private fun durationText(seconds: Long): String = when {
    seconds >= 3600 -> "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else -> "%d:%02d".format(seconds / 60, seconds % 60)
}

private const val DAYS = 30L
private const val MAX_TEXT = 100
