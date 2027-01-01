package com.metrowin.launcher

import com.metrowin.launcher.photos.PerceptualHash
import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.Places
import com.metrowin.launcher.photos.ScanRecord
import com.metrowin.launcher.photos.ScanResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The look of a picture as a number, the groups of similar pictures, and the places. */
class PhotoScanTest {
    private fun grey(seed: Int) = IntArray(72).also { g -> val r = Random(seed); for (i in g.indices) g[i] = r.nextInt(256) }

    @Test
    fun theHashSaysWhichPixelsAreBrighterThanTheOneBesideThem() {
        val rising = IntArray(72) { it % 9 * 10 }
        assertEquals("every pixel is darker than the next: no bit", 0L, PerceptualHash.dhash(rising))
        val falling = IntArray(72) { 100 - it % 9 * 10 }
        assertEquals("every pixel is brighter than the next: all 64 bits", -1L, PerceptualHash.dhash(falling))
        assertEquals(64, PerceptualHash.distance(0L, -1L))
    }

    @Test
    fun aLittleNoiseChangesFewBitsAndAnotherSceneChangesAboutHalf() {
        val a = grey(1)
        val noisy = a.copyOf().also { for (i in 0 until 72 step 9) it[i] = (it[i] + 3).coerceAtMost(255) }
        val other = grey(2)
        assertTrue(PerceptualHash.distance(PerceptualHash.dhash(a), PerceptualHash.dhash(noisy)) <= 8)
        assertTrue(PerceptualHash.distance(PerceptualHash.dhash(a), PerceptualHash.dhash(other)) > 16)
    }

    @Test
    fun similarPicturesAreGroupedAndFlatOnesAreLeftOut() {
        val base = 0x5A5A_1234_ABCD_9876L
        val hashes = mapOf(
            1L to base, 2L to (base xor 0b101L), 3L to (base xor (1L shl 40)), // within five bits of each other
            4L to 0x0123_4567_89AB_CDEFL, // another scene
            5L to 0L, 6L to 0L, 7L to -1L, 8L to -1L, // flat pictures: no look, no group
            9L to (base xor 0b11111_00000_11111L).let { it xor (1L shl 50) }, // too far: eight bits
        )
        val groups = PerceptualHash.groups(hashes).map { it.sorted() }
        assertEquals(listOf(listOf(1L, 2L, 3L)), groups)
    }

    @Test
    fun theGroupingOfALargeLibraryIsFast() {
        val random = Random(7)
        val hashes = HashMap<Long, Long>()
        repeat(40_000) { hashes[it.toLong() + 1] = random.nextLong() }
        // Ten scenes shot twice, in the middle of the others.
        for (i in 0 until 10) hashes[100_000L + i] = hashes.getValue(i + 1L) xor 0b11L
        val began = System.nanoTime()
        val groups = PerceptualHash.groups(hashes)
        val millis = (System.nanoTime() - began) / 1_000_000
        assertTrue("forty thousand hashes: $millis ms", millis < 5_000)
        assertEquals(10, groups.count { g -> g.any { it >= 100_000L } && g.size == 2 })
    }

    private fun photo(id: Long, at: Long = id) = Photo(id, "Camera", at, false, "v", 10, 10, 1, "image/jpeg", id)

    @Test
    fun placesAreSquaresOfTheMapWithTheBusiestFirstAndNewestPicturesFirst() {
        val milan = listOf(photo(1) to (45.4642 to 9.1900), photo(2) to (45.4701 to 9.1912), photo(3) to (45.4650 to 9.1850))
        val rome = listOf(photo(4) to (41.9028 to 12.4964))
        val places = Places.group(rome + milan)
        assertEquals(2, places.size)
        assertEquals(listOf(3L, 2L, 1L), places.first().photos.map { it.id })
        assertTrue(places.first().lat in 45.4..45.5 && places.first().lon in 9.1..9.2)
        assertEquals(listOf(4L), places.last().photos.map { it.id })
    }

    @Test
    fun theResultOfAScanOnlyHoldsPicturesThatAreStillThere() {
        val photos = listOf(photo(1), photo(2), photo(3))
        val base = 0x5A5A_1234_ABCD_9876L
        val records = mapOf(
            1L to ScanRecord(1, 1, base, 45.0, 9.0), 2L to ScanRecord(2, 2, base xor 1, Double.NaN, Double.NaN),
            99L to ScanRecord(99, 1, base, 10.0, 10.0), // a picture that was deleted
            3L to ScanRecord(3, 3, 0L, Double.NaN, Double.NaN), // could not be read
        )
        val result = ScanResult.of(photos, records)
        assertEquals(listOf(listOf(2L, 1L)), result.similar.map { g -> g.map { it.id } })
        assertEquals(listOf(listOf(1L)), result.places.map { p -> p.photos.map { it.id } })
    }
}

class PhotoColorsTest {
    private fun px(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @org.junit.Test
    fun hueAndBrightnessGiveTheName() {
        val names = com.metrowin.launcher.photos.PhotoColors.NAMES
        fun name(r: Int, g: Int, b: Int) = names[com.metrowin.launcher.photos.PhotoColors.of(px(r, g, b))]
        org.junit.Assert.assertEquals("red", name(220, 30, 30))
        org.junit.Assert.assertEquals("green", name(30, 200, 60))
        org.junit.Assert.assertEquals("blue", name(30, 60, 220))
        org.junit.Assert.assertEquals("yellow", name(240, 230, 30))
        org.junit.Assert.assertEquals("black", name(10, 10, 12))
        org.junit.Assert.assertEquals("white", name(250, 250, 250))
        org.junit.Assert.assertEquals("grey", name(128, 128, 128))
        org.junit.Assert.assertEquals("brown", name(120, 70, 30))
    }

    @org.junit.Test
    fun theCommonestColourWins() {
        val sky = IntArray(72) { if (it < 50) px(30, 60, 220) else px(250, 250, 250) }
        org.junit.Assert.assertEquals("blue", com.metrowin.launcher.photos.PhotoColors.NAMES[com.metrowin.launcher.photos.PhotoColors.of(sky)])
        org.junit.Assert.assertEquals(com.metrowin.launcher.photos.PhotoColors.NONE, com.metrowin.launcher.photos.PhotoColors.of(IntArray(0)))
    }

    @org.junit.Test
    fun searchFindsAPictureByTheWordsOfItsColour() {
        val a = com.metrowin.launcher.photos.Photo(1, "Camera", 0L, false)
        val b = com.metrowin.launcher.photos.Photo(2, "Camera", 0L, false)
        val found = com.metrowin.launcher.photos.PhotoLibrary.search(listOf(a, b), "rosso", { "" }, colors = mapOf(1L to "red rosso", 2L to "blue blu"))
        org.junit.Assert.assertEquals(listOf(1L), found.map { it.id })
    }
}
