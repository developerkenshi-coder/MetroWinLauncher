package com.metrowin.launcher

import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoLibrary
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoSearchLimitsTest {
    private val photos = listOf(
        Photo(1, "Camera", 0, false, bytes = 1_000_000),
        Photo(2, "Camera", 0, false, bytes = 20_000_000, video = true, durationMs = 90_000),
    )

    private fun ids(q: String) = PhotoLibrary.search(photos, q, { "month" }).map { it.id }

    @Test
    fun limitsOnWeightAndLength() {
        assertEquals(listOf(2L), ids(">10mb"))
        assertEquals(listOf(1L), ids("<10mb camera"))
        assertEquals(listOf(2L), ids(">1min"))
        assertEquals(emptyList<Long>(), ids("<60s"))
    }

    @Test
    fun renamingATagMerges() {
        val tags = mapOf(1L to listOf("cat", "gatto"), 2L to listOf("cat"))
        assertEquals(mapOf(1L to listOf("gatto"), 2L to listOf("gatto")), com.metrowin.launcher.photos.PhotoTags.rename(tags, "cat", "Gatto"))
    }

    @Test
    fun weekMemoriesAndReversedGif() {
        val zone = java.time.ZoneId.of("UTC")
        val shot = Photo(3, "Camera", java.time.Instant.parse("2024-12-21T10:00:00Z").toEpochMilli(), false)
        val today = java.time.LocalDate.of(2026, 12, 23)
        assertEquals(0, PhotoLibrary.memories(listOf(shot), today, zone).size)
        assertEquals(listOf(2), PhotoLibrary.memories(listOf(shot), today, zone, 3).map { it.first })
        assertEquals(listOf(2, 1, 0), com.metrowin.launcher.photos.gifOrder(3, false, true))
    }
}
