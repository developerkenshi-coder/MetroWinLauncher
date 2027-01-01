package com.metrowin.launcher

import com.metrowin.launcher.scan.ScanLogic
import com.metrowin.launcher.scan.ScanResult
import com.metrowin.launcher.scan.WifiCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanLogicTest {
    @Test
    fun wifiTextFollowsTheFormat() {
        assertEquals("WIFI:T:WPA;S:casa;P:segreto123;;", WifiCode.format("casa", "segreto123", WifiCode.WPA))
        assertEquals("WIFI:T:SAE;S:casa;P:segreto123;;", WifiCode.format("casa", "segreto123", WifiCode.WPA3))
        assertEquals("WIFI:T:nopass;S:caffe;;", WifiCode.format("caffe", "ignorata", WifiCode.OPEN))
    }

    @Test
    fun specialCharactersAreEscaped() {
        assertEquals("""WIFI:T:WPA;S:a\;b\,c\:d\\e\"f;P:p\;w;;""", WifiCode.format("a;b,c:d\\e\"f", "p;w", WifiCode.WPA))
    }

    @Test
    fun whatIsWrittenIsReadBack() {
        for (ssid in listOf("casa", "a;b,c:d\\e\"f", "Rete: 5G;")) for (pw in listOf("x", "p;w:\\\"", "")) {
            val back = WifiCode.parse(WifiCode.format(ssid, pw, WifiCode.WPA))!!
            assertEquals(ssid, back.ssid)
            assertEquals(pw, back.password)
            assertEquals(WifiCode.WPA, back.security)
        }
    }

    @Test
    fun aCodeFromAnotherPhoneIsRead() {
        val w = WifiCode.parse("WIFI:S:Ospiti;T:WPA;P:pass word;H:true;;")!!
        assertEquals(ScanResult.Wifi("Ospiti", "WPA", "pass word", true), w)
        assertEquals(WifiCode.OPEN, WifiCode.parse("wifi:S:x;;")!!.security)
        assertNull(WifiCode.parse("WIFI:T:WPA;P:nome;;"))
        assertNull(WifiCode.parse("https://example.com"))
    }

    @Test
    fun theResultIsTold() {
        assertEquals(ScanResult.Url("https://example.com/a?b=1"), ScanLogic.classify("  https://example.com/a?b=1\n"))
        assertTrue(ScanLogic.classify("WIFI:T:WPA;S:x;P:y;;") is ScanResult.Wifi)
        assertEquals(ScanResult.Text("ciao mondo"), ScanLogic.classify("ciao mondo"))
        assertTrue(ScanLogic.classify("http://a b") is ScanResult.Text)
        assertTrue(ScanLogic.classify("intent://x") is ScanResult.Text)
        assertTrue(ScanLogic.classify("8012345678905") is ScanResult.Text)
    }
}
