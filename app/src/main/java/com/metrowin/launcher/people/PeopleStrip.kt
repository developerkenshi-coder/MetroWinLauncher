package com.metrowin.launcher.people

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.onAccent

/** The letter under [fraction] (0 at the top, 1 at the foot) of a strip of [count] letters. */
internal fun letterAt(fraction: Float, count: Int): Int = (fraction * count).toInt().coerceIn(0, (count - 1).coerceAtLeast(0))

/**
 * A strip of the letters that have people along the right edge of the list: a finger put on it or slid along it takes the list to that
 * letter at once, and a square with the letter shows where it is. It gives the list its fast scroll. The strip takes the horizontal
 * drags that start on it too, so the page of the hub does not turn while the finger is on it. TalkBack has the jump list instead.
 */
@Composable
internal fun AlphabetStrip(letters: List<String>, onLetter: (String) -> Unit, modifier: Modifier = Modifier) {
    if (letters.size < 2) return
    var active by remember { mutableIntStateOf(-1) }
    val colors = LocalMetroColors.current
    Box(modifier.fillMaxHeight().width(28.dp).clearAndSetSemantics {}.testTag("people:strip"), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.heightIn(max = 640.dp).fillMaxHeight().width(28.dp)
                .pointerInput(letters) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var change = down
                        do {
                            val at = letterAt(change.position.y / size.height, letters.size)
                            if (at != active) { active = at; onLetter(letters[at]) }
                            val event = awaitPointerEvent()
                            change = event.changes.first()
                            change.consume()
                        } while (change.pressed)
                        active = -1
                    }
                },
        ) {
            letters.forEachIndexed { i, letter ->
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    MetroText(letter, size = 12.sp, weight = FontWeight.Normal, maxLines = 1, color = if (i == active) LocalAccent.current else colors.subtle)
                }
            }
        }
        if (active in letters.indices) Box(Modifier.requiredSize(72.dp).offset(x = (-64).dp).background(LocalAccent.current), contentAlignment = Alignment.Center) {
            MetroText(letters[active], size = 44.sp, color = onAccent())
        }
    }
}
