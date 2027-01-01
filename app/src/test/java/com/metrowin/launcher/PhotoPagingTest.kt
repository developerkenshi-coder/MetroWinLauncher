package com.metrowin.launcher

import android.database.MatrixCursor
import android.provider.MediaStore
import com.metrowin.launcher.photos.Granularity
import com.metrowin.launcher.photos.HubAlbum
import com.metrowin.launcher.photos.HubAlbums
import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoCategory
import com.metrowin.launcher.photos.PhotoPaging
import com.metrowin.launcher.photos.PhotoReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** How many pictures the hub holds, how they are read in pieces, and that a very big library is worked out fast. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhotoPagingTest {
    @Test
    fun theCapFollowsTheMemoryOfThePhoneAndTheChoiceOfTheUserWins() {
        assertEquals(3_000, PhotoPaging.cap(0, 512, lowRam = true))
        assertEquals(3_000, PhotoPaging.cap(0, 96, lowRam = false))
        assertEquals(8_000, PhotoPaging.cap(0, 160, lowRam = false))
        assertEquals(15_000, PhotoPaging.cap(0, 224, lowRam = false))
        assertEquals(30_000, PhotoPaging.cap(0, 320, lowRam = false))
        assertEquals(60_000, PhotoPaging.cap(0, 512, lowRam = false))
        assertEquals(15_000, PhotoPaging.cap(15_000, 96, lowRam = true))
    }

    @Test
    fun theLibraryIsReadInGrowingPiecesThatEndExactlyAtTheCap() {
        for (cap in listOf(300, 600, 3_000, 15_000, 60_000)) {
            var loaded = 0
            var pieces = 0
            val sizes = ArrayList<Int>()
            while (true) {
                val n = PhotoPaging.nextPage(loaded, cap)
                if (n == 0) break
                sizes += n
                loaded += n
                pieces++
                assertTrue("never past the cap", loaded <= cap)
            }
            assertEquals(cap, loaded)
            assertEquals("the first piece is the small one", minOf(PhotoPaging.FIRST, cap), sizes.first())
            assertTrue("a sixty thousand library comes in a few dozen pieces, not hundreds", pieces < 20)
        }
        assertEquals(0, PhotoPaging.nextPage(500, 500))
    }

    @Test
    fun aChangeOfTheGalleryReadsAgainWhatIsHeldAndAGrownCapReadsToTheNewCap() {
        assertEquals(15_000, PhotoPaging.target(0, 15_000, capGrew = false))
        assertEquals(4_000, PhotoPaging.target(4_000, 15_000, capGrew = false))
        assertEquals(600, PhotoPaging.target(100, 15_000, capGrew = false))
        assertEquals(15_000, PhotoPaging.target(4_000, 15_000, capGrew = true))
        assertEquals(1_000, PhotoPaging.target(4_000, 1_000, capGrew = false))
    }

    @Test
    fun theWordsThatRepeatAreKeptOnce() {
        val columns = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME, MediaStore.Images.Media.MIME_TYPE)
        val cursor = MatrixCursor(columns)
        repeat(3) { cursor.addRow(arrayOf<Any>(it + 1L, String("Camera".toCharArray()), String("image/jpeg".toCharArray()))) }
        val photos = PhotoReader.parse(cursor)
        assertSame(photos[0].album, photos[1].album)
        assertSame(photos[1].album, photos[2].album)
        assertSame(photos[0].mime, photos[2].mime)
    }

    @Test
    fun aHugeLibraryHasItsPagesWorkedOutInTheBlinkOfAnEye() {
        val folders = listOf("DCIM/Camera/", "Pictures/Screenshots/", "Pictures/WhatsApp/", "Movies/Clips/", "Pictures/Trip/")
        val base = LocalDate.of(2026, 6, 1).toEpochDay() * 86_400_000L
        val photos = List(60_000) { i ->
            val folder = folders[i % folders.size]
            Photo(
                i + 1L, folder.trim('/').substringAfterLast('/'), base - i * 600_000L, i % 17 == 0, "external_primary", 100, 100, 1000L + i, if (i % 9 == 0) "video/mp4" else "image/jpeg", 0, i % 9 == 0,
                0, (i % folders.size) + 1L, folder, "f$i.jpg",
            )
        }
        val albums = listOf(HubAlbum("a", "Trip", follows = setOf(com.metrowin.launcher.photos.Folders.key(photos[4]))), HubAlbums.add(HubAlbum("c", "Receipts", com.metrowin.launcher.photos.AlbumKind.Category), photos.take(500)))
        // The lists of every page, with a search that narrows them: the first run warms the machine, the second is the one that counts.
        fun run() = com.metrowin.launcher.photos.derive(photos, setOf("external_primary:pictures/trip"), albums, PhotoCategory.All, "", LocalDate.of(2026, 6, 1), true, true, true, Granularity.Day) { it.toString() }
        run()
        val began = System.nanoTime()
        val derived = run()
        val millis = (System.nanoTime() - began) / 1_000_000
        assertTrue("sixty thousand pictures: ${millis} ms", millis < 3_000)
        assertTrue(derived.shown.isNotEmpty() && derived.sections.isNotEmpty() && derived.folders.isNotEmpty())
        assertEquals("the folder left out is gone", false, derived.folders.any { it.name == "Trip" })
    }
}
