package com.metrowin.launcher

import com.metrowin.launcher.photos.PhotoTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoTagsTest {
    @Test
    fun aLabelIsCleanedAndNeverEmptyOrTooLong() {
        assertEquals("anna rossi", PhotoTags.clean("  anna \n  rossi "))
        assertEquals(30, PhotoTags.clean("x".repeat(80)).length)
        assertEquals("", PhotoTags.clean("   "))
    }

    @Test
    fun aLabelIsPutOnAndTakenOffWithoutDoubles() {
        var t = PhotoTags.with(emptyMap(), listOf(1L, 2L), "Anna", true)
        t = PhotoTags.with(t, listOf(2L), "anna", true)
        assertEquals(listOf("anna"), t[2L])
        t = PhotoTags.with(t, listOf(1L), "ANNA", false)
        assertTrue(1L !in t)
        assertEquals(t, PhotoTags.with(t, listOf(1L), "  ", true))
    }

    @Test
    fun theFileKeepsWhatWasWrittenAndBadTextGivesNothing() {
        val t = mapOf(5L to listOf("a", "b c"), -7L to listOf("x"))
        assertEquals(t, PhotoTags.decode(PhotoTags.encode(t)))
        assertTrue(PhotoTags.decode("not json").isEmpty())
    }

    @Test
    fun theMostUsedLabelsComeFirstAndTheSearchWordsJoinThem() {
        val t = mapOf(1L to listOf("b", "a"), 2L to listOf("b"), 3L to listOf("c"))
        assertEquals(listOf("b", "a", "c"), PhotoTags.all(t))
        assertEquals("b a", PhotoTags.words(t)[1L])
    }
}
