package com.metrowin.launcher

import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.fdroid.FdApp
import com.metrowin.launcher.fdroid.FdImages
import com.metrowin.launcher.fdroid.FdNames
import com.metrowin.launcher.fdroid.FdStore
import com.metrowin.launcher.fdroid.FdStyle
import com.metrowin.launcher.fdroid.newestByCategory
import com.metrowin.launcher.fdroid.ofTheDay
import com.metrowin.launcher.fdroid.reasonsFor
import com.metrowin.launcher.maps.MapsStyle
import com.metrowin.launcher.ui.theme.ColorMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

/** The colours, the scale and the small rules of the first half of the screens of F-Droid (FG1 to FG50, FG84 to FG86). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FdStyleTest {
    private val black = Color(0xFF000000)
    private val white = Color(0xFFFFFFFF)
    private val states = listOf(FdStyle.update, FdStyle.fresh, FdStyle.warn, FdStyle.muted, Color(MapsStyle.Orange))

    private fun contrast(a: Color, b: Color) = ColorMath.contrast(a, b)

    @Test fun everyStateColourReadsAsTextOnBothPagesAt4Point5() {
        // FG84: a state colour as small text over the dark page and over the light one.
        states.forEach { c -> listOf(black, white).forEach { bg -> assertTrue("$c on $bg", contrast(FdStyle.readable(c, bg), bg) >= FdStyle.READABLE) } }
    }

    @Test fun theAccentReadsAsSmallTextOnBothPagesWhateverItIs() {
        // FG85: every colour of the palette of Windows Phone as the accent.
        MapsStyle.ALL.map { Color(it) }.forEach { c -> listOf(black, white).forEach { bg -> assertTrue("$c on $bg", contrast(FdStyle.readable(c, bg), bg) >= FdStyle.READABLE) } }
    }

    @Test fun aColourThatReadsAlreadyIsNotChanged() {
        assertEquals(white, FdStyle.readable(white, black))
        assertEquals(Color(MapsStyle.Cobalt), FdStyle.readable(Color(MapsStyle.Cobalt), white))
    }

    @Test fun theInkOnAStateFillReadsAt4Point5() {
        (states + "ABCDE".map { FdStyle.grade(it) }).forEach { fill -> assertTrue("$fill", contrast(FdStyle.ink(fill), fill) >= FdStyle.READABLE) }
    }

    @Test fun theGradeGoesFromGreenToRedAndEveryLetterIsOwnColour() {
        assertEquals(Color(MapsStyle.Emerald), FdStyle.grade('A'))
        assertEquals(Color(MapsStyle.Red), FdStyle.grade('E'))
        assertEquals(5, "ABCDE".map { FdStyle.grade(it) }.toSet().size)
    }

    @Test fun theScaleIsTheOneOfMapsAndLongTextsHaveALineOfOnePointFour() {
        assertEquals(MapsStyle.SCALE.toList(), FdStyle.SCALE.toList())
        assertEquals(21f, FdStyle.line(15).value, 0.01f)
    }

    @Test fun theColourOfAnIconIsTheCommonestColouredOneNotTheGroundOfGreyOrClear() {
        val red = 0xFFD02020.toInt()
        val pixels = IntArray(256) { if (it < 140) red else if (it < 200) 0xFFFFFFFF.toInt() else if (it < 230) 0x00000000 else 0xFF2060D0.toInt() }
        val tone = FdStyle.dominant(pixels)
        assertEquals(0xFF, tone ushr 24)
        assertTrue("red ${Integer.toHexString(tone)}", (tone shr 16 and 0xFF) > 180 && (tone and 0xFF) < 80)
    }

    @Test fun anIconWithNoColourHasNone() {
        assertEquals(0, FdStyle.dominant(IntArray(256) { 0xFF808080.toInt() }))
        assertEquals(0, FdStyle.dominant(IntArray(256) { 0x00FF0000 }))
        assertEquals(0, FdStyle.dominant(IntArray(0)))
    }

    @Test fun withoutAColourTheTintComesFromTheName() {
        assertEquals(FdStyleTestHelper.placeholder("a.b"), FdStyle.tint(null, "a.b"))
        assertEquals(FdStyleTestHelper.placeholder("a.b"), FdStyle.tint(0, "a.b"))
        assertEquals(Color(0xFF123456), FdStyle.tint(0xFF123456.toInt(), "a.b"))
    }

    @Test fun theColourOfAnIconIsKeptAndAskedForOnce() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        FdImages.clear(context)
        assertNull(FdImages.toneOf(context, "https://x/icon.png"))
        val bitmap = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888).also { it.eraseColor(0xFF20A040.toInt()) }
        val tone = FdImages.tone(context, "https://x/icon.png", bitmap)
        assertEquals(tone, FdImages.toneOf(context, "https://x/icon.png"))
        // A second look does not work it out again: another bitmap gives the same answer.
        assertEquals(tone, FdImages.tone(context, "https://x/icon.png", android.graphics.Bitmap.createBitmap(4, 4, android.graphics.Bitmap.Config.ARGB_8888)))
    }

    @Test fun daysAreTodayYesterdayThisWeekAndOlder() {
        val utc = TimeZone.getTimeZone("UTC")
        val now = 1_795_000_000_000L
        val day = 86_400_000L
        assertEquals(FdStyle.Day.Today, FdStyle.day(now, now, utc))
        assertEquals(FdStyle.Day.Yesterday, FdStyle.day(now - day, now, utc))
        assertEquals(FdStyle.Day.Week, FdStyle.day(now - 3 * day, now, utc))
        assertEquals(FdStyle.Day.Week, FdStyle.day(now - 6 * day, now, utc))
        assertEquals(FdStyle.Day.Older, FdStyle.day(now - 7 * day, now, utc))
        assertEquals(FdStyle.Day.Older, FdStyle.day(now - 90 * day, now, utc))
    }

    @Test fun everyCategoryHasASignAndAStableColour() {
        FdNames.categoryIds.forEach { id ->
            assertTrue(id, FdStyle.categoryGlyph(id).isNotEmpty())
            assertEquals(FdStyle.categoryColor(id), FdStyle.categoryColor(id))
            assertTrue(contrast(FdStyle.ink(FdStyle.categoryColor(id)), FdStyle.categoryColor(id)) >= FdStyle.READABLE)
        }
        assertEquals("■", FdStyle.categoryGlyph("Something New"))
    }

    private fun app(id: String, cats: List<String> = emptyList(), icon: String = "i.png", anti: List<String> = emptyList(), compat: String = "", author: String = "") =
        FdApp(id, id.uppercase(), icon = icon, categories = cats, anti = anti, compat = compat, author = author)

    @Test fun theAppOfTheDayIsTheSameAllDayAndAnotherTomorrow() {
        val apps = List(10) { app("a$it") }
        val noon = 1_795_000_000_000L
        val a = ofTheDay(apps, noon)
        assertEquals(a, ofTheDay(apps, noon + 60_000L))
        assertNotEquals(a, ofTheDay(apps, noon + 86_400_000L))
        assertNull(ofTheDay(emptyList(), noon))
    }

    @Test fun theAppOfTheDayHasAnIconNoAntiFeatureAndRunsHere() {
        val apps = listOf(app("noicon", icon = ""), app("tracks", anti = listOf("Tracking")), app("old", compat = "sdk"), app("good"))
        repeat(5) { assertEquals("good", ofTheDay(apps, 1_795_000_000_000L + it * 86_400_000L)?.id) }
    }

    @Test fun theNewestOfACategoryAreTheFirstThreeOfTheList() {
        val list = listOf(app("a", listOf("Games")), app("b", listOf("Games", "Time")), app("c", listOf("Time")), app("d", listOf("Games")), app("e", listOf("Games")))
        val out = newestByCategory(list)
        assertEquals(listOf("a", "b", "c"), out.getValue("").map { it.id })
        assertEquals(listOf("a", "b", "d"), out.getValue("Games").map { it.id })
        assertEquals(listOf("b", "c"), out.getValue("Time").map { it.id })
    }

    @Test fun aSuggestionSaysWhichInstalledAppItIsLike() {
        val all = listOf(app("mine1", listOf("Games")), app("mine2", listOf("Games", "Time")), app("new1", listOf("Time", "Games")), app("new2", listOf("Money")), app("new3", listOf("Time")))
        val why = reasonsFor(all.filter { it.id.startsWith("new") }, all, mapOf("mine1" to 1L, "mine2" to 1L))
        assertEquals("MINE2", why["new1"])
        assertEquals("MINE2", why["new3"])
        assertNull(why["new2"])
    }

    @Test fun theColumnsOfTheGridStayBetweenTwoAndFour() {
        val store = FdStore(ApplicationProvider.getApplicationContext())
        assertEquals(3, store.gridCols)
        store.gridCols = 4; assertEquals(4, store.gridCols)
        store.gridCols = 1; assertEquals(2, store.gridCols)
        store.gridCols = 9; assertEquals(4, store.gridCols)
    }
}

private object FdStyleTestHelper {
    fun placeholder(id: String) = com.metrowin.launcher.fdroid.placeholderColor(id)
}
