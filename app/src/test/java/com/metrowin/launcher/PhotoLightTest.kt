package com.metrowin.launcher

import com.metrowin.launcher.photos.Album
import com.metrowin.launcher.photos.AlbumSort
import com.metrowin.launcher.photos.AlbumSorts
import com.metrowin.launcher.photos.HubAlbum
import com.metrowin.launcher.photos.HubCodec
import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoLibrary
import com.metrowin.launcher.photos.ShareQuality
import com.metrowin.launcher.photos.TrashEntry
import com.metrowin.launcher.photos.TrashPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The small things of the hub: the order of the albums, the cover, the words a search finds, the notice of the trash, the size of what is shared. */
class PhotoLightTest {
    private val day = 86_400_000L
    private fun photo(id: Long, album: String, at: Long, video: Boolean = false, mime: String = "image/jpeg", name: String = "p$id.jpg") =
        Photo(id, album, at, false, "v", 10, 10, 1, mime, 0, video, 0, 0, "", name)

    private fun album(name: String, vararg photos: Photo) = Album("v/$name", name, "v", photos.sortedByDescending { it.takenAt })

    @Test
    fun foldersAreOrderedByNameRecentOrSizeWithTheCameraFirstWhenAsked() {
        val camera = album("Camera", photo(1, "Camera", 100))
        val trip = album("Trip", photo(2, "Trip", 900), photo(3, "Trip", 800), photo(4, "Trip", 700))
        val old = album("Alpha", photo(5, "Alpha", 10), photo(6, "Alpha", 20))
        val all = listOf(old, camera, trip)
        assertEquals(listOf("Alpha", "Camera", "Trip"), AlbumSorts.folders(all, AlbumSort.Name, false).map { it.name })
        assertEquals(listOf("Trip", "Camera", "Alpha"), AlbumSorts.folders(all, AlbumSort.Recent, false).map { it.name })
        assertEquals(listOf("Trip", "Alpha", "Camera"), AlbumSorts.folders(all, AlbumSort.Size, false).map { it.name })
        assertEquals("the camera leads in any order", "Camera", AlbumSorts.folders(all, AlbumSort.Size, true).first().name)
        assertEquals(listOf("Camera", "Trip", "Alpha"), AlbumSorts.folders(all, AlbumSort.Recent, true).map { it.name })
    }

    @Test
    fun theAlbumsOfTheHubFollowTheSameOrders() {
        val a = HubAlbum("a", "Zed", created = 1)
        val b = HubAlbum("b", "alpha", created = 2)
        val c = HubAlbum("c", "Mid", created = 3)
        val photos = mapOf("a" to listOf(photo(1, "x", 500), photo(2, "x", 400)), "b" to listOf(photo(3, "x", 900)), "c" to emptyList())
        assertEquals(listOf("alpha", "Mid", "Zed"), AlbumSorts.hub(listOf(a, b, c), photos, AlbumSort.Name).map { it.name })
        assertEquals(listOf("alpha", "Zed", "Mid"), AlbumSorts.hub(listOf(a, b, c), photos, AlbumSort.Recent).map { it.name }.let { listOf(it[0], it[1], it[2]) }.also { assertEquals("Mid", it.last()) })
        assertEquals(listOf("Zed", "alpha", "Mid"), AlbumSorts.hub(listOf(a, b, c), photos, AlbumSort.Size).map { it.name })
    }

    @Test
    fun theCoverTheUserChoseGoesFirstAndAMissingOneChangesNothing() {
        val list = listOf(photo(1, "x", 30), photo(2, "x", 20), photo(3, "x", 10))
        assertEquals(listOf(2L, 1L, 3L), AlbumSorts.coverFirst(list, 2).map { it.id })
        assertEquals(list, AlbumSorts.coverFirst(list, 99))
        assertEquals(list, AlbumSorts.coverFirst(list, 0))
        val kept = HubCodec.decode(HubCodec.encode(listOf(HubAlbum("a", "A", cover = -7)), emptySet())).first.single()
        assertEquals(-7L, kept.cover)
    }

    @Test
    fun aSearchFindsTheKindOfPictureAndTheNameOfTheFile() {
        val all = listOf(
            photo(1, "Camera", 1_800_000_000_000L, name = "IMG_2041.jpg"), photo(2, "Camera", 1_800_000_000_000L, video = true, mime = "video/mp4", name = "clip.mp4"),
            photo(3, "Camera", 1_800_000_000_000L, mime = "image/gif", name = "funny.gif"),
        )
        fun find(q: String) = PhotoLibrary.search(all, q, { "m$it" }).map { it.id }
        assertEquals(listOf(2L), find("video"))
        assertEquals(listOf(3L), find("gif"))
        assertEquals(listOf(1L), find("img_2041"))
        assertEquals(listOf(1L), find("photo"))
        assertEquals(listOf(1L, 2L, 3L), find("camera"))
    }

    private fun entry(id: String, deletedAt: Long, pending: Boolean = false) = TrashEntry(id, "$id.jpg", "image/jpeg", "", "", 1, deletedAt, 1, false, pending = pending)

    @Test
    fun theTrashNoticeSpeaksOfWhatGoesWithinThreeDaysAndOnlyOfThat() {
        val now = 100 * day
        val soon = entry("soon", now - 28 * day)
        val later = entry("later", now - 10 * day)
        val gone = entry("gone", now - 31 * day)
        val waiting = entry("waiting", now - 29 * day, pending = true)
        assertEquals(listOf(soon), TrashPolicy.expiring(listOf(soon, later, gone, waiting), now))
        assertEquals(listOf(soon, entry("edge", now - 27 * day)).map { it.id }, TrashPolicy.expiring(listOf(soon, entry("edge", now - 27 * day)), now).map { it.id })
        assertTrue(TrashPolicy.expiring(listOf(later), now).isEmpty())
    }

    @Test
    fun theSizesOfASharedPictureAreOriginalMediumAndSmall() {
        assertEquals(0, ShareQuality.Original.maxSide)
        assertEquals(2048, ShareQuality.Medium.maxSide)
        assertEquals(1024, ShareQuality.Small.maxSide)
        assertTrue(ShareQuality.entries.zipWithNext().all { (a, b) -> a.jpeg >= b.jpeg })
    }

    private fun shot(id: Long, at: Long, bytes: Long = 1, video: Boolean = false, path: String = "Pictures/Screenshots/", album: String = "Screenshots") =
        Photo(id, album, at, false, "v", 100, 100, bytes, if (video) "video/mp4" else "image/png", 0, video, 0, 7, path, "f$id")

    @Test
    fun theCleanupFindsOldScreenshotsBigVideosAndTheExtraCopies() {
        val now = 100 * day
        val oldShot = shot(1, now - 40 * day, 500)
        val newShot = shot(2, now - 2 * day, 500)
        val camera = shot(3, now - 90 * day, 500, path = "DCIM/Camera/", album = "Camera")
        val big = shot(4, now - 5 * day, 200L * 1024 * 1024, video = true, path = "Movies/", album = "Movies")
        val small = shot(5, now - 5 * day, 10L * 1024 * 1024, video = true, path = "Movies/", album = "Movies")
        val first = Photo(6, "Camera", now - 50 * day, false, "v", 40, 30, 777, "image/jpeg", 0, false, 0, 9, "DCIM/Camera/", "a.jpg")
        val copy = first.copy(id = 7, name = "a (1).jpg", modified = 0)
        val report = com.metrowin.launcher.photos.PhotoCleanup.report(listOf(oldShot, newShot, camera, big, small, first, copy), now)
        assertEquals(listOf(oldShot), report.shots.photos)
        assertEquals(listOf(big), report.videos.photos)
        assertEquals("the pictures are the same file: one stays", 1, report.copies.photos.size)
        assertEquals(500L, report.shots.bytes)
    }

    @Test
    fun aSmartAlbumListsWhatItsRulesMatchAndKeepsItsRulesInTheFile() {
        val now = 100 * day
        val photos = listOf(
            shot(1, now - 1 * day, 5), shot(2, now - 40 * day, 5), shot(3, now - 1 * day, 50L * 1024 * 1024, video = true, path = "Movies/", album = "Movies"),
            shot(4, now - 2 * day, 5, path = "DCIM/Camera/", album = "Camera"),
        )
        val sources = com.metrowin.launcher.photos.SmartRules.sourcesOf(photos)
        fun ids(rule: com.metrowin.launcher.photos.SmartRule) = com.metrowin.launcher.photos.SmartRules.photos(rule, photos, now, sources).map { it.id }
        assertEquals(listOf(1L), ids(com.metrowin.launcher.photos.SmartRule(source = com.metrowin.launcher.photos.SmartRules.SCREENSHOTS, days = 7)))
        assertEquals(listOf(1L, 2L), ids(com.metrowin.launcher.photos.SmartRule(source = com.metrowin.launcher.photos.SmartRules.SCREENSHOTS)).sorted())
        assertEquals(listOf(3L), ids(com.metrowin.launcher.photos.SmartRule(category = com.metrowin.launcher.photos.PhotoCategory.Videos, minMb = 10)))
        assertEquals(listOf(4L), ids(com.metrowin.launcher.photos.SmartRule(source = com.metrowin.launcher.photos.SmartRules.CAMERA)))
        assertEquals(4, ids(com.metrowin.launcher.photos.SmartRule()).size)
        val rule = com.metrowin.launcher.photos.SmartRule(com.metrowin.launcher.photos.PhotoCategory.Videos, "camera", 30, 100)
        val back = HubCodec.decode(HubCodec.encode(listOf(HubAlbum("s", "Clips", smart = rule)), emptySet())).first.single()
        assertEquals(rule, back.smart)
        assertEquals(null, HubCodec.decode(HubCodec.encode(listOf(HubAlbum("p", "Plain")), emptySet())).first.single().smart)
    }
}
