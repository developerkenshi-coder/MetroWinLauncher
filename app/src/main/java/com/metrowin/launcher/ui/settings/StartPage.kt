package com.metrowin.launcher.ui.settings

import com.metrowin.launcher.data.WorldCities
import com.metrowin.launcher.data.City
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.pageBackground
import com.metrowin.launcher.ui.theme.tileColor
import com.metrowin.launcher.ui.theme.tileSurface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ActionBarStyle
import com.metrowin.launcher.data.ClockHours
import com.metrowin.launcher.data.FolderAnimation
import com.metrowin.launcher.data.FolderOpening
import com.metrowin.launcher.data.TileSpacing

/** The Start screen itself: its tiles, how many screens there are and where home is, the layouts, and putting it all back as it was. */
@Composable
fun StartPage(env: SettingsEnv) {
    val settings = env.settings
    SettingsPage {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingHeading(stringResource(R.string.start_tiles_title))
            ToggleSetting(
                label = stringResource(R.string.theme_more_tiles),
                checked = settings.moreTiles,
                onChange = { value -> env.onChange { it.copy(moreTiles = value) } },
                id = "start.moretiles",
            )
            val widthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.toFloat()
            // What this screen takes: a count the screen cannot hold is not offered, and a saved one it no longer holds is shown as the nearest.
            val choices = com.metrowin.launcher.data.TileGrid.customChoices(widthDp, com.metrowin.launcher.data.TileGrid.sidesFor(settings.pagePadding, widthDp))
            val at = choices.indexOfLast { it <= settings.tileColumns }.coerceAtLeast(0)
            val shownColumns = com.metrowin.launcher.data.TileGrid.columnsFor(
                widthDp, settings.moreTiles, com.metrowin.launcher.data.TileGrid.sidesFor(settings.pagePadding, widthDp), settings.tileColumns,
                androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.toFloat(),
            )
            // What the choices above do to Start, drawn small: the count of columns, the gap between tiles and how solid they are.
            TileGridPreview(shownColumns, settings.tileSpacing.factor, settings.tileOpacity)
            StepperSetting(
                label = stringResource(R.string.start_columns),
                value = if (choices[at] == 0) stringResource(R.string.start_columns_auto) else choices[at].toString(),
                onDecrement = { env.onChange { it.copy(tileColumns = choices[(at - 1).coerceAtLeast(0)]) } },
                onIncrement = { env.onChange { it.copy(tileColumns = choices[(at + 1).coerceAtMost(choices.lastIndex)]) } },
                canDecrement = at > 0,
                canIncrement = at < choices.lastIndex,
                hint = stringResource(R.string.start_columns_hint),
                tag = "start:columns",
                id = "start.columns",
            )
            ToggleSetting(
                label = stringResource(R.string.start_autoorder),
                checked = settings.startAutoOrder,
                onChange = { value -> env.onChange { it.copy(startAutoOrder = value) } },
                hint = stringResource(R.string.start_autoorder_hint),
                tag = "start:autoorder",
                id = "start.autoorder",
            )
            ToggleSetting(
                label = stringResource(R.string.start_free),
                checked = settings.freeLayout,
                onChange = { value -> env.onChange { it.copy(freeLayout = value) } },
                hint = stringResource(R.string.start_free_hint),
                tag = "start:free",
                id = "start.free",
            )
            ToggleSetting(
                label = stringResource(R.string.theme_tile_names),
                checked = settings.showTileNames,
                onChange = { value -> env.onChange { it.copy(showTileNames = value) } },
                hint = stringResource(R.string.theme_tile_names_hint),
                tag = "start:tilenames",
                id = "start.tilenames",
            )
            DropdownSetting(
                stringResource(R.string.theme_tile_spacing),
                options = TileSpacing.entries.map { stringResource(it.label) },
                selected = TileSpacing.entries.indexOf(settings.tileSpacing),
                onSelect = { i -> env.onChange { it.copy(tileSpacing = TileSpacing.entries[i]) } },
                tag = "start:spacing",
                id = "start.spacing",
            )
            DropdownSetting(
                label = stringResource(R.string.folder_open_title),
                options = FolderOpening.entries.map { stringResource(it.label) },
                selected = FolderOpening.entries.indexOf(settings.folderStyle.opening),
                onSelect = { i -> env.onChange { it.copy(folderStyle = it.folderStyle.copy(opening = FolderOpening.entries[i])) } },
                tag = "start:folderopen",
                id = "start.folderopen",
            )
            DropdownSetting(
                label = stringResource(R.string.folder_anim_title),
                options = FolderAnimation.entries.map { stringResource(it.label) },
                selected = FolderAnimation.entries.indexOf(settings.folderStyle.animation),
                onSelect = { i -> env.onChange { it.copy(folderStyle = it.folderStyle.copy(animation = FolderAnimation.entries[i])) } },
                tag = "start:folderanim",
                id = "start.folderanim",
            )
            StepperSetting(
                label = stringResource(R.string.theme_start_pages),
                value = settings.startPages.toString(),
                onDecrement = { env.onChange { it.copy(startPages = (it.startPages - 1).coerceAtLeast(1)) } },
                onIncrement = { env.onChange { it.copy(startPages = (it.startPages + 1).coerceAtMost(com.metrowin.launcher.data.LauncherSettings.MAX_START_PAGES)) } },
                canDecrement = settings.startPages > 1,
                canIncrement = settings.startPages < com.metrowin.launcher.data.LauncherSettings.MAX_START_PAGES,
                hint = stringResource(R.string.theme_start_pages_hint),
                tag = "start:pages",
                id = "start.pages",
            )
            // With several screens, one of them is home; the ones before it are to its left, so Start can have a screen on each side.
            if (settings.startPages > 1) {
                // Where the other Start screens are, as seen from the one the launcher opens on: to its right, to its left, or one on each side.
                val last = settings.startPages - 1
                val home = settings.homePage.coerceIn(0, last)
                val options = listOfNotNull(
                    stringResource(R.string.theme_secondary_right),
                    stringResource(R.string.theme_secondary_left),
                    stringResource(R.string.theme_secondary_both).takeIf { settings.startPages > 2 },
                )
                DropdownSetting(
                    label = stringResource(R.string.theme_home_page),
                    options = options,
                    selected = when {
                        home == 0 -> 0
                        home == last -> 1
                        else -> 2
                    },
                    onSelect = { i -> env.onChange { it.copy(homePage = when (i) { 0 -> 0; 1 -> last; else -> 1 }) } },
                    tag = "start:home",
                    id = "start.home",
                )
                SettingHint(stringResource(R.string.theme_home_page_hint))
                // The screen it returns to, whichever is home: the first option leaves it to the home.
                val favorite = settings.favoritePage.takeIf { it in 0..last } ?: -1
                DropdownSetting(
                    label = stringResource(R.string.theme_favorite_page),
                    options = listOf(stringResource(R.string.theme_favorite_default)) + (1..settings.startPages).map { stringResource(R.string.theme_favorite_n, it) },
                    selected = favorite + 1,
                    onSelect = { i -> env.onChange { it.copy(favoritePage = i - 1) } },
                    tag = "start:favorite",
                    id = "start.favorite",
                )
                SettingHint(stringResource(R.string.theme_favorite_hint))
            }
        }
        ToggleSetting(
            label = stringResource(R.string.theme_apps_left),
            checked = settings.appListLeft,
            onChange = { value -> env.onChange { it.copy(appListLeft = value) } },
            hint = stringResource(R.string.theme_apps_left_hint),
            tag = "start:appsleft",
            id = "start.appsleft",
        )
        DropdownSetting(
            label = stringResource(R.string.theme_apps_arrow),
            options = listOf(R.string.theme_apps_hint_arrow, R.string.theme_apps_hint_dots, R.string.theme_apps_hint_none).map { stringResource(it) },
            selected = settings.appsHint.ordinal,
            onSelect = { index -> env.onChange { it.copy(appsHint = com.metrowin.launcher.data.AppsHint.entries[index]) } },
            tag = "start:appsarrow",
            id = "start.appsarrow",
        )
        SettingHint(stringResource(R.string.theme_apps_arrow_hint))
        StartFeaturesSettings(env)
        LayoutsSettings(env)
        // Two touches: the first one asks, the second one restores.
        var confirmReset by remember { mutableStateOf(false) }
        ActionSetting(
            text = stringResource(if (confirmReset) R.string.theme_reset_start_confirm else R.string.theme_reset_start),
            onClick = {
                if (confirmReset) env.onResetStart()
                confirmReset = !confirmReset
            },
            hint = stringResource(R.string.theme_reset_start_hint),
            tag = "start:resetstart",
            id = "start.reset",
        )
    }
}

/** The clock and date above the tiles, and the bars of Start: the app bar and the action bar. (The status bar is on its own page.) */
@Composable
fun StartBarsPage(env: SettingsEnv) {
    val settings = env.settings
    SettingsPage {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingHeading(stringResource(R.string.start_clock_title))
            ToggleSetting(
                label = stringResource(R.string.theme_show_clock),
                checked = settings.showClock,
                onChange = { value -> env.onChange { it.copy(showClock = value) } },
                tag = "start:clock",
                id = "start.clock",
            )
            DropdownSetting(
                stringResource(R.string.clock_hours),
                options = ClockHours.entries.map { stringResource(it.label) },
                selected = ClockHours.entries.indexOf(settings.clockHours),
                onSelect = { i -> env.onChange { it.copy(clockHours = ClockHours.entries[i]) } },
                tag = "start:hours",
                id = "start.hours",
            )
            ToggleSetting(
                label = stringResource(R.string.clock_show_alarm),
                checked = settings.clockAlarm,
                onChange = { value -> env.onChange { it.copy(clockAlarm = value) } },
                enabled = settings.showClock,
                tag = "start:clockalarm",
                id = "start.alarm",
            )
            ToggleSetting(
                label = stringResource(R.string.clock_show_week),
                checked = settings.clockWeek,
                onChange = { value -> env.onChange { it.copy(clockWeek = value) } },
                enabled = settings.showClock,
                tag = "start:clockweek",
                id = "start.week",
            )
            val zones = remember { listOf<City?>(null) + WorldCities.all.sortedBy { it.name } }
            val none = stringResource(R.string.clock_second_none)
            DropdownSetting(
                label = stringResource(R.string.clock_second_zone),
                options = zones.map { it?.name ?: none },
                selected = zones.indexOfFirst { it?.zone == settings.clockZone }.coerceAtLeast(0),
                onSelect = { i -> env.onChange { it.copy(clockZone = zones[i]?.zone.orEmpty()) } },
                tag = "start:zone",
                id = "start.zone",
            )
            ToggleSetting(
                label = stringResource(R.string.theme_clock_taps),
                checked = settings.clockTaps,
                onChange = { value -> env.onChange { it.copy(clockTaps = value) } },
                hint = stringResource(R.string.theme_clock_taps_hint),
                enabled = settings.showClock,
                tag = "start:clocktaps",
                id = "start.clocktaps",
            )
        }
        ToggleSetting(
            label = stringResource(R.string.theme_app_bar),
            checked = settings.appBar,
            onChange = { value -> env.onChange { it.copy(appBar = value) } },
            hint = stringResource(R.string.theme_app_bar_hint),
            tag = "start:appbar",
            id = "start.appbar",
        )
        OptionList(
            label = stringResource(R.string.action_bar_title),
            options = ActionBarStyle.entries.map { stringResource(it.label) },
            selected = ActionBarStyle.entries.indexOf(settings.actionBar),
            onSelect = { i -> env.onChange { it.copy(actionBar = ActionBarStyle.entries[i]) } },
            hint = stringResource(R.string.action_bar_hint),
            tag = "start:actionbar",
            id = "start.actionbar",
        )
        BarOptionsSettings(settings.actionBar)
    }
}

/** How Start behaves: when it goes back to the top, what it locks, the undo, and the care of the screen. */
@Composable
fun StartBehaviourPage(env: SettingsEnv) {
    val settings = env.settings
    SettingsPage {
        StartBehaviourSettings(env)
        ToggleSetting(
            label = stringResource(R.string.theme_anti_burn_in),
            checked = settings.antiBurnIn,
            onChange = { value -> env.onChange { it.copy(antiBurnIn = value) } },
            hint = stringResource(R.string.theme_anti_burn_in_hint),
            tag = "start:antiburnin",
            id = "start.antiburnin",
        )
    }
}

/** A miniature Start with [columns] columns: a wide tile, a row of small ones and two medium ones, with the gap and the opacity of the settings. */
@Composable
private fun TileGridPreview(columns: Int, spacing: Float, opacity: Int) {
    val style = LocalStyle.current
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val gap = (3f * spacing).coerceIn(1f, 8f).dp
    val alpha = (opacity / 100f).coerceIn(0.2f, 1f)
    Box(Modifier.fillMaxWidth().testTag("start:preview"), contentAlignment = Alignment.Center) {
        Column(Modifier.width(PREVIEW_WIDTH).clip(style.squareShape).pageBackground().padding(6.dp), verticalArrangement = Arrangement.spacedBy(gap)) {
            val cell = (PREVIEW_WIDTH - 12.dp - gap * (columns - 1)) / columns
            fun span(n: Int) = cell * n + gap * (n - 1)
            Box(Modifier.width(span(columns)).height(span(2)).alpha(alpha).tileSurface(colors.tileColor(0, accent), style.smallTileShape))
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                repeat(columns) { Box(Modifier.size(cell).alpha(alpha).tileSurface(colors.tileColor(it + 1, accent), style.smallTileShape)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                val half = columns / 2
                Box(Modifier.size(span(half), span(half)).alpha(alpha).tileSurface(colors.tileColor(3, accent), style.smallTileShape))
                Box(Modifier.size(span(columns - half), span(half)).alpha(alpha).tileSurface(colors.tileColor(4, accent), style.smallTileShape))
            }
        }
    }
}

private val PREVIEW_WIDTH = 200.dp
