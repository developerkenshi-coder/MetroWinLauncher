package com.metrowin.launcher.maps

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.components.ButtonRole
import com.metrowin.launcher.ui.components.DialogFrame
import com.metrowin.launcher.ui.components.LocalAppTitle
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay
import java.util.Locale

/** A flat picture for each card of the guide (MG90): the box of the search with its results, the long press, the route between two places. Drawn here, no file. */
@Composable
private fun GuideArt(step: Int) {
    val accent = LocalAccent.current
    val line = LocalMetroColors.current.subtle
    Canvas(Modifier.fillMaxWidth().height(120.dp).testTag("maps:guide:art")) {
        val d = density
        when (step) {
            0 -> {
                drawRect(line, Offset(0f, 8 * d), Size(size.width, 44 * d), style = Stroke(2 * d))
                drawCircle(line, 9 * d, Offset(28 * d, 30 * d), style = Stroke(2 * d))
                drawLine(line, Offset(35 * d, 37 * d), Offset(43 * d, 45 * d), 2 * d, StrokeCap.Square)
                listOf(MapsStyle.Cobalt, MapsStyle.Orange, MapsStyle.Emerald, MapsStyle.Magenta).forEachIndexed { i, c -> drawRect(Color(c), Offset((16 + i * 40) * d, 72 * d), Size(28 * d, 28 * d)) }
            }
            1 -> {
                val c = Offset(size.width / 2, size.height / 2)
                for (k in 3 downTo 1) drawRect(accent.copy(alpha = 0.9f - k * 0.22f), Offset(c.x - k * 18 * d, c.y - k * 18 * d), Size(k * 36 * d, k * 36 * d), style = Stroke(2 * d))
                drawRect(accent, Offset(c.x - 13 * d, c.y - 13 * d), Size(26 * d, 26 * d))
            }
            else -> route(accent, d)
        }
    }
}

private fun DrawScope.route(accent: Color, d: Float) {
    val path = Path().apply { moveTo(30 * d, size.height - 24 * d); lineTo(size.width * 0.4f, size.height - 24 * d); lineTo(size.width * 0.6f, 36 * d); lineTo(size.width - 36 * d, 36 * d) }
    drawPath(path, Color.White, style = Stroke(10 * d, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    drawPath(path, accent, style = Stroke(6 * d, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    drawRect(Color.White, Offset(18 * d, size.height - 36 * d), Size(24 * d, 24 * d))
    drawRect(accent, Offset(22 * d, size.height - 32 * d), Size(16 * d, 16 * d))
    val x = size.width - 48 * d
    drawRect(Color.Black, Offset(x, 24 * d), Size(24 * d, 24 * d))
    for (r in 0 until 3) for (c in 0 until 3) if ((r + c) % 2 == 0) drawRect(Color.White, Offset(x + 3 * d + c * 6 * d, 27 * d + r * 6 * d), Size(6 * d, 6 * d))
}

/** The three cards of the first start (MG90): a picture, the words, and one square for each card, the one in view in the accent. */
@Composable
internal fun GuideDialog(onClose: () -> Unit) {
    val texts = listOf(R.string.mp2_guide_1, R.string.mp2_guide_2, R.string.mp2_guide_3)
    // The cards are a pager: a swipe turns one, "Next" does the same.
    val pager = rememberPagerState { texts.size }
    val scope = rememberCoroutineScope()
    val reduced = LocalReduceMotion.current
    val step = pager.currentPage
    val accent = LocalAccent.current
    DialogFrame(onCancel = onClose, title = stringResource(R.string.mp2_guide)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HorizontalPager(pager, Modifier.fillMaxWidth().testTag("maps:guide:pager"), beyondViewportPageCount = 0, verticalAlignment = Alignment.Top) { page ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GuideArt(page)
                    MetroText(stringResource(texts[page]), size = 20.sp, maxLines = Int.MAX_VALUE, modifier = Modifier.testTag("maps:guide:text"))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                texts.indices.forEach { Box(Modifier.size(10.dp).background(if (it == step) accent else LocalMetroColors.current.subtle.copy(alpha = 0.4f))) }
                PageNote("${step + 1} / ${texts.size}", Modifier.padding(start = 6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetroButton(stringResource(if (step < texts.lastIndex) R.string.mp2_next else R.string.mp2_done), Modifier.weight(1f).testTag("maps:guide:next"), ButtonRole.Primary) {
                    if (step < texts.lastIndex) scope.launch { if (reduced) pager.scrollToPage(step + 1) else pager.animateScrollToPage(step + 1) } else onClose()
                }
                if (step < texts.lastIndex) MetroButton(stringResource(R.string.mp2_skip), Modifier.weight(1f).testTag("maps:guide:skip")) { onClose() }
            }
        }
    }
}

/** A marker drawn by the code that draws it on the map ([pin], [startRing], [finishFlag]): the legend shows the real thing. */
@Composable
private fun LegendArt(art: android.graphics.drawable.Drawable) {
    val bitmap = remember(art) { art.bitmap().asImageBitmap() }
    val density = LocalDensity.current
    Image(bitmap, null, Modifier.size(with(density) { bitmap.width.toDp() }, with(density) { bitmap.height.toDp() }))
}

/** What the colors and the signs on the map mean, and the gestures (also under Options): the whole guide on one screen, with the signs the map draws (MG91). */
@Composable
internal fun LegendDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val accent = LocalAccent.current
    val accentInt = accent.toArgb()
    @Composable
    fun row(text: Int, swatch: @Composable () -> Unit) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(44.dp).heightIn(min = 40.dp), contentAlignment = Alignment.Center) { swatch() }
            MetroText(stringResource(text), size = 16.sp, maxLines = Int.MAX_VALUE, modifier = Modifier.weight(1f))
        }
    }
    DialogFrame(onCancel = onClose, title = stringResource(R.string.mp2_legend)) {
        Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageNote(stringResource(R.string.mp2_gestures))
            listOf(R.string.mp2_gest_1, R.string.mp2_gest_2, R.string.mp2_gest_3, R.string.mp2_gest_4, R.string.mp2_gest_5).forEach { MetroText(stringResource(it), size = 16.sp, maxLines = Int.MAX_VALUE) }
            PageNote(stringResource(R.string.mp2_legend))
            row(R.string.mp2_leg_me) { LegendArt(dot(context, accentInt, 20)) }
            row(R.string.mp2_leg_pin) { LegendArt(pin(context, "", MapsStyle.Red).drawable) }
            row(R.string.mp2_leg_fav) { LegendArt(pin(context, "A", accentInt).drawable) }
            row(R.string.mp2_leg_result) { LegendArt(pin(context, "", MapsStyle.kindColor(null), "pharmacy").drawable) }
            row(R.string.mp2_leg_route) { Canvas(Modifier.width(38.dp).height(12.dp)) { drawRect(Color.White, Offset(0f, 1 * density), Size(size.width, 10 * density)); drawRect(accent, Offset(0f, 3 * density), Size(size.width, 6 * density)) } }
            row(R.string.mp2_leg_alt) { Canvas(Modifier.width(38.dp).height(8.dp)) { drawLine(Color(MapsStyle.Steel), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 5 * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10 * density, 7 * density))) } }
            row(R.string.mp2_leg_ends) { Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { LegendArt(startRing(context, accentInt)); LegendArt(finishFlag(context, accentInt).drawable) } }
            row(R.string.mp2_leg_home) { Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { LegendArt(pin(context, "", accentInt, "home", size = PinSize.Small).drawable); LegendArt(pin(context, "", accentInt, "work", size = PinSize.Small).drawable) } }
            row(R.string.mp2_leg_parked) { LegendArt(pin(context, "", MapsStyle.kindColor("parking"), "parking").drawable) }
        }
        MetroButton(stringResource(R.string.mp_close), Modifier.fillMaxWidth()) { onClose() }
    }
}

/**
 * The first start (MG100): the squares of a small map come in from the edges one after the other and settle in a block with the sign of the map in the middle and the name under it; a touch skips
 * it. Shown once; with "reduce animations" it is not shown at all.
 */
@Composable
internal fun FirstRunIntro(onDone: () -> Unit) {
    val reduced = LocalReduceMotion.current
    val accent = LocalAccent.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (reduced) { onDone(); return@LaunchedEffect }
        progress.animateTo(1f, MapsMotion.spec(false, 900))
        delay(500)
        onDone()
    }
    if (reduced) return
    val colors = listOf(MapsStyle.Cobalt, MapsStyle.Emerald, MapsStyle.Orange, MapsStyle.Teal, MapsStyle.Magenta, MapsStyle.Amber, MapsStyle.Indigo, MapsStyle.Lime)
    Column(
        Modifier.fillMaxSize().background(LocalMetroColors.current.background).pointerInput(Unit) { detectTapGestures { onDone() } }.testTag("maps:intro"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        val side = 56.dp
        val gap = 4.dp
        val px = with(LocalDensity.current) { 300.dp.toPx() }
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            repeat(3) { r ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(3) { c ->
                        val k = r * 3 + c
                        // Each square starts away to the side its place is on (up and down for the middle column) and is a little later than the one before.
                        val t = ((progress.value * 1.5f - k * 0.08f).coerceIn(0f, 1f))
                        val from = when { c == 0 -> -px; c == 2 -> px; else -> 0f }
                        val fromY = if (c == 1) (if (r == 0) -px else if (r == 2) px else 0f) else 0f
                        val ease = 1f - (1f - t) * (1f - t)
                        Box(
                            Modifier.size(side).graphicsLayer { translationX = from * (1f - ease); translationY = fromY * (1f - ease); alpha = ease }.background(if (k == 4) accent else Color(colors[k.coerceAtMost(colors.lastIndex)])),
                            contentAlignment = Alignment.Center,
                        ) { if (k == 4) Glyph("locate", 40.dp, Color(MapsStyle.ink(accent.toArgb()))) }
                    }
                }
            }
        }
        MetroText((LocalAppTitle.current ?: "").uppercase(Locale.getDefault()), size = 28.sp, maxLines = 1, modifier = Modifier.padding(top = 20.dp).graphicsLayer { alpha = progress.value })
    }
}
