package com.metrowin.launcher.ui.components

import com.metrowin.launcher.ui.theme.LocalAccent
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.remember
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.ui.theme.ColorMath
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Text in the Metro typeface. Light by default, like the big Windows Phone titles.
 *
 * A text is never cut off and a word is never broken in two: it goes to a new line when it is too wide, and when the room it
 * was given is too narrow for its longest word (or for its one line, with [maxLines] of 1) or too short for its lines (a
 * button, a tile, a row of a fixed height) it is drawn smaller, down to [minScale] of its size, until it fits. Only what the
 * user wrote (the name of an app, a note) is meant to end in "…": those places say [maxLines].
 */
@Composable
fun MetroText(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = MetroType.Subtitle,
    weight: FontWeight = FontWeight.Light,
    color: Color = LocalMetroColors.current.foreground,
    maxLines: Int = Int.MAX_VALUE,
    lineHeight: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign = TextAlign.Unspecified,
    minScale: Float = DEFAULT_MIN_SCALE,
    /** A word to show in the accent colour wherever the text has it (what was searched for); blank for none. */
    highlight: String = "",
    /** Digits of one width each, so that a clock or a counter does not shift as the numbers change (a font with proportional digits would). */
    tabular: Boolean = false,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    /** A face of the text other than the one of the style (the reading page of the news can use a serif one). */
    fontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    /** Several words to show in the accent colour (a search with more than one word); used with or in place of [highlight]. */
    highlightAll: List<String> = emptyList(),
) {
    val style = LocalStyle.current
    // An accent used as the color of text is made to read on the page (the yellow accent on the white of the light theme would not).
    val accent = LocalAccent.current
    val background = LocalMetroColors.current.background
    val ink = if (color == accent) ColorMath.readableOn(color, background) else color
    val textStyle = TextStyle(
        color = ink,
        fontSize = if (style.isClassic) phoneFontSize(size) else size,
        fontWeight = style.weight(weight),
        fontFamily = fontFamily ?: style.font,
        lineHeight = lineHeight,
        textAlign = textAlign,
        fontFeatureSettings = if (tabular) "tnum" else null,
        letterSpacing = letterSpacing,
    )
    val shaped = if (minScale < 1f) modifier.shrinkToFit(minScale, singleLine = maxLines == 1) else modifier
    if (highlight.isBlank() && highlightAll.isEmpty()) {
        BasicText(text = text, modifier = shaped, style = textStyle, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    } else {
        BasicText(text = remember(text, highlight, highlightAll, accent) { highlightAll.fold(highlighted(text, highlight, accent)) { acc, w -> highlighted(acc, w, accent) } }, modifier = shaped, style = textStyle, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * The type ramp of Windows Phone (PhoneFontSize*, its pixels on a 480 wide page at 0.75): 14, 15, 17, 19, 24, 32. The classic look draws
 * the sizes in between on the nearest step; captions under 13 and the big titles over 34 keep theirs.
 */
fun phoneFontSize(size: TextUnit): TextUnit {
    if (!size.isSp) return size
    val v = size.value
    return when {
        v < 13f || v > 34f -> size
        v <= 14f -> 14.sp
        v <= 16f -> 15.sp
        v <= 18f -> 17.sp
        v <= 21f -> 19.sp
        // 22 and 23 stay: on the 24 step the titles of the settings broke in two lines.
        v < 24f -> size
        v <= 27f -> 24.sp
        else -> 32.sp
    }
}

/** [text] with every place that has [term] (any case) in [color]. */
fun highlighted(text: String, term: String, color: Color): AnnotatedString = highlighted(AnnotatedString(text), term, color)

/** The same on a text that already has marks: the new ones are added to them. */
fun highlighted(source: AnnotatedString, term: String, color: Color): AnnotatedString = buildAnnotatedString {
    append(source)
    val text = source.text
    val word = term.trim()
    if (word.isEmpty()) return@buildAnnotatedString
    var from = text.indexOf(word, ignoreCase = true)
    while (from >= 0) {
        addStyle(SpanStyle(color = color), from, from + word.length)
        from = text.indexOf(word, from + word.length, ignoreCase = true)
    }
}

/**
 * Lays the text out as if the room were wider and taller than it is, and draws it smaller by the same factor, so that the
 * whole of it fits: the longest word on a line of its own (the whole line for a single line), and all the lines in the height.
 * One pass of the layout, no state: nothing is drawn at a wrong size first.
 */
private fun Modifier.shrinkToFit(minScale: Float, singleLine: Boolean): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    val maxWidth = constraints.maxWidth
    // What the text needs across: its longest word, or its whole line when it must stay on one.
    val needed = if (singleLine) measurable.maxIntrinsicWidth(Constraints.Infinity) else measurable.minIntrinsicWidth(Constraints.Infinity)
    // One pixel of room on top: the text is measured in whole pixels, and a word that is a fraction too wide breaks in two.
    var scale = if (needed > maxWidth && needed > 0) (maxWidth.toFloat() / (needed + 1)).coerceAtLeast(minScale) else 1f
    var placeable = measurable.measure(virtual(constraints, scale))
    // Fewer lines at a smaller size: the height is looked at again until the size stops changing.
    if (constraints.hasBoundedHeight) {
        repeat(MAX_PASSES) {
            val height = placeable.height * scale
            if (height <= constraints.maxHeight || scale <= minScale) return@repeat
            scale = (scale * constraints.maxHeight / height).coerceAtLeast(minScale)
            placeable = measurable.measure(virtual(constraints, scale))
        }
    }
    val width = (placeable.width * scale).roundToInt().coerceIn(constraints.minWidth, constraints.maxWidth)
    val height = (placeable.height * scale).roundToInt().coerceAtLeast(constraints.minHeight)
    layout(width, height) {
        if (scale >= 1f) {
            placeable.place(0, 0)
        } else {
            placeable.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

/** The constraints of a room [scale] times as big as the real one in both ways. */
private fun virtual(c: Constraints, scale: Float): Constraints {
    if (scale >= 1f) return Constraints(minWidth = c.minWidth, maxWidth = c.maxWidth, minHeight = c.minHeight, maxHeight = Constraints.Infinity)
    val maxWidth = ceil(c.maxWidth / scale).toInt()
    return Constraints(minWidth = ceil(c.minWidth / scale).toInt().coerceAtMost(maxWidth), maxWidth = maxWidth)
}

/** How far the type of a text may shrink to fit, when nothing else is said. */
const val DEFAULT_MIN_SCALE = 0.5f

private const val MAX_PASSES = 4
