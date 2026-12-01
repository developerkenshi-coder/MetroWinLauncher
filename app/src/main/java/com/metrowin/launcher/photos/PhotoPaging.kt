package com.metrowin.launcher.photos

/**
 * How many pictures the hub holds and how they are read. The first screen needs a few hundred: they are read at once and shown, then the rest comes in growing pieces while the
 * page is already usable, up to a most that depends on the memory the phone gives the app (or on what the user chose). Pure, so the rules are tested.
 */
object PhotoPaging {
    /** The pictures of the first piece: what the screen shows right away. */
    const val FIRST = 600

    /** A library of at most this many pictures is worked out on the main thread (it takes a moment); a bigger one on another. */
    const val SYNC_MAX = 1_500

    /** What the user can choose to load at most; 0 leaves it to the phone. */
    val CHOICES = listOf(0, 5_000, 15_000, 50_000, 200_000)

    /** The most pictures held, by the heap the system gives the app ([memoryClassMb]) and whether the phone is a low memory one. A picture takes about 300 bytes. */
    fun auto(memoryClassMb: Int, lowRam: Boolean): Int = when {
        lowRam || memoryClassMb < 128 -> 3_000
        memoryClassMb < 192 -> 8_000
        memoryClassMb < 256 -> 15_000
        memoryClassMb < 384 -> 30_000
        else -> 60_000
    }

    fun cap(choice: Int, memoryClassMb: Int, lowRam: Boolean): Int = if (choice > 0) choice else auto(memoryClassMb, lowRam)

    /** How many pictures the next piece reads when [loaded] are held and [cap] is the most: small first, then bigger, never past the cap. */
    fun nextPage(loaded: Int, cap: Int): Int = minOf(
        cap - loaded,
        when {
            loaded < FIRST -> FIRST
            loaded < 2_400 -> 1_800
            loaded < 6_400 -> 4_000
            else -> 8_000
        },
    ).coerceAtLeast(0)

    /** What a reading must reach: the whole [cap] the first time or after the cap grew, what is held (and at least the first piece) for a change of the gallery. */
    fun target(held: Int, cap: Int, capGrew: Boolean): Int = if (held == 0 || capGrew) cap else maxOf(held, FIRST).coerceAtMost(cap)
}
