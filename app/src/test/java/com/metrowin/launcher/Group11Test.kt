package com.metrowin.launcher

import com.metrowin.launcher.data.DayForecast
import com.metrowin.launcher.data.HourForecast
import com.metrowin.launcher.data.WeatherAlert
import com.metrowin.launcher.data.WeatherAlertKind
import com.metrowin.launcher.data.WeatherAlerts
import com.metrowin.launcher.data.WeatherCondition
import com.metrowin.launcher.data.WeatherData
import com.metrowin.launcher.data.WeatherRadar
import com.metrowin.launcher.ui.lock.EmergencyCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** The local weather alerts, the radar tile arithmetic, and the emergency card text. */
class Group11Test {
    private fun weather(
        high: Int = 25, now: WeatherCondition = WeatherCondition.Clear, day: WeatherCondition = WeatherCondition.Clear,
        hours: List<WeatherCondition> = emptyList(), fahrenheit: Boolean = false,
    ) = WeatherData(
        temperature = 20, condition = now, isDay = true, fahrenheit = fahrenheit, fetchedAt = 0L,
        days = listOf(DayForecast(LocalDate.of(2026, 12, 14), day, high, 10), DayForecast(LocalDate.of(2026, 12, 15), WeatherCondition.Clear, 20, 8)),
        hours = hours.map { HourForecast(LocalTime.NOON, 20, it) },
    )

    @Test fun aQuietForecastRaisesNothing() = assertTrue(WeatherAlerts.of(weather()).isEmpty())

    @Test fun aThunderstormInTheHoursOrTheDayRaisesTheStormAlert() {
        assertEquals(listOf(WeatherAlert(WeatherAlertKind.Storm)), WeatherAlerts.of(weather(hours = listOf(WeatherCondition.Clear, WeatherCondition.Thunderstorm))))
        assertEquals(listOf(WeatherAlert(WeatherAlertKind.Storm)), WeatherAlerts.of(weather(day = WeatherCondition.Thunderstorm)))
    }

    @Test fun snowRaisesTheSnowAlert() = assertEquals(listOf(WeatherAlert(WeatherAlertKind.Snow)), WeatherAlerts.of(weather(now = WeatherCondition.Snow)))

    @Test fun heatStartsAt35CelsiusOr95Fahrenheit() {
        assertTrue(WeatherAlerts.of(weather(high = 34)).isEmpty())
        assertEquals(listOf(WeatherAlert(WeatherAlertKind.Heat, 35)), WeatherAlerts.of(weather(high = 35)))
        assertTrue(WeatherAlerts.of(weather(high = 94, fahrenheit = true)).isEmpty())
        assertEquals(listOf(WeatherAlert(WeatherAlertKind.Heat, 95)), WeatherAlerts.of(weather(high = 95, fahrenheit = true)))
    }

    @Test fun theSameAlertsOnTheSameDayHaveTheSameKey() {
        val a = WeatherAlerts.of(weather(high = 38, now = WeatherCondition.Thunderstorm))
        assertEquals(2, a.size)
        val day = LocalDate.of(2026, 12, 14)
        assertEquals(WeatherAlerts.key(a, day), WeatherAlerts.key(a, day))
        assertTrue(WeatherAlerts.key(a, day) != WeatherAlerts.key(a, day.plusDays(1)))
    }

    @Test fun theRadarIndexGivesTheLastFrameAndRefusesOtherHosts() {
        val json = """{"host":"https://tilecache.rainviewer.com","radar":{"past":[{"time":1,"path":"/v2/radar/aa11"},{"time":2,"path":"/v2/radar/bb22"}]}}"""
        val frame = WeatherRadar.parseFrame(json)!!
        assertEquals(2L, frame.time)
        assertEquals("https://tilecache.rainviewer.com/v2/radar/bb22/256/6/33/22/2/1_1.png", WeatherRadar.radarUrl(frame, 33, 22))
        assertNull(WeatherRadar.parseFrame(json.replace("tilecache.rainviewer.com", "evil.example.com")))
        assertNull(WeatherRadar.parseFrame(json.replace("/v2/radar/bb22", "/../x")))
        assertNull(WeatherRadar.parseFrame("""{"host":"https://tilecache.rainviewer.com","radar":{"past":[]}}"""))
        assertNull(WeatherRadar.parseFrame("not json"))
    }

    @Test fun tilesAreWorkedOutFromTheCoordinates() {
        val (x, y) = WeatherRadar.tilePosition(0.0, 0.0, 1)
        assertEquals(1.0, x, 1e-9)
        assertEquals(1.0, y, 1e-9)
        // London at zoom 6.
        val grid = WeatherRadar.grid(51.5, -0.12)
        assertEquals(9, grid.size)
        assertEquals(31 to 21, grid[4])
        assertEquals(30 to 20, grid[0])
        // The columns wrap around the antimeridian.
        assertEquals(0, WeatherRadar.grid(0.0, 179.9)[5].first)
    }

    @Test fun theEmergencyCardSurvivesItsEncoding() {
        val card = EmergencyCard("Anna Rossi", "0 neg", "penicillina", "Marco +39 333 123 4567")
        assertEquals(card, EmergencyCard.decode(card.encode()))
        assertTrue(EmergencyCard.decode(null).isEmpty)
        assertTrue(EmergencyCard.decode("broken").isEmpty)
    }

    @Test fun aNumberIsFoundInAContactLine() {
        assertEquals("+393331234567", EmergencyCard.numberOf("Marco +39 333 123 4567"))
        assertEquals("0112345678", EmergencyCard.numberOf("Mamma 011-2345678"))
        assertNull(EmergencyCard.numberOf("Dr. Bianchi"))
        val people = EmergencyCard(contacts = "Marco 333 1234567\n\n  Il medico  ").people()
        assertEquals(listOf("Marco 333 1234567" to "3331234567", "Il medico" to null), people)
    }
}
