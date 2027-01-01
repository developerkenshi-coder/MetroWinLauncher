package com.metrowin.launcher

import com.metrowin.launcher.data.WifiShell
import com.metrowin.launcher.systemsettings.Band
import com.metrowin.launcher.systemsettings.Scene
import com.metrowin.launcher.systemsettings.SettingsExtras
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsExtrasTest {
    private fun args(a: Array<String>) = a.toList()

    @Test
    fun textSizeAndAnimationsAreWrittenAsPlainNumbers() {
        assertEquals(listOf("settings", "put", "system", "font_scale", "0.85"), args(SettingsExtras.fontScaleCmd(0.85f)))
        assertEquals(listOf("settings", "put", "system", "font_scale", "1"), args(SettingsExtras.fontScaleCmd(1f)))
        assertEquals(listOf("settings", "put", "secure", "font_weight_adjustment", "300"), args(SettingsExtras.boldCmd(true)))
        val off = SettingsExtras.animationCmds(0f)
        assertEquals(3, off.size)
        assertTrue(off.all { it.last() == "0" && it[2] == "global" })
        assertEquals(0.5f, SettingsExtras.commonScale(listOf(0.5f, 0.5f, 0.5f))!!, 0f)
        assertNull(SettingsExtras.commonScale(listOf(1f, 0f, 1f)))
    }

    @Test
    fun privateDnsHostNeedsRealLabels() {
        assertTrue(SettingsExtras.dnsHostOk("dns.example.com"))
        assertTrue(SettingsExtras.dnsHostOk("one-1.dns.net"))
        assertFalse(SettingsExtras.dnsHostOk("localhost"))
        assertFalse(SettingsExtras.dnsHostOk("-bad.example.com"))
        assertFalse(SettingsExtras.dnsHostOk("bad..example.com"))
        assertFalse(SettingsExtras.dnsHostOk("dns.example.com; reboot"))
        assertFalse(SettingsExtras.dnsHostOk("dns example.com"))
    }

    @Test
    fun privateDnsWritesTheNameBeforeTheMode() {
        val cmds = SettingsExtras.dnsCmds("hostname", "dns.example.com")
        assertEquals("private_dns_specifier", cmds[0][3])
        assertEquals(listOf("settings", "put", "global", "private_dns_mode", "hostname"), args(cmds[1]))
        assertEquals(1, SettingsExtras.dnsCmds("off").size)
    }

    @Test
    fun phoneNameIsShortAndPlain() {
        assertTrue(SettingsExtras.nameOk("Pixel di Paolo"))
        assertFalse(SettingsExtras.nameOk("   "))
        assertFalse(SettingsExtras.nameOk("a".repeat(33)))
        assertFalse(SettingsExtras.nameOk("a\nb"))
        assertEquals("device_name", SettingsExtras.nameCmds(" Casa ")[0][3])
        assertEquals("Casa", SettingsExtras.nameCmds(" Casa ")[0][4])
    }

    @Test
    fun refreshRatesOnlyWhenThereIsAChoice() {
        assertTrue(SettingsExtras.rates(listOf(60f, 60.001f)).isEmpty())
        assertEquals(listOf(60, 90, 120), SettingsExtras.rates(listOf(120f, 59.99f, 90f, 60f)))
        val cmds = SettingsExtras.refreshCmds(120)
        assertEquals("120.0", cmds[0].last())
        assertEquals("60.0", cmds[1].last())
        assertEquals("48.0", SettingsExtras.refreshCmds(48)[1].last())
        assertEquals(120, SettingsExtras.currentRate(0f, listOf(60, 90, 120)))
        assertEquals(90, SettingsExtras.currentRate(90f, listOf(60, 90, 120)))
        assertEquals(120, SettingsExtras.currentRate(Float.POSITIVE_INFINITY, listOf(60, 90, 120)))
    }

    @Test
    fun wifiListIsCutToTheBandAndSavedCanComeFirst() {
        val nets = listOf(
            WifiShell.Net("Strong24", -40, 2437, true, false), WifiShell.Net("Mid5", -60, 5180, true, false), WifiShell.Net("OpenCafe", -70, 2412, false, false),
        )
        assertEquals(listOf("Strong24", "Mid5", "OpenCafe"), SettingsExtras.arrange(nets, emptySet(), Band.All, false).map { it.ssid })
        assertEquals(listOf("Strong24", "OpenCafe"), SettingsExtras.arrange(nets, emptySet(), Band.G24, false).map { it.ssid })
        assertEquals(listOf("Mid5"), SettingsExtras.arrange(nets, emptySet(), Band.G5, false).map { it.ssid })
        assertEquals(listOf("OpenCafe", "Strong24", "Mid5"), SettingsExtras.arrange(nets, setOf("OpenCafe"), Band.All, true).map { it.ssid })
    }

    @Test
    fun uptimeAndReport() {
        assertEquals(Triple(1, 2, 3), SettingsExtras.uptime((1440 + 120 + 3) * 60_000L))
        assertEquals("Android: 15\nBuild: AP1", SettingsExtras.report(listOf("Android" to "15", "Build" to "AP1")))
    }

    @Test
    fun scenesTurnIntoCommandsOnlyForWhatTheyHold() {
        val cinema = Scene("Cinema", 25, false, true, null, 3, null)
        val cmds = SettingsExtras.sceneCmds(cinema).map { it.joinToString(" ") }
        assertEquals(
            listOf(
                "settings put system screen_brightness_mode 0", "settings put system screen_brightness 25", "settings put system accelerometer_rotation 0",
                "cmd notification set_dnd priority", "cmd media_session volume --stream 2 --set 3",
            ),
            cmds,
        )
        assertTrue(SettingsExtras.sceneCmds(Scene("Empty", null, null, null, null, null, null)).isEmpty())
        assertEquals("settings put system screen_brightness 255", SettingsExtras.sceneCmds(Scene("x", 999, null, null, null, null, null))[1].joinToString(" "))
    }

    @Test
    fun scenesSurviveTheirOwnText() {
        val scenes = listOf(Scene("Notte\tbuia", 10, null, true, false, null, 4), Scene("Lavoro", 150, true, false, true, 5, 6))
        val back = SettingsExtras.decode(SettingsExtras.encode(scenes))
        assertEquals(listOf("Notte buia", "Lavoro"), back.map { it.name })
        assertEquals(10, back[0].brightness)
        assertNull(back[0].rotate)
        assertEquals(true, back[0].dnd)
        assertEquals(false, back[0].wifi)
        assertEquals(4, back[0].music)
        assertEquals(true, back[1].rotate)
        assertTrue(SettingsExtras.decode("").isEmpty())
        assertTrue(SettingsExtras.decode("garbage").isEmpty())
    }
}
