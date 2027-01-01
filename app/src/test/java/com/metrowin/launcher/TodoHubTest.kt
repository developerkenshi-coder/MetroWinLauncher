package com.metrowin.launcher

import com.metrowin.launcher.todo.Pomodoro
import com.metrowin.launcher.todo.Priority
import com.metrowin.launcher.todo.Repeat
import com.metrowin.launcher.todo.Snooze
import com.metrowin.launcher.todo.SpokenDate
import com.metrowin.launcher.todo.Sub
import com.metrowin.launcher.todo.TodoFormats
import com.metrowin.launcher.todo.TodoFormats.Format
import com.metrowin.launcher.todo.TodoItem
import com.metrowin.launcher.todo.TodoSeal
import com.metrowin.launcher.todo.Todos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** The 20 improvements of the To do hub: the parts that are logic. "Now" is Sunday 1 November 2026, 12:00. */
class TodoHubTest {
    private val zone = ZoneId.of("Europe/Rome")
    private fun ms(m: Int, d: Int, h: Int = 0, min: Int = 0) = LocalDateTime.of(2026, m, d, h, min).atZone(zone).toInstant().toEpochMilli()
    private val now = ms(11, 1, 12)

    @Test fun `dates are understood in six languages`() {
        // weekday: Friday 6 November
        listOf("call Anna friday at 18", "chiama Anna venerdì alle 18", "Anna anrufen Freitag um 18", "llamar a Anna el viernes a las 18", "appeler Anna vendredi à 18", "ligar à Anna sexta-feira às 18")
            .forEach { assertEquals(it, ms(11, 6, 18), SpokenDate.parse(it, now, zone).due) }
        assertEquals("call Anna", SpokenDate.parse("call Anna next friday", now, zone).text)
        // a day and a month
        listOf("rent 15 March", "affitto 15 marzo", "Miete 15. März", "alquiler 15 de marzo", "loyer 15 mars", "renda 15 de março", "rent March 15")
            .forEach { assertEquals(it, LocalDateTime.of(2027, 3, 15, 9, 0).atZone(zone).toInstant().toEpochMilli(), SpokenDate.parse(it, now, zone).due) }
    }

    @Test fun `a length of time and a day with no hour`() {
        assertEquals(ms(11, 1, 14), SpokenDate.parse("pasta in 2 hours", now, zone).due)
        assertEquals("pasta", SpokenDate.parse("pasta tra 2 ore", now, zone).text)
        assertEquals(ms(11, 1, 14), SpokenDate.parse("Nudeln in 2 Stunden", now, zone).due)
        assertEquals(ms(11, 1, 14), SpokenDate.parse("pasta dans 2 heures", now, zone).due)
        assertEquals(ms(11, 4, 9), SpokenDate.parse("bin in 3 days", now, zone).due)
        val day = SpokenDate.parse("bin tomorrow", now, zone, allDayWhenNoTime = true)
        assertTrue(day.allDay); assertEquals(ms(11, 2), day.due)
        assertFalse(SpokenDate.parse("bin tomorrow", now, zone).allDay)
        assertEquals(0L, SpokenDate.parse("buy 2 apples", now, zone).due)
    }

    @Test fun `repeats every n, on chosen days, yearly, and counted from the day it is done`() {
        val due = ms(11, 2, 9)
        assertEquals(ms(11, 16, 9), Todos.nextDue(due, Repeat.Weekly, now, zone, every = 2))
        assertEquals(ms(11, 5, 9), Todos.nextDue(due, Repeat.Daily, now, zone, every = 3))
        // Wednesday or Friday after Monday the 2nd: Wednesday the 4th
        assertEquals(ms(11, 4, 9), Todos.nextDue(due, Repeat.Weekly, now, zone, days = 0b0010100))
        assertEquals(ms(11, 9, 9), Todos.nextDue(ms(11, 6, 9), Repeat.Weekly, now, zone, days = Todos.WEEKDAYS))
        assertEquals(LocalDateTime.of(2027, 11, 2, 9, 0).atZone(zone).toInstant().toEpochMilli(), Todos.nextDue(due, Repeat.Yearly, now, zone))
        // done on the 1st, due on the 2nd, every 3 days from the day it is done: the 4th
        assertEquals(ms(11, 4, 9), Todos.nextDue(due, Repeat.Daily, now, zone, every = 3, fromDone = true))
        val item = TodoItem(1, "x", done = true, due = due, repeat = Repeat.Weekly, every = 2, earlyId = 7)
        assertEquals(ms(11, 16, 9), Todos.spawn(item, 2, now, zone)!!.due)
        assertEquals(0L, Todos.spawn(item, 2, now, zone)!!.earlyId)
    }

    @Test fun `priority orders a group and old data stays normal`() {
        val items = listOf(TodoItem(1, "n"), TodoItem(2, "low", priority = Priority.Low), TodoItem(3, "high", priority = Priority.High))
        assertEquals(listOf("high", "n", "low"), Todos.open(items, null, now, zone).values.flatten().map { it.text })
        val back = Todos.decode(Todos.encode(items))
        assertEquals(Priority.High, back[2].priority)
        assertEquals(Priority.Normal, Todos.decode("[{\"id\":1,\"text\":\"old\"}]").single().priority)
    }

    @Test fun `new fields survive the json`() {
        val a = TodoItem(1, "a", due = ms(11, 3), allDay = true, every = 4, days = 5, fromDone = true, earlyMin = 30, earlyId = 9, spent = 120, repeat = Repeat.Weekly)
        assertEquals(a, Todos.decode(Todos.encode(listOf(a))).single())
    }

    @Test fun `a day with no hour is not late today and rings only at the chosen hour`() {
        val d = TodoItem(1, "d", due = ms(11, 1), allDay = true)
        assertEquals(Todos.Section.Today, Todos.section(d, now, zone))
        assertTrue(Todos.isLate(d, ms(11, 2, 1), zone))
        assertEquals(0L, Todos.ringAt(d, -1, zone))
        assertEquals(ms(11, 1, 8), Todos.ringAt(d, 8, zone))
        assertEquals(ms(11, 1, 9), Todos.morningOf(d.due, zone))
    }

    @Test fun `snooze choices`() {
        assertEquals(now + 600_000L, Snooze.Ten.until(now, zone))
        assertEquals(now + 3_600_000L, Snooze.Hour.until(now, zone))
        assertEquals(ms(11, 1, 20), Snooze.Evening.until(now, zone))
        assertEquals(ms(11, 2, 9), Snooze.Morning.until(now, zone))
    }

    @Test fun `steps move and many things are changed together`() {
        val subs = listOf(Sub("a"), Sub("b"), Sub("c"))
        assertEquals(listOf("b", "a", "c"), Todos.moveSub(subs, 1, -1).map { it.text })
        assertEquals(subs, Todos.moveSub(subs, 0, -1))
        val items = listOf(TodoItem(1, "a", due = 5, repeat = Repeat.Daily), TodoItem(2, "b"), TodoItem(3, "c"))
        val ids = setOf(1L, 2L)
        assertEquals(listOf("home", "home", ""), Todos.setList(items, ids, " home ").map { it.list })
        assertEquals(listOf(true, true, false), Todos.setStar(items, ids, true).map { it.starred })
        assertEquals(Repeat.None, Todos.setDue(items, ids, 0L)[0].repeat)
        assertEquals(listOf(3L), Todos.removeAll(items, ids).map { it.id })
    }

    @Test fun `pasted lines become items and what does not fit is counted`() {
        assertEquals(listOf("milk", "eggs", "1.5 kg rice"), Todos.lines("- milk\n\n* [ ] eggs\r\n1) \n 1.5 kg rice"))
        val full = List(Todos.MAX_ITEMS - 1) { TodoItem(it + 1L, "t$it") }
        val r = Todos.addAll(full, listOf("a", "b", "c"), 0L, "l", now, 1_000L)
        assertEquals(1, r.added); assertEquals(2, r.skipped); assertEquals(Todos.MAX_ITEMS, r.items.size)
    }

    @Test fun `a list is ticked off again and the old done ones go`() {
        val items = listOf(TodoItem(1, "a", done = true, list = "shop", completedAt = 5), TodoItem(2, "b", done = true, list = "home", completedAt = 5))
        val next = Todos.uncheckAll(items, "shop")
        assertFalse(next[0].done); assertEquals(0L, next[0].completedAt); assertTrue(next[1].done)
        val day = 86_400_000L
        val old = listOf(TodoItem(1, "x", done = true, completedAt = now - 40 * day), TodoItem(2, "y", done = true, completedAt = now - 2 * day), TodoItem(3, "z", done = true), TodoItem(4, "o"))
        assertEquals(listOf(2L, 3L, 4L), Todos.purge(old, now, 30).map { it.id })
        assertEquals(4, Todos.purge(old, now, 0).size)
    }

    @Test fun `search operators`() {
        val items = listOf(
            TodoItem(1, "milk", list = "shop", starred = true), TodoItem(2, "bread", list = "shop", due = ms(10, 30)),
            TodoItem(3, "call", list = "home", starred = true, due = ms(10, 31)),
        )
        assertEquals(listOf(1L, 2L), Todos.search(items, "@sh", now, zone).map { it.id })
        assertEquals(listOf(1L, 3L), Todos.search(items, "!", now, zone).map { it.id })
        assertEquals(listOf(2L, 3L), Todos.search(items, "tardi", now, zone).map { it.id })
        assertEquals(listOf(3L), Todos.search(items, "@home ! tardi call", now, zone).map { it.id })
        assertEquals(listOf(2L), Todos.search(items, "bread", now, zone).map { it.id })
    }

    @Test fun `stats for 30 days, the streak and the lists`() {
        val day = 86_400_000L
        val items = listOf(
            TodoItem(1, "a", done = true, completedAt = now), TodoItem(2, "b", done = true, completedAt = now - day, list = "x"),
            TodoItem(3, "c", done = true, completedAt = now - 2 * day, list = "x"), TodoItem(4, "d", done = true, completedAt = now - 10 * day),
        )
        val s = Todos.stats(items, now, 30, zone)
        assertEquals(30, s.perDay.size); assertEquals(4, s.doneWeek); assertEquals(3, s.streak)
        assertEquals(mapOf("" to 2, "x" to 2), s.perList.toMap())
        // nothing today yet: the streak runs to yesterday
        assertEquals(2, Todos.streak(items.drop(1), now, zone))
    }

    @Test fun `csv goes out and comes back, with quotes and line breaks`() {
        val items = listOf(TodoItem(1, "a, \"b\"", note = "x\ny", list = "l", starred = true, due = ms(11, 5, 18)), TodoItem(2, "day", due = ms(11, 6), allDay = true, done = true))
        val back = TodoFormats.parse(TodoFormats.export(items, Format.Csv, zone), now, zone)
        assertEquals(2, back.size)
        assertEquals("a, \"b\"", back[0].text); assertEquals("x\ny", back[0].note); assertEquals(ms(11, 5, 18), back[0].due); assertTrue(back[0].starred)
        assertTrue(back[1].allDay); assertTrue(back[1].done); assertEquals(ms(11, 6), back[1].due)
    }

    @Test fun `icalendar todos go out and come back`() {
        val items = listOf(
            TodoItem(1, "pay; rent, now", due = ms(11, 5, 18), priority = Priority.High, list = "home", note = "two\nlines", repeat = Repeat.Weekly, every = 2, days = 0b0000101),
            TodoItem(2, "day", due = ms(11, 6), allDay = true, done = true, completedAt = ms(11, 1, 10), starred = true),
        )
        val text = TodoFormats.export(items, Format.Ics, zone)
        assertTrue(text.contains("BEGIN:VTODO") && text.contains("RRULE:FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE"))
        val back = TodoFormats.parse(text, now, zone)
        assertEquals(2, back.size)
        with(back[0]) {
            assertEquals("pay; rent, now", this.text); assertEquals(ms(11, 5, 18), due); assertEquals(Priority.High, priority); assertEquals("home", list)
            assertEquals("two\nlines", note); assertEquals(Repeat.Weekly, repeat); assertEquals(2, every); assertEquals(0b0000101, days)
        }
        assertTrue(back[1].allDay); assertEquals(ms(11, 6), back[1].due); assertTrue(back[1].done); assertTrue(back[1].starred)
    }

    @Test fun `a date alone is a day with no hour, in markdown and todo txt`() {
        val items = listOf(TodoItem(1, "d", due = ms(11, 6), allDay = true))
        assertTrue(TodoFormats.parse(TodoFormats.export(items, Format.Markdown, zone), now, zone).single().allDay)
        val txt = TodoFormats.export(items, Format.TodoTxt, zone)
        assertFalse(txt.contains("at:"))
        assertTrue(TodoFormats.parse(txt, now, zone).single().allDay)
    }

    @Test fun `a copy under a password opens only with it`() {
        val items = listOf(TodoItem(1, "secret", reminderId = 5, earlyId = 6, due = ms(11, 5, 9)))
        val bytes = TodoSeal.seal(items, "pw")
        assertTrue(TodoSeal.isSealed(bytes))
        assertFalse(String(bytes).contains("secret"))
        val back = TodoSeal.open(bytes, "pw").single()
        assertEquals("secret", back.text); assertEquals(0L, back.reminderId); assertEquals(0L, back.earlyId)
        val wrong = runCatching { TodoSeal.open(bytes, "no") }
        assertTrue(wrong.isFailure)
    }

    @Test fun `the timer counts down and credits at most one period`() {
        assertEquals(1500L, Pomodoro.left(now + 1_500_000L, now))
        assertEquals(0L, Pomodoro.left(now - 5, now))
        assertEquals(Pomodoro.WORK, Pomodoro.spent(now - 10 * Pomodoro.WORK * 1000L, now))
        assertEquals("25:00", Pomodoro.clock(1500L))
        assertEquals(150L, Todos.spend(TodoItem(1, "a", spent = 100L), 50L).spent)
    }
}
