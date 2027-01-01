package com.metrowin.launcher.calendar

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** The month or the week as one landscape A4 page: a grid of days with the events of each, to print or to send. Only what the user chose to print goes in it. */
object CalendarPdf {
    private const val W = 842
    private const val H = 595
    private const val MARGIN = 28f

    /** The lines of one day cell: an all-day event by its title, a timed one by its start and its title; the rest are counted in "+n" when more than [max]. */
    fun cellLines(events: List<CalEvent>, day: LocalDate, zone: ZoneId, time: (Long) -> String, max: Int): List<String> {
        val all = CalendarLogic.on(events, day, zone).map { if (it.allDay) it.title.ifBlank { "·" } else time(it.start) + " " + it.title.ifBlank { "·" } }
        return if (all.size <= max || max < 1) all else all.take(max - 1) + "+${all.size - max + 1}"
    }

    /** The rows of days of a month (see [CalendarLogic.weeks]) or of one week. */
    fun monthRows(month: YearMonth, first: DayOfWeek) = CalendarLogic.weeks(month, first)
    fun weekRows(day: LocalDate, first: DayOfWeek) = listOf(CalendarLogic.week(day, first))

    fun write(title: String, rows: List<List<LocalDate>>, month: YearMonth?, events: List<CalEvent>, zone: ZoneId, first: DayOfWeek, time: (Long) -> String, out: OutputStream) {
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, 1).create())
            val c = page.canvas
            val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF000000.toInt() }
            val line = Paint().apply { color = 0xFF808080.toInt(); strokeWidth = 0.6f; style = Paint.Style.STROKE }
            ink.textSize = 20f; ink.typeface = Typeface.DEFAULT_BOLD
            c.drawText(title, MARGIN, MARGIN + 18f, ink)
            val top = MARGIN + 34f
            val colW = (W - 2 * MARGIN) / 7f
            ink.textSize = 10f
            for (i in 0 until 7) c.drawText(DayOfWeek.of((first.value - 1 + i) % 7 + 1).getDisplayName(TextStyle.SHORT, Locale.getDefault()), MARGIN + colW * i + 4f, top + 10f, ink)
            val gridTop = top + 16f
            val rowH = (H - MARGIN - gridTop) / rows.size
            val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 8f; color = 0xFF000000.toInt() }
            val maxLines = ((rowH - 16f) / 10f).toInt().coerceAtLeast(1)
            rows.forEachIndexed { r, week ->
                week.forEachIndexed { i, day ->
                    val x = MARGIN + colW * i
                    val y = gridTop + rowH * r
                    c.drawRect(x, y, x + colW, y + rowH, line)
                    ink.typeface = if (month == null || YearMonth.from(day) == month) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    ink.color = if (month == null || YearMonth.from(day) == month) 0xFF000000.toInt() else 0xFF909090.toInt()
                    ink.textSize = 10f
                    c.drawText(day.dayOfMonth.toString(), x + 3f, y + 11f, ink)
                    cellLines(events, day, zone, time, maxLines).forEachIndexed { n, text ->
                        val fit = small.breakText(text, true, colW - 6f, null)
                        c.drawText(text.take(fit), x + 3f, y + 22f + n * 10f, small)
                    }
                }
            }
            doc.finishPage(page)
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
