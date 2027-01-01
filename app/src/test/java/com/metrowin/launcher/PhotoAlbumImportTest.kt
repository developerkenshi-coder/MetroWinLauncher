package com.metrowin.launcher

import com.metrowin.launcher.photos.AlbumKind
import com.metrowin.launcher.photos.Folders
import com.metrowin.launcher.photos.HubAlbum
import com.metrowin.launcher.photos.HubAlbums
import com.metrowin.launcher.photos.HubCodec
import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoCategory
import com.metrowin.launcher.photos.PhotoLibrary
import com.metrowin.launcher.photos.SourceApps
import com.metrowin.launcher.photos.SourceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The grouping of MediaStore folders into albums, the name of the app behind a folder, the import without doubles, and how an album follows its folder. */
class PhotoAlbumImportTest {
    private var next = 1L
    private fun photo(path: String, name: String = "p${next}.jpg", album: String = path.trim('/').substringAfterLast('/'), at: Long = next * 1000, video: Boolean = false,
                      volume: String = "external_primary", owner: String = "", mime: String = "image/jpeg", bytes: Long = 100, bucket: Long = 0) =
        Photo(next++, album, at, false, volume, 10, 10, bytes, if (video) "video/mp4" else mime, 0, video, 0, bucket, path, name, owner)

    @Test
    fun foldersAreGroupedByStorageAndPathNotByName() {
        val photos = listOf(
            photo("DCIM/Camera/"), photo("DCIM/Camera/"), photo("Pictures/Camera/"), photo("DCIM/Camera/", volume = "1234-ABCD"), photo("Movies/Camera/", video = true),
        )
        val folders = Folders.list(photos)
        assertEquals(4, folders.size)
        assertEquals(2, folders.first { it.key == "external_primary:dcim/camera" }.images)
        assertEquals(1, folders.first { it.key == "external_primary:movies/camera" }.videos)
        assertEquals("a path with or without its last slash is the same folder", Folders.key(photo("dcim/camera")), Folders.key(photo("DCIM/Camera/")))
    }

    @Test
    fun aPhoneThatDoesNotTellThePathUsesTheNumberOfTheFolder() {
        val a = photo("", album = "Trip", bucket = 77)
        val b = photo("", album = "Trip", bucket = 78)
        assertTrue(Folders.key(a) != Folders.key(b))
        assertEquals(Folders.key(a), Folders.key(photo("", album = "Other name", bucket = 77)))
    }

    @Test
    fun theFolderKnowsItsCoverItsCountsAndItsSize() {
        val old = photo("Pictures/Trip/", at = 10, bytes = 40)
        val new = photo("Pictures/Trip/", at = 99, bytes = 60)
        val clip = photo("Pictures/Trip/", at = 50, video = true, bytes = 900)
        val folder = Folders.list(listOf(old, new, clip)).single()
        assertEquals(new, folder.cover)
        assertEquals(2, folder.images); assertEquals(1, folder.videos); assertEquals(3, folder.count)
        assertEquals(1000L, folder.bytes)
        assertEquals("Trip", folder.name)
    }

    @Test
    fun theCameraFolderComesFirstThenTheRestByName() {
        val folders = Folders.list(listOf(photo("Pictures/Zed/"), photo("Pictures/Alpha/"), photo("DCIM/Camera/")))
        assertEquals(listOf("Camera", "Alpha", "Zed"), folders.map { it.name })
    }

    @Test
    fun theAppBehindAFolderIsNamedFromItsPathItsOwnerOrItsWords() {
        fun of(path: String, name: String = "", owner: String = "") = SourceApps.of(path, name.ifEmpty { path.trim('/').substringAfterLast('/') }, owner)
        assertEquals(SourceInfo(SourceInfo.Kind.App, "WhatsApp"), of("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"))
        assertEquals(SourceInfo(SourceInfo.Kind.App, "Instagram"), of("Pictures/Instagram/"))
        assertEquals(SourceInfo(SourceInfo.Kind.App, "Telegram"), of("Telegram/Telegram Images/"))
        assertEquals(SourceInfo(SourceInfo.Kind.App, "Google Photos"), of("Pictures/Google Photos/"))
        assertEquals(SourceInfo(SourceInfo.Kind.Camera), of("DCIM/Camera/"))
        assertEquals(SourceInfo(SourceInfo.Kind.Camera, "Pixel Camera"), of("DCIM/Camera/", owner = "com.google.android.GoogleCamera"))
        assertEquals(SourceInfo(SourceInfo.Kind.Screenshots), of("Pictures/Screenshots/"))
        assertEquals(SourceInfo(SourceInfo.Kind.Screenshots), of("DCIM/Screenshots/"))
        assertEquals(SourceInfo(SourceInfo.Kind.Downloads), of("Download/"))
        assertEquals(SourceInfo(SourceInfo.Kind.App, "Samsung Gallery"), of("Pictures/Edited/", owner = "com.sec.android.gallery3d"))
        assertEquals(SourceInfo(SourceInfo.Kind.App, "Xiaomi Gallery"), of("MIUI/Gallery/cloud/", owner = "com.miui.gallery"))
        assertEquals(SourceInfo(SourceInfo.Kind.Other), of("Pictures/Holiday 2025/"))
        assertNull("an unknown folder names no app", of("Pictures/Holiday 2025/").app)
    }

    @Test
    fun theOwnerOfTheFilesIsTakenFromTheFirstPictureThatTellsIt() {
        val folders = Folders.list(listOf(photo("Pictures/Edited/"), photo("Pictures/Edited/", owner = "com.oneplus.gallery")))
        assertEquals("OnePlus Gallery", folders.single().source.app)
    }

    @Test
    fun importMakesOneAlbumPerChosenFolderNamedLikeItAndFollowingIt() {
        val folders = Folders.list(listOf(photo("DCIM/Camera/"), photo("Pictures/Trip/"), photo("Pictures/Other/")))
        var n = 0
        val result = HubAlbums.import(emptyList(), folders.filter { it.name != "Other" }, 5) { "id${n++}" }
        assertEquals(listOf("Camera", "Trip"), result.albums.map { it.name })
        assertEquals(setOf(folders.first { it.name == "Trip" }.key), result.albums.first { it.name == "Trip" }.follows)
        assertEquals(2, result.created.size)
        assertTrue(result.skipped.isEmpty())
    }

    @Test
    fun theSameFolderImportedTwiceMakesNoSecondAlbum() {
        val folders = Folders.list(listOf(photo("DCIM/Camera/"), photo("Pictures/Trip/")))
        var n = 0
        val first = HubAlbums.import(emptyList(), folders, 1) { "id${n++}" }
        val again = HubAlbums.import(first.albums, folders, 2) { "id${n++}" }
        assertEquals(first.albums, again.albums)
        assertTrue(again.created.isEmpty())
        assertEquals(listOf("Camera", "Trip"), again.skipped)
        // And twice in the same choice.
        val twice = HubAlbums.import(emptyList(), listOf(folders[0], folders[0]), 1) { "id${n++}" }
        assertEquals(1, twice.albums.size)
    }

    @Test
    fun anAlbumOfTheSameNameGetsANumberAndNoNameIsEmpty() {
        val taken = listOf(HubAlbum("a", "Trip"))
        assertEquals("trip (2)", HubAlbums.uniqueName("trip", taken.map { it.name }))
        assertEquals("Trip (3)", HubAlbums.uniqueName("Trip", listOf("Trip", "trip (2)")))
        assertEquals("Album", HubAlbums.uniqueName("   ", emptyList()))
        val folders = Folders.list(listOf(photo("Pictures/Trip/")))
        assertEquals("Trip (2)", HubAlbums.import(taken, folders, 0) { "x" }.created.single().name)
    }

    @Test
    fun anImportedAlbumFollowsItsFolderAsPicturesComeAndGo() {
        val a = photo("Pictures/Trip/", at = 10)
        val b = photo("Pictures/Trip/", at = 20)
        val other = photo("Pictures/Other/", at = 30)
        val album = HubAlbums.import(emptyList(), Folders.list(listOf(a, b, other)).filter { it.name == "Trip" }, 0) { "i" }.created.single()
        assertEquals(listOf(b, a), HubAlbums.photos(album, listOf(a, b, other)))
        val c = photo("Pictures/Trip/", at = 40)
        assertEquals("a new picture of the folder is in the album", listOf(c, b, a), HubAlbums.photos(album, listOf(a, b, other, c)))
        assertEquals("a deleted one is gone from it", listOf(b), HubAlbums.photos(album, listOf(b, other)))
    }

    @Test
    fun aPictureTakenOutOfAnImportedAlbumIsHiddenNotDeletedAndComesBackWhenAddedAgain() {
        val a = photo("Pictures/Trip/", at = 10)
        val b = photo("Pictures/Trip/", at = 20)
        val album = HubAlbums.import(emptyList(), Folders.list(listOf(a, b)), 0) { "i" }.created.single()
        val without = HubAlbums.remove(album, listOf(a))
        assertEquals(listOf(b), HubAlbums.photos(without, listOf(a, b)))
        assertEquals(listOf(b, a), HubAlbums.photos(HubAlbums.add(without, listOf(a)), listOf(a, b)))
    }

    @Test
    fun membersAreAddedOnceAndRemovedByHand() {
        val a = photo("Pictures/One/"); val b = photo("Pictures/Two/")
        var album = HubAlbum("m", "Mine")
        album = HubAlbums.add(album, listOf(a, b, a))
        album = HubAlbums.add(album, listOf(a))
        assertEquals(2, album.members.size)
        assertEquals(setOf(a, b), HubAlbums.photos(album, listOf(a, b)).toSet())
        album = HubAlbums.remove(album, listOf(a))
        assertEquals(listOf(b), HubAlbums.photos(album, listOf(a, b)))
        assertTrue("taking out of a plain album hides nothing", album.hidden.isEmpty())
    }

    @Test
    fun aMemberThatMediaStoreNumbersAgainIsFoundByItsPathAndTheReferenceFollows() {
        val old = photo("Pictures/Trip/", name = "a.jpg")
        val album = HubAlbums.add(HubAlbum("m", "Mine"), listOf(old))
        val back = old.copy(id = 900)
        assertEquals(listOf(back), HubAlbums.photos(album, listOf(back)))
        assertEquals(900L, HubAlbums.reconcile(album, listOf(back)).members.single().key)
        // Another picture that took the old number is not taken for it.
        val stranger = photo("Pictures/Else/", name = "z.jpg").copy(id = old.id)
        assertTrue(HubAlbums.photos(album, listOf(stranger)).isEmpty())
        // A member not found stays, for the card that is out or the trash that gives it back.
        assertEquals(album, HubAlbums.reconcile(album, emptyList()))
    }

    @Test
    fun aMemberMovedToAnotherFolderOrRenamedByAGalleryAppIsStillInTheAlbum() {
        val old = photo("Pictures/Trip/", name = "a.jpg")
        val album = HubAlbums.add(HubAlbum("m", "Mine"), listOf(old))
        val moved = old.copy(path = "Pictures/Moved/")
        val renamed = old.copy(name = "b.jpg")
        assertEquals(listOf(moved), HubAlbums.photos(album, listOf(moved)))
        assertEquals(listOf(renamed), HubAlbums.photos(album, listOf(renamed)))
        assertEquals("the reference follows the picture", HubAlbums.pathOf(moved), HubAlbums.reconcile(album, listOf(moved)).members.single().path)
    }

    @Test
    fun picturesOfACategoryLeaveTheOtherPages() {
        val a = photo("Pictures/One/"); val b = photo("Pictures/Two/")
        val category = HubAlbums.add(HubAlbum("c", "Receipts", AlbumKind.Category), listOf(a))
        val album = HubAlbums.add(HubAlbum("m", "Mine"), listOf(b))
        assertEquals(setOf(a.key), HubAlbums.moved(listOf(category, album), listOf(a, b)))
    }

    @Test
    fun theAlbumsAreKeptInTextAndComeBackTheSame() {
        val a = photo("Pictures/One/", name = "a.jpg")
        val album = HubAlbums.add(HubAlbum("m", "Mine, with \"quotes\"", AlbumKind.Category, follows = setOf("x:pictures/one"), hidden = setOf(4L), created = 7), listOf(a))
        val (albums, excluded) = HubCodec.decode(HubCodec.encode(listOf(album), setOf("x:pictures/hidden")))
        assertEquals(listOf(album), albums)
        assertEquals(setOf("x:pictures/hidden"), excluded)
        assertEquals(emptyList<HubAlbum>() to emptySet<String>(), HubCodec.decode("not json"))
    }

    @Test
    fun excludedFoldersAndTheirSubfoldersAreNotScanned() {
        val cam = photo("DCIM/Camera/"); val shot = photo("Pictures/Screenshots/"); val deep = photo("Pictures/Screenshots/Old/")
        val excluded = setOf(Folders.key(shot))
        assertEquals(listOf(cam), Folders.visible(listOf(cam, shot, deep), excluded))
        assertFalse("a folder of the same start is no subfolder", Folders.excluded(photo("Pictures/Screenshots2/"), excluded))
        assertEquals(3, Folders.visible(listOf(cam, shot, deep), emptySet()).size)
    }

    @Test
    fun theCategoriesKeepOnlyPhotosVideosOrGifs() {
        val still = photo("A/"); val gif = photo("A/", mime = "image/gif"); val clip = photo("A/", video = true)
        val all = listOf(still, gif, clip)
        assertEquals(listOf(still), PhotoLibrary.only(all, PhotoCategory.Photos))
        assertEquals(listOf(clip), PhotoLibrary.only(all, PhotoCategory.Videos))
        assertEquals(listOf(gif), PhotoLibrary.only(all, PhotoCategory.Gifs))
        assertEquals(all, PhotoLibrary.only(all, PhotoCategory.All))
    }

    @Test
    fun aVideoAndAPictureOfTheSameNumberAreTwoThings() {
        val image = Photo(5, "A", 1, false)
        val clip = Photo(5, "A", 1, false, video = true)
        assertTrue(image.key != clip.key)
        assertEquals(5L, image.key)
    }
}
