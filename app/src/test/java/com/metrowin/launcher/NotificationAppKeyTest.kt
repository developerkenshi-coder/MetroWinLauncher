package com.metrowin.launcher

import com.metrowin.launcher.notifications.NotificationHub
import org.junit.Assert.assertEquals
import org.junit.Test

/** The icon of a notification of the launcher's own mini apps: the mail's, not the calculator's (they all share the launcher's package). */
class NotificationAppKeyTest {
    private val own = "com.metrowin.launcher"

    @Test
    fun theNewsOfAMiniAppAreKeptApartFromTheOthersOfTheSamePackage() {
        assertEquals("$own#mail", NotificationHub.appKeyOf(own, own, "mail_new"))
        assertEquals("$own#messaging", NotificationHub.appKeyOf(own, own, "sms_incoming"))
        assertEquals("$own#fdroid", NotificationHub.appKeyOf(own, own, "fdroid_updates"))
    }

    @Test
    fun anythingElseKeepsItsPackage() {
        // A timer of the launcher has no mini app of its own: the package.
        assertEquals(own, NotificationHub.appKeyOf(own, own, "timer"))
        assertEquals(own, NotificationHub.appKeyOf(own, own, null))
        // Another app that happens to use the same channel name is not the launcher's mail.
        assertEquals("org.other.mail", NotificationHub.appKeyOf("org.other.mail", own, "mail_new"))
    }
}
