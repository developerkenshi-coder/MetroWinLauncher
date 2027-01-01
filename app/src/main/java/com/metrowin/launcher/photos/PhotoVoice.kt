package com.metrowin.launcher.photos

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.theme.LocalAccent
import java.io.File

/**
 * The voice note of a picture: a short recording kept in a folder of the app, named after the picture's [Photo.key]. It stays on the phone and goes nowhere. A note is lost when the picture
 * is deleted and found again only under the same key (a picture the gallery gives another number loses it).
 */
object PhotoVoice {
    const val SECONDS = 60

    fun file(context: Context, photo: Photo) = File(File(context.filesDir, "photo_voice"), "${photo.key}.m4a")

    fun exists(context: Context, photo: Photo) = file(context, photo).let { it.exists() && it.length() > 0 }
}

/**
 * The commands of a voice note, to put in a row of the info of the viewer: record (up to a minute), listen, record again, delete. The microphone is asked for the first time a note
 * is recorded. The recording ends when another picture is shown.
 */
@Composable
internal fun VoiceCommands(photo: Photo) {
    val context = LocalContext.current
    var version by remember(photo.key) { mutableIntStateOf(0) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    val has = remember(version, photo.key, recorder) { PhotoVoice.exists(context, photo) }

    fun stopRecording() {
        val r = recorder ?: return
        recorder = null
        if (runCatching { r.stop() }.isFailure) PhotoVoice.file(context, photo).delete()
        runCatching { r.release() }
        version++
    }
    fun stopPlaying() { player?.let { p -> runCatching { p.release() } }; player = null }
    fun startRecording() {
        stopPlaying()
        val file = PhotoVoice.file(context, photo)
        file.parentFile?.mkdirs()
        @Suppress("DEPRECATION") // the constructor without a context is the only one before Android 12
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setMaxDuration(PhotoVoice.SECONDS * 1000)
            r.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stopRecording() }
            r.setOutputFile(file.path)
            r.prepare()
            r.start()
            recorder = r
        }.onFailure { runCatching { r.release() }; file.delete(); MetroToast.show(context, R.string.ph_voice_failed) }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) startRecording() else MetroToast.show(context, R.string.ph_voice_denied) }
    // Another picture: the recording and the playing of this one end.
    DisposableEffect(photo.key) { onDispose { stopRecording(); stopPlaying() } }

    @Composable
    fun Chip(text: Int, tag: String, on: Boolean = false, click: () -> Unit) =
        MetroText(stringResource(text), size = 18.sp, weight = FontWeight.SemiBold, color = if (on) androidx.compose.ui.graphics.Color.White else LocalAccent.current, modifier = Modifier.metroPress(onClick = click).padding(8.dp).testTag(tag))

    if (recorder != null) Chip(R.string.ph_voice_stop, "photoviewer:voice:stop", on = true) { stopRecording() }
    else Chip(if (has) R.string.ph_voice_again else R.string.ph_voice_rec, "photoviewer:voice:rec") {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording() else ask.launch(Manifest.permission.RECORD_AUDIO)
    }
    if (has && recorder == null) {
        Chip(if (player != null) R.string.ph_voice_stop_play else R.string.ph_voice_play, "photoviewer:voice:play", on = player != null) {
            if (player != null) stopPlaying() else runCatching {
                player = MediaPlayer().apply { setDataSource(PhotoVoice.file(context, photo).path); setOnCompletionListener { stopPlaying() }; prepare(); start() }
            }.onFailure { stopPlaying(); MetroToast.show(context, R.string.ph_voice_failed) }
        }
        Chip(R.string.ph_voice_delete, "photoviewer:voice:delete") { stopPlaying(); PhotoVoice.file(context, photo).delete(); version++ }
    }
    if (recorder != null) MetroText(stringResource(R.string.ph_voice_recording, PhotoVoice.SECONDS), size = 14.sp, color = androidx.compose.ui.graphics.Color.Gray, modifier = Modifier.padding(8.dp))
}
