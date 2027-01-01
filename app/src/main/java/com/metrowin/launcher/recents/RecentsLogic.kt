package com.metrowin.launcher.recents

import android.view.KeyEvent
import com.metrowin.launcher.data.RecentTasks

/** The rules of the recent apps that need no screen: what a key does, how many columns, how old a card is, what "close all" spares. */
internal object RecentsLogic {
    enum class KeyAction { Close, Exit, None }

    /** Delete closes the card in focus, Escape leaves the screen (Enter opens it: the press of the card does that by itself). */
    fun key(keyCode: Int): KeyAction = when (keyCode) {
        KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL -> KeyAction.Close
        KeyEvent.KEYCODE_ESCAPE -> KeyAction.Exit
        else -> KeyAction.None
    }

    /** Columns of cards for a window [widthDp] wide: two on a phone, more on a tablet, an unfolded phone or a phone turned on its side. */
    fun columns(widthDp: Int, large: Boolean = false): Int = when {
        // Tablets: cards big enough to read the picture.
        large -> (widthDp / LARGE_CARD_DP).coerceIn(2, 4)
        widthDp >= 840 -> 4
        widthDp >= 600 -> 3
        else -> 2
    }

    private const val LARGE_CARD_DP = 400

    /** Which half of the screen a card dragged by [dx] from the centre [center] asks for: -1 left, 1 right, 0 neither. */
    fun side(center: Float, dx: Float, card: Float, screen: Float): Int {
        val at = center + dx
        return when {
            kotlin.math.abs(dx) < card * 0.3f -> 0
            at < screen * 0.3f -> -1
            at > screen * 0.7f -> 1
            else -> 0
        }
    }

    enum class Scale { Now, Minutes, Hours, Days }

    class Age(val scale: Scale, val count: Int)

    /** How long ago [last] was, in the unit that reads best; null for a time that is not known. */
    fun age(last: Long, now: Long): Age? {
        if (last <= 0L) return null
        val minutes = ((now - last).coerceAtLeast(0L) / 60_000L).toInt()
        return when {
            minutes < 1 -> Age(Scale.Now, 0)
            minutes < 60 -> Age(Scale.Minutes, minutes)
            minutes < 24 * 60 -> Age(Scale.Hours, minutes / 60)
            else -> Age(Scale.Days, minutes / (24 * 60))
        }
    }

    /** Whole minutes of [ms]. */
    fun minutes(ms: Long): Int = (ms / 60_000L).toInt()

    /** The apps "close all" must leave alone: the ones that play (a media session), and in a call the phone app and the one in front. */
    fun spared(media: Set<String>, inCall: Boolean, dialer: String?, front: String?): Set<String> =
        media + if (inCall) listOfNotNull(dialer, front) else emptyList()

    /** A card "close all" ends: no note (a drive going on), not locked, not spared. */
    fun closable(key: String, hasNote: Boolean, locked: Boolean, spared: Set<String>): Boolean = !hasNote && !locked && key !in spared

    /** Cards by the minutes of use in the last week (apps without any, and mini apps, after those with some, each by the last use). */
    fun byUse(cards: List<RecentTasks.Card>, week: Map<String, Long>): List<RecentTasks.Card> =
        cards.sortedWith(compareByDescending<RecentTasks.Card> { week[it.packageName] ?: 0L }.thenByDescending { it.last })

    /** The apps left alone for [hours] or more: [lastUsed] (package to time), minus [keep]. */
    fun idle(lastUsed: Map<String, Long>, now: Long, hours: Int, keep: Set<String>): List<String> =
        lastUsed.filter { (pkg, last) -> pkg !in keep && now - last >= hours * 3_600_000L }.keys.sorted()

    /**
     * The apps that have a service in front now: [events] (package, service, true for started and false for stopped, oldest first). A service that
     * was started and not stopped since is running.
     */
    fun runningServices(events: List<Triple<String, String, Boolean>>): List<String> {
        val up = LinkedHashSet<Pair<String, String>>()
        for ((pkg, service, started) in events) if (started) up += pkg to service else up -= pkg to service
        return up.map { it.first }.distinct()
    }

    /** What closing everything freed: never negative (other apps may have taken memory in the meantime). */
    fun gain(before: Long, after: Long): Long = (after - before).coerceAtLeast(0L)

    /** The value after [current] in [options], round again; the first when [current] is not one of them. */
    fun next(options: List<Int>, current: Int): Int = options[(options.indexOf(current) + 1) % options.size]

    /** The pictures a card may show: not those of apps the user marked (packages), nor of the mini apps marked (`mini:<id>`). */
    fun <T> pictures(all: Map<String, T>, noApp: Set<String>, noMini: Set<String>): Map<String, T> =
        all.filterKeys { key -> if (key.startsWith("mini:")) key.removePrefix("mini:") !in noMini else key !in noApp }
}
