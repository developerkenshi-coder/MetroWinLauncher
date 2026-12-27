package com.metrowin.launcher.ui.start

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.OpenMeteo
import com.metrowin.launcher.data.RainOutlook
import com.metrowin.launcher.data.WeatherBlock
import com.metrowin.launcher.data.WeatherData
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.TileSize
import com.metrowin.launcher.ui.anim.FlipContainer
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.weather.rainOutlookText
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale



/** What the weather is like now besides the temperature: what is felt, the wind and the humidity. */
@Composable
internal fun WeatherDetailsFace(weather: WeatherData) {
    val details = weather.details
    val unit = stringResource(if (weather.fahrenheit) R.string.unit_mph else R.string.unit_kmh)
    val lines = listOfNotNull(
        details.feelsLike?.let { stringResource(R.string.weather_feels_like, it) },
        details.wind?.let { stringResource(R.string.weather_wind_line, it, unit) },
        details.humidity?.let { stringResource(R.string.weather_humidity_line, it) },
        details.rainChance?.let { stringResource(R.string.weather_rain_line, it) },
    ).take(3)
    Column(Modifier.padding(start = FACE_MARGIN, top = FACE_MARGIN, end = FACE_MARGIN), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { MetroText(it, size = 19.sp, weight = FontWeight.Normal, modifier = Modifier.testTag("weather:detail")) }
    }
}


/** A moment of the forecast as the tile writes it: the day or the hour, the degrees, the weather in words. */
private class Ahead(val at: String, val degrees: String, val condition: Int)

/** What comes next: side by side on a wide tile, one under the other on the others, always with the weather in words. */
@Composable
private fun ForecastFace(entries: List<Ahead>, size: TileSize, width: Dp, height: Dp, tag: String) {
    val fontScale = LocalDensity.current.fontScale
    val faded = LocalMetroColors.current.tileContent.copy(alpha = 0.85f)
    val at: @Composable (Ahead) -> Unit = { MetroText(it.at, size = 14.sp, weight = FontWeight.Normal, color = faded, maxLines = 1, modifier = Modifier.testTag(tag)) }
    val condition: @Composable (Ahead, Int) -> Unit = { entry, lines ->
        MetroText(stringResource(entry.condition), size = 13.sp, weight = FontWeight.Normal, maxLines = lines, lineHeight = 15.sp)
    }
    // Above the name of the tile: what does not fit gets smaller, it never runs over the name.
    val room = Modifier.fillMaxSize().padding(start = FACE_MARGIN, top = FACE_MARGIN, end = FACE_MARGIN, bottom = NAME_ROOM)
    if (size == TileSize.Wide) {
        Row(room, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            entries.take(((width - 12.dp) / (90.dp * fontScale)).toInt().coerceIn(1, 3)).forEach { entry ->
                Column(Modifier.weight(1f)) {
                    at(entry)
                    MetroText(entry.degrees, size = 20.sp, maxLines = 1)
                    condition(entry, 2)
                }
            }
        }
    } else {
        Column(room, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            entries.take(((height - NAME_ROOM - 8.dp) / (40.dp * fontScale)).toInt().coerceIn(1, 4)).forEach { entry ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        at(entry)
                        MetroText(entry.degrees, size = 18.sp, maxLines = 1)
                    }
                    condition(entry, 1)
                }
            }
        }
    }
}


/** The weather tile: the temperature in large type with the weather under it, and on the other face the next days. */
/** The faces the weather tile may turn to after the first (the rain, the next hours, the next days, the details, the air), by what the tile has room for and the user chose. */
private class WeatherShape(val outlook: RainOutlook?, val others: List<Char>)

@Composable
private fun weatherShape(weather: WeatherData, size: TileSize): WeatherShape {
    val withDays = size != TileSize.Small && weather.days.size >= 2
    val blocks = LocalTileFeatures.current.weatherBlocks
    val withDetails = size != TileSize.Small && !weather.details.isEmpty && WeatherBlock.Details.code in blocks
    val withHours = size != TileSize.Small && weather.hours.size >= 3 && WeatherBlock.Hourly.code in blocks
    // Only when it rains or is about to: a face that says "no rain" every time would be a face nobody needs.
    val outlook = if (size != TileSize.Small && WeatherBlock.Rain.code in blocks) {
        OpenMeteo.rainOutlook(weather.condition, weather.hours)?.takeIf { it.raining || it.hours != null }
    } else {
        null
    }
    val withAir = size != TileSize.Small && WeatherBlock.Air.code in blocks && weather.air?.aqi != null
    // The faces after the first, in order: the rain, the next hours, the next days, the details, the air.
    return WeatherShape(
        outlook,
        listOfNotNull(
            if (outlook != null) 'r' else null, if (withHours) 'h' else null, if (withDays) 'd' else null,
            if (withDetails) 'x' else null, if (withAir) 'a' else null,
        ),
    )
}

/** How many faces the weather tile turns through at [size]: the one with the temperature and the others. */
@Composable
internal fun weatherFaceCount(weather: WeatherData, size: TileSize): Int = 1 + weatherShape(weather, size).others.size

/**
 * The weather tile: the temperature in large type with the weather under it, and on the other faces the rain, the next hours, the next days.
 * [sub] (inside an info tile, which does the turning) is the face to show; [place] is what is written in the corner instead of the name of the tile.
 */
@Composable
internal fun WeatherFace(item: AppItem, size: TileSize, width: Dp, height: Dp, weather: WeatherData?, seed: Int, sub: Int? = null, place: String? = null) {
    if (weather == null) {
        StaticFace(item, size, width, height)
        return
    }
    val shape = weatherShape(weather, size)
    val outlook = shape.outlook
    val others = shape.others
    val corner = place ?: item.label
    val pane: @Composable (Char) -> Unit = { kind ->
        Box(Modifier.fillMaxSize()) {
            if (kind == 'x') {
                WeatherDetailsFace(weather)
            } else if (kind == 'r' && outlook != null) {
                MetroText(
                    rainOutlookText(outlook), size = 20.sp, weight = FontWeight.Normal, maxLines = 4, lineHeight = 24.sp,
                    modifier = Modifier.padding(start = FACE_MARGIN, top = FACE_MARGIN, end = FACE_MARGIN, bottom = NAME_ROOM).testTag("weather:rain-face"),
                )
            } else if (kind == 'a') {
                val aqi = weather.air?.aqi ?: 0
                Column(Modifier.padding(start = FACE_MARGIN, top = FACE_MARGIN, end = FACE_MARGIN)) {
                    MetroText(stringResource(R.string.weather_air_title), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.tileContent.copy(alpha = 0.85f))
                    MetroText("$aqi", size = 34.sp, modifier = Modifier.testTag("weather:air-face"))
                    MetroText(stringArrayResource(R.array.aqi_levels)[OpenMeteo.aqiLevel(aqi)], size = 16.sp, weight = FontWeight.Normal, maxLines = 1)
                }
            } else if (kind == 'h') {
                val clock = remember { DateTimeFormatter.ofPattern("H") }
                // Every second hour from the next one.
                val hours = weather.hours.drop(1).filterIndexed { i, _ -> i % 2 == 1 }
                ForecastFace(hours.map { Ahead(it.time.format(clock) + "h", "${it.temperature}°", it.condition.label) }, size, width, height, "weather:hour")
            } else if (kind == 'n') {
                val digits = with(LocalDensity.current) { (height * if (size == TileSize.Small) 0.46f else 0.32f).toSp() }
                val room = if (size == TileSize.Small) 0.dp else NAME_ROOM
                Column(Modifier.align(Alignment.TopStart).padding(start = FACE_MARGIN, top = 2.dp, end = FACE_MARGIN, bottom = room)) {
                    MetroText("${weather.temperature}°", size = digits)
                    if (size != TileSize.Small) {
                        MetroText(
                            stringResource(weather.condition.label),
                            size = 16.sp, weight = FontWeight.Normal, maxLines = 1, modifier = Modifier.padding(start = 2.dp),
                        )
                        weather.days.firstOrNull()?.let {
                            MetroText(
                                stringResource(R.string.weather_high_low, it.high, it.low),
                                size = 14.sp, weight = FontWeight.Normal, maxLines = 1, color = LocalMetroColors.current.tileContent.copy(alpha = 0.85f),
                                modifier = Modifier.padding(start = 2.dp).testTag("weather:highlow"),
                            )
                        }
                    }
                }
            } else {
                val days = weather.days.drop(1).map {
                    Ahead(it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()), "${it.high}° ${it.low}°", it.condition.label)
                }
                ForecastFace(days, size, width, height, "weather:dayface")
            }
            if (size != TileSize.Small) TileLabel(corner, Modifier.align(Alignment.BottomStart))
        }
    }
    if (sub != null) pane(if (sub % (1 + others.size) == 0) 'n' else others[(sub % (1 + others.size)) - 1])
    else FlipContainer(1 + others.size, seed) { face -> pane(if (face == 0) 'n' else others[(face - 1) % others.size]) }
}
