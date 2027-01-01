package com.metrowin.launcher

import com.metrowin.launcher.photos.PhotoMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoMotionTest {
    @Test
    fun oldMicroVideoTagGivesTheStartOfTheVideo() {
        val xmp = """<x:xmpmeta><rdf:Description GCamera:MicroVideo="1" GCamera:MicroVideoOffset="3000"/></x:xmpmeta>"""
        assertEquals(7000L, PhotoMotion.videoStart(xmp, 10_000))
    }

    @Test
    fun containerItemOfVideoGivesTheStartOfTheVideo() {
        val xmp = """<Container:Directory><rdf:Seq>
            <rdf:li><Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="0" Item:Padding="0"/></rdf:li>
            <rdf:li><Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="2500"/></rdf:li></rdf:Seq></Container:Directory>"""
        assertEquals(7500L, PhotoMotion.videoStart(xmp, 10_000))
    }

    @Test
    fun noVideoOrNumbersThatDoNotFitGiveNull() {
        assertNull(PhotoMotion.videoStart(null, 10_000))
        assertNull(PhotoMotion.videoStart("<x/>", 10_000))
        assertNull(PhotoMotion.videoStart("""GCamera:MicroVideoOffset="20000"""", 10_000))
        assertNull(PhotoMotion.videoStart("""GCamera:MicroVideoOffset="0"""", 10_000))
        assertNull(PhotoMotion.videoStart("""GCamera:MicroVideoOffset="10"""", 0))
    }
}
