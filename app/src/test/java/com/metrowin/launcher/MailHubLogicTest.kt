package com.metrowin.launcher

import com.metrowin.launcher.mail.Asleep
import com.metrowin.launcher.mail.Draft
import com.metrowin.launcher.mail.DraftCodec
import com.metrowin.launcher.mail.MailA11y
import com.metrowin.launcher.mail.MailAddress
import com.metrowin.launcher.mail.MailAttachment
import com.metrowin.launcher.mail.MailBlocks
import com.metrowin.launcher.mail.MailBody
import com.metrowin.launcher.mail.MailLinks
import com.metrowin.launcher.mail.MailMessage
import com.metrowin.launcher.mail.MailOffline
import com.metrowin.launcher.mail.MailOptions
import com.metrowin.launcher.mail.MailQuotes
import com.metrowin.launcher.mail.MailSchedule
import com.metrowin.launcher.mail.MailShare
import com.metrowin.launcher.mail.MailUnified
import com.metrowin.launcher.mail.SnoozeState
import com.metrowin.launcher.notes.NoteCrypt
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The logic behind the twenty improvements of Mail that needs no phone: times, lists, links, quotes, kept copies. */
class MailHubLogicTest {
    private val utc = ZoneId.of("UTC")
    private fun at(s: String) = ZonedDateTime.parse(s).toInstant().toEpochMilli()
    private fun mail(id: String, account: String = "a", time: Long = 0L, from: String = "x@y.com", unread: Boolean = false) =
        MailMessage(id, account, from, from, "s$id", "", time, unread, bodyText = "")

    @get:Rule val folder = TemporaryFolder()

    // 1: one signature per account
    @Test fun anAccountSignatureWinsAndTheGeneralOneIsTheFallback() {
        assertEquals("work", MailOptions.pick("work", "general"))
        assertEquals("general", MailOptions.pick("  ", "general"))
    }

    // 2, 3, 5: the hold, the chosen time, the snooze times
    @Test fun morningPresetsSkipTonightAfterFiveAndTomorrowIsNotMondayTwice() {
        val friday = at("2026-12-11T10:00:00Z")
        assertEquals(listOf(MailSchedule.Preset.Tonight, MailSchedule.Preset.Tomorrow, MailSchedule.Preset.Monday), MailSchedule.presets(friday, utc).map { it.first })
        assertEquals(at("2026-12-11T18:00:00Z"), MailSchedule.presets(friday, utc).first().second)
        assertEquals(at("2026-12-14T08:00:00Z"), MailSchedule.presets(friday, utc).last().second)
        val lateSunday = at("2026-12-13T20:00:00Z")
        assertEquals(listOf(MailSchedule.Preset.Tomorrow), MailSchedule.presets(lateSunday, utc).map { it.first })
        assertEquals(at("2026-12-14T08:00:00Z"), MailSchedule.presets(lateSunday, utc).single().second)
    }

    @Test fun aTimeMustBeAheadAndNotFurtherThanTwoWeeks() {
        val now = 1_000_000L
        assertFalse(MailSchedule.valid(now, now))
        assertTrue(MailSchedule.valid(now + 1, now))
        assertFalse(MailSchedule.valid(now + MailSchedule.MAX_AHEAD_MS + 1, now))
        assertEquals(30L, MailSchedule.latency(listOf(10L, 130L, 100L), 100L))
        assertNull(MailSchedule.latency(listOf(10L, 100L), 100L))
        assertTrue(MailSchedule.due(100L, 100L))
    }

    @Test fun aMessageAsleepIsHiddenThenWakesUnreadOnTop() {
        val state = SnoozeState().add(Asleep("a", "2", 5_000L, "n", "n@x.com", "s"))
        val list = listOf(mail("3", time = 3_000L), mail("2", time = 2_000L), mail("1", time = 1_000L))
        assertEquals(listOf("3", "1"), state.apply(list, "a", 4_000L).map { it.id })
        // A message of another account with the same uid is not touched.
        assertEquals(listOf("3", "2", "1"), state.apply(list, "b", 4_000L).map { it.id })
        val woken = state.apply(list, "a", 6_000L)
        assertEquals(listOf("2", "3", "1"), woken.map { it.id })
        assertTrue(woken.first().isUnread)
        val (after, due) = state.takeDue("a", 6_000L)
        assertEquals(listOf("2"), due.map { it.uid })
        assertTrue(after.asleep.isEmpty())
        assertEquals(listOf("2", "3", "1"), after.apply(list, "a", 9_000L).map { it.id })
        assertEquals(listOf("3", "2", "1"), after.clearWoken("a", "2").apply(list, "a", 9_000L).map { it.id })
    }

    @Test fun theSnoozeSurvivesBeingWrittenAndRead() {
        val state = SnoozeState().add(Asleep("a", "2", 5L, "N", "n@x.com", "Subject, with \"quotes\"")).takeDue("b", 0L).first
        val back = SnoozeState.decode(state.encode())
        assertEquals("Subject, with \"quotes\"", back.asleep.single().subject)
        assertTrue(SnoozeState.decode("not json").asleep.isEmpty())
    }

    // 6: answer from the notification
    @Test fun aQuickReplyKeepsTheConversationAndNeedsText() {
        val d = MailShare.quickReply("  ok  ", "a@b.com", "Lunch", "<m1>", "Me")!!
        assertEquals("Re: Lunch", d.subject)
        assertEquals("<m1>", d.inReplyTo)
        assertEquals("ok\n\n-- \nMe", d.text)
        assertNull(MailShare.quickReply("   ", "a@b.com", "Lunch", "<m1>", ""))
        assertNull(MailShare.quickReply("ok", "", "Lunch", "<m1>", ""))
        assertEquals("ok", MailShare.quickReply("ok", "a@b.com", "Re: Lunch", "", "")!!.text)
    }

    // 7: unified inbox
    @Test fun theUnifiedListIsTheNewestOfAllOrOfOneAccount() {
        val lists = mapOf("a" to listOf(mail("1", "a", 10L), mail("2", "a", 30L)), "b" to listOf(mail("1", "b", 20L)))
        assertEquals(listOf("a/2", "b/1", "a/1"), MailUnified.merge(lists, null).map { it.accountId + "/" + it.id })
        assertEquals(listOf("b/1"), MailUnified.merge(lists, "b").map { it.accountId + "/" + it.id })
        assertEquals(2, MailUnified.merge(lists, null, limit = 2).size)
        assertEquals(MailUnified.colorOf(0), MailUnified.colorOf(8))
    }

    // 9: to-do from a message
    @Test fun aTodoFromAMessageCarriesTheTextAndTheNote() {
        val item = MailShare.todo(7L, "Reply to Ann: Plan", "Ann <a@x.com>\nPlan", 99L)
        assertEquals(7L, item.id)
        assertEquals("Ann <a@x.com>\nPlan", item.note)
        assertEquals(99L, item.created)
        assertTrue(MailShare.noteText("Ann", "a@x.com", "Plan", "today", " body ").endsWith("\n\nbody"))
    }

    // 10: honest links
    @Test fun aLinkThatShowsOneSiteAndGoesToAnotherIsFlagged() {
        assertEquals("evil.example", MailLinks.mismatch("https://evil.example/login", "https://www.bank.com/login"))
        assertEquals("evil.example", MailLinks.mismatch("https://evil.example/", "bank.com"))
        assertNull(MailLinks.mismatch("https://mail.bank.com/x", "bank.com"))
        assertNull(MailLinks.mismatch("https://bank.com/x", "Click here to log in"))
        assertNull(MailLinks.mismatch("https://bank.com/x", "https://www.bank.com"))
    }

    @Test fun theAnchorsOfAPageAreMatchedByAddress() {
        val html = """<p><a href="https://evil.example/a?x=1&amp;y=2">https://bank.com/secure</a> <a href='https://ok.com/'>read <b>more</b></a></p>"""
        val anchors = MailLinks.anchors(html)
        assertEquals("evil.example", MailLinks.warning(anchors, "https://evil.example/a?x=1&y=2"))
        assertNull(MailLinks.warning(anchors, "https://ok.com"))
        assertNull(MailLinks.warning(anchors, "https://unknown.example/"))
    }

    // 11: quotes
    @Test fun quotedRunsFoldAndGiveTheTextBack() {
        val text = "Hi\n> one\n> two\nthanks\n> single\nbye"
        val pieces = MailQuotes.split(text)
        assertEquals(listOf(false, true, false), pieces.map { it.quoted })
        assertEquals(text, pieces.joinToString("\n") { it.text })
        assertEquals(1, MailQuotes.split("a\n>b\nc").size)
        assertTrue(MailQuotes.split("> x\n> y").single().quoted)
    }

    @Test fun onlyTheTopBlockquoteIsFoldedAndAnUnpairedPageIsLeftAlone() {
        val html = "<p>new</p><blockquote>old<blockquote>older</blockquote></blockquote><p>end</p>"
        val folded = MailQuotes.foldHtml(html, "Show quoted text")
        assertEquals(1, Regex("<details>").findAll(folded).count())
        assertTrue(folded.contains("<summary>Show quoted text</summary><blockquote>old"))
        assertTrue(folded.contains("</blockquote></details><p>end</p>"))
        val broken = "<p>x</p><blockquote>never closed"
        assertEquals(broken, MailQuotes.foldHtml(broken, "q"))
        assertEquals("<p>a</p></blockquote>", MailQuotes.foldHtml("<p>a</p></blockquote>", "q"))
    }

    // 15: block sender
    @Test fun aBlockedAddressOrDomainMatchesItselfAndSubdomains() {
        val list = setOf("spam@x.com", "bad.org")
        assertTrue(MailBlocks.matches(list, "SPAM@x.com"))
        assertFalse(MailBlocks.matches(list, "other@x.com"))
        assertTrue(MailBlocks.matches(list, "a@bad.org"))
        assertTrue(MailBlocks.matches(list, "a@news.bad.org"))
        assertFalse(MailBlocks.matches(list, "a@notbad.org"))
        assertFalse(MailBlocks.matches(emptySet(), "a@b.com"))
    }

    @Test fun whatTheUserTypesBecomesAnAddressOrADomainOrNothing() {
        assertEquals("a@b.com", MailBlocks.normalize(" Mailto:A@B.com "))
        assertEquals("b.com", MailBlocks.normalize("@b.com"))
        assertNull(MailBlocks.normalize("nodot"))
        assertNull(MailBlocks.normalize("a b@c.com"))
        assertNull(MailBlocks.normalize("a@@b.com"))
        assertNull(MailBlocks.normalize(""))
    }

    // 16: offline copy
    private object Plain : NoteCrypt {
        override fun encrypt(plain: String) = "x" + plain.reversed()
        override fun decrypt(text: String) = text.removePrefix("x").reversed()
    }

    private fun body(text: String) = MailBody(text, "<p>$text</p>", listOf(MailAttachment("a.txt", 5, "text/plain", 0)), listOf(MailAddress("Me", "me@x.com")), emptyList(), "r@x.com", "<m>", "<r>")

    @Test fun theLastOpenedMessageComesBackWithItsFile() {
        val store = MailOffline(File(folder.root, "off.dat"), Plain)
        val key = MailOffline.key("a", "INBOX", "1")
        assertFalse(store.has(key))
        store.put(key, mail("1"), body("hello"), now = 10L)
        store.putFile(key, 0, Triple("a.txt", "text/plain", "hello".toByteArray()))
        val back = store.body(key)!!
        assertEquals("hello", back.text)
        assertEquals("<p>hello</p>", back.html)
        assertEquals("a.txt", back.attachments.single().name)
        assertEquals("Me", back.to.single().name)
        assertEquals("hello", String(store.file(key, 0)!!.third))
        // On the disk it is not the text that was written.
        assertFalse(File(folder.root, "off.dat").readText().contains("hello"))
    }

    @Test fun theOldestGoWhenThereAreTooManyOrTooBigAndAFileOverTheLimitIsNotKept() {
        val store = MailOffline(File(folder.root, "off.dat"), Plain)
        repeat(MailOffline.MAX_MESSAGES + 3) { i -> store.put(MailOffline.key("a", "INBOX", "$i"), mail("$i"), body("m$i"), now = i.toLong()) }
        assertFalse(store.has(MailOffline.key("a", "INBOX", "0")))
        assertFalse(store.has(MailOffline.key("a", "INBOX", "2")))
        assertTrue(store.has(MailOffline.key("a", "INBOX", "3")))
        assertTrue(store.has(MailOffline.key("a", "INBOX", "22")))
        val key = MailOffline.key("a", "INBOX", "22")
        store.putFile(key, 0, Triple("big", "x/y", ByteArray(MailOffline.MAX_FILE + 1)))
        assertNull(store.file(key, 0))
    }

    @Test fun removingAnAccountRemovesItsMessagesOnly() {
        val store = MailOffline(File(folder.root, "off.dat"), Plain)
        store.put(MailOffline.key("a", "INBOX", "1"), mail("1"), body("one"), 1L)
        store.put(MailOffline.key("b", "INBOX", "1"), mail("1", "b"), body("two"), 2L)
        store.forget("a")
        assertFalse(store.has(MailOffline.key("a", "INBOX", "1")))
        assertNotNull(store.body(MailOffline.key("b", "INBOX", "1")))
        store.clear()
        assertFalse(store.has(MailOffline.key("b", "INBOX", "1")))
    }

    // 18: what a screen reader says
    @Test fun aRowIsReadWhole() {
        assertEquals("unread, Ann, Plan, 10:00, with attachments", MailA11y.row("Ann", "Plan", "10:00", "unread", "with attachments", null))
        assertEquals("Ann, 10:00", MailA11y.row("Ann", "", "10:00", null, null, null))
    }

    // 4: drafts
    @Test fun aDraftIsWrittenAndReadWithItsTime() {
        val d = Draft("a@b.com", "c@d.com", "", "Hi", "text\nmore", "<m>", "<r>")
        val (back, at) = DraftCodec.decode(DraftCodec.encode(d, 42L))!!
        assertEquals(d, back)
        assertEquals(42L, at)
        assertNull(DraftCodec.decode("{}"))
    }
}
