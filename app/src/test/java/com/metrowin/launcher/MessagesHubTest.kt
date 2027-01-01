package com.metrowin.launcher

import com.metrowin.launcher.data.DialEntry
import com.metrowin.launcher.data.SmartDial
import com.metrowin.launcher.messages.MessagesLogic
import com.metrowin.launcher.messages.Scheduled
import com.metrowin.launcher.messages.ScheduleCodec
import com.metrowin.launcher.messages.Sms
import com.metrowin.launcher.messages.SmsBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rules of the messages hub that need no screen: covered codes, blocking rules, search in a conversation, export, schedule and backup files. */
class MessagesHubTest {
    private fun sms(id: Long, body: String, date: Long, outgoing: Boolean = false, delivered: Boolean = false, failed: Boolean = false, pending: Boolean = false) =
        Sms(id, body, date, outgoing, failed = failed, delivered = delivered, pending = pending)

    @Test
    fun aCodeIsCoveredByAsManyDotsAndOtherTextIsLeftAlone() {
        assertEquals("Your code is ••••••, do not share", MessagesLogic.maskCodes("Your code is 123456, do not share"))
        assertEquals("Ci vediamo alle 2030", MessagesLogic.maskCodes("Ci vediamo alle 2030"))
    }

    @Test
    fun aPrefixStopsTheNumbersThatStartWithItEvenWrittenWithSpaces() {
        assertTrue(MessagesLogic.ruleMatches("p:+39 892", "+39892123", ""))
        assertFalse(MessagesLogic.ruleMatches("p:+39 892", "+39333123", ""))
        assertFalse(MessagesLogic.ruleMatches("p:", "+39892123", ""))
    }

    @Test
    fun aSenderNameIsMatchedWhole_andOnlyForSendersMadeOfLetters() {
        assertTrue(MessagesLogic.ruleMatches("a:Poste", "POSTE", ""))
        assertFalse(MessagesLogic.ruleMatches("a:Poste", "PosteItaliane", ""))
        assertFalse(MessagesLogic.ruleMatches("a:123", "123", ""))
    }

    @Test
    fun aWordIsLookedForInTheTextWithoutCase_andAnAddressAloneNeverMatchesIt() {
        assertTrue(MessagesLogic.ruleMatches("w:vinci", "+39333", "Hai VINCI un premio"))
        assertFalse(MessagesLogic.ruleMatches("w:vinci", "+39333", "ciao"))
        assertTrue(MessagesLogic.isRule("w:x y"))
        assertFalse(MessagesLogic.isRule("+39333123"))
        assertFalse(MessagesLogic.isRule("p:"))
    }

    @Test
    fun theSearchFindsTheBubblesAndTheWordsInThem() {
        val list = listOf(sms(1, "Ciao Mario", 3), sms(2, "niente", 2), sms(3, "mario mario", 1))
        assertEquals(listOf(0, 2), MessagesLogic.matches(list, " MARIO "))
        assertEquals(emptyList<Int>(), MessagesLogic.matches(list, ""))
        assertEquals(listOf(0..4, 6..10), MessagesLogic.findRanges("mario Mario", "mario"))
        assertEquals(2, MessagesLogic.findRanges("mario Mario", "mario").size)
    }

    @Test
    fun pinnedConversationsComeFirstEachGroupKeepingItsOrder() {
        assertEquals(listOf(3, 5, 1, 2, 4), MessagesLogic.pinnedFirst(listOf(1, 2, 3, 4, 5)) { it == 3 || it == 5 })
    }

    @Test
    fun theTranscriptIsOldestFirstWithWhoAndWhen() {
        val text = MessagesLogic.transcript(listOf(sms(2, "ok", 20, outgoing = true), sms(1, "ciao", 10)), "Me", { "Anna" }) { "t$it" }
        assertEquals("[t10] Anna: ciao\n[t20] Me: ok", text)
    }

    @Test
    fun theStateOfAMessageFollowsWhatWentWrongFirst() {
        assertEquals(MessagesLogic.State.Failed, MessagesLogic.state(sms(1, "a", 1, outgoing = true, failed = true, delivered = true)))
        assertEquals(MessagesLogic.State.Pending, MessagesLogic.state(sms(1, "a", 1, pending = true)))
        assertEquals(MessagesLogic.State.Delivered, MessagesLogic.state(sms(1, "a", 1, outgoing = true, delivered = true)))
        assertEquals(MessagesLogic.State.Sent, MessagesLogic.state(sms(1, "a", 1, outgoing = true)))
        assertEquals(MessagesLogic.State.Received, MessagesLogic.state(sms(1, "a", 1)))
    }

    @Test
    fun aScreenReaderLineLeavesOutWhatIsEmpty() {
        assertEquals("You, 10:42, hi, delivered", MessagesLogic.spoken("You", "10:42", "hi", "delivered"))
        assertEquals("Anna, 10:42", MessagesLogic.spoken("Anna", "10:42", " ", null))
    }

    @Test
    fun theWaitingTextsSurviveTheirFileWithTabsAndLineBreaks() {
        val list = listOf(Scheduled(1, 1000, -1, "+39333", "a\tb\nc\\d"), Scheduled(2, 2000, 3, "+39444", "ciao"))
        assertEquals(list, ScheduleCodec.decode(ScheduleCodec.encode(list)))
        assertEquals(emptyList<Scheduled>(), ScheduleCodec.decode("garbage\nline"))
    }

    @Test
    fun theBackupFileReadsBackAndRefusesAnythingElse() {
        val items = listOf(SmsBackup.Item("+39333", "ciao \"x\"\nok", 60_000, false), SmsBackup.Item("+39333", "e a te", 120_000, true))
        assertEquals(items, SmsBackup.decode(SmsBackup.encode(items)))
        assertNull(SmsBackup.decode("{\"format\":\"other\",\"messages\":[]}"))
        assertNull(SmsBackup.decode("not json"))
    }

    @Test
    fun restoringSkipsWhatThePhoneHoldsEvenWithTheNumberWrittenAnotherWay() {
        val phone = listOf(SmsBackup.Item("+39 333 1234567", "ciao", 61_000, false))
        val file = listOf(SmsBackup.Item("3331234567", "ciao", 60_500, false), SmsBackup.Item("3331234567", "nuovo", 90_000, false), SmsBackup.Item("3331234567", "nuovo", 90_000, false))
        assertEquals(listOf("nuovo"), SmsBackup.fresh(phone, file).map { it.body })
    }

    @Test
    fun aNameTypedFindsTheNumbersOfTheContactsThatHaveItWithTheClosestFirst() {
        val entries = listOf(DialEntry("Maria Rossi", "+39 1", "a"), DialEntry("Mario Bianchi", "+39 2", "b"), DialEntry("Anna Mario", "+39 3", "c"), DialEntry("Mario Bianchi", "+39 2", "b"))
        assertEquals(listOf("Mario Bianchi", "Anna Mario"), SmartDial.byName(entries, "mario").map { it.name })
        assertEquals(emptyList<DialEntry>(), SmartDial.byName(entries, "m"))
    }
}
