package com.metrowin.launcher.ui.weather

import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import com.metrowin.launcher.ui.tablet.tabletWide
import com.metrowin.launcher.ui.components.PivotPager
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.PlaceMatch
import com.metrowin.launcher.data.SavedCity
import com.metrowin.launcher.data.WeatherBlock
import com.metrowin.launcher.data.WeatherData
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroType
import com.metrowin.launcher.ui.components.PivotHeader
import com.metrowin.launcher.ui.components.Spacing
import com.metrowin.launcher.ui.components.centeredContent
import com.metrowin.launcher.ui.components.cutoutSidesPadding
import com.metrowin.launcher.ui.components.topBarsPadding
import com.metrowin.launcher.ui.theme.pageBackground

/** The sections of the page, in the order of the pivot. */
private enum class WeatherTab(val title: Int) {
    Today(R.string.weather_tab_today),
    Hours(R.string.weather_tab_hours),
    Days(R.string.weather_tab_days),
    Air(R.string.weather_tab_air),
    Radar(R.string.wxr_tab),
    Places(R.string.weather_tab_places),
}

/**
 * The Forecast page, a pivot: now (the temperature, what it feels like, the sun, the details), the next hours, the next days, the
 * air, and the places (the main city, the units, the search, the cities that are followed). A section that the forecast or the
 * switches leave empty is not there; with no city yet only the places are.
 */
@Composable
fun WeatherScreen(
    weather: WeatherData?,
    place: String,
    /** The other cities that are followed, with their weather once it is read. */
    others: List<Pair<SavedCity, WeatherData?>> = emptyList(),
    /** What is shown besides the temperature and the days (codes of [WeatherBlock]). */
    blocks: Set<String> = WeatherBlock.DEFAULT,
    onRefresh: () -> Unit,
    /** Opens the settings where the parts of the forecast are switched on and off. */
    onChooseCity: () -> Unit,
    fahrenheit: Boolean = weather?.fahrenheit == true,
    onFahrenheit: (Boolean) -> Unit = {},
    onSearch: suspend (String) -> List<PlaceMatch>? = { emptyList() },
    onChoosePlace: (PlaceMatch) -> Unit = {},
    onFollow: (PlaceMatch) -> Unit = {},
    onUnfollow: (SavedCity) -> Unit = {},
    onUseLocation: () -> Unit = {},
    /** Where the radar looks (the place of the forecast); null: no radar section. */
    radarAt: Pair<Double, Double>? = null,
    modifier: Modifier = Modifier,
) {
    val radarBeside = tabletWide() && radarAt != null && weather != null
    val tabs = buildList {
        if (weather != null || place.isNotBlank()) add(WeatherTab.Today)
        if (weather != null && weather.hours.isNotEmpty() && (WeatherBlock.Hourly.code in blocks || WeatherBlock.Chart.code in blocks)) add(WeatherTab.Hours)
        if (weather != null && weather.days.isNotEmpty()) add(WeatherTab.Days)
        val air = weather?.air
        if (air != null && ((WeatherBlock.Air.code in blocks && air.aqi != null) || (WeatherBlock.Pollen.code in blocks && air.pollen.isNotEmpty()))) add(WeatherTab.Air)
        // On a wide tablet the radar is beside the forecast, not a section of its own.
        if (radarAt != null && weather != null && !radarBeside) add(WeatherTab.Radar)
        add(WeatherTab.Places)
    }
    val pager = rememberPagerState { tabs.size }
    val actions = PlacesActions(onSearch, onChoosePlace, onFollow, onUnfollow, onUseLocation, onFahrenheit, onChooseCity)
    Column(
        modifier
            .fillMaxSize()
            .pageBackground()
            // Swallow touches so nothing underneath reacts while this page is up.
            .pointerInput(Unit) { detectTapGestures { } }
            .topBarsPadding()
            .navigationBarsPadding()
            .cutoutSidesPadding()
            .then(if (radarBeside) Modifier else Modifier.centeredContent()),
    ) {
        MetroText(
            stringResource(R.string.weather_page_header), size = MetroType.Note, weight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = Spacing.Page, top = 28.dp),
        )
        PivotHeader(tabs.map { stringResource(it.title) }, pager, Modifier.padding(start = Spacing.Page, top = 2.dp, bottom = Spacing.Small), size = 34.sp)
        Row(Modifier.weight(1f).fillMaxWidth()) {
            PivotPager(pager, Modifier.weight(1f).fillMaxHeight(), key = { tabs[it].name }) { index ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.Page).padding(bottom = Spacing.Page)) {
                    when (tabs[index]) {
                        WeatherTab.Today -> TodayPage(weather, place, blocks, onRefresh)
                        WeatherTab.Hours -> weather?.let { HoursPage(it, blocks) }
                        WeatherTab.Days -> weather?.let { DaysPage(it, blocks) }
                        WeatherTab.Air -> weather?.air?.let { AirBlock(it, WeatherBlock.Air.code in blocks, WeatherBlock.Pollen.code in blocks) }
                        WeatherTab.Radar -> radarAt?.let { RadarPage(it.first, it.second) }
                        WeatherTab.Places -> PlacesPage(place, others, fahrenheit, actions)
                    }
                }
            }
            if (radarBeside) radarAt?.let { Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(end = Spacing.Page).testTag("weather:radar:beside")) { RadarPage(it.first, it.second) } }
        }
    }
}
