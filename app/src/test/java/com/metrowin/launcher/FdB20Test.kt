package com.metrowin.launcher

import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.fdroid.FdApp
import com.metrowin.launcher.fdroid.FdBoot
import com.metrowin.launcher.fdroid.FdG2
import com.metrowin.launcher.fdroid.FdInstallCheck
import com.metrowin.launcher.fdroid.FdLocal
import com.metrowin.launcher.fdroid.FdOption
import com.metrowin.launcher.fdroid.FdRepo
import com.metrowin.launcher.fdroid.FdSimilar
import com.metrowin.launcher.fdroid.FdStore
import com.metrowin.launcher.fdroid.FdStyle
import com.metrowin.launcher.fdroid.FdSync
import com.metrowin.launcher.fdroid.FdroidIndex
import com.metrowin.launcher.fdroid.marksIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The twenty improvements of the F-Droid hub (FD1 to FD20): the rules that can be tested without a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FdB20Test {
    private val store get() = FdStore(ApplicationProvider.getApplicationContext())

    @Test fun fd3_theServerAnswerIsNotAskedAgainBeforeItsTime() {
        assertTrue(FdSync.skipAsk(100, 200, force = false, apps = 5, staleLanguage = false))
        assertFalse(FdSync.skipAsk(300, 200, false, 5, false))
        assertFalse(FdSync.skipAsk(100, 200, true, 5, false))
        assertFalse(FdSync.skipAsk(100, 200, false, 0, false))
        assertFalse(FdSync.skipAsk(100, 200, false, 5, true))
    }

    @Test fun fd3_theTimeIsKeptForEachRepository() {
        store.setNextCheck(1, 500); store.setNextCheck(2, 900)
        assertEquals(500L, store.nextCheck(1)); assertEquals(900L, store.nextCheck(2)); assertEquals(0L, store.nextCheck(3))
    }

    @Test fun fd6_everyWordIsMarkedInTheText() {
        assertEquals(listOf("Open", "Camera"), marksIn("Open Camera for all", listOf("open", "camera")))
        assertEquals(listOf("Résumé"), marksIn("Résumé maker", listOf("resume")))
        assertTrue(marksIn("nothing", listOf("zzz")).isEmpty())
    }

    @Test fun fd7_thePlaceInTheListIsKept() {
        assertEquals(0 to 0, store.scroll("home"))
        store.setScroll("home", 12, 34)
        assertEquals(12 to 34, store.scroll("home"))
    }

    @Test fun fd10_theRepositoryIsToldOnlyWithMoreThanOneInUse() {
        fun repo(id: Long, on: Boolean) = FdRepo(id, "R$id", "https://x$id.org/repo", "", on, 0, false)
        assertTrue(FdG2.repoNames(listOf(repo(1, true), repo(2, false))).isEmpty())
        assertEquals(mapOf(1L to "R1", 2L to "R2"), FdG2.repoNames(listOf(repo(1, true), repo(2, true), repo(3, false))))
    }

    @Test fun fd12_theSpaceFactorLearnsFromThePhone() {
        assertEquals(2.5, FdG2.spaceFactor(listOf(3.0, 3.0)), 0.0)
        assertEquals(3.0, FdG2.spaceFactor(listOf(2.0, 3.0, 9.0)), 0.0)
        assertEquals(6.0, FdG2.spaceFactor(listOf(20.0, 30.0, 40.0)), 0.0)
        assertEquals(1.2, FdG2.spaceFactor(listOf(0.1, 0.2, 0.3)), 0.0)
        repeat(20) { store.addSpaceRatio(2.0 + it) }
        assertEquals(FdStore.SPACE_KEEP, store.spaceRatios().size)
    }

    @Test fun fd14_theNoticeNeedsTheSwitchAndAnOpenStore() {
        assertEquals(2, FdBoot.waiting(true, false, 2))
        assertEquals(0, FdBoot.waiting(false, false, 2))
        assertEquals(0, FdBoot.waiting(true, true, 2))
        assertTrue(FdOption.ResumeNotice.default)
        assertFalse(FdOption.WhenIdle.default); assertFalse(FdOption.LangRefresh.default)
    }

    @Test fun fd17_theHeadTakesTheColourOfTheIconAndReadsOnThePage() {
        val page = Color.White
        val fallback = Color(0xFF123456)
        assertEquals(fallback, FdStyle.headAccent(null, page, fallback))
        assertEquals(fallback, FdStyle.headAccent(0, page, fallback))
        val yellow = FdStyle.headAccent(0xFFFFEB3B.toInt(), page, fallback)
        assertTrue(com.metrowin.launcher.ui.theme.ColorMath.contrast(yellow, page) >= 3f)
    }

    @Test fun fd19_extraPermissionsOfTheApkAreTold() {
        val apk = setOf("android.permission.INTERNET", "android.permission.CAMERA", "com.x.CUSTOM")
        assertEquals(listOf("CAMERA", "com.x.CUSTOM"), FdInstallCheck.extraPermissions(apk, listOf("INTERNET")))
        assertTrue(FdInstallCheck.extraPermissions(apk, emptyList()).isEmpty())
        assertTrue(FdInstallCheck.extraPermissions(setOf("android.permission.INTERNET"), listOf("INTERNET", "CAMERA")).isEmpty())
    }

    @Test fun fd4_anAppMadeForAnOldLevelIsToldBeforeTheDownload() {
        assertTrue(FdInstallCheck.targetTooOld(22, 34))
        assertFalse(FdInstallCheck.targetTooOld(23, 34))
        assertTrue(FdInstallCheck.targetTooOld(23, 35))
        assertFalse(FdInstallCheck.targetTooOld(0, 35))
        assertFalse(FdInstallCheck.targetTooOld(10, 33))
    }

    @Test fun fd5_similarAppsPutSharedWordsFirstAndKeepTheOrderOtherwise() {
        val me = FdApp("me", "Photo Editor", summary = "Edit photos and add filters", categories = listOf("Graphics"))
        val a = FdApp("a", "Notes", summary = "Write text", categories = listOf("Graphics"))
        val b = FdApp("b", "Filter Studio", summary = "Apply filters to photos", categories = listOf("Graphics"))
        val c = FdApp("c", "Paint", summary = "Draw", categories = listOf("Graphics"))
        assertEquals(listOf("b", "a", "c"), FdSimilar.rank(me, listOf(a, b, c)).map { it.id })
    }

    @Test fun fd8_theNotesOfTheLastReleasesAreKeptWithinALimit() {
        assertEquals("one two", FdroidIndex.recentNews(listOf(" one ", "", "two", "one")))
        assertEquals(1500, FdroidIndex.recentNews(List(10) { ("a" + it) + "x".repeat(498) }).length)
    }

    @Test fun fd15_aFolderPathNeverClimbsOut() {
        assertEquals(listOf("a", "b.apk"), FdLocal.parts("/a/b.apk"))
        assertNull(FdLocal.parts("/../x.apk"))
        assertNull(FdLocal.parts("a/./b"))
        assertNull(FdLocal.parts("//"))
        assertNull(FdLocal.parts("a\\b"))
        assertTrue(FdLocal.isLocal("content://x/tree/y")); assertFalse(FdLocal.isLocal("https://x"))
    }
}
