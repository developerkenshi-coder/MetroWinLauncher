package com.metrowin.launcher

import com.metrowin.launcher.data.DeviceType
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.LayoutBackup
import com.metrowin.launcher.data.LayoutBackupCodec
import com.metrowin.launcher.data.OrientationMode
import com.metrowin.launcher.data.StartPanels
import com.metrowin.launcher.data.TabletMode
import com.metrowin.launcher.data.TabletOptions
import com.metrowin.launcher.data.Tutorial
import com.metrowin.launcher.data.forDevice
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.model.TileSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TabletBaseTest {
    private val phone = listOf(listOf(Tile("a", TileSize.Medium, col = 2, row = 4)))
    private val wide = listOf(listOf(Tile("b", TileSize.Wide)))

    @Test
    fun theKindOfDevice() {
        assertEquals(DeviceType.Phone, DeviceType.of(411, hinge = true, pc = false))
        assertEquals(DeviceType.Tablet, DeviceType.of(600, hinge = false, pc = false))
        assertEquals(DeviceType.Foldable, DeviceType.of(673, hinge = true, pc = false))
        assertEquals(DeviceType.Desktop, DeviceType.of(411, hinge = false, pc = true))
        assertFalse(TabletOptions.active(TabletMode.Auto, DeviceType.Phone))
        assertTrue(TabletOptions.active(TabletMode.Always, DeviceType.Phone))
        assertFalse(TabletOptions.active(TabletMode.Never, DeviceType.Tablet))
    }

    @Test
    fun thePanelsFollowTheMode() {
        assertFalse("a phone on its side", StartPanels.active(true, 900f, 400f))
        assertTrue(StartPanels.active(true, 700f, 400f, TabletMode.Always))
        assertFalse(StartPanels.active(true, 1200f, 800f, TabletMode.Never))
        assertFalse(StartPanels.active(false, 1200f, 800f, TabletMode.Always))
    }

    @Test
    fun aPhoneBackupIsAdaptedToATabletAndKept() {
        val file = LayoutBackup(phone, emptyList(), LauncherSettings(tileColumns = 4))
        val there = file.forDevice(onTablet = true)
        assertEquals(-1, there.pages[0][0].col)
        assertEquals(OrientationMode.Auto, there.settings.orientation)
        assertEquals(0, there.settings.tileColumns)
        assertEquals(phone, there.other)
        assertEquals("not adapted", phone, file.forDevice(onTablet = true, adapt = false).pages)
        assertEquals("same kind", file, file.forDevice(onTablet = false))
    }

    @Test
    fun aFileWithBothLayoutsGivesEachDeviceItsOwn() {
        val file = LayoutBackup(phone, emptyList(), LauncherSettings(), tablet = false, other = wide)
        val read = LayoutBackupCodec.decode(LayoutBackupCodec.encode(file, 0), LauncherSettings())!!
        assertEquals(wide, read.forDevice(onTablet = true).pages)
        assertEquals(phone, read.forDevice(onTablet = true).other)
        val tablet = LayoutBackup(wide, emptyList(), LauncherSettings(), tablet = true, landscape = wide, other = phone)
        assertEquals(tablet, LayoutBackupCodec.decode(LayoutBackupCodec.encode(tablet, 0), LauncherSettings())!!.copy(settings = tablet.settings))
        assertEquals(phone, tablet.forDevice(onTablet = false).pages)
    }

    @Test
    fun theTourAndTheSettingsOfADevice() {
        assertEquals(Tutorial.steps, Tutorial.stepsFor(tablet = false))
        val ids = Tutorial.stepsFor(tablet = true, noPhone = true).map { it.id }
        assertTrue(ids.containsAll(listOf("panels", "keyboard", "pen")))
        assertFalse("phone" in ids)
        assertTrue(TabletOptions.hidesSetting("mini.messaging.avatars", noPhone = true))
        assertTrue(TabletOptions.hidesSetting("voice.call", noPhone = true))
        assertFalse(TabletOptions.hidesSetting("voice.call", noPhone = false))
        assertFalse(TabletOptions.hidesSetting("mini.mail.x", noPhone = true))
    }
}
