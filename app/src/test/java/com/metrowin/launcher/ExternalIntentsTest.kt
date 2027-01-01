package com.metrowin.launcher

import com.metrowin.launcher.calendar.CalendarInsert
import com.metrowin.launcher.mail.Mailto
import com.metrowin.launcher.people.PeoplePick
import com.metrowin.launcher.people.Person
import com.metrowin.launcher.people.PickKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalIntentsTest {
    @Test
    fun `mailto gives the addresses, the copies, the subject and the text`() {
        val d = Mailto.parse("mailto:a@x.it,b@x.it?cc=c@x.it&bcc=d@x.it&subject=Ciao%20mondo&body=Riga1%0D%0ARiga2&to=e@x.it")!!
        assertEquals("a@x.it, b@x.it, e@x.it", d.to)
        assertEquals("c@x.it", d.cc)
        assertEquals("d@x.it", d.bcc)
        assertEquals("Ciao mondo", d.subject)
        assertEquals("Riga1\nRiga2", d.text)
    }

    @Test
    fun `mailto keeps a plus and decodes utf8, and a bare address is enough`() {
        assertEquals("a+b@x.it", Mailto.parse("mailto:a+b@x.it")!!.to)
        assertEquals("caffè", Mailto.parse("MAILTO:?subject=caff%C3%A8")!!.subject)
        assertEquals("", Mailto.parse("mailto:")!!.to)
    }

    @Test
    fun `mailto cannot add headers and ignores attach`() {
        val d = Mailto.parse("mailto:a@x.it?subject=hi%0D%0ABcc:evil@x.it&attach=/data/secret")!!
        assertFalse('\n' in d.subject || '\r' in d.subject)
        assertEquals("", d.bcc)
        assertEquals("a@x.it", Mailto.parse("mailto:a@x.it%0D%0Abcc:evil@x.it")!!.to.lines().first().take(6))
        assertFalse('\n' in Mailto.parse("mailto:a@x.it%0D%0Abcc:evil@x.it")!!.to)
    }

    @Test
    fun `a link that is not mailto is no draft`() {
        assertNull(Mailto.parse("https://x.it"))
        assertNull(Mailto.parse(null))
    }

    @Test
    fun `a share gives its addresses and text`() {
        val d = Mailto.fromShare(listOf("a@x.it", " b@x.it; c@x.it"), null, listOf("z@x.it"), "Oggetto", "Testo")
        assertEquals("a@x.it, b@x.it, c@x.it", d.to)
        assertEquals("z@x.it", d.bcc)
        assertEquals("Oggetto", d.subject)
        assertEquals("Testo", d.text)
    }

    @Test
    fun `a new event from another app takes its times, or the usual length`() {
        val e = CalendarInsert.event("Cena", 1_800_000_000_000L, 1_800_003_600_000L, false, "Roma", "x", 5L)
        assertEquals(1_800_000_000_000L to 1_800_003_600_000L, e.start to e.end)
        assertEquals("Roma", e.location)
        val none = CalendarInsert.event(null, null, null, false, null, null, 1_000L)
        assertEquals(1_000L, none.start); assertTrue(none.end > none.start); assertEquals("", none.title)
        val back = CalendarInsert.event("t", 1_800_000_000_000L, 1_700_000_000_000L, true, null, null, 0L)
        assertEquals(1_800_000_000_000L + 86_400_000L, back.end)
        assertTrue(back.allDay)
        assertEquals(7L, CalendarInsert.event("t", 0L, 0L, false, null, null, 7L).start)
    }

    @Test
    fun `the picker answers the three kinds and nothing else`() {
        assertEquals(PickKind.Contact, PeoplePick.kind("android.intent.action.PICK", "vnd.android.cursor.dir/contact"))
        assertEquals(PickKind.Phone, PeoplePick.kind("android.intent.action.GET_CONTENT", "vnd.android.cursor.item/phone_v2"))
        assertEquals(PickKind.Email, PeoplePick.kind("android.intent.action.PICK", "vnd.android.cursor.dir/email_v2"))
        assertNull(PeoplePick.kind("android.intent.action.VIEW", "vnd.android.cursor.dir/contact"))
        assertNull(PeoplePick.kind("android.intent.action.PICK", null))
    }

    @Test
    fun `nobody without a number is offered when a number is wanted`() {
        val bare = Person("k", "A", false, null)
        val withNumber = bare.copy(numbers = listOf("1"))
        assertTrue(PeoplePick.eligible(PickKind.Contact, bare))
        assertFalse(PeoplePick.eligible(PickKind.Phone, bare)); assertTrue(PeoplePick.eligible(PickKind.Phone, withNumber))
        assertFalse(PeoplePick.eligible(PickKind.Email, withNumber)); assertTrue(PeoplePick.eligible(PickKind.Email, bare.copy(emails = listOf("a@b"))))
    }
}
