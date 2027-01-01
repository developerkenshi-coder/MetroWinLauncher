package com.metrowin.launcher.data

/**
 * Where the buttons of the navigation bar sit across a bar [width] wide, and which one a touch hits. The bar has two to four buttons, each a
 * [NavButtons.Kind] written as one character: `"012"` is back, the Windows logo and search, left to right (the bar the launcher always had).
 */
object NavButtons {
    /** Back, the logo, search, left to right. */
    const val DEFAULT = "012"

    const val MIN = 2
    const val MAX = 4

    /** What a button is: its character in an order, and what a touch on it does (the launcher's side knows the how). */
    enum class Kind(val code: Char) {
        Back('0'), Start('1'), Search('2'), Recents('3'), Notifications('4'), Lock('5'), Screenshot('6'), Voice('7'), PowerMenu('8'), Settings('9'),
        /** The Action Center of the launcher (over the apps, or its own panel inside the launcher), not the shade of Android. */
        ActionCenter('c');

        companion object {
            fun of(code: Char) = entries.firstOrNull { it.code == code }
        }
    }

    /** An [order] is two to four buttons, each of a known kind and none twice, one character per place from the left. */
    fun valid(order: String?) = order != null && order.length in MIN..MAX && order.all { Kind.of(it) != null } && order.toSet().size == order.length

    fun orDefault(order: String?) = if (valid(order)) order!! else DEFAULT

    /** The bar without Search (two buttons), or the same with it: for the user who has no use for it, and for the corner of the children. */
    fun withoutSearch(order: String) = order.filter { it != Kind.Search.code }.let { if (it.length >= MIN) it else DEFAULT.take(MIN) }

    /**
     * The centres of the buttons along the bar: [spacingPercent] of a [count]-th of the width apart, around the middle. [align] 0 keeps them in the
     * middle, 1 gathers them to the left, 2 to the right (a phone held in one hand), where the pull never takes the first or last button off the bar.
     */
    fun centers(width: Float, spacingPercent: Int, count: Int = 3, align: Int = 0): FloatArray {
        if (align == ALIGN_EDGES) {
            // Two thumbs: the first half of the buttons at one end, the rest at the other.
            val slot = width / EDGE_SLOTS
            val left = (count + 1) / 2
            return FloatArray(count) { if (it < left) slot * (it + 0.5f) else width - slot * (count - it - 0.5f) }
        }
        val step = width / count * spacingPercent / 100f
        val half = step * (count - 1) / 2f
        val low = half + step / 2f
        val middle = when (align) {
            1 -> (width * ONE_HAND_SHARE).coerceAtLeast(low)
            2 -> (width * (1f - ONE_HAND_SHARE)).coerceAtMost(width - low)
            else -> width / 2f
        }
        return FloatArray(count) { middle - half + it * step }
    }

    /** The button (0 to count - 1) whose centre is nearest to [x]: at the default spacing that is the third of the bar the touch is in. */
    fun nearest(x: Float, width: Float, spacingPercent: Int, count: Int = 3, align: Int = 0): Int {
        val centers = centers(width, spacingPercent, count, align)
        return centers.indices.minBy { kotlin.math.abs(centers[it] - x) }
    }

    /** Like [nearest], but -1 when the touch is farther than [radius] from every button: the space between them is no button (a palm at the edge hits nothing). */
    fun nearestWithin(x: Float, width: Float, spacingPercent: Int, count: Int, align: Int, radius: Float): Int {
        val i = nearest(x, width, spacingPercent, count, align)
        return if (kotlin.math.abs(centers(width, spacingPercent, count, align)[i] - x) <= radius) i else -1
    }

    private const val ONE_HAND_SHARE = 0.3f

    /** The buttons at the two ends (a tablet held with two hands); not one of the choices of the settings. */
    const val ALIGN_EDGES = 3
    private const val EDGE_SLOTS = 12
}

/** Where the window of the bar may sit: its top edge never above the top of the bar of Android, or it covers the app in front. */
object NavBarFit {
    /** How many pixels the window sticks out above the bar of Android; 0 when it does not. [windowTop] and [barTop] are on the screen. */
    fun excess(windowTop: Int, barTop: Int): Int = (barTop - windowTop).coerceAtLeast(0)
}
