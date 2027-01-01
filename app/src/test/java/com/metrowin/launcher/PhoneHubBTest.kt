package com.metrowin.launcher

import android.provider.CallLog
import android.telecom.Call
import com.metrowin.launcher.calls.AfterCall
import com.metrowin.launcher.calls.CallLine
import com.metrowin.launcher.calls.CallLines
import com.metrowin.launcher.data.DialEntry
import com.metrowin.launcher.data.RecentCall
import com.metrowin.launcher.data.SmartDial
import com.metrowin.launcher.dialer.CallCleanup
import com.metrowin.launcher.dialer.CallHistory
import com.metrowin.launcher.dialer.CallScreen
import com.metrowin.launcher.dialer.DeclineTimes
import com.metrowin.launcher.dialer.FlipDetector
import com.metrowin.launcher.dialer.HiddenNumber
import com.metrowin.launcher.dialer.HistoryFilter
import com.metrowin.launcher.dialer.MinuteBuzz
import com.metrowin.launcher.dialer.MinutesAlert
import com.metrowin.launcher.dialer.PhoneCountry
import com.metrowin.launcher.dialer.ScreenVerdict
import com.metrowin.launcher.dialer.keyDescription
import com.metrowin.launcher.dialer.spokenNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** The pure parts of the Phone hub: screening, prefixes, hidden number, buzz, flip, callback texts, minutes, cleanup, SIM filter, suggestions, speech. */
class PhoneHubBTest {
    private fun verdict(number: String?, known: Boolean = false, emergency: Boolean = false, silence: Boolean = true, hour: Int = 12, from: Int = 0, to: Int = 0, prefixes: List<String> = emptyList()) =
        CallScreen.verdict(number, known, emergency, silence, hour, from, to, prefixes)

    @Test fun strangersAndHiddenRingSilentlyButContactsAndEmergenciesDoNot() {
        assertEquals(ScreenVerdict.Silence, verdict("+39333111"))
        assertEquals(ScreenVerdict.Silence, verdict(null))
        assertEquals(ScreenVerdict.Allow, verdict("+39333111", known = true))
        assertEquals(ScreenVerdict.Allow, verdict("112", emergency = true))
        assertEquals(ScreenVerdict.Allow, verdict("+39333111", silence = false))
    }

    @Test fun theWindowMayCrossMidnight() {
        assertTrue(CallScreen.inWindow(23, 22, 7)); assertTrue(CallScreen.inWindow(3, 22, 7)); assertFalse(CallScreen.inWindow(12, 22, 7))
        assertTrue(CallScreen.inWindow(9, 7, 22)); assertFalse(CallScreen.inWindow(23, 7, 22)); assertTrue(CallScreen.inWindow(5, 0, 0))
        assertEquals(ScreenVerdict.Allow, verdict("+39333111", hour = 12, from = 22, to = 7))
    }

    @Test fun aPrefixRefusesButNeverAContact() {
        val prefixes = CallScreen.parsePrefixes("+39 02, 0800;  899 ,+39 02")
        assertEquals(listOf("+3902", "0800", "899"), prefixes)
        assertEquals(ScreenVerdict.Block, verdict("+39 02 555", silence = false, prefixes = prefixes))
        assertEquals(ScreenVerdict.Allow, verdict("+39 02 555", known = true, silence = false, prefixes = prefixes))
        assertEquals(ScreenVerdict.Allow, verdict("+3933", silence = false, prefixes = prefixes))
    }

    @Test fun theHiddenNumberCodeFollowsTheCountry() {
        assertEquals("#31#", HiddenNumber.codeFor("IT")); assertEquals("*67", HiddenNumber.codeFor("us")); assertNull(HiddenNumber.codeFor("jp")); assertNull(HiddenNumber.codeFor(null))
        assertEquals("#31#333", HiddenNumber.apply("#31#", "333")); assertEquals("*21", HiddenNumber.apply("#31#", "*21")); assertEquals("", HiddenNumber.apply("#31#", ""))
    }

    @Test fun theBuzzComesAtFiftySecondsOfEachMinute() {
        assertEquals(50_000L, MinuteBuzz.delay(1_000L, 1_000L))
        assertEquals(10_000L, MinuteBuzz.delay(0L, 40_000L))
        assertEquals(60_000L, MinuteBuzz.delay(0L, 50_000L))
        assertEquals(55_000L, MinuteBuzz.delay(0L, 55_000L))
    }

    @Test fun theFlipNeedsSeveralReadingsFaceDown() {
        val d = FlipDetector()
        assertFalse(d.feed(-9f)); assertFalse(d.feed(-9f)); assertFalse(d.feed(2f)); assertFalse(d.feed(-9f)); assertFalse(d.feed(-9f)); assertTrue(d.feed(-9f))
    }

    @Test fun theCallBackTimesAreRoundedUp() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 13, 10, 7, 30, 0, zone).toInstant().toEpochMilli()
        val shown = DeclineTimes.times(now, zone).map { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalTime().toString() }
        assertEquals(listOf("10:25", "10:40", "11:10"), shown)
    }

    private fun call(number: String, type: Int, date: Long, duration: Int = 0, name: String = number, account: String? = null) = RecentCall(name, number, type, date, 0, duration, account)

    @Test fun minutesOfThePeriodAndTheAlertOncePerPeriod() {
        val calls = listOf(call("1", CallLog.Calls.INCOMING_TYPE, 100, 600), call("2", CallLog.Calls.OUTGOING_TYPE, 50, 3000), call("3", CallLog.Calls.INCOMING_TYPE, 10, 6000))
        assertEquals(60L, MinutesAlert.minutes(calls, 40))
        assertTrue(MinutesAlert.due(60, 60, 0, 40)); assertFalse(MinutesAlert.due(60, 60, 40, 40)); assertFalse(MinutesAlert.due(59, 60, 0, 40)); assertFalse(MinutesAlert.due(999, 0, 0, 40))
    }

    @Test fun theCleanupCutoffIsDaysBack() = assertEquals(1_000_000_000L - 30 * 86_400_000L, CallCleanup.cutoff(1_000_000_000L, 30))

    @Test fun theSimFiltersUseThePlaceOfTheSim() {
        val a = call("1", CallLog.Calls.INCOMING_TYPE, 1, account = "a"); val b = call("2", CallLog.Calls.INCOMING_TYPE, 2, account = "b")
        val slot = { c: RecentCall -> if (c.accountId == "a") 1 else 2 }
        assertEquals(listOf(a), listOf(a, b).filter { HistoryFilter.Sim1.matches(it, slot) })
        assertEquals(listOf(b), listOf(a, b).filter { HistoryFilter.Sim2.matches(it, slot) })
        assertTrue(HistoryFilter.All.matches(a)); assertEquals(HistoryFilter.All, CallHistory.filterAt(99)); assertEquals(HistoryFilter.Sim2, CallHistory.filterAt(5))
    }

    @Test fun theHistoryOffersNumbersNobodySaved() {
        val contact = DialEntry("Anna", "+39 333 123", "lookup/1")
        val calls = listOf(
            call("+39 333 999", CallLog.Calls.OUTGOING_TYPE, 3), call("+39 333 123", CallLog.Calls.INCOMING_TYPE, 2), call("+39 333 999", CallLog.Calls.MISSED_TYPE, 1),
            call("+39 444", CallLog.Calls.INCOMING_TYPE, 1, name = "Luca"),
        )
        val shown = SmartDial.withHistory(listOf(contact), calls, "333", 5)
        assertEquals(listOf("Anna", "+39333999"), shown.map { it.name })
        assertEquals(listOf(contact), SmartDial.withHistory(listOf(contact), calls, "9", 1))
        assertEquals(emptyList<DialEntry>(), SmartDial.withHistory(emptyList(), calls, "7", 5))
    }

    @Test fun anUnknownNumberAnsweredGetsTheNoticeAfterTheCall() {
        fun line(name: String?, at: Long, child: Boolean = false) = CallLine(1, "+39333", name, Call.STATE_DISCONNECTED, at, false, false, false, if (child) 9 else null)
        assertTrue(AfterCall.wants(line(null, 5))); assertFalse(AfterCall.wants(line("Anna", 5))); assertFalse(AfterCall.wants(line(null, 0))); assertFalse(AfterCall.wants(line(null, 5, child = true)))
    }

    @Test fun theQualityMarksComeFromTheProperties() {
        assertTrue(CallLines.hd(Call.Details.PROPERTY_HIGH_DEF_AUDIO)); assertFalse(CallLines.hd(Call.Details.PROPERTY_WIFI))
        assertTrue(CallLines.wifi(Call.Details.PROPERTY_WIFI or Call.Details.PROPERTY_HIGH_DEF_AUDIO)); assertFalse(CallLines.wifi(0))
    }

    @Test fun theCountryOfTheSimWinsOverTheLanguage() {
        assertEquals("IT", PhoneCountry.pick("it", "fr", "US")); assertEquals("FR", PhoneCountry.pick("", "fr", "US")); assertEquals("GB", PhoneCountry.pick("", "", "GB")); assertEquals("US", PhoneCountry.pick("", "", ""))
    }

    @Test fun theKeypadIsReadByDigitsAndSignsByWord() {
        assertEquals("3 3 3 1 2", spokenNumber("333 12")); assertEquals("2, ABC", keyDescription('2', "ABC", null)); assertEquals("star", keyDescription('*', "", "star")); assertEquals("1", keyDescription('1', "", null))
    }
}
