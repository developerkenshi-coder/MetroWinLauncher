package com.metrowin.launcher

import com.metrowin.launcher.messages.MmsLimits
import com.metrowin.launcher.messages.MmsPdu
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sending a multimedia message: the message built is the one the reader of received messages understands, and what is too big is said so. */
class MmsSendTest {
    private fun parts() = listOf(
        MmsPdu.Part("text/plain", "text.txt", "<text>", "Ciao, ecco il file".toByteArray(), 106),
        MmsPdu.Part("application/pdf", "my report (1).pdf", "<file>", ByteArray(300) { it.toByte() }, 0),
        MmsPdu.Part("image/jpeg", "foto.jpg", "<img>", ByteArray(20_000) { (it * 7).toByte() }, 0),
    )

    @Test
    fun theHeadersAreThoseOfASendRequest() {
        val pdu = MmsPdu.send("+393331234567", parts(), "mwabc")
        assertEquals(0x8C, pdu[0].toInt() and 0xFF)
        assertEquals(0x80, pdu[1].toInt() and 0xFF)
        val head = String(pdu.copyOf(60), Charsets.ISO_8859_1)
        assertTrue(head.contains("mwabc"))
        assertTrue(String(pdu, Charsets.ISO_8859_1).contains("+393331234567/TYPE=PLMN"))
    }

    @Test
    fun theReaderGetsBackTheSamePartsInOrder() {
        // Same body and headers as a retrieved message once the type of message says so: the parts must come out as they went in.
        val pdu = MmsPdu.send("+393331234567", parts(), "mwabc").also { it[1] = 0x84.toByte() }
        val back = MmsPdu.retrieved(pdu)
        assertNotNull(back)
        assertEquals(listOf("+393331234567"), back!!.to)
        assertEquals(listOf("text/plain", "application/pdf", "image/jpeg"), back.parts.map { it.type })
        assertEquals("Ciao, ecco il file", String(back.parts[0].data))
        assertEquals(106, back.parts[0].charset)
        assertArrayEquals(parts()[1].data, back.parts[1].data)
        assertArrayEquals(parts()[2].data, back.parts[2].data)
        // The name is made safe for the network: no brackets, no spaces beyond plain ones.
        assertEquals("my report _1_.pdf", back.parts[1].name)
    }

    @Test
    fun anEmailAddressGoesAsItIsAndALargeBodyKeepsItsLength() {
        val big = listOf(MmsPdu.Part("application/zip", "a.zip", null, ByteArray(70_000), 0))
        val pdu = MmsPdu.send("a@b.it", big, "t").also { it[1] = 0x84.toByte() }
        val back = MmsPdu.retrieved(pdu)!!
        assertEquals(listOf("a@b.it"), back.to)
        assertEquals(70_000, back.parts.single().data.size)
    }

    @Test
    fun aFileFitsOrIsShrunkOrIsTooBig() {
        val budget = MmsLimits.budget(300 * 1024, textBytes = 100)
        assertTrue(budget in 1 until 300 * 1024)
        assertEquals(MmsLimits.Verdict.Send, MmsLimits.verdict("application/pdf", 10_000, budget))
        assertEquals(MmsLimits.Verdict.TooBig, MmsLimits.verdict("application/pdf", budget + 1L, budget))
        assertEquals(MmsLimits.Verdict.Empty, MmsLimits.verdict("application/pdf", 0, budget))
        assertEquals(MmsLimits.Verdict.Send, MmsLimits.verdict("image/jpeg", 10_000, budget))
        assertEquals(MmsLimits.Verdict.Shrink, MmsLimits.verdict("image/jpeg", budget + 1L, budget))
        assertEquals(MmsLimits.Verdict.Shrink, MmsLimits.verdict("image/heic", 10_000, budget))
        assertEquals(MmsLimits.Verdict.TooBig, MmsLimits.verdict("image/jpeg", 10_000, 0))
    }
}
