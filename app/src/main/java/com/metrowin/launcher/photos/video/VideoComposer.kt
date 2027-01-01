package com.metrowin.launcher.photos.video

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.SpeedParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop as CropEffect
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects

/** The files that make the sound of the video, when it was split into voice and ambient (see [VoiceSplit]): both are WAV files as long as the source. */
class SplitSound(val voice: Uri, val ambient: Uri, /** How long the two files are (the sound of a video can be shorter than its picture). */ val soundUs: Long)

/**
 * Turns a [VideoProject] into a Media3 [Composition]: the same one is played for the preview and written for the export, so what is seen is what comes out. One piece is one item of the
 * video sequence (clipped, at its speed, cropped, with its regulations and its volume); the voice and the ambient sound, when split, are two more sequences with the same pieces; every
 * added sound is a sequence of its own (a gap, then the sound); the texts are overlays on the whole.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.ExperimentalApi::class)
@UnstableApi
object VideoComposer {
    /** A piece of sound shorter than this is left out (a gap takes its place). */
    private const val MIN_CLIP_US = 50_000L

    private fun constantSpeed(speed: Float) = SpeedParameters(object : SpeedProvider {
        override fun getSpeed(timeUs: Long): Float = speed
        override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
    }, true)

    private fun gain(volume: Float): List<AudioProcessor> = if (volume == 1f) emptyList() else listOf(GainAudioProcessor(volume.coerceAtLeast(0f)))

    private fun clipped(uri: Uri, startUs: Long, endUs: Long): MediaItem =
        MediaItem.Builder().setUri(uri).setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionUs(startUs).setEndPositionUs(endUs).build()).build()

    /** The crop of a piece as the effect wants it: sides in the -1 to 1 of the picture, the top at 1. */
    internal fun cropEffect(c: Crop): CropEffect = CropEffect(c.left * 2f - 1f, c.right * 2f - 1f, 1f - c.bottom * 2f, 1f - c.top * 2f)

    /**
     * The composition of [project] made from [source] (and [sound] when the project split its sound). [options] is null for the preview (the picture as it is, no re-coding choices) and the
     * choices of the export page otherwise; [info] is what the source is like. [ignoreCropOf] is a piece whose crop is left out (the crop is being set on the whole picture).
     */
    fun compose(context: Context, source: Uri, project: VideoProject, info: VideoSourceInfo, sound: SplitSound?, options: ExportOptions?, ignoreCropOf: Int = -1): Composition {
        val audioOnly = options?.format == ExportFormat.Audio
        val split = project.split && sound != null
        val videoItems = project.pieces.mapIndexed { index, p ->
            val effects = buildList<Effect> {
                if (!p.crop.full && index != ignoreCropOf) add(cropEffect(p.crop))
                if (!p.adjust.neutral) add(ColorGradeEffect(p.adjust))
            }
            EditedMediaItem.Builder(clipped(source, p.startUs, p.endUs))
                .setDurationUs(info.durationUs)
                .setSpeed(constantSpeed(p.speed))
                .setRemoveAudio(split || !info.hasAudio)
                .setRemoveVideo(audioOnly)
                .setEffects(Effects(gain(if (split) 1f else p.volume), effects))
                .build()
        }
        val sequences = ArrayList<EditedMediaItemSequence>()
        sequences += EditedMediaItemSequence.Builder(videoItems).build()
        if (split) {
            for ((uri, volume) in listOf<Pair<Uri, (Piece) -> Float>>(sound!!.voice to { it.voice }, sound.ambient to { it.ambient })) {
                sequences += EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)).apply {
                    project.pieces.forEach { p ->
                        // The sound may end before the picture does: what is past its end is a gap of silence, never a read past the end of the file.
                        val from = minOf(p.startUs, sound.soundUs)
                        val to = minOf(p.endUs, sound.soundUs)
                        val used = to - from
                        if (used >= MIN_CLIP_US) {
                            addItem(EditedMediaItem.Builder(clipped(uri, from, to)).setDurationUs(sound.soundUs).setSpeed(constantSpeed(p.speed)).setRemoveVideo(true).setEffects(Effects(gain(volume(p)), emptyList())).build())
                        }
                        val rest = p.durationUs - (if (used >= MIN_CLIP_US) (used / p.speed).toLong() else 0L)
                        if (rest > 0) addGap(rest)
                    }
                }.build()
            }
        }
        for (a in project.audios) {
            sequences += EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO)).apply {
                if (a.startUs > 0) addGap(a.startUs)
                addItem(EditedMediaItem.Builder(clipped(Uri.parse(a.uriText), 0, a.sourceUs)).setDurationUs(a.totalUs).setRemoveVideo(true).setEffects(Effects(gain(a.volume), emptyList())).build())
            }.build()
        }
        val (w, h) = ExportMath.size(info.width, info.height, options?.height ?: 0)
        val composition = buildList<Effect> {
            if (!audioOnly) {
                add(Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_SCALE_TO_FIT))
                if (project.texts.isNotEmpty()) add(OverlayEffect(project.texts.map<TextItem, TextureOverlay> { TimelineText(it, h) }))
                options?.let { o -> ExportMath.dropTo(info.fps, o.fps)?.let { add(FrameDropEffect.createDefaultFrameDropEffect(it)) } }
            }
        }
        return Composition.Builder(sequences).setEffects(Effects(emptyList(), composition)).build()
    }
}
