package com.metrowin.launcher.fdroid

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.metrowin.launcher.R
import com.metrowin.launcher.data.UpdateInstaller
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageChip
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private fun whenText(ms: Long): String = if (ms <= 0) "–" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

/** What a line of the log of downloads and installs says of how it ended (F88, F208, F220). */
@Composable
fun resultText(result: String): String = when {
    result == "ok" -> stringResource(R.string.fd_dl_ok)
    result == "saved" -> stringResource(R.string.fd_dl_saved)
    result == "install" -> stringResource(R.string.fd_install_failed)
    result.startsWith("st:") -> stringResource(FdInstall.failureRes(result.removePrefix("st:").toIntOrNull() ?: -1))
    result.startsWith("fail:") -> result.removePrefix("fail:").let { k -> FdVerdict.entries.firstOrNull { it.name == k }?.let { v -> stringResource(FdInstall.verdictRes(v)) } ?: stringResource(errorRes(parseError(k).first)) }
    else -> result
}

// ---- the permission to install apps, as a guided page (F209, F210) ----

/** The page that walks the user to the switch "install unknown apps" and takes up what was asked when it is on (F209, F210). */
@Stable
class FdGuide {
    var show by mutableStateOf(false)

    /** Runs [action] now when apps may be installed (or Shizuku does it), else shows the guide and runs it when the permission is given. */
    fun require(context: Context, action: () -> Unit) {
        if (UpdateInstaller.mayInstall(context) || FdShizuku.silent(context)) action() else { FdTransfers.afterPermission = action; show = true }
    }
}

@Composable
fun FdGuideHost(guide: FdGuide) {
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (guide.show && UpdateInstaller.mayInstall(context)) guide.show = false }
    if (!guide.show) return
    DialogFrame(onCancel = { guide.show = false; FdTransfers.afterPermission = null }, title = stringResource(R.string.fd_guide_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(R.string.fd_guide_why))
            listOf(R.string.fd_guide_1, R.string.fd_guide_2, R.string.fd_guide_3).forEach { MetroText("• " + stringResource(it), size = 15.sp, weight = FontWeight.Normal, maxLines = 4) }
            MetroButton(stringResource(R.string.fd_guide_open), Modifier.fillMaxWidth().testTag("fd:guide:open"), ButtonRole.Primary) { UpdateInstaller.openPermissionScreen(context) }
            MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { guide.show = false; FdTransfers.afterPermission = null }
        }
    }
}

// ---- the files that stay on the phone (F201, F202, F222) ----

private const val APK_TYPE = "application/vnd.android.package-archive"

fun shareFiles(context: Context, files: List<File>) {
    val uris = ArrayList(files.map { FileProvider.getUriForFile(context, context.packageName + ".files", it) })
    val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0]) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    runCatching { context.startActivity(Intent.createChooser(send.setType(APK_TYPE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The APK of an app on the phone, copied where it can be shared (F202); the base file and the split files when it has them. */
fun exportApk(context: Context, id: String): List<File> = runCatching {
    val info = context.packageManager.getApplicationInfo(id, 0)
    val name = id + "-" + (context.packageManager.getPackageInfo(id, 0).versionName ?: "").replace(Regex("[^A-Za-z0-9._-]"), "_")
    val dir = FdTransfers.exportDir(context)
    val paths = listOf(info.publicSourceDir) + info.splitPublicSourceDirs.orEmpty()
    paths.mapIndexed { i, p -> File(dir, if (i == 0) "$name.apk" else "$name-split$i.apk").also { File(p).copyTo(it, true) } }
}.getOrDefault(emptyList())

/** The folder of the APKs on the phone: the ones that were only saved and the ones kept after an install; each can be shared, installed or removed (F201, F222). */
@Composable
fun FdKeptSheet(onInstall: (File) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    val files = remember(reload) {
        (FdTransfers.savedDir(context).listFiles().orEmpty().toList() + FdTransfers.apkDir(context).listFiles().orEmpty().toList()).filter { it.name.endsWith(".apk") }.sortedByDescending { it.lastModified() }
    }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_kept_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PageNote(stringResource(R.string.fd_kept_note, FdTransfers.savedDir(context).path))
            if (files.isEmpty()) PageNote(stringResource(R.string.fd_kept_none))
            files.forEach { f ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MetroText(f.name, size = 15.sp, weight = FontWeight.Normal, maxLines = 2)
                    PageNote(Formatter.formatShortFileSize(context, f.length()) + " · " + whenText(f.lastModified()))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PageChip(stringResource(R.string.fd_share), false, "fd:kept:share:${f.name}") { shareFiles(context, listOf(f)) }
                        PageChip(stringResource(R.string.fd_install), false, "fd:kept:install:${f.name}") { onInstall(f); onClose() }
                        PageChip(stringResource(R.string.fd_kept_delete), false, "fd:kept:del:${f.name}") { f.delete(); reload++ }
                    }
                }
            }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

/** What the file the user picked is: its package and version, its hash, and whether the catalog knows it (F224). */
class FdFileReport(val file: File, val sha: String, val archive: FdArchive?, val known: Pair<FdApp, String>?)

/** Copies the file behind [uri] into the cache (at most 500 MB) and reads it; null when it cannot be read. */
fun pickApk(context: Context, uri: Uri): File? = runCatching {
    val target = File(FdTransfers.apkDir(context), "picked-${System.currentTimeMillis()}.apk")
    context.contentResolver.openInputStream(uri)!!.use { input ->
        target.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > 500L * 1024 * 1024) { target.delete(); return null }
                out.write(buffer, 0, n)
            }
        }
    }
    target
}.getOrNull()

fun reportOf(context: Context, file: File): FdFileReport {
    val sha = FdNet.sha256Of(file)
    return FdFileReport(file, sha, FdInstall.archive(context, file), FdDb.of(context).byHash(sha))
}

@Composable
fun FdFileReportSheet(report: FdFileReport, onInstall: () -> Unit, onClose: () -> Unit) {
    val a = report.archive
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_verify_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (a == null) MetroText("⚠ " + stringResource(R.string.fd_v_unreadable), size = 15.sp, weight = FontWeight.Normal, color = FdColors.warn, maxLines = 4)
            else {
                PageNote(stringResource(R.string.fd_verify_pkg, a.packageName, a.versionCode))
                val known = report.known
                if (known != null) MetroText("✓ " + stringResource(R.string.fd_verify_match, known.first.name, known.second), size = 15.sp, weight = FontWeight.Normal, color = FdColors.fresh, maxLines = 4)
                else MetroText("⚠ " + stringResource(R.string.fd_verify_unknown), size = 15.sp, weight = FontWeight.Normal, color = FdColors.update, maxLines = 4)
            }
            PageNote(stringResource(R.string.fd_ph_hash, report.sha))
            if (a != null) MetroButton(stringResource(R.string.fd_install), Modifier.fillMaxWidth().testTag("fd:verify:install"), ButtonRole.Primary) { onInstall(); onClose() }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { report.file.delete(); onClose() }
        }
    }
}

/** The buttons of the Downloads page that deal with files: the folder of APKs, install from a file, check a file against the catalog (F201, F224, F225). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdFileTools(guide: FdGuide, onApp: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kept by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<FdFileReport?>(null) }
    val verifyOnly = remember { mutableStateOf(false) }
    fun install(f: File) = guide.require(context) { FdTransfers.installFile(context, f) { report(context, it) } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val picked = withContext(Dispatchers.IO) { pickApk(context, uri) }
            when {
                picked == null -> MetroToast.show(context, R.string.fd_v_unreadable)
                verifyOnly.value -> report = withContext(Dispatchers.IO) { reportOf(context, picked) }
                else -> install(picked)
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        PageChip(stringResource(R.string.fd_kept_title), false, "fd:files:kept") { kept = true }
        PageChip(stringResource(R.string.fd_file_install), false, "fd:files:install") { verifyOnly.value = false; picker.launch(arrayOf(APK_TYPE, "application/octet-stream")) }
        PageChip(stringResource(R.string.fd_verify_title), false, "fd:files:verify") { verifyOnly.value = true; picker.launch(arrayOf(APK_TYPE, "application/octet-stream")) }
    }
    if (kept) FdKeptSheet({ install(it) }) { kept = false }
    report?.let { r -> FdFileReportSheet(r, { install(r.file) }) { report = null } }
}

// ---- Shizuku (F219, F288, F290, F293 to F295) ----

/** Where Shizuku stands, how to start it, what the mini app may do with it and what it did (F219, F288, F290, F293, F294, F295). */
@Composable
fun FdShizukuSheet(store: FdStore, onClose: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val status = remember(tick) { FdShizuku.status(context) }
    var log by remember { mutableStateOf(false) }
    val state = remember(tick) { mutableStateOf(listOf(FdOption.ShizukuInstall, FdOption.ShizukuGrant, FdOption.ShizukuTools).associateWith { store.on(it) }) }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_sz_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MetroText(stringResource(status.text), size = 16.sp, weight = FontWeight.Normal, maxLines = 6, color = if (status == FdShizuku.Status.Ready) FdColors.fresh else FdColors.update)
            if (FdShizuku.version() > 0) PageNote(stringResource(R.string.fd_sz_version, FdShizuku.version(), FdShizukuRules.MIN_VERSION))
            PageNote(stringResource(R.string.fd_sz_root))
            when (status) {
                FdShizuku.Status.NotAllowed -> MetroButton(stringResource(R.string.fd_sz_ask), Modifier.fillMaxWidth().testTag("fd:sz:ask"), ButtonRole.Primary) { FdShizuku.ask() }
                FdShizuku.Status.NotRunning -> MetroButton(stringResource(R.string.fd_sz_open), Modifier.fillMaxWidth().testTag("fd:sz:open"), ButtonRole.Primary) { FdShizuku.open(context) }
                FdShizuku.Status.Missing -> MetroButton(stringResource(R.string.fd_sz_get), Modifier.fillMaxWidth()) { openUrl(context, "https://shizuku.rikka.app/") }
                else -> Unit
            }
            state.value.forEach { (o, on) ->
                var now by remember(tick) { mutableStateOf(on) }
                FdSwitch(stringResource(o.label), now, { store.set(o, it); now = it })
            }
            MetroButton(stringResource(R.string.fd_sz_log), Modifier.fillMaxWidth()) { log = true }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { onClose() }
        }
    }
    if (log) {
        var reload by remember { mutableIntStateOf(0) }
        val lines = remember(reload) { store.commands() }
        DialogFrame(onCancel = { log = false }, title = stringResource(R.string.fd_sz_log)) {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (lines.isEmpty()) PageNote(stringResource(R.string.fd_sz_log_none))
                lines.forEach { l -> PageNote(whenText(l.time) + " · " + (if (l.ok) "✓" else "✗") + " " + l.text) }
                if (lines.isNotEmpty()) MetroButton(stringResource(R.string.fd_dl_clear), Modifier.fillMaxWidth()) { store.clearCommands(); reload++ }
                MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { log = false }
            }
        }
    }
}

/** What the rules said when a command was refused (F287, F289). */
@Composable
private fun gateText(g: FdGate): String = stringResource(
    when (g) { FdGate.ReadOnly -> R.string.fd_sz_gate_readonly; FdGate.Protected -> R.string.fd_sz_gate_protected; FdGate.Own -> R.string.fd_sz_gate_own; else -> R.string.fd_sz_gate_bad; },
)

/** One step of the tools of Shizuku, shown before it runs: what it does and the exact commands (F286). */
private class Step(val label: Int, val op: FdOp, val args: Array<String>, val extra: List<Array<String>> = emptyList(), val after: (() -> Unit)? = null)

/** The Shizuku tools of the page of an app: freeze, permissions, cache, force stop, remove keeping data, bring back, battery, installer (F276 to F283, F286, F289). */
@Composable
fun FdToolsSheet(app: FdApp, installed: Boolean, onChanged: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<Step?>(null) }
    var message by remember { mutableStateOf("") }
    var perms by remember { mutableStateOf(false) }
    val user = FdShizuku.myUser()
    val id = app.id
    val frozen = remember { runCatching { !context.packageManager.getApplicationInfo(id, 0).enabled }.getOrDefault(false) }
    val protected = remember { id in FdShizuku.protectedList(context) }
    fun ask(label: Int, op: FdOp, args: Array<String>) { step = Step(label, op, args) }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_tools_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MetroText(app.name, size = 18.sp, maxLines = 2)
            PageNote(id)
            if (protected) PageNote(stringResource(R.string.fd_sz_gate_protected))
            if (message.isNotEmpty()) PageNote(message)
            if (installed) {
                if (frozen) MetroButton(stringResource(R.string.fd_tool_unfreeze), Modifier.fillMaxWidth()) { ask(R.string.fd_tool_unfreeze, FdOp.Unfreeze, FdShizukuRules.unfreeze(id, user)) }
                else MetroButton(stringResource(R.string.fd_tool_freeze), Modifier.fillMaxWidth()) { ask(R.string.fd_tool_freeze, FdOp.Freeze, FdShizukuRules.freeze(id, user)) }
                MetroButton(stringResource(R.string.fd_tool_perms), Modifier.fillMaxWidth()) { perms = true }
                MetroButton(stringResource(R.string.fd_tool_cache), Modifier.fillMaxWidth()) { ask(R.string.fd_tool_cache, FdOp.ClearCache, FdShizukuRules.clearCache(id, user)) }
                MetroButton(stringResource(R.string.fd_tool_stop), Modifier.fillMaxWidth()) { ask(R.string.fd_tool_stop, FdOp.ForceStop, FdShizukuRules.forceStop(id)) }
                MetroButton(stringResource(R.string.fd_tool_battery), Modifier.fillMaxWidth()) { ask(R.string.fd_tool_battery, FdOp.Whitelist, FdShizukuRules.whitelist(id)) }
                MetroButton(stringResource(R.string.fd_tool_installer), Modifier.fillMaxWidth()) { ask(R.string.fd_tool_installer, FdOp.SetInstaller, FdShizukuRules.setInstaller(id, context.packageName)) }
                MetroButton(stringResource(R.string.fd_tool_keep), Modifier.fillMaxWidth()) { ask(R.string.fd_tool_keep, FdOp.Uninstall, FdShizukuRules.uninstall(id, true, user)) }
            } else {
                MetroButton(stringResource(R.string.fd_tool_restore), Modifier.fillMaxWidth()) { ask(R.string.fd_tool_restore, FdOp.Restore, FdShizukuRules.restore(id, user)) }
            }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { onClose() }
        }
    }
    step?.let { s ->
        DialogFrame(onCancel = { step = null }, title = stringResource(s.label)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PageNote(stringResource(R.string.fd_cmds_note))
                (listOf(s.args) + s.extra).forEach { MetroText(FdShizukuRules.describe(it), size = 13.sp, weight = FontWeight.Normal, maxLines = 6) }
                MetroButton(stringResource(R.string.fd_run), Modifier.fillMaxWidth().testTag("fd:tool:run"), ButtonRole.Primary) {
                    val run = s
                    step = null
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { FdShizuku.run(context, run.op, id, run.args) }
                        message = if (r.gate != FdGate.Ok) context.getString(gateKey(r.gate)) else if (r.ok) context.getString(R.string.st_done) else r.text.lineSequence().firstOrNull { it.isNotBlank() } ?: "[${r.out?.code}]"
                        onChanged()
                    }
                }
                MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { step = null }
            }
        }
    }
    if (perms) FdPermissionsSheet(app, user, { perms = false }) { onChanged() }
}

private fun gateKey(g: FdGate) = when (g) { FdGate.ReadOnly -> R.string.fd_sz_gate_readonly; FdGate.Protected -> R.string.fd_sz_gate_protected; FdGate.Own -> R.string.fd_sz_gate_own; else -> R.string.fd_sz_gate_bad }

/** The permissions the app asks for, with what is granted; a touch grants or takes away, after showing the command (F277). */
@Composable
private fun FdPermissionsSheet(app: FdApp, user: Int, onClose: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var step by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val list by produceState(emptyList<Pair<String, Boolean>>(), reload) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val info = pm.getPackageInfo(app.id, PackageManager.GET_PERMISSIONS)
                val names = info.requestedPermissions.orEmpty()
                val flags = info.requestedPermissionsFlags ?: IntArray(0)
                val dangerous = FdShizukuRules.grantable(names.toList()).filter { n -> runCatching { (@Suppress("DEPRECATION") pm.getPermissionInfo(n, 0).protectionLevel and android.content.pm.PermissionInfo.PROTECTION_MASK_BASE) == android.content.pm.PermissionInfo.PROTECTION_DANGEROUS }.getOrDefault(false) }
                dangerous.map { n -> n to ((names.indexOf(n).let { if (it >= 0 && it < flags.size) flags[it] else 0 }) and android.content.pm.PackageInfo.REQUESTED_PERMISSION_GRANTED != 0) }
            }.getOrDefault(emptyList())
        }
    }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_tool_perms)) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PageNote(stringResource(R.string.fd_perms_hint))
            if (list.isEmpty()) PageNote(stringResource(R.string.fd_perms_none))
            list.forEach { (name, granted) ->
                Row(Modifier.fillMaxWidth().metroPress(onClick = { step = name to !granted }).padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    MetroText(name.substringAfterLast('.'), size = 14.sp, weight = FontWeight.Normal, modifier = Modifier.weight(1f))
                    MetroText(stringResource(if (granted) R.string.fd_perm_granted else R.string.fd_perm_denied), size = 14.sp, color = if (granted) FdColors.fresh else LocalMetroColors.current.subtle)
                }
            }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { onClose() }
        }
    }
    step?.let { (name, grant) ->
        val args = FdShizukuRules.permission(app.id, name, grant, user)
        DialogFrame(onCancel = { step = null }, title = stringResource(if (grant) R.string.fd_perm_grant else R.string.fd_perm_revoke)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PageNote(stringResource(R.string.fd_cmds_note))
                if (args != null) MetroText(FdShizukuRules.describe(args), size = 13.sp, weight = FontWeight.Normal, maxLines = 6)
                MetroButton(stringResource(R.string.fd_run), Modifier.fillMaxWidth(), ButtonRole.Primary) {
                    step = null
                    if (args != null) scope.launch {
                        val r = withContext(Dispatchers.IO) { FdShizuku.run(context, if (grant) FdOp.Grant else FdOp.Revoke, app.id, args) }
                        if (r.gate != FdGate.Ok) MetroToast.show(context, gateKey(r.gate))
                        reload++; onChanged()
                    }
                }
                MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { step = null }
            }
        }
    }
}

/** Takes apps off the phone: with Shizuku without the question (keeping the data if asked), else with the question of Android one after the other (F215, F216, F282). */
@Composable
fun FdUninstallSheet(apps: List<FdApp>, store: FdStore, onDone: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val silent = remember { FdShizuku.silent(context, store) }
    val blocked = remember { FdShizuku.protectedList(context) }
    val todo = remember { apps.filter { it.id !in blocked } }
    var keep by remember { mutableStateOf(true) }
    var summary by remember { mutableStateOf<String?>(null) }
    var queue by remember { mutableStateOf(emptyList<String>()) }
    val android = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        queue = queue.drop(1)
        if (queue.isEmpty()) { onDone(); onClose() }
    }
    androidx.compose.runtime.LaunchedEffect(queue) {
        queue.firstOrNull()?.let { id -> runCatching { android.launch(Intent(Intent.ACTION_DELETE, Uri.parse("package:$id")).putExtra(Intent.EXTRA_RETURN_RESULT, true)) }.onFailure { queue = queue.drop(1) } }
    }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_uninstall)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PageNote(pluralStringResource(if (silent) R.plurals.fd_un_silent else R.plurals.fd_un_android, todo.size, todo.size))
            todo.forEach { MetroText("• " + it.name, size = 15.sp, weight = FontWeight.Normal, maxLines = 2) }
            if (apps.size > todo.size) PageNote(pluralStringResource(R.plurals.fd_un_skipped, apps.size - todo.size, apps.size - todo.size))
            if (silent) {
                FdSwitch(stringResource(R.string.fd_un_keep), keep, { keep = it })
                PageNote(stringResource(R.string.fd_cmds_note))
                todo.forEach { MetroText(FdShizukuRules.describe(FdShizukuRules.uninstall(it.id, keep, FdShizuku.myUser())), size = 12.sp, weight = FontWeight.Normal, maxLines = 3) }
            }
            summary?.let { PageNote(it) }
            if (summary == null) MetroButton(stringResource(R.string.fd_uninstall), Modifier.fillMaxWidth().testTag("fd:un:go"), ButtonRole.Danger) {
                if (silent) scope.launch {
                    val results = withContext(Dispatchers.IO) { todo.map { it to FdShizuku.uninstall(context, it.id, keep) } }
                    val ok = results.count { it.second.ok }
                    val bad = results.filter { !it.second.ok }.joinToString { it.first.name }
                    results.filter { it.second.ok }.forEach { (a, _) -> FdStore(context).logDownload(FdDownload(a.id, a.name, a.versionName, System.currentTimeMillis(), "removed", "", "", "remove")) }
                    summary = context.getString(R.string.fd_un_summary, ok, results.size) + if (bad.isNotEmpty()) "\n" + bad else ""
                    onDone()
                } else if (todo.isNotEmpty()) queue = todo.map { it.id }
            }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

// ---- the page of what the app sends (F296, F297, F298) ----

@Composable
fun FdPrivacySheet(store: FdStore, onClose: () -> Unit) {
    val context = LocalContext.current
    var reload by remember { mutableIntStateOf(0) }
    val repos = remember { FdDb.of(context).repos() }
    val contacts = remember(reload) { FdLedger.flush(); store.contacts().entries.sortedByDescending { it.value.first } }
    val (all, metered) = remember(reload) { store.dataUsed(FdLedger.monthKey(System.currentTimeMillis())) }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_priv_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PageNote(stringResource(R.string.fd_priv_none))
            PageNote(stringResource(R.string.fd_priv_local))
            PageNote(stringResource(R.string.fd_priv_bg))
            PageNote(stringResource(R.string.fd_priv_perm))
            PageNote(stringResource(R.string.fd_priv_ua, FdNet.USER_AGENT))
            PageNote(stringResource(R.string.fd_priv_hosts))
            if (contacts.isEmpty()) PageNote(stringResource(R.string.fd_priv_empty))
            contacts.forEach { (host, v) ->
                val repo = repos.firstOrNull { host in FdNet.hostsOf(it) }
                Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    MetroText(host + (repo?.let { " · " + it.name } ?: ""), size = 15.sp, weight = FontWeight.Normal, maxLines = 2)
                    PageNote(stringResource(R.string.fd_priv_last, whenText(v.first), v.second))
                }
            }
            PageNote(stringResource(R.string.fd_priv_data, Formatter.formatShortFileSize(context, all), Formatter.formatShortFileSize(context, metered)))
            if (contacts.isNotEmpty()) MetroButton(stringResource(R.string.fd_priv_clear), Modifier.fillMaxWidth()) { store.clearContacts(); reload++ }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

// ---- the apps from other stores (F226) ----

/** The apps of the catalog that are on the phone from another store: who put them there and whether the key is the same (F226, F255). */
class FdAdoptRow(val app: FdApp, val source: String?, val sameKey: Boolean, val unknownKey: Boolean)

fun adoptRows(context: Context, catalog: List<FdApp>, installed: Map<String, Long>, system: Set<String>): List<FdAdoptRow> = catalog.filter { it.id in installed && it.id !in system }.mapNotNull { a ->
    val from = FdInstall.source(context, a.id)?.first
    if (from == context.packageName) return@mapNotNull null
    val src = FdInstall.sourceName(context, from)
    val signers = FdInstall.signersOf(FdInstall.installed(context, a.id))
    FdAdoptRow(a, src, a.signer.isNotEmpty() && a.signer in signers, a.signer.isEmpty())
}.filter { it.source != null }.sortedBy { it.app.name.lowercase() }

@Composable
fun FdAdoptSheet(catalog: List<FdApp>, installed: Map<String, Long>, system: Set<String>, tools: Boolean, onApp: (FdApp) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows by produceState<List<FdAdoptRow>?>(null) { value = withContext(Dispatchers.IO) { adoptRows(context, catalog, installed, system) } }
    var done by remember { mutableStateOf("") }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_adopt_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PageNote(stringResource(R.string.fd_adopt_note))
            if (done.isNotEmpty()) PageNote(done)
            if (rows == null) PageNote(stringResource(R.string.fd_updating)) else if (rows!!.isEmpty()) PageNote(stringResource(R.string.fd_adopt_none))
            rows.orEmpty().forEach { r ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MetroText(r.app.name, size = 17.sp, maxLines = 1, modifier = Modifier.metroPress(onClick = { onApp(r.app); onClose() }))
                    PageNote(stringResource(R.string.fd_adopt_from, r.source.orEmpty()) + " · " + stringResource(if (r.sameKey) R.string.fd_adopt_same else if (r.unknownKey) R.string.fd_adopt_unknown else R.string.fd_adopt_other))
                    if (tools && r.sameKey) PageChip(stringResource(R.string.fd_adopt_take), false, "fd:adopt:${r.app.id}") {
                        scope.launch {
                            val x = withContext(Dispatchers.IO) { FdShizuku.run(context, FdOp.SetInstaller, r.app.id, FdShizukuRules.setInstaller(r.app.id, context.packageName)) }
                            done = r.app.name + ": " + if (x.gate != FdGate.Ok) context.getString(gateKey(x.gate)) else if (x.ok) context.getString(R.string.st_done) else x.text
                        }
                    }
                }
            }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

// ---- a repository key that changed (F300) ----

/** The old key and the new one side by side, with the way to accept the new one when the user allowed it (F300). */
@Composable
fun FdKeySheet(repo: FdRepo, shown: String, allowed: Boolean, onAccept: () -> Unit, onClose: () -> Unit) {
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_key_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MetroText(repo.name, size = 17.sp, maxLines = 2)
            MetroText("⚠ " + stringResource(R.string.fd_key_warn), size = 14.sp, weight = FontWeight.Normal, color = FdColors.warn, maxLines = Int.MAX_VALUE)
            MetroText(stringResource(R.string.fd_key_kept), size = 14.sp, color = LocalAccent.current, maxLines = 1)
            PageNote(repo.fingerprint.uppercase().chunked(8).joinToString(" "))
            MetroText(stringResource(R.string.fd_key_shown), size = 14.sp, color = LocalAccent.current, maxLines = 1)
            PageNote(shown.uppercase().chunked(8).joinToString(" "))
            if (allowed) MetroButton(stringResource(R.string.fd_key_accept), Modifier.fillMaxWidth().testTag("fd:key:accept"), ButtonRole.Danger) { onAccept(); onClose() }
            else PageNote(stringResource(R.string.fd_key_locked))
            MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

// ---- "why do I not see the update?" (F268) ----

@Composable
fun whyText(line: FdUpdates.Line): String = when (line.why) {
    FdUpdates.Why.NotInstalled -> stringResource(R.string.fd_why_not_installed)
    FdUpdates.Why.NotInCatalog -> stringResource(R.string.fd_why_not_in_catalog)
    FdUpdates.Why.System -> stringResource(R.string.fd_why_system)
    FdUpdates.Why.Available -> stringResource(R.string.fd_why_available, line.arg)
    FdUpdates.Why.UpToDate -> stringResource(R.string.fd_why_up_to_date, line.arg)
    FdUpdates.Why.NeedsAndroid -> stringResource(R.string.fd_why_android, FdAndroid.name(line.arg.toIntOrNull() ?: 0))
    FdUpdates.Why.NeedsProcessor -> stringResource(R.string.fd_why_processor)
    FdUpdates.Why.BetaOnly -> stringResource(R.string.fd_why_beta)
    FdUpdates.Why.Ignored -> stringResource(R.string.fd_why_ignored)
    FdUpdates.Why.Skipped -> stringResource(R.string.fd_why_skipped)
    FdUpdates.Why.Snoozed -> stringResource(R.string.fd_why_snoozed)
    FdUpdates.Why.Signature -> stringResource(R.string.fd_why_signature)
    FdUpdates.Why.Travel -> stringResource(R.string.fd_why_travel)
    FdUpdates.Why.CatalogOld -> stringResource(R.string.fd_why_old, line.arg)
    FdUpdates.Why.Repository -> stringResource(R.string.fd_why_repo, line.arg)
}

@Composable
fun FdWhySheet(app: FdApp?, installedCode: Long?, versions: List<FdVersion>, system: Boolean, signatureDiffers: Boolean, store: FdStore, onClose: () -> Unit) {
    val context = LocalContext.current
    val lines = remember(app, installedCode) {
        val repo = app?.let { a -> FdDb.of(context).repo(a.repo) }
        val days = repo?.let { ((System.currentTimeMillis() - it.fetched) / 86_400_000L).toInt() } ?: 0
        val hide = app?.let { FdUpdates.hide(it.id, it.versionCode, store.ignored(), store.skipped(), store.snoozed(), System.currentTimeMillis()) } ?: FdHide.None
        FdUpdates.diagnose(app, installedCode, versions, system, signatureDiffers, hide, app?.id in store.beta(), store.on(FdOption.Travel), days, repo?.maxAgeDays ?: 14)
    }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_why_title)) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            lines.forEach { MetroText("• " + whyText(it), size = 15.sp, weight = FontWeight.Normal, maxLines = 6) }
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}

/** How the choices of this session look in the options sheet: speed, monthly data, how often, the night window (F227, F231, F246, F262). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdLimitChoices(store: FdStore, onChanged: () -> Unit) {
    var speed by remember { mutableIntStateOf(store.speedKbps) }
    var data by remember { mutableIntStateOf(store.dataLimitMb) }
    var hours by remember { mutableIntStateOf(store.bgHours) }
    var night by remember { mutableIntStateOf(store.nightStart * 100 + store.nightEnd) }
    val context = LocalContext.current
    @Composable fun Choices(title: Int, options: List<Pair<String, Int>>, selected: Int, tag: String, pick: (Int) -> Unit) {
        MetroText(stringResource(title), size = 15.sp, color = LocalAccent.current, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, (label, value) -> PageChip(label, value == selected, "$tag:$i") { pick(value) } }
        }
    }
    val none = stringResource(R.string.fd_any)
    Choices(R.string.fd_o_speed, listOf(none to 0, "256 kB/s" to 256, "1 MB/s" to 1024, "4 MB/s" to 4096), speed, "fd:o:speed") { speed = it; store.speedKbps = it; onChanged() }
    Choices(R.string.fd_o_data, listOf(none to 0, "100 MB" to 100, "500 MB" to 500, "1 GB" to 1024, "3 GB" to 3072), data, "fd:o:data") { data = it; store.dataLimitMb = it; onChanged() }
    Choices(R.string.fd_o_hours, listOf(6, 12, 24, 48).map { "$it h" to it }, hours, "fd:o:hours") { hours = it; store.bgHours = it; FdBackground.schedule(context); onChanged() }
    Choices(R.string.fd_o_night, listOf(0 to 6, 1 to 5, 2 to 6, 3 to 7, 22 to 6).map { (a, b) -> "$a–$b" to a * 100 + b }, night, "fd:o:night") { night = it; store.nightStart = it / 100; store.nightEnd = it % 100; onChanged() }
}

/** The users of the phone (the owner, a second user, a work profile) to install for, when Shizuku can say which there are (F284). */
@Composable
fun FdUserSheet(onPick: (Int) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val users by produceState<List<FdUser>?>(null) { value = withContext(Dispatchers.IO) { FdShizuku.users(context) } }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_user_title)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PageNote(stringResource(R.string.fd_user_note))
            if (users == null) PageNote(stringResource(R.string.fd_updating))
            users.orEmpty().forEach { u -> MetroButton(u.name + " (" + u.id + ")", Modifier.fillMaxWidth().testTag("fd:user:${u.id}")) { onPick(u.id); onClose() } }
            MetroButton(stringResource(R.string.fd_cancel), Modifier.fillMaxWidth()) { onClose() }
        }
    }
}
