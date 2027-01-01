package com.metrowin.launcher

import com.metrowin.launcher.data.DateInText
import com.metrowin.launcher.mail.MailFilters
import com.metrowin.launcher.mail.MailMessage
import com.metrowin.launcher.mail.MailRule
import com.metrowin.launcher.mail.RuleAction
import com.metrowin.launcher.mail.RuleField
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The date found in a message (to make an event of it) and the rules for the new mail. */
class MailGroup13aTest {
    private val now = LocalDateTime.of(2026, 12, 14, 10, 0).toInstant(ZoneOffset.UTC).toEpochMilli() // a Monday

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, mo, d, h, mi).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun midnight(y: Int, mo: Int, d: Int) = at(y, mo, d, 0, 0)
    private fun find(text: String) = DateInText.find(text, now, ZoneOffset.UTC)

    @Test fun italianTomorrowAtThree() = assertEquals(DateInText.Found(at(2026, 12, 15, 15, 0), false), find("Ci vediamo domani alle 15, ok?"))

    @Test fun numericDayAndHour() = assertEquals(DateInText.Found(at(2027, 3, 12, 10, 30), false), find("Riunione 12/03 ore 10:30 in sala B"))

    @Test fun englishMonthDayAtThreePm() = assertEquals(DateInText.Found(at(2027, 3, 5, 15, 0), false), find("Lunch on March 5 at 3pm?"))

    @Test fun germanDayMonthAndHour() = assertEquals(DateInText.Found(at(2027, 3, 5, 15, 0), false), find("Termin am 5. März um 15 Uhr"))

    @Test fun spanishTomorrowKeepsTheDay() = assertEquals(DateInText.Found(at(2026, 12, 15, 10, 30), false), find("Nos vemos mañana a las 10:30"))

    @Test fun aDayWithNoHourIsAllDay() = assertEquals(DateInText.Found(midnight(2027, 3, 5), true), find("The party is on March 5"))

    @Test fun noDateNoResult() { assertNull(find("Hello, how are you?")); assertNull(find("")) }

    private fun message(name: String, address: String, subject: String) = MailMessage("1", "a", name, address, subject, "", 0L, true, bodyText = "")

    @Test fun senderRuleLooksAtNameAndAddressInAnyCase() {
        val rule = MailRule(RuleField.Sender, "News@Shop", RuleAction.Read)
        assertTrue(MailFilters.matches(rule, "", "news@shop.com", "x"))
        assertTrue(MailFilters.matches(MailRule(RuleField.Sender, "shop", RuleAction.Read), "The SHOP", "a@b.c", "x"))
        assertTrue(!MailFilters.matches(rule, "", "friend@mail.com", "news@shop"))
    }

    @Test fun subjectRuleAndTheFirstRuleThatFitsWins() {
        val rules = listOf(MailRule(RuleField.Subject, "invoice", RuleAction.Archive), MailRule(RuleField.Sender, "bank", RuleAction.Trash))
        assertEquals(RuleAction.Archive, MailFilters.pick(rules, message("", "bank@x.com", "Your Invoice"))?.action)
        assertEquals(RuleAction.Trash, MailFilters.pick(rules, message("", "bank@x.com", "Hello"))?.action)
        assertNull(MailFilters.pick(rules, message("", "a@b.com", "Hello")))
    }

    @Test fun anEmptyTextNeverMatchesAndAnEmptyListDoesNothing() {
        assertTrue(!MailFilters.matches(MailRule(RuleField.Subject, " ", RuleAction.Trash), "", "a@b.c", "anything"))
        assertTrue(MailFilters.run(emptyList(), listOf(message("", "a@b.c", "x"))) { _, _ -> error("no") }.isEmpty())
    }

    @Test fun runReturnsOnlyWhatWentThrough() {
        val rules = listOf(MailRule(RuleField.Subject, "a", RuleAction.Trash), MailRule(RuleField.Subject, "b", RuleAction.Junk))
        val ok = message("", "x@y.z", "a1")
        val failing = message("", "x@y.z", "b1")
        val untouched = message("", "x@y.z", "zzz")
        val done = MailFilters.run(rules, listOf(ok, failing, untouched)) { m, action -> if (action == RuleAction.Junk) error("no junk folder") }
        assertEquals(setOf(ok), done)
    }

    @Test fun storedRulesComeBackAndBadLinesAreDropped() {
        val rules = listOf(MailRule(RuleField.Sender, "a b", RuleAction.Read), MailRule(RuleField.Subject, "x\ty", RuleAction.Junk).let { MailFilters.make(it.field, it.text, it.action)!! })
        assertEquals("x y", rules[1].text)
        assertEquals(rules, MailFilters.decode(MailFilters.encode(rules)))
        assertEquals(emptyList<MailRule>(), MailFilters.decode("Nope\tRead\tx\nSender\tBad\tx\nSender\tRead"))
        assertNull(MailFilters.make(RuleField.Sender, "  \n ", RuleAction.Read))
    }
}
