package com.metrowin.launcher.ui.settings

import com.metrowin.launcher.gestures.LockAccessibilityService
import com.metrowin.launcher.data.DockSide
import com.metrowin.launcher.data.Dock
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.metrowin.launcher.R
import com.metrowin.launcher.data.RefreshChoice
import androidx.annotation.StringRes
import com.metrowin.launcher.data.AppLanguages
import com.metrowin.launcher.data.LaunchAnimation
import com.metrowin.launcher.data.OrientationMode
import com.metrowin.launcher.data.PagePadding
import com.metrowin.launcher.data.DeviceType
import com.metrowin.launcher.data.TabletMode
import com.metrowin.launcher.data.TabletOptions

/** How the launcher uses the screen: rotation (and with it landscape) and the refresh rate. */
@Composable
fun ScreenPage(env: SettingsEnv) {
    val settings = env.settings
    val modes = OrientationMode.entries
    SettingsPage {
        OptionList(
            label = stringResource(R.string.screen_orientation),
            options = modes.map { stringResource(it.label) },
            selected = modes.indexOf(settings.orientation),
            onSelect = { i -> env.onChange { it.copy(orientation = modes[i]) } },
            hint = stringResource(R.string.screen_orient_hint),
            tag = "screen:orientation", id = "screen.orientation",
        )
        val animations = LaunchAnimation.entries
        OptionList(
            label = stringResource(R.string.screen_launch),
            options = animations.map { stringResource(it.label) },
            selected = animations.indexOf(settings.launchAnimation),
            onSelect = { i -> env.onChange { it.copy(launchAnimation = animations[i]) } },
            hint = stringResource(R.string.screen_launch_hint) + " " + stringResource(R.string.screen_launch_hint_more),
            tag = "screen:launch", id = "screen.launch",
        )
        val paddings = PagePadding.entries
        OptionList(
            label = stringResource(R.string.screen_padding),
            options = paddings.map { stringResource(it.label) },
            selected = paddings.indexOf(settings.pagePadding),
            onSelect = { i -> env.onChange { it.copy(pagePadding = paddings[i]) } },
            hint = stringResource(R.string.screen_padding_hint),
            tag = "screen:padding", id = "screen.padding",
        )
        env.onLanguage?.let { change ->
            val tags = AppLanguages.tags
            OptionList(
                label = stringResource(R.string.screen_language),
                options = tags.map { stringResource(languageName(it)) },
                selected = tags.indexOf(AppLanguages.normalize(env.language)).coerceAtLeast(0),
                onSelect = { i -> change(tags[i]) },
                hint = stringResource(R.string.screen_language_hint),
                tag = "screen:language", id = "screen.language",
            )
        }
        val rates = listOf(R.string.screen_refresh_dynamic, R.string.screen_refresh_max, R.string.screen_refresh_sixty)
        OptionList(
            label = stringResource(R.string.screen_high_refresh),
            options = rates.map { stringResource(it) },
            selected = settings.refreshRate.ordinal,
            onSelect = { i -> env.onChange { it.copy(refreshRate = RefreshChoice.entries[i]) } },
            hint = stringResource(R.string.screen_high_refresh_hint),
            tag = "screen:refresh", id = "screen.refresh",
        )
        val context = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.remember(context) { TabletOptions.load(context); true }
        OptionList(
            label = stringResource(R.string.tablet_mode),
            options = TabletMode.entries.map { stringResource(tabletModeName(it)) },
            selected = TabletOptions.mode.ordinal,
            onSelect = { i -> TabletOptions.setMode(context, TabletMode.entries[i]) },
            hint = stringResource(R.string.tablet_mode_hint),
            tag = "screen:tabletmode", id = "screen.tabletmode",
        )
        ToggleSetting(
            stringResource(R.string.tablet_split), TabletOptions.splitLayouts,
            onChange = { TabletOptions.setSplitLayouts(context, it) },
            hint = stringResource(R.string.tablet_split_hint), tag = "screen:splitlayouts", id = "screen.splitlayouts",
            enabled = TabletOptions.active(TabletOptions.mode, DeviceType.of(context)),
        )
        ToggleSetting(
            stringResource(R.string.tablet_groups), TabletOptions.groupColumns,
            onChange = { TabletOptions.setGroupColumns(context, it) },
            hint = stringResource(R.string.tablet_groups_hint), tag = "screen:groupcolumns", id = "screen.groupcolumns",
            enabled = TabletOptions.active(TabletOptions.mode, DeviceType.of(context)),
        )
        ToggleSetting(
            stringResource(R.string.tablet_wall), TabletOptions.wall,
            onChange = { TabletOptions.wall = it },
            hint = stringResource(R.string.tablet_wall_hint), tag = "screen:wall", id = "screen.wall",
            enabled = TabletOptions.active(TabletOptions.mode, DeviceType.of(context)),
        )
        androidx.compose.runtime.remember(context) { Dock.load(context); true }
        val tablet = TabletOptions.active(TabletOptions.mode, DeviceType.of(context))
        ToggleSetting(
            stringResource(R.string.tablet_dock), Dock.on,
            onChange = { Dock.setOn(context, it); LockAccessibilityService.syncDock() },
            hint = stringResource(R.string.tablet_dock_hint), tag = "screen:dock", id = "screen.dock", enabled = tablet,
        )
        listOf(false to Dock.portrait, true to Dock.landscape).forEach { (landscape, side) ->
            OptionList(
                label = stringResource(if (landscape) R.string.tablet_dock_landscape else R.string.tablet_dock_portrait),
                options = listOf(R.string.tablet_dock_bottom, R.string.tablet_dock_left, R.string.tablet_dock_right).map { stringResource(it) },
                selected = side.ordinal,
                onSelect = { i -> Dock.setSide(context, landscape, DockSide.entries[i]) },
                tag = if (landscape) "screen:docklandscape" else "screen:dockportrait",
                id = if (landscape) "screen.docklandscape" else "screen.dockportrait",
            )
        }
        androidx.compose.runtime.remember(context) { com.metrowin.launcher.data.TabletApps.load(context); true }
        ToggleSetting(
            stringResource(R.string.tablet_switcher), com.metrowin.launcher.data.TabletApps.switcher,
            onChange = {
                com.metrowin.launcher.data.TabletApps.setSwitcher(context, it)
                if (it && !LockAccessibilityService.isRunning()) context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                LockAccessibilityService.syncDock()
            },
            hint = stringResource(R.string.tablet_switcher_hint), tag = "screen:switcher", id = "screen.switcher", enabled = tablet,
        )
        ToggleSetting(
            stringResource(R.string.tablet_dock_recents), Dock.recents,
            onChange = { Dock.setRecents(context, it) },
            tag = "screen:dockrecents", id = "screen.dockrecents", enabled = tablet,
        )
        ToggleSetting(
            stringResource(R.string.tablet_dock_floating), Dock.floating,
            onChange = {
                Dock.setFloating(context, it)
                if (it && !LockAccessibilityService.isRunning()) context.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                LockAccessibilityService.syncDock()
            },
            hint = stringResource(R.string.tablet_dock_floating_hint), tag = "screen:dockfloating", id = "screen.dockfloating", enabled = tablet,
        )
    }
}

@StringRes
private fun languageName(tag: String): Int = when (tag) {
    "en" -> R.string.language_en
    "it" -> R.string.language_it
    "fr" -> R.string.language_fr
    "es" -> R.string.language_es
    "de" -> R.string.language_de
    "pt" -> R.string.language_pt
    else -> R.string.language_system
}

@StringRes
private fun tabletModeName(mode: TabletMode): Int = when (mode) {
    TabletMode.Auto -> R.string.tablet_mode_auto
    TabletMode.Always -> R.string.tablet_mode_always
    TabletMode.Never -> R.string.tablet_mode_never
}
