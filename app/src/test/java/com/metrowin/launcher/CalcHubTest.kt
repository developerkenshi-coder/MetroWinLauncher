package com.metrowin.launcher

import com.metrowin.launcher.data.CalcEngine
import com.metrowin.launcher.data.CalcEngine.Angle
import com.metrowin.launcher.data.CalcMore
import com.metrowin.launcher.data.CalcSession
import com.metrowin.launcher.data.CalcTools.Op
import com.metrowin.launcher.data.ConvertTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalcHubTest {
    private fun value(text: String): Double? = (CalcEngine.evaluate(text) as? CalcEngine.Result.Value)?.number
    private fun session() = CalcSession()
    private fun CalcSession.typeAll(text: String) = text.forEach { type(it) }

    // --- combinations, divisors, rand

    @Test
    fun combinationsAndDivisors() {
        assertEquals(10.0, value("ncr(5;2)")!!, 0.0)
        assertEquals(20.0, value("npr(5;2)")!!, 0.0)
        assertEquals(1.0, value("ncr(7;0)")!!, 0.0)
        assertEquals(6.0, value("gcd(12;18)")!!, 0.0)
        assertEquals(36.0, value("lcm(12;18)")!!, 0.0)
        assertEquals(0.0, value("lcm(0;5)")!!, 0.0)
        assertEquals(5.0, value("gcd(-5;0)")!!, 0.0)
        assertEquals(252.0, value("ncr(10;5)")!!, 0.0)
        assertEquals(1.0 / 2, value("ncr(4;2)÷12")!!, 0.0)
    }

    @Test
    fun combinationsRefuseWhatHasNoMeaning() {
        assertEquals(CalcEngine.Result.Failed(CalcEngine.Error.Domain), CalcEngine.evaluate("ncr(2;5)"))
        assertEquals(CalcEngine.Result.Failed(CalcEngine.Error.Domain), CalcEngine.evaluate("ncr(2.5;1)"))
        assertEquals(CalcEngine.Result.Failed(CalcEngine.Error.Domain), CalcEngine.evaluate("gcd(1.5;3)"))
        assertEquals(CalcEngine.Result.Failed(CalcEngine.Error.Syntax), CalcEngine.evaluate("ncr(5)"))
        assertEquals(CalcEngine.Result.Failed(CalcEngine.Error.Syntax), CalcEngine.evaluate("sin(1;2)"))
        assertEquals(CalcEngine.Result.Failed(CalcEngine.Error.Overflow), CalcEngine.evaluate("ncr(2000;1000)"))
        assertEquals(CalcEngine.Result.Failed(CalcEngine.Error.Overflow), CalcEngine.evaluate("npr(1000;900)"))
    }

    @Test
    fun randTakesItsNumberFromTheEngine() {
        CalcEngine.random = { 0.25 }
        try {
            assertEquals(0.5, value("2rand")!!, 0.0)
        } finally {
            CalcEngine.random = Math::random
        }
    }

    @Test
    fun theKeysTypeTheSeparatorAndBackspaceTakesAWholeName() {
        val s = session()
        s.function("ncr"); s.digit('5'); s.separator(); s.digit('2')
        assertEquals("ncr(5;2", s.expression)
        assertTrue(s.equals())
        assertEquals("10", s.expression)
        val r = session()
        r.constant("rand"); r.backspace()
        assertEquals("", r.expression)
    }

    // --- fractions and decimals

    @Test
    fun fractionOnlyWhenExact() {
        assertEquals(3L to 4L, CalcEngine.fraction(0.75))
        assertEquals(-1L to 3L, CalcEngine.fraction(-1.0 / 3))
        assertEquals(7L to 2L, CalcEngine.fraction(3.5))
        assertNull(CalcEngine.fraction(2.0))
        assertNull(CalcEngine.fraction(Math.PI))
        assertNull(CalcEngine.fraction(0.123456789))
        assertNull(CalcEngine.fraction(1.0 / 1001, 1000))
    }

    @Test
    fun placesRoundForGood() {
        assertEquals("3.50", CalcEngine.format(3.5, null, 2))
        assertEquals("0.3333", CalcEngine.format(1.0 / 3, null, 4))
        assertEquals("0.00", CalcEngine.format(-0.0001, null, 2))
        assertEquals("1.5E+3", CalcEngine.format(1500.0, null, CalcEngine.SCIENTIFIC))
        assertEquals("1.2E-3", CalcEngine.format(0.0012, null, CalcEngine.SCIENTIFIC))
        assertEquals("0.3", CalcEngine.format(0.1 + 0.2, null, CalcEngine.AUTO))
        // The scientific form is read back by the engine.
        assertEquals(1500.0, value("1.5E+3")!!, 0.0)
        val s = session()
        s.places = 2
        s.typeAll("10/4=")
        assertEquals("2.50", s.expression)
    }

    // --- cursor

    @Test
    fun aKeyWritesAtTheCursor() {
        val s = session()
        s.typeAll("1234")
        s.moveCursor(-1); s.moveCursor(-1)
        assertEquals(2, s.cursor)
        s.digit('9')
        assertEquals("12934", s.expression)
        assertEquals(3, s.cursor)
        s.backspace()
        assertEquals("1234", s.expression)
        assertEquals(2, s.cursor)
        s.moveCursor(1); s.moveCursor(1)
        assertEquals(4, s.cursor)
        s.digit('5')
        assertEquals("12345", s.expression)
    }

    @Test
    fun theCursorJumpsAWholeFunctionAndEqualsPutsItBack() {
        val s = session()
        s.typeAll("2+")
        s.function("sin"); s.digit('3'); s.digit('0')
        s.moveCursor(-1); s.moveCursor(-1); s.moveCursor(-1)
        assertEquals(2, s.cursor)
        s.operator('×')
        assertEquals("2×sin(30", s.expression)
        s.moveCursor(1)
        assertEquals(s.expression.length - "30".length, s.cursor)
        s.clear()
        s.typeAll("12")
        s.moveCursor(-1)
        assertTrue(s.equals())
        assertEquals(s.expression.length, s.cursor)
    }

    // --- clear, undo, memories, history

    @Test
    fun clearCanBeTakenBack() {
        val s = session()
        s.typeAll("12+3=")
        val e = s.expression; val f = s.finished; val l = s.lastExpression; val a = s.ans
        s.clear()
        assertEquals("", s.expression)
        s.restore(e, f, l, a)
        assertEquals("15", s.expression)
        assertTrue(s.finished)
        assertEquals(15.0, s.ans, 0.0)
    }

    @Test
    fun fiveMemoriesKeepTheirOwnValue() {
        val s = session()
        s.typeAll("2+3")
        s.slotStore(0)
        s.clear(); s.typeAll("7")
        s.slotStore(4)
        s.clear()
        s.slotRecall(0)
        assertEquals("5", s.expression)
        s.operator('+'); s.slotRecall(4)
        assertEquals("5+7", s.expression)
        s.slotClear(0)
        assertEquals(0.0, s.slots[0], 0.0)
        assertEquals(7.0, s.slots[4], 0.0)
    }

    @Test
    fun historyCanBeLeftOutAndLinesCanBePinned() {
        val s = CalcSession(clock = { 1000L })
        s.keepHistory = false
        s.typeAll("1+1=")
        assertTrue(s.history.isEmpty())
        s.keepHistory = true
        s.clear(); s.typeAll("1+1="); s.clear(); s.typeAll("2+2="); s.clear(); s.typeAll("3+3=")
        val old = s.history.last()
        assertEquals("1+1", old.expression)
        s.togglePin(old)
        assertTrue(s.history.first().pinned)
        s.clear(); s.typeAll("4+4=")
        assertEquals("1+1", s.history.first().expression)
        assertEquals("4+4", s.history[1].expression)
        s.togglePin(s.history.first())
        assertFalse(s.history.any { it.pinned })
    }

    @Test
    fun oldLinesGoButPinnedAndUndatedStay() {
        val day = 86_400_000L
        val now = 100 * day
        val lines = listOf(
            CalcSession.Entry("a", "1", now - 2 * day), CalcSession.Entry("b", "2", now - 10 * day),
            CalcSession.Entry("c", "3", now - 10 * day, pinned = true), CalcSession.Entry("d", "4", 0L),
        )
        assertEquals(listOf("a", "c", "d"), CalcMore.expire(lines, 7, now).map { it.expression })
        assertEquals(4, CalcMore.expire(lines, 0, now).size)
        assertEquals("1+1 = 2", CalcMore.share(CalcSession.Entry("1+1", "2")))
    }

    // --- tax, loan, hours

    @Test
    fun taxAndDiscount() {
        val gross = CalcMore.vatAdd(100.0, 22.0)!!
        assertEquals(122.0, gross.gross, 1e-9)
        assertEquals(22.0, gross.vat, 1e-9)
        val net = CalcMore.vatSplit(122.0, 22.0)!!
        assertEquals(100.0, net.net, 1e-9)
        assertEquals(22.0, net.vat, 1e-9)
        val d = CalcMore.discount(80.0, 25.0)!!
        assertEquals(60.0, d.first, 1e-9)
        assertEquals(20.0, d.second, 1e-9)
        assertNull(CalcMore.discount(80.0, 101.0))
        assertNull(CalcMore.vatAdd(100.0, -1.0))
    }

    @Test
    fun loanPaysOffToZero() {
        val loan = CalcMore.loan(10_000.0, 6.0, 12)!!
        assertEquals(860.66, loan.payment, 0.01)
        assertEquals(0.0, loan.schedule.last().balance, 1e-9)
        assertEquals(12, loan.schedule.size)
        assertEquals(loan.payment * 12 - 10_000.0, loan.totalInterest, 0.05)
        assertEquals(100.0, CalcMore.loan(1200.0, 0.0, 12)!!.payment, 1e-9)
        assertNull(CalcMore.loan(0.0, 5.0, 12))
        assertNull(CalcMore.loan(1000.0, 5.0, 601))
    }

    @Test
    fun hoursAddSubtractAndCrossMidnight() {
        assertEquals(5400L, CalcMore.parseTime("1:30"))
        assertEquals(37_815L, CalcMore.parseTime("10:30:15"))
        assertNull(CalcMore.parseTime("1:75"))
        assertNull(CalcMore.parseTime("a"))
        assertNull(CalcMore.parseTime("1::2"))
        assertEquals("25:00:00", CalcMore.formatTime(CalcMore.parseTime("13:30")!! + CalcMore.parseTime("11:30")!!))
        assertEquals("-0:30:00", CalcMore.formatTime(CalcMore.parseTime("1:00")!! - CalcMore.parseTime("1:30")!!))
        assertEquals(8 * 3600L, CalcMore.clockSpan(CalcMore.parseTime("22:00")!!, CalcMore.parseTime("6:00")!!))
        assertEquals(0L, CalcMore.clockSpan(3600L, 3600L))
    }

    // --- converter

    @Test
    fun fuelUseIsInverseNotLinear() {
        val u = ConvertTable.bySymbol.getValue(ConvertTable.Kind.Fuel)
        assertEquals(10.0, ConvertTable.convert(10.0, u.getValue("km/l"), u.getValue("l/100km")), 1e-9)
        assertEquals(5.0, ConvertTable.convert(20.0, u.getValue("km/l"), u.getValue("l/100km")), 1e-9)
        assertEquals(23.5215, ConvertTable.convert(10.0, u.getValue("l/100km"), u.getValue("mpg US")), 1e-3)
        assertEquals(28.2481, ConvertTable.convert(10.0, u.getValue("l/100km"), u.getValue("mpg UK")), 1e-3)
        assertFalse(ConvertTable.convert(0.0, u.getValue("l/100km"), u.getValue("km/l")).isFinite())
    }

    @Test
    fun resultGoesToTheConverterAsAPlainAmount() {
        assertEquals("1500", CalcMore.amountOf("1.5E+3"))
        assertEquals("-0.25", CalcMore.amountOf("−0.25"))
        assertNull(CalcMore.amountOf("1E+30"))
        assertNull(CalcMore.amountOf("abc"))
    }

    // --- programmer

    @Test
    fun wideNumbersWrapAndShowTwosComplement() {
        assertEquals(-1L, CalcMore.parseWide("FF", 16, 8))
        assertEquals(-128L, CalcMore.parseWide("80", 16, 8))
        assertNull(CalcMore.parseWide("100", 16, 8))
        assertNull(CalcMore.parseWide("-129", 10, 8))
        assertEquals(-1L, CalcMore.parseWide("FFFFFFFFFFFFFFFF", 16, 64))
        assertEquals("FF", CalcMore.formatWide(-1L, 16, 8))
        assertEquals("FFFFFFFFFFFFFFFF", CalcMore.formatWide(-1L, 16, 64))
        assertEquals("-1", CalcMore.formatWide(-1L, 10, 32))
        assertEquals("11111111", CalcMore.formatWide(255L, 2, 8).let { CalcMore.formatWide(CalcMore.parseWide(it, 2, 8)!!, 2, 8) })
        assertEquals(-128L, CalcMore.applyWide(127L, Op.Add, 1L, 8))
        assertNull(CalcMore.applyWide(1L, Op.Shl, 8L, 8))
        assertEquals(-2L, CalcMore.applyWide(1L, Op.Not, 0L, 16))
        assertEquals(0b101L, CalcMore.flipBit(0b001L, 2, 8))
        assertEquals(-128L, CalcMore.flipBit(0L, 7, 8))
    }

    // --- two graphs

    @Test
    fun twoGraphsCross() {
        val x = CalcMore.crossing("x", "2-x", -5.0, 5.0, Angle.Radians)
        assertNotNull(x)
        assertEquals(1.0, x!!, 1e-6)
        assertNull(CalcMore.crossing("x", "x+1", -5.0, 5.0, Angle.Radians))
        // An asymptote is not a crossing.
        assertNull(CalcMore.crossing("1÷x", "0", -1.0, 1.0, Angle.Radians))
        assertEquals(4.0, CalcMore.valueAt("x^2", 2.0, Angle.Radians)!!, 1e-12)
        assertNull(CalcMore.valueAt("ln(x)", -1.0, Angle.Radians))
    }
}
