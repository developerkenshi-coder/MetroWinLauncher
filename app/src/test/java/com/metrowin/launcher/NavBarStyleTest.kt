package com.metrowin.launcher

import com.metrowin.launcher.data.NavBarStyle
import org.junit.Assert.assertEquals
import org.junit.Test

/** The codes of the navigation bar colour are what is kept on the phone: a code that is unknown or missing is the colour of Android. */
class NavBarStyleTest {
    @Test fun codesRoundTrip() {
        NavBarStyle.entries.forEach { assertEquals(it, NavBarStyle.fromCode(it.code)) }
    }

    @Test fun unknownIsAuto() {
        assertEquals(NavBarStyle.Auto, NavBarStyle.fromCode(null))
        assertEquals(NavBarStyle.Auto, NavBarStyle.fromCode("purple"))
    }
}
