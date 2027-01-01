package com.metrowin.launcher.ui.components

import androidx.compose.ui.graphics.graphicsLayer
import java.util.Locale
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.metrowin.launcher.ui.gesture.PANORAMA_SPEED
import com.metrowin.launcher.ui.gesture.panoramaOffset
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import com.metrowin.launcher.ui.theme.LocalStyle

/** How fast the backdrop of a panorama hub moves compared with the sections: slower than the title, which is slower than the sections. */
const val PANORAMA_BACKDROP_SPEED = 0.25f

/** Whether the headings of the sections are as large as in Windows Phone (49.5 dp, its panorama item header); see `LauncherSettings.hubHeadings`. */
val LocalHubHeadings = staticCompositionLocalOf { false }

/**
 * The share of its height that the big title of a panorama keeps at [position] (the page plus the part of the way to the next): all of it on the first section, down to nothing
 * from the second one on, the change between 0.6 and 1.0 so that it is gone when the title has left the screen.
 */
fun titleRoom(position: Float): Float = (1f - (position - 0.6f) / 0.4f).coerceIn(0f, 1f)

/** The big titles that the hubs have only when asked for ("panorama titles"); without them they are headed as every other app. */
val LocalHubPanorama = staticCompositionLocalOf { false }

/** How much of the next section peeks in at the right edge, so it is clear the hub goes on. */
private val PEEK = 24.dp

/**
 * The panorama of a Windows Phone hub (Photos, News): a huge title cut by the left and right edge that moves at half the speed of the
 * sections, a backdrop that moves slower still, and sections side by side with their own accent header and a sliver of the next one in
 * view. That is with [LocalHubPanorama] in the Classic look. Otherwise it is headed as every other app: its name small over the pivot.
 * Without the Classic look it is the plain title, pivot and pager the hubs always had. [content] draws one section.
 */
@Composable
fun ColumnScope.HubPager(
    title: String,
    titles: List<String>,
    pager: PagerState,
    modifier: Modifier = Modifier,
    userScrollEnabled: Boolean = true,
    /** The tags of the title and of the pager, for the tests. */
    titleTag: String = "hub:title",
    pagerTag: String = "hub:pager",
    content: @Composable (page: Int) -> Unit,
) {
    val style = LocalStyle.current
    val accent = LocalAccent.current
    val side = 24.dp
    if (!style.isClassic) {
        MetroText(title.lowercase(), size = 62.sp, modifier = Modifier.padding(start = side, top = Spacing.Small).testTag(titleTag))
        PivotHeader(titles, pager, Modifier.padding(start = side, top = 2.dp, bottom = Spacing.Medium), size = 27.sp, color = accent)
        PivotPager(pager, modifier.weight(1f).fillMaxWidth().clipToBounds().testTag(pagerTag), beyondViewportPageCount = 0, userScrollEnabled = userScrollEnabled) { PivotStep(pager, it) { content(it) } }
        return
    }
    if (!LocalHubPanorama.current) {
        MetroText(
            title.uppercase(Locale.getDefault()), size = MetroType.AppTitleClassic, weight = FontWeight.SemiBold, maxLines = 1, letterSpacing = 1.sp,
            modifier = Modifier.padding(start = side, top = 12.dp, bottom = 2.dp).testTag(titleTag),
        )
        // The name is just above: the pivot does not write it again.
        CompositionLocalProvider(LocalAppTitle provides null) { PivotHeader(titles, pager, Modifier.padding(start = side, bottom = 8.dp)) }
        PivotPager(pager, modifier.weight(1f).fillMaxWidth().clipToBounds().testTag(pagerTag), beyondViewportPageCount = 0, userScrollEnabled = userScrollEnabled) { PivotStep(pager, it) { content(it) } }
        return
    }
    val speed = if (LocalReduceMotion.current) 1f else PANORAMA_SPEED
    val backdrop = if (LocalReduceMotion.current) 1f else PANORAMA_BACKDROP_SPEED
    val foreground = LocalMetroColors.current.foreground
    Box(
        modifier.weight(1f).fillMaxWidth().clipToBounds()
            // The backdrop: wide soft bands of the accent, one per section, sliding at a quarter of the speed of the sections.
            .drawBehind {
                val position = pager.currentPage + pager.currentPageOffsetFraction
                val band = size.width
                val shift = -position * band * backdrop
                for (k in 0..titles.size) {
                    val left = shift + k * band
                    drawRect(
                        Brush.horizontalGradient(listOf(accent.copy(alpha = if (k % 2 == 0) 0.22f else 0.06f), Color.Transparent), startX = left, endX = left + band),
                        topLeft = Offset(left, 0f), size = androidx.compose.ui.geometry.Size(band, size.height),
                    )
                }
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            // The title is as wide as its letters need and is cut by the edge of the screen; it is moved in the draw phase only.
            MetroText(
                title.lowercase(), size = 96.sp, weight = FontWeight.Light, maxLines = 1, minScale = 1f, color = foreground,
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(Constraints())
                        // Once the title has gone off the screen (from the second section on) the room it took is given back to the sections: it faded and shrank between the
                        // first and the second one, so the lists of a hub with many rows (the F-Droid store) start under the pivot and not a hand's width lower.
                        val position = pager.currentPage + pager.currentPageOffsetFraction
                        val room = titleRoom(position)
                        layout(constraints.maxWidth, (placeable.height * room).roundToInt()) {
                            placeable.placeWithLayer(0, 0) {
                                translationX = panoramaOffset(0, position, constraints.maxWidth.toFloat(), speed)
                                alpha = room
                            }
                        }
                    }
                    .padding(start = 16.dp).testTag(titleTag),
            )
            PivotPager(
                pager, Modifier.weight(1f).fillMaxWidth().testTag(pagerTag), contentPadding = PaddingValues(end = PEEK),
                beyondViewportPageCount = 0, userScrollEnabled = userScrollEnabled,
            ) { page ->
                Column(Modifier.fillMaxSize()) {
                    MetroText(titles.getOrElse(page) { "" }, size = if (LocalHubHeadings.current) 49.5.sp else 27.sp, color = accent, maxLines = 1, letterSpacing = (-0.035).em, modifier = Modifier.padding(start = side, bottom = Spacing.Medium))
                    Box(Modifier.weight(1f).fillMaxWidth()) { PivotStep(pager, page) { content(page) } }
                }
            }
        }
    }
}

/** The content of a pivot comes in a step behind its page (150 of the 480 units of a Windows Phone), and settles with it. */
@Composable
private fun PivotStep(pager: PagerState, page: Int, content: @Composable () -> Unit) {
    val reduced = LocalReduceMotion.current
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            if (!reduced) translationX = (page - pager.currentPage - pager.currentPageOffsetFraction) * size.width * PIVOT_STEP
        },
    ) { content() }
}

private const val PIVOT_STEP = 150f / 480f
