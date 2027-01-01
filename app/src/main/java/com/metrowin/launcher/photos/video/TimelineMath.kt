package com.metrowin.launcher.photos.video

/** The arithmetic of the timeline, as plain functions so that it is tested without a screen. The moment on show (the playhead) is in the middle of the timeline; time moves under it. */
object TimelineMath {
    const val MIN_PX_PER_SEC = 8f
    const val MAX_PX_PER_SEC = 400f

    /** Where [timeUs] is drawn: [center] when it is the playhead, [pxPerSec] pixels for each second away from it. */
    fun xOf(timeUs: Long, playheadUs: Long, center: Float, pxPerSec: Float): Float = center + (timeUs - playheadUs) / 1_000_000f * pxPerSec

    /** The moment drawn at [x]. */
    fun timeAt(x: Float, playheadUs: Long, center: Float, pxPerSec: Float): Long = playheadUs + ((x - center) / pxPerSec * 1_000_000f).toLong()

    /** The moment of the playhead after a drag of [dragPx] to the right (earlier) on the timeline, kept inside the video. */
    fun dragged(playheadUs: Long, dragPx: Float, pxPerSec: Float, durationUs: Long): Long = (playheadUs - (dragPx / pxPerSec * 1_000_000f).toLong()).coerceIn(0L, durationUs)

    /** The zoom after a pinch of [factor], kept between the limits. */
    fun zoomed(pxPerSec: Float, factor: Float): Float = (pxPerSec * factor).coerceIn(MIN_PX_PER_SEC, MAX_PX_PER_SEC)

    private val STEPS = intArrayOf(1, 2, 5, 10, 15, 30, 60, 120, 300, 600)

    /** The seconds between two marks of the ruler: the smallest step that leaves at least [minGapPx] between marks. */
    fun rulerStep(pxPerSec: Float, minGapPx: Float = 64f): Int = STEPS.firstOrNull { it * pxPerSec >= minGapPx } ?: STEPS.last()

    /** For each interval (start to end) the row it goes on, so that none overlaps another in its row: the first free row, from 0. */
    fun rows(intervals: List<Pair<Long, Long>>): List<Int> {
        val ends = ArrayList<Long>()
        val order = intervals.indices.sortedBy { intervals[it].first }
        val row = IntArray(intervals.size)
        for (i in order) {
            val (s, e) = intervals[i]
            val free = ends.indexOfFirst { it <= s }
            if (free >= 0) { ends[free] = e; row[i] = free } else { ends.add(e); row[i] = ends.size - 1 }
        }
        return row.toList()
    }

    /** 0:05.3 or 1:02:03.4: minutes and seconds with a tenth, as the editor shows time. */
    fun clock(us: Long): String {
        val tenths = (us.coerceAtLeast(0) / 100_000).toInt()
        val s = tenths / 10
        val t = tenths % 10
        return if (s >= 3600) "%d:%02d:%02d.%d".format(s / 3600, s / 60 % 60, s % 60, t) else "%d:%02d.%d".format(s / 60, s % 60, t)
    }

    /** Which of the lanes of height [heights] (from the top, with [gap] between) holds the point [y]; -1 for none. */
    fun laneAt(y: Float, heights: List<Float>, gap: Float): Int {
        var top = 0f
        for ((i, h) in heights.withIndex()) { if (y >= top && y < top + h) return i; top += h + gap }
        return -1
    }
}
