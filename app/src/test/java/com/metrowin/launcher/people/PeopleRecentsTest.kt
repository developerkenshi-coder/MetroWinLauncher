package com.metrowin.launcher.people

import android.provider.CallLog
import com.metrowin.launcher.data.RecentCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The "recent" page of the People hub: one line for each person from calls and texts, and the order of the pages. */
class PeopleRecentsTest {
    private fun person(name: String, vararg numbers: String) =
        Person("key:$name", name, false, null, numbers.toList(), emptyList(), "", 1, emptySet(), null, PeopleBook.haystackOf(name, numbers.toList(), emptyList(), ""))

    private val ann = person("Ann", "+39 333 1111111")
    private val bob = person("Bob", "3332222222")
    private val resolve: (String) -> Person? = { n -> listOf(ann, bob).firstOrNull { p -> p.numbers.any { PeopleBook.sameNumber(it, n) } } }

    private fun call(number: String, type: Int, date: Long, name: String = number) = RecentCall(name, number, type, date)

    @Test
    fun oneLineForEachPersonTheLatestFirst() {
        val calls = listOf(
            call("3331111111", CallLog.Calls.INCOMING_TYPE, 300), call("+393332222222", CallLog.Calls.OUTGOING_TYPE, 200), call("+393331111111", CallLog.Calls.OUTGOING_TYPE, 100),
        )
        val recent = PeopleRecents.merge(calls, emptyList(), resolve)
        assertEquals(listOf("Ann", "Bob"), recent.map { it.name })
        assertEquals(listOf(TouchKind.CallIn, TouchKind.CallOut), recent.map { it.kind })
    }

    @Test
    fun aTextCountsAsMeetingAndTheNewestTouchWins() {
        val recent = PeopleRecents.merge(listOf(call("3332222222", CallLog.Calls.MISSED_TYPE, 100)), listOf(RecentText("333 2222222", 500, incoming = true)), resolve)
        assertEquals(1, recent.size)
        assertEquals(TouchKind.TextIn, recent.single().kind)
        assertEquals(0, recent.single().missed)
    }

    @Test
    fun missedCallsAreCountedUntilTheUserAnswersOrWrites() {
        val calls = listOf(
            call("3331111111", CallLog.Calls.MISSED_TYPE, 400), call("3331111111", CallLog.Calls.REJECTED_TYPE, 300),
            call("3331111111", CallLog.Calls.OUTGOING_TYPE, 200), call("3331111111", CallLog.Calls.MISSED_TYPE, 100),
        )
        val line = PeopleRecents.merge(calls, emptyList(), resolve).single()
        assertEquals(2, line.missed)
        assertEquals(TouchKind.CallMissed, line.kind)
    }

    @Test
    fun aNumberNobodyHasKeepsTheNameOfTheLogOrItsDigitsAndBlockedCallsStayOut() {
        val calls = listOf(call("0212345678", CallLog.Calls.INCOMING_TYPE, 300, name = "Pizza"), call("0299999999", CallLog.Calls.BLOCKED_TYPE, 200), call("0255555555", CallLog.Calls.INCOMING_TYPE, 100))
        val recent = PeopleRecents.merge(calls, emptyList(), resolve)
        assertEquals(listOf("Pizza", "0255555555"), recent.map { it.name })
        assertNull(recent.first().person)
    }

    @Test
    fun theListStopsAtTheLimitButKeepsTheLinesOfPeopleItAlreadyHas() {
        val calls = (1..10).map { call("33300000%02d".format(it), CallLog.Calls.INCOMING_TYPE, 1000L - it) } + call("33300000" + "01", CallLog.Calls.OUTGOING_TYPE, 1)
        val recent = PeopleRecents.merge(calls, emptyList(), resolve, limit = 3)
        assertEquals(3, recent.size)
    }

    @Test
    fun thePagesKeepTheOrderTheUserChoseAndFallBackWhenItIsNotWhole() {
        assertEquals(listOf(3, 0, 1, 2), PeopleRecents.pageOrder(PeopleRecents.FIRST_ORDER_TEXT))
        assertEquals(listOf(1, 3, 2, 0), PeopleRecents.pageOrder("1320"))
        assertEquals(listOf(3, 0, 1, 2), PeopleRecents.pageOrder("012"))
        assertEquals(listOf(3, 0, 1, 2), PeopleRecents.pageOrder("0122"))
        assertEquals(listOf(3, 0, 1, 2), PeopleRecents.pageOrder(""))
    }

    @Test
    fun theStripTakesTheFingerToTheLetterUnderIt() {
        assertEquals(0, letterAt(0f, 26))
        assertEquals(25, letterAt(1f, 26))
        assertEquals(13, letterAt(0.5f, 26))
        assertEquals(0, letterAt(-0.2f, 5))
        assertEquals(0, letterAt(0.5f, 0))
    }
}
