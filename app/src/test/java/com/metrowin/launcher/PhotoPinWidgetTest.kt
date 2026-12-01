package com.metrowin.launcher

import androidx.test.core.app.ApplicationProvider
import com.metrowin.launcher.data.StartPin
import com.metrowin.launcher.model.InfoConfig
import com.metrowin.launcher.model.InfoPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The tile of an album on Start and the widget of the home screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhotoPinWidgetTest {
    @Test
    fun anAlbumAsksTheLauncherForATileThatTurnsOnlyItsPhotos() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val intent = StartPin.album(context, "-1739773001", "Trip")
        assertEquals("-1739773001", intent.getStringExtra(com.metrowin.launcher.MainActivity.EXTRA_PIN_ALBUM))
        assertEquals("Trip", intent.getStringExtra(com.metrowin.launcher.MainActivity.EXTRA_PIN_LABEL))
        // The config the tile is made with keeps the album and only the photos face, and reads back the same.
        val config = InfoConfig(parts = listOf(InfoPart.Photos), album = "-1739773001", albumName = "Trip")
        val back = InfoConfig.decode(config.encode())!!
        assertEquals(listOf(InfoPart.Photos), back.parts)
        assertEquals("-1739773001", back.album)
        assertEquals("Trip", back.albumName)
    }

    @Test
    fun theWidgetIsDeclaredForTheHomeScreenAndUpdatesAtMostEveryHalfHour() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val receiver = manifest.substringAfter("android:name=\".photos.PhotoWidget\"").substringBefore("</receiver>")
        assertTrue(receiver.contains("android.appwidget.action.APPWIDGET_UPDATE") && receiver.contains("@xml/photo_widget_info"))
        assertTrue("the widget provider must be exported to be listed by the home screen", receiver.contains("android:exported=\"true\""))
        val info = File("src/main/res/xml/photo_widget_info.xml").readText()
        val period = Regex("updatePeriodMillis=\"(\\d+)\"").find(info)!!.groupValues[1].toLong()
        assertTrue("Android does not update more often than every 30 minutes", period >= 1_800_000L)
        assertTrue(info.contains("widgetCategory=\"home_screen\""))
    }
}
