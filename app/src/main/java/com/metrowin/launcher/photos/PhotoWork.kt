package com.metrowin.launcher.photos

import android.text.format.Formatter
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.LocalPowerSaving
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlin.math.roundToInt

/** What the bar says for a job. */
internal fun workLabel(kind: WorkKind): Int = when (kind) {
    WorkKind.Trash -> R.string.hf_work_trash
    WorkKind.Vault -> R.string.hf_work_vault
    WorkKind.Restore -> R.string.hf_work_restore
    WorkKind.Copy -> R.string.hf_work_copy
    WorkKind.Forever -> R.string.hf_work_forever
    WorkKind.Backup -> R.string.hf_work_backup
    WorkKind.RestoreBackup -> R.string.hf_work_restore_backup
    WorkKind.Scan -> R.string.hf_work_scan
    WorkKind.Mirror -> R.string.hf_work_mirror
    WorkKind.Move -> R.string.hf_work_move
}

/**
 * The progress of a long job (a big video moved to the vault or the trash, put back, copied, deleted): what is being done, how many of how many, how many bytes of how many,
 * and a bar of the accent that fills smoothly with a light that runs along it. The light and the smoothing stop with reduced motion and while saving battery.
 */
@Composable
internal fun WorkBar(work: Work, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val accent = LocalAccent.current
    val still = LocalReduceMotion.current || LocalPowerSaving.current
    val fraction by animateFloatAsState(work.fraction, tween(if (still) 0 else 320, easing = LinearEasing), label = "work-fill")
    val sheen by rememberInfiniteTransition(label = "work-sheen").animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "run")
    val title = stringResource(workLabel(work.kind))
    val detail = listOfNotNull(
        if (work.items > 1) stringResource(R.string.hf_work_items, minOf(work.item + 1, work.items), work.items) else null,
        if (work.total > 0) stringResource(R.string.hf_work_size, Formatter.formatShortFileSize(context, minOf(work.done, work.total)), Formatter.formatShortFileSize(context, work.total)) else null,
    ).joinToString(" · ")
    Column(
        modifier.fillMaxWidth().background(colors.surface).padding(horizontal = 24.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "$title, $detail"; progressBarRangeInfo = ProgressBarRangeInfo(work.fraction, 0f..1f) }.testTag("photos:work"),
    ) {
        Row {
            MetroText(title, size = 16.sp, weight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
            MetroText("${(fraction * 100).roundToInt()}%", size = 16.sp, color = accent, maxLines = 1)
        }
        if (detail.isNotEmpty()) MetroText(detail, size = 13.sp, weight = FontWeight.Normal, color = colors.subtle, maxLines = 1)
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(5.dp).background(colors.inactive)) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(fraction).background(accent).clipToBounds().drawBehind {
                    if (still) return@drawBehind
                    val band = 48.dp.toPx()
                    drawRect(Color.White.copy(alpha = 0.4f), Offset(sheen * (size.width + band) - band, 0f), Size(band, size.height))
                },
            )
        }
    }
}
