package com.metrowin.launcher.photos.video

import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.metrowin.launcher.ui.components.MetroButton
import com.metrowin.launcher.ui.components.MetroSlider
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/** The state of the crop panel: the shape, how close, and where; the crop of the piece is made from these (see [CropMath]). */
internal data class CropUi(val shape: CropShape = CropShape.Original, val zoom: Float = 1f, val panX: Float = 0f, val panY: Float = 0f)

/** What a panel needs from the editor. */
internal class PanelEnv(
    val project: VideoProject,
    val info: VideoSourceInfo,
    val selection: Selection,
    val select: (Selection) -> Unit,
    val piece: Int,
    val playheadUs: Long,
    val commit: (VideoProject) -> Unit,
    val tweak: (VideoProject) -> Unit,
    val crop: CropUi,
    val setCrop: (CropUi) -> Unit,
    val splitProgress: Float?,
    val splitReady: Boolean,
    val startSplit: () -> Unit,
    val cancelSplit: () -> Unit,
    val close: () -> Unit,
)

/** Speed from the position of a slider (0 to 1): a quarter to four times, evenly by ratio so that 1 is a third of the way. */
internal fun speedAt(value: Float): Float = (VideoProject.MIN_SPEED * (VideoProject.MAX_SPEED / VideoProject.MIN_SPEED).pow(value.coerceIn(0f, 1f))).let { v -> if (kotlin.math.abs(v - 1f) < 0.04f) 1f else v }

internal fun speedValue(speed: Float): Float = (ln(speed / VideoProject.MIN_SPEED) / ln(VideoProject.MAX_SPEED / VideoProject.MIN_SPEED)).coerceIn(0f, 1f)

internal fun percent(volume: Float) = "${(volume * 100).roundToInt()}%"

/** The words that name a speed: 0.5×, 1×, 2×. */
internal fun speedLabel(speed: Float): String = "%.2f".format(java.util.Locale.US, speed).trimEnd('0').trimEnd('.') + "×"

private val SPEED_PRESETS = floatArrayOf(0.5f, 1f, 2f)

@Composable
internal fun ToolPanel(tool: Tool, env: PanelEnv) {
    val piece = env.project.pieces.getOrNull(env.piece)
    Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (tool) {
            Tool.None -> {}
            Tool.Volume -> if (piece != null) VolumePanel(env, piece)
            Tool.Speed -> if (piece != null) SpeedPanel(env, piece)
            Tool.Crop -> if (piece != null) CropPanel(env, piece)
            Tool.Adjust -> if (piece != null) AdjustPanel(env, piece)
            Tool.Sound -> SoundPanel(env)
            Tool.Text -> TextPanel(env)
        }
    }
}

@Composable
private fun Label(text: String) = MetroText(text, size = 14.sp, color = Color.Gray)

@Composable
private fun VolumePanel(env: PanelEnv, p: Piece) {
    val i = env.piece
    val project = env.project
    if (!env.info.hasAudio) return MetroText(stringResource(R.string.ve_no_sound), size = 16.sp, color = Color.Gray)
    if (project.split) {
        Label(stringResource(R.string.ve_vol_voice, percent(p.voice)))
        MetroSlider(p.voice / 2f, { env.tweak(project.update(i) { q -> q.copy(voice = it * 2f) }) }, stringResource(R.string.ve_vol_voice, percent(p.voice)), Modifier.testTag("video:vol:voice"))
        Label(stringResource(R.string.ve_vol_ambient, percent(p.ambient)))
        MetroSlider(p.ambient / 2f, { env.tweak(project.update(i) { q -> q.copy(ambient = it * 2f) }) }, stringResource(R.string.ve_vol_ambient, percent(p.ambient)), Modifier.testTag("video:vol:ambient"))
        MetroButton(stringResource(R.string.ve_unsplit), Modifier.fillMaxWidth().testTag("video:unsplit")) { env.commit(project.copy(split = false)) }
    } else {
        Label(stringResource(R.string.ve_vol_video, percent(p.volume)))
        MetroSlider(p.volume / 2f, { env.tweak(project.update(i) { q -> q.copy(volume = it * 2f) }) }, stringResource(R.string.ve_vol_video, percent(p.volume)), Modifier.testTag("video:vol:video"))
        val running = env.splitProgress
        if (running != null) {
            Label(stringResource(R.string.ve_split_running, (running * 100).roundToInt()))
            MetroButton(stringResource(R.string.ph_cancel), Modifier.fillMaxWidth()) { env.cancelSplit() }
        } else {
            MetroButton(stringResource(if (env.splitReady) R.string.ve_split_again else R.string.ve_split_sound), Modifier.fillMaxWidth().testTag("video:split-sound")) { env.startSplit() }
            Label(stringResource(R.string.ve_split_note))
        }
    }
    Label(stringResource(R.string.ve_applies_piece))
}

@Composable
private fun SpeedPanel(env: PanelEnv, p: Piece) {
    val i = env.piece
    Label(stringResource(R.string.ve_speed_label, speedLabel(p.speed)))
    ChoiceRow(SPEED_PRESETS.map(::speedLabel), SPEED_PRESETS.indexOfFirst { it == p.speed }, { env.commit(env.project.update(i) { q -> q.copy(speed = SPEED_PRESETS[it]) }) }, Modifier.testTag("video:speed:presets"))
    MetroSlider(speedValue(p.speed), { env.tweak(env.project.update(i) { q -> q.copy(speed = speedAt(it)) }) }, stringResource(R.string.ve_speed_label, speedLabel(p.speed)), Modifier.testTag("video:speed:slider"))
    Label(stringResource(R.string.ve_applies_piece))
}

@Composable
private fun CropPanel(env: PanelEnv, p: Piece) {
    val ui = env.crop
    ChoiceRow(listOf(stringResource(R.string.ve_crop_original), "1:1", "4:3", "16:9", "9:16"), ui.shape.ordinal, { env.setCrop(CropUi(CropShape.entries[it], 1f, 0f, 0f)) }, Modifier.testTag("video:crop:shape"))
    Label(stringResource(R.string.ve_crop_zoom))
    MetroSlider((ui.zoom - 1f) / 3f, { env.setCrop(ui.copy(zoom = 1f + it * 3f)) }, stringResource(R.string.ve_crop_zoom), Modifier.testTag("video:crop:zoom"))
    Label(stringResource(R.string.ve_crop_hint))
    if (!p.crop.full) MetroButton(stringResource(R.string.ve_crop_reset), Modifier.fillMaxWidth().testTag("video:crop:reset")) { env.setCrop(CropUi()) }
    Label(stringResource(R.string.ve_applies_piece))
}

private class Slide(val name: Int, val get: (Adjust) -> Float, val set: (Adjust, Float) -> Adjust, val tag: String)

private val SLIDES = listOf(
    Slide(R.string.ve_adj_brightness, { it.brightness }, { a, v -> a.copy(brightness = v) }, "brightness"),
    Slide(R.string.ve_adj_contrast, { it.contrast }, { a, v -> a.copy(contrast = v) }, "contrast"),
    Slide(R.string.ve_adj_saturation, { it.saturation }, { a, v -> a.copy(saturation = v) }, "saturation"),
    Slide(R.string.ve_adj_brilliance, { it.brilliance }, { a, v -> a.copy(brilliance = v) }, "brilliance"),
    Slide(R.string.ve_adj_shadows, { it.shadows }, { a, v -> a.copy(shadows = v) }, "shadows"),
    Slide(R.string.ve_adj_whites, { it.whites }, { a, v -> a.copy(whites = v) }, "whites"),
    Slide(R.string.ve_adj_blacks, { it.blacks }, { a, v -> a.copy(blacks = v) }, "blacks"),
    Slide(R.string.ve_adj_temperature, { it.temperature }, { a, v -> a.copy(temperature = v) }, "temperature"),
)

@Composable
private fun AdjustPanel(env: PanelEnv, p: Piece) {
    val i = env.piece
    SLIDES.forEach { s ->
        val v = s.get(p.adjust)
        Label("${stringResource(s.name)}  ${(v * 100).roundToInt()}")
        MetroSlider(v / 2f + 0.5f, { value -> env.tweak(env.project.update(i) { q -> q.copy(adjust = s.set(q.adjust, ((value - 0.5f) * 2f).let { x -> if (kotlin.math.abs(x) < 0.03f) 0f else x })) }) }, stringResource(s.name), Modifier.testTag("video:adj:${s.tag}"))
    }
    if (!p.adjust.neutral) MetroButton(stringResource(R.string.ve_adj_reset), Modifier.fillMaxWidth().testTag("video:adj:reset")) { env.commit(env.project.update(i) { it.copy(adjust = Adjust()) }) }
    Label(stringResource(R.string.ve_applies_piece))
}

@Composable
private fun SoundPanel(env: PanelEnv) {
    val context = LocalContext.current
    val project = env.project
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val length = lengthOf(context, uri)
        if (length == null) MetroToast.show(context, R.string.ve_sound_failed)
        else { env.select(Selection.Sound(project.nextId)); env.commit(project.addAudio(uri.toString(), nameOf(context, uri), length, env.playheadUs)) }
    }
    MetroButton(stringResource(R.string.ve_sound_add), Modifier.fillMaxWidth().testTag("video:sound:add")) { picker.launch(arrayOf("audio/*")) }
    val sel = (env.selection as? Selection.Sound)?.let { s -> project.audios.firstOrNull { it.id == s.id } }
    if (sel == null) Label(stringResource(R.string.ve_sound_hint)) else {
        MetroText(sel.name, size = 16.sp, maxLines = 1)
        Label(stringResource(R.string.ve_vol_video, percent(sel.volume)))
        MetroSlider(sel.volume / 2f, { env.tweak(project.updateAudio(sel.id) { a -> a.copy(volume = it * 2f) }) }, stringResource(R.string.ve_vol_video, percent(sel.volume)), Modifier.testTag("video:sound:volume"))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(R.string.ve_here), Modifier.testTag("video:sound:here")) { env.commit(project.updateAudio(sel.id) { a -> a.copy(startUs = env.playheadUs) }) }
            MetroButton(stringResource(R.string.ve_remove), Modifier.testTag("video:sound:remove")) { env.commit(project.removeAudio(sel.id)) }
        }
    }
}

@Composable
private fun TextPanel(env: PanelEnv) {
    val project = env.project
    val sel = (env.selection as? Selection.Text)?.let { s -> project.texts.firstOrNull { it.id == s.id } }
    var draft by remember { mutableStateOf("") }
    if (sel == null) {
        MetroTextField(draft, { draft = it }, stringResource(R.string.ve_text_field), Modifier.fillMaxWidth().testTag("video:text:field"))
        MetroButton(stringResource(R.string.ve_text_add), Modifier.fillMaxWidth().testTag("video:text:add")) { if (draft.isNotBlank()) { env.select(Selection.Text(project.nextId)); env.commit(project.addText(draft.trim(), env.playheadUs)); draft = "" } }
        Label(stringResource(R.string.ve_text_hint))
    } else {
        MetroTextField(sel.text, { t -> if (t.isNotEmpty()) env.tweak(project.updateText(sel.id) { it.copy(text = t) }) }, stringResource(R.string.ve_text_field), Modifier.fillMaxWidth().testTag("video:text:edit"))
        Label(stringResource(R.string.ve_text_length, "%.1f".format(java.util.Locale.US, sel.durationUs / 1_000_000f)))
        MetroSlider(((sel.durationUs / 1_000_000f - 0.5f) / 19.5f).coerceIn(0f, 1f), { env.tweak(project.updateText(sel.id) { t -> t.copy(durationUs = ((0.5f + it * 19.5f) * 1_000_000).toLong()) }) }, stringResource(R.string.ve_text_length, ""), Modifier.testTag("video:text:length"))
        Label(stringResource(R.string.ve_text_size))
        MetroSlider(((sel.size - 0.03f) / 0.17f).coerceIn(0f, 1f), { env.tweak(project.updateText(sel.id) { t -> t.copy(size = 0.03f + it * 0.17f) }) }, stringResource(R.string.ve_text_size), Modifier.testTag("video:text:size"))
        val palette = TEXT_COLORS
        ChoiceRow(listOf(R.string.hf_pen_white, R.string.hf_pen_yellow, R.string.hf_pen_red, R.string.hf_pen_black).map { stringResource(it) }, palette.indexOf(sel.color), { env.commit(project.updateText(sel.id) { t -> t.copy(color = palette[it]) }) }, Modifier.testTag("video:text:color"))
        Label(stringResource(R.string.ve_text_hint2))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetroButton(stringResource(R.string.ve_here), Modifier.testTag("video:text:here")) { env.commit(project.updateText(sel.id) { it.copy(startUs = env.playheadUs) }) }
            MetroButton(stringResource(R.string.ve_remove), Modifier.testTag("video:text:remove")) { env.commit(project.removeText(sel.id)) }
        }
    }
}

internal val TEXT_COLORS = intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFC107.toInt(), 0xFFE51400.toInt(), 0xFF000000.toInt())

/** The length in microseconds of the sound at [uri]; null when it is not sound or cannot be read. */
internal fun lengthOf(context: android.content.Context, uri: Uri): Long? = runCatching {
    val r = MediaMetadataRetriever()
    try { r.setDataSource(context, uri); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong()?.times(1000)?.takeIf { it > 0 } } finally { r.release() }
}.getOrNull()

internal fun nameOf(context: android.content.Context, uri: Uri): String =
    runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: (uri.lastPathSegment ?: "sound").substringAfterLast('/')
