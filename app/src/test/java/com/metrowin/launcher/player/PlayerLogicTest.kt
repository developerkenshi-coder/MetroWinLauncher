package com.metrowin.launcher.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private fun item(n: Int, video: Boolean = false) = PlayItem("content://media/$n", "Title $n", video = video, mediaId = n.toLong())

class PlayerQueueTest {
    private fun queue(count: Int = 4, shuffle: Boolean = false, start: Int = 0) =
        PlayerQueue(Random(7)).also { it.set((1..count).map { n -> item(n) }, start, shuffle) }

    @Test
    fun movingAndClearingKeepTheItemThatPlays() {
        val q = queue(start = 1)
        q.move(0, 3)
        assertEquals("Title 2", q.current?.title)
        assertEquals(listOf("Title 2", "Title 3", "Title 4", "Title 1"), q.items.map { it.title })
        q.move(0, 2)
        assertEquals("Title 2", q.current?.title)
        assertEquals(2, q.index)
        assertTrue(q.next(auto = true))
        assertEquals("Title 1", q.current?.title)
        q.keepCurrent()
        assertEquals(listOf("Title 1"), q.items.map { it.title })
    }

    @Test
    fun itPlaysInOrderAndStopsAtTheEnd() {
        val q = queue()
        assertEquals("Title 1", q.current?.title)
        assertTrue(q.next(auto = true)); assertTrue(q.next(auto = true)); assertTrue(q.next(auto = true))
        assertEquals("Title 4", q.current?.title)
        assertFalse(q.next(auto = true))
        assertEquals("Title 4", q.current?.title)
    }

    @Test
    fun repeatAllGoesRoundAndRepeatOneStaysUntilATouch() {
        val q = queue(3, start = 2)
        q.repeat = Repeat.All
        assertTrue(q.next(auto = true))
        assertEquals("Title 1", q.current?.title)
        assertTrue(q.previous())
        assertEquals("Title 3", q.current?.title)
        q.repeat = Repeat.One
        assertTrue(q.next(auto = true))
        assertEquals("Title 3", q.current?.title)
        // A touch on next leaves the repeated item, and wraps at the end.
        assertTrue(q.next(auto = false))
        assertEquals("Title 1", q.current?.title)
    }

    @Test
    fun previousOfTheFirstItemSaysNoOnlyWhenNothingWraps() {
        val q = queue()
        assertFalse(q.previous())
        q.repeat = Repeat.All
        assertTrue(q.previous())
        assertEquals("Title 4", q.current?.title)
    }

    @Test
    fun shuffleStartsWithTheItemThatPlaysAndPlaysEveryItemOnce() {
        val q = queue(6, shuffle = true, start = 3)
        assertEquals("Title 4", q.current?.title)
        val seen = mutableListOf(q.current!!.title)
        while (q.next(auto = true)) seen += q.current!!.title
        assertEquals(6, seen.size)
        assertEquals(6, seen.toSet().size)
        // Going back after a shuffle returns to what was heard.
        assertTrue(q.previous())
        assertEquals(seen[seen.size - 2], q.current?.title)
    }

    @Test
    fun turningShuffleOffKeepsTheItemAndGoesOnInTheOrderOfTheList() {
        val q = queue(5, shuffle = true, start = 2)
        q.setShuffle(false)
        assertEquals("Title 3", q.current?.title)
        q.next(auto = true)
        assertEquals("Title 4", q.current?.title)
    }

    @Test
    fun anItemAddedAsNextPlaysRightAfterTheCurrentOne() {
        val q = queue(3)
        q.playNext(item(9))
        q.next(auto = true)
        assertEquals("Title 9", q.current?.title)
        q.next(auto = true)
        assertEquals("Title 2", q.current?.title)
        q.append(item(8))
        assertEquals(5, q.items.size)
    }

    @Test
    fun aVideoAddedToTheEndWhileTheLastOnePlaysIsPlayedWhenItEnds() {
        val q = queue(2, start = 1)
        assertTrue(q.isLast)
        q.append(item(7, video = true))
        assertFalse(q.isLast)
        assertTrue(q.next(auto = true))
        assertEquals("Title 7", q.current?.title)
        assertFalse(q.next(auto = true))
    }

    @Test
    fun takingOutTheCurrentItemMovesToTheNextOneAndTakingAnotherKeepsTheCurrent() {
        val q = queue(4, start = 1)
        assertFalse(q.remove(3))
        assertEquals("Title 2", q.current?.title)
        assertFalse(q.remove(0))
        assertEquals("Title 2", q.current?.title)
        assertTrue(q.remove(q.index))
        assertEquals("Title 3", q.current?.title)
        assertTrue(q.remove(q.index))
        assertNull(q.current)
    }

    @Test
    fun anEmptyQueueHasNothingToDo() {
        val q = PlayerQueue()
        assertNull(q.current)
        assertFalse(q.next(auto = true))
        assertFalse(q.previous())
        assertFalse(q.jump(0))
    }
}

class PlayerLogicTest {
    @Test
    fun clockShowsHoursOnlyWhenThereAreSome() {
        assertEquals("0:00", clock(-5))
        assertEquals("3:07", clock(187_000))
        assertEquals("1:02:09", clock(3_729_000))
    }

    @Test
    fun aVideoResumesFromWhereItWasLeftButNotFromTheFirstSecondsOrTheCredits() {
        assertEquals(60_000L, resumePoint(60_000, 600_000, video = true))
        assertEquals(0L, resumePoint(3_000, 600_000, video = true))
        assertEquals(0L, resumePoint(595_000, 600_000, video = true))
    }

    @Test
    fun aSongResumesOnlyWhenItIsLong() {
        assertEquals(0L, resumePoint(60_000, 200_000, video = false))
        assertEquals(60_000L, resumePoint(60_000, 3_600_000, video = false))
    }

    @Test
    fun theResumeBookKeepsTheNewestAndSurvivesADamagedText() {
        val book = ResumeBook()
        repeat(ResumeBook.MAX + 5) { book.put("u$it", 10_000L + it) }
        assertEquals(0L, book["u0"])
        assertEquals(10_000L + ResumeBook.MAX + 4, book["u${ResumeBook.MAX + 4}"])
        book.put("u9", 0)
        assertEquals(0L, book["u9"])
        val again = ResumeBook.decode(book.encode())
        assertEquals(book["u100"], again["u100"])
        assertEquals(0L, ResumeBook.decode("garbage\n12\t\n\t\n7000\tcontent://x")["content://x"] - 7000)
        assertEquals(0L, ResumeBook.decode(null)["x"])
    }

    @Test
    fun theLoopSetsAThenBThenClearsAndJumpsBackAtB() {
        var loop = ABLoop().tap(10_000)
        assertEquals(10_000L, loop.a)
        assertFalse(loop.active)
        // A second touch right at A does not make a loop of nothing.
        assertEquals(loop, loop.tap(10_100))
        loop = loop.tap(20_000)
        assertTrue(loop.active)
        assertNull(loop.back(19_000))
        assertEquals(10_000L, loop.back(20_000))
        assertEquals(ABLoop(), loop.tap(25_000))
        assertNull(ABLoop().back(5))
    }

    @Test
    fun theSpeedHasItsLabel() {
        assertEquals("1.5×", speedLabel(1.5f))
        assertEquals("1×", speedLabel(1f))
    }

    @Test
    fun theAspectModesFillTheBoxAsTheyShould() {
        // A 16:9 picture in a portrait box 360 x 800: whole, it is as wide as the box; filled, as tall.
        assertEquals(360 to 202, fitSize(AspectMode.Fit, 1920, 1080, 360, 800))
        assertEquals(1422 to 800, fitSize(AspectMode.Fill, 1920, 1080, 360, 800))
        assertEquals(360 to 800, fitSize(AspectMode.Stretch, 1920, 1080, 360, 800))
        // The same picture in a landscape box 800 x 360 is as tall as the box.
        assertEquals(640 to 360, fitSize(AspectMode.Fit, 1920, 1080, 800, 360))
        assertEquals(800 to 450, fitSize(AspectMode.Fill, 1920, 1080, 800, 360))
        assertEquals(480 to 360, fitSize(AspectMode.Classic, 1920, 1080, 800, 360))
        assertEquals(0 to 0, fitSize(AspectMode.Fit, 100, 100, 0, 0))
        // A picture whose size is not known yet fills the box.
        assertEquals(360 to 800, fitSize(AspectMode.Fit, 0, 0, 360, 800))
    }

    @Test
    fun dragsMoveThePositionAndTheLevelsInsideTheirLimits() {
        assertEquals(90_000L, dragSeekTarget(60_000, 0.25f * 400, 400f, 3_600_000))
        assertEquals(0L, dragSeekTarget(10_000, -400f, 400f, 3_600_000))
        assertEquals(30_000L, dragSeekTarget(10_000, 400f, 400f, 30_000))
        assertEquals(5L, dragSeekTarget(5, 100f, 100f, 0))
        assertEquals(0.5f + 0.25f, dragLevel(0.5f, -160f, 800f), 0.001f)
        assertEquals(0f, dragLevel(0.1f, 900f, 800f), 0f)
        assertEquals(1f, dragLevel(0.9f, -900f, 800f), 0f)
    }

    @Test
    fun aDoubleTapOnTheSidesSkipsAndInTheMiddlePauses() {
        assertEquals(-1, doubleTapDirection(50f, 400f))
        assertEquals(1, doubleTapDirection(350f, 400f))
        assertEquals(0, doubleTapDirection(200f, 400f))
    }

    @Test
    fun theOrientationButtonGoesRound() {
        var o = ORIENTATIONS.first()
        val seen = mutableSetOf<Int>()
        repeat(ORIENTATIONS.size) { seen += o; o = nextOrientation(o) }
        assertEquals(ORIENTATIONS.toSet(), seen)
        assertEquals(ORIENTATIONS.first(), o)
        assertEquals(ORIENTATIONS.first(), nextOrientation(-123))
    }

    @Test
    fun onlyFilesAndContentAreOpenedFromAnotherApp() {
        assertTrue(playableScheme("content"))
        assertTrue(playableScheme("file"))
        assertFalse(playableScheme("http"))
        assertFalse(playableScheme(null))
    }

    @Test
    fun theHistoryKeepsTheNewestOnceAndCapsItsLength() {
        var list = emptyList<PlayedEntry>()
        list = addPlayed(list, item(1), 1)
        list = addPlayed(list, item(2), 2)
        list = addPlayed(list, item(1), 3)
        assertEquals(listOf("Title 1", "Title 2"), list.map { it.item.title })
        repeat(80) { list = addPlayed(list, item(100 + it), 10L + it) }
        assertEquals(60, list.size)
    }

    @Test
    fun theHistoryRoundTripsAndKeepsOnlyWhatCanBeRead() {
        val tabbed = PlayItem("content://a", "Tab\tTitle", "Artist", "Album", 4, 1000, true, 9)
        val back = decodePlayed(encodePlayed(listOf(PlayedEntry(5, tabbed)))).single()
        assertEquals("Tab Title", back.item.title)
        assertTrue(back.item.video)
        assertEquals(9L, back.item.mediaId)
        assertEquals(0, decodePlayed("one\ttwo\nnot a line").size)
        assertEquals(0, decodePlayed(null).size)
    }
}

class SubtitlesTest {
    @Test
    fun aSubRipFileIsReadWithItsMarkupTakenOff() {
        val cues = Subtitles.parse(
            "﻿1\r\n00:00:01,000 --> 00:00:03,500\r\n<i>Hello</i>\r\nthere\r\n\r\n2\r\n00:01:00,250 --> 00:01:02,000\r\n{\\an8}Second\r\n\r\n3\r\ngarbage\r\n\r\n",
        )
        assertEquals(2, cues.size)
        assertEquals("Hello\nthere", cues[0].text)
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(3_500L, cues[0].endMs)
        assertEquals(60_250L, cues[1].startMs)
        assertEquals("Second", cues[1].text)
    }

    @Test
    fun aWebVttFileIsReadWithShortTimesAndHours() {
        val cues = Subtitles.parse("WEBVTT\n\nNOTE x\n\nintro\n00:01.500 --> 00:02.000 align:start\nOne\n\n01:00:00.000 --> 01:00:01.000\nHour\n")
        assertEquals(listOf("One", "Hour"), cues.map { it.text })
        assertEquals(1_500L, cues[0].startMs)
        assertEquals(3_600_000L, cues[1].startMs)
    }

    @Test
    fun theCueAtAPositionIsFoundInsideItsTimeOnly() {
        val cues = Subtitles.parse("1\n00:00:01,000 --> 00:00:02,000\nA\n\n2\n00:00:05,000 --> 00:00:09,000\nB\n\n3\n00:00:06,000 --> 00:00:07,000\nC\n")
        assertNull(Subtitles.at(cues, 500))
        assertEquals("A", Subtitles.at(cues, 1_500)?.text)
        assertNull(Subtitles.at(cues, 3_000))
        assertEquals("B", Subtitles.at(cues, 8_000)?.text)
        assertNull(Subtitles.at(cues, 10_000))
        assertNull(Subtitles.at(emptyList(), 1))
    }

    @Test
    fun theFilesNextToAVideoThatGoWithItAreTheOnesWithItsName() {
        val names = listOf("Film.srt", "Film.en.srt", "Film.mkv", "Film 2.srt", "other.srt", "FILM.vtt", "Film.txt")
        assertEquals(listOf("Film.srt", "FILM.vtt", "Film.en.srt"), Subtitles.matching("Film.mkv", names))
    }
}
