package com.metrowin.launcher

import com.metrowin.launcher.data.GalleryApps
import com.metrowin.launcher.data.MetroCatalog
import com.metrowin.launcher.data.MiniApps
import com.metrowin.launcher.data.TileCodec
import com.metrowin.launcher.model.Tile
import com.metrowin.launcher.photos.PhotosActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Photos app is the hub; the gallery apps of the phone get the turning pictures on their tiles. */
class PhotosAppTest {
    @Test
    fun thePhotosAppIsTheHubAndNoGalleryOfThePhoneTakesItsPlace() {
        val stock = MetroCatalog.apps.single { it.id == "photos" }
        assertTrue("no gallery app is looked for", stock.targets.isEmpty())
        assertEquals(PhotosActivity::class.java, MiniApps.activities["photos"])
        assertTrue("the hub has no second entry", MetroCatalog.apps.none { it.id == "photohub" })
        assertNull(MiniApps.activities["photohub"])
    }

    @Test
    fun choicesMadeForTheOldHubTileFollowToThePhotosApp() {
        val json = org.json.JSONObject(com.metrowin.launcher.data.SettingsCodec.encode(com.metrowin.launcher.data.LauncherSettings())).put("miniAccents", org.json.JSONObject().put("photohub", 3).put("notes", 5)).toString()
        val back = com.metrowin.launcher.data.SettingsCodec.decode(json)!!
        assertEquals(mapOf("photos" to 3, "notes" to 5), back.miniAccents)
    }

    @Test
    fun galleryAppsOfTheMakersAreRecognised() {
        listOf(
            "com.google.android.apps.photos", "com.sec.android.gallery3d", "com.vivo.gallery", "com.android.bbkgallery", "com.miui.gallery", "com.oneplus.gallery",
            "com.oplus.gallery", "com.huawei.photos", "org.fossify.gallery", "com.hihonor.gallery",
        ).forEach { assertTrue(it, GalleryApps.matches(it)) }
        listOf("com.google.android.apps.maps", "com.whatsapp", "com.google.android.apps.nbu.files", "com.android.camera").forEach { assertFalse(it, GalleryApps.matches(it)) }
    }

    @Test
    fun anOldTileOfTheHubBecomesTheTileOfThePhotosAppOnceAndInPlace() {
        val old = """[{"id":"stock:phone","size":"m"},{"id":"stock:photohub","size":"w"},{"id":"stock:photos","size":"m"},{"id":"stock:people","size":"m"}]"""
        val tiles = TileCodec.decode(old)!!.filterIsInstance<Tile>()
        assertEquals(listOf("stock:phone", "stock:photos", "stock:people"), tiles.map { it.id })
        assertEquals("the first one keeps its size and place", com.metrowin.launcher.model.TileSize.Wide, tiles[1].size)
    }
}

/** The hub offered to other apps for opening pictures: off until the user turns it on. */
class PhotoOpenWithTest {
    private val manifest = java.io.File("src/main/AndroidManifest.xml").readText()
    private val alias = manifest.split("<activity-alias").drop(1).map { it.substringBefore("</activity-alias>") }.firstOrNull { it.contains(".photos.PhotosActivity") }.orEmpty()

    @Test
    fun theViewFilterIsInAnAliasThatIsDisabledByDefault() {
        assertTrue("alias is declared", alias.isNotEmpty())
        assertTrue(alias.contains("android:enabled=\"false\""))
        assertTrue(alias.contains("android.intent.action.VIEW") && alias.contains("image/*") && alias.contains("video/*"))
        // No other component of the hub takes the filter, so nothing offers the hub before the user asks.
        val hub = manifest.substringAfter("android:name=\".photos.PhotosActivity\"").substringBefore("<activity-alias")
        assertFalse(hub.contains("intent-filter"))
    }

    @Test
    fun aVideoIsToldByItsTypeOrItsAddress() {
        val open = com.metrowin.launcher.photos.PhotoOpenWith
        assertEquals(9L, open.videoId("content://media/external/video/media/9"))
        assertNull(open.videoId("content://media/external/images/media/9"))
        assertTrue(open.isVideo("content://x/y", "video/mp4"))
        assertTrue(open.isVideo("content://media/external/video/media/9", null))
        assertFalse(open.isVideo("content://media/external/images/media/9", "image/jpeg"))
        assertFalse(open.isVideo("content://x/y", null))
    }

    @Test
    fun aPictureOfTheGalleryIsTakenByItsNumber() {
        assertEquals(42L, com.metrowin.launcher.photos.PhotoOpenWith.mediaId("content://media/external/images/media/42"))
        assertEquals(7L, com.metrowin.launcher.photos.PhotoOpenWith.mediaId("content://media/external_primary/images/media/7"))
        assertNull(com.metrowin.launcher.photos.PhotoOpenWith.mediaId("content://media/external/video/media/42"))
        assertNull(com.metrowin.launcher.photos.PhotoOpenWith.mediaId("content://com.whatsapp.provider.media/item/42"))
    }
}
