package com.metrowin.launcher

import androidx.compose.ui.unit.sp
import com.metrowin.launcher.ui.components.phoneFontSize
import org.junit.Assert.assertEquals
import org.junit.Test

class TypeRampTest {
    @Test
    fun sizesLandOnTheSteps() {
        val asked = listOf(12f, 13f, 16f, 18f, 20f, 22f, 26f, 30f, 44f)
        assertEquals(listOf(12f, 14f, 15f, 17f, 19f, 22f, 24f, 32f, 44f), asked.map { phoneFontSize(it.sp).value })
    }
}
