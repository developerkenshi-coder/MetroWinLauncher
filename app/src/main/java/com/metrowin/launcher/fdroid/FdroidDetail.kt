package com.metrowin.launcher.fdroid

import com.metrowin.launcher.ui.anim.metroTween
import androidx.compose.ui.semantics.heading
import com.metrowin.launcher.ui.components.Mark
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.animateContentSize
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.metrowin.launcher.data.MiniLink
import com.metrowin.launcher.data.StartPin
import com.metrowin.launcher.sharein.ShareInActivity
import com.metrowin.launcher.todo.TodoQuick
import com.metrowin.launcher.data.UpdateInstaller
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The colours of the states (F107): the accent for installed, amber for an update, green for new, red for what to be careful about. */
object FdColors {
    val update = FdStyle.update
    val fresh = FdStyle.fresh
    val warn = FdStyle.warn
}

/** What the end of a download says, said on the main thread (F88, F176). */
fun report(context: Context, job: FdJob) {
    if (job.phase != FdPhase.Failed) return
    Handler(Looper.getMainLooper()).post { MetroToast.show(context, failText(context, job)) }
}

fun failText(context: Context, job: FdJob): String = when {
    job.reason != 0 -> context.getString(job.reason)
    job.error == FdError.Disk && job.detail.toLongOrNull() != null -> context.getString(R.string.fd_err_disk_need, Formatter.formatShortFileSize(context, job.detail.toLong()))
    job.error != FdError.None -> context.getString(errorRes(job.error))
    else -> context.getString(R.string.fd_download_failed)
}

/** Opens a page in the browser the user chose (never in the app) (F143, F144, F310). Only http and https, and without the parameters that only say where the visitor came from (F309). */
fun openUrl(context: Context, url: String) {
    if (!FdGuard.openable(url)) return
    val address = Uri.parse(FdGuard.cleanUrl(url))
    val browser = FdStore(context).browser
    val chosen = browser.isNotEmpty() && runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, address).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(browser).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    if (chosen) return
    runCatching {
        val browsers = Intent(Intent.ACTION_VIEW).addCategory(Intent.CATEGORY_BROWSABLE).setData(Uri.fromParts("http", "", null))
        context.startActivity(Intent(Intent.ACTION_VIEW, address).addCategory(Intent.CATEGORY_BROWSABLE).apply { selector = browsers }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

fun copyText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("F-Droid", text))
    MetroToast.show(context, R.string.fd_copied)
}

/** How long ago, in words, for the days between two times (F145). */
@Composable
fun agoText(ms: Long, now: Long): String {
    val days = ((now - ms) / 86_400_000L).toInt()
    return when {
        days < 1 -> stringResource(R.string.fd_ago_today)
        days == 1 -> stringResource(R.string.fd_ago_yesterday)
        days < 60 -> stringResource(R.string.fd_ago_days, days)
        days < 730 -> stringResource(R.string.fd_ago_months, days / 30)
        else -> stringResource(R.string.fd_ago_years, days / 365)
    }
}

/** What a download says now: how far, how fast, how long, and the hash that was checked (F172, F193, F194). */
@Composable
fun jobText(job: FdJob): String {
    val context = LocalContext.current
    val hash = job.hash.take(16)
    val note = if (job.note != 0) " · " + stringResource(job.note) else ""
    return when (job.phase) {
        FdPhase.WaitingWifi -> stringResource(if (job.limited) R.string.fd_ph_limit else R.string.fd_ph_wifi, Formatter.formatShortFileSize(context, job.total))
        FdPhase.Queued -> stringResource(R.string.fd_ph_queued)
        FdPhase.Downloading -> stringResource(R.string.fd_downloading, job.percent) +
            (if (job.total > 0) " · " + stringResource(R.string.fd_band_of, Formatter.formatShortFileSize(context, job.done), Formatter.formatShortFileSize(context, job.total)) else "") +
            (if (job.speed > 0) " · " + Formatter.formatShortFileSize(context, job.speed) + "/s" else "") +
            (job.etaSeconds.takeIf { it >= 0 }?.let { " · " + stringResource(R.string.fd_ph_eta, if (it >= 60) "${it / 60} min ${it % 60} s" else "$it s") } ?: "")
        FdPhase.Paused -> stringResource(R.string.fd_ph_paused, job.percent)
        FdPhase.Verifying -> stringResource(R.string.fd_ph_verify)
        FdPhase.Installing -> stringResource(
            when { job.viaShizuku -> R.string.fd_ph_silent; job.waitingTurn -> R.string.fd_ph_turn; job.confirming -> R.string.fd_ph_confirm; else -> R.string.fd_ph_install },
        ) + " · " + stringResource(R.string.fd_ph_hash, hash) + note + (if (job.permWarn.isNotEmpty()) " · " + stringResource(R.string.fd_perm_differ, job.permWarn) else "")
        FdPhase.Done -> stringResource(if (job.mode == FdMode.Save) R.string.fd_dl_saved else R.string.fd_dl_ok) + " · " + stringResource(R.string.fd_ph_hash, hash)
        FdPhase.Failed -> failText(context, job) + if (job.detail.isNotEmpty() && job.reason != 0 && job.error == FdError.None) " (" + job.detail + ")" else ""
        FdPhase.WaitingPermission -> stringResource(R.string.fd_ph_permission)
        FdPhase.Retrying -> stringResource(R.string.fd_ph_retry, job.retries, ((job.retryAt - System.currentTimeMillis()) / 1000).toInt().coerceAtLeast(0))
    }
}

/** The words said out loud when a download comes to a new stage (F405); null for the wait in the queue and for what needs no word. Not said for each percent. */
fun announceText(context: Context, job: FdJob): String? = when (job.phase) {
    FdPhase.Downloading -> context.getString(R.string.fd_downloading, job.percent)
    FdPhase.Paused -> context.getString(R.string.fd_ph_paused, job.percent)
    FdPhase.Verifying -> context.getString(R.string.fd_ph_verify)
    FdPhase.Installing -> context.getString(if (job.confirming) R.string.fd_ph_confirm else R.string.fd_ph_install)
    FdPhase.Done -> context.getString(if (job.mode == FdMode.Save) R.string.fd_dl_saved else R.string.fd_dl_ok)
    FdPhase.Failed -> failText(context, job)
    FdPhase.WaitingPermission -> context.getString(R.string.fd_ph_permission)
    else -> null
}

/** The state of one download and the buttons that fit it: pause, cancel, go on, download anyway, try again (F112, F172, F173, F187, F190). */
@Composable
fun FdJobBlock(job: FdJob, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val id = job.app.id
    var details by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // The three stages as squares, while the download is on its way (FG63).
        if (job.phase == FdPhase.Downloading || job.phase == FdPhase.Verifying || job.phase == FdPhase.Installing) FdPhaseSquares(job)
        if (job.phase == FdPhase.Downloading || job.phase == FdPhase.Queued || job.phase == FdPhase.Paused) FdBand(job)
        else if (job.phase == FdPhase.Failed) {
            FdFailure(job)
            MetroText(stringResource(R.string.fd_details), size = 14.sp, color = accentText(), maxLines = 2, modifier = Modifier.heightIn(min = 48.dp).testTag("fd:job:details").metroPress(onClick = { details = true }).padding(vertical = 12.dp))
        } else if (job.phase == FdPhase.Done) FdDone(job) else PageNote(jobText(job), Modifier.testTag("fd:job:text"))
        if (details) FdFailDetails(job) { details = false }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (job.phase) {
                FdPhase.Downloading, FdPhase.Queued -> {
                    MetroButton(stringResource(R.string.fd_pause), Modifier.weight(1f).testTag("fd:job:pause")) { FdTransfers.pause(id) }
                    MetroButton(stringResource(R.string.fd_cancel), Modifier.weight(1f).testTag("fd:job:cancel")) { FdTransfers.cancel(context, id) }
                }
                FdPhase.Paused -> {
                    MetroButton(stringResource(R.string.fd_resume), Modifier.weight(1f).testTag("fd:job:resume"), ButtonRole.Primary) { FdTransfers.resume(context, id) }
                    MetroButton(stringResource(R.string.fd_cancel), Modifier.weight(1f)) { FdTransfers.cancel(context, id) }
                }
                FdPhase.WaitingWifi -> {
                    MetroButton(stringResource(R.string.fd_anyway), Modifier.weight(1f).testTag("fd:job:anyway"), ButtonRole.Primary) { FdTransfers.force(context, id) }
                    MetroButton(stringResource(R.string.fd_cancel), Modifier.weight(1f)) { FdTransfers.cancel(context, id) }
                }
                FdPhase.Done -> MetroButton(stringResource(R.string.fd_close), Modifier.weight(1f)) { FdTransfers.dismiss(id) }
                FdPhase.Installing -> if (!job.viaShizuku && !job.waitingTurn) MetroButton(stringResource(R.string.fd_cancel_install), Modifier.weight(1f).testTag("fd:job:cancelinstall")) { FdTransfers.cancelInstall(context, id) }
                FdPhase.WaitingPermission -> {
                    MetroButton(stringResource(R.string.fd_guide_open), Modifier.weight(1f).testTag("fd:job:permission"), ButtonRole.Primary) { UpdateInstaller.openPermissionScreen(context) }
                    MetroButton(stringResource(R.string.fd_cancel), Modifier.weight(1f)) { FdTransfers.cancel(context, id) }
                }
                FdPhase.Retrying -> {
                    MetroButton(stringResource(R.string.fd_retry), Modifier.weight(1f).testTag("fd:job:retry"), ButtonRole.Primary) { FdTransfers.resume(context, id) }
                    MetroButton(stringResource(R.string.fd_cancel), Modifier.weight(1f)) { FdTransfers.cancel(context, id) }
                }
                FdPhase.Failed -> {
                    if (job.reason == 0 || job.reason !in FdInstall.refused) MetroButton(stringResource(R.string.fd_retry), Modifier.weight(1f).testTag("fd:job:retry"), ButtonRole.Primary) { FdTransfers.resume(context, id) }
                    MetroButton(stringResource(R.string.fd_close), Modifier.weight(1f)) { FdTransfers.dismiss(id) }
                }
                else -> Unit
            }
        }
    }
}

private enum class Tab(val label: Int) {
    Info(R.string.fd_t_info), Versions(R.string.fd_t_versions), Permissions(R.string.fd_t_perms), Related(R.string.fd_t_related), Tech(R.string.fd_t_tech),
}

/** Everything the page loads for one app. */
private class Loaded(val app: FdApp, val versions: List<FdVersion>, val antiWords: Map<String, String>)

/** What the phone knows of the app on it: its certificates, who put it there and when, and (with usage access) the last use and the space. */
private class Local(val signers: Set<String>, val source: String?, val first: Long, val last: Long?, val bytes: Long?, val known: Boolean)

/**
 * The page of one app, the whole page (F98), in pages that are touched to change (F171): what it is and where it stands on the phone, its releases
 * with their notes, what it asks for in plain words, the apps next to it, and the technical facts. A swipe to the side moves to the app before or
 * after in the list it was opened from (F99).
 */
@Composable
fun FdAppPage(
    id: String, ui: FdUi, db: FdDb, store: FdStore, version: Int, onBack: () -> Unit, onFavorite: () -> Unit, onSwipe: (Int) -> Unit, onOther: (FdApp) -> Unit,
    askData: (Long, () -> Unit) -> Unit, guide: FdGuide, onRemove: (FdApp) -> Unit, modifier: Modifier = Modifier, wide: Boolean = false,
) {
    val context = LocalContext.current
    var beta by remember(id) { mutableStateOf(id in store.beta()) }
    val loaded by produceState<Loaded?>(null, id, version) {
        value = withContext(Dispatchers.IO) { db.get(id)?.let { Loaded(it, db.versions(id), FdNames.antiDescriptions(context) + db.labels("antid")) } }
    }
    val data = loaded ?: run {
        Column(modifier.fillMaxSize().padding(24.dp)) { PageNote(stringResource(R.string.fd_gone)); MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { onBack() } }
        return
    }
    val app = data.app
    val versions = data.versions
    // The release shown: the newest that runs here; with the beta channel on, the newest of all that runs here.
    val shown = if (beta) versions.filter { it.compat.isEmpty() }.maxByOrNull { it.code }?.takeIf { it.code > app.versionCode } else null
    val current = if (shown == null) app else app.withVersion(shown)
    val have = ui.installed[id]
    val job = FdTransfers.jobs[id]
    val system = id in ui.system
    val local by produceState<Local?>(null, id, have, job?.phase == FdPhase.Done) {
        value = withContext(Dispatchers.IO) {
            val info = FdInstall.installed(context, id)
            if (info == null) Local(emptySet(), null, 0, null, null, false) else {
                val src = FdInstall.source(context, id)
                val use = FdInstall.usage(context, id)
                Local(FdInstall.signersOf(info), src?.let { FdInstall.sourceName(context, it.first) }, src?.second ?: 0, use.first, use.second, true)
            }
        }
    }
    val signers = local?.signers.orEmpty()
    val differs = FdInstallCheck.differs(signers, current.signer)

    var tab by rememberSaveable(id) { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    var confirm by remember { mutableStateOf<Pair<List<String>, () -> Unit>?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var toolsOpen by remember { mutableStateOf(false) }
    var whyOpen by remember { mutableStateOf(false) }
    var szOpen by remember { mutableStateOf(false) }
    var usersOpen by remember { mutableStateOf(false) }
    var forUser by remember { mutableStateOf(-1) }
    var swipe = 0f

    // What is on the phone is told before an install starts: what could go wrong, what the new release adds (F212, F213, F252, F253, F254, F271).
    fun install(v: FdVersion?, open: Boolean, mode: FdMode = FdMode.Install, saveTo: Uri? = null) {
        val target = v ?: shown?.takeIf { it.code == current.versionCode }
        val code = v?.code ?: current.versionCode
        val down = have != null && code < have
        val unsigned = FdInstallCheck.differs(signers, v?.signer ?: current.signer)
        fun go() {
            val start = { askData(v?.size ?: current.size) { FdTransfers.start(context, current, v ?: target, down, open, mode = mode, user = forUser, saveTo = saveTo) { report(context, it) } } }
            if (mode == FdMode.Save) start() else guide.require(context, start)
        }
        val warnings = ArrayList<String>()
        if (mode == FdMode.Install) {
            if (have == null) FdGuard.grave(v?.permissions ?: current.permissions).let { if (it.isNotEmpty()) warnings += context.getString(R.string.fd_grave_warn, it.joinToString()) }
            if (down) warnings += context.getString(R.string.fd_downgrade_warn)
            if (unsigned) warnings += context.getString(R.string.fd_sign_warn)
            if (id == context.packageName) warnings += context.getString(R.string.fd_self_warn)
            if (have != null && FdInstall.inUse(context, id)) warnings += context.getString(R.string.fd_running_warn)
            if (have != null && code > have) {
                val old = versions.firstOrNull { it.code == have }
                val newPerms = FdUpdates.added(old?.permissions, v?.permissions ?: current.permissions).filter { FdPerms.risk(it) != FdRisk.Low }
                val newAnti = FdUpdates.added(old?.anti, v?.anti ?: current.anti)
                if (newPerms.isNotEmpty()) warnings += context.getString(R.string.fd_up_perms, newPerms.joinToString { it.substringAfterLast('.') })
                if (newAnti.isNotEmpty()) warnings += context.getString(R.string.fd_up_anti, newAnti.joinToString())
            }
        }
        if (warnings.isEmpty()) go() else confirm = warnings to ::go
    }

    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.android.package-archive")) { uri -> if (uri != null) install(null, false, FdMode.Save, uri) }

    // An app that cannot be updated over (another key) is taken off and put on again; the data of the app goes (F254).
    val removed = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (FdInstall.installed(context, id) == null) guide.require(context) { askData(current.size) { FdTransfers.start(context, current, shown?.takeIf { it.code == current.versionCode }) { report(context, it) } } }
    }
    fun replace() {
        confirm = listOf(context.getString(R.string.fd_replace_warn)) to {
            runCatching { removed.launch(Intent(Intent.ACTION_DELETE, Uri.parse("package:$id")).putExtra(Intent.EXTRA_RETURN_RESULT, true)) }
            Unit
        }
    }

    val land = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && !wide
    val density = LocalDensity.current
    // A faint wash of the colour of the icon behind the page (FG62); the bar with the small icon comes down once the title has scrolled away (FG61).
    val tone = remember(current.iconUrl, id) { FdStyle.tint(FdImages.toneOf(context, current.iconUrl), id) }
    val headAccent = FdStyle.headAccent(FdImages.toneOf(context, current.iconUrl), LocalMetroColors.current.background, accentText())
    val showBar = !land && scroll.value > with(density) { 160.dp.toPx() }
    val canAct = (job == null || job.phase == FdPhase.Done || job.phase == FdPhase.Failed) && current.compat.isEmpty() && !system && !store.on(FdOption.CatalogOnly)
    val barLabel = if (!canAct) null else stringResource(when { have == null -> R.string.fd_install; current.versionCode > have -> R.string.fd_update; else -> R.string.fd_open })
    Box(
        modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tone.copy(alpha = 0.16f), Color.Transparent), endY = with(density) { 420.dp.toPx() })).pointerInput(id) {
            detectHorizontalDragGestures(onDragEnd = { if (swipe > 160f) onSwipe(-1) else if (swipe < -160f) onSwipe(1); swipe = 0f }, onDragCancel = { swipe = 0f }) { _, d -> swipe += d }
        },
    ) {
    Column(Modifier.fillMaxSize()) {
        // The name is big at the top and shrinks as the page scrolls (F115).
        val t = if (land) 0f else (scroll.value / 300f).coerceIn(0f, 1f)
        val header: @Composable () -> Unit = {
            Column {
            Box(Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp).fillMaxWidth().height(3.dp).background(headAccent).testTag("fd:head:band"))
            Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                FdIcon(current, (96 - 48 * t).toInt())
                Column(Modifier.weight(1f)) {
                    MetroText(current.name, size = (32 - 12 * t).sp, maxLines = 2, modifier = Modifier.testTag("fd:title"))
                    // The developer in the accent, the version and the package under it (FG43).
                    if (current.author.isNotBlank()) MetroText(current.author, size = 16.sp, weight = FontWeight.Normal, color = headAccent, maxLines = 1)
                    PageNote(listOf(current.versionName, current.id).filter { it.isNotBlank() }.joinToString(" · "))
                }
            }
            }
        }
        val content: @Composable ColumnScope.() -> Unit = {
            FdTabs(Tab.entries.map { stringResource(it.label) }, tab) { tab = it }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (Tab.entries[tab]) {
                    Tab.Info -> InfoTab(current, versions, data.antiWords, ui, store, local, signers, differs, system, have, beta, { beta = it; store.setBeta(id, it) }, onFavorite, { install(null, false) }, { if (FdShizuku.silent(context, store)) onRemove(app) else runCatching { context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }, ::replace)
                    Tab.Versions -> VersionsTab(current, versions, have, signers, local?.known == true, remember(versions) { versions.filter { FdTransfers.cached(context, id, it.code).exists() }.map { it.code }.toSet() }) { v -> install(v, false) }
                    Tab.Permissions -> PermissionsTab(current)
                    Tab.Related -> RelatedTab(app, db, ui, onOther)
                    Tab.Tech -> TechTab(current, versions, signers)
                }
            }
        }
        val actions: @Composable () -> Unit = {
            if (job != null) FdJobBlock(job, Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            if (job == null || job.phase == FdPhase.Done || job.phase == FdPhase.Failed) {
                if (current.compat.isEmpty() && !system && !store.on(FdOption.CatalogOnly)) {
                    val need = !UpdateInstaller.mayInstall(context) && !FdShizuku.silent(context, store)
                    if (need) PageNote(stringResource(R.string.fd_need_permission), Modifier.padding(horizontal = 24.dp))
                    PageNote(stringResource(FdShizuku.line(context, store)), Modifier.padding(horizontal = 24.dp).metroPress(onClick = { szOpen = true }).testTag("fd:sz:line"))
                    // The main button is as wide as the page and says what the app needs: install, update or open; "and open" is a line under it (FG44).
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp)) {
                        when {
                            have == null -> {
                                MetroButton(stringResource(R.string.fd_install), Modifier.fillMaxWidth().testTag("fd:install"), ButtonRole.Primary) { install(null, false) }
                                OpenAfter(R.string.fd_install_open) { install(null, true) }
                            }
                            current.versionCode > have -> {
                                MetroButton(stringResource(R.string.fd_update), Modifier.fillMaxWidth().testTag("fd:install"), ButtonRole.Primary) { install(null, false) }
                                OpenAfter(R.string.fd_update_open) { install(null, true) }
                            }
                            else -> MetroButton(stringResource(R.string.fd_open), Modifier.fillMaxWidth().testTag("fd:open"), ButtonRole.Primary) { openApp(context, id) }
                        }
                    }
                }
            }
        }
        // On a phone held on its side the icon and the buttons stay at the left and the pages are at the right (FG97).
        if (land) Row(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.weight(0.4f).verticalScroll(rememberScrollState())) { header(); actions() }
            Column(Modifier.weight(0.6f)) { content() }
        } else { header(); content(); actions() }
        // "Open in F-Droid" only when the official client is on the phone (F185).
        val official = remember(id) { listOf("org.fdroid.fdroid", "org.fdroid.basic").firstOrNull { FdInstall.installed(context, it) != null } }
        AppBar(
            listOf(AppBarItem(if (id in ui.favorites) "♥" else "♡", stringResource(if (id in ui.favorites) R.string.fd_fav_del else R.string.fd_fav_add)) { onFavorite() }, AppBarItem(Mark.Back, stringResource(R.string.fd_close)) { onBack() }),
            menu = listOfNotNull(
                official?.let { pkg -> AppBarItem("", stringResource(R.string.fd_open_official)) { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://f-droid.org/packages/$id/")).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } },
                AppBarItem("", stringResource(R.string.fd_copy_id)) { copyText(context, id) },
                AppBarItem("", stringResource(R.string.fd_to_start)) { runCatching { context.startActivity(StartPin.intent(context, MiniLink.fdroid(id), app.name)) } },
                AppBarItem("", stringResource(R.string.fd_to_todo)) { MetroToast.show(context, if (TodoQuick.add(context, context.getString(R.string.fd_todo_text, app.name), note = "https://f-droid.org/packages/$id/")) R.string.fd_todo_done else R.string.fd_todo_full) },
                AppBarItem("", stringResource(R.string.fd_to_share_in)) { runCatching { context.startActivity(Intent(Intent.ACTION_SEND).setType("text/plain").setClass(context, ShareInActivity::class.java).putExtra(Intent.EXTRA_TEXT, app.name + "\n" + "https://f-droid.org/packages/$id/").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
                if (current.compat.isEmpty() && !system) AppBarItem("", stringResource(R.string.fd_save_only)) { install(null, false, FdMode.Save) } else null,
                if (current.compat.isEmpty() && !system) AppBarItem("", stringResource(R.string.fd_save_as)) { saveAs.launch(id + "-" + current.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".apk") } else null,
                if (have != null) AppBarItem("", stringResource(R.string.fd_export_apk)) {
                    scope.launch { val files = withContext(Dispatchers.IO) { exportApk(context, id) }; if (files.isEmpty()) MetroToast.show(context, R.string.fd_export_failed) else shareFiles(context, files) }
                } else null,
                if (have != null) AppBarItem("", stringResource(R.string.fd_why_title)) { whyOpen = true } else null,
                if (have != null) AppBarItem("", stringResource(R.string.fd_open_battery)) { runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } else null,
                if (FdShizuku.tools(context, store)) AppBarItem("", stringResource(R.string.fd_tools_title)) { toolsOpen = true } else null,
                if (current.compat.isEmpty() && !system && FdShizuku.silent(context, store)) AppBarItem("", stringResource(R.string.fd_user_title)) { usersOpen = true } else null,
            ),
        )
    }
    AnimatedVisibility(showBar, Modifier.align(Alignment.TopCenter), enter = if (LocalReduceMotion.current) EnterTransition.None else slideInVertically(metroTween(260)) { -it } + fadeIn(metroTween(260)), exit = ExitTransition.None) {
        FdTopBar(current, barLabel) { if (have == null || current.versionCode > have) install(null, false) else openApp(context, id) }
    }
    }
    confirm?.let { (texts, go) ->
        DialogFrame(onCancel = { confirm = null }, title = stringResource(R.string.fd_confirm_title)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                texts.forEach { PageNote(it) }
                MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth().testTag("fd:confirm:no"), ButtonRole.Primary) { confirm = null }
                MetroButton(stringResource(R.string.fd_go_anyway), Modifier.fillMaxWidth().testTag("fd:confirm:yes")) { confirm = null; go() }
            }
        }
    }
    if (toolsOpen) FdToolsSheet(app, have != null, {}, { toolsOpen = false })
    if (whyOpen) FdWhySheet(app, have, versions, system, differs, store) { whyOpen = false }
    if (szOpen) FdShizukuSheet(store) { szOpen = false }
    if (usersOpen) FdUserSheet({ forUser = it; install(null, false) }) { usersOpen = false }
}

@Composable
private fun OpenAfter(label: Int, onClick: () -> Unit) =
    MetroText(stringResource(label), size = 15.sp, color = accentText(), maxLines = 2, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("fd:install:open").metroPress(onClick = onClick).padding(top = 12.dp))

private fun openApp(context: Context, id: String) { runCatching { context.packageManager.getLaunchIntentForPackage(id)?.let(context::startActivity) } }

@Composable
private fun Heading(text: String) = MetroText(text, size = 15.sp, color = accentText(), maxLines = 1, modifier = Modifier.padding(top = 8.dp).semantics { heading() })

@Composable
private fun Notice(text: String, color: Color = FdColors.warn) = MetroText("⚠ $text", size = 14.sp, weight = FontWeight.Normal, color = color.readable(), maxLines = Int.MAX_VALUE)

@Composable
private fun Fact(label: Int, value: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PageNote(stringResource(label), Modifier.fillMaxWidth(0.3f))
        MetroText(value, size = 15.sp, weight = FontWeight.Normal, maxLines = 6, modifier = Modifier.weight(1f))
    }
}

// ---- the first page ----

@Composable
private fun InfoTab(
    a: FdApp, versions: List<FdVersion>, antiWords: Map<String, String>, ui: FdUi, store: FdStore, local: Local?, signers: Set<String>, differs: Boolean, system: Boolean,
    have: Long?, beta: Boolean, onBeta: (Boolean) -> Unit, onFavorite: () -> Unit, onInstall: () -> Unit, onUninstall: () -> Unit, onReplace: () -> Unit,
) {
    val context = LocalContext.current
    val now = ui.now
    if (a.summary.isNotBlank()) MetroText(a.summary, size = 17.sp, weight = FontWeight.Normal, maxLines = Int.MAX_VALUE, lineHeight = FdStyle.line(17))
    FdFactTiles(a, now)

    // What to be careful about (F150, F159, F160, F179, F180, F183, F184).
    if (a.repo != 1L) Notice(stringResource(R.string.fd_unofficial, a.repoName))
    if (differs) {
        Notice(stringResource(R.string.fd_sign_differs))
        if (have != null && !system) MetroButton(stringResource(R.string.fd_replace), Modifier.fillMaxWidth().testTag("fd:replace")) { onReplace() }
    }
    if (a.beta) Notice(stringResource(R.string.fd_beta_label), FdColors.update)
    if (system) Notice(stringResource(R.string.fd_system_app), FdColors.update)
    if (a.compat == "sdk") Notice(stringResource(R.string.fd_incompat_sdk, a.minSdk))
    if (a.compat == "abi") Notice(stringResource(R.string.fd_incompat_abi))
    if (a.updated > 0 && yearsSince(a.updated, now) > 0) Notice(stringResource(R.string.fd_unmaintained, yearsSince(a.updated, now)))
    if (FdInstallCheck.targetTooOld(a.target, android.os.Build.VERSION.SDK_INT)) Notice(stringResource(R.string.fd_target_old, a.target, FdAndroid.name(android.os.Build.VERSION.SDK_INT)))
    if (a.permissions.isNotEmpty() && a.permissions.none { it in FdPermissions.network }) MetroText("✓ " + stringResource(R.string.fd_no_internet_note), size = 14.sp, weight = FontWeight.Normal, color = FdColors.fresh, maxLines = 3)
    if (!a.localized && (a.description.isNotBlank() || a.summary.isNotBlank())) PageNote(stringResource(R.string.fd_english_only))
    if (a.anti.isNotEmpty()) {
        Heading(stringResource(R.string.fd_d_anti))
        // Tiles of orange, red for the worst; a touch opens what the warning means (FG51).
        FdAntiTiles(a.anti, KNOWN_BAD, { ui.anti(it) }) { k -> a.antiText[k]?.takeIf { it.isNotBlank() } ?: antiWords[k].orEmpty() }
    }

    // Facts.
    Heading(stringResource(R.string.fd_d_facts))
    if (a.size > 0) Fact(R.string.fd_d_space, stringResource(R.string.fd_space_after, Formatter.formatShortFileSize(context, (a.size * FdG2.spaceFactor(remember { store.spaceRatios() })).toLong())))
    if (a.updated > 0) Fact(R.string.fd_d_updated, dayText(a.updated))
    if (a.added > 0) Fact(R.string.fd_d_added, dayText(a.added) + " (" + agoText(a.added, now) + ")")
    if (a.license.isNotBlank()) {
        val link = FdLicense.url(a.license)
        Fact(R.string.fd_d_license, FdLicense.name(a.license) + if (link.isEmpty()) "" else "  ↗", if (link.isEmpty()) Modifier else Modifier.metroPress(onClick = { openUrl(context, link) }))
    }
    if (a.author.isNotBlank()) Fact(R.string.fd_d_author, a.author)
    Fact(R.string.fd_d_repo, a.repoName)
    if (a.categories.isNotEmpty()) Fact(R.string.fd_d_categories, a.categories.joinToString(", ") { ui.category(it) })
    // The profile of privacy, worked out on the phone from what the app asks for and what the catalog says of it (F319), and the permissions that see a lot (F318, F317).
    val grade = FdGuard.privacyGrade(a.permissions, a.anti)
    if (a.permissions.isNotEmpty() || a.anti.isNotEmpty()) {
        Fact(R.string.fd_d_privacy, grade.toString(), Modifier.testTag("fd:privacy"))
        PageNote(stringResource(R.string.fd_privacy_grade, grade.toString()))
    }
    FdGuard.wide(a.permissions).let { if (it.isNotEmpty()) Notice(stringResource(R.string.fd_wide_note, it.joinToString()), FdColors.update) }
    if (have != null && remember(a.id, have) { FdInstall.accessibility(context, a.id) }) Notice(stringResource(R.string.fd_a11y_note), FdColors.update)
    if (a.minSdk > 0) Fact(R.string.fd_d_android, stringResource(R.string.fd_android_min, FdAndroid.name(a.minSdk)) + if (a.target > 0) " · " + stringResource(R.string.fd_android_target, FdAndroid.name(a.target)) else "")
    if (a.abis.isNotEmpty()) {
        val phone = android.os.Build.SUPPORTED_ABIS.firstOrNull { it in a.abis }
        Fact(R.string.fd_d_abi, a.abis.joinToString(", ") + (phone?.let { " · " + stringResource(R.string.fd_abi_uses, it) } ?: ""))
    }
    if (a.langs.isNotEmpty()) Fact(R.string.fd_d_langs, a.langs.joinToString(", "))

    // On the phone (F153, F155, F156, F157, F158, F177, F178).
    if (have != null) {
        Heading(stringResource(R.string.fd_d_phone))
        Fact(R.string.fd_d_version, stringResource(R.string.fd_have_vs, have, a.versionCode))
        if (local != null && local.known) {
            if (local.first > 0) Fact(R.string.fd_d_installed_on, dayText(local.first) + " · " + (local.source ?: stringResource(R.string.fd_src_file)))
            local.bytes?.let { Fact(R.string.fd_d_used, Formatter.formatShortFileSize(context, it)) }
            local.last?.let { Fact(R.string.fd_d_last_use, if (it > 0) agoText(it, now) else stringResource(R.string.fd_never)) }
            if (signers.isNotEmpty() && a.signer.isNotEmpty()) MetroText((if (!differs) "✓ " + stringResource(R.string.fd_sign_same) else "⚠ " + stringResource(R.string.fd_sign_differs)), size = 14.sp, weight = FontWeight.Normal, color = if (differs) FdColors.warn else FdColors.fresh, maxLines = 3)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroButton(stringResource(R.string.fd_open), Modifier.weight(1f)) { openApp(context, a.id) }
            if (!system) MetroButton(stringResource(R.string.fd_uninstall), Modifier.weight(1f).testTag("fd:uninstall")) { onUninstall() }
        }
        MetroButton(stringResource(R.string.fd_app_info), Modifier.fillMaxWidth().testTag("fd:appinfo")) {
            runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.id}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        // What changes between the version on the phone and the new one, with the notes in between (F154).
        if (a.versionCode > have) {
            val between = versions.filter { it.code > have && it.code <= a.versionCode && it.whatsNew.isNotBlank() }.take(3)
            val old = versions.firstOrNull { it.code == have }
            val newPerms = FdUpdates.added(old?.permissions, a.permissions).filter { FdPerms.risk(it) != FdRisk.Low }
            val newAnti = FdUpdates.added(old?.anti, a.anti)
            if (newPerms.isNotEmpty()) Notice(stringResource(R.string.fd_up_perms, newPerms.joinToString { it.substringAfterLast('.') }), FdColors.update)
            if (newAnti.isNotEmpty()) Notice(stringResource(R.string.fd_up_anti, newAnti.joinToString()), FdColors.update)
            if (FdUpdates.security(a.whatsNew + between.joinToString("\n") { it.whatsNew })) Notice(stringResource(R.string.fd_up_security), FdColors.warn)
            if (between.isNotEmpty()) {
                Heading(stringResource(R.string.fd_d_changes))
                between.forEach { v -> PageNote(v.name); FdNotes(v.whatsNew, "between:" + v.code) }
            }
        }
    }

    // Screenshots and cover, only when asked (F131, F132).
    FdShots(a, store)

    // The description (F133, F134, F167, F182).
    val blocks = remember(a.description) { FdDescription.parse(a.description) }
    if (blocks.isNotEmpty()) {
        Heading(stringResource(R.string.fd_d_about))
        var more by rememberSaveable(a.id) { mutableStateOf(false) }
        val (head, rest) = FdDescription.head(blocks)
        // The height of the text eases when it opens or shuts, unless the user asked for fewer animations (FG50).
        Column(if (LocalReduceMotion.current) Modifier else Modifier.animateContentSize(metroTween(220)).fillMaxWidth()) { Description(if (more) blocks else head, store.on(FdOption.ConfirmLinks)) }
        if (rest) MetroText(stringResource(if (more) R.string.fd_less else R.string.fd_more), size = 15.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.metroPress(onClick = { more = !more }).padding(vertical = 6.dp).testTag("fd:more"))
        if (store.on(FdOption.Translate)) MetroButton(stringResource(R.string.fd_translate), Modifier.fillMaxWidth().testTag("fd:translate")) { translate(context, a.name + "\n\n" + blocks.joinToString("\n") { it.text }) }
    } else if (a.summary.isNotBlank()) {
        // No description: the summary and the links have to do (F182).
        PageNote(stringResource(R.string.fd_no_description))
    }
    if (a.whatsNew.isNotBlank()) {
        Heading(stringResource(R.string.fd_d_news))
        FdNotes(a.whatsNew, "news:" + a.id)
    }

    // The user's own marks (F161, F162).
    Heading(stringResource(R.string.fd_d_mine))
    Marks(a.id, store, ui, onFavorite)
    FdListMarks(a.id, store) {}

    // Links and donations (F143, F144, F169).
    Links(a)
    if (versions.any { it.beta }) FdSwitch(stringResource(R.string.fd_beta), beta, onBeta)
    FdSwitch(stringResource(R.string.fd_opt_open_after), store.on(FdOption.OpenAfter), { store.set(FdOption.OpenAfter, it) })
    var important by remember(a.id) { mutableStateOf(a.id in store.important()) }
    FdSwitch(stringResource(R.string.fd_up_important), important, { store.toggleImportant(a.id); important = it })

    // Share and copy (F163, F164).
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MetroButton(stringResource(R.string.fd_share), Modifier.weight(1f).testTag("fd:share")) { share(context, a) }
        MetroButton(stringResource(R.string.fd_copy_id), Modifier.weight(1f).testTag("fd:copy")) { copyText(context, a.id) }
    }
}

private val KNOWN_BAD = setOf("KnownVuln", "NoSourceSince", "DisabledAlgorithm", "UpstreamNonFree", "NonFreeAssets")

private fun share(context: Context, a: FdApp) {
    val text = a.name + "\n" + if (a.repo == 1L) "https://f-droid.org/packages/${a.id}/" else a.id
    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun translate(context: Context, text: String) {
    runCatching {
        val send = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, text.take(4000)).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** The blocks of a description: headings, paragraphs and points, with the links that were in them as buttons under the text. */
@Composable
private fun Description(blocks: List<FdBlock>, confirm: Boolean) {
    val context = LocalContext.current
    var ask by remember { mutableStateOf<String?>(null) }
    ask?.let { FdLinkSheet(it) { ask = null } }
    blocks.forEach { b ->
        when (b.kind) {
            FdBlock.Kind.Heading -> MetroText(b.text, size = 17.sp, weight = FontWeight.SemiBold, maxLines = Int.MAX_VALUE, lineHeight = FdStyle.line(17), modifier = Modifier.padding(top = 6.dp))
            FdBlock.Kind.Bullet -> MetroText("• " + b.text, size = 15.sp, weight = FontWeight.Normal, maxLines = Int.MAX_VALUE, lineHeight = FdStyle.line(15), modifier = Modifier.padding(start = 10.dp))
            FdBlock.Kind.Paragraph -> MetroText(b.text, size = 15.sp, weight = FontWeight.Normal, maxLines = Int.MAX_VALUE, lineHeight = FdStyle.line(15))
        }
        b.links.forEach { l -> MetroText("↗ " + l.label, size = 14.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.metroPress(onClick = { if (confirm && FdGuard.openable(l.url)) ask = l.url else openUrl(context, l.url) }).padding(start = 10.dp, top = 2.dp, bottom = 2.dp)) }
    }
}

/** Stars and a note that stay on the phone, and the three lists: favourite, to try, ignored (F161, F162). */
@Composable
private fun Marks(id: String, store: FdStore, ui: FdUi, onFavorite: () -> Unit) {
    var stars by remember(id) { mutableIntStateOf(store.rating(id).first) }
    var note by remember(id) { mutableStateOf(store.rating(id).second) }
    var tried by remember(id) { mutableStateOf(id in store.toTry()) }
    var ignored by remember(id) { mutableStateOf(id in store.ignored()) }
    val starWords = stringResource(R.string.fd_a11y_stars)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (1..5).forEach { n -> MetroText(if (n <= stars) "★" else "☆", size = 28.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.testTag("fd:star:$n").semantics { contentDescription = starWords + " " + n }.metroPress(onClick = { stars = if (stars == n) 0 else n; store.setRating(id, stars, note) }).padding(horizontal = 6.dp, vertical = 8.dp)) }
    }
    MetroTextField(note, { note = it.take(300); store.setRating(id, stars, note) }, stringResource(R.string.fd_note_hint), Modifier.testTag("fd:note"))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FdChip((if (id in ui.favorites) "♥ " else "♡ ") + stringResource(R.string.fd_favorites), id in ui.favorites, "fd:mark:fav") { onFavorite() }
        FdChip(stringResource(R.string.fd_to_try), tried, "fd:mark:try") { store.toggleTry(id); tried = !tried }
        FdChip(stringResource(R.string.fd_ignored), ignored, "fd:mark:ignore") { store.toggleIgnored(id); ignored = !ignored }
    }
}

/** The links of the app as tiles, two in a row, each with where it goes in small (FG58), and its donations as rows with the mark and the colour of the service (FG59); all in the browser, none inside the app (F143, F144, F169, F170). */
@Composable
private fun Links(a: FdApp) {
    val context = LocalContext.current
    val links = listOf(R.string.fd_link_web to a.web, R.string.fd_link_source to a.source, R.string.fd_link_issues to a.issues, R.string.fd_link_changelog to a.changelog, R.string.fd_link_translation to a.translation)
        .filter { it.second.startsWith("https://") || it.second.startsWith("http://") }
    if (links.isNotEmpty()) Heading(stringResource(R.string.fd_d_links))
    links.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { (label, url) -> FdLinkTile(stringResource(label), url, Modifier.weight(1f).fillMaxHeight()) { openUrl(context, url) } }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    val gifts = a.donate.split('\n').filter { it.isNotBlank() }
    if (gifts.isNotEmpty()) {
        Heading(stringResource(R.string.fd_link_donate))
        gifts.forEach { g ->
            if (g.startsWith("bitcoin:")) FdDonateTile(g, stringResource(R.string.fd_copy_address)) { copyText(context, g.removePrefix("bitcoin:")) }
            else FdDonateTile(g, FdG2Text.host(g)) { openUrl(context, g) }
        }
    }
}

// ---- the page of the releases (F135, F136, F137) ----

@Composable
private fun VersionsTab(current: FdApp, versions: List<FdVersion>, have: Long?, signers: Set<String>, installedKnown: Boolean, cached: Set<Long>, onInstall: (FdVersion) -> Unit) {
    val context = LocalContext.current
    val busy = FdTransfers.jobs[current.id]?.active == true
    val opened = remember(current.id) { mutableStateMapOf<Long, Boolean>() }
    if (versions.isEmpty()) PageNote(stringResource(R.string.fd_no_versions))
    // A rail down the page with a square for each release; the one on the phone and the one advised are full (FG54, FG55).
    versions.forEachIndexed { i, v ->
        FdRail(filled = v.code == have || v.code == current.versionCode, last = i == versions.lastIndex) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MetroText(v.name + " (" + v.code + ")" + if (v.beta) " · beta" else "", size = 17.sp, maxLines = 2, modifier = Modifier.weight(1f))
                if (v.compat.isEmpty() && v.code != current.versionCode && !busy && !FdTransfers.catalogOnly) MetroButton(stringResource(if (have != null && v.code < have) R.string.fd_downgrade else R.string.fd_install), Modifier.testTag("fd:ver:${v.code}"), ButtonRole.Normal) { onInstall(v) }
            }
            FdVersionLabels(installed = have == v.code, recommended = v.code == current.versionCode)
            val sign = when {
                v.signer.isEmpty() -> ""
                installedKnown && signers.isNotEmpty() -> if (v.signer in signers) " · ✓ " + v.signer.take(8) else " · ≠ " + v.signer.take(8)
                else -> " · " + v.signer.take(8)
            }
            PageNote(
                listOfNotNull(
                    dayText(v.added).takeIf { it.isNotEmpty() }, Formatter.formatShortFileSize(context, v.size), if (v.minSdk > 0) "Android " + FdAndroid.name(v.minSdk) + "+" else null,
                    if (v.compat.isNotEmpty()) "✕" else null, if (v.code in cached) stringResource(R.string.fd_ver_cached) else null,
                ).joinToString(" · ") + sign,
            )
            if (v.whatsNew.isNotBlank()) {
                val open = opened[v.code] ?: (i < 3)
                MetroText((if (open) "▾ " else "▸ ") + stringResource(R.string.fd_d_news), size = 14.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.metroPress(onClick = { opened[v.code] = !open }).padding(vertical = 4.dp))
                if (open) FdNotes(v.whatsNew, "ver:" + v.code)
            }
        }
        }
    }
    if (versions.size > 1) PageNote(stringResource(R.string.fd_downgrade_note))
}

// ---- what it asks for (F138, F139, F159) ----

@Composable
private fun PermissionsTab(a: FdApp) {
    val context = LocalContext.current
    val perms = a.permissions
    if (perms.isEmpty()) { PageNote(stringResource(R.string.fd_perms_none)); return }
    val worst = FdPerms.worst(perms)
    MetroText(pluralStringResource(R.plurals.fd_perms_count, perms.size, perms.size), size = 17.sp, maxLines = 1)
    FdRiskBar(worst, Modifier.padding(vertical = 4.dp))
    MetroText(stringResource(when (worst) { FdRisk.High -> R.string.fd_risk_high; FdRisk.Medium -> R.string.fd_risk_medium; FdRisk.Low -> R.string.fd_risk_low }), size = 14.sp, weight = FontWeight.Normal, color = riskColor(worst).readable(), maxLines = Int.MAX_VALUE)
    if (perms.none { it in FdPermissions.network }) MetroText("✓ " + stringResource(R.string.fd_no_internet_note), size = 14.sp, weight = FontWeight.Normal, color = FdColors.fresh, maxLines = 3)
    FdPerms.grouped(perms).forEach { (group, names) ->
        FdPermHead(group, stringResource(groupLabel(group)), names.size)
        names.forEach { n ->
            val (label, words) = remember(n) { permissionWords(context, n) }
            Column(Modifier.padding(start = 8.dp)) {
                MetroText(label, size = 15.sp, weight = FontWeight.Normal, color = riskColor(FdPerms.risk(n)), maxLines = 2)
                if (words.isNotBlank()) PageNote(words)
            }
        }
    }
}

@Composable
private fun riskColor(r: FdRisk) = when (r) { FdRisk.High -> FdColors.warn; FdRisk.Medium -> FdColors.update; FdRisk.Low -> LocalMetroColors.current.subtle }

private fun groupLabel(g: FdPermGroup): Int = when (g) {
    FdPermGroup.Location -> R.string.fd_pg_location
    FdPermGroup.Media -> R.string.fd_pg_media
    FdPermGroup.Contacts -> R.string.fd_pg_contacts
    FdPermGroup.Phone -> R.string.fd_pg_phone
    FdPermGroup.Storage -> R.string.fd_pg_storage
    FdPermGroup.Calendar -> R.string.fd_pg_calendar
    FdPermGroup.Sensors -> R.string.fd_pg_sensors
    FdPermGroup.Network -> R.string.fd_pg_network
    FdPermGroup.System -> R.string.fd_pg_system
    FdPermGroup.Other -> R.string.fd_pg_other
}

/** The name and the sentence Android itself has for a permission, in the language of the phone; the bare name for one it does not know. */
private fun permissionWords(context: Context, name: String): Pair<String, String> = runCatching {
    val pm = context.packageManager
    val info = pm.getPermissionInfo(if ('.' in name) name else "android.permission.$name", 0)
    val label = info.loadLabel(pm).toString().replaceFirstChar { it.uppercase() }
    label to info.loadDescription(pm)?.toString().orEmpty()
}.getOrElse { name to "" }

// ---- the apps next to it (F142, F165) ----

@Composable
private fun RelatedTab(app: FdApp, db: FdDb, ui: FdUi, onOther: (FdApp) -> Unit) {
    val related by produceState<Pair<List<FdApp>, List<FdApp>>?>(null, app.id) { value = withContext(Dispatchers.IO) { db.related(app) } }
    val r = related ?: return
    if (r.first.isEmpty() && r.second.isEmpty()) PageNote(stringResource(R.string.fd_related_none))
    if (r.first.isNotEmpty()) {
        Heading(stringResource(R.string.fd_related_author, app.author))
        FdAppGrid(r.first, ui, onOther)
    }
    if (r.second.isNotEmpty()) {
        Heading(stringResource(R.string.fd_related_same))
        FdAppGrid(r.second, ui, onOther)
    }
}

// ---- the technical page (F124, F149, F151) ----

@Composable
private fun TechTab(a: FdApp, versions: List<FdVersion>, signers: Set<String>) {
    val context = LocalContext.current
    @Composable
    fun Copyable(label: Int, value: String) {
        if (value.isNotEmpty()) Fact(label, value, Modifier.metroPress(onClick = { copyText(context, value) }).testTag("fd:tech:$label"))
    }
    Copyable(R.string.fd_t_package, a.id)
    Fact(R.string.fd_t_code, a.versionCode.toString())
    // The hash and the signature in a box each, in a fixed-width face, a touch copies and says "Copied" on the box (FG56).
    if (a.sha256.isNotEmpty()) FdHashBox(R.string.fd_t_hash, a.sha256, "fd:tech:${R.string.fd_t_hash}") { copyText(context, it) }
    if (a.signer.isNotEmpty()) FdHashBox(R.string.fd_t_signer, a.signer, "fd:tech:${R.string.fd_t_signer}") { copyText(context, it) }
    if (a.signer.isNotEmpty() && signers.isNotEmpty()) MetroText(if (a.signer in signers) "✓ " + stringResource(R.string.fd_sign_same) else "⚠ " + stringResource(R.string.fd_sign_differs), size = 14.sp, weight = FontWeight.Normal, color = if (a.signer in signers) FdColors.fresh else FdColors.warn, maxLines = 3)
    if (a.minSdk > 0) Fact(R.string.fd_t_sdk, "min ${a.minSdk}" + if (a.target > 0) " · target ${a.target}" else "")
    if (a.abis.isNotEmpty()) Fact(R.string.fd_d_abi, a.abis.joinToString(", ") + " · " + stringResource(R.string.fd_t_phone, android.os.Build.SUPPORTED_ABIS.joinToString(", ")))
    Fact(R.string.fd_t_size, "${a.size} B")
    Copyable(R.string.fd_t_url, a.apkUrl)
    Copyable(R.string.fd_d_repo, a.base)
    PageNote(stringResource(R.string.fd_t_repro))
    PageNote(stringResource(R.string.fd_t_kept, versions.size))
    PageNote(stringResource(R.string.fd_t_tap))
}
