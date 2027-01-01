package com.metrowin.launcher.people

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.metrowin.launcher.R

/** "today", "3 days ago", "5 weeks ago", "8 months ago", "2 years ago": [time] as the phone's language says it; the sizes are in [PeopleTools.ago]. */
@Composable
internal fun agoText(time: Long, now: Long = System.currentTimeMillis()): String {
    val ago = PeopleTools.ago(time, now)
    return when (ago.unit) {
        AgoUnit.Today -> stringResource(R.string.pp_ago_today)
        AgoUnit.Days -> pluralStringResource(R.plurals.pp_ago_days, ago.value, ago.value)
        AgoUnit.Weeks -> pluralStringResource(R.plurals.pp_ago_weeks, ago.value, ago.value)
        AgoUnit.Months -> pluralStringResource(R.plurals.pp_ago_months, ago.value, ago.value)
        AgoUnit.Years -> pluralStringResource(R.plurals.pp_ago_years, ago.value, ago.value)
    }
}
