package com.metrowin.launcher.photos.video

import android.net.Uri
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.media3.common.util.ExperimentalApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import com.metrowin.launcher.R
import com.metrowin.launcher.photos.Photo
import com.metrowin.launcher.photos.PhotoHub
import com.metrowin.launcher.photos.PhotoIcon
import com.metrowin.launcher.photos.PhotoIconView
import com.metrowin.launcher.photos.PhotoReader
import com.metrowin.launcher.photos.fitSize
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The tools that open a panel under the timeline. */
internal enum class Tool { None, Volume, Speed, Crop, Adjust, Sound, Text }

/**
 * The video editor: the picture on top, the timeline under it, the tools at the foot. Opened on one video of the hub; what is done is kept as a project in a file of the app (closing the
 * editor loses nothing) and the original is never touched: "export" writes a new video. See [VideoComposer] for how the project becomes the video that is played here and written there.
 */
@OptIn(UnstableApi::class, ExperimentalApi::class)
@Composable
internal fun VideoEditorPage(photo: Photo, hub: PhotoHub, onClose: () -> Unit) {
    val context = LocalContext.current
    val uri = remember(photo.key) { PhotoReader.uriOf(photo) }
    val info by produceState<VideoSourceInfo?>(null, photo.key) { value = withContext(Dispatchers.IO) { VideoSource.info(context, uri) } }
    val source = info
    if (source == null) {
        Box(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().testTag("video:editor:loading"), contentAlignment = Alignment.Center) { MetroText(stringResource(R.string.ve_loading), size = 20.sp) }
        BackHandler(onBack = onClose)
        return
    }
    Editor(photo, hub, uri, source, onClose)
}

@OptIn(UnstableApi::class, ExperimentalApi::class)
@Composable
private fun Editor(photo: Photo, hub: PhotoHub, uri: Uri, info: VideoSourceInfo, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalMetroColors.current
    var history by remember { mutableStateOf(History(VideoSource.load(context, photo.key, info.durationUs) ?: VideoProject(info.durationUs))) }
    val project = history.present
    var playheadUs by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }
    var pxPerSec by remember { mutableFloatStateOf(48f) }
    var selection by remember { mutableStateOf<Selection>(Selection.None) }
    var tool by remember { mutableStateOf(Tool.None) }
    var exporting by remember { mutableStateOf(false) }
    var box by remember { mutableStateOf(IntSize.Zero) }
    var cropUi by remember { mutableStateOf(CropUi()) }
    var splitProgress by remember { mutableStateOf<Float?>(null) }
    var splitCancel by remember { mutableStateOf(false) }
    // A drag of a slider is one step of the history: the first change makes it, the rest replace it until the finger rests.
    var tweaking by remember { mutableStateOf(false) }
    var tweakStamp by remember { mutableLongStateOf(0L) }

    fun commit(next: VideoProject) { history = history.push(next); tweaking = false }
    fun tweak(next: VideoProject) {
        history = if (tweaking) history.replace(next) else history.push(next)
        tweaking = true
        tweakStamp = System.nanoTime()
    }
    val latest by androidx.compose.runtime.rememberUpdatedState(history)
    LaunchedEffect(tweakStamp) { if (tweaking) { delay(700); tweaking = false } }
    // What is done is kept at once.
    LaunchedEffect(project) { withContext(Dispatchers.IO) { VideoSource.save(context, photo.key, project) } }
    // Keep the playhead and the selection inside what exists.
    LaunchedEffect(project.durationUs) { playheadUs = playheadUs.coerceIn(0L, project.durationUs) }
    LaunchedEffect(project) {
        selection = when (val s = selection) {
            is Selection.Piece -> if (s.index in project.pieces.indices) s else Selection.None
            is Selection.Text -> if (project.texts.any { it.id == s.id }) s else Selection.None
            is Selection.Sound -> if (project.audios.any { it.id == s.id }) s else Selection.None
            Selection.None -> s
        }
    }

    val splitFiles = remember(photo.key) { VideoSource.splitFiles(context, photo.key) }
    var splitTick by remember { mutableStateOf(0) }
    val peaks by produceState<SoundSplitJob.Result?>(null, project.split, splitTick) { value = if (project.split && splitFiles.ready) withContext(Dispatchers.IO) { SoundSplitJob.loadPeaks(splitFiles) } else null }
    val thumbs by produceState<List<androidx.compose.ui.graphics.ImageBitmap?>>(emptyList(), photo.key) {
        val count = VideoSource.thumbnailCount(info.durationUs / 1_000_000.0)
        value = withContext(Dispatchers.IO) { VideoSource.thumbnails(context, uri, info.durationUs, count, 96) }.map { it?.asImageBitmap() }
    }

    // The player: the same composition that is exported, played here.
    val player = remember { CompositionPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { runCatching { player.release() } } }
    val cropPiece = if (tool == Tool.Crop) (selection as? Selection.Piece)?.index ?: project.locate(playheadUs).first else -1
    val sound = if (project.split && splitFiles.ready) SplitSound(Uri.fromFile(splitFiles.voice), Uri.fromFile(splitFiles.ambient), (splitFiles.voice.length() - 44) / 2 * 1_000_000L / VoiceSplit.RATE) else null
    // The picture is made again when the space it fills changes size (the player fits its picture to the surface it was given).
    val key = remember(project, cropPiece, sound != null, box) { listOf(project.encode(), cropPiece, sound != null, box) }
    LaunchedEffect(key) {
        delay(200)
        val wasPlaying = playing
        runCatching {
            player.setComposition(VideoComposer.compose(context, uri, project, info, sound, null, ignoreCropOf = cropPiece), playheadUs / 1000)
            player.prepare()
            if (wasPlaying) player.play()
        }
    }
    LaunchedEffect(playing) {
        if (playing) {
            runCatching { player.play() }
            while (playing) {
                playheadUs = (player.currentPosition * 1000).coerceIn(0L, project.durationUs)
                if (playheadUs >= project.durationUs - 30_000) { playing = false; player.pause() }
                delay(40)
            }
        } else runCatching { player.pause() }
    }
    fun seek(us: Long) { playheadUs = us.coerceIn(0L, project.durationUs); runCatching { player.seekTo(playheadUs / 1000) } }
    fun currentPiece() = (selection as? Selection.Piece)?.index ?: project.locate(playheadUs).first
    fun setCrop(ui: CropUi) {
        cropUi = ui
        val i = currentPiece().coerceIn(0, latest.present.pieces.lastIndex)
        tweak(latest.present.update(i) { it.copy(crop = CropMath.rect(info.width, info.height, ui.shape, ui.zoom, ui.panX, ui.panY)) })
    }
    // The crop panel starts from the whole picture when another piece is picked.
    LaunchedEffect(tool, selection) { if (tool == Tool.Crop) cropUi = CropUi() }
    val splitFilesReady = splitFiles.ready
    fun startSplit() {
        if (splitProgress != null) return
        splitProgress = 0f; splitCancel = false
        scope.launch {
            val r = withContext(Dispatchers.IO) { SoundSplitJob.run(context, uri, splitFiles, info.durationUs, { splitProgress = it }, { splitCancel }) }
            if (r != null) { SoundSplitJob.savePeaks(splitFiles, r); commit(latest.present.copy(split = true)); splitTick++ }
            else { splitFiles.delete(); if (!splitCancel) MetroToast.show(context, R.string.ve_split_failed) }
            splitProgress = null
        }
    }

    BackHandler { if (exporting) exporting = false else if (tool != Tool.None) tool = Tool.None else onClose() }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().testTag("video:editor")) {
        // The top: the name, undo and redo.
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetroText(stringResource(R.string.ve_title), size = 22.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Chip(PhotoIcon.Undo, stringResource(R.string.ve_undo), history.canUndo, "video:undo") { history = history.undo() }
            Chip(PhotoIcon.Redo, stringResource(R.string.ve_redo), history.canRedo, "video:redo") { history = history.redo() }
        }
        // The picture.
        Box(Modifier.weight(1f).heightIn(min = 180.dp).fillMaxWidth().onSizeChanged { box = it }.testTag("video:preview")) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(h: SurfaceHolder) { runCatching { player.setVideoSurface(h.surface, Size(width.coerceAtLeast(1), height.coerceAtLeast(1))) } }
                            override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hh: Int) { runCatching { player.setVideoSurface(h.surface, Size(w.coerceAtLeast(1), hh.coerceAtLeast(1))) } }
                            override fun surfaceDestroyed(h: SurfaceHolder) {}
                        })
                    }
                },
                // The surface is exactly the size of the picture (fitted in the space), so there is nothing to letterbox.
                modifier = with(androidx.compose.ui.platform.LocalDensity.current) {
                    val (fw, fh) = fitSize(info.width.toFloat(), info.height.toFloat(), box.width.toFloat(), box.height.toFloat())
                    Modifier.align(Alignment.Center).size(fw.toDp(), fh.toDp())
                },
            )
            PreviewOverlay(project, info, box, tool, selection, project.pieces.getOrNull(currentPiece())?.crop ?: Crop(), onTextMoved = { id, x, y -> commit(project.updateText(id) { it.copy(x = x, y = y) }) }, onCropPan = { dx, dy -> setCrop(cropUi.copy(panX = (cropUi.panX - dx * 3f).coerceIn(-1f, 1f), panY = (cropUi.panY - dy * 3f).coerceIn(-1f, 1f))) })
        }
        // The transport.
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PhotoIconView(if (playing) PhotoIcon.Pause else PhotoIcon.Play, Modifier.metroPress(onClick = { if (playheadUs >= project.durationUs - 50_000) seek(0); playing = !playing }).padding(8.dp).testTag("video:play"), 28.dp)
            MetroText("${TimelineMath.clock(playheadUs)} / ${TimelineMath.clock(project.durationUs)}", size = 16.sp, color = colors.subtle)
        }
        // The timeline.
        VideoTimeline(
            project, playheadUs, pxPerSec, selection, thumbs, peaks, info.hasAudio,
            onSeek = { playing = false; seek(it) }, onZoom = { pxPerSec = TimelineMath.zoomed(pxPerSec, it) },
            onSelect = { selection = it },
        )
        // The panel of the tool in use.
        if (tool != Tool.None) Column(Modifier.fillMaxWidth().background(Color(0xFF1B1B1B)).padding(horizontal = 16.dp, vertical = 8.dp).testTag("video:panel")) {
            ToolPanel(tool, PanelEnv(project, info, selection, { selection = it }, currentPiece(), playheadUs, ::commit, ::tweak, cropUi, ::setCrop, splitProgress, splitFilesReady, ::startSplit, { splitCancel = true }, { tool = Tool.None }))
        }
        // The tools.
        Row(Modifier.fillMaxWidth().background(colors.containers.getOrElse(0) { colors.surface }).horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val toolItem: @Composable (PhotoIcon, Int, String, Boolean, () -> Unit) -> Unit = { icon, label, tag, on, click -> BarButton(icon, stringResource(label), tag, on, click) }
            toolItem(PhotoIcon.Cut, R.string.ve_split, "video:split", false) { playing = false; commit(project.splitAt(playheadUs)) }
            toolItem(PhotoIcon.Trash, R.string.ve_delete, "video:delete", false) { if (project.pieces.size > 1) { commit(project.delete(currentPiece())); selection = Selection.None } else MetroToast.show(context, R.string.ve_last_piece) }
            toolItem(PhotoIcon.Copy, R.string.ve_duplicate, "video:duplicate", false) { commit(project.duplicate(currentPiece())) }
            toolItem(PhotoIcon.Volume, R.string.ve_volume, "video:volume", tool == Tool.Volume) { tool = if (tool == Tool.Volume) Tool.None else Tool.Volume }
            toolItem(PhotoIcon.Speed, R.string.ve_speed, "video:speed", tool == Tool.Speed) { tool = if (tool == Tool.Speed) Tool.None else Tool.Speed }
            toolItem(PhotoIcon.CropTool, R.string.ve_crop, "video:crop", tool == Tool.Crop) { tool = if (tool == Tool.Crop) Tool.None else Tool.Crop }
            toolItem(PhotoIcon.Sliders, R.string.ve_adjust, "video:adjust", tool == Tool.Adjust) { tool = if (tool == Tool.Adjust) Tool.None else Tool.Adjust }
            toolItem(PhotoIcon.Note, R.string.ve_sound, "video:sound", tool == Tool.Sound) { tool = if (tool == Tool.Sound) Tool.None else Tool.Sound }
            toolItem(PhotoIcon.TextT, R.string.ve_text, "video:text", tool == Tool.Text) { tool = if (tool == Tool.Text) Tool.None else Tool.Text }
            toolItem(PhotoIcon.Export, R.string.ve_export, "video:export", false) { playing = false; exporting = true }
        }
    }
    if (exporting) VideoExportPage(photo, hub, uri, info, project, sound) { exporting = false }
}

@Composable
private fun Chip(icon: PhotoIcon, label: String, enabled: Boolean, tag: String, click: () -> Unit) {
    Row(
        Modifier.metroPress(onClick = { if (enabled) click() }).padding(horizontal = 8.dp, vertical = 6.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PhotoIconView(icon, size = 20.dp, color = if (enabled) LocalMetroColors.current.foreground else Color.DarkGray)
        MetroText(label, size = 14.sp, color = if (enabled) LocalMetroColors.current.foreground else Color.DarkGray)
    }
}

@Composable
private fun BarButton(icon: PhotoIcon, label: String, tag: String, on: Boolean, click: () -> Unit) {
    Column(Modifier.metroPress(onClick = click).padding(horizontal = 12.dp, vertical = 4.dp).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally) {
        PhotoIconView(icon, size = 24.dp, color = if (on) LocalAccent.current else LocalMetroColors.current.foreground)
        MetroText(label, size = 12.sp, color = if (on) LocalAccent.current else LocalMetroColors.current.foreground, maxLines = 1, weight = FontWeight.Normal)
    }
}

/**
 * Over the picture: the dotted frame of the crop being set, and the text that is picked, which a finger drags to where it goes (it is drawn here while it moves, and the picture is made
 * again when the finger lets go).
 */
@Composable
private fun PreviewOverlay(project: VideoProject, info: VideoSourceInfo, box: IntSize, tool: Tool, selection: Selection, crop: Crop, onTextMoved: (Long, Float, Float) -> Unit, onCropPan: (Float, Float) -> Unit) {
    val text = (selection as? Selection.Text)?.let { s -> project.texts.firstOrNull { it.id == s.id } }
    var drag by remember(text?.id) { mutableStateOf<Offset?>(null) }
    val (fw, fh) = fitSize(info.width.toFloat(), info.height.toFloat(), box.width.toFloat(), box.height.toFloat())
    val left = (box.width - fw) / 2f
    val top = (box.height - fh) / 2f
    val accent = LocalAccent.current
    Box(
        Modifier.fillMaxSize().pointerInput(tool, text?.id, fw, fh) {
            if (tool == Tool.Text && text != null) detectDragGestures(
                onDragStart = { at -> drag = Offset(((at.x - left) / fw).coerceIn(0f, 1f), ((at.y - top) / fh).coerceIn(0f, 1f)) },
                onDragEnd = { drag?.let { onTextMoved(text.id, it.x, it.y) }; drag = null },
                onDragCancel = { drag = null },
            ) { change, amount -> change.consume(); drag = drag?.let { Offset((it.x + amount.x / fw).coerceIn(0f, 1f), (it.y + amount.y / fh).coerceIn(0f, 1f)) } }
            else if (tool == Tool.Crop) detectDragGestures { change, amount -> change.consume(); onCropPan(amount.x / fw, amount.y / fh) }
        },
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            if (tool == Tool.Crop) {
                // What stays is framed, what goes is dimmed.
                val l = left + crop.left * fw; val t = top + crop.top * fh; val r = left + crop.right * fw; val b = top + crop.bottom * fh
                val dim = Color(0x99000000)
                drawRect(dim, Offset(left, top), androidx.compose.ui.geometry.Size(fw, t - top))
                drawRect(dim, Offset(left, b), androidx.compose.ui.geometry.Size(fw, top + fh - b))
                drawRect(dim, Offset(left, t), androidx.compose.ui.geometry.Size(l - left, b - t))
                drawRect(dim, Offset(r, t), androidx.compose.ui.geometry.Size(left + fw - r, b - t))
                drawRect(Color.White, Offset(l, t), androidx.compose.ui.geometry.Size(r - l, b - t), style = Stroke(3f))
            }
            if (text != null && tool == Tool.Text) {
                val at = drag ?: Offset(text.x, text.y)
                val px = text.size * fh
                drawRect(accent, Offset(left + at.x * fw - 40f, top + at.y * fh - px / 2f), androidx.compose.ui.geometry.Size(80f, px), style = Stroke(2f))
            }
        }
    }
}
