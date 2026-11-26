package com.metrowin.launcher.ui.mini

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.maps.NavSession
import com.metrowin.launcher.recents.RecentsOptions
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroToggle
import com.metrowin.launcher.ui.components.Spacing
import com.metrowin.launcher.ui.theme.LocalMetroColors

/**
 * What a mini app does when the user leaves it. It stays open in its own task until it is closed from the recent apps; the question
 * "close or keep it open" is asked only when nothing else can close it: the recent apps of the launcher do not replace those of Android.
 */
internal object MiniLeave {
    enum class Action { Ask, Keep, Close }

    /**
     * What leaving does. An app opened by another app, one that is kept open (a drive going on) and the case of the recent apps of the launcher
     * replacing Android's all keep it open; otherwise the user is asked, or the answer saved with "do not ask again" is used.
     */
    fun decide(fromLauncher: Boolean, keepsOpen: Boolean, replaceSystem: Boolean, ask: Boolean, closeChosen: Boolean): Action = when {
        !fromLauncher || keepsOpen || replaceSystem -> Action.Keep
        ask -> Action.Ask
        closeChosen -> Action.Close
        else -> Action.Keep
    }

    /** Maps with a drive going on is never closed (the route would be lost). */
    fun keepsOpen(id: String): Boolean = id == "maps" && NavSession.active

    fun decide(context: Context, id: String, fromLauncher: Boolean): Action =
        decide(fromLauncher, keepsOpen(id), RecentsOptions.replaceSystem(context), RecentsOptions.askOnLeave(context), RecentsOptions.closeOnLeave(context))
}

/** The question of [MiniLeave]: [onClose] ends the app, [onKeep] leaves it open in the background. */
@Composable
internal fun MiniLeaveDialog(name: String, onClose: (again: Boolean) -> Unit, onKeep: (again: Boolean) -> Unit) {
    var again by remember { mutableStateOf(false) }
    DialogFrame(onCancel = { onKeep(false) }) {
        MetroText(name, size = 22.sp, maxLines = 2)
        MetroText(stringResource(R.string.mini_leave_ask), size = 16.sp, weight = FontWeight.Normal, color = LocalMetroColors.current.subtle)
        MetroToggle(stringResource(R.string.mini_leave_remember), again, { again = it }, Modifier.testTag("miniLeave:remember"))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.Large)) {
            MetroButton(stringResource(R.string.mini_leave_close), Modifier.weight(1f).testTag("miniLeave:close"), onClick = { onClose(again) })
            MetroButton(stringResource(R.string.mini_leave_keep), Modifier.weight(1f).testTag("miniLeave:keep"), onClick = { onKeep(again) })
        }
    }
}
