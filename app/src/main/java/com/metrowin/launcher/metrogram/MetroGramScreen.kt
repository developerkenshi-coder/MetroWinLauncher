package com.metrowin.launcher.metrogram

import com.metrowin.launcher.ui.components.PivotPager
import com.metrowin.launcher.ui.anim.Motion
import com.metrowin.launcher.ui.anim.metroTween
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.BroadcastReceiver
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.metrowin.launcher.model.Glyph
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.GlyphIcon
import com.metrowin.launcher.ui.components.PivotHeader
import com.metrowin.launcher.ui.settings.PictureViewer
import com.metrowin.launcher.ui.theme.LocalAccent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.metrowin.launcher.MainActivity
import com.metrowin.launcher.R
import com.metrowin.launcher.data.MetroGram
import com.metrowin.launcher.data.MetroGramFlow
import com.metrowin.launcher.data.MetroGramJob
import com.metrowin.launcher.data.MetroGramLookup
import com.metrowin.launcher.data.MetroGramPage
import com.metrowin.launcher.data.MetroGramRelease
import com.metrowin.launcher.data.MetroGramWhy
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.fdroid.openUrl
import com.metrowin.launcher.data.UpdateInstaller
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.pages.PageNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun MetroGramScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var installed by remember { mutableStateOf(MetroGram.installed(context)) }
    var lookup by remember { mutableStateOf<MetroGramLookup?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var needsPermission by remember { mutableStateOf(false) }
    val job by MetroGramFlow.job.collectAsStateWithLifecycle()
    val page = MetroGram.page(installed, lookup, job)

    // Only the look at the latest release goes to GitHub here; the file is asked for when Download is pressed.
    LaunchedEffect(attempt) {
        lookup = null
        lookup = withContext(Dispatchers.IO) { MetroGram.lookup() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        installed = MetroGram.installed(context)
        if (needsPermission && UpdateInstaller.mayInstall(context)) needsPermission = false
    }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                installed = MetroGram.installed(context)
                if (installed != null) MetroGramFlow.reset()
            }
        }
        val filter = IntentFilter().apply { addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REPLACED); addAction(Intent.ACTION_PACKAGE_REMOVED); addDataScheme("package") }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    fun download(release: MetroGramRelease) {
        if (UpdateInstaller.mayInstall(context)) MetroGramFlow.start(context, release) else needsPermission = true
    }
    fun open() {
        context.packageManager.getLaunchIntentForPackage(MetroGram.PACKAGE)?.let { runCatching { context.startActivity(it) }; onBack() }
    }

    val shown = (page as? MetroGramPage.Ready)?.release ?: (page as? MetroGramPage.Problem)?.release ?: (page as? MetroGramPage.Installed)?.update
    val pager = rememberPagerState { 3 }
    var viewing by remember { mutableStateOf<Int?>(null) }
    viewing?.let { start -> PictureViewer(METROGRAM_PICTURES, start) { viewing = null } }

    MiniFrame {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The head of a page of the Store of Windows Phone: the icon, the name, who made it and how big it is.
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                StoreIcon((job as? MetroGramJob.Downloading)?.percent)
                Column {
                    MetroText(stringResource(R.string.stock_metrogram).lowercase(), size = 36.sp, modifier = Modifier.testTag("mg:title"))
                    PageNote(PUBLISHER)
                    PageNote(stringResource(R.string.mg_size, Formatter.formatShortFileSize(context, shown?.apkSize ?: USUAL_SIZE)), Modifier.testTag("mg:size"))
                }
            }
            Status(page, needsPermission)
            MetroText(
                stringResource(R.string.mg_github), size = 18.sp, color = LocalAccent.current,
                modifier = Modifier.metroPress(onClick = { openUrl(context, MetroGram.LATEST_PAGE) }).heightIn(min = 48.dp).wrapContentHeight().testTag("mg:link"),
            )
            if (page is MetroGramPage.Installed && !remember(installed) { SettingsStore.of(context).thirdPartyTilesOn() }) {
                PageNote(stringResource(R.string.mg_tiles_off), Modifier.testTag("mg:tiles"))
                MetroButton(stringResource(R.string.mg_open_tiles), Modifier.fillMaxWidth()) {
                    runCatching { context.startActivity(Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SETTINGS, true).putExtra(MainActivity.EXTRA_SETTINGS_PAGE, "LiveTiles")) }
                }
            }
        }
        PivotHeader(listOf(stringResource(R.string.mg_tab_about), stringResource(R.string.mg_tab_pictures), stringResource(R.string.mg_tab_new)), pager, Modifier.padding(horizontal = 24.dp), size = 26.sp)
        PivotPager(pager, Modifier.weight(1f).fillMaxWidth()) { tab ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (tab) {
                    0 -> {
                        MetroText(stringResource(R.string.mg_what), size = 18.sp)
                        MetroText(stringResource(R.string.mg_for), size = 18.sp)
                        PageNote(stringResource(R.string.mg_offers))
                        PageNote(stringResource(R.string.mg_features))
                        PageNote(stringResource(R.string.mg_api))
                        PageNote(stringResource(R.string.mg_optional))
                        if (installed == null || shown != null) {
                            PageNote(stringResource(R.string.mg_source, MetroGram.SOURCE), Modifier.testTag("mg:source"))
                            if (shown != null) {
                                PageNote(stringResource(R.string.mg_file, shown.apkName, Formatter.formatShortFileSize(context, shown.apkSize)), Modifier.testTag("mg:file"))
                                PageNote(stringResource(R.string.mg_version, shown.version))
                            }
                        }
                    }
                    1 -> METROGRAM_PICTURES.forEachIndexed { index, picture ->
                        Image(
                            painterResource(picture), contentDescription = stringResource(R.string.stock_metrogram), contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth(0.7f).align(Alignment.CenterHorizontally).metroPress(onClick = { viewing = index }).testTag("mg:picture:$index"),
                        )
                    }
                    else -> PageNote(shown?.let { MetroGram.notes(it.notes, LocalConfiguration.current.locales[0].language) }?.takeIf { it.isNotBlank() } ?: stringResource(R.string.mg_no_notes), Modifier.testTag("mg:notes"))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(R.string.mg_back), Modifier.weight(1f).testTag("mg:back")) { MetroGramFlow.reset(); onBack() }
            when {
                needsPermission -> MetroButton(stringResource(R.string.mg_open_settings), Modifier.weight(1f).testTag("mg:action"), ButtonRole.Primary) { UpdateInstaller.openPermissionScreen(context) }
                page is MetroGramPage.Busy -> if (page.job is MetroGramJob.Downloading) MetroButton(stringResource(R.string.mg_cancel), Modifier.weight(1f).testTag("mg:action")) { MetroGramFlow.cancel() }
                page is MetroGramPage.Installed -> {
                    page.update?.let { release -> MetroButton(stringResource(R.string.mg_update), Modifier.weight(1f).testTag("mg:update"), ButtonRole.Primary) { download(release) } }
                    MetroButton(stringResource(R.string.mg_open), Modifier.weight(1f).testTag("mg:action"), ButtonRole.Primary) { open() }
                }
                page is MetroGramPage.Ready -> MetroButton(stringResource(R.string.mg_download), Modifier.weight(1f).testTag("mg:action"), ButtonRole.Primary) { download(page.release) }
                page is MetroGramPage.Checking -> Unit
                page is MetroGramPage.Problem -> MetroButton(stringResource(R.string.mg_retry), Modifier.weight(1f).testTag("mg:action"), ButtonRole.Primary) {
                    MetroGramFlow.reset()
                    // A refusal comes from the file, so the same release is asked again; a lost connection or a failed look starts from the look.
                    if (page.release == null || page.why == MetroGramWhy.Offline) attempt++ else download(page.release)
                }
                else -> MetroButton(stringResource(R.string.mg_retry), Modifier.weight(1f).testTag("mg:action"), ButtonRole.Primary) { attempt++ }
            }
        }
    }
}

@Composable
private fun Status(page: MetroGramPage, needsPermission: Boolean) {
    val tag = Modifier.testTag("mg:status")
    when {
        needsPermission -> PageNote(stringResource(R.string.mg_needs_permission), tag)
        page is MetroGramPage.Checking -> { MetroProgressBar(); PageNote(stringResource(R.string.mg_checking), tag) }
        page is MetroGramPage.NoRelease -> PageNote(stringResource(R.string.mg_no_release), tag)
        page is MetroGramPage.Offline -> PageNote(stringResource(R.string.mg_offline), tag)
        page is MetroGramPage.RateLimited -> PageNote(stringResource(R.string.mg_rate_limited), tag)
        page is MetroGramPage.LookupFailed -> PageNote(stringResource(R.string.mg_lookup_failed), tag)
        page is MetroGramPage.Busy -> when (val job = page.job) {
            // The dots of Windows Phone fly while the bar fills.
            is MetroGramJob.Downloading -> { MetroProgressBar(); MetroProgressBar(progress = job.percent / 100f); PageNote(stringResource(R.string.mg_downloading, job.percent), tag) }
            MetroGramJob.Verifying -> { MetroProgressBar(); PageNote(stringResource(R.string.mg_verifying), tag) }
            else -> { MetroProgressBar(); PageNote(stringResource(R.string.mg_installing), tag) }
        }
        page is MetroGramPage.Problem -> MetroText(stringResource(why(page.why)), size = 18.sp, modifier = tag)
        page is MetroGramPage.Installed -> {
            MetroText(stringResource(R.string.mg_installed, page.installed.name), size = 18.sp, modifier = tag)
            page.update?.let { PageNote(stringResource(R.string.mg_new, it.version)) }
        }
    }
}

private fun why(why: MetroGramWhy) = when (why) {
    MetroGramWhy.Offline -> R.string.mg_offline
    MetroGramWhy.Failed -> R.string.mg_failed
    MetroGramWhy.NoKey -> R.string.mg_why_nokey
    MetroGramWhy.BadHash -> R.string.mg_why_hash
    MetroGramWhy.NotMetroGram -> R.string.mg_why_notapp
    MetroGramWhy.WrongSigner -> R.string.mg_why_signer
    MetroGramWhy.Older -> R.string.mg_why_older
}

/** The icon of the app as a tile; while the file comes, the accent fills it from the bottom. */
@Composable
private fun StoreIcon(percent: Int?) {
    val accent = LocalAccent.current
    val filled by animateFloatAsState((percent ?: 100) / 100f, metroTween(Motion.COLLAPSE_MS), label = "mg:fill")
    Box(Modifier.size(96.dp).background(accent.copy(alpha = 0.3f)), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(filled).background(accent))
        GlyphIcon(Glyph.MetroGram, 56.dp, Modifier.align(Alignment.Center), Color.White)
    }
}

/** The pictures of MetroGram, taken from its made-up demo account; the page of the author's projects shows the same ones. */
internal val METROGRAM_PICTURES = listOf(R.drawable.prj_metrogram_1, R.drawable.prj_metrogram_2, R.drawable.prj_metrogram_3, R.drawable.prj_metrogram_4)

private const val PUBLISHER = "developerkenshi-coder"

/** The size of the APK of version 27.1S, said while no release tells the real one. */
private const val USUAL_SIZE = 117_492_600L
