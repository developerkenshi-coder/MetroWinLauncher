package com.metrowin.launcher.photos

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What can be cleaned from the library to free room: a group of pictures and what they weigh. */
class CleanGroup(val photos: List<Photo>) {
    val bytes: Long get() = photos.sumOf { it.bytes }
}

/** The three groups of the page "free up space". */
class CleanReport(val shots: CleanGroup, val videos: CleanGroup, val copies: CleanGroup)

/** Which pictures can go, as plain functions so that they are tested without a phone. Nothing is deleted here: the page moves them to the trash, where they stay [TrashPolicy.DAYS] days. */
object PhotoCleanup {
    const val SHOT_DAYS = 30
    const val BIG_VIDEO = 100L * 1024 * 1024
    private const val DAY_MS = 86_400_000L

    fun report(photos: List<Photo>, now: Long): CleanReport {
        // The kind of a folder is told once for each folder, not once for each picture.
        val shotFolder = HashMap<String, Boolean>()
        val shots = photos.filter { p ->
            !p.video && p.takenAt < now - SHOT_DAYS * DAY_MS &&
                shotFolder.getOrPut(p.folder) { SourceApps.of(p.path, p.album, p.owner).kind == SourceInfo.Kind.Screenshots }
        }
        val videos = photos.filter { it.video && it.bytes >= BIG_VIDEO }.sortedByDescending { it.bytes }
        // Of pictures that are the same file the oldest stays (the others are the copies); the extras are what can go.
        val copies = PhotoLibrary.duplicates(photos.filter { !it.video }).flatMap { group -> group.sortedBy { it.takenAt }.drop(1) }
        return CleanReport(CleanGroup(shots), CleanGroup(videos), CleanGroup(copies))
    }
}

/** The page "free up space": what can go, how much room it gives back, and a button that moves a group to the trash (after a question). */
@Composable
internal fun CleanPage(photos: List<Photo>, onTrash: (List<Photo>) -> Unit) {
    val context = LocalContext.current
    val report by produceState<CleanReport?>(null, photos) { value = withContext(Dispatchers.Default) { PhotoCleanup.report(photos, System.currentTimeMillis()) } }
    var asking by remember { mutableStateOf<CleanGroup?>(null) }
    MiniFrame {
        MetroText(stringResource(R.string.hf_clean_title).lowercase(), size = 44.sp, modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 8.dp).testTag("photos:clean"))
        val r = report
        if (r == null) Loading("photos:clean:loading")
        else LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 24.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item(key = "intro") { MetroText(stringResource(R.string.hf_clean_intro, TrashPolicy.DAYS), size = 16.sp, color = LocalMetroColors.current.subtle) }
            val rows = listOf(
                Triple(R.string.hf_clean_shots, r.shots, "photos:clean:shots"), Triple(R.string.hf_clean_videos, r.videos, "photos:clean:videos"), Triple(R.string.hf_clean_copies, r.copies, "photos:clean:copies"),
            )
            items(rows, key = { it.third }) { (label, group, tag) ->
                Column(Modifier.fillMaxWidth().background(LocalMetroColors.current.surface).padding(12.dp).testTag(tag), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetroText(stringResource(label, group.photos.size), size = 18.sp)
                    if (group.photos.isNotEmpty()) MetroButton(stringResource(R.string.hf_clean_move, Formatter.formatShortFileSize(context, group.bytes))) { asking = group }
                }
            }
            if (r.shots.photos.isEmpty() && r.videos.photos.isEmpty() && r.copies.photos.isEmpty()) item(key = "none") { MetroText(stringResource(R.string.hf_clean_none), size = 18.sp, color = LocalMetroColors.current.subtle) }
        }
    }
    asking?.let { group ->
        ConfirmBox(
            stringResource(R.string.hf_clean_ask, group.photos.size, Formatter.formatShortFileSize(context, group.bytes), TrashPolicy.DAYS), stringResource(R.string.hf_clean_yes),
            { onTrash(group.photos); asking = null }, { asking = null },
        )
    }
}
