package com.metrowin.launcher.wallet

import android.content.Context
import com.metrowin.launcher.data.ReminderStore
import com.metrowin.launcher.data.Reminders
import com.metrowin.launcher.notifications.Alerts
import java.time.LocalDate
import java.time.ZoneId

/**
 * The warning that a card ends: one reminder of the launcher a week before the last day, at nine in the morning, that says the name of the card and nothing else.
 * It is kept in the list of reminders (so it comes back after a reboot) and its number in [Card.reminderId].
 */
object WalletAlerts {
    const val DAYS_BEFORE = 7L
    private const val HOUR = 9
    private val lock = Any()

    /** When the warning of [card] rings (epoch milliseconds), or 0 when there is none: no end date, or that moment has passed. */
    fun alertAt(card: Card, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        if (card.expiry == 0L) return 0L
        val at = LocalDate.ofEpochDay(card.expiry - DAYS_BEFORE).atTime(HOUR, 0).atZone(zone).toInstant().toEpochMilli()
        return if (at > now) at else 0L
    }

    /**
     * [next] with the reminders made to match, when [enabled]: a card that is new or whose name or end date changed since [before] loses its old
     * reminder and gets a new one; a card that went from [before] loses it; with [enabled] false no card keeps one.
     */
    fun sync(context: Context, before: List<Card>, next: List<Card>, enabled: Boolean, now: Long = System.currentTimeMillis()): List<Card> = synchronized(lock) {
        if (!enabled && next.none { it.reminderId != 0L } && before.none { it.reminderId != 0L }) return next
        val store = ReminderStore(context)
        var list = store.load()
        val kept = next.map { it.id }.toSet()
        val drop = before.filter { it.id !in kept && it.reminderId != 0L }.map { it.reminderId }.toMutableList()
        val prior = before.associateBy { it.id }
        val result = next.map { card ->
            val old = prior[card.id]
            val same = old != null && old.expiry == card.expiry && old.name == card.name && card.reminderId == old.reminderId
            if (enabled && same) return@map card
            if (card.reminderId != 0L) drop += card.reminderId
            val at = if (enabled) alertAt(card, now) else 0L
            if (at == 0L) return@map card.copy(reminderId = 0L)
            val fresh = Reminders.nextId(list)
            list = Reminders.add(list, card.name, at)
            list.firstOrNull { it.id == fresh }?.let { Alerts.scheduleReminder(context, it); card.copy(reminderId = fresh) } ?: card.copy(reminderId = 0L)
        }
        if (drop.isNotEmpty() || result != next) {
            drop.forEach { Alerts.cancelReminder(context, it) }
            // A reminder that was just added keeps its number, which a dropped one may have had: only the ones no card holds now go.
            val held = result.map { it.reminderId }.toSet()
            list = list.filter { it.id !in drop || it.id in held }
            store.save(list)
        }
        result
    }
}
