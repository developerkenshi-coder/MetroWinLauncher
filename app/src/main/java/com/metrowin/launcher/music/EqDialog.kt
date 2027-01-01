package com.metrowin.launcher.music

import com.metrowin.launcher.ui.tablet.tabletWide
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.player.PlayerEngine
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroSlider
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlin.math.roundToInt

/**
 * The equalizer of the player of the launcher by bands, and its bass boost. The curve is kept for the kind of output it was drawn for (the
 * speaker, or the headphones) and plays instead of the preset while the switch is on.
 */
@Composable
internal fun EqDialog(onClose: () -> Unit) {
    val state = PlayerEngine.state
    DialogFrame(onCancel = onClose) {
        MetroText(stringResource(R.string.pl_equalizer_title), size = 22.sp)
        MetroToggle(stringResource(R.string.np_eq_custom), state.eqCustom, onChange = { PlayerEngine.useCustomEq(it) }, modifier = Modifier.testTag("np:eq:custom"))
        Column(Modifier.heightIn(max = if (tabletWide(600)) 640.dp else 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            state.eqBands.forEachIndexed { i, band ->
                val span = (band.max - band.min).coerceAtLeast(1)
                MetroText("${bandName(band.hz)}  ${levelName(band.level)}", size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 4.dp))
                MetroSlider((band.level - band.min).toFloat() / span, { PlayerEngine.setBand(i, band.min + (it * span).roundToInt()) }, "${bandName(band.hz)} ${levelName(band.level)}", Modifier.testTag("np:eq:band:$i"))
            }
            if (state.bass >= 0) {
                MetroText(stringResource(R.string.np_eq_bass, state.bass / 10), size = 14.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(top = 8.dp))
                MetroSlider(state.bass / 1000f, { PlayerEngine.setBass((it * 1000).roundToInt()) }, stringResource(R.string.np_eq_bass, state.bass / 10), Modifier.testTag("np:eq:bass"))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(R.string.np_eq_reset), Modifier.weight(1f).testTag("np:eq:reset")) { PlayerEngine.resetCustomEq() }
            MetroButton(stringResource(android.R.string.ok), Modifier.weight(1f).testTag("np:eq:ok"), onClick = onClose)
        }
    }
}
