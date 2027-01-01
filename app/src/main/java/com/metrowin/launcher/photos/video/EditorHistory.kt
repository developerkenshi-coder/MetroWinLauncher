package com.metrowin.launcher.photos.video

/** The steps of an editing session for undo and redo: [past] oldest first, the [present], and what was undone ([future], nearest first). Every call gives a new history. */
data class History<T>(val present: T, val past: List<T> = emptyList(), val future: List<T> = emptyList()) {
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    /** A new present; the one before it can be undone, what was undone before is forgotten. A value equal to the present changes nothing. Only the last [LIMIT] steps are kept. */
    fun push(next: T): History<T> = if (next == present) this else History(next, (past + present).takeLast(LIMIT), emptyList())

    /** Changes the present without making a step of its own (a slider being dragged: the whole drag is one step, begun by [push]). */
    fun replace(next: T): History<T> = if (next == present) this else copy(present = next)

    fun undo(): History<T> = if (past.isEmpty()) this else History(past.last(), past.dropLast(1), listOf(present) + future)

    fun redo(): History<T> = if (future.isEmpty()) this else History(future.first(), past + present, future.drop(1))

    companion object { const val LIMIT = 60 }
}
