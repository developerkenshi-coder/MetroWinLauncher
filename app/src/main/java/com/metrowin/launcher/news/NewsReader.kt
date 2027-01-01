package com.metrowin.launcher.news

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.data.NewsItem
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.pages.PageNote
import com.metrowin.launcher.ui.start.ageText
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The reading page of one article: its title, then only its text and (when the pictures of the app are on) its main pictures, at the size the
 * user chose. [load] is blocking, it runs off the main thread, once per open and once more per retry. Nothing here runs scripts or draws a web view.
 * The text can be selected and copied, read aloud (with the speech engine of the phone), and [onStep] goes to the next or the previous headline
 * of the list it was opened from ([hasPrevious], [hasNext] say whether there is one).
 */
@Composable
internal fun NewsReader(
    item: NewsItem,
    images: NewsPictures,
    opts: NewsOpts,
    now: Long,
    load: (NewsItem) -> ReadResult,
    onSize: (Int) -> Unit,
    onBrowser: () -> Unit,
    onShare: () -> Unit,
    onStep: (Int) -> Unit = {},
    hasPrevious: Boolean = false,
    hasNext: Boolean = false,
) {
    var attempt by remember { mutableIntStateOf(0) }
    val state by produceState<ReadResult?>(null, item.link, attempt) {
        value = null
        value = withContext(Dispatchers.IO) { load(item) }
    }
    val context = LocalContext.current
    val colors = LocalMetroColors.current
    val scale = opts.readPercent / 100f
    val leading = opts.readLeading / 100f
    val look = NewsLook.colors(NewsLook.effective(opts.readPaper, opts.readEvening, java.time.LocalTime.now().hour))
    val ink = look?.let { Color(it.second) } ?: colors.foreground
    val faint = look?.let { Color(it.third) } ?: colors.subtle
    val face = if (opts.readSerif) FontFamily.Serif else null
    var speaking by remember(item.link) { mutableStateOf(false) }
    var voice by remember(item.link) { mutableStateOf<NewsVoice?>(null) }
    DisposableEffect(item.link) { onDispose { voice?.shutdown() } }
    val missing = stringResource(R.string.nws_voice_missing)
    val lines = (state as? ReadResult.Ok)?.let { NewsSpeech.lines(item.title, it.blocks) }.orEmpty()
    val minutes = (state as? ReadResult.Ok)?.let { ReadTime.minutes(ReadTime.words(it.blocks)) } ?: 0
    Column(Modifier.fillMaxSize().testTag("nws:reader")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            MetroButton("A−", Modifier.testTag("nws:read:smaller")) { onSize(opts.readStep(-1)) }
            MetroText("${opts.readPercent}%", size = 17.sp, color = colors.subtle, modifier = Modifier.testTag("nws:read:size"))
            MetroButton("A+", Modifier.testTag("nws:read:larger")) { onSize(opts.readStep(1)) }
        }
        if (lines.isNotEmpty() || hasPrevious || hasNext) Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphButton("‹", stringResource(R.string.nws_prev), "nws:read:prev", enabled = hasPrevious) { onStep(-1) }
            if (lines.isNotEmpty()) {
                GlyphButton(if (speaking) "❚❚" else "▶", stringResource(if (speaking) R.string.nws_pause else R.string.nws_listen), "nws:read:listen") {
                    val v = voice ?: NewsVoice(context, { on, _ -> speaking = on }, { MetroToast.show(context, missing) }).also { voice = it }
                    if (speaking) v.pause() else v.play(lines)
                }
                GlyphButton("⏭", stringResource(R.string.nws_skip), "nws:read:skip", enabled = voice != null) { voice?.skip(1) }
            }
            GlyphButton("›", stringResource(R.string.nws_next), "nws:read:next", enabled = hasNext) { onStep(1) }
        }
        SelectionContainer(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                // A line of text no longer than is read with ease.
                Modifier.fillMaxSize().then(look?.let { Modifier.background(Color(it.first)) } ?: Modifier).wrapContentWidth().widthIn(max = READ_WIDTH.dp).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy((10 * scale).dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        MetroText(
                            item.title, size = (26 * scale).sp, weight = FontWeight.Normal, lineHeight = (32 * scale * leading).sp, color = ink, fontFamily = face,
                            modifier = Modifier.semantics { heading() }.testTag("nws:read:title"),
                        )
                        MetroText(
                            listOfNotNull(item.source.ifEmpty { null }, ageText(item.publishedAt, now), minutes.takeIf { it > 0 }?.let { stringResource(R.string.nws_read_min, it) }).joinToString("  ·  "),
                            size = 15.sp, weight = FontWeight.Normal, color = faint, modifier = Modifier.testTag("nws:read:meta"),
                        )
                    }
                }
                when (val r = state) {
                    null -> item { MetroProgressBar(Modifier.padding(vertical = 12.dp).testTag("nws:read:loading")) }
                    is ReadResult.Failed -> item {
                        Column(Modifier.testTag("nws:read:failed"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PageNote(failureText(r.why, r.code))
                            MetroButton(stringResource(R.string.nws_retry), Modifier.testTag("nws:read:retry")) { attempt++ }
                        }
                    }
                    ReadResult.Empty -> item { PageNote(stringResource(R.string.nws_read_empty), Modifier.testTag("nws:read:empty")) }
                    is ReadResult.Ok -> items(r.blocks.filter { it !is ReadBlock.Pic || opts.images }) { block ->
                        when (block) {
                            is ReadBlock.Head -> MetroText(
                                block.text, size = (20 * scale).sp, weight = FontWeight.SemiBold, lineHeight = (26 * scale * leading).sp, color = ink, fontFamily = face,
                                modifier = Modifier.padding(top = 6.dp).semantics { heading() }.testTag("nws:read:head"),
                            )
                            is ReadBlock.Para -> MetroText(
                                block.text, size = (17 * scale).sp, weight = FontWeight.Normal, lineHeight = (26 * scale * leading).sp, color = ink, fontFamily = face,
                                modifier = Modifier.testTag("nws:read:para"),
                            )
                            is ReadBlock.Pic -> RemoteImage(block.url, images, Modifier.fillMaxWidth().aspectRatio(1.6f).testTag("nws:read:pic"), maxWidth = 1080, dim = opts.dimImages)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetroButton(stringResource(R.string.nws_read_browser), Modifier.weight(1f).testTag("nws:read:browser")) { onBrowser() }
            MetroButton(stringResource(R.string.nws_share), Modifier.weight(1f).testTag("nws:read:share")) { onShare() }
        }
    }
}

private const val READ_WIDTH = 680
