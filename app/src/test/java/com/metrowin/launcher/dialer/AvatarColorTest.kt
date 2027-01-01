package com.metrowin.launcher.dialer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarColorTest {
    @Test fun sameNameSameColourAndWhiteReadsOnAll() {
        assertEquals(avatarColor("Anna"), avatarColor(" anna "))
        AvatarColors.forEach { assertTrue("$it", 1.05f / (it.luminance() + 0.05f) >= 4.5f) }
    }
}
