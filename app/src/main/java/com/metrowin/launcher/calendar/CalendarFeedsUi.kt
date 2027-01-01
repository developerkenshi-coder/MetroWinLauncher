package com.metrowin.launcher.calendar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.pages.PageNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The calendars the user subscribes to by address: add one (it is read at once), remove one. [onChanged] says the list or a copy changed. */
@Composable
fun FeedsDialog(onChanged: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val store = remember { FeedStore(context) }
    val scope = rememberCoroutineScope()
    var urls by remember { mutableStateOf(store.urls()) }
    var typed by remember { mutableStateOf("") }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.cal_feeds_title)) {
        PageNote(stringResource(R.string.cal_feeds_note))
        if (urls.isEmpty()) PageNote(stringResource(R.string.cal_feeds_none), Modifier.padding(top = 6.dp))
        urls.forEach { u ->
            Column(Modifier.padding(top = 8.dp)) {
                PageNote(u.removePrefix("https://").take(60))
                MetroButton(stringResource(R.string.cal_feeds_remove), Modifier.fillMaxWidth().testTag("cal:feeds:remove")) { store.remove(u); urls = store.urls(); onChanged() }
            }
        }
        MetroTextField(typed, { typed = it.take(500) }, stringResource(R.string.cal_feeds_hint), Modifier.padding(top = 10.dp).testTag("cal:feeds:url"), keyboardType = KeyboardType.Uri)
        MetroButton(stringResource(R.string.cal_feeds_add), Modifier.padding(top = 6.dp).fillMaxWidth().testTag("cal:feeds:add")) {
            val address = CalendarFeeds.normalize(typed)
            val had = address in store.urls()
            when {
                address == null -> MetroToast.show(context, R.string.cal_feeds_bad)
                store.add(typed) == FeedAdd.Full -> MetroToast.show(context, R.string.cal_feeds_full)
                else -> {
                    urls = store.urls(); typed = ""
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { store.fetch(address) }
                        if (n == null && !had) { store.remove(address); urls = store.urls() }
                        MetroToast.show(context, if (n == null) context.getString(R.string.cal_feeds_fail) else context.getString(R.string.cal_feeds_ok, n))
                        onChanged()
                    }
                }
            }
        }
    }
}
