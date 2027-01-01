package com.metrowin.launcher.dialer

import com.metrowin.launcher.ui.components.MarkIcon
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.theme.onAccent
import com.metrowin.launcher.ui.theme.LocalStyle
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.metrowin.launcher.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.ui.anim.flipIn
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.litFill

private const val KEY_STEP_MS = 30

private val KEYS = listOf(
    listOf('1' to "", '2' to "ABC", '3' to "DEF"),
    listOf('4' to "GHI", '5' to "JKL", '6' to "MNO"),
    listOf('7' to "PQRS", '8' to "TUV", '9' to "WXYZ"),
    listOf('*' to "", '0' to "+", '#' to ""),
)

/**
 * The twelve keys of a phone, in the flat Metro style. A touch gives [onKey]; a long press on the 0 gives the plus, and on the 1 (when
 * [onVoicemail] is set) calls the voicemail, as on every phone. A long press on 2 to 9 gives [onLongKey] (the quick dial), and the keys in
 * [marked] show a dot to say they have a number.
 * Used by the dialer and, to send tones into a call, by the screen of a call.
 */
@Composable
fun DialPad(onKey: (Char) -> Unit, modifier: Modifier = Modifier, keyHeight: androidx.compose.ui.unit.Dp = 64.dp, onVoicemail: (() -> Unit)? = null,
    onLongKey: ((Char) -> Unit)? = null,
    marked: Set<Char> = emptySet(),
    /** Play the tone and a tick for each key (see [PhonePrefs.keyTones]). */
    tones: Boolean = false,
    /** Bigger digits and letters (see [PhonePrefs.bigText]). */
    big: Boolean = false,
) {
    val tone = rememberKeyTones(tones)
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val classic = LocalStyle.current.isClassic
    val star = stringResource(R.string.dial_key_star)
    val pound = stringResource(R.string.dial_key_pound)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        KEYS.forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { column, (key, letters) ->
                    var pressed by remember { mutableStateOf(false) }
                    Box(
                        // The keys turn in one after the other when the pad comes up, as the tiles of Windows Phone do.
                        Modifier.weight(1f).height(keyHeight).flipIn(rowIndex * 3 + column, stepMs = KEY_STEP_MS).testTag("dial:key:$key")
                            // TalkBack says "2, ABC" (a sign by its word), not the two texts one after the other.
                            .semantics(mergeDescendants = true) { contentDescription = keyDescription(key, letters, when (key) { '*' -> star; '#' -> pound; else -> null }) }
                            .then(if (classic) Modifier.watchPress { pressed = it } else Modifier)
                            .metroPress(
                                onClick = {
                                    if (tones) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    tone?.invoke(key)
                                    onKey(key)
                                },
                                onLongClick = when {
                                    key == '0' -> ({ onKey('+') })
                                    key == '1' && onVoicemail != null -> onVoicemail
                                    key in '2'..'9' && onLongKey != null -> ({ onLongKey(key) })
                                    else -> null
                                },
                            )
                            // Classic: an outline of 2 dp that fills with the accent colour under the finger; the other looks keep their fill.
                            .then(
                                if (classic) Modifier.background(if (pressed) accent else Color.Transparent).border(2.dp, if (pressed) accent else colors.foreground)
                                else Modifier.litFill(false),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (key in marked) MarkIcon(Mark.Dot, 6.dp, color = LocalAccent.current, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            // The digits are large and light, the letters small, as on Windows Phone.
                            MetroText(key.toString(), size = (if (classic) 36 else 30).let { if (big) it + 6 else it }.sp, weight = if (classic) FontWeight.Light else FontWeight.Normal, color = if (classic && pressed) onAccent() else colors.foreground)
                            if (letters.isNotEmpty()) MetroText(letters, size = if (big) 14.sp else 12.sp, weight = FontWeight.Normal, color = if (classic && pressed) onAccent() else colors.subtle)
                        }
                    }
                }
            }
        }
    }
}

/** Tells whether a finger is on the key, without taking the touch from what handles it. */
private fun Modifier.watchPress(onChange: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        onChange(true)
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
        } while (event.changes.any { it.pressed })
        onChange(false)
    }
}
