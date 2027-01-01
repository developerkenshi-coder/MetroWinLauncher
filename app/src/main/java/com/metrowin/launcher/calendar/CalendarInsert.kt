package com.metrowin.launcher.calendar

/** The new event another app asks for (the extras of an ACTION_INSERT of the events), made into the event the form opens on. Pure, so it is tested. */
object CalendarInsert {
    /** Where a time past this is taken as a mistake of the caller (seconds instead of milliseconds, or none): the year 3000. */
    private const val MAX_MS = 32_503_680_000_000L

    /**
     * [begin] and [end] are the milliseconds the caller gave (null or not above 0: none). Without a start the event begins at [fallbackStart];
     * without an end, or with one before the start, it lasts the usual length (a day for an all-day one).
     */
    fun event(title: String?, begin: Long?, end: Long?, allDay: Boolean, location: String?, description: String?, fallbackStart: Long): CalEvent {
        val day = 86_400_000L
        val start = begin?.takeIf { it in 1 until MAX_MS } ?: fallbackStart
        val to = end?.takeIf { it in (start + 1) until MAX_MS } ?: (start + if (allDay) day else CalendarDefaults.DURATION_MS)
        return CalEvent(0L, 0L, title.orEmpty().take(200), start, to, allDay, location.orEmpty().take(200), description.orEmpty().take(2_000))
    }
}
