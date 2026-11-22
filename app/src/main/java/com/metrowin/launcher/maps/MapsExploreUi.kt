package com.metrowin.launcher.maps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote

/**
 * What a tap on the map found: the name, the kind and whether it is open now, on a flat card over the map, with no pin left behind. A touch on the card
 * opens the place; the cross puts it away.
 */
@Composable
internal fun TapCard(place: Place, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val open = OpeningHours.openNow(place.hours)
    val line = listOfNotNull(
        kindLabel(place.kind)?.let { stringResource(it) },
        open?.let { stringResource(if (it) R.string.mp2_hours_open else R.string.mp2_hours_closed) },
    ).joinToString(" · ")
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp).onMap(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).metroPress(onClick = onOpen).padding(start = 12.dp, top = 8.dp, bottom = 8.dp).testTag("maps:tap"),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            KindTile(place, 40)
            Column(Modifier.weight(1f)) {
                MetroText(place.name, size = 20.sp, weight = FontWeight.SemiBold)
                if (line.isNotEmpty()) PageNote(line)
                if (place.hours.isNotBlank()) PageNote(place.hours)
            }
        }
        SquareButton(Mark.Close, stringResource(R.string.mp_close), "maps:tap:close", onClick = onClose)
    }
}

/** "Search this area": a flat box under the chips, shown when the map has been moved after a search. */
@Composable
internal fun AreaButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center) {
        Box(Modifier.heightIn(min = 48.dp).onMap().metroPress(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp).testTag("maps:area"), contentAlignment = Alignment.Center) {
            MetroText(stringResource(R.string.mp9_search_area), size = 16.sp, maxLines = 2)
        }
    }
}

@Composable
internal fun chipLabel(id: String): String = when (id) {
    "home" -> stringResource(R.string.mp_home)
    "work" -> stringResource(R.string.mp_work)
    else -> QuickChips.nearby(id)?.let { stringResource(it.label) } ?: id
}

/** The chips over the map as a list: up, down, away (Home and Work have no way out); under it the kinds that can be added. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipsDialog(chips: List<String>, onChange: (List<String>) -> Unit, onClose: () -> Unit) {
    Panel(onClose, stringResource(R.string.mp9_chips_title)) {
        PageNote(stringResource(R.string.mp9_chips_hint))
        chips.forEachIndexed { i, id ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                MetroText(chipLabel(id), size = 18.sp, maxLines = 2, modifier = Modifier.weight(1f))
                SquareButton(Mark.Up, stringResource(R.string.mp9_move_up), "maps:chips:up:$i") { onChange(QuickChips.move(chips, i, -1)) }
                SquareButton(Mark.Down, stringResource(R.string.mp9_move_down), "maps:chips:down:$i") { onChange(QuickChips.move(chips, i, 1)) }
                if (QuickChips.fixed(id)) Spacer(Modifier.size(48.dp)) else SquareButton(Mark.Close, stringResource(R.string.mp2_remove), "maps:chips:remove:$i") { onChange(QuickChips.remove(chips, id)) }
            }
        }
        val missing = QuickChips.missing(chips)
        if (missing.isNotEmpty()) {
            PageNote(stringResource(R.string.mp9_chips_add))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                missing.forEach { n -> PageChip(stringResource(n.label), false, "maps:chips:add:${n.kind}") { onChange(QuickChips.add(chips, n.kind)) } }
            }
        }
        Wide(stringResource(R.string.mp9_chips_reset), tag = "maps:chips:reset") { onChange(QuickChips.DEFAULT) }
    }
}
