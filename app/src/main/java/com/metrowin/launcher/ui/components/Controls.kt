package com.metrowin.launcher.ui.components

import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import com.metrowin.launcher.ui.anim.metroTween
import androidx.annotation.StringRes
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import java.util.Locale
import androidx.compose.ui.platform.testTag
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.metrowin.launcher.data.ThemeStyle
import com.metrowin.launcher.ui.anim.LocalTapFeedback
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.fieldTextStyle
import com.metrowin.launcher.ui.theme.glass
import com.metrowin.launcher.ui.theme.highContrastEdge
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.anim.keyboardControl
import com.metrowin.launcher.ui.anim.isActivateKey
import androidx.compose.ui.input.key.Key
import com.metrowin.launcher.ui.theme.Danger
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.onAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.TileWhite

/** The outline of a Windows Phone button and text box: 3 px of a screen 480 wide. */
private val BUTTON_BORDER = 2.25.dp

/** What a button is for: [Normal] is the plain one, [Primary] the answer a dialog wants (in the accent), [Danger] a thing that cannot be undone (red). */
enum class ButtonRole { Normal, Primary, Danger }

/**
 * Windows Phone buttons are plain outlined rectangles. In Modern Glass a button is a capsule of frosted glass, in Modern
 * Droid a filled tonal pill. A [role] other than [ButtonRole.Normal] fills it with the accent or with the red of a danger, in every look.
 */
@Composable
fun MetroButton(text: String, modifier: Modifier = Modifier, role: ButtonRole = ButtonRole.Normal, onClick: () -> Unit) {
    val style = LocalStyle.current
    val colors = LocalMetroColors.current
    // The Windows Phone button fills with the accent while it is touched (border 3 px = 2.25 dp, text 17 dp semibold).
    var pressed by remember { mutableStateOf(false) }
    val pressable = modifier.metroPress(onClick = onClick, onPressedChange = { pressed = it })
    val fill = when (role) {
        ButtonRole.Normal -> null
        ButtonRole.Primary -> LocalAccent.current
        ButtonRole.Danger -> Danger
    }
    val surface = when {
        fill != null -> when (style.kind) {
            ThemeStyle.Classic -> pressable.border(BUTTON_BORDER, fill).background(fill)
            ThemeStyle.Glass -> pressable.glass(style.controlShape, tint = fill, tintAlpha = 0.72f, veil = if (colors.dark) 0.12f else 0.4f)
            ThemeStyle.Droid -> pressable.clip(style.controlShape).background(fill).highContrastEdge(style.controlShape)
        }
        style.kind == ThemeStyle.Classic -> pressable.border(BUTTON_BORDER, colors.foreground).background(if (pressed) LocalAccent.current else Color.Transparent)
        style.kind == ThemeStyle.Glass -> pressable.glass(style.controlShape, veil = if (colors.dark) 0.16f else 0.55f)
        else -> pressable.clip(style.controlShape).background(colors.containers.getOrElse(1) { colors.surface }).highContrastEdge(style.controlShape)
    }
    val ink = when {
        role == ButtonRole.Danger -> Color.White
        role == ButtonRole.Primary -> onAccent()
        style.isClassic && pressed -> onAccent()
        style.kind == ThemeStyle.Droid -> colors.onContainers.getOrElse(1) { colors.foreground }
        else -> colors.foreground
    }
    val wide = if (style.isClassic) 16.dp else 22.dp
    // Like the MessageBox of Windows Phone, the buttons of a dialog are lowercase.
    val label = if (style.isClassic && LocalInDialog.current) text.lowercase(Locale.getDefault()) else text
    Box(
        surface.padding(horizontal = wide, vertical = if (style.isClassic) 11.dp else 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        MetroText(label, size = if (style.isClassic) 17.sp else 19.sp, weight = if (style.isClassic) FontWeight.SemiBold else FontWeight.Normal, color = ink, textAlign = TextAlign.Center)
    }
}

/** A short caption above a setting, in the secondary colour. */
@Composable
fun SettingLabel(text: String, modifier: Modifier = Modifier) {
    MetroText(
        text, size = 15.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle,
        modifier = modifier.padding(bottom = Spacing.Medium),
    )
}

/** Mutually exclusive options side by side, the selected one filled with the accent colour. */
@Composable
fun ChoiceRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val style = LocalStyle.current
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.Medium)) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selected
            val press = Modifier.weight(1f).metroPress(onClick = { onSelect(index) })
            val surface = when (style.kind) {
                ThemeStyle.Classic -> press
                    .border(2.dp, if (isSelected) accent else colors.foreground)
                    .background(if (isSelected) accent else Color.Transparent)
                ThemeStyle.Glass -> press.glass(style.controlShape, tint = if (isSelected) accent else null, tintAlpha = 0.55f, veil = if (colors.dark) 0.12f else 0.5f)
                ThemeStyle.Droid -> press.clip(style.controlShape).background(if (isSelected) colors.containers.getOrElse(1) { accent } else colors.surface)
            }
            val ink = when {
                style.kind == ThemeStyle.Droid && isSelected -> colors.onContainers.getOrElse(1) { colors.foreground }
                style.kind == ThemeStyle.Classic && isSelected -> TileWhite
                style.kind == ThemeStyle.Glass && isSelected -> colors.tileContent
                else -> colors.foreground
            }
            Box(surface.padding(vertical = 11.dp), contentAlignment = Alignment.Center) {
                MetroText(label, size = 19.sp, weight = FontWeight.Normal, color = ink, textAlign = TextAlign.Center)
            }
        }
    }
}

/** The rail of the Classic slider: 4 dp, thin as the original's, against a thumb of 9 x 18 dp. */
private val SLIDER_RAIL = 4.dp

/** What the tests look for to measure the switch: the track, and the block that slides in it. */
const val TOGGLE_TRACK_TAG = "toggle:track"
const val TOGGLE_THUMB_TAG = "toggle:thumb"

/**
 * Where the pieces of the Windows Phone toggle sit, in dp. The thumb is placed from these numbers alone, so that it has the
 * same space around it at both ends of its travel and above and below: [gap] between the thumb and the inside of the border.
 * (A `border` takes no room of its own, so the padding that holds the thumb has to count it: [inset].)
 */
internal object ToggleGeometry {
    const val TRACK_WIDTH = 56f
    const val TRACK_HEIGHT = 26f
    const val BORDER = 2f
    const val GAP = 3f
    const val THUMB_WIDTH = 14f

    /** From the outer edge of the track to where the thumb may sit. */
    const val INSET = BORDER + GAP

    /** The room the thumb has inside the track. */
    const val INNER_WIDTH = TRACK_WIDTH - 2 * INSET
    const val INNER_HEIGHT = TRACK_HEIGHT - 2 * INSET
    const val THUMB_HEIGHT = INNER_HEIGHT

    /** How far the thumb moves from "off" (left) to "on" (right). */
    const val TRAVEL = INNER_WIDTH - THUMB_WIDTH

    /** The thumb's left edge from the outer left edge of the track. */
    fun thumbLeft(checked: Boolean): Float = INSET + if (checked) TRAVEL else 0f
}

/**
 * The Windows Phone toggle: a rectangular track with a sliding block and the word "On" or "Off" beside it. Modern Glass
 * has the round switch of iOS, Modern Droid the Material switch with its large thumb.
 */
@Composable
fun MetroToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalMetroColors.current
    val style = LocalStyle.current
    val accent = LocalAccent.current
    val currentChange by rememberUpdatedState(onChange)
    val currentFeedback by rememberUpdatedState(LocalTapFeedback.current)
    Row(
        modifier
            .fillMaxWidth()
            // One switch for TalkBack: it says the label and its state, and can be flipped without touching the screen.
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                onClick(label = null) {
                    currentChange(!checked)
                    true
                }
            }
            .pointerInput(checked) {
                detectTapGestures {
                    currentFeedback()
                    currentChange(!checked)
                }
            }
            // The block is dragged across too, as on the phone.
            .pointerInput(checked) {
                detectHorizontalDragGestures { change, amount ->
                    change.consume()
                    if (amount != 0f && (amount > 0f) != checked) { currentFeedback(); currentChange(!checked) }
                }
            }
            .keyboardControl { key -> isActivateKey(key).also { if (it) currentChange(!checked) } }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (style.isClassic) {
            // Windows Phone: the header small and grey, the state in large light letters under it, the switch on the right.
            Column(Modifier.weight(1f)) {
                MetroText(label, size = 15.sp, weight = FontWeight.Normal, color = colors.subtle)
                // Both words take their room whatever the state, so nothing moves when the switch flips.
                Box {
                    ToggleWord(R.string.toggle_on, visible = checked)
                    ToggleWord(R.string.toggle_off, visible = !checked)
                }
            }
        } else {
            MetroText(label, size = MetroType.Subtitle, modifier = Modifier.weight(1f))
        }
        when (style.kind) {
            ThemeStyle.Classic -> {
                // The block runs across and settles with a small bounce (a plain slide when the motion is reduced).
                val thumbX by animateDpAsState(
                    (ToggleGeometry.thumbLeft(checked) - ToggleGeometry.INSET).dp,
                    if (LocalReduceMotion.current) metroTween(160) else spring(dampingRatio = 0.65f, stiffness = 380f), label = "toggleThumb",
                )
                Box(
                    Modifier
                        .testTag(TOGGLE_TRACK_TAG)
                        .size(ToggleGeometry.TRACK_WIDTH.dp, ToggleGeometry.TRACK_HEIGHT.dp)
                        .border(ToggleGeometry.BORDER.dp, if (checked) accent else colors.foreground)
                        .background(if (checked) accent else Color.Transparent)
                        .padding(ToggleGeometry.INSET.dp),
                ) {
                    Box(
                        Modifier
                            .offset { IntOffset(thumbX.roundToPx(), 0) }
                            .testTag(TOGGLE_THUMB_TAG)
                            .size(ToggleGeometry.THUMB_WIDTH.dp, ToggleGeometry.THUMB_HEIGHT.dp)
                            .background(if (checked) TileWhite else colors.foreground),
                    )
                }
            }
            ThemeStyle.Glass -> {
                // The round switch of iOS: a capsule track, a white thumb that slides over it.
                val thumbX by animateDpAsState(if (checked) 20.dp else 0.dp, metroTween(180), label = "switchThumb")
                Box(
                    Modifier
                        .testTag(TOGGLE_TRACK_TAG)
                        .size(51.dp, 31.dp)
                        .clip(CircleShape)
                        .background(if (checked) accent else colors.inactive)
                        .padding(2.dp),
                ) {
                    Box(
                        Modifier
                            .offset { IntOffset(thumbX.roundToPx(), 0) }
                            .testTag(TOGGLE_THUMB_TAG)
                            .size(27.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(0.5.dp, Color.Black.copy(alpha = 0.12f), CircleShape),
                    )
                }
            }
            ThemeStyle.Droid -> {
                // The Material switch: the thumb grows when it is on, and the track is the main color.
                val thumb by animateDpAsState(if (checked) 24.dp else 16.dp, metroTween(180), label = "switchThumbSize")
                val x by animateDpAsState(if (checked) 24.dp else 4.dp, metroTween(180), label = "switchThumbX")
                Box(
                    Modifier
                        .testTag(TOGGLE_TRACK_TAG)
                        .size(52.dp, 32.dp)
                        .clip(CircleShape)
                        .background(if (checked) accent else colors.inactive)
                        .then(if (checked) Modifier else Modifier.border(2.dp, colors.subtle, CircleShape)),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        Modifier
                            .offset { IntOffset(x.roundToPx(), 0) }
                            .testTag(TOGGLE_THUMB_TAG)
                            .size(thumb)
                            .clip(CircleShape)
                            .background(if (checked) (if (colors.dark) colors.background else Color.White) else colors.subtle),
                    )
                }
            }
        }
    }
}

/** "On" or "Off" beside the Classic switch. The one that is not [visible] is only there to hold its room. Neither is read out: the switch says its state. */
@Composable
private fun ToggleWord(@StringRes text: Int, visible: Boolean) {
    MetroText(
        stringResource(text),
        size = 22.sp, weight = FontWeight.Light,
        modifier = Modifier.alpha(if (visible) 1f else 0f).clearAndSetSemantics { },
    )
}

/** What an arrow key moves a slider by: a twentieth of its run. */
private const val SLIDER_KEY_STEP = 0.05f

/**
 * A slider from 0 to 1 that is dragged or tapped. The [track] is a gradient (the hues, say) that shows what the thumb
 * chooses; without one the track is a bar in the accent color up to the thumb. Screen readers get it as a range.
 */
@Composable
fun MetroSlider(
    value: Float,
    onChange: (Float) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    track: Brush? = null,
) {
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val style = LocalStyle.current
    val currentChange by rememberUpdatedState(onChange)
    var width by remember { mutableFloatStateOf(1f) }
    val shape = if (style.isClassic) RectangleShape else CircleShape
    Box(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .semantics(mergeDescendants = true) {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
                setProgress { target -> currentChange(target.coerceIn(0f, 1f)); true }
            }
            .keyboardControl { key ->
                val step = when (key) { Key.DirectionLeft, Key.DirectionDown -> -SLIDER_KEY_STEP; Key.DirectionRight, Key.DirectionUp -> SLIDER_KEY_STEP; else -> return@keyboardControl false }
                currentChange((value + step).coerceIn(0f, 1f))
                true
            }
            .pointerInput(Unit) { detectTapGestures { at -> currentChange((at.x / width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> change.consume(); currentChange((change.position.x / width).coerceIn(0f, 1f)) } },
        contentAlignment = Alignment.CenterStart,
    ) {
        val fraction = value.coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (style.isClassic) SLIDER_RAIL else 12.dp)
                .clip(shape)
                .background(colors.inactive)
                .then(if (track != null) Modifier.background(track) else Modifier),
        )
        if (track == null) {
            Box(Modifier.fillMaxWidth(fraction).height(if (style.isClassic) SLIDER_RAIL else 12.dp).clip(shape).background(accent))
        }
        // Windows Phone: a thin rail (full to the left of the thumb, empty to the right) and a tall rectangular thumb of 12 x 24 px.
        val thumb = if (style.isClassic) 9.dp else 28.dp
        Box(
            Modifier
                .offset { IntOffset(((width - thumb.toPx()) * fraction).roundToInt(), 0) }
                .size(thumb, if (style.isClassic) 18.dp else 28.dp)
                .clip(if (style.isClassic) RectangleShape else CircleShape)
                .background(if (style.isClassic) colors.foreground else Color.White)
                .border(if (style.isClassic) 0.dp else 1.dp, Color.Black.copy(alpha = 0.18f), if (style.isClassic) RectangleShape else CircleShape),
        )
    }
}

/** A single line of text to type in, on a flat surface, with a hint while it is empty. */
/**
 * A text field that is removed (a page changes, a dialog closes) while it has the focus leaves the keyboard of Android on the screen
 * with nothing to type in: this puts the keyboard away when the field goes.
 */
@Composable
fun Modifier.hideKeyboardWhenGone(): Modifier {
    val keyboard = LocalSoftwareKeyboardController.current
    // Whether the field ever had the focus: the focus can leave a moment before the field does (a page changes), and the keyboard stays.
    var hadFocus by remember { mutableStateOf(false) }
    val hadFocusNow by rememberUpdatedState(hadFocus)
    DisposableEffect(Unit) { onDispose { if (hadFocusNow) keyboard?.hide() } }
    return this.onFocusChanged { if (it.isFocused) hadFocus = true }
}

@Composable
fun MetroTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    /** Shows dots instead of the letters, and tells the keyboard not to learn or suggest the text. */
    password: Boolean = false,
    /** The keyboard to show: digits for a number, the letters otherwise. */
    keyboardType: KeyboardType = KeyboardType.Text,
    /** False for a text of several lines: the field grows and the keyboard has a new line key instead of search. */
    singleLine: Boolean = true,
) {
    val colors = LocalMetroColors.current
    val style = LocalStyle.current
    val field = style.innerShape
    // The TextBox of Windows Phone: a filled box (the dark surface on the dark theme, 15% black on the light one), and while it is
    // typed in a border of 3 px in the accent. Windows Phone had it white on the dark theme too: a dark theme here is dark everywhere.
    var focused by remember { mutableStateOf(false) }
    val lit = style.isClassic && focused
    val classicInk = colors.foreground
    val ink = if (style.isClassic) classicInk else colors.foreground
    val accent = LocalAccent.current
    var reveal by remember { mutableStateOf(false) }
    val surface = when (style.kind) {
        ThemeStyle.Classic -> modifier.fillMaxWidth().heightIn(min = 52.dp)
            .background(if (colors.dark) colors.surface else if (lit) Color.Transparent else Color.Black.copy(alpha = 0.15f))
            .border(BUTTON_BORDER, if (lit) accent else Color.Transparent)
        ThemeStyle.Glass -> modifier.fillMaxWidth().heightIn(min = 52.dp).glass(field, veil = if (colors.dark) 0.12f else 0.55f)
        ThemeStyle.Droid -> modifier.fillMaxWidth().heightIn(min = 52.dp).clip(field).background(colors.surface).highContrastEdge(field)
    }
    Row(
        surface.padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) MetroText(placeholder, size = 19.sp, color = if (style.isClassic) classicInk.copy(alpha = 0.6f) else colors.subtle)
            // The selection of Windows Phone is the accent itself.
            CompositionLocalProvider(LocalTextSelectionColors provides if (style.isClassic) TextSelectionColors(accent, accent.copy(alpha = 0.5f)) else LocalTextSelectionColors.current) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = singleLine,
                    textStyle = fieldTextStyle(ink, 19.sp),
                    cursorBrush = SolidColor(if (style.isClassic) classicInk else accent),
                    keyboardOptions = KeyboardOptions(
                        imeAction = if (singleLine) ImeAction.Search else ImeAction.Default,
                        keyboardType = if (password) KeyboardType.Password else keyboardType,
                        autoCorrectEnabled = !password,
                    ),
                    visualTransformation = if (password && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                    modifier = Modifier.fillMaxWidth().hideKeyboardWhenGone().onFocusChanged { focused = it.isFocused },
                )
            }
        }
        if (lit && password && value.isNotEmpty()) {
            val shown = stringResource(R.string.ssx_show_password)
            // The eye of Windows Phone: the letters show for as long as it is held.
            Canvas(
                Modifier.size(36.dp).semantics { contentDescription = shown; onClick { reveal = !reveal; true } }
                    .pointerInput(Unit) { detectTapGestures(onPress = { reveal = true; tryAwaitRelease(); reveal = false }) }.padding(Spacing.Medium),
            ) {
                val line = 2.dp.toPx()
                drawOval(ink, Offset(0f, size.height * 0.2f), androidx.compose.ui.geometry.Size(size.width, size.height * 0.6f), style = androidx.compose.ui.graphics.drawscope.Stroke(line))
                drawCircle(ink, size.minDimension * 0.15f)
            }
        }
        if (lit && value.isNotEmpty()) {
            val description = stringResource(R.string.search_clear)
            // A cross drawn, not typed: it does not depend on the font.
            Canvas(
                Modifier.padding(start = Spacing.Medium).size(36.dp).semantics { contentDescription = description }
                    .pointerInput(Unit) { detectTapGestures { onValueChange("") } }.padding(Spacing.Large),
            ) {
                val stroke = 2.dp.toPx()
                drawLine(ink, Offset(0f, 0f), Offset(size.width, size.height), stroke)
                drawLine(ink, Offset(size.width, 0f), Offset(0f, size.height), stroke)
            }
        }
    }
}
