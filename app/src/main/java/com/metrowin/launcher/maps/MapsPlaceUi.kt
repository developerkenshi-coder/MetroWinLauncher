package com.metrowin.launcher.maps

import android.graphics.ColorFilter
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MarkIcon
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay
import org.osmdroid.tileprovider.MapTileProviderBase
import org.osmdroid.util.MapTileIndex
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/** What the card of a place is drawn with besides the place: the pieces of the screen made by the same hands as the sheet (MG27 to MG42). */

/** One of the four large squares of the card (MG32): a drawn sign over a word; the first is filled with the accent. */
@Composable
internal fun ActionSquare(mark: Mark, label: String, tag: String, filled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val ink = if (filled) com.metrowin.launcher.ui.theme.ColorMath.inkOn(accent) else colors.foreground
    Column(
        modifier.heightIn(min = 72.dp).background(if (filled) accent else colors.subtle.copy(alpha = 0.18f)).metroPress(onClick = onClick).testTag(tag)
            .semantics(mergeDescendants = true) { role = Role.Button }.padding(horizontal = 2.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        MarkIcon(mark, 28.dp, color = ink)
        MetroText(label, size = MapsStyle.T12.sp, color = ink, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Directions, Save, Share and Call as four squares (MG32); with no phone, three. They go to a second row when four do not fit (large text, a narrow screen). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActionSquares(saved: Boolean, call: Boolean, onRoute: () -> Unit, onSave: () -> Unit, onShare: () -> Unit, onCall: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val each = Modifier.weight(1f).widthIn(min = 64.dp)
        ActionSquare(Mark.Arrow, stringResource(R.string.mp2_directions), "maps:go", true, each, onRoute)
        ActionSquare(if (saved) Mark.StarFill else Mark.Star, stringResource(if (saved) R.string.mp2_saved else R.string.mp2_save), "maps:save", false, each, onSave)
        ActionSquare(Mark.Share, stringResource(R.string.mp2_share_short), "maps:share", false, each, onShare)
        if (call) ActionSquare(Mark.CallIn, stringResource(R.string.mp2_call), "maps:call", false, each, onCall)
    }
}

/**
 * The band at the top of the card (MG31): the photo of a saved place with a gradient at the foot, or a square of the color of its kind with the large sign of the kind, the way
 * the marker on the map is made.
 */
@Composable
internal fun PlaceBanner(place: Place, saved: Boolean) {
    val context = LocalContext.current
    val photo = remember(place.lat, place.lon, saved) { if (saved) PlaceMedia.load(context, place, 900) else null }
    val color = placeColor(place, LocalAccent.current.toArgb())
    Box(Modifier.fillMaxWidth().height(96.dp).background(Color(color)).testTag("maps:banner")) {
        if (photo != null) {
            Image(photo.asImageBitmap(), place.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000)))))
        } else {
            val ink = Color(MapsStyle.ink(color))
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hasGlyph(place.kind)) Glyph(place.kind, 56.dp, ink)
                else MetroText(place.name.ifBlank { "·" }.take(1).uppercase(), size = MapsStyle.T42.sp, color = ink, maxLines = 1)
                kindLabel(place.kind)?.let { MetroText(stringResource(it), size = MapsStyle.T24.sp, color = ink, maxLines = 2, modifier = Modifier.weight(1f)) }
            }
        }
    }
}

/** The line "Open · closes at 22:00" in a color: green while open, orange when it closes within the hour, red when closed (MG34). */
@Composable
internal fun OpenStatus(hours: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val status = remember(hours) { OpeningHours.status(hours) } ?: return
    val days = remember { DateFormatSymbols.getInstance(Locale.getDefault()).weekdays }
    fun time(minute: Int) = DateFormat.getTimeFormat(context).format(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, minute / 60); set(Calendar.MINUTE, minute % 60) }.time)
    fun day(ahead: Int) = days[(Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1 + ahead) % 7 + 1]
    val text = when {
        status.open && status.minute < 0 -> stringResource(R.string.mg_open_24)
        status.open && status.soon -> stringResource(R.string.mg_closing_soon, time(status.minute))
        status.open && status.daysAhead == 0 -> stringResource(R.string.mg_open_closes, time(status.minute))
        status.open -> stringResource(R.string.mg_open_closes_day, day(status.daysAhead), time(status.minute))
        status.minute < 0 -> stringResource(R.string.mg_closed)
        status.daysAhead == 0 -> stringResource(R.string.mg_closed_opens, time(status.minute))
        else -> stringResource(R.string.mg_closed_opens_day, day(status.daysAhead), time(status.minute))
    }
    val color = if (!status.open) MapsStyle.Red else if (status.soon) MapsStyle.Orange else MapsStyle.Green
    Row(modifier.fillMaxWidth().testTag("maps:open"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).background(Color(color)))
        MetroText(text, size = MapsStyle.T20.sp, color = Color(color), maxLines = 3, modifier = Modifier.weight(1f))
    }
}

/** The week as seven bars from midnight to midnight, the hours of opening filled, the day of today in the accent (MG33). */
@Composable
internal fun HoursWeek(hours: String) {
    val week = remember(hours) { OpeningHours.week(hours) } ?: return
    val names = remember { DateFormatSymbols.getInstance(Locale.getDefault()).shortWeekdays }
    val today = (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) + 5) % 7
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    Column(Modifier.fillMaxWidth().testTag("maps:week"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        week.forEachIndexed { d, spans ->
            val mine = d == today
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                MetroText(names[(d + 1) % 7 + 1].trimEnd('.'), size = MapsStyle.T14.sp, color = if (mine) accent else colors.subtle, maxLines = 1, modifier = Modifier.width(44.dp))
                Canvas(Modifier.weight(1f).height(if (mine) 12.dp else 8.dp)) {
                    drawRect(colors.subtle.copy(alpha = 0.18f))
                    spans.forEach { s -> drawRect(if (mine) accent else colors.foreground.copy(alpha = 0.55f), Offset(size.width * s.first / 1440f, 0f), Size(size.width * (s.last - s.first) / 1440f, size.height)) }
                }
            }
        }
    }
}

/** A line of information with a square sign and the text; the touch tilts it (MG35). */
@Composable
internal fun InfoRow(mark: Mark, text: String, tag: String, description: String? = null, oneLine: Boolean = false, onClick: () -> Unit) {
    val accent = LocalAccent.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = MapsStyle.TOUCH_DP.dp).metroPress(onClick = onClick).testTag(tag).semantics(mergeDescendants = true) { role = Role.Button; description?.let { contentDescription = it } },
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).background(accent), contentAlignment = Alignment.Center) { MarkIcon(mark, 20.dp, color = com.metrowin.launcher.ui.theme.ColorMath.inkOn(accent)) }
        MetroText(text, size = MapsStyle.T16.sp, maxLines = if (oneLine) 1 else 3, modifier = Modifier.weight(1f))
    }
}

/** The tiles the map already uses, for the small map of the card; the filter is that of the map, so that the small one is as dark as the big one. */
internal class MiniTiles(val provider: MapTileProviderBase, val filter: ColorFilter?)

/** The tile (x, y) of zoom [z] that holds a place, and where in it the place is (0 to 1 each way). Pure. */
internal fun tileOf(lat: Double, lon: Double, z: Int): Pair<DoubleArray, DoubleArray> {
    val n = (1 shl z).toDouble()
    val x = (lon + 180) / 360 * n
    val latRad = Math.toRadians(lat.coerceIn(-85.05, 85.05))
    val y = (1 - ln(tan(latRad) + 1 / cos(latRad)) / PI) / 2 * n
    return doubleArrayOf(floor(x), floor(y)) to doubleArrayOf(x - floor(x), y - floor(y))
}

/**
 * A small map of the place made of the tiles of the map in use (MG36): at most six tiles of zoom 15 from what the phone keeps, or asked of the same server as the big map
 * (no other service, no wide download); a touch makes it taller. With no network and no tile kept it stays the plain ground with the marker.
 */
@Composable
internal fun MiniMap(place: Place, tiles: MiniTiles, tall: Boolean, onToggle: () -> Unit) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val reduced = LocalReduceMotion.current
    val z = 15
    var tick by remember { mutableIntStateOf(0) }
    var missing by remember { mutableIntStateOf(1) }
    // Tiles come in a moment after they are asked for: look again a few times, then stop (nothing runs while the card rests).
    LaunchedEffect(place.lat, place.lon, tall) { repeat(12) { if (missing > 0) { delay(400); tick++ } } }
    val (cell, inside) = remember(place.lat, place.lon) { tileOf(place.lat, place.lon, z) }
    val description = stringResource(R.string.mg_mini_map)
    Box(
        Modifier.fillMaxWidth().height(if (tall) 240.dp else 130.dp).background(colors.subtle.copy(alpha = 0.12f)).metroPress(onClick = onToggle).testTag("maps:minimap")
            .semantics(mergeDescendants = true) { role = Role.Button; contentDescription = description },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION") tick
            val side = 200.dp.toPx()
            val cx = size.width / 2 - (inside[0] * side).toFloat()
            val cy = size.height / 2 - (inside[1] * side).toFloat()
            var lost = 0
            val n = 1 shl z
            drawIntoCanvas { c ->
                for (dx in -2..2) for (dy in -2..2) {
                    val left = cx + dx * side
                    val top = cy + dy * side
                    if (left + side < 0 || left > size.width || top + side < 0 || top > size.height) continue
                    val d = tiles.provider.getMapTile(MapTileIndex.getTileIndex(z, Math.floorMod(cell[0].toInt() + dx, n), (cell[1].toInt() + dy).coerceIn(0, n - 1)))
                    if (d == null) { lost++; continue }
                    d.setBounds(left.toInt(), top.toInt(), (left + side).toInt(), (top + side).toInt())
                    d.colorFilter = tiles.filter
                    d.draw(c.nativeCanvas)
                }
            }
            missing = lost
            // The place: a square of the accent with a white edge, as on the map.
            val half = 8.dp.toPx()
            drawRect(Color.White, Offset(size.width / 2 - half - 2.dp.toPx(), size.height / 2 - half - 2.dp.toPx()), Size(2 * half + 4.dp.toPx(), 2 * half + 4.dp.toPx()))
            drawRect(accent, Offset(size.width / 2 - half, size.height / 2 - half), Size(2 * half, 2 * half))
        }
    }
    @Suppress("UNUSED_EXPRESSION") reduced
}

/** The credit of the data of the place (MG37): small, with a sign, and a touch opens the page of the license. */
@Composable
internal fun OsmCredit(onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = MapsStyle.TOUCH_DP.dp).metroPress(onClick = onOpen).testTag("maps:osm").semantics(mergeDescendants = true) { role = Role.Button },
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        MarkIcon(Mark.Open, 16.dp, color = LocalMetroColors.current.subtle)
        MetroText(stringResource(R.string.mg_osm_credit), size = MapsStyle.T12.sp, color = LocalMetroColors.current.subtle, maxLines = 2, modifier = Modifier.weight(1f))
    }
}

/** What a list says when it has nothing (MG41): a large sign, a light sentence, and the way out when there is one. */
@Composable
internal fun EmptyState(kind: String, text: String, actionLabel: String? = null, tag: String = "maps:empty", onAction: () -> Unit = {}) {
    val colors = LocalMetroColors.current
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(88.dp).background(colors.subtle.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) { Glyph(kind, 56.dp, colors.subtle) }
        MetroText(text, size = MapsStyle.T20.sp, color = colors.subtle, textAlign = TextAlign.Center, maxLines = 4, modifier = Modifier.fillMaxWidth())
        if (actionLabel != null) MetroButton(actionLabel, Modifier.fillMaxWidth().heightIn(min = MapsStyle.TOUCH_DP.dp).testTag("$tag:action"), com.metrowin.launcher.ui.components.ButtonRole.Primary) { onAction() }
    }
}
