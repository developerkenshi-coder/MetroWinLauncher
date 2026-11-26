package com.metrowin.launcher

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.maps.LocationDot
import com.metrowin.launcher.maps.MapsStore
import com.metrowin.launcher.maps.MbTiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** An imported MBTiles looked at before use, the searches by use, and the compass of the dot. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MapsMoreTest {
    private fun mbtiles(name: String, format: String?, withTiles: Boolean = true): File {
        val file = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, name).also { it.delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE metadata (name TEXT, value TEXT)")
            db.execSQL("CREATE TABLE tiles (zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB)")
            db.execSQL("INSERT INTO metadata VALUES ('name','Lago')")
            if (format != null) db.execSQL("INSERT INTO metadata VALUES ('format','$format')")
            if (withTiles) { db.execSQL("INSERT INTO tiles VALUES (10,1,1,x'00')"); db.execSQL("INSERT INTO tiles VALUES (14,2,2,x'00')") }
        }
        return file
    }

    @Test fun aMapOfPicturesIsRecognisedWithItsZooms() {
        val info = MbTiles.inspect(mbtiles("a.mbtiles", "png"))!!
        assertEquals("Lago", info.name)
        assertEquals(10, info.minZoom)
        assertEquals(14, info.maxZoom)
    }

    @Test fun vectorTilesAndOtherFilesAreRefused() {
        assertNull("vector tiles cannot be drawn", MbTiles.inspect(mbtiles("v.mbtiles", "pbf")))
        assertNull("no tile in it", MbTiles.inspect(mbtiles("e.mbtiles", "png", withTiles = false)))
        val notTiles = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "n.db").also { it.writeText("not a database") }
        assertNull(MbTiles.inspect(notTiles))
        assertNull(MbTiles.inspect(File("/nonexistent/x.mbtiles")))
    }

    @Test fun theSearchesMadeMostOftenComeFirst() {
        val store = MapsStore(ApplicationProvider.getApplicationContext())
        store.clearRecents()
        repeat(4) { store.addRecent("stazione") }
        store.addRecent("farmacia")
        store.addRecent("bar")
        assertEquals("newest first in the history", listOf("bar", "farmacia", "stazione"), store.recents())
        assertEquals("by use", "stazione", store.recentsByUse().first())
        store.removeRecent("stazione")
        assertTrue("stazione" !in store.recentsByUse())
        store.clearRecents()
    }

    @Test fun theCompassOfTheDotDoesNotTremble() {
        val dot = LocationDot(0xFF0000, 2f, false)
        assertTrue(dot.turnTo(90f))
        assertEquals(90f, dot.heading!!, 0.01f)
        // A small shake is ignored; a turn is followed a part of the way each time, towards the new heading.
        assertTrue(!dot.turnTo(92f))
        var turns = 0
        repeat(3) { if (dot.turnTo(150f)) turns++ }
        assertTrue("a turn is followed a part of the way, not in one jump", dot.heading!! > 90f && dot.heading!! < 150f)
        repeat(20) { dot.turnTo(150f) }
        assertEquals(150f, dot.heading!!, 6f)
        assertNotNull(turns)
    }
}
