package com.metrowin.launcher.fdroid

import com.metrowin.launcher.ui.anim.metroTween
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.maps.MapsStyle
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay

/** What the page of an app draws in the second half of F-Droid (FG51 to FG62): tiles for the anti-features, the risk bar, a rail of releases, boxes for the hash, tiles for links and gifts. */

/** The anti-features as tiles of orange (red for the worst), each with its words one touch away (FG51). */
@Composable
fun FdAntiTiles(anti: List<String>, bad: Set<String>, name: (String) -> String, says: (String) -> String) {
    val reduce = LocalReduceMotion.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        anti.forEachIndexed { i, k ->
            val fill = Color(if (k in bad) MapsStyle.Red else MapsStyle.Orange)
            val ink = FdStyle.ink(fill)
            val words = says(k)
            var open by rememberSaveable(k) { mutableStateOf(false) }
            Column(
                Modifier.fillMaxWidth().testTag("fd:anti:$i").then(if (reduce) Modifier else Modifier.animateContentSize(metroTween(180))).background(fill)
                    .metroPress(onClick = { if (words.isNotBlank()) open = !open }).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MetroText("⚠ " + name(k), size = 16.sp, weight = FontWeight.Normal, color = ink, maxLines = Int.MAX_VALUE, modifier = Modifier.weight(1f))
                    if (words.isNotBlank()) MetroText(if (open) "▾" else "▸", size = 16.sp, color = ink, maxLines = 1)
                }
                if (open && words.isNotBlank()) MetroText(words, size = 14.sp, weight = FontWeight.Normal, color = ink, maxLines = Int.MAX_VALUE, lineHeight = FdStyle.line(14), modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** Three flat segments: one lit for a low risk, two for a medium one, three for a high one, in green, amber and red (FG52). */
@Composable
fun FdRiskBar(worst: FdRisk, modifier: Modifier = Modifier) {
    val lit = FdG2.riskSegments(worst)
    val color = when (worst) { FdRisk.Low -> FdColors.fresh; FdRisk.Medium -> FdColors.update; FdRisk.High -> FdColors.warn }
    val words = stringResource(when (worst) { FdRisk.High -> R.string.fd_risk_high; FdRisk.Medium -> R.string.fd_risk_medium; FdRisk.Low -> R.string.fd_risk_low })
    Row(modifier.fillMaxWidth().testTag("fd:riskbar").semantics(mergeDescendants = true) { contentDescription = words }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { i -> Box(Modifier.weight(1f).height(12.dp).background(if (i < lit) color else LocalMetroColors.current.subtle.copy(alpha = 0.25f))) }
    }
}

/** A family of permissions: a big sign in a square of the accent, its name and how many it holds (FG53). */
@Composable
fun FdPermHead(group: FdPermGroup, label: String, count: Int) {
    val accent = LocalAccent.current
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(accent), contentAlignment = Alignment.Center) { MetroText(group.glyph, size = 28.sp, color = FdStyle.ink(accent), maxLines = 1, minScale = 0.5f) }
        Column(Modifier.weight(1f)) {
            MetroText(label, size = 17.sp, maxLines = Int.MAX_VALUE)
            PageNote(pluralStringResource(R.plurals.fd_perms_count, count, count))
        }
    }
}

/** One release on the rail of the timeline: a square dot, full for the one on the phone and the one advised, and the line down to the next (FG54). */
@Composable
fun FdRail(filled: Boolean, last: Boolean, content: @Composable () -> Unit) {
    val line = LocalMetroColors.current.subtle
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.width(24.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 10.dp).size(12.dp).then(if (filled) Modifier.background(LocalAccent.current) else Modifier.border(2.dp, line)))
            if (!last) Box(Modifier.width(2.dp).weight(1f).background(line.copy(alpha = 0.4f)))
        }
        Column(Modifier.weight(1f).padding(bottom = 10.dp)) { content() }
    }
}

/** "Installed" and "Recommended" beside a release, in two colours (FG55). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FdVersionLabels(installed: Boolean, recommended: Boolean) {
    if (!installed && !recommended) return
    FlowRow(Modifier.padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (installed) FdPill(stringResource(R.string.fd_is_installed), LocalAccent.current, 2)
        if (recommended) FdPill(stringResource(R.string.fd_ver_recommended), FdColors.fresh, 2)
    }
}

/** The notes of a release: the first sentence in front, the rest under "more" (FG71). */
@Composable
fun FdNotes(text: String, key: String, modifier: Modifier = Modifier) {
    val (head, rest) = remember(text) { FdG2Text.split(text) }
    var more by rememberSaveable(key) { mutableStateOf(false) }
    val reduce = LocalReduceMotion.current
    Column(modifier.fillMaxWidth().then(if (reduce) Modifier else Modifier.animateContentSize(metroTween(180)))) {
        MetroText(head, size = 16.sp, weight = FontWeight.SemiBold, maxLines = Int.MAX_VALUE, lineHeight = FdStyle.line(16))
        if (rest.isNotBlank()) {
            if (more) MetroText(rest, size = 14.sp, weight = FontWeight.Normal, maxLines = Int.MAX_VALUE, lineHeight = FdStyle.line(14))
            MetroText(stringResource(if (more) R.string.fd_less else R.string.fd_more), size = 14.sp, color = accentText(), maxLines = 2, modifier = Modifier.heightIn(min = 48.dp).testTag("fd:notes:$key").metroPress(onClick = { more = !more }).padding(vertical = 12.dp))
        }
    }
}

/** A value in a box of its own, in a fixed-width face and in groups, that a touch copies and says so on the box (FG56). */
@Composable
fun FdHashBox(label: Int, value: String, tag: String, onCopy: (String) -> Unit) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1_500); copied = false } }
    Column(Modifier.fillMaxWidth().testTag(tag).background(LocalMetroColors.current.subtle.copy(alpha = 0.12f)).metroPress(onClick = { onCopy(value); copied = true }).padding(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(label), Modifier.weight(1f))
            if (copied) MetroText(stringResource(R.string.fd_copied), size = 14.sp, color = accentText(), maxLines = 1)
        }
        BasicText(FdG2Text.groups(value), Modifier.padding(top = 2.dp), style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = FdStyle.line(14), color = LocalMetroColors.current.foreground))
    }
}

/** Two apps in a row, each a tile (FG57). */
@Composable
fun FdAppGrid(apps: List<FdApp>, ui: FdUi, onApp: (FdApp) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        apps.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { Box(Modifier.weight(1f)) { FdCell(it, ui, onApp) } }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

/** A link as a tile: what it is, and where it goes in small (FG58). */
@Composable
fun FdLinkTile(label: String, url: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.background(LocalMetroColors.current.subtle.copy(alpha = 0.12f)).heightIn(min = 64.dp).metroPress(onClick = onClick).padding(10.dp)) {
        MetroText(label, size = 16.sp, maxLines = Int.MAX_VALUE)
        // The address may break at its dots: a host has no spaces, and a long one would be cut or broken at big text.
        PageNote(FdG2Text.host(url).replace(".", ".\u200B"))
    }
}

/** A gift as a row with the mark and the colour of its service (FG59). */
@Composable
fun FdDonateTile(url: String, label: String?, onClick: () -> Unit) {
    val s = FdG2Text.service(url)
    val fill = Color(s.color)
    Row(Modifier.fillMaxWidth().background(LocalMetroColors.current.subtle.copy(alpha = 0.12f)).heightIn(min = 56.dp).metroPress(onClick = onClick), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).background(fill), contentAlignment = Alignment.Center) { MetroText(s.mark, size = 28.sp, color = FdStyle.ink(fill), maxLines = 1, minScale = 0.5f) }
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            MetroText(s.name, size = 16.sp, maxLines = 2)
            if (label != null) PageNote(label)
        }
    }
}

/** The bar that comes down from the top once the title has scrolled away: the small icon, the name, and the main button in small (FG61). */
@Composable
fun FdTopBar(app: FdApp, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(LocalMetroColors.current.background).padding(horizontal = 24.dp, vertical = 6.dp).testTag("fd:topbar"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        FdIcon(app, 32)
        MetroText(app.name, size = 20.sp, maxLines = 1, modifier = Modifier.weight(1f))
        if (action != null) MetroText(action, size = 16.sp, weight = FontWeight.Normal, color = FdStyle.ink(LocalAccent.current), maxLines = 1, modifier = Modifier.background(LocalAccent.current).heightIn(min = 40.dp).testTag("fd:topbar:go").metroPress(onClick = onAction).padding(horizontal = 14.dp, vertical = 8.dp))
    }
}

/** The words that need no screen: how the notes split, how a hash is grouped, who a gift goes to. Pure, so they are tested. */
object FdG2Text {
    /** The first sentence of a note and the rest (the first line break or the first full stop followed by a space); the whole note is the first part when it is one sentence. */
    fun split(text: String): Pair<String, String> {
        val t = text.trim()
        val cut = Regex("(?<=[.!?])\\s+|\\n+").find(t)
        return if (cut == null) t to "" else t.substring(0, cut.range.first) to t.substring(cut.range.last + 1).trim()
    }

    /** A hash in groups of eight with a space between, so it breaks at the spaces and not in the middle of a group. */
    fun groups(hex: String): String = hex.chunked(8).joinToString(" ")

    /** The host of an address without `www.`, or the address itself when it has none. */
    fun host(url: String): String = runCatching { java.net.URI(url.trim()).host }.getOrNull()?.removePrefix("www.")?.takeIf { it.isNotEmpty() } ?: url

    class Service(val name: String, val mark: String, val color: Int)

    /** The service a gift goes to, with its mark and a colour of the palette; any other address is named by its host. */
    fun service(url: String): Service = when {
        url.startsWith("bitcoin:") -> Service("Bitcoin", "₿", MapsStyle.Amber)
        url.contains("liberapay.com") -> Service("Liberapay", "L", MapsStyle.Yellow)
        url.contains("opencollective.com") -> Service("Open Collective", "◎", MapsStyle.Cyan)
        url.contains("github.com") -> Service("GitHub Sponsors", "♥", MapsStyle.Steel)
        url.contains("patreon.com") -> Service("Patreon", "P", MapsStyle.Red)
        url.contains("paypal.") -> Service("PayPal", "P", MapsStyle.Cobalt)
        url.contains("ko-fi.com") -> Service("Ko-fi", "K", MapsStyle.Teal)
        url.contains("flattr.com") -> Service("Flattr", "F", MapsStyle.Lime)
        else -> host(url).let { Service(it, it.firstOrNull { c -> c.isLetterOrDigit() }?.uppercase() ?: "◇", MapsStyle.Brown) }
    }
}
