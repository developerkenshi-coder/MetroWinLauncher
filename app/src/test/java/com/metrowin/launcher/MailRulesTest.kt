package com.metrowin.launcher

import com.metrowin.launcher.mail.AutoReply
import com.metrowin.launcher.mail.MailUnsubscribe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class MailRulesTest {
    @Test fun unsubscribeTakesMailtoAndLink() {
        val u = MailUnsubscribe.parse("<mailto:leave@x.it?subject=unsub>, <https://x.it/u?id=1>")!!
        assertEquals("mailto:leave@x.it?subject=unsub", u.mailto)
        assertEquals("https://x.it/u?id=1", u.link)
    }

    @Test fun unsubscribeFoldedAndOnlyLink() {
        val u = MailUnsubscribe.parse("<https://x.it/\r\n u>")!!
        assertNull(u.mailto)
        assertEquals("https://x.it/u", u.link)
    }

    @Test fun unsubscribeIgnoresOtherSchemes() {
        assertNull(MailUnsubscribe.parse("<javascript:alert(1)>, <ftp://x/y>"))
        assertNull(MailUnsubscribe.parse(null))
        assertNull(MailUnsubscribe.parse("no brackets"))
    }

    private val zone = ZoneId.of("UTC")
    private val cfg = AutoReply.config("2026-12-01", "2026-12-10", "Away", zone)!!
    private fun at(day: String) = AutoReply.day(day, false, zone)!! + 3_600_000

    @Test fun configRefusesBadInput() {
        assertNull(AutoReply.config("2026-12-01", "2026-13-40", "Away", zone))
        assertNull(AutoReply.config("", "", "  ", zone))
        assertNull(AutoReply.config("2026-12-10", "2026-12-01", "Away", zone))
        assertNotNull(AutoReply.config("", "", "Away", zone))
    }

    @Test fun periodBounds() {
        assertFalse(AutoReply.active(cfg, at("2026-11-30")))
        assertTrue(AutoReply.active(cfg, at("2026-12-10")))
        assertFalse(AutoReply.active(cfg, at("2026-12-11")))
        assertTrue(AutoReply.active(AutoReply.config("", "", "x", zone)!!, 1L))
    }

    private fun ok(sender: String = "ann@x.it", headers: Map<String, List<String>> = emptyMap(), answered: Set<String> = emptySet()) =
        AutoReply.shouldReply(cfg, at("2026-12-05"), headers, sender, "me@y.it", answered)

    @Test fun answersAPersonOnceOnly() {
        assertTrue(ok())
        assertFalse(ok(answered = setOf("ann@x.it")))
        assertFalse(ok(sender = "ANN@x.it", answered = setOf("ann@x.it")))
    }

    @Test fun neverAnswersMachines() {
        assertFalse(ok("no-reply@x.it"))
        assertFalse(ok("noreply@x.it"))
        assertFalse(ok("mailer-daemon@x.it"))
        assertFalse(ok("me@y.it"))
        assertFalse(ok(""))
        assertFalse(ok(headers = mapOf("auto-submitted" to listOf("auto-replied"))))
        assertFalse(ok(headers = mapOf("precedence" to listOf("Bulk"))))
        assertFalse(ok(headers = mapOf("list-id" to listOf("<a.b>"))))
        assertFalse(ok(headers = mapOf("list-unsubscribe" to listOf("<mailto:a@b>"))))
        assertFalse(ok(headers = mapOf("return-path" to listOf("<>"))))
        assertTrue(ok(headers = mapOf("auto-submitted" to listOf("no"), "precedence" to listOf("normal"))))
    }

    @Test fun nothingOutsideThePeriod() {
        assertFalse(AutoReply.shouldReply(cfg, at("2026-12-20"), emptyMap(), "ann@x.it", "me@y.it", emptySet()))
    }
}
