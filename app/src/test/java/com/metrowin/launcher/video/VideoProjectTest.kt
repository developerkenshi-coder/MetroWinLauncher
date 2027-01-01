package com.metrowin.launcher.video

import com.metrowin.launcher.photos.video.Adjust
import com.metrowin.launcher.photos.video.Crop
import com.metrowin.launcher.photos.video.VideoProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoProjectTest {
    private val s = 1_000_000L
    private fun project(seconds: Int = 10) = VideoProject(seconds * s)

    @Test
    fun aNewProjectIsTheWholeVideoOnePiece() {
        val p = project()
        assertEquals(1, p.pieces.size)
        assertEquals(10 * s, p.durationUs)
        assertTrue(p.untouched)
    }

    @Test
    fun splittingCutsAtTheSourceMomentAndKeepsTheTotal() {
        val p = project().splitAt(4 * s)
        assertEquals(listOf(0L to 4 * s, 4 * s to 10 * s), p.pieces.map { it.startUs to it.endUs })
        assertEquals(10 * s, p.durationUs)
        assertEquals(4 * s, p.pieceStart(1))
    }

    @Test
    fun splittingTooCloseToAnEdgeOrNowhereChangesNothing() {
        val p = project()
        assertSame(p, p.splitAt(0)); assertSame(p, p.splitAt(50_000)); assertSame(p, p.splitAt(10 * s)); assertSame(p, p.splitAt(10 * s - 50_000))
    }

    @Test
    fun aFastPieceIsSplitAtItsSourceMoment() {
        val p = project().update(0) { it.copy(speed = 2f) }
        assertEquals(5 * s, p.durationUs)
        val c = p.splitAt(2 * s)
        assertEquals(4 * s, c.pieces[0].endUs); assertEquals(4 * s, c.pieces[1].startUs)
        assertEquals(5 * s, c.durationUs)
    }

    @Test
    fun deletingAPieceClosesTheGapAndMovesTextsAndSounds() {
        val p = project().splitAt(3 * s).splitAt(6 * s).addText("a", 7 * s).addAudio("u", "x", 2 * s, 8 * s)
        val d = p.delete(1)
        assertEquals(7 * s, d.durationUs)
        assertEquals(4 * s, d.texts[0].startUs)
        assertEquals(5 * s, d.audios[0].startUs)
    }

    @Test
    fun theLastPieceCannotBeDeleted() {
        val p = project()
        assertSame(p, p.delete(0))
    }

    @Test
    fun duplicatingPutsACopyAfterAndPushesWhatIsAfter() {
        val p = project().splitAt(4 * s).addText("a", 5 * s, 2 * s)
        val d = p.duplicate(0)
        assertEquals(3, d.pieces.size)
        assertEquals(d.pieces[0], d.pieces[1])
        assertEquals(14 * s, d.durationUs)
        assertEquals(9 * s, d.texts[0].startUs)
    }

    @Test
    fun changingTheSpeedRipplesWhatFollows() {
        val p = project().splitAt(4 * s).addText("a", 6 * s, 2 * s)
        val d = p.update(0) { it.copy(speed = 0.5f) }
        assertEquals(8 * s, d.pieces[0].durationUs)
        assertEquals(14 * s, d.durationUs)
        assertEquals(10 * s, d.texts[0].startUs)
        // The speed stays between a quarter and four times.
        assertEquals(4f, p.update(0) { it.copy(speed = 99f) }.pieces[0].speed, 0f)
        assertEquals(0.25f, p.update(0) { it.copy(speed = 0f) }.pieces[0].speed, 0f)
    }

    @Test
    fun textsAndSoundsAreCutOffAtTheEndAndDroppedWhenNothingIsLeft() {
        val p = project().addText("a", 8 * s, 5 * s).addAudio("u", "x", 30 * s, 9 * s)
        assertEquals(2 * s, p.texts[0].durationUs)
        assertEquals(1 * s, p.audios[0].sourceUs)
        val shorter = p.splitAt(8 * s).delete(1)
        assertTrue(shorter.texts.isEmpty() && shorter.audios.isEmpty())
    }

    @Test
    fun locateStaysInsideTheVideo() {
        val p = project().splitAt(5 * s)
        assertEquals(0 to 0L, p.locate(-5 * s))
        assertEquals(1 to 2 * s, p.locate(7 * s))
        assertEquals(1 to 5 * s, p.locate(99 * s))
    }

    @Test
    fun theProjectIsWrittenAndReadBackWithEverything() {
        val p = project().splitAt(4 * s).update(1) { it.copy(speed = 2f, volume = 0.3f, voice = 0.5f, ambient = 0.2f, adjust = Adjust(0.1f, -0.2f, 0.3f, 0.4f, -0.5f, 0.6f, -0.7f, 0.8f), crop = Crop(0.1f, 0.2f, 0.9f, 0.8f)) }
            .addText("hello", 1 * s, 2 * s).addAudio("content://x/1", "song.mp3", 3 * s, 2 * s).copy(split = true)
        val back = VideoProject.decode(p.encode())
        assertEquals(p, back)
    }

    @Test
    fun badTextGivesNoProject() {
        assertNull(VideoProject.decode("nope"))
        assertNull(VideoProject.decode("{}"))
        val bad = project().encode().replace("\"e\":10000000", "\"e\":99000000")
        assertNull(VideoProject.decode(bad))
    }

    @Test
    fun aCropStaysInsideThePictureAndNeverVanishes() {
        val c = Crop(-1f, 0.5f, 0.5f, 2f).clamped()
        assertTrue(c.left >= 0f && c.right <= 1f && c.top >= 0f && c.bottom <= 1f)
        assertTrue(Crop(0.5f, 0.5f, 0.5f, 0.5f).clamped().width >= Crop.MIN)
        assertTrue(Crop().full && Adjust().neutral && !Adjust(brightness = 0.1f).neutral)
    }

    private fun assertEquals(a: Any?, b: Any?) = org.junit.Assert.assertEquals(a, b)
    private fun assertEquals(a: Float, b: Float, d: Float) = org.junit.Assert.assertEquals(a, b, d)
}
