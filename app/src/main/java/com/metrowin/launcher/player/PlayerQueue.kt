package com.metrowin.launcher.player

import kotlin.random.Random

/** One thing to play: a song or a video of the phone, or a file that was opened with the player. [uri] is what MediaPlayer is given. */
data class PlayItem(
    val uri: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val albumId: Long = 0L,
    val durationMs: Long = 0L,
    val video: Boolean = false,
    /** The id in MediaStore, 0 for a file that is not in it. */
    val mediaId: Long = 0L,
)

enum class Repeat { Off, All, One }

/**
 * The queue of the player: the items, the one that plays, shuffle and repeat. Shuffle keeps its own order (the item that plays first, the
 * rest mixed), so going back after a shuffle returns to what was heard. Pure, so it is tested without a phone.
 */
class PlayerQueue(private val random: Random = Random.Default) {
    var items: List<PlayItem> = emptyList()
        private set
    var index: Int = -1
        private set
    var shuffle: Boolean = false
        private set
    var repeat: Repeat = Repeat.Off

    /** The order the items are played in (indexes into [items]) and where in it the item that plays is. */
    private var order: List<Int> = emptyList()
    private var at: Int = -1

    val current: PlayItem? get() = items.getOrNull(index)

    /** The item that plays is the last one in the order of play (repeat aside). */
    val isLast: Boolean get() = at >= order.lastIndex

    fun set(list: List<PlayItem>, start: Int, shuffle: Boolean = this.shuffle) {
        items = list
        index = if (list.isEmpty()) -1 else start.coerceIn(0, list.lastIndex)
        this.shuffle = shuffle
        rebuild()
    }

    private fun rebuild() {
        order = if (index < 0) emptyList() else if (shuffle) listOf(index) + items.indices.filter { it != index }.shuffled(random) else items.indices.toList()
        at = if (index < 0) -1 else if (shuffle) 0 else index
    }

    fun setShuffle(on: Boolean) {
        if (on == shuffle) return
        shuffle = on
        rebuild()
    }

    /**
     * Goes to the next item; false when there is none (the queue ends). [auto] is the item ending by itself: with repeat one it plays again,
     * while a touch on "next" goes on to the following one.
     */
    fun next(auto: Boolean): Boolean {
        if (index < 0) return false
        if (auto && repeat == Repeat.One) return true
        if (at + 1 < order.size) { at++; index = order[at]; return true }
        // The end of the queue: with repeat "all" (or a touch on next with repeat "one") it starts again, a shuffled queue mixed anew.
        if (repeat == Repeat.Off) return false
        val first = order.first()
        if (shuffle) order = listOf(first) + items.indices.filter { it != first }.shuffled(random)
        at = 0
        index = order[0]
        return true
    }

    /** The place in [items] of the item that follows when this one ends by itself, without moving; null when the queue ends, repeat is "one", or a shuffled queue starts again (its new order is not known yet). */
    fun peekNext(): Int? {
        if (index < 0 || repeat == Repeat.One) return null
        if (at + 1 < order.size) return order[at + 1]
        return if (repeat == Repeat.All && !shuffle) order.firstOrNull() else null
    }

    /** Goes to the item before; false when this is the first (and nothing wraps), the player then plays it again from its start. */
    fun previous(): Boolean {
        if (index < 0) return false
        if (at > 0) { at--; index = order[at]; return true }
        if (repeat == Repeat.All) { at = order.lastIndex; index = order[at]; return true }
        return false
    }

    fun jump(to: Int): Boolean {
        if (to !in items.indices) return false
        index = to
        at = order.indexOf(to).takeIf { it >= 0 } ?: 0
        return true
    }

    /** Puts [item] right after the one that plays ("play next"). */
    fun playNext(item: PlayItem) {
        if (items.isEmpty()) return set(listOf(item), 0)
        val place = index + 1
        items = items.toMutableList().also { it.add(place, item) }
        order = order.map { if (it >= place) it + 1 else it }.toMutableList().also { it.add(at + 1, place) }
    }

    /** Puts [item] at the end of the queue. */
    fun append(item: PlayItem) {
        if (items.isEmpty()) return set(listOf(item), 0)
        items = items + item
        order = order + items.lastIndex
    }

    /** Moves the item to another place of the list; the one that plays stays the same, and without shuffle the order follows. */
    fun move(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices || from == to) return
        items = items.toMutableList().also { it.add(to, it.removeAt(from)) }
        fun moved(i: Int) = when {
            i == from -> to
            from < to && i in (from + 1)..to -> i - 1
            from > to && i in to until from -> i + 1
            else -> i
        }
        index = moved(index)
        order = if (shuffle) order.map(::moved) else items.indices.toList()
        at = order.indexOf(index)
    }

    /** Only the item that plays is left. */
    fun keepCurrent() {
        val item = current ?: return
        set(listOf(item), 0)
    }

    /** Takes the item out; true when it was the one that plays (then [current] is the one that follows it, or none). */
    fun remove(position: Int): Boolean {
        if (position !in items.indices) return false
        val wasCurrent = position == index
        val orderPlace = order.indexOf(position)
        items = items.toMutableList().also { it.removeAt(position) }
        order = order.filter { it != position }.map { if (it > position) it - 1 else it }
        if (items.isEmpty()) { index = -1; at = -1; return wasCurrent }
        when {
            wasCurrent -> { at = orderPlace.coerceAtMost(order.lastIndex); index = order[at] }
            else -> { if (orderPlace in 0 until at) at--; index = order[at] }
        }
        return wasCurrent
    }

    fun clear() = set(emptyList(), 0)
}
