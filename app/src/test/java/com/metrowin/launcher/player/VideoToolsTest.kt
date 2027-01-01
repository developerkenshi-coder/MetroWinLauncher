package com.metrowin.launcher.player

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VideoToolsTest {
    @Test
    fun delayIsKeptInTheLimitsAndLabelled() {
        assertEquals(60_000L, clampDelay(10_000_000L))
        assertEquals(-60_000L, clampDelay(-10_000_000L))
        assertEquals("0 s", delayLabel(0))
        assertEquals("+0.1 s", delayLabel(100))
        assertEquals("-1.5 s", delayLabel(-1500))
    }

    @Test
    fun delayBookRoundTripsAndForgetsZero() {
        val book = DelayBook()
        book.put("content://a", 500)
        book.put("content://b", -200)
        book.put("content://a", 0)
        val back = DelayBook.decode(book.encode())
        assertEquals(0L, back["content://a"])
        assertEquals(-200L, back["content://b"])
        assertEquals(0L, DelayBook.decode("garbage\n5\tx\n\t\n")["x"].let { 0L })
    }

    @Test
    fun delayShiftsTheCueShown() {
        val cues = Subtitles.parse("1\n00:00:10,000 --> 00:00:12,000\nHello\n")
        assertEquals("Hello", Subtitles.at(cues, 9_500 + 1_000)?.text)
        assertEquals(null, Subtitles.at(cues, 9_500))
    }

    @Test
    fun assFileGivesPlainTextWithoutStylesOrDrawings() {
        val ass = """
            [Script Info]
            Title: x

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.50,0:00:03.00,Default,,0,0,0,,{\an8\i1}Hello, world\Nsecond line
            Dialogue: 0,0:00:04.00,0:00:05.00,Default,,0,0,0,,{\p1}m 0 0 l 10 10{\p0}
            Dialogue: 0,0:01:00.25,0:01:02.00,Default,,0,0,0,,Late
        """.trimIndent()
        val cues = Subtitles.parse(ass)
        assertEquals(2, cues.size)
        assertEquals(1500L, cues[0].startMs)
        assertEquals("Hello, world\nsecond line", cues[0].text)
        assertEquals(60_250L, cues[1].startMs)
        assertTrue(Subtitles.matching("film.mkv", listOf("film.ass", "film.en.ssa", "other.ass")).containsAll(listOf("film.ass", "film.en.ssa")))
    }

    @Test
    fun languagesAreWrittenInFullAndMatched() {
        assertEquals("it", normLang("ita"))
        assertEquals("de", normLang("ger"))
        assertEquals("en", normLang("en-US"))
        assertEquals("italiano", languageName("it", Locale.ITALIAN))
        assertEquals("Italian", languageName("ita", Locale.ENGLISH))
        assertEquals("xx", languageName("xx", Locale.ENGLISH))
        assertEquals("", languageName("und", Locale.ENGLISH))
        assertEquals("2 italiano", trackLabel(2, "it", Locale.ITALIAN))
        assertEquals("1", trackLabel(1, "", Locale.ITALIAN))
    }

    @Test
    fun preferredLanguageIsPickedOnlyWhenTheFileHasIt() {
        assertEquals(listOf("it", "en"), preferredLanguages("it, en", "de"))
        assertEquals(listOf("de"), preferredLanguages("  ", "de"))
        assertEquals(1, pickLanguage(listOf("eng", "ita", "fra"), listOf("it")))
        assertEquals(2, pickLanguage(listOf("eng", "ita", "fra"), listOf("fr", "it")))
        assertEquals(-1, pickLanguage(listOf("eng"), listOf("it")))
        assertEquals("it", subtitleLang("film.it.srt"))
        assertEquals("", subtitleLang("film.srt"))
        assertEquals("", subtitleLang("film.2020.srt"))
    }

    @Test
    fun framesStepByTheRateAndStayInTheVideo() {
        assertEquals(40L, frameMs(25f))
        assertEquals(33L, frameMs(30f))
        assertEquals(33L, frameMs(0f))
        assertEquals(33L, frameMs(9000f))
        assertEquals(1040L, stepTarget(1000, 40, 1, 5000))
        assertEquals(0L, stepTarget(10, 40, -1, 5000))
        assertEquals(5000L, stepTarget(4990, 40, 1, 5000))
    }

    @Test
    fun theFolderQueueHoldsTheFollowingVideosInNaturalOrder() {
        val names = listOf("e10.mp4", "e2.mp4", "notes.txt", "e1.mkv", "e3.mp4")
        assertEquals(listOf("e3.mp4", "e10.mp4"), followingInFolder("e2.mp4", names))
        assertEquals(emptyList<String>(), followingInFolder("e10.mp4", names))
        assertEquals(emptyList<String>(), followingInFolder("missing.mp4", names))
    }

    @Test
    fun codecsHaveTheNamePeopleKnow() {
        assertEquals("AV1", friendlyCodec("video/av01"))
        assertEquals("HEVC (H.265)", friendlyCodec("video/hevc"))
        assertEquals("XYZ", friendlyCodec("audio/xyz"))
        assertEquals("1.5 MB", humanSize(1_572_864))
        assertEquals("", humanSize(-1))
        assertEquals("4.5 Mb/s", bitrateLabel(4_500_000))
        assertEquals("640 kb/s", bitrateLabel(640_000))
        assertEquals("29.97 fps", fpsLabel(29.97f))
        assertEquals("24 fps", fpsLabel(24f))
    }

    @Test
    fun sleepAtTheEndStopsOnTheRightItem() {
        assertTrue(stopsAtEnd(SLEEP_END_ITEM, last = false))
        assertFalse(stopsAtEnd(SLEEP_END_QUEUE, last = false))
        assertTrue(stopsAtEnd(SLEEP_END_QUEUE, last = true))
        assertFalse(stopsAtEnd(0, last = true))
    }

    @Test
    fun zoomAndPanStayInside() {
        assertEquals(1f, clampZoom(0.3f), 0f)
        assertEquals(MAX_ZOOM, clampZoom(40f), 0f)
        assertEquals(0f, clampPan(300f, 1f, 1000f), 0f)
        assertEquals(500f, clampPan(900f, 2f, 1000f), 0f)
        assertEquals(-500f, clampPan(-900f, 2f, 1000f), 0f)
    }

    @Test
    fun keysMapToCommands() {
        assertEquals(KeyCmd.Toggle, keyCommand(KeyEvent.KEYCODE_SPACE))
        assertEquals(KeyCmd.Back, keyCommand(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(KeyCmd.Forward, keyCommand(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(KeyCmd.VolumeUp, keyCommand(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(KeyCmd.Aspect, keyCommand(KeyEvent.KEYCODE_F))
        assertEquals(KeyCmd.Mute, keyCommand(KeyEvent.KEYCODE_M))
        assertEquals(KeyCmd.None, keyCommand(KeyEvent.KEYCODE_Z))
    }

    @Test
    fun snapshotAndPreviewNames() {
        assertEquals("My_film_1-02-09.jpg", snapshotName("My/film", 3_729_000))
        assertEquals("video_0-00.jpg", snapshotName("", 0))
        assertEquals(previewBucket(1_999), previewBucket(0))
        assertEquals(1L, previewBucket(2_000))
    }

    @Test
    fun watchedBookAndThreshold() {
        assertTrue(isWatched(95_000, 100_000))
        assertFalse(isWatched(94_999, 100_000))
        assertFalse(isWatched(10, 0))
        val book = WatchedBook()
        book.add("a"); book.add("b")
        val back = WatchedBook.decode(book.encode())
        assertTrue("a" in back && "b" in back && "c" !in back)
    }

    @Test
    fun bookmarksAreOrderedKeptAndRemoved() {
        val book = BookmarkBook()
        book.add("v", 9_000, "later")
        book.add("v", 1_000, "early\tname")
        book.add("w", 5, "other")
        val back = BookmarkBook.decode(book.encode())
        assertEquals(listOf(1_000L, 9_000L), back["v"].map { it.ms })
        assertEquals("early name", back["v"][0].name)
        back.remove("v", 0)
        assertEquals(1, back["v"].size)
        back.remove("v", 5)
        assertEquals(1, back["v"].size)
        assertEquals(0, BookmarkBook.decode("junk\nx\ty\tz").let { it["x"].size })
    }
}
