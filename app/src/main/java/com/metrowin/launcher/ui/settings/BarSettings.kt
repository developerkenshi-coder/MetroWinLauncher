package com.metrowin.launcher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ActionBarStyle
import com.metrowin.launcher.ui.components.AppBar
import com.metrowin.launcher.ui.components.AppBarChoices
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.AppBarOptions
import com.metrowin.launcher.ui.components.LocalActionBar
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.SettingLabel

/** The bar as it will look, with its four signs and its menu, in the [style] under the finger: the choice is seen before it is made. */
@Composable
fun BarPreview(style: ActionBarStyle, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalActionBar provides style) {
        Column(modifier.testTag("start:actionbar:preview")) {
            SettingLabel(stringResource(R.string.bar_preview))
            AppBar(
                listOf(
                    AppBarItem(Mark.Add, stringResource(R.string.bar_pv_new)) {}.primary(),
                    AppBarItem(Mark.Search, stringResource(R.string.bar_search)) {},
                    AppBarItem(Mark.Refresh, stringResource(R.string.bar_pv_refresh)) {},
                    AppBarItem(Mark.Gear, stringResource(R.string.bar_pv_settings)) {}.marked(true),
                ),
                Modifier.padding(top = 6.dp),
                menu = listOf(AppBarItem("", stringResource(R.string.bar_pv_new)) {}, AppBarItem("", stringResource(R.string.bar_pv_refresh)) {}),
            )
        }
    }
}

/** The choices of the action bar that are kept in [AppBarOptions] (not in the settings of the launcher). */
@Composable
fun BarOptionsSettings(style: ActionBarStyle) {
    val context = LocalContext.current
    val c = AppBarOptions.current()
    val change = { f: (AppBarChoices) -> AppBarChoices -> AppBarOptions.update(context, f) }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        BarPreview(style)
        // Each is for one of the two looks of the bar (the hint says which); all are always here, so that the one wanted is found without changing the look first.
        ToggleSetting(
            label = stringResource(R.string.bar_names_title), checked = c.namesAlways, onChange = { v -> change { it.copy(namesAlways = v) } },
            hint = stringResource(R.string.bar_names_hint), tag = "start:barnames", id = "start.barnames",
        )
        ToggleSetting(
            label = stringResource(R.string.bar_accent_title), checked = c.retroAccent, onChange = { v -> change { it.copy(retroAccent = v) } },
            hint = stringResource(R.string.bar_accent_hint), tag = "start:baraccent", id = "start.baraccent",
        )
        ToggleSetting(
            label = stringResource(R.string.bar_compact_title), checked = c.compact, onChange = { v -> change { it.copy(compact = v) } },
            hint = stringResource(R.string.bar_compact_hint), tag = "start:barcompact", id = "start.barcompact",
        )
        StepperSetting(
            label = stringResource(R.string.bar_size_title), value = "${c.scale}%",
            onDecrement = { change { it.copy(scale = (it.scale - AppBarChoices.SCALE_STEP).coerceAtLeast(AppBarChoices.SCALE_MIN)) } },
            onIncrement = { change { it.copy(scale = (it.scale + AppBarChoices.SCALE_STEP).coerceAtMost(AppBarChoices.SCALE_MAX)) } },
            canDecrement = c.scale > AppBarChoices.SCALE_MIN, canIncrement = c.scale < AppBarChoices.SCALE_MAX,
            hint = stringResource(R.string.bar_size_hint), tag = "start:barsize", id = "start.barsize",
        )
        StepperSetting(
            label = stringResource(R.string.bar_stroke_title), value = "%.1f dp".format(c.stroke / 10f),
            onDecrement = { change { it.copy(stroke = (it.stroke - AppBarChoices.STROKE_STEP).coerceAtLeast(AppBarChoices.STROKE_MIN)) } },
            onIncrement = { change { it.copy(stroke = (it.stroke + AppBarChoices.STROKE_STEP).coerceAtMost(AppBarChoices.STROKE_MAX)) } },
            canDecrement = c.stroke > AppBarChoices.STROKE_MIN, canIncrement = c.stroke < AppBarChoices.STROKE_MAX,
            hint = stringResource(R.string.bar_stroke_hint), tag = "start:barstroke", id = "start.barstroke",
        )
        ToggleSetting(
            label = stringResource(R.string.bar_hide_title), checked = c.hideOnScroll, onChange = { v -> change { it.copy(hideOnScroll = v) } },
            hint = stringResource(R.string.bar_hide_hint), tag = "start:barhide", id = "start.barhide",
        )
    }
}
