package com.metrowin.launcher.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import com.metrowin.launcher.R
import com.metrowin.launcher.data.AppSearch
import com.metrowin.launcher.notifications.DigestRules
import com.metrowin.launcher.notifications.NotificationDigest
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.SettingLabel
import com.metrowin.launcher.ui.pages.PageChip

/**
 * The scheduled summary: the notifications of the chosen apps wait and come as one notification at the chosen hours. Off until turned on; kept in its own
 * preferences (see [NotificationDigest]), apart from the settings of the launcher.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationDigestSettings(env: SettingsEnv) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(NotificationDigest.on(context)) }
    var hours by remember { mutableStateOf(NotificationDigest.hours(context)) }
    var chosen by remember { mutableStateOf(NotificationDigest.apps(context)) }
    var query by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ToggleSetting(
            label = stringResource(R.string.digest_setting), checked = on,
            onChange = { v -> NotificationDigest.setOn(context, v); on = v; hours = NotificationDigest.hours(context) },
            hint = stringResource(if (env.settings.actionCenterEnabled) R.string.digest_hint else R.string.digest_needs_center),
            enabled = on || env.notificationAccess, tag = "notifications:digest",
        )
        if (on) {
            SettingLabel(stringResource(R.string.digest_hours))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DigestRules.HOURS.forEach { h ->
                    PageChip(hourLabel(h), h in hours, "digest:hour:$h") {
                        hours = if (h in hours) hours - h else (hours + h).sorted()
                        NotificationDigest.setHours(context, hours)
                    }
                }
            }
            SettingLabel(stringResource(R.string.digest_apps))
            MetroTextField(query, { query = it }, stringResource(R.string.search_apps), Modifier.testTag("digest:query"))
            val byPackage = remember(env.apps) { env.apps.filter { it.packageName != null }.distinctBy { it.packageName } }
            // Without a search the apps already chosen; with one, what it finds.
            val shown = if (query.isBlank()) byPackage.filter { it.packageName in chosen } else AppSearch.filter(byPackage, query).take(SHOWN)
            shown.forEach { app ->
                val pkg = app.packageName ?: return@forEach
                ToggleSetting(
                    app.label, pkg in chosen,
                    onChange = { v -> NotificationDigest.setApp(context, pkg, v); chosen = if (v) chosen + pkg else chosen - pkg },
                    tag = "digest:app:$pkg",
                )
            }
        }
    }
}

private const val SHOWN = 30
