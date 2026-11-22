package com.metrowin.launcher.fdroid

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote

/** What the page of an app and the page of the downloads draw for a download in its stages (FG63, FG65, FG66). */

/** The stage of a download in three squares: fetching, checking, installing. The one on its way fills as the bytes come; the ones before it are full. */
@Composable
fun FdPhaseSquares(job: FdJob) {
    val step = when (job.phase) { FdPhase.Verifying -> 1; FdPhase.Installing -> 2; else -> 0 }
    val label = when (step) { 1 -> R.string.fd_step_check; 2 -> R.string.fd_step_put; else -> R.string.fd_step_get }
    Row(Modifier.fillMaxWidth().testTag("fd:job:steps"), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        FdSteps(3, step, frac = if (step == 0) job.percent / 100f else 1f)
        MetroText(stringResource(label), size = 14.sp, weight = FontWeight.Normal, maxLines = 2, modifier = Modifier.weight(1f))
    }
}

/** A download that failed: a big sign in a square of red and the cause in plain words (FG65). The buttons are the block's. */
@Composable
fun FdFailure(job: FdJob) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Row(Modifier.fillMaxWidth().testTag("fd:job:fail"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).background(FdColors.warn), contentAlignment = Alignment.Center) { MetroText("!", size = 32.sp, color = FdStyle.ink(FdColors.warn), maxLines = 1) }
        MetroText(failText(context, job), size = 14.sp, weight = FontWeight.Normal, color = FdColors.warn.readable(), maxLines = Int.MAX_VALUE, modifier = Modifier.weight(1f))
    }
}

/** An install that ended well: a tick that draws itself, the word, and the hash that was checked (FG66). */
@Composable
fun FdDone(job: FdJob) {
    Row(Modifier.fillMaxWidth().testTag("fd:job:done"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        FdCheck(40.dp, FdColors.fresh)
        Column(Modifier.weight(1f)) {
            MetroText(stringResource(if (job.mode == FdMode.Save) R.string.fd_dl_saved else R.string.fd_is_installed), size = 20.sp, maxLines = Int.MAX_VALUE)
            PageNote(jobText(job), Modifier.testTag("fd:job:text"))
        }
    }
}

/** The details of a failure for whoever wants them: the words, what Android or the server said, the hash that was checked (FG65). */
@Composable
fun FdFailDetails(job: FdJob, onClose: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    DialogFrame(onCancel = onClose, title = stringResource(R.string.fd_details)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MetroText(job.app.name + " · " + job.release, size = 16.sp, maxLines = Int.MAX_VALUE)
            PageNote(failText(context, job))
            if (job.detail.isNotEmpty()) PageNote(job.detail)
            if (job.error != FdError.None) PageNote(job.error.name)
            if (job.hash.isNotEmpty()) PageNote(stringResource(R.string.fd_ph_hash, job.hash.take(16)))
            MetroButton(stringResource(R.string.fd_close), Modifier.fillMaxWidth().heightIn(min = 48.dp), ButtonRole.Primary) { onClose() }
        }
    }
}
