package com.metrowin.launcher.ui.weather

import android.text.format.DateUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.DayForecast
import com.metrowin.launcher.data.MoonPhase
import com.metrowin.launcher.data.OpenMeteo
import com.metrowin.launcher.data.WeatherBlock
import com.metrowin.launcher.data.WeatherData
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroType
import com.metrowin.launcher.ui.components.Spacing
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

private val Clock: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

/** A group of values under a heading: the label of each and its value, two to a line. */
private class Group(val title: String, val cells: List<Pair<String, String>>)

/** The values of the day, in the groups the page shows them in, each one only when its switch is on and the forecast has it. */
@Composable
private fun groups(weather: WeatherData, blocks: Set<String>): List<Group> {
    val d = weather.details
    val speed = stringResource(if (weather.fahrenheit) R.string.unit_mph else R.string.unit_kmh)
    val compass = stringArrayResource(R.array.wind_compass)
    val uvLevels = stringArrayResource(R.array.uv_levels)
    fun on(block: WeatherBlock) = block.code in blocks
    val basics = on(WeatherBlock.Details)
    val rain = buildList {
        if (basics) d.rainChance?.let { add(stringResource(R.string.weather_rain_chance) to "$it%") }
        if (on(WeatherBlock.RainAmount)) d.rainMm?.let { add(stringResource(R.string.weather_rain_amount) to "${decimal(it)} mm") }
    }
    val wind = buildList {
        if (basics) d.wind?.let { add(stringResource(R.string.weather_wind) to "$it $speed") }
        if (on(WeatherBlock.Wind)) {
            d.gusts?.let { add(stringResource(R.string.weather_gusts) to "$it $speed") }
            d.windDirection?.let { add(stringResource(R.string.weather_direction) to "${compass[OpenMeteo.compassIndex(it)]} · $it°") }
        }
    }
    val atmosphere = buildList {
        if (basics) d.humidity?.let { add(stringResource(R.string.weather_humidity) to "$it%") }
        if (on(WeatherBlock.Pressure)) d.pressure?.let { add(stringResource(R.string.weather_pressure) to "$it hPa") }
        if (on(WeatherBlock.Clouds)) d.cloudCover?.let { add(stringResource(R.string.weather_clouds) to "$it%") }
        if (on(WeatherBlock.Visibility)) {
            d.visibilityKm?.let { km ->
                add(stringResource(R.string.weather_visibility) to if (weather.fahrenheit) "${decimal(km * 0.621371)} mi" else "${decimal(km)} km")
            }
        }
        if (on(WeatherBlock.Dew)) d.dewPoint?.let { add(stringResource(R.string.weather_dew) to "$it°") }
    }
    val sun = buildList {
        if (basics) {
            d.sunrise?.let { add(stringResource(R.string.weather_sunrise) to it.format(Clock)) }
            d.sunset?.let { add(stringResource(R.string.weather_sunset) to it.format(Clock)) }
            d.uvIndex?.let { add(stringResource(R.string.weather_uv) to "$it · ${uvLevels[OpenMeteo.uvLevel(it)]}") }
        }
        if (on(WeatherBlock.DayLength)) {
            d.dayLength?.let { add(stringResource(R.string.weather_day_length) to stringResource(R.string.weather_hours_minutes, it.toHours(), it.toMinutes() % 60)) }
        }
        if (on(WeatherBlock.Sunshine)) d.sunshineHours?.let { add(stringResource(R.string.weather_sunshine) to "${decimal(it)} h") }
        if (on(WeatherBlock.Moon)) {
            val today = LocalDate.now()
            add(stringResource(R.string.weather_moon) to "${stringResource(MoonPhase.name(today).label)} · ${(MoonPhase.illumination(today) * 100).toInt()}%")
        }
    }
    return listOf(
        Group(stringResource(R.string.weather_group_rain), rain),
        Group(stringResource(R.string.weather_group_wind), wind),
        Group(stringResource(R.string.weather_group_atmosphere), atmosphere),
        Group(stringResource(R.string.weather_group_sun), sun),
    ).filter { it.cells.isNotEmpty() }
}

/** The page of now: the place, the temperature in large light type, what it is and what it feels like, the sun on its way, then the details. */
@Composable
internal fun TodayPage(weather: WeatherData?, place: String, blocks: Set<String>, onRefresh: () -> Unit) {
    val colors = LocalMetroColors.current
    MetroText(
        place.ifBlank { stringResource(R.string.weather_title) }, size = MetroType.Title, maxLines = 2, lineHeight = 40.sp,
        modifier = Modifier.padding(top = Spacing.Medium, bottom = Spacing.Large).testTag("weather:place"),
    )
    // A city is chosen but the forecast has not come yet.
    if (weather == null) {
        MetroProgressBar(Modifier.padding(bottom = Spacing.Large).testTag("weather:loading"))
        return
    }
    val details = weather.details
    val today = weather.days.firstOrNull()
    Row(verticalAlignment = Alignment.Bottom) {
        MetroText("${weather.temperature}°", size = 96.sp, modifier = Modifier.testTag("weather:temperature"))
        MetroText(
            stringResource(weather.condition.label), size = MetroType.Heading, weight = FontWeight.Normal, maxLines = 2,
            modifier = Modifier.padding(start = Spacing.Page, bottom = 18.dp),
        )
    }
    val line = listOfNotNull(
        details.feelsLike?.takeIf { WeatherBlock.Details.code in blocks }?.let { stringResource(R.string.weather_feels_like, it) },
        today?.let { stringResource(R.string.weather_high_low, it.high, it.low) },
    ).joinToString(" · ")
    if (line.isNotEmpty()) MetroText(line, size = MetroType.Lead, weight = FontWeight.Normal, color = colors.subtle, maxLines = 2)
    AlertsCard(weather)
    if (WeatherBlock.Rain.code in blocks) {
        OpenMeteo.rainOutlook(weather.condition, weather.hours)?.let { outlook ->
            MetroText(
                rainOutlookText(outlook), size = MetroType.Lead, weight = FontWeight.Normal, maxLines = 2,
                modifier = Modifier.padding(top = Spacing.Small).testTag("weather:rain"),
            )
        }
    }
    if (WeatherBlock.Details.code in blocks && details.sunrise != null && details.sunset != null) SunPath(details.sunrise, details.sunset)
    val shown = groups(weather, blocks)
    if (shown.isNotEmpty()) {
        Column(Modifier.padding(top = Spacing.Page).testTag("weather:details"), verticalArrangement = Arrangement.spacedBy(Spacing.Page)) {
            shown.forEach { group ->
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.Large)) {
                    MetroText(group.title, size = MetroType.Lead, color = LocalAccent.current)
                    group.cells.chunked(2).forEach { pair ->
                        Row(Modifier.fillMaxWidth()) {
                            pair.forEach { (label, value) ->
                                Column(Modifier.weight(1f).testTag("weather:detail")) {
                                    MetroText(label, size = MetroType.Note, weight = FontWeight.Normal, color = colors.subtle)
                                    // No line limit: the phase of the moon ("waning gibbous · 73%") is long in some languages, and with big text it needs three lines or more.
                                    MetroText(value, size = 22.sp, maxLines = Int.MAX_VALUE)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
    MetroText(
        stringResource(
            R.string.weather_updated,
            DateUtils.getRelativeTimeSpanString(weather.fetchedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString(),
        ),
        size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.padding(top = Spacing.Page, bottom = Spacing.Large),
    )
    MetroButton(stringResource(R.string.weather_refresh), Modifier.fillMaxWidth().testTag("weather:refresh"), onClick = onRefresh)
}

/** The arc of the sun from sunrise to sunset, with a dot where it is now (nothing on the arc at night) and the two times under its ends. */
@Composable
private fun SunPath(sunrise: LocalTime, sunset: LocalTime) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val fraction = remember(sunrise, sunset) { OpenMeteo.sunFraction(sunrise, sunset, LocalTime.now()) }
    Column(Modifier.fillMaxWidth().padding(top = Spacing.Page).testTag("weather:sun")) {
        Canvas(Modifier.fillMaxWidth().height(64.dp)) {
            val stroke = 2.dp.toPx()
            val inset = 6.dp.toPx()
            val base = size.height - inset
            val rise = base - 2 * inset
            fun at(f: Float) = Offset(inset + f * (size.width - 2 * inset), base - sin(f * PI.toFloat()) * rise)
            drawLine(colors.subtle.copy(alpha = 0.4f), Offset(0f, base), Offset(size.width, base), stroke)
            val steps = 48
            val arc = Path().apply { (0..steps).forEach { i -> at(i / steps.toFloat()).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
            drawPath(arc, colors.subtle.copy(alpha = 0.5f), style = Stroke(stroke))
            if (fraction != null) {
                val done = Path().apply {
                    val upTo = (fraction * steps).toInt().coerceAtLeast(1)
                    (0..upTo).forEach { i -> at(i / steps.toFloat()).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
                    at(fraction).let { lineTo(it.x, it.y) }
                }
                drawPath(done, accent, style = Stroke(stroke * 1.5f, cap = StrokeCap.Round))
                drawCircle(accent, 6.dp.toPx(), at(fraction))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            MetroText(sunrise.format(Clock), size = MetroType.Note, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.weight(1f))
            MetroText(sunset.format(Clock), size = MetroType.Note, weight = FontWeight.Normal, color = colors.subtle)
        }
    }
}

/** The page of the hours: the line of the temperature, then one row for each hour with the sky, the chance of rain and the wind. */
@Composable
internal fun HoursPage(weather: WeatherData, blocks: Set<String>) {
    val colors = LocalMetroColors.current
    val speed = stringResource(if (weather.fahrenheit) R.string.unit_mph else R.string.unit_kmh)
    if (WeatherBlock.Chart.code in blocks) TemperatureChart(weather.hours, Modifier.padding(vertical = Spacing.Large))
    if (WeatherBlock.Hourly.code !in blocks) return
    Column(Modifier.fillMaxWidth().padding(top = Spacing.Medium).testTag("weather:hourly"), verticalArrangement = Arrangement.spacedBy(Spacing.Large)) {
        weather.hours.forEachIndexed { index, hour ->
            Row(Modifier.fillMaxWidth().featherIn(index, weather), verticalAlignment = Alignment.CenterVertically) {
                MetroText(
                    if (index == 0) stringResource(R.string.weather_now) else hour.time.format(Clock), size = MetroType.Lead, weight = FontWeight.Normal,
                    color = if (index == 0) LocalAccent.current else colors.subtle, maxLines = 1, modifier = Modifier.width(76.dp),
                )
                MetroText("${hour.temperature}°", size = 28.sp, maxLines = 1, modifier = Modifier.width(64.dp))
                Column(Modifier.weight(1f)) {
                    MetroText(stringResource(hour.condition.label), size = MetroType.Body, weight = FontWeight.Normal, maxLines = 1)
                    val more = listOfNotNull(
                        hour.rainChance?.takeIf { it > 0 }?.let { stringResource(R.string.weather_rain_short, it) },
                        hour.rainMm?.takeIf { it >= 0.1 }?.let { "${decimal(it)} mm" },
                        hour.wind?.let { "$it $speed" },
                    ).joinToString(" · ")
                    if (more.isNotEmpty()) MetroText(more, size = MetroType.Note, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
                }
            }
        }
    }
}

/** The page of the days: for each one the sky, the chance of rain, and the low and the high with a bar that shows where the day sits among the others. */
@Composable
internal fun DaysPage(weather: WeatherData, blocks: Set<String>) {
    val colors = LocalMetroColors.current
    val speed = stringResource(if (weather.fahrenheit) R.string.unit_mph else R.string.unit_kmh)
    val withExtras = WeatherBlock.DailyExtras.code in blocks
    val coldest = weather.days.minOf { it.low }
    val warmest = weather.days.maxOf { it.high }
    Column(Modifier.fillMaxWidth().padding(top = Spacing.Medium), verticalArrangement = Arrangement.spacedBy(Spacing.Page)) {
        weather.days.forEachIndexed { index, day ->
            Row(Modifier.fillMaxWidth().featherIn(index, weather).testTag("weather:day:$index"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MetroText(day.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()), size = 22.sp, maxLines = 1)
                    MetroText(
                        dayDetails(day, withExtras, speed), size = MetroType.Note, weight = FontWeight.Normal, color = colors.subtle, maxLines = 3,
                    )
                }
                MetroText("${day.low}°", size = MetroType.Heading, color = colors.subtle, modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                RangeBar(day, coldest, warmest, Modifier.width(56.dp).padding(horizontal = Spacing.Medium))
                MetroText("${day.high}°", size = MetroType.Heading, modifier = Modifier.width(48.dp))
            }
        }
    }
}

/** The sky and the chance of rain of a day, and its rain and wind when [withExtras]. */
@Composable
private fun dayDetails(day: DayForecast, withExtras: Boolean, speed: String): String = listOfNotNull(
    stringResource(day.condition.label),
    day.rainChance?.takeIf { it > 0 }?.let { stringResource(R.string.weather_rain_short, it) },
    day.rainMm?.takeIf { withExtras && it >= 0.1 }?.let { "${decimal(it)} mm" },
    day.windMax?.takeIf { withExtras }?.let { "$it $speed" },
).joinToString(" · ")

/** A flat track with the accent over the part from the low to the high of the day, on the scale of all the days. */
@Composable
private fun RangeBar(day: DayForecast, coldest: Int, warmest: Int, modifier: Modifier) {
    val track = LocalMetroColors.current.subtle.copy(alpha = 0.3f)
    val accent = LocalAccent.current
    val span = (warmest - coldest).coerceAtLeast(1).toFloat()
    Box(modifier) {
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawRect(track)
            val from = (day.low - coldest) / span * size.width
            val to = (day.high - coldest) / span * size.width
            drawRect(accent, Offset(from, 0f), androidx.compose.ui.geometry.Size((to - from).coerceAtLeast(3.dp.toPx()), size.height))
        }
    }
}
