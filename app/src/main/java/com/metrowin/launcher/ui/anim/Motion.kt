package com.metrowin.launcher.ui.anim

import com.metrowin.launcher.ui.theme.LocalMetroColors
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusable
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import com.metrowin.launcher.data.LaunchPlans
import com.metrowin.launcher.data.TileTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlin.math.exp
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.LocalStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Easing and angles shared by every Metro animation. */
object Motion {
    /** Fast start and a long, soft stop: how Windows Phone content settles into place. */
    val Decelerate = CubicBezierEasing(0.1f, 0.9f, 0.2f, 1f)
    val Accelerate = CubicBezierEasing(0.7f, 0f, 0.9f, 0.1f)

    /** How long a part of a screen takes to open out and to close, and the fades that go with them. */
    const val EXPAND_MS = 320
    const val COLLAPSE_MS = 220
    const val FADE_IN_MS = 220
    const val FADE_OUT_MS = 150

    /** A live tile turning over, as on Windows Phone 8.1: 0.6 s for the face to turn away (speeding up) and 0.6 s for the next to settle (slowing down), each easing quadratically. The slide takes [SLIDE_MS]. */
    const val FLIP_HALF_MS = 600
    const val SLIDE_MS = 600
    val FlipAway = CubicBezierEasing(0.55f, 0.085f, 0.68f, 0.53f)
    val FlipIn = CubicBezierEasing(0.25f, 0.46f, 0.45f, 0.94f)

    /** Rotation of an element that is fully "turned away" in the turnstile transition. */
    const val TURNSTILE_DEGREES = 80f

    /** How long a page takes to swing in and out (the host of the settings and of the pages of the tiles), and how it eases. */
    const val TURNSTILE_IN_MS = 520
    const val TURNSTILE_OUT_MS = 340
    val TurnstileIn = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val TurnstileOut = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** What Start under a page that swings in gives up: its size and its light, when the page faces the screen. */
    const val TURNSTILE_RECEDE = 0.06f
    const val TURNSTILE_DIM = 0.5f

    /** Camera distance, in multiples of the screen density, so rotated elements keep a natural perspective. */
    const val CAMERA = 14f

    /**
     * The turnstile of the original Windows Phone, as the Windows Phone Toolkit has it: an exponential ease (exponent 6), a turn of 50 degrees
     * for what leaves and 80 for a page that comes in, around an axis a fifth of the width to the left of the left edge.
     */
    const val EXPO = 6f
    const val ORIGINAL_DEGREES = 50f
    const val ORIGINAL_PAGE_DEGREES = 80f
    const val ORIGINAL_PIVOT_X = -0.2f
    /** The horizontal part of a pivot given for a layout that reads left to right: 0 is the edge a line starts from, so in RTL it is the right one. */
    fun originX(x: Float): Float = if (MotionStyle.rtl) 1f - x else x

    /** A rotation around the vertical axis made for a layout that reads left to right, turned the other way in RTL (the page swings about the other edge). */
    fun turn(degrees: Float): Float = if (MotionStyle.rtl) -degrees else degrees

    /** A move along x made for a layout that reads left to right, mirrored in RTL (a page that comes in from the end comes in from the left). */
    fun along(px: Float): Float = if (MotionStyle.rtl) -px else px

    val pageIn: Easing get() = if (MotionStyle.original) ExpoOut else TurnstileIn
    val pageOut: Easing get() = if (MotionStyle.original) ExpoIn else TurnstileOut

    val ExpoIn = Easing { t -> (exp(EXPO * t) - 1f) / (exp(EXPO) - 1f) }
    val ExpoOut = Easing { t -> 1f - (exp(EXPO * (1f - t)) - 1f) / (exp(EXPO) - 1f) }
}

/** Which turnstile is in use: the original Windows Phone one (see [LaunchAnimation.Original]) or the modern one. Set from the settings, like [MotionSpeed]. */
object MotionStyle {
    @Volatile
    var original: Boolean = false

    /** The layout runs right to left (set by [com.metrowin.launcher.ui.theme.MetroTheme]): every swing that is made "around the left edge" is made around the right one. */
    @Volatile
    var rtl: Boolean = false
}

/**
 * The original turnstile for one element of a page (a tile, a row): the hinge is the one of the whole screen, a fifth of its width off
 * the edge, so all the elements turn together as one sheet and not each around its own side. [away] is read while drawing.
 */
@Composable
fun Modifier.screenTurnstile(reduced: Boolean, away: () -> Float): Modifier {
    val screen = with(androidx.compose.ui.platform.LocalDensity.current) { androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.toPx() }
    // Not state: it is only read while an element turns, and the turn redraws by itself.
    val left = remember { FloatArray(1) }
    return onPlaced { left[0] = it.positionInWindow().x }.graphicsLayer {
        val a = away()
        turnstile(a, reduced)
        if (a != 0f && !reduced && MotionStyle.original && size.width > 0f) {
            val hinge = if (MotionStyle.rtl) screen * (1f - Motion.ORIGINAL_PIVOT_X) else screen * Motion.ORIGINAL_PIVOT_X
            transformOrigin = TransformOrigin((hinge - left[0]) / size.width, 0.5f)
        }
    }
}

/** A page turns to another one of its pager with the ease of Windows Phone: fast away, a long soft stop. */
suspend fun androidx.compose.foundation.pager.PagerState.turnToPage(page: Int) =
    animateScrollToPage(page, animationSpec = metroTween(durationMillis = LaunchPlans.ORIGINAL_IN_MS, easing = Motion.ExpoOut))

/**
 * The turnstile used when Start and the app list come in and go out: the element swings around its
 * left edge like a turnstile arm. [away] is 0 when it faces the screen and 1 when it is turned away.
 */
fun GraphicsLayerScope.turnstile(away: Float, reduced: Boolean = false) {
    if (reduced) {
        // Reduced motion: no swing, the element just fades.
        alpha = 1f - away
        return
    }
    cameraDistance = Motion.CAMERA * density
    if (MotionStyle.original) {
        // The original one keeps the element whole until the turn is over, then it is gone.
        transformOrigin = TransformOrigin(Motion.originX(Motion.ORIGINAL_PIVOT_X), 0.5f)
        rotationY = Motion.turn(Motion.ORIGINAL_DEGREES * away)
        alpha = if (away >= 0.999f) 0f else 1f
        return
    }
    transformOrigin = TransformOrigin(Motion.originX(0f), 0.5f)
    rotationY = Motion.turn(Motion.TURNSTILE_DEGREES * away)
    alpha = 1f - away * away * away
}

/**
 * The turnstile of a whole page that comes in over another one: in the original style it is the one of [TurnPage] (from the far side, 80
 * degrees), not the one of the elements that leave.
 */
fun GraphicsLayerScope.pageTurnstile(away: Float, reduced: Boolean = false) {
    if (reduced || !MotionStyle.original) { turnstile(away, reduced); return }
    cameraDistance = Motion.CAMERA * density
    transformOrigin = TransformOrigin(Motion.originX(Motion.ORIGINAL_PIVOT_X), 0.5f)
    rotationY = Motion.turn(-Motion.ORIGINAL_PAGE_DEGREES * away)
    alpha = if (away >= 0.999f) 0f else 1f
}

/**
 * The "feather" of Windows Phone: the items of a list come in one after the other, each swinging in around its left edge as the
 * turnstile does, a little later than the one above it ([index] times [stepMs], never more than [maxDelayMs]). Plays once for
 * each [key]; with reduced motion the item is just there.
 */
@Composable
fun Modifier.featherIn(index: Int, key: Any = Unit, stepMs: Int = 40, maxDelayMs: Int = 420): Modifier {
    val reduced = LocalReduceMotion.current
    val progress = remember(key) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(key, reduced) {
        if (reduced) return@LaunchedEffect
        delay((index * stepMs).coerceAtMost(maxDelayMs).toLong())
        progress.animateTo(1f, metroTween(durationMillis = 340, easing = Motion.Decelerate))
    }
    return graphicsLayer { turnstile(1f - progress.value) }
}

/**
 * The tiles of a row turning in: each one swings up around its top edge, the next a moment after (the way the tiles of Start come in), for
 * the buttons that appear all at once when a panel opens out. [index] is the place in the row.
 */
@Composable
fun Modifier.flipIn(index: Int, key: Any = Unit, stepMs: Int = 55, durationMs: Int = 380): Modifier {
    val reduced = LocalReduceMotion.current
    val progress = remember(key) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(key, reduced) {
        if (reduced) return@LaunchedEffect
        delay((index * stepMs).toLong())
        progress.animateTo(1f, metroTween(durationMillis = durationMs, easing = Motion.Decelerate))
    }
    return graphicsLayer {
        val away = 1f - progress.value
        transformOrigin = TransformOrigin(0.5f, 0f)
        rotationX = -FLIP_IN_DEGREES * away
        cameraDistance = Motion.CAMERA * density
        alpha = 1f - away * away
    }
}

private const val FLIP_IN_DEGREES = 85f

/**
 * How fast the animations of the interface go, as a multiple of the design: 2 is twice as fast, 0.5 half as fast. It is set from the
 * settings and read when an animation starts, so the one running is not changed.
 */
object MotionSpeed {
    @Volatile
    var factor: Float = 1f
}

/** The same as `tween`, with the duration and the delay divided by [MotionSpeed.factor]. */
fun <T> metroTween(durationMillis: Int = 300, delayMillis: Int = 0, easing: Easing = Motion.Decelerate): TweenSpec<T> =
    androidx.compose.animation.core.tween(
        (durationMillis / MotionSpeed.factor).toInt().coerceAtLeast(1), (delayMillis / MotionSpeed.factor).toInt(), easing,
    )

/** How far the tiles and buttons tilt when pressed, as a multiple of the design (see the settings). */
val LocalTiltStrength = staticCompositionLocalOf { 1f }

/** How fast the Start photo moves under the tiles when Start scrolls, as a share of the tiles' own speed (0 keeps it still). */
val LocalParallaxSpeed = staticCompositionLocalOf { 0.2f }

/**
 * Windows Phone press feedback: the element sinks and tilts away from the finger, then springs back.
 * Tapping near the right edge pushes the right edge down, and so on.
 */
@Composable
fun Modifier.metroPress(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    maxTiltDegrees: Float = TILT_MAX,
    pressedScale: Float = 0.95f,
    /** What TalkBack calls the long press ("More options"). */
    longClickLabel: String? = null,
    /** Told when the finger goes down (true) and when it is up or the touch is lost (false): for a control that changes colour while pressed. */
    onPressedChange: ((Boolean) -> Unit)? = null,
    /**
     * Told where the finger lands (in the element, with the element's size) and null when it is up: for elements that tilt together with others (see [PressGroup]).
     * With [grouped] the element does not tilt or sink by itself: the group does it.
     */
    onPressAt: ((Offset?, androidx.compose.ui.unit.IntSize) -> Unit)? = null,
    grouped: Boolean = false,
): Modifier {
    val scope = rememberCoroutineScope()
    val currentPressed by rememberUpdatedState(onPressedChange)
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    // Where the finger is on the element while it is down, and the way back that waits its turn after it is up.
    val down = remember { booleanArrayOf(false) }
    val back = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val currentClick by rememberUpdatedState(onClick)
    val currentLongClick by rememberUpdatedState(onLongClick)
    // The click and the vibration of a tap, if the settings ask for them: every button, tile and row that can be touched has them.
    val currentFeedback by rememberUpdatedState(LocalTapFeedback.current)
    val hasLongClick = onLongClick != null
    val reduced = LocalReduceMotion.current
    // The tilt is the Windows Phone press: the other looks only sink a little.
    val tilt = if (reduced || !LocalStyle.current.isClassic) 0f else maxTiltDegrees * LocalTiltStrength.current

    // A hardware keyboard: Tab and the arrows come here (focusable), Enter or Space press it, and a ring shows where the focus is.
    var focused by remember { mutableStateOf(false) }
    // A mouse or a pen over it (tablet): lit a little.
    var hovered by remember { mutableStateOf(false) }
    val ring = LocalMetroColors.current.foreground
    val ringWidth = with(androidx.compose.ui.platform.LocalDensity.current) { FOCUS_RING.toPx() }

    return this
        // What TalkBack and the other accessibility services see: one button that says its text and can be activated.
        .semantics(mergeDescendants = true) {
            role = Role.Button
            if (enabled) {
                onClick(label = null) {
                    currentClick()
                    true
                }
                if (hasLongClick) {
                    onLongClick(label = longClickLabel) {
                        currentLongClick?.invoke()
                        true
                    }
                }
            } else {
                disabled()
            }
        }
        .onKeyEvent { event ->
            if (enabled && event.type == KeyEventType.KeyUp && event.key in ACTIVATE_KEYS) { currentFeedback(); currentClick(); true } else false
        }
        .onFocusChanged { focused = it.isFocused }
        .focusable(enabled)
        .pointerInput(enabled, hasLongClick) {
            if (!enabled) return@pointerInput
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    val change = event.changes.firstOrNull() ?: continue
                    when (event.type) {
                        PointerEventType.Enter -> hovered = change.type != PointerType.Touch && com.metrowin.launcher.data.TabletOptions.on
                        PointerEventType.Exit -> hovered = false
                        // The right button is the long press: the menu.
                        PointerEventType.Press -> if (event.buttons.isSecondaryPressed && currentLongClick != null && com.metrowin.launcher.data.TabletOptions.on) {
                            change.consume()
                            currentLongClick?.invoke()
                        }
                    }
                }
            }
        }
        .graphicsLayer {
            rotationX = tiltX.value
            rotationY = tiltY.value
            scaleX = scale.value
            scaleY = scale.value
            cameraDistance = Motion.CAMERA * density
        }
        // The tilt follows the finger while it stays down, as on the phone. Only looks: nothing is consumed.
        .pointerInput(enabled, tilt, grouped) {
            if (!enabled) return@pointerInput
            awaitPointerEventScope {
                while (true) {
                    val change = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.firstOrNull() ?: continue
                    if (!down[0] || !change.pressed || change.position == change.previousPosition) continue
                    onPressAt?.invoke(change.position, size)
                    if (!grouped && tilt > 0f) {
                        val pose = tiltPose((change.position.x / size.width * 2f - 1f).coerceIn(-1f, 1f), (change.position.y / size.height * 2f - 1f).coerceIn(-1f, 1f), tilt, pressedScale)
                        scope.launch { tiltX.snapTo(pose.x); tiltY.snapTo(pose.y); scale.snapTo(pose.scale) }
                    }
                }
            }
        }
        .pointerInput(enabled, hasLongClick, tilt, grouped) {
            if (!enabled) return@pointerInput
            detectTapGestures(
                onPress = { point ->
                    val dx = (point.x / size.width * 2f - 1f).coerceIn(-1f, 1f)
                    val dy = (point.y / size.height * 2f - 1f).coerceIn(-1f, 1f)
                    down[0] = true
                    if (!grouped) {
                        back[0]?.cancel()
                        val pose = tiltPose(dx, dy, tilt, pressedScale)
                        // At once, as on the phone: even the quickest tap shows the whole tilt. The looks without tilt sink with their spring.
                        if (tilt > 0f) scope.launch { tiltX.snapTo(pose.x); tiltY.snapTo(pose.y); scale.snapTo(pose.scale) }
                        else scope.launch { scale.animateTo(pose.scale, PressSpring) }
                    }
                    currentPressed?.invoke(true)
                    onPressAt?.invoke(point, size)
                    tryAwaitRelease()
                    down[0] = false
                    currentPressed?.invoke(false)
                    onPressAt?.invoke(null, size)
                    if (!grouped) {
                        back[0] = scope.launch {
                            if (tilt > 0f) {
                                launch { tiltY.animateTo(0f, tiltReturn()) }
                                launch { tiltX.animateTo(0f, tiltReturn()) }
                                launch { scale.animateTo(1f, tiltReturn()) }
                            } else {
                                scale.animateTo(1f, ReleaseSpring)
                            }
                        }
                    }
                },
                onTap = {
                    currentFeedback()
                    currentClick()
                },
                onLongPress = if (hasLongClick) ({ currentLongClick?.invoke() }) else null,
            )
        }
        .drawWithContent {
            drawContent()
            if (hovered) drawRect(ring.copy(alpha = HOVER_ALPHA))
            if (focused) drawRect(ring, topLeft = Offset(ringWidth / 2, ringWidth / 2), size = Size(size.width - ringWidth, size.height - ringWidth), style = Stroke(ringWidth))
        }
}

/**
 * A control with no press of its own (a switch, a slider) that a hardware keyboard reaches: Tab brings the focus, a ring shows where it is, and the
 * keys go to [onKey] (true when it used one). The ring is the one of [metroPress].
 */
@Composable
fun Modifier.keyboardControl(onKey: (Key) -> Boolean): Modifier {
    var focused by remember { mutableStateOf(false) }
    val ring = LocalMetroColors.current.foreground
    val ringWidth = with(androidx.compose.ui.platform.LocalDensity.current) { FOCUS_RING.toPx() }
    val current by rememberUpdatedState(onKey)
    return this
        // A key held down repeats: one flip of a switch per press.
        .onKeyEvent { event -> event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 && current(event.key) }
        .onFocusChanged { focused = it.isFocused }
        .focusable()
        .drawWithContent {
            drawContent()
            if (focused) drawRect(ring, topLeft = Offset(ringWidth / 2, ringWidth / 2), size = Size(size.width - ringWidth, size.height - ringWidth), style = Stroke(ringWidth))
        }
}

/** The keys that press a button: the same for every control. */
fun isActivateKey(key: Key): Boolean = key in ACTIVATE_KEYS

private val FOCUS_RING = 2.dp
private const val HOVER_ALPHA = 0.08f
private val ACTIVATE_KEYS = setOf(Key.Enter, Key.NumPadEnter, Key.Spacebar, Key.DirectionCenter)

// In Compose a positive rotationY brings the left edge towards the viewer (the right edge recedes) and
// a positive rotationX brings the bottom edge towards the viewer (the top edge recedes). The finger
// pushes the touched edge away, hence these signs. ScreensTest.pressOnRightEdge renders it.
private const val TILT_Y_SIGN = 1f
private const val TILT_X_SIGN = -1f

/** The tilt of the Windows Phone Toolkit (TiltEffect): 0.3 radians at a corner, half of it in the middle of a side. */
internal const val TILT_MAX = 17.19f
/** A touch in the middle pushes the element 25 units into a screen whose eye is 1000 away, so it looks this much smaller; at a corner it only turns. */
private const val TILT_SUNK = 1000f / 1025f
private const val TILT_RETURN_DELAY_MS = 200
private const val TILT_RETURN_MS = 100
// The wait is part of the animation: it runs on the frame clock, at the speed of the settings like the rest.
private fun tiltReturn() = metroTween<Float>(durationMillis = TILT_RETURN_MS, delayMillis = TILT_RETURN_DELAY_MS, easing = androidx.compose.animation.core.LinearEasing)

/** The turn ([x], [y], in degrees) and the size of a pressed element. */
internal data class TiltPose(val x: Float, val y: Float, val scale: Float)

/** [dx] and [dy] are where the finger is across the element, -1 to 1; [tilt] the angle at a corner, 0 for the looks that only sink. */
internal fun tiltPose(dx: Float, dy: Float, tilt: Float, pressedScale: Float): TiltPose {
    if (tilt <= 0f) return TiltPose(0f, 0f, pressedScale)
    val middle = 1f - (kotlin.math.abs(dx) + kotlin.math.abs(dy)) / 2f
    return TiltPose(TILT_X_SIGN * dy / 2f * tilt, TILT_Y_SIGN * dx / 2f * tilt, 1f - (1f - TILT_SUNK) * middle)
}

private val PressSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
private val ReleaseSpring = spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)

/**
 * The press of a block of four small tiles, which tilt together around the middle of the block as one tile would: the tile touched tells where
 * the finger is ([press]) and lets go ([release]); every tile of the block draws [block]'s tilt (see [Modifier.groupTilt]).
 */
class PressGroup {
    /** The block that is tilted now (or going back), -1 for none. */
    var block by mutableIntStateOf(-1)
        private set
    internal val tiltX = Animatable(0f)
    internal val tiltY = Animatable(0f)
    internal val scale = Animatable(1f)

    /** [dx] and [dy] are where the finger is across the whole block, -1 to 1; [tilt] the angle at a corner. */
    suspend fun press(block: Int, dx: Float, dy: Float, tilt: Float, pressedScale: Float) {
        this.block = block
        val pose = tiltPose(dx, dy, tilt, pressedScale)
        tiltX.snapTo(pose.x)
        tiltY.snapTo(pose.y)
        scale.snapTo(pose.scale)
    }

    suspend fun release() {
        kotlinx.coroutines.coroutineScope {
            launch { tiltY.animateTo(0f, tiltReturn()) }
            launch { tiltX.animateTo(0f, tiltReturn()) }
            launch { scale.animateTo(1f, tiltReturn()) }
        }
        block = -1
    }
}

/**
 * A small tile of the block [block] (a block is the two by two cells; [cellX] and [cellY] say which of the four this is, [gap] the space between
 * tiles in pixels) tilts and sinks with the group, around the middle of the block.
 */
fun Modifier.groupTilt(group: PressGroup, block: Int, cellX: Int, cellY: Int, gap: Float): Modifier = graphicsLayer {
    if (group.block != block) return@graphicsLayer
    transformOrigin = TransformOrigin(
        if (cellX == 0) (size.width + gap / 2) / size.width else -(gap / 2) / size.width,
        if (cellY == 0) (size.height + gap / 2) / size.height else -(gap / 2) / size.height,
    )
    rotationX = group.tiltX.value
    rotationY = group.tiltY.value
    scaleX = group.scale.value
    scaleY = group.scale.value
    cameraDistance = Motion.CAMERA * density
}

/** How the faces of a live tile follow one another (see [TileTransition]); the same for every tile of Start. */
val LocalTileTransition = staticCompositionLocalOf { TileTransition.Flip }

/** Asks a [FlipContainer] to go to its next face now (the dots of the info tile, an action of TalkBack). */
class FlipControl {
    internal val requests = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    fun next() {
        requests.trySend(Unit)
    }
}

/**
 * The faces of a live tile, one after the other: the tile turns over (the face rotates away around its horizontal axis and the
 * next one swings in from behind) or, in the slide transition, the face goes up and the next one comes in from below. Tiles
 * change at different times, as on the phone, so Start never moves all at once. Nothing moves while the launcher is not on
 * screen, with reduced motion, or while the battery is spared (unless the tile is [calm]: it then changes its face without any movement).
 */
@Composable
fun FlipContainer(
    faces: Int,
    seed: Int,
    modifier: Modifier = Modifier,
    /** The face the tile starts on, and starts on again whenever [resetKey] changes (a new message: it is the first thing the tile says). */
    startFace: Int = 0,
    resetKey: Any? = null,
    /** How this kind of tile moves on the phone, which the "mixed" setting follows: lists of text (headlines, the agenda) slide, the rest turn over. */
    slides: Boolean = false,
    /** How long each face stays: 1 as usual, more for slower, less for faster (the info tile lets the user choose). */
    pace: Float = 1f,
    /** A tile with several things to say that must not lose any with reduced motion or the saving of battery: it changes face by itself, cutting from one to the next (slowly while saving). */
    calm: Boolean = false,
    /** How long (milliseconds, before [pace]) the face [index] stays; null: the same for all. */
    dwell: ((Int) -> Long)? = null,
    /** False: no face changes by itself (TalkBack is on); [control] still moves it. */
    auto: Boolean = true,
    control: FlipControl? = null,
    /** Told which face is on, once it is (not the one that comes in while a slide goes on). */
    onFace: ((Int) -> Unit)? = null,
    content: @Composable (face: Int) -> Unit,
) {
    var index by remember(resetKey) { mutableIntStateOf(startFace) }
    // Sliding: 0 to 180, how far the change has gone. Turning over: -90 to 90, the face turns away (0 to 90), the next one comes in (-90 to 0).
    val angle = remember(resetKey) { Animatable(0f) }
    val moving by remember { derivedStateOf { angle.value > 0f } }
    val slide = when (LocalTileTransition.current) {
        TileTransition.Flip -> false
        TileTransition.Slide -> true
        // Each kind of tile keeps to its own way, as on the phone.
        TileTransition.Mixed -> slides
    }

    val reduced = LocalReduceMotion.current
    val saving = LocalPowerSaving.current
    val still = reduced || saving
    LaunchedWhileStarted(listOf(faces, still, slide, resetKey, pace, calm, auto)) {
        if (faces <= 1) return@LaunchedWhileStarted
        suspend fun wait(ms: Long) {
            if (control == null) delay(ms) else kotlinx.coroutines.withTimeoutOrNull(ms) { control.requests.receive() }
        }
        if (still) {
            // With reduced motion, or while saving battery, the tile keeps its face: nothing flips by itself. A calm tile still changes it, without moving.
            if (!calm) {
                if (control != null) while (true) { control.requests.receive(); index = (index + 1) % faces }
                return@LaunchedWhileStarted
            }
            angle.snapTo(0f)
            var calmJitter = -1L
            while (true) {
                // Several tiles of one kind (the super tiles) must not change face together either: each stay gets a little chance on top.
                calmJitter = nextJitter(calmJitter, DWELL_JITTER_STEP_MS, kotlin.random.Random)
                if (auto) wait((((dwell?.invoke(index % faces) ?: DEFAULT_DWELL) + calmJitter) * pace * (if (saving) CALM_SAVING else 1f)).toLong())
                else control?.requests?.receive() ?: return@LaunchedWhileStarted
                index = (index + 1) % faces
            }
        }
        // Coming back after being off screen in the middle of a slide: settle on the face that was coming in. (A tile that turns over changes its face at the edge-on moment, so any other angle already shows the right one.)
        if (slide && angle.value >= 90f) index = (index + 1) % faces
        angle.snapTo(0f)
        if (auto) wait(((1_500L + (seed.mod(24)) * 250L) * pace).toLong()) else control?.requests?.receive() ?: return@LaunchedWhileStarted
        // Neighbouring tiles must not turn together: every stay is cut short by a little chance (up to 0.56 s), and never the same as the one before.
        var lastJitter = -1L
        while (true) {
            if (slide) {
                angle.animateTo(180f, metroTween(durationMillis = Motion.SLIDE_MS, easing = Motion.Decelerate))
                index = (index + 1) % faces
                angle.snapTo(0f)
            } else {
                // As on the phone, the face speeds up as it turns away and the next one slows down as it settles.
                angle.animateTo(90f, metroTween(durationMillis = Motion.FLIP_HALF_MS, easing = Motion.FlipAway))
                // The face and the angle change in the same step, with the tile edge-on: the old face is never drawn on the far side, and the new one never waits a frame.
                index = (index + 1) % faces
                angle.snapTo(-90f)
                angle.animateTo(0f, metroTween(durationMillis = Motion.FLIP_HALF_MS, easing = Motion.FlipIn))
            }
            val stay = if (dwell != null) {
                // The stay of a super tile is the same for all of them: a chance on top (never the one before) keeps two of them from going in step for long.
                lastJitter = nextJitter(lastJitter, DWELL_JITTER_STEP_MS, kotlin.random.Random)
                dwell(index % faces) + lastJitter
            } else {
                lastJitter = nextJitter(lastJitter, 80L, kotlin.random.Random)
                5_000L + (seed.mod(8)) * 450L - lastJitter
            }
            if (auto) wait((stay * pace).toLong()) else control?.requests?.receive() ?: return@LaunchedWhileStarted
        }
    }

    androidx.compose.runtime.SideEffect { onFace?.invoke(if (faces <= 1) 0 else index % faces) }
    if (slide && faces > 1) {
        Box(modifier.clipToBounds()) {
            Box(Modifier.graphicsLayer { translationY = -size.height * angle.value / 180f }) { content(index % faces) }
            // The next face is only there while the change goes on.
            if (moving) Box(Modifier.graphicsLayer { translationY = size.height * (1f - angle.value / 180f) }) { content((index + 1) % faces) }
        }
        return
    }
    val visible = if (faces <= 1) 0 else index % faces
    Box(
        modifier.graphicsLayer {
            // 0..90 the current face turns away, -90..0 the next one comes in from the other side.
            rotationX = FLIP_SIGN * angle.value
            cameraDistance = Motion.CAMERA * density
        },
    ) {
        content(visible)
    }
}

private const val DEFAULT_DWELL = 5_500L

/** The step of the chance added to the stay of a tile that has its own stays: up to seven steps. */
private const val DWELL_JITTER_STEP_MS = 200L

/** A multiple of [step] from zero to seven steps, never [last] (the one before; -1 for none). */
internal fun nextJitter(last: Long, step: Long, random: kotlin.random.Random): Long {
    var jitter: Long
    do { jitter = random.nextLong(0L, 8L) * step } while (jitter == last)
    return jitter
}

/** While saving battery a calm tile waits this many times as long. */
private const val CALM_SAVING = 4f

private const val FLIP_SIGN = 1f

/** A part of a screen that opens out (the rest of the buttons, the notifications of an app): it grows and fades in, long and soft. */
val metroExpand: EnterTransition
    get() = expandVertically(metroTween(durationMillis = Motion.EXPAND_MS, easing = Motion.Decelerate)) + fadeIn(metroTween(Motion.FADE_IN_MS))

/** The same part closing: shorter than it took to open, and speeding up as it goes. */
val metroCollapse: ExitTransition
    get() = shrinkVertically(metroTween(durationMillis = Motion.COLLAPSE_MS, easing = Motion.Accelerate)) + fadeOut(metroTween(Motion.FADE_OUT_MS))
