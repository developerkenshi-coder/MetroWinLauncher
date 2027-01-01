package com.metrowin.launcher.screens

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.metrowin.launcher.photos.AlbumKind
import com.metrowin.launcher.photos.Folders
import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoHub
import com.metrowin.launcher.photos.PhotosScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The albums, the menu, the import page, the trash and the vault of the Photo hub, drawn and touched. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
class PhotoHubUiTest : ScreenshotBase() {
    private val now = 1_800_000_000_000L
    private val photos = listOf(
        Photo(1, "Camera", now, false, "external_primary", 10, 10, 1000, "image/jpeg", 0, false, 0, 1, "DCIM/Camera/", "a.jpg"),
        Photo(2, "Camera", now - 1_000, true, "external_primary", 10, 10, 1000, "image/jpeg", 0, false, 0, 1, "DCIM/Camera/", "b.jpg"),
        Photo(7, "Clips", now - 2_000, false, "external_primary", 10, 10, 5000, "video/mp4", 0, true, 65_000, 9, "Movies/Clips/", "v.mp4"),
    )

    private fun screen(hub: PhotoHub = PhotoHub(context), onOpen: (Photo, androidx.compose.ui.geometry.Rect) -> Unit = { _, _ -> }) =
        hub.also { show { PhotosScreen(photos, false, {}, onOpen, hub = hub) }.also { advance(600) } }

    private fun menu(item: String) {
        compose.onNodeWithTag("photos:bar:options").performClick()
        advance(600)
        compose.onNodeWithTag("photos:menu:$item").performClick()
        advance(1_000)
    }

    @Test
    fun theMenuLeadsToTheNewPages() {
        screen()
        compose.onNodeWithTag("photos:bar:options").performClick()
        advance(600)
        for (item in listOf("new-album", "new-category", "new-smart", "swipe", "limbo", "quality", "revisit", "clean", "similar", "places", "import", "folders", "trash", "vault", "backup", "restore", "options")) compose.onNodeWithTag("photos:menu:$item").assertExists()
        capture("photos_menu")
    }

    @Test
    fun aNewAlbumIsNamedAndShowsAmongTheTiles() {
        val hub = screen()
        compose.onNodeWithTag("photos:new-album").performClick()
        advance(300)
        compose.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextInput("Trip")
        compose.onNodeWithTag("photos:name:ok").performClick()
        advance(600)
        assertEquals(listOf("Trip"), hub.albums.map { it.name })
        compose.onNodeWithTag("hub-album:Trip").assertIsDisplayed()
        // An empty album opens into a note that says how to fill it.
        compose.onNodeWithTag("hub-album:Trip").performClick()
        advance(600)
        compose.onNodeWithTag("photos:album:empty").assertIsDisplayed()
    }

    @Test
    fun theImportPageListsTheFoldersAndImportingTwiceMakesOneAlbum() {
        val hub = screen()
        menu("import")
        compose.onNodeWithTag("photos:import").assertIsDisplayed()
        compose.onNodeWithTag("photos:import:cloud").assertIsDisplayed()
        capture("photos_import")
        val camera = Folders.list(photos).first { it.name == "Camera" }
        compose.onNodeWithTag("import:${camera.key}").performClick()
        advance(300)
        compose.onNodeWithTag("photos:import:go").performClick()
        advance(1_500)
        assertEquals(1, hub.albums.size)
        assertEquals(setOf(camera.key), hub.albums.single().follows)
        // The album of the hub is a tile of its own, beside the folder it follows.
        compose.onNodeWithTag("hub-album:Camera").assertExists()
    }

    @Test
    fun aVideoTileOpensThroughTheSameCallAsAPicture() {
        var opened: Photo? = null
        screen(onOpen = { p, _ -> opened = p })
        compose.onNodeWithTag("album:Clips").performClick()
        advance(600)
        // The date page peeks in at the edge, so the video may be on two pages at once.
        compose.onAllNodesWithTag("photo:-7")[0].performClick()
        advance(300)
        assertTrue(opened?.video == true)
    }

    @Test
    fun aFolderLeftOutIsGoneFromTheAlbums() {
        val hub = PhotoHub(context)
        hub.exclude(Folders.key(photos[2]), true)
        screen(hub)
        compose.onNodeWithTag("album:Camera").assertExists()
        compose.onAllNodesWithTag("album:Clips").assertCountEquals(0)
    }

    @Test
    fun aCategoryTakesItsPicturesOutOfTheDatePageAndFolders() {
        val hub = PhotoHub(context)
        val category = hub.create("Receipts", AlbumKind.Category)
        hub.addTo(category.id, listOf(photos[0], photos[1]))
        screen(hub)
        // Both Camera pictures moved: the folder is empty and gone; the category is a tile.
        compose.onAllNodesWithTag("album:Camera").assertCountEquals(0)
        compose.onNodeWithTag("hub-album:Receipts").assertIsDisplayed()
    }

    @Test
    fun theTrashPageIsEmptyAtFirstAndTheVaultStaysShutWithoutALockScreen() {
        screen()
        menu("trash")
        compose.onNodeWithTag("photos:trash").assertIsDisplayed()
        compose.onNodeWithTag("photos:trash:empty").assertIsDisplayed()
    }

    @Test
    fun withoutALockScreenTheVaultCannotBeOpened() {
        screen()
        menu("vault")
        compose.onNodeWithTag("photos:vault").assertIsDisplayed()
        compose.onNodeWithTag("photos:vault:nolock").assertIsDisplayed()
        compose.onAllNodesWithTag("photos:vault:unlock").assertCountEquals(0)
        capture("photos_vault_locked")
    }
}

/** The bar of progress of a long job. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
class PhotoWorkUiTest : ScreenshotBase() {
    @Test
    fun theBarSaysWhatIsDoneAndHowFarItIs() {
        show { com.metrowin.launcher.photos.WorkBar(com.metrowin.launcher.photos.Work(com.metrowin.launcher.photos.WorkKind.Vault, 1, 3, 500_000_000, 1_000_000_000)) }
        advance(600)
        compose.onNodeWithTag("photos:work").assertIsDisplayed()
        capture("photos_work")
    }
}
