package com.metrowin.launcher.ui.weather

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.data.PlaceMatch
import com.metrowin.launcher.data.SavedCities
import com.metrowin.launcher.data.SavedCity
import com.metrowin.launcher.data.WeatherData
import com.metrowin.launcher.ui.anim.featherIn
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroType
import com.metrowin.launcher.ui.components.Spacing
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.launch

/** What the page of the places does: the searches and the changes it asks for. */
internal class PlacesActions(
    val onSearch: suspend (String) -> List<PlaceMatch>?,
    val onChoosePlace: (PlaceMatch) -> Unit,
    val onFollow: (PlaceMatch) -> Unit,
    val onUnfollow: (SavedCity) -> Unit,
    val onUseLocation: () -> Unit,
    val onFahrenheit: (Boolean) -> Unit,
    val onOpenSettings: () -> Unit,
)

/**
 * The page of the places: the main city, the units, the search of a city and the cities that are followed. A city
 * that is touched becomes the main one (the page and the tile show it).
 */
@Composable
internal fun PlacesPage(
    place: String,
    others: List<Pair<SavedCity, WeatherData?>>,
    fahrenheit: Boolean,
    actions: PlacesActions,
) {
    val colors = LocalMetroColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    // null: no search made yet. Empty: the search found nothing.
    var results by remember { mutableStateOf<List<PlaceMatch>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }

    fun search() {
        if (query.isBlank() || searching) return
        searching = true
        scope.launch {
            val found = actions.onSearch(query)
            failed = found == null
            results = found
            searching = false
        }
    }

    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) actions.onUseLocation()
    }

    if (place.isBlank()) {
        MetroText(
            stringResource(R.string.weather_not_set), size = 17.sp, weight = FontWeight.Normal, color = colors.subtle,
            maxLines = Int.MAX_VALUE, lineHeight = 24.sp, modifier = Modifier.padding(top = Spacing.Medium),
        )
    } else {
        Heading(stringResource(R.string.weather_main_city))
        MetroText(place, size = MetroType.Heading, maxLines = 2, modifier = Modifier.padding(top = Spacing.Small))
    }

    Heading(stringResource(R.string.weather_units))
    Row(Modifier.padding(top = Spacing.Small), horizontalArrangement = Arrangement.spacedBy(Spacing.Page)) {
        listOf(false to R.string.weather_unit_metric, true to R.string.weather_unit_imperial).forEach { (imperial, label) ->
            MetroText(
                stringResource(label), size = MetroType.Heading, weight = FontWeight.Normal,
                color = if (imperial == fahrenheit) LocalAccent.current else colors.subtle,
                modifier = Modifier.testTag("weather:unit:${if (imperial) "f" else "c"}").metroPress(onClick = { actions.onFahrenheit(imperial) }).padding(vertical = Spacing.Small),
            )
        }
    }

    MetroTextField(
        value = query, onValueChange = { query = it }, placeholder = stringResource(R.string.weather_search_hint),
        modifier = Modifier.padding(top = Spacing.Large).testTag("weather:query"), onSearch = ::search,
    )
    // Two buttons as tall as the taller one, also when a label takes two lines.
    Row(Modifier.padding(top = Spacing.Large).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
        MetroButton(stringResource(R.string.weather_search), Modifier.weight(1f).fillMaxHeight().testTag("weather:search"), onClick = ::search)
        MetroButton(
            stringResource(R.string.weather_use_location), Modifier.weight(1f).fillMaxHeight().testTag("weather:location"),
            onClick = {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (granted) actions.onUseLocation() else locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            },
        )
    }
    when {
        searching -> MetroText(stringResource(R.string.weather_searching), size = MetroType.Body, weight = FontWeight.Normal, color = colors.subtle, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(top = Spacing.Large))
        failed -> MetroText(stringResource(R.string.weather_search_failed), size = MetroType.Body, weight = FontWeight.Normal, color = colors.subtle, maxLines = 3, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(top = Spacing.Large).testTag("weather:failed"))
        results?.isEmpty() == true -> MetroText(stringResource(R.string.weather_no_results), size = MetroType.Body, weight = FontWeight.Normal, color = colors.subtle, maxLines = 3, modifier = Modifier.padding(top = Spacing.Large).testTag("weather:none"))
    }
    results?.forEachIndexed { index, found ->
        Column(Modifier.fillMaxWidth().padding(top = Spacing.Large).featherIn(index, found)) {
            Column(
                Modifier.fillMaxWidth().testTag("weather:result:$index").metroPress(onClick = { actions.onChoosePlace(found); results = null; query = "" }),
            ) {
                MetroText(found.name, size = 22.sp, maxLines = 1)
                val detail = listOf(found.region, found.country).filter { it.isNotBlank() }.joinToString(", ")
                if (detail.isNotEmpty()) MetroText(detail, size = MetroType.Note, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
            }
            if (others.size < SavedCities.MAX) {
                MetroText(
                    stringResource(R.string.weather_follow), size = 15.sp, weight = FontWeight.Normal, color = LocalAccent.current,
                    modifier = Modifier.testTag("weather:follow:$index").metroPress(onClick = { actions.onFollow(found); results = null; query = "" }).padding(vertical = Spacing.Medium),
                )
            }
        }
    }

    if (others.isNotEmpty()) {
        Heading(stringResource(R.string.weather_followed))
        MetroText(stringResource(R.string.weather_make_main_hint), size = MetroType.Note, weight = FontWeight.Normal, color = colors.subtle, maxLines = 2, modifier = Modifier.padding(top = Spacing.Small))
        Column(Modifier.padding(top = Spacing.Large), verticalArrangement = Arrangement.spacedBy(Spacing.Large)) {
            others.forEachIndexed { index, (city, forecast) ->
                Row(Modifier.fillMaxWidth().featherIn(index, others.size).testTag("weather:other:$index"), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).testTag("weather:main:$index").metroPress(onClick = { actions.onChoosePlace(PlaceMatch(city.name, "", "", city.latitude, city.longitude)) }),
                    ) {
                        MetroText(city.name.substringBefore(','), size = 22.sp, maxLines = 1)
                        MetroText(
                            forecast?.let { stringResource(it.condition.label) } ?: stringResource(R.string.weather_loading),
                            size = MetroType.Body, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1,
                        )
                    }
                    if (forecast != null) MetroText("${forecast.temperature}°", size = MetroType.Title)
                    MetroText(
                        stringResource(R.string.weather_unfollow), size = 15.sp, weight = FontWeight.Normal, color = colors.subtle,
                        modifier = Modifier.testTag("weather:unfollow:$index").metroPress(onClick = { actions.onUnfollow(city) }).padding(Spacing.Large),
                    )
                }
            }
        }
    }

    AlertsSettings()

    MetroText(
        stringResource(R.string.weather_settings_link), size = MetroType.Lead, weight = FontWeight.Normal, color = LocalAccent.current,
        modifier = Modifier.padding(top = Spacing.Page, bottom = Spacing.Large).testTag("weather:settings").metroPress(onClick = actions.onOpenSettings).padding(vertical = Spacing.Medium),
    )
}

@Composable
private fun Heading(text: String) {
    MetroText(text, size = MetroType.Lead, color = LocalAccent.current, modifier = Modifier.padding(top = Spacing.Page).semantics { heading() })
}
