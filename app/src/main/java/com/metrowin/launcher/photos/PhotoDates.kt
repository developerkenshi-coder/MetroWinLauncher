package com.metrowin.launcher.photos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.ChoiceRow
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import java.time.LocalDateTime
import java.time.ZoneId

/** The date a file name carries ("IMG_20240102_101500.jpg", "Screenshot_2024-01-02-10-15-00.png", "IMG-20240102-WA0007.jpg"), and the spreading of one date over many pictures. Pure, tested. */
object FileNameDates {
    private val compact = Regex("""(?<!\d)((?:19|20)\d{2})(\d{2})(\d{2})[_\-. T]?(\d{2})(\d{2})(\d{2})""")
    private val dashed = Regex("""(?<!\d)((?:19|20)\d{2})[-_.](\d{2})[-_.](\d{2})[ _T\-]+(\d{2})[-_.:](\d{2})[-_.:](\d{2})(?!\d)""")
    private val dayOnly = Regex("""(?<!\d)((?:19|20)\d{2})[-_.]?(\d{2})[-_.]?(\d{2})(?!\d)""")

    /** The moment in [name], in [zone]; null when the name holds none. A name with only a day gives noon of that day. */
    fun parse(name: String, zone: ZoneId = ZoneId.systemDefault()): Long? {
        fun at(y: String, mo: String, d: String, h: String = "12", mi: String = "00", s: String = "00"): Long? = runCatching {
            LocalDateTime.of(y.toInt(), mo.toInt(), d.toInt(), h.toInt(), mi.toInt(), s.toInt()).atZone(zone).toInstant().toEpochMilli()
        }.getOrNull()
        dashed.find(name)?.let { m -> val g = m.groupValues; at(g[1], g[2], g[3], g[4], g[5], g[6])?.let { return it } }
        compact.find(name)?.let { m -> val g = m.groupValues; at(g[1], g[2], g[3], g[4], g[5], g[6])?.let { return it } }
        dayOnly.find(name)?.let { m -> at(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it } }
        return null
    }

    /** One date for [count] pictures kept in their order: the first at [base], each next a minute later, so that they do not all fall on the same instant. */
    fun spread(base: Long, count: Int): List<Long> = List(count) { base + it * 60_000L }
}

/**
 * The page that corrects the dates of the picked pictures in the gallery of the phone: from what their names say, or one date for all. Only the date the gallery keeps changes (the order
 * and the headings of every gallery app); the date written inside the file is left as it is. Android asks once to allow the change.
 */
@Composable
internal fun DatesPage(photos: List<Photo>, hub: PhotoHub, onClose: () -> Unit) {
    val context = LocalContext.current
    var mode by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf(MetaMath.formatWhen(photos.minOf { it.takenAt }.coerceAtLeast(1))) }
    var busy by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    val ordered = remember(photos) { photos.sortedBy { it.takenAt } }
    val changes: List<Pair<Photo, Long>> = remember(mode, text, ordered) {
        if (mode == 0) ordered.mapNotNull { p -> FileNameDates.parse(p.name)?.takeIf { it != p.takenAt }?.let { p to it } }
        else MetaMath.parseWhen(text)?.let { base -> ordered.zip(FileNameDates.spread(base, ordered.size)) }.orEmpty()
    }
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(24.dp).testTag("photos:dates"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MetroText(stringResource(R.string.hf_dates_title), size = 32.sp)
        ChoiceRow(listOf(R.string.hf_dates_from_name, R.string.hf_dates_one).map { stringResource(it) }, mode, { mode = it }, Modifier.testTag("photos:dates:mode"))
        if (mode == 1) MetroTextField(text, { text = it }, "2026-11-08 14:30", Modifier.fillMaxWidth().testTag("photos:dates:text"))
        MetroText(context.resources.getQuantityString(R.plurals.hf_dates_found, changes.size, changes.size, photos.size), size = 18.sp)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            changes.take(8).forEach { (p, ms) -> MetroText("${p.name.ifEmpty { "#${p.id}" }}  →  ${MetaMath.formatWhen(ms)}", size = 14.sp, color = Color.Gray, maxLines = 1) }
            if (mode == 0 && changes.isEmpty()) MetroText(stringResource(R.string.hf_dates_none), size = 14.sp, color = Color.Gray)
        }
        MetroText(stringResource(R.string.hf_dates_hint), size = 14.sp, color = Color.Gray)
        PhotoBar(
            listOf(
                BarItem(PhotoIcon.Remove, stringResource(R.string.hf_collage_cancel), tag = "photos:dates:cancel") { onClose() },
                BarItem(PhotoIcon.Check, stringResource(R.string.hf_dates_apply), on = changes.isNotEmpty() && !busy, tag = "photos:dates:apply") {
                    if (changes.isNotEmpty() && !busy) {
                        busy = true
                        hub.setTakenDates(changes) { n ->
                            MetroToast.show(context, context.resources.getQuantityString(R.plurals.hf_dates_done, n, n))
                            busy = false
                            if (n > 0) onClose()
                        }
                    }
                },
            ),
        )
    }
}
