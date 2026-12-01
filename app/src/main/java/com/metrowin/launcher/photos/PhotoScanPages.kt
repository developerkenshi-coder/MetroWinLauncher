package com.metrowin.launcher.photos

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.theme.LocalMetroColors

private val SIDE = 24.dp

@Composable
private fun ScanFrame(title: String, tag: String, content: @Composable ColumnScope.() -> Unit) {
    MiniFrame {
        MetroText(title.lowercase(), size = 44.sp, modifier = Modifier.padding(start = SIDE, top = 8.dp, bottom = 8.dp).testTag(tag))
        content()
    }
}

/** The pictures that show the same scene (see [PerceptualHash]), found by a scan that is made on the phone and nothing of which leaves it. A long press picks, the bar moves the picked to the trash. */
@Composable
internal fun SimilarPage(photos: List<Photo>, scanned: ScanResult?, ctx: GridContext, onScan: () -> Unit, onDelete: (List<Photo>) -> Unit) {
    val context = LocalContext.current
    val picked = remember(scanned, ctx.selection.ids) { scanned?.similar.orEmpty().flatten().filter { it.key in ctx.selection.ids } }
    BackHandler(enabled = ctx.selection.mode) { ctx.selection.clear() }
    ScanFrame(stringResource(R.string.hf_similar_title), "photos:similar") {
        Column(Modifier.fillMaxWidth().padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MetroText(stringResource(R.string.hf_scan_intro), size = 16.sp, color = LocalMetroColors.current.subtle)
            MetroButton(stringResource(if (scanned == null) R.string.hf_scan_button else R.string.hf_scan_again), Modifier.testTag("photos:scan"), onClick = onScan)
        }
        when {
            scanned == null -> Unit
            scanned.similar.isEmpty() -> MetroText(stringResource(R.string.hf_similar_none), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(SIDE))
            else -> Column(Modifier.weight(1f)) {
                PhotoSections(
                    scanned.similar.mapIndexed { i, g -> GridSection("sim:$i", context.getString(R.string.hf_similar_group, g.size), g) }, "photos:similar:list", ctx,
                )
            }
        }
        if (ctx.selection.mode) {
            Notice(context.resources.getQuantityString(R.plurals.ph_selected, picked.size, picked.size), stringResource(R.string.ph_cancel), onAction = ctx.selection::clear)
            PhotoBar(listOf(BarItem(PhotoIcon.Trash, stringResource(R.string.pv_delete), tag = "photos:similar:delete") { onDelete(picked); ctx.selection.clear() }))
        }
    }
}

/** Where the pictures were taken: the squares of the map with their count, each opening its pictures and the map of the launcher. */
@Composable
internal fun PlacesPage(scanned: ScanResult?, ctx: GridContext, onScan: () -> Unit, onAllow: () -> Unit) {
    val context = LocalContext.current
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    val places = scanned?.places.orEmpty()
    val place = chosen?.let { places.getOrNull(it) }
    BackHandler(enabled = place != null) { chosen = null }
    val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED
    ScanFrame(stringResource(R.string.hf_places_title), "photos:places") {
        if (place != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = SIDE), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetroText(coordinates(place.lat, place.lon), size = 22.sp, modifier = Modifier.weight(1f))
                MetroButton(stringResource(R.string.hf_open_map), Modifier.testTag("photos:places:map")) {
                    runCatching {
                        context.startActivity(
                            Intent(context, com.metrowin.launcher.maps.MapsActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, "${place.lat},${place.lon}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
            PhotoSections(listOf(GridSection("place", null, place.photos)), "photos:places:photos", ctx)
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MetroText(stringResource(R.string.hf_places_intro), size = 16.sp, color = LocalMetroColors.current.subtle)
                if (!allowed) MetroButton(stringResource(R.string.hf_places_allow), Modifier.testTag("photos:places:allow"), onClick = onAllow)
                MetroButton(stringResource(if (scanned == null) R.string.hf_scan_button else R.string.hf_scan_again), Modifier.testTag("photos:scan"), onClick = onScan)
            }
            if (scanned != null && places.isEmpty()) MetroText(stringResource(R.string.hf_places_none), size = 18.sp, color = LocalMetroColors.current.subtle, modifier = Modifier.padding(SIDE))
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("photos:places:list"), contentPadding = androidx.compose.foundation.layout.PaddingValues(SIDE), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(places.size, key = { "${places[it].lat},${places[it].lon}" }) { i ->
                    val p = places[i]
                    Row(Modifier.fillMaxWidth().metroPress(onClick = { chosen = i }).testTag("place:$i"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Thumb(p.photos.first(), Modifier.size(64.dp), ctx.prefs, fill = true)
                        Column(Modifier.weight(1f)) {
                            MetroText(coordinates(p.lat, p.lon), size = 18.sp, maxLines = 1)
                            MetroText(context.resources.getQuantityString(R.plurals.ph_count, p.photos.size, p.photos.size), size = 14.sp, color = LocalMetroColors.current.subtle, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
