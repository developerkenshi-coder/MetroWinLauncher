package com.metrowin.launcher.maps

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import java.text.DateFormat
import java.util.Date

/** A line of the log of requests: the time, the service, the endpoint, the code (a dot for no answer) and the milliseconds. */
internal fun logLine(e: NetEntry, time: DateFormat): String = "${time.format(Date(e.at))} ${e.service.label} ${e.endpoint} ${if (e.code == 0) "·" else e.code.toString()} ${e.ms} ms"

/**
 * The health of the map (MT97) in the options of Map and data: the requests of this session by service with the failures and the times, the memory, the log of the requests (MT80, which may be
 * cleared) and a button that shares a report with no place in it (MT98). All of it is on the phone; nothing is sent unless the user shares the report.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HealthDialog(store: MapsStore, onClose: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var showLog by remember { mutableStateOf(false) }
    val entries = remember(tick) { MapsHealth.entries() }
    val services = remember(tick) { MapsHealth.services(entries) }
    val memory = remember(tick) { MapsHealth.memoryMb() }
    val time = remember { java.text.DateFormat.getTimeInstance(DateFormat.MEDIUM) }
    Panel(onClose, stringResource(R.string.mt4_health_title)) {
        PageNote(stringResource(R.string.mt4_health_note))
        // What gives the position now: the sources the phone has switched on (satellites, fused, network) and the satellites in use by constellation.
        val context = androidx.compose.ui.platform.LocalContext.current
        val sources = remember { Gps.sources(context.getSystemService(android.location.LocationManager::class.java), Gps.precise(context)).joinToString(", ").ifEmpty { "—" } }
        PageNote(stringResource(R.string.mt6_health_sources, sources))
        PageNote(stringResource(R.string.mt6_health_sats, GpsHealth.satellites().ifEmpty { "—" }))
        PageNote(stringResource(R.string.mp13_counts, store.requestCounts().joinToString(" · ") { (s, today, all) -> "${s.label} $today ($all)" }))
        if (services.isEmpty()) PageNote(stringResource(R.string.mt4_health_none), Modifier.fillMaxWidth())
        services.forEach { PageNote(stringResource(R.string.mt4_health_line, it.service.label, it.requests, it.failed, it.avgMs, it.maxMs)) }
        PageNote(stringResource(R.string.mt4_health_memory, memory.first, memory.second, ArtCache.size))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageChip(stringResource(R.string.mt4_health_log), showLog, "maps:health:log") { showLog = !showLog }
            PageChip(stringResource(R.string.mt4_health_clear), false, "maps:health:clear") { MapsHealth.clear(); tick++ }
        }
        if (showLog) {
            if (entries.isEmpty()) PageNote(stringResource(R.string.mt4_health_log_empty))
            entries.takeLast(40).asReversed().forEach { MetroText(logLine(it, time), size = 13.sp, maxLines = 3, modifier = Modifier.fillMaxWidth()) }
        }
        Wide(stringResource(R.string.mt4_health_report), ButtonRole.Primary, "maps:health:report") {
            val text = MapsHealth.report(context, store)
            runCatching {
                context.startActivity(
                    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.mt4_health_report_title)), null)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
}
