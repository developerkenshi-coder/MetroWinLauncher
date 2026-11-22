package com.metrowin.launcher

import com.metrowin.launcher.fdroid.FdArchive
import com.metrowin.launcher.fdroid.FdAndroid
import com.metrowin.launcher.fdroid.FdBlock
import com.metrowin.launcher.fdroid.FdDescription
import com.metrowin.launcher.fdroid.FdInstallCheck
import com.metrowin.launcher.fdroid.FdLicense
import com.metrowin.launcher.fdroid.FdLinks
import com.metrowin.launcher.fdroid.FdPermGroup
import com.metrowin.launcher.fdroid.FdPerms
import com.metrowin.launcher.fdroid.FdRisk
import com.metrowin.launcher.fdroid.FdVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The facts the page of an app is built from: the description, the permissions, the Android names, the licence, the links, the check of a fetched APK (F131 to F200). */
class FdDetailLogicTest {
    @Test fun descriptionBecomesHeadingsBulletsAndLinks() {
        val raw = "Intro with <a href=\"https://example.org/x\">a site</a>.\n\n<b>Features</b>\n\n* one\n* two &amp; three\n<ul><li>four</li></ul>See https://f-droid.org/ now."
        val b = FdDescription.parse(raw)
        assertEquals(FdBlock.Kind.Paragraph, b[0].kind)
        assertEquals("Intro with a site.", b[0].text)
        assertEquals("https://example.org/x", b[0].links.single().url)
        assertEquals(FdBlock.Kind.Heading, b[1].kind)
        assertEquals("Features", b[1].text)
        assertEquals(listOf("one", "two & three", "four"), b.filter { it.kind == FdBlock.Kind.Bullet }.map { it.text })
        assertEquals("https://f-droid.org/", b.last().links.single().url)
    }

    @Test fun descriptionDropsUnsafeLinksAndTags() {
        val b = FdDescription.parse("<script>x</script>Hello <a href=\"javascript:alert(1)\">bad</a> <i>world</i>")
        assertTrue(b.all { it.links.isEmpty() })
        assertEquals("xHello bad world", b.single().text)
        assertTrue(FdDescription.parse("   ").isEmpty())
    }

    @Test fun headTakesWholeBlocksAndSaysIfMore() {
        val blocks = List(10) { FdBlock(FdBlock.Kind.Paragraph, "x".repeat(200)) }
        val (kept, more) = FdDescription.head(blocks, 500)
        assertEquals(2, kept.size)
        assertTrue(more)
        assertFalse(FdDescription.head(blocks.take(2), 500).second)
        assertEquals(1, FdDescription.head(listOf(FdBlock(FdBlock.Kind.Paragraph, "y".repeat(900))), 500).first.size)
    }

    @Test fun permissionsAreGroupedAndRated() {
        assertEquals(FdPermGroup.Network, FdPerms.group("INTERNET"))
        assertEquals(FdPermGroup.Location, FdPerms.group("ACCESS_FINE_LOCATION"))
        assertEquals(FdPermGroup.Sensors, FdPerms.group("BLUETOOTH_CONNECT"))
        assertEquals(FdPermGroup.System, FdPerms.group("FOREGROUND_SERVICE_DATA_SYNC"))
        assertEquals(FdPermGroup.Other, FdPerms.group("com.x.y.SOMETHING"))
        assertEquals(FdRisk.High, FdPerms.risk("READ_SMS"))
        assertEquals(FdRisk.Medium, FdPerms.risk("RECEIVE_BOOT_COMPLETED"))
        assertEquals(FdRisk.Low, FdPerms.risk("INTERNET"))
        assertEquals(FdRisk.High, FdPerms.worst(listOf("INTERNET", "CAMERA")))
        assertEquals(FdRisk.Low, FdPerms.worst(emptyList()))
        val g = FdPerms.grouped(listOf("INTERNET", "WAKE_LOCK", "CAMERA", "ACCESS_FINE_LOCATION", "INTERNET", "SYSTEM_ALERT_WINDOW"))
        assertEquals(listOf(FdPermGroup.Location, FdPermGroup.Media, FdPermGroup.Network, FdPermGroup.System), g.map { it.first })
        assertEquals(listOf("SYSTEM_ALERT_WINDOW", "WAKE_LOCK"), g.last().second)
    }

    @Test fun androidNames() {
        assertEquals("8.0", FdAndroid.name(26))
        assertEquals("14", FdAndroid.name(34))
        assertEquals("API 40", FdAndroid.name(40))
        assertEquals("≤ 4.4", FdAndroid.name(19))
    }

    @Test fun licenceNamesAndLinks() {
        assertEquals("GNU General Public License v3.0 or later", FdLicense.name("GPL-3.0-or-later"))
        assertEquals("GNU Affero General Public License v3.0 only", FdLicense.name("AGPL-3.0-only"))
        assertEquals("Apache License 2.0", FdLicense.name("Apache-2.0"))
        assertEquals("Something Odd", FdLicense.name("Something Odd"))
        assertEquals("https://spdx.org/licenses/GPL-3.0-or-later.html", FdLicense.url("GPL-3.0-or-later"))
        assertEquals("https://spdx.org/licenses/MIT.html", FdLicense.url("MIT"))
        assertEquals("", FdLicense.url("Something Odd"))
        assertEquals("", FdLicense.url("Unknown"))
    }

    @Test fun linksToAnAppName_thePackage() {
        assertEquals("org.fdroid.fdroid", FdLinks.packageOf("https://f-droid.org/packages/org.fdroid.fdroid/"))
        assertEquals("org.fdroid.fdroid", FdLinks.packageOf("look https://f-droid.org/it/packages/org.fdroid.fdroid"))
        assertEquals("a.b", FdLinks.packageOf("https://www.f-droid.org/en/packages/a.b/?x=1"))
        assertEquals("a.b", FdLinks.packageOf("fdroid.app:a.b"))
        assertNull(FdLinks.packageOf("https://example.com/packages/a.b"))
        assertNull(FdLinks.packageOf("https://f-droid.org/packages/nodots/"))
        assertNull(FdLinks.packageOf(null))
    }

    private val me = setOf("aa")

    @Test fun aFetchedApkIsChecked() {
        fun v(a: FdArchive?, installed: Long? = null, signers: Set<String> = emptySet(), expected: String = "", down: Boolean = false) =
            FdInstallCheck.decide(a, "a.b", 5, expected, installed, signers, down)
        assertEquals(FdVerdict.Unreadable, v(null))
        assertEquals(FdVerdict.WrongPackage, v(FdArchive("x.y", 5, me)))
        assertEquals(FdVerdict.WrongVersion, v(FdArchive("a.b", 4, me)))
        assertEquals(FdVerdict.Ok, v(FdArchive("a.b", 5, me)))
        assertEquals(FdVerdict.SignatureMismatch, v(FdArchive("a.b", 5, me), signers = setOf("zz")))
        assertEquals(FdVerdict.SignatureMismatch, v(FdArchive("a.b", 5, me), expected = "zz"))
        assertEquals(FdVerdict.Ok, v(FdArchive("a.b", 5, me), installed = 3, signers = me, expected = "aa"))
        assertEquals(FdVerdict.Older, v(FdArchive("a.b", 5, me), installed = 9))
        assertEquals(FdVerdict.Ok, v(FdArchive("a.b", 5, me), installed = 9, down = true))
        // A file that has no certificate to read is not refused for it.
        assertEquals(FdVerdict.Ok, v(FdArchive("a.b", 5, emptySet()), signers = setOf("zz")))
    }

    @Test fun differentCertificatesAreSaidBeforeTheDownload() {
        assertTrue(FdInstallCheck.differs(setOf("aa"), "bb"))
        assertFalse(FdInstallCheck.differs(setOf("aa"), "aa"))
        assertFalse(FdInstallCheck.differs(emptySet(), "bb"))
        assertFalse(FdInstallCheck.differs(setOf("aa"), ""))
    }
}
