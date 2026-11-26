package com.metrowin.launcher

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Test

/** Closing a card must never `am force-stop`: a stopped app gets no push and no notification until it is opened again (WhatsApp, banks). */
class RecentsNoForceStopTest {
    @Test
    fun closingAnAppFromTheRecentsNeverForceStopsIt() {
        val source = File("src/main/java/com/metrowin/launcher/data/RecentTasks.kt").readText()
        assertFalse("the command must not be there", "\"force-stop\"" in source)
    }
}
