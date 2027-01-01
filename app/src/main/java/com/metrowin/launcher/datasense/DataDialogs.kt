package com.metrowin.launcher.datasense

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.metrowin.launcher.R
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField

/** One value to write (a threshold of data or a goal of minutes): [onSave] gets the text, blank or 0 takes the entry away. */
@Composable
internal fun ValueDialog(title: String, hint: String, current: String, onSave: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    DialogFrame(onCancel = onCancel) {
        MetroText(title, size = 20.sp, weight = FontWeight.Normal, maxLines = 2)
        MetroTextField(text, { text = it.filter { c -> c.isLetterOrDigit() || c == '.' || c == ',' || c == ' ' }.take(12) }, hint, Modifier.testTag("ds:value"), keyboardType = KeyboardType.Text)
        MetroButton(stringResource(R.string.dsx_save), Modifier.testTag("ds:value:ok")) { onSave(text) }
    }
}

/** Writes the entry of [packageName] in the list kept under [key] ("app_limits" or "time_goals"); a value of 0 or less takes it away. */
internal fun setEntry(context: Context, key: String, packageName: String, value: Long) {
    val store = Prefs.open(context, Prefs.DATA_SENSE)
    val map = DataPlan.parseMap(store.getString(key, "").orEmpty()).toMutableMap()
    if (value > 0) map[packageName] = value else map.remove(packageName)
    store.edit { putString(key, DataPlan.formatMap(map)) }
    DataLimitWatch.schedule(context)
}
