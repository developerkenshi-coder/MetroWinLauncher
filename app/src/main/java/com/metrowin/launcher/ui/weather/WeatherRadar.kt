package com.metrowin.launcher.ui.weather

import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.Http
import com.metrowin.launcher.data.HttpReply
import com.metrowin.launcher.data.HttpRequest
import com.metrowin.launcher.data.SafeHttp
import com.metrowin.launcher.data.WeatherAlerts
import com.metrowin.launcher.data.WeatherData
import com.metrowin.launcher.data.WeatherExtras
import com.metrowin.launcher.data.WeatherRadar
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.MetroType
import com.metrowin.launcher.ui.components.Spacing
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.floor

/** The local alerts of the forecast, when the user turned them on: what they are, and that they are worked out here and are not official. */
@Composable
internal fun AlertsCard(weather: WeatherData) {
    val context = LocalContext.current
    if (!remember { WeatherExtras(context).alerts }) return
    val alerts = remember(weather) { WeatherAlerts.of(weather) }
    if (alerts.isEmpty()) return
    Column(Modifier.padding(top = Spacing.Large).testTag("weather:alerts")) {
        alerts.forEach { MetroText(stringResource(it.kind.text, it.value ?: 0), size = MetroType.Lead, weight = FontWeight.Normal, color = LocalAccent.current, maxLines = 3) }
        MetroText(stringResource(R.string.wxa_unofficial), size = MetroType.Note, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = 3)
    }
}

/** The switches of the local alerts and of their notification (both off at the start). */
@Composable
internal fun AlertsSettings() {
    val extras = WeatherExtras(LocalContext.current)
    var alerts by remember { mutableStateOf(extras.alerts) }
    var notify by remember { mutableStateOf(extras.notify) }
    MetroText(stringResource(R.string.wxa_heading), size = MetroType.Lead, color = LocalAccent.current, modifier = Modifier.padding(top = Spacing.Page))
    MetroToggle(stringResource(R.string.wxa_show), alerts, { alerts = it; extras.alerts = it }, Modifier.testTag("weather:alerts:show"))
    if (alerts) MetroToggle(stringResource(R.string.wxa_notify), notify, { notify = it; extras.notify = it }, Modifier.testTag("weather:alerts:notify"))
    MetroText(
        stringResource(R.string.wxa_hint), size = MetroType.Note, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, maxLines = Int.MAX_VALUE,
        modifier = Modifier.padding(top = Spacing.Small),
    )
}

private class RadarPicture(val base: List<ImageBitmap?>, val rain: List<ImageBitmap?>, val time: Long)

private fun bytes(url: String, keep: Boolean = false): ByteArray? {
    val request = HttpRequest(url, { it.host in WeatherRadar.HOSTS }, headers = mapOf("User-Agent" to SafeHttp.USER_AGENT), maxBytes = 400_000, retries = 0)
    // The map under the rain hardly ever changes: it is kept on the phone, as the tile rules of OpenStreetMap ask.
    return ((if (keep) Http.fetchCached(request) else Http.fetch(request)) as? HttpReply.Body)?.bytes
}

private fun bitmap(url: String, keep: Boolean = false): ImageBitmap? = bytes(url, keep)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }

/**
 * The nine tiles of the map and the nine of the rain, all asked at once; [show] is told of each one as it comes, so the picture fills in
 * and does not wait for the slowest. Null when the index or every tile of the map fails.
 */
private suspend fun loadRadar(latitude: Double, longitude: Double, show: (RadarPicture) -> Unit): RadarPicture? = coroutineScope {
    val grid = WeatherRadar.grid(latitude, longitude)
    var picture = RadarPicture(List(grid.size) { null }, List(grid.size) { null }, 0L)
    // Called back on the thread of the caller, one at a time: no tile overwrites another.
    fun put(change: (RadarPicture) -> RadarPicture) { picture = change(picture); show(picture) }
    fun <T> List<T>.with(i: Int, value: T) = toMutableList().also { it[i] = value }
    val base = grid.mapIndexed { i, (x, y) ->
        launch { withContext(Dispatchers.IO) { bitmap(WeatherRadar.baseUrl(x, y), keep = true) }?.let { tile -> put { RadarPicture(it.base.with(i, tile), it.rain, it.time) } } }
    }
    val frame = withContext(Dispatchers.IO) { bytes(WeatherRadar.INDEX_URL)?.let { WeatherRadar.parseFrame(String(it)) } }
    if (frame == null) return@coroutineScope null
    grid.mapIndexed { i, (x, y) ->
        launch { withContext(Dispatchers.IO) { bitmap(WeatherRadar.radarUrl(frame, x, y)) }?.let { tile -> put { RadarPicture(it.base, it.rain.with(i, tile), frame.time * 1000) } } }
    }.joinAll()
    base.joinAll()
    picture.takeIf { p -> p.base.any { it != null } }
}

/**
 * The radar page: nothing is asked of the network until the button is touched. Then the last picture of RainViewer is drawn over nine
 * OpenStreetMap tiles at a fixed zoom on the place, with a ring where it is.
 */
@Composable
internal fun RadarPage(latitude: Double, longitude: Double) {
    val scope = rememberCoroutineScope()
    var picture by remember { mutableStateOf<RadarPicture?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val colors = LocalMetroColors.current
    MetroText(stringResource(R.string.wxr_note), size = MetroType.Body, weight = FontWeight.Normal, color = colors.subtle, maxLines = 6, modifier = Modifier.padding(top = Spacing.Medium))
    MetroButton(
        stringResource(if (picture == null) R.string.wxr_show else R.string.wxr_refresh), Modifier.fillMaxWidth().padding(top = Spacing.Large).testTag("weather:radar:load"),
        onClick = {
            if (loading) return@MetroButton
            loading = true
            failed = false
            scope.launch {
                val loaded = loadRadar(latitude, longitude) { picture = it }
                if (loaded == null) failed = true else picture = loaded
                loading = false
            }
        },
    )
    if (loading) MetroText(stringResource(R.string.wxr_loading), size = MetroType.Body, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.padding(top = Spacing.Large))
    if (failed) MetroText(stringResource(R.string.wxr_failed), size = MetroType.Body, weight = FontWeight.Normal, color = colors.subtle, maxLines = 3, modifier = Modifier.padding(top = Spacing.Large).testTag("weather:radar:failed"))
    picture?.let { pic ->
        val (fx, fy) = remember(latitude, longitude) { WeatherRadar.tilePosition(latitude, longitude) }
        Canvas(Modifier.fillMaxWidth().padding(top = Spacing.Large).aspectRatio(1f).testTag("weather:radar:map")) {
            val side = (size.width / 3).toInt().coerceAtLeast(1)
            pic.base.forEachIndexed { i, tile -> tile?.let { drawImage(it, dstOffset = IntOffset(i % 3 * side, i / 3 * side), dstSize = IntSize(side, side)) } }
            pic.rain.forEachIndexed { i, tile -> tile?.let { drawImage(it, dstOffset = IntOffset(i % 3 * side, i / 3 * side), dstSize = IntSize(side, side), alpha = 0.85f) } }
            // The place: the middle tile starts at one tile from the left and the top.
            val spot = Offset((fx - floor(fx) + 1).toFloat() * side, (fy - floor(fy) + 1).toFloat() * side)
            drawCircle(Color.White, 9.dp.toPx(), spot)
            drawCircle(accent, 7.dp.toPx(), spot, style = Stroke(3.dp.toPx()))
        }
        MetroText(
            if (pic.time == 0L) "" else stringResource(R.string.wxr_time, DateUtils.formatDateTime(LocalContext.current, pic.time, DateUtils.FORMAT_SHOW_TIME)),
            size = MetroType.Note, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.padding(top = Spacing.Small),
        )
        MetroText(stringResource(R.string.wxr_credit), size = MetroType.Note, weight = FontWeight.Normal, color = colors.subtle, maxLines = 3)
    }
}
