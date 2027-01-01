package com.metrowin.launcher

import com.metrowin.launcher.photos.AlbumFolders
import com.metrowin.launcher.photos.AlbumKind
import com.metrowin.launcher.photos.HubAlbum
import com.metrowin.launcher.photos.HubAlbums
import com.metrowin.launcher.photos.Photo
import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumFoldersTest {
    private fun photo(id: Long, path: String) = Photo(id = id, album = "a", takenAt = id, favorite = false, path = path, volume = "external_primary", name = "$id.jpg")
    private val camera = photo(1, "DCIM/Camera/")
    private val sea = photo(2, "Pictures/Sea/")

    @Test
    fun aMemberMovesOnceAndIsCopiedForASecondAlbum() {
        val one = HubAlbums.add(HubAlbum("1", "Sea"), listOf(camera))
        val two = HubAlbums.add(HubAlbum("2", "Best: of"), listOf(camera))
        val plan = AlbumFolders.plan(listOf(one, two), listOf(camera))
        assertEquals(listOf("Pictures/Sea/" to false, "Pictures/Best_ of/" to true), plan.map { it.dir to it.copy })
    }

    @Test
    fun whatIsInTheFolderStaysAndCategoriesAreLeftAlone() {
        val done = HubAlbums.add(HubAlbum("1", "Sea", follows = setOf("external_primary:pictures/sea")), listOf(sea))
        val category = HubAlbums.add(HubAlbum("2", "Receipts", AlbumKind.Category), listOf(camera))
        assertEquals(0, AlbumFolders.plan(listOf(done, category), listOf(sea, camera)).size)
    }

    @Test
    fun onlyTheFoldersOfTheHubAreOwnAndAnotherAlbumsFileIsNotTaken() {
        val imported = HubAlbum("1", "Sea", follows = setOf("external_primary:dcim/camera", "external_primary:pictures/sea"))
        assertEquals(setOf("external_primary:pictures/sea"), AlbumFolders.own(imported))
        val other = HubAlbums.add(HubAlbum("2", "Trip"), listOf(sea))
        assertEquals(true, AlbumFolders.plan(listOf(imported, other), listOf(sea)).single().copy)
    }
}
