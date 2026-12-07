package com.metrowin.launcher.data

import kotlin.math.abs

/**
 * What a finger does on the navigation bar, as the launcher reads it: a press, a long press, a double press, a swipe, two fingers, a touch on the
 * space between the buttons. Plain arithmetic on positions and times, so that it can be tested; the bar feeds it its touches and does what it answers.
 */
class NavTouch(private val config: Config) {
    /** What the bar asks: its [places] (one character each, see [NavButtons]) at [width], and which gestures are on. */
    class Config(
        val width: Float,
        val spacing: Int,
        val order: String,
        val align: Int = 0,
        val slop: Float = 16f,
        /** A touch farther than this from every button is on no button (null: it is on the nearest). */
        val deadRadius: Float? = null,
        /** A second press of the same button within this many milliseconds does not count (0: all count). */
        val debounceMs: Long = 0,
        /** The buttons that have a double press of their own, and how close the two presses are. */
        val doubleOn: Set<Char> = emptySet(),
        val doubleMs: Long = 300,
        val swipeApps: Boolean = false,
        val swipeUp: Boolean = false,
        val doubleEmpty: Boolean = false,
        val twoFingers: Boolean = false,
        /** A touch between the buttons is a press of its own (the way back to a call). */
        val emptyTap: Boolean = false,
        /** The buttons that have a triple press of their own (three presses, each within [doubleMs] of the one before). */
        val tripleOn: Set<Char> = emptySet(),
        /** A swipe down on the bar, from any button: it puts the bar away. */
        val swipeDown: Boolean = false,
    )

    /** What a finger lifted (or a second finger put down) means. */
    sealed interface Out {
        data class Press(val button: Char) : Out
        data class Double(val button: Char) : Out
        data class Triple(val button: Char) : Out
        data object NextApp : Out
        data object SwipeDown : Out
        data object PreviousApp : Out
        data class SwipeUp(val button: Char) : Out
        data object EmptyDouble : Out
        data object EmptyTap : Out
        data object TwoFingers : Out
    }

    private var downX = 0f
    private var downY = 0f
    private var button: Char? = null
    private var moved = false
    private var held = false
    private var twoDone = false
    private var lastPressAt = LONG_AGO
    private var lastPressed: Char? = null
    private var taps = 0
    private var lastEmptyAt = LONG_AGO

    /** The button under [x] (its character), or null when the touch is on none. */
    fun buttonAt(x: Float): Char? {
        val n = config.order.length
        val i = if (config.deadRadius == null) NavButtons.nearest(x, config.width, config.spacing, n, config.align)
        else NavButtons.nearestWithin(x, config.width, config.spacing, n, config.align, config.deadRadius)
        return if (i < 0) null else config.order[i]
    }

    /** A finger went down: the button it is on (null: between them), so the bar can start the wait for a long press. */
    fun down(x: Float, y: Float): Char? {
        downX = x
        downY = y
        moved = false
        held = false
        twoDone = false
        button = buttonAt(x)
        return button
    }

    /** The finger moved: true when it is a swipe now (so a long press that was waiting is off). */
    fun move(x: Float, y: Float): Boolean {
        if (abs(x - downX) > config.slop || abs(y - downY) > config.slop) moved = true
        return moved
    }

    /** The long press fired: the lift that follows is no press. */
    fun held() {
        held = true
    }

    /** A second finger came down: two fingers, once for the touch, if they are asked for. Everything else of this touch is off. */
    fun secondFinger(): Out? {
        if (!config.twoFingers || twoDone) return null
        twoDone = true
        held = true
        return Out.TwoFingers
    }

    /** The finger was lifted at [now] (milliseconds): what that means, nothing or one thing. */
    fun up(x: Float, y: Float, now: Long): Out? {
        if (held) return null
        val b = button
        if (moved) {
            val dx = x - downX
            val dy = y - downY
            return when {
                config.swipeApps && abs(dx) > config.slop * SWIPE_FACTOR && abs(dx) > abs(dy) -> if (dx < 0) Out.NextApp else Out.PreviousApp
                config.swipeUp && b != null && -dy > config.slop * SWIPE_FACTOR && -dy > abs(dx) -> Out.SwipeUp(b)
                config.swipeDown && dy > config.slop * SWIPE_FACTOR && dy > abs(dx) -> Out.SwipeDown
                else -> null
            }
        }
        if (b == null) {
            // Between the buttons: a press means something only as the way back to a call, or as a double.
            val double = config.doubleEmpty && now - lastEmptyAt <= config.doubleMs
            lastEmptyAt = if (double) LONG_AGO else now
            return if (double) Out.EmptyDouble else if (config.emptyTap) Out.EmptyTap else null
        }
        if (config.debounceMs > 0 && lastPressed == b && now - lastPressAt < config.debounceMs) return null
        taps = if (lastPressed == b && now - lastPressAt <= config.doubleMs) taps + 1 else 1
        lastPressAt = now
        lastPressed = b
        return when {
            b in config.tripleOn && taps == 3 -> { lastPressed = null; Out.Triple(b) }
            b in config.doubleOn && taps == 2 -> { if (b !in config.tripleOn) lastPressed = null; Out.Double(b) }
            else -> Out.Press(b)
        }
    }
}

private const val SWIPE_FACTOR = 3f

/** A time so far back that no press is near it (not the smallest Long: the difference with a time now would wrap round). */
private const val LONG_AGO = Long.MIN_VALUE / 2
