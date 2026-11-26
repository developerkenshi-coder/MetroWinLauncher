package com.metrowin.launcher.maps

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.pages.PageNote
import java.io.File
import java.util.Locale

/**
 * The photo and the voice note of a saved place: two files in the private folder of the app, in a folder named by a hash of the point of the place and a secret of this phone (MT47: the
 * name does not tell where the place is, and nobody can guess it). The photo is a copy made
 * smaller, with the picture only (the place and the time the camera wrote in it are left out); the note is a short recording. Nothing leaves the phone.
 */
internal object PlaceMedia {
    const val PHOTO_SIDE = 1280
    const val VOICE_SECONDS = 60

    fun key(place: Place) = String.format(Locale.ROOT, "%.5f_%.5f", place.lat, place.lon)

    internal fun root(context: Context) = File(context.filesDir, "maps_media")

    /** The secret that goes into the names of the folders: 16 random bytes made the first time and kept in the file of the map. */
    private fun salt(context: Context): String {
        val prefs = com.metrowin.launcher.data.Prefs.open(context, "metrowin_maps")
        prefs.getString("media_salt", null)?.let { return it }
        return java.security.SecureRandom().let { r -> ByteArray(16).also { r.nextBytes(it) } }.joinToString("") { "%02x".format(it) }.also { prefs.edit().putString("media_salt", it).commit() }
    }

    /** The name of the folder of a place; a pure function of the secret and the key, so it is the same each time. */
    fun folder(salt: String, key: String) = java.security.MessageDigest.getInstance("SHA-256").digest((salt + key).toByteArray()).joinToString("") { "%02x".format(it) }.take(32)

    /** The folder of a place. A folder that the first version named by the point is renamed to its new name the first time it is asked for: nothing is lost. */
    private fun dir(context: Context, place: Place): File {
        val d = File(root(context), folder(salt(context), key(place)))
        if (!d.exists()) File(root(context), key(place)).takeIf { it.isDirectory }?.renameTo(d)
        return d
    }

    fun photo(context: Context, place: Place) = File(dir(context, place), "photo.jpg")

    fun voice(context: Context, place: Place) = File(dir(context, place), "note.m4a")

    fun delete(context: Context, place: Place) { dir(context, place).deleteRecursively() }

    /** The files of places that are no longer saved are taken away (a place removed and brought back with Undo has had the time to come back). */
    fun prune(context: Context, saved: List<Place>) {
        // An empty list may be a list that could not be read: nothing is taken away then (the leftovers of a really empty list are a few files).
        if (saved.isEmpty()) return
        val salt = salt(context)
        val keep = saved.map { folder(salt, key(it)) }.toSet()
        // A folder with the old name of a place that is still saved is renamed first, so that it is not taken for a leftover.
        saved.forEach { dir(context, it) }
        root(context).listFiles()?.filter { it.name !in keep }?.forEach { it.deleteRecursively() }
    }

    /** The power of two that brings the longer side of a picture of [w] by [h] to no more than twice [max] when decoding (the exact size comes after). */
    fun sampleSize(w: Int, h: Int, max: Int): Int {
        var n = 1
        while (maxOf(w, h) / (n * 2) >= max) n *= 2
        return n
    }

    /** The side of the picture after the last step: the longer one is [max], the proportions the same. */
    fun scaled(w: Int, h: Int, max: Int): Pair<Int, Int> {
        val longer = maxOf(w, h)
        if (longer <= max) return w to h
        return maxOf(1, (w.toLong() * max / longer).toInt()) to maxOf(1, (h.toLong() * max / longer).toInt())
    }

    /** Blocking. Copies the picture of [uri] as the photo of [place]: false when it could not be read. */
    fun savePhoto(context: Context, place: Place, uri: Uri): Boolean = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, PHOTO_SIDE) }
        var bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return false
        val turn = resolver.openInputStream(uri)?.use { s ->
            when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        val (w, h) = scaled(bitmap.width, bitmap.height, PHOTO_SIDE)
        val matrix = Matrix().apply { postScale(w.toFloat() / bitmap.width, h.toFloat() / bitmap.height); postRotate(turn) }
        bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        val target = photo(context, place)
        target.parentFile?.mkdirs()
        // Written beside and renamed (MT38): a photo that is cut short is never taken for the photo.
        val part = File(target.path + ".part")
        part.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        if (!part.renameTo(target)) { part.delete(); return false }
        true
    }.getOrDefault(false)

    /** The photo for a thumbnail or a window, or null. */
    fun load(context: Context, place: Place, side: Int): Bitmap? {
        val f = photo(context, place).takeIf { it.exists() } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, bounds)
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, side) })
    }
}

/** The lines of a saved place for its photo and, with the switch on, its voice note. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaceMediaSection(place: Place, voiceNotes: Boolean) {
    val context = LocalContext.current
    var version by remember(place.lat, place.lon) { mutableIntStateOf(0) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var viewing by remember { mutableStateOf(false) }
    val photo = remember(version, place.lat, place.lon) { PlaceMedia.photo(context, place).exists() }
    val voice = remember(version, place.lat, place.lon, recorder) { PlaceMedia.voice(context, place).exists() }

    fun stopRecording() {
        val r = recorder ?: return
        recorder = null
        if (runCatching { r.stop() }.isFailure) PlaceMedia.voice(context, place).delete()
        runCatching { r.release() }
        version++
    }
    fun stopPlaying() { player?.let { p -> runCatching { p.release() } }; player = null }

    fun startRecording() {
        stopPlaying()
        if (MapsSpace.full(context) && !voice) return MetroToast.show(context, R.string.mp13_space_full)
        val file = PlaceMedia.voice(context, place)
        file.parentFile?.mkdirs()
        @Suppress("DEPRECATION") // the constructor without a context is the only one before Android 12
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64_000)
            r.setAudioSamplingRate(44_100)
            r.setMaxDuration(PlaceMedia.VOICE_SECONDS * 1000)
            r.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) stopRecording() }
            r.setOutputFile(file.path)
            r.prepare()
            r.start()
            recorder = r
        }.onFailure { runCatching { r.release() }; file.delete(); MetroToast.show(context, R.string.mp9_voice_failed) }
    }

    // The microphone is asked for the first time a note is recorded, not before.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) startRecording() else MetroToast.show(context, R.string.mp9_voice_denied) }
    val ioScope = androidx.compose.runtime.rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            if (MapsSpace.full(context) && !photo) MetroToast.show(context, R.string.mp13_space_full)
            // The decode, the turn and the JPEG of a picture of many megapixels are not for the main thread.
            else ioScope.launch { if (withContext(Dispatchers.IO) { PlaceMedia.savePhoto(context, place, uri) }) version++ else MetroToast.show(context, R.string.mp9_photo_failed) }
        }
    }
    // Another place: the recording and the playing of this one end (the state would otherwise follow the new place with the old recorder).
    DisposableEffect(place.lat, place.lon) { onDispose { stopRecording(); stopPlaying() } }

    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageChip(stringResource(if (photo) R.string.mp9_photo_change else R.string.mp9_photo_add), false, "maps:photo:add") { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        if (photo) {
            PageChip(stringResource(R.string.mp9_photo_view), false, "maps:photo:view") { viewing = true }
            PageChip(stringResource(R.string.mp9_photo_remove), false, "maps:photo:remove") { PlaceMedia.photo(context, place).delete(); version++ }
        }
        if (voiceNotes) {
            if (recorder != null) PageChip(stringResource(R.string.mp9_voice_stop), true, "maps:voice:stop") { stopRecording() }
            else PageChip(stringResource(if (voice) R.string.mp9_voice_again else R.string.mp9_voice_rec), false, "maps:voice:rec") {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startRecording() else ask.launch(Manifest.permission.RECORD_AUDIO)
            }
            if (voice && recorder == null) {
                PageChip(stringResource(if (player != null) R.string.mp9_voice_stop_play else R.string.mp9_voice_play), player != null, "maps:voice:play") {
                    if (player != null) stopPlaying() else runCatching {
                        player = MediaPlayer().apply {
                            setDataSource(PlaceMedia.voice(context, place).path)
                            setOnCompletionListener { stopPlaying() }
                            prepare(); start()
                        }
                    }.onFailure { stopPlaying(); MetroToast.show(context, R.string.mp9_voice_failed) }
                }
                PageChip(stringResource(R.string.mp9_voice_delete), false, "maps:voice:delete") { stopPlaying(); PlaceMedia.voice(context, place).delete(); version++ }
            }
        }
    }
    if (recorder != null) PageNote(stringResource(R.string.mp9_voice_recording, PlaceMedia.VOICE_SECONDS))
    if (viewing) {
        val bitmap = remember(version) { PlaceMedia.load(context, place, 1280) }
        Panel(onClose = { viewing = false }) {
            if (bitmap != null) Image(bitmap.asImageBitmap(), place.name, Modifier.fillMaxWidth().heightIn(max = 420.dp), contentScale = ContentScale.Fit)
        }
    }
}
