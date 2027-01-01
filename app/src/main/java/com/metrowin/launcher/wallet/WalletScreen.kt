package com.metrowin.launcher.wallet

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import com.metrowin.launcher.ui.tablet.tabletWide
import com.metrowin.launcher.ui.components.PageSwitch
import android.app.Activity
import android.app.KeyguardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.metrowin.launcher.R
import com.metrowin.launcher.data.readAtMost
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** The page that is open, as a short text so it can be kept over a turn of the phone: "" the list, "v:id" a card, "e:id" an edit, "n:id" a new card. */
private const val LIST = ""

private class ExportJob(val cards: List<Card>, val passphrase: String?, val full: Boolean)

@Composable
fun WalletScreen(incoming: android.net.Uri? = null, onIncomingTaken: () -> Unit = {}, wantedCard: String? = null, onWantedTaken: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vault = remember { WalletVault(context) }
    val prefs = remember { WalletPrefs(context) }
    val photos = remember { WalletPhotos(context) }
    val lock = remember { Mutex() }
    val latest = remember { AtomicReference<List<Card>>(emptyList()) }
    var cards by remember { mutableStateOf<List<Card>?>(null) }
    var unreadable by remember { mutableStateOf(false) }
    var pageKey by rememberSaveable { mutableStateOf(LIST) }
    var lastUnlock by rememberSaveable { mutableLongStateOf(0L) }
    var pendingOpen by rememberSaveable { mutableStateOf<String?>(null) }
    var options by rememberSaveable { mutableStateOf(false) }
    val today = rememberToday()
    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { vault.load() to vault.unreadable }
        latest.set(loaded.first)
        cards = loaded.first
        unreadable = loaded.second
        if (loaded.second) MetroToast.show(context, R.string.wal_unreadable)
    }
    val all = cards.orEmpty()
    KeepSecure(prefs.secure.on && pageKey != LIST)

    /**
     * Every change is written, in the order it was made: each write takes the newest list, so an older one never lands on top of a newer.
     * The reminders of the end dates follow the change ([force]: all of them are made again, as when the switch is turned).
     */
    fun commit(changed: List<Card>, force: Boolean = false) {
        val before = latest.get()
        val next = WalletAlerts.sync(context, if (force) emptyList() else before, changed, prefs.alert.on)
        if (!force) {
            val known = before.map { it.id }.toSet()
            prefs.noteAdded(next.count { it.id !in known })
        }
        if (next.isNotEmpty()) prefs.noteBase(System.currentTimeMillis())
        cards = next
        latest.set(next)
        scope.launch(Dispatchers.IO) {
            if (!lock.withLock { vault.save(latest.get()) }) withContext(Dispatchers.Main) { MetroToast.show(context, R.string.wal_save_failed) }
        }
    }

    // --- the lock of the phone, if the user asked for it
    val keyguard = remember { context.getSystemService(KeyguardManager::class.java) }
    val unlockIntent = remember { runCatching { keyguard?.createConfirmDeviceCredentialIntent(context.getString(R.string.wal_unlock_title), context.getString(R.string.wal_unlock_text)) }.getOrNull() }
    fun needsUnlock() = prefs.lock.on && unlockIntent != null && prefs.relock.needsToOpen(System.currentTimeMillis(), lastUnlock)

    fun openNow(id: String) {
        if (prefs.history.on) commit(all.map { if (it.id == id) it.copy(lastUsed = System.currentTimeMillis(), uses = it.uses + 1) else it })
        pageKey = "v:$id"
    }
    val unlock = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingOpen
        pendingOpen = null
        if (result.resultCode == Activity.RESULT_OK) {
            lastUnlock = System.currentTimeMillis()
            if (id != null) openNow(id)
        }
    }
    fun open(card: Card) {
        if (needsUnlock()) { pendingOpen = card.id; unlock.launch(unlockIntent!!) } else openNow(card.id)
    }
    // Straight to the card used most (it needs the history, which counts the uses); once per opening, so Back still reaches the list.
    var directDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(cards) {
        val loaded = cards ?: return@LaunchedEffect
        if (directDone) return@LaunchedEffect
        directDone = true
        if (prefs.direct.on && pageKey == LIST) loaded.maxByOrNull { it.uses }?.takeIf { it.uses > 0 }?.let(::open)
    }
    // The tile of a card on Start: the card opens as a tap in the list would open it, so the lock of the wallet still asks (once the cards are read).
    LaunchedEffect(cards, wantedCard) {
        val id = wantedCard ?: return@LaunchedEffect
        val loaded = cards ?: return@LaunchedEffect
        onWantedTaken()
        loaded.firstOrNull { it.id == id }?.let(::open)
    }
    // A card restored by the system after the lock ran out is not shown without it.
    LaunchedEffect(pageKey, prefs.lock.on) {
        if (pageKey.startsWith("v:") && prefs.lock.on && unlockIntent != null && prefs.relock.needsToStay(System.currentTimeMillis(), lastUnlock) && pendingOpen == null) pageKey = LIST
    }
    // Once the cards are read: the pictures no card holds go, the tickets that ended long ago go (with "undo"), and a pass that came from another app is taken in.
    var housekeeping by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(cards != null) {
        val loaded = cards ?: return@LaunchedEffect
        if (housekeeping) return@LaunchedEffect
        housekeeping = true
        if (!unreadable) withContext(Dispatchers.IO) { photos.prune(loaded.flatMap { listOf(it.front, it.back) }.filter { it.isNotEmpty() }.toSet()) }
        val gone = Wallet.expiredTickets(loaded, today, prefs.purgeDays)
        if (gone.isNotEmpty()) {
            commit(loaded.filter { it !in gone })
            MetroToast.show(context, context.resources.getQuantityString(R.plurals.wal_purged, gone.size, gone.size), context.getString(R.string.wal_undo)) { commit(latest.get() + gone) }
        }
    }

    // --- backups
    var exportJob by remember { mutableStateOf<ExportJob?>(null) }
    var askExport by remember { mutableStateOf<List<Card>?>(null) }
    var pendingImport by remember { mutableStateOf<ByteArray?>(null) }
    val written: (android.net.Uri?) -> Unit = { uri ->
        val job = exportJob
        exportJob = null
        if (uri != null && job != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(WalletBackup.write(job.cards, job.passphrase)) } }.isSuccess }
                if (ok && job.full) prefs.markExported(System.currentTimeMillis())
                MetroToast.show(context, if (ok) R.string.wal_export_ok else R.string.wal_export_failed)
            }
        }
    }
    val exportPlain = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json"), written)
    val exportSealed = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream"), written)
    fun launchExport(list: List<Card>, passphrase: String?) {
        exportJob = ExportJob(list, passphrase, full = list.size == all.size)
        if (passphrase == null) exportPlain.launch("metrowin-wallet-" + LocalDate.now() + ".json") else exportSealed.launch("metrowin-wallet-" + LocalDate.now() + ".mwallet")
    }
    fun startExport(list: List<Card>, sealed: Boolean) { if (sealed || prefs.encryptedExport.on) askExport = list else launchExport(list, null) }

    fun finishImport(bytes: ByteArray?, passphrase: String?) {
        scope.launch {
            val result = withContext(Dispatchers.Default) { WalletBackup.read(bytes, passphrase) }
            when (result) {
                is Imported.Cards -> {
                    pendingImport = null
                    val incoming = result.rgb?.let { rgb -> result.cards.map { it.copy(color = nearestAccent(rgb)) } } ?: result.cards
                    val merged = Wallet.merge(all, incoming)
                    val count = Wallet.accepted(merged, incoming)
                    commit(merged)
                    MetroToast.show(context, context.resources.getQuantityString(R.plurals.wal_imported, count, count))
                }
                Imported.NeedsPassphrase -> pendingImport = bytes
                Imported.WrongPassphrase -> { pendingImport = bytes; MetroToast.show(context, R.string.wal_import_wrong_pass) }
                Imported.TooBig -> MetroToast.show(context, R.string.wal_import_too_big)
                Imported.Unreadable -> { pendingImport = null; MetroToast.show(context, R.string.wal_import_unreadable) }
            }
        }
    }
    fun importUri(uri: android.net.Uri) {
        scope.launch {
            // null from the bounded read is "too long"; a stream that cannot be opened is "unreadable".
            val read = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readAtMost(Wallet.MAX_IMPORT_BYTES) } } }
            if (read.isFailure) MetroToast.show(context, R.string.wal_import_unreadable)
            else if (read.getOrNull() == null) MetroToast.show(context, R.string.wal_import_too_big)
            else finishImport(read.getOrNull(), null)
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importUri(uri) }
    LaunchedEffect(incoming, cards != null) {
        val uri = incoming ?: return@LaunchedEffect
        if (cards == null) return@LaunchedEffect
        onIncomingTaken()
        importUri(uri)
    }
    var scanRow by remember { mutableStateOf(false) }

    // --- the pages
    val still = LocalReduceMotion.current || !prefs.motion.on
    Box(Modifier.background(LocalMetroColors.current.background)) {
        // A wide tablet shows the card beside the list; editing stays a page of its own.
        val beside = tabletWide() && pageKey.startsWith("v:")
        val page: @Composable (String) -> Unit = { key ->
                val id = key.drop(2)
                when {
                    key.startsWith("v:") -> {
                        val found = all.firstOrNull { it.id == id }
                        // The page that is leaving after a delete still has the card to draw.
                        val kept = remember(id) { arrayOfNulls<Card>(1) }
                        if (found != null) kept[0] = found
                        val card = found ?: kept[0]
                        if (card == null) LaunchedEffect(Unit) { pageKey = LIST }
                        else CardView(
                            card, prefs, today, photos, onEdit = { pageKey = "e:${card.id}" },
                            onDelete = {
                                val index = all.indexOfFirst { it.id == card.id }
                                commit(all.filter { it.id != card.id }); pageKey = LIST
                                // The card that was deleted can be brought back while the banner is up.
                                MetroToast.show(context, context.getString(R.string.wal_deleted), context.getString(R.string.wal_undo)) {
                                    commit(latest.get().toMutableList().apply { add(index.coerceIn(0, size), card) })
                                }
                            },
                            onBack = { pageKey = LIST },
                            onFavorite = { commit(all.map { if (it.id == card.id) it.copy(favorite = !it.favorite) else it }) },
                            onExport = { startExport(listOf(card), sealed = true) },
                        )
                    }
                    key.startsWith("e:") || key.startsWith("n:") -> {
                        val existing = all.firstOrNull { it.id == id }
                        val card = existing ?: remember(id) { Card(id, "", "", created = System.currentTimeMillis()) }
                        CardEdit(
                            card, prefs, today, photos, all,
                            onOpenExisting = { other -> pageKey = "v:$other" },
                            onSave = { saved ->
                                commit(if (all.any { it.id == saved.id }) all.map { if (it.id == saved.id) saved else it } else all + saved)
                                pageKey = "v:${saved.id}"
                            },
                            onCancel = { pageKey = if (existing != null) "v:$id" else LIST },
                        )
                    }
                    else -> Unit
                }
            }
        PageSwitch(
            page = pageKey.takeIf { it != LIST && !beside },
            onBack = { pageKey = LIST },
            animated = !still,
            list = {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                CardList(
                    cards, prefs, today, unreadable && all.isEmpty(), onOpen = ::open,
                    onNew = { pageKey = "n:${UUID.randomUUID()}" },
                    onScanRow = { scanRow = true },
                    onReorder = { ids -> commit(Wallet.reordered(all, ids)) },
                    backupDue = prefs.backupNudge.on && !unreadable && Wallet.backupDue(all.size, prefs.lastExport, prefs.backupBase, prefs.addedSince, System.currentTimeMillis()),
                    onBackupLater = { prefs.snoozeBackup(System.currentTimeMillis()) },
                    onExport = { startExport(all, sealed = false) },
                    onImport = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "application/vnd.apple.pkpass")) },
                    onOptions = { options = true },
                )
                    }
                    if (beside) Box(Modifier.weight(1f).fillMaxHeight()) { androidx.compose.runtime.key(pageKey) { page(pageKey) } }
                }
            },
            detail = { page(it) },
        )
    }
    askExport?.let { list -> PassphraseDialog(twice = true, onDone = { askExport = null; launchExport(list, it) }, onCancel = { askExport = null }) }
    pendingImport?.let { bytes -> PassphraseDialog(twice = false, onDone = { finishImport(bytes, it) }, onCancel = { pendingImport = null }) }
    if (scanRow) CodeScanDialog(
        onUse = { text, format ->
            val now = latest.get()
            val code = text.take(Wallet.MAX_CODE)
            when {
                now.size >= Wallet.MAX_CARDS -> MetroToast.show(context, R.string.wal_save_failed)
                Wallet.duplicate(now, code, format, "") != null -> MetroToast.show(context, R.string.wal_dup_skipped)
                else -> {
                    val name = context.getString(R.string.wal_scan_row_name, now.size + 1)
                    commit(now + Card(UUID.randomUUID().toString(), name, code, format, created = System.currentTimeMillis()))
                    MetroToast.show(context, context.getString(R.string.wal_scan_row_added, name))
                }
            }
        },
        onCancel = { scanRow = false }, secure = prefs.secure.on, extras = prefs.scanExtras.on, motion = prefs.motion.on, inRow = true,
    )
    if (options) OptionsDialog(prefs, onAlert = { commit(latest.get(), force = true) }) { options = false }
}

@Composable
private fun OptionsDialog(prefs: WalletPrefs, onAlert: () -> Unit, onClose: () -> Unit) {
    DialogFrame(onClose, title = stringResource(R.string.wal_opt_title)) {
        listOf(
            R.string.wal_opt_secure to prefs.secure, R.string.wal_opt_enc_export to prefs.encryptedExport, R.string.wal_opt_lock to prefs.lock,
            R.string.wal_opt_history to prefs.history, R.string.wal_opt_motion to prefs.motion, R.string.wal_opt_expiry to prefs.expiry,
            R.string.wal_opt_preview to prefs.preview, R.string.wal_opt_rich to prefs.rich, R.string.wal_opt_grid to prefs.grid,
            R.string.wal_opt_group to prefs.group, R.string.wal_opt_group_label to prefs.groupLabel, R.string.wal_opt_scan to prefs.scanExtras, R.string.wal_opt_direct to prefs.direct,
            R.string.wal_opt_copy to prefs.copy, R.string.wal_opt_big to prefs.bigNumber, R.string.wal_opt_backup to prefs.backupNudge,
        ).forEach { (label, flag) -> MetroToggle(stringResource(label), flag.on, flag::set) }
        // The reminders are made (or taken away) as the switch is turned.
        MetroToggle(stringResource(R.string.wal_opt_alert), prefs.alert.on, { prefs.alert.set(it); onAlert() })
        MetroButton(
            stringResource(when (prefs.purgeDays) { 7 -> R.string.wal_purge_7; 30 -> R.string.wal_purge_30; else -> R.string.wal_purge_off }),
            Modifier.fillMaxWidth().testTag("wal:options:purge"), onClick = prefs::nextPurge,
        )
        MetroButton(
            stringResource(when (prefs.relock) { Relock.Always -> R.string.wal_relock_always; Relock.Minute -> R.string.wal_relock_minute; Relock.FiveMinutes -> R.string.wal_relock_five; Relock.WhileOpen -> R.string.wal_relock_open }),
            Modifier.fillMaxWidth().testTag("wal:options:relock"), onClick = prefs::nextRelock,
        )
        MetroButton(stringResource(android.R.string.ok), Modifier.fillMaxWidth().testTag("wal:options:ok"), onClick = onClose)
    }
}
