package com.metrowin.launcher.screens

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.metrowin.launcher.data.DayForecast
import com.metrowin.launcher.data.OpenMeteo
import com.metrowin.launcher.data.PlaceMatch
import com.metrowin.launcher.data.SavedCity
import com.metrowin.launcher.data.WeatherCondition
import com.metrowin.launcher.data.WeatherData
import com.metrowin.launcher.ui.weather.WeatherScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime

/** The Forecast pivot: its sections, and what the places section asks for (search, main city, follow, unit). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
class WeatherPivotTest : ScreenshotBase() {
    private val forecast = WeatherData(
        temperature = 21, condition = WeatherCondition.Clear, isDay = true, fahrenheit = false, fetchedAt = System.currentTimeMillis(),
        days = listOf(
            DayForecast(LocalDate.of(2026, 10, 25), WeatherCondition.Clear, 22, 11),
            DayForecast(LocalDate.of(2026, 10, 26), WeatherCondition.Rain, 17, 9),
        ),
    )
    private val turin = PlaceMatch("Torino", "Piemonte", "Italia", 45.07, 7.68)
    private val lima = SavedCity("Lima, Peru", -12.0, -77.0)

    private fun typeAndSearch(text: String) {
        compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("weather:query"))).performTextInput(text)
        compose.onNodeWithTag("weather:search").performClick()
        advance(300)
    }

    @Test
    fun withAForecastThePivotHasNowTheDaysAndThePlaces() {
        show { WeatherScreen(forecast, "Torino", onRefresh = {}, onChooseCity = {}) }
        advance(500)
        capture("weather_pivot_today")
        compose.onAllNodesWithText("today").assertCountEquals(1)
        compose.onAllNodesWithText("days").assertCountEquals(1)
        compose.onAllNodesWithText("places").assertCountEquals(1)
        // No hours in this forecast, no air: those sections are not there.
        compose.onAllNodesWithText("hours").assertCountEquals(0)
        compose.onAllNodesWithText("air").assertCountEquals(0)
    }

    @Test
    fun aSearchListsTheCitiesAndTouchingOneMakesItTheMainCity() {
        var chosen: PlaceMatch? = null
        val asked = mutableListOf<String>()
        show { WeatherScreen(forecast, "Roma", onRefresh = {}, onChooseCity = {}, onSearch = { asked += it; listOf(turin) }, onChoosePlace = { chosen = it }) }
        advance(500)
        openTab("places")
        typeAndSearch("Tor")
        assertEquals(listOf("Tor"), asked)
        compose.onNodeWithTag("weather:result:0").performClick()
        assertEquals(turin, chosen)
    }

    @Test
    fun aResultCanBeFollowedInstead() {
        var followed: PlaceMatch? = null
        show { WeatherScreen(forecast, "Roma", onRefresh = {}, onChooseCity = {}, onSearch = { listOf(turin) }, onFollow = { followed = it }) }
        advance(500)
        openTab("places")
        typeAndSearch("Tor")
        compose.onNodeWithTag("weather:follow:0").performClick()
        assertEquals(turin, followed)
    }

    @Test
    fun aSearchWithNoAnswerSaysSo() {
        show { WeatherScreen(forecast, "Roma", onRefresh = {}, onChooseCity = {}, onSearch = { null }) }
        advance(500)
        openTab("places")
        typeAndSearch("Tor")
        compose.onNodeWithTag("weather:failed").assertExists()
    }

    @Test
    fun aFollowedCityCanBeMadeMainOrDropped() {
        var chosen: PlaceMatch? = null
        var dropped: SavedCity? = null
        show {
            WeatherScreen(
                forecast, "Roma", others = listOf(lima to forecast), onRefresh = {}, onChooseCity = {},
                onChoosePlace = { chosen = it }, onUnfollow = { dropped = it },
            )
        }
        advance(500)
        openTab("places")
        compose.onNodeWithTag("weather:main:0").performClick()
        assertEquals(lima.latitude, chosen?.latitude ?: 0.0, 0.0)
        compose.onNodeWithTag("weather:unfollow:0").performClick()
        assertEquals(lima, dropped)
    }

    @Test
    fun theUnitsCanBeSwitchedFromThePage() {
        val set = mutableListOf<Boolean>()
        show { WeatherScreen(forecast, "Roma", onRefresh = {}, onChooseCity = {}, onFahrenheit = { set += it }) }
        advance(500)
        openTab("places")
        compose.onNodeWithTag("weather:unit:f").performClick()
        assertEquals(listOf(true), set)
    }

    @Test
    fun withNoCityOnlyThePlacesAreThere() {
        show { WeatherScreen(null, "", onRefresh = {}, onChooseCity = {}) }
        advance(500)
        capture("weather_pivot_empty")
        compose.onAllNodesWithText("today").assertCountEquals(0)
        compose.onNodeWithTag("weather:query").assertExists()
    }

    @Test
    fun theUvIndexHasItsWords() {
        assertEquals(listOf(0, 0, 1, 1, 2, 2, 3, 3, 4), listOf(0, 2, 3, 5, 6, 7, 8, 10, 11).map(OpenMeteo::uvLevel))
    }

    @Test
    fun theSunIsOnItsWayOnlyBetweenSunriseAndSunset() {
        val rise = LocalTime.of(6, 0)
        val set = LocalTime.of(18, 0)
        assertEquals(0.5f, OpenMeteo.sunFraction(rise, set, LocalTime.of(12, 0))!!, 0.001f)
        assertEquals(0f, OpenMeteo.sunFraction(rise, set, rise)!!, 0.001f)
        assertNull(OpenMeteo.sunFraction(rise, set, LocalTime.of(5, 59)))
        assertNull(OpenMeteo.sunFraction(rise, set, LocalTime.of(18, 1)))
        assertNull(OpenMeteo.sunFraction(set, rise, LocalTime.of(12, 0)))
        assertTrue(OpenMeteo.sunFraction(rise, set, set)!! <= 1f)
    }
}
