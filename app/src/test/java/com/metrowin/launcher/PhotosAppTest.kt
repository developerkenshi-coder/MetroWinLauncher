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
