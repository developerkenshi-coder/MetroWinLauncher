package com.metrowin.launcher.ui.start

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.ui.components.AppArt
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.topBarsPadding
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.onTile

/** The apps of the open folder beside the tiles, so that Start is not covered nor moved (large screens). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FolderPanel(cell: FolderCell, onOpen: (AppItem) -> Unit, onEdit: (AppItem) -> Unit, onClose: () -> Unit) {
    val close = stringResource(R.string.tablet_folder_close)
    Column(Modifier.width(300.dp).fillMaxHeight().background(LocalMetroColors.current.surface).topBarsPadding().padding(12.dp).testTag("folder:panel")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MetroText(cell.folder.name, size = 28.sp, maxLines = 1, modifier = Modifier.weight(1f))
            Box(Modifier.size(48.dp).clickable(onClick = onClose).semantics { contentDescription = close }.testTag("folder:close"), contentAlignment = Alignment.Center) {
                MetroText("✕", size = 22.sp)
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
            items(cell.items, key = { it.id }) { item ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).combinedClickable(onClick = { onOpen(item) }, onLongClick = { onEdit(item) }).testTag("folder:app:${item.id}"),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.size(56.dp).background(LocalAccent.current), contentAlignment = Alignment.Center) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalMetroColors provides LocalMetroColors.current.onTile()) { AppArt(item, 36.dp) }
                    }
                    MetroText(item.label, size = 18.sp, maxLines = 2)
                }
            }
        }
    }
}
