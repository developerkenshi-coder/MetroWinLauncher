package com.metrowin.launcher.ui.settings

import com.metrowin.launcher.ui.components.ChoiceRow
import com.metrowin.launcher.notifications.WatchMode
import com.metrowin.launcher.notifications.NotificationHub
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import com.metrowin.launcher.notifications.NotifAlertOptions
import com.metrowin.launcher.ui.components.MetroType
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableFloatStateOf
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.metrowin.launcher.R
import com.metrowin.launcher.data.QuickAction
import com.metrowin.launcher.shizukuterminal.ShizukuTerminalActivity
import com.metrowin.launcher.ui.actioncenter.QuickButton
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.SettingLabel
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.frame

/** The Action Center: whether it is on, which four buttons sit on top of it, its sliders and the volume panel. */
@Composable
fun ActionsPage(env: SettingsEnv) {
    val colors = LocalMetroColors.current
    val order = QuickAction.order(env.settings.quickActions)
    val slots = order.take(QuickAction.SLOTS)
    var selected by remember { mutableIntStateOf(0) }
    // The button held and dragged along the row, and how far it has gone.
    var dragIndex by remember { mutableIntStateOf(-1) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var slotWidth by remember { mutableFloatStateOf(1f) }
    SettingsPage {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            SettingHeading(stringResource(R.string.actions_center_title))
            ToggleSetting(
                label = stringResource(R.string.ac_enabled),
                checked = env.settings.actionCenterEnabled,
                onChange = { value -> env.onChange { it.copy(actionCenterEnabled = value) } },
                hint = stringResource(R.string.ac_enabled_hint),
                tag = "notifications:enabled", id = "ac.enabled",
            )
            EdgeSetting(env)
            Column(Modifier.settingAnchor("ac.buttons")) {
                SettingLabel(stringResource(R.string.settings_quick_actions))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.onSizeChanged { slotWidth = it.width / slots.size.toFloat() }) {
                    slots.forEachIndexed { index, action ->
                        QuickButton(
                            action, on = true, onClick = { selected = index },
                            modifier = Modifier
                                .weight(1f)
                                .zIndex(if (dragIndex == index) 1f else 0f)
                                .graphicsLayer { translationX = if (dragIndex == index) dragX else 0f }
                                .pointerInput(slots) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            dragIndex = index
                                            dragX = 0f
                                            selected = index
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragX += amount.x
                                        },
                                        onDragEnd = {
                                            val to = (index + (dragX / slotWidth).roundToInt()).coerceIn(0, slots.lastIndex)
                                            dragIndex = -1
                                            dragX = 0f
                                            if (to != index) {
                                                env.onChange { s -> s.copy(quickActions = QuickAction.move(order, index, to).map { it.id }) }
                                                selected = to
                                            }
                                        },
                                        onDragCancel = {
                                            dragIndex = -1
                                            dragX = 0f
                                        },
                                    )
                                }
                                .then(if (index == selected) Modifier.frame(3.dp, colors.foreground, LocalStyle.current.cardShape) else Modifier),
                        )
                    }
                }
                MetroText(
                    stringResource(R.string.settings_pick_action),
                    size = MetroType.Note, weight = FontWeight.Normal, color = colors.subtle, maxLines = Int.MAX_VALUE,
                    modifier = Modifier.padding(top = 10.dp, bottom = 10.dp),
                )
                QuickAction.entries.chunked(QuickAction.SLOTS).forEach { row ->
                    Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { action ->
                            QuickButton(
                                action, on = action in slots,
                                onClick = {
                                    env.onChange { s -> s.copy(quickActions = QuickAction.assign(order, selected, action).map { it.id }) }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            SettingHint(stringResource(R.string.ac_reorder_hint))
            AdvancedGroup(listOf("ac.shizuku")) { ShizukuSetting() }
            ToggleSetting(
                label = stringResource(R.string.ac_sliders),
                checked = env.settings.actionSliders,
                onChange = { value -> env.onChange { it.copy(actionSliders = value) } },
                hint = stringResource(R.string.ac_sliders_hint),
                tag = "actions:sliders", id = "ac.sliders",
            )
            ActionCenterExtrasSettings(env)
        }
        ToggleSetting(
            label = stringResource(R.string.ac_volume_panel),
            checked = env.settings.volumePanel,
            onChange = { value -> env.onChange { it.copy(volumePanel = value) } },
            hint = stringResource(R.string.ac_volume_panel_hint),
            tag = "actions:volumepanel", id = "ac.volume",
        )
    }
}

/** What Shizuku does for the buttons lives in the Shizuku Terminal; this only leads there. */
@Composable
private fun ShizukuSetting() {
    val context = LocalContext.current
    ActionSetting(
        stringResource(R.string.st_open_terminal),
        onClick = { runCatching { context.startActivity(Intent(context, ShizukuTerminalActivity::class.java)) } },
        hint = stringResource(R.string.ac_shizuku_hint),
        tag = "actions:shizuku", id = "ac.shizuku",
    )
}

/** What is done with the notifications that arrive: who reads them, which show, which are held, and for which apps. (The Action Center itself is on the Bars page.) */
@Composable
fun NotificationsPage(env: SettingsEnv) {
    SettingsPage {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            SettingHeading(stringResource(R.string.actions_notifications_title))
            Column(Modifier.settingAnchor("ac.access")) {
                SettingLabel(stringResource(R.string.settings_notification_access))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    MetroText(
                        stringResource(if (env.notificationAccess) R.string.toggle_on else R.string.toggle_off),
                        size = 22.sp, modifier = Modifier.weight(1f),
                    )
                    MetroButton(
                        stringResource(if (env.notificationAccess) R.string.settings_manage else R.string.ac_turn_on),
                        onClick = env.onManageNotificationAccess,
                    )
                }
            }
            ToggleSetting(
                label = stringResource(R.string.notif_peek),
                checked = env.settings.notificationPeek,
                onChange = { value -> env.onChange { it.copy(notificationPeek = value) } },
                hint = stringResource(R.string.notif_peek_hint),
                enabled = env.notificationAccess,
                tag = "notifications:peek", id = "ac.peek",
            )
            ToggleSetting(
                label = stringResource(R.string.notif_inline_reply),
                checked = env.settings.inlineReply,
                onChange = { value -> env.onChange { it.copy(inlineReply = value) } },
                hint = stringResource(R.string.notif_inline_reply_hint),
                enabled = env.notificationAccess && env.settings.actionCenterEnabled,
                tag = "notifications:reply", id = "ac.reply",
            )
            ToggleSetting(
                label = stringResource(R.string.notif_group),
                checked = env.settings.groupConversations,
                onChange = { value -> env.onChange { it.copy(groupConversations = value) } },
                hint = stringResource(R.string.notif_group_hint),
                enabled = env.notificationAccess && env.settings.actionCenterEnabled,
                tag = "notifications:group", id = "ac.group",
            )
            ToggleSetting(
                label = stringResource(R.string.ac_banner),
                checked = env.settings.toastBanner,
                onChange = { value -> env.onChange { it.copy(toastBanner = value) } },
                hint = stringResource(R.string.ac_banner_hint),
                enabled = env.notificationAccess && env.settings.actionCenterEnabled,
                tag = "notifications:banner", id = "ac.banner",
            )
            OverlaySettings(env)
            ToggleSetting(
                label = stringResource(R.string.ac_sounds),
                checked = env.settings.metroSounds,
                onChange = { value -> env.onChange { it.copy(metroSounds = value) } },
                hint = stringResource(R.string.ac_sounds_hint),
                tag = "notifications:sounds", id = "ac.sounds",
            )
            ToggleSetting(
                label = stringResource(R.string.ac_panel_sounds),
                checked = env.settings.panelSounds,
                onChange = { value -> env.onChange { it.copy(panelSounds = value) } },
                hint = stringResource(R.string.ac_panel_sounds_hint),
                enabled = env.settings.metroSounds,
                tag = "notifications:panelsounds", id = "ac.panelsounds",
            )
            NotificationAlertSettings(env)
            ToggleSetting(
                label = stringResource(R.string.ac_hide_system),
                checked = env.settings.hideSystemNotifications,
                onChange = { value -> env.onChange { it.copy(hideSystemNotifications = value) } },
                hint = stringResource(R.string.ac_hide_system_hint),
                enabled = env.notificationAccess && env.settings.actionCenterEnabled && env.settings.toastBanner,
                tag = "notifications:hidesystem", id = "ac.hide",
            )
            WatchSetting(env)
            NotificationExtrasSettings(env)
        }
        NotificationAppsSetting(env)
    }
}

/** Phone, watch or both. Nothing is picked until the user does: notifications behave as before. */
@Composable
private fun WatchSetting(env: SettingsEnv) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(NotifAlertOptions.watchMode(context)) }
    val labels = listOf(R.string.ac_watch_both, R.string.ac_watch_off, R.string.ac_watch_always, R.string.ac_watch_never)
    Column(Modifier.settingAnchor("ac.watch").testTag("notifications:watch"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MetroText(stringResource(R.string.ac_watch), size = 20.sp)
        MetroText(stringResource(R.string.ac_watch_hint), size = 14.sp, color = LocalMetroColors.current.subtle)
        WatchMode.entries.forEachIndexed { index, entry ->
            // "Never" takes the notification away from Android: only with that already allowed.
            val enabled = entry != WatchMode.NEVER || env.settings.hideSystemNotifications
            ChoiceRow(
                listOf(stringResource(labels[index])), if (mode == entry) 0 else -1,
                { if (enabled) { mode = entry; NotifAlertOptions.setWatchMode(context, entry); NotificationHub.sweep() } },
                Modifier.testTag("notifications:watch:${entry.name}").alpha(if (enabled) 1f else 0.4f),
            )
        }
    }
}

/** The banner over other apps: on only when Android also lets the launcher draw there, and turning it on without that opens the screen that gives it. */
@Composable
private fun OverlaySettings(env: SettingsEnv) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = Settings.canDrawOverlays(context) }
    OverlayToggle(
        label = R.string.ac_overlay, hint = R.string.ac_overlay_hint, on = env.settings.overlayBanner, allowed = allowed,
        needs = R.string.ac_overlay_needs,
        enabled = env.notificationAccess && env.settings.actionCenterEnabled && env.settings.toastBanner, tag = "notifications:overlay", id = "ac.overlay",
        onChange = { value -> env.onChange { it.copy(overlayBanner = value) }; if (value && !allowed) askToDrawOverApps(context) },
    )
}

/** The Action Center pulled down over other apps: it draws with the accessibility service (the one that locks the screen), not with the permission of the banner. */
@Composable
internal fun EdgeSetting(env: SettingsEnv) {
    OverlayToggle(
        label = R.string.ac_edge, hint = R.string.ac_edge_hint, on = env.settings.edgeActionCenter, allowed = env.lockServiceEnabled,
        needs = R.string.gest_lock_needs_service,
        enabled = env.notificationAccess && env.settings.actionCenterEnabled, tag = "notifications:edge", id = "ac.edge",
        onChange = { value -> env.onChange { it.copy(edgeActionCenter = value) }; if (value && !env.lockServiceEnabled) env.onOpenAccessibilitySettings() },
    )
}

@Composable
private fun OverlayToggle(
    label: Int, hint: Int, on: Boolean, allowed: Boolean, needs: Int, enabled: Boolean, tag: String, id: String, onChange: (Boolean) -> Unit,
) {
    ToggleSetting(
        label = stringResource(label),
        checked = on && allowed,
        onChange = onChange,
        hint = stringResource(if (allowed) hint else needs),
        enabled = enabled,
        tag = tag, id = id,
    )
}

private fun askToDrawOverApps(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
