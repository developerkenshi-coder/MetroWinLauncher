package com.metrowin.launcher.photos

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.exifinterface.media.ExifInterface
import com.metrowin.launcher.R
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.MetroToggle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Date and place of a picture, in the text a person types, and the arithmetic to and from it; plain functions, tested without a phone. */
object MetaMath {
    private const val WHEN = "yyyy-MM-dd HH:mm"

    fun formatWhen(ms: Long, zone: TimeZone = TimeZone.getDefault()): String = SimpleDateFormat(WHEN, Locale.US).apply { timeZone = zone }.format(Date(ms))

    /** The moment of "2026-11-08 14:30" in [zone] (the time may be left out: midnight); null when the text is not a date. */
    fun parseWhen(text: String, zone: TimeZone = TimeZone.getDefault()): Long? {
        val t = text.trim().let { if (it.length == 10) "$it 00:00" else it }
        return runCatching { SimpleDateFormat(WHEN, Locale.US).apply { timeZone = zone; isLenient = false }.parse(t)?.time }.getOrNull()?.takeIf { it > 0 }
    }

    /** "45.46, 9.19" (a comma or a space between, a decimal comma allowed with a space) as latitude and longitude; null when it is not a place on Earth. */
    fun parsePlace(text: String): Pair<Double, Double>? {
        val parts = text.trim().split(Regex("""\s*[,;]\s*|\s+""")).filter { it.isNotEmpty() }
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        return if (lat in -90.0..90.0 && lon in -180.0..180.0) lat to lon else null
    }

    /** The EXIF form of a moment: 2026:11:08 14:30:00. */
    fun exifWhen(ms: Long, zone: TimeZone = TimeZone.getDefault()): String = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).apply { timeZone = zone }.format(Date(ms))
}

/**
 * A copy of the JPEG [photo] with the moment it was taken set to [takenAt] (when not null) and its place set to [place], or taken away when [clearPlace]; the copy is a new picture of the gallery
 * ("_meta" after the name) and the original is left alone. The address, or null when it could not be done. Blocking.
 */
internal fun saveWithMeta(context: Context, photo: Photo, takenAt: Long?, place: Pair<Double, Double>?, clearPlace: Boolean): Uri? = runCatching {
    val temp = File(context.cacheDir, "meta-${photo.id}.jpg")
    try {
        context.contentResolver.openInputStream(PhotoReader.uriOf(photo))!!.use { input -> temp.outputStream().use { PhotoMedia.copy(input, it) } }
        val exif = ExifInterface(temp.absolutePath)
        if (takenAt != null) {
            val text = MetaMath.exifWhen(takenAt)
            exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, text)
            exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, text)
            exif.setAttribute(ExifInterface.TAG_DATETIME, text)
        }
        if (clearPlace) listOf(ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF).forEach { exif.setAttribute(it, null) }
        else if (place != null) exif.setLatLong(place.first, place.second)
        exif.saveAttributes()
        val base = photo.name.substringBeforeLast('.').ifEmpty { "IMG_${photo.id}" }
        PhotoMedia.insert(context, "${base}_meta.jpg", "image/jpeg", photo.path, takenAt ?: photo.takenAt, false) { out -> temp.inputStream().use { PhotoMedia.copy(it, out) } }
    } finally { temp.delete() }
}.getOrNull()

/** The page to change the date and the place of a JPEG: two fields, a switch to take the place away, and "Save a copy". Back leaves without saving. */
@Composable
internal fun PhotoMetaPage(photo: Photo, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var whenText by remember { mutableStateOf(MetaMath.formatWhen(photo.takenAt)) }
    var placeText by remember { mutableStateOf("") }
    var clear by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    val moment = MetaMath.parseWhen(whenText)
    val place = MetaMath.parsePlace(placeText)
    val ready = moment != null && (clear || placeText.isBlank() || place != null) && !saving
    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding().padding(24.dp).testTag("photos:meta")) {
        MetroText(stringResource(R.string.hf_meta_title), size = 32.sp)
        MetroText(stringResource(R.string.hf_meta_when), size = 16.sp, color = Color.Gray, modifier = Modifier.padding(top = 16.dp))
        MetroTextField(whenText, { whenText = it }, "2026-11-08 14:30", Modifier.fillMaxWidth().testTag("photos:meta:when"))
        MetroText(stringResource(R.string.hf_meta_place), size = 16.sp, color = Color.Gray, modifier = Modifier.padding(top = 16.dp))
        MetroTextField(placeText, { placeText = it }, "45.46, 9.19", Modifier.fillMaxWidth().testTag("photos:meta:place"))
        MetroToggle(stringResource(R.string.hf_meta_clear), clear, { clear = it }, Modifier.padding(top = 12.dp).testTag("photos:meta:clear"))
        MetroText(stringResource(R.string.hf_meta_hint), size = 14.sp, color = Color.Gray, modifier = Modifier.padding(top = 12.dp))
        PhotoBar(
            listOf(
                BarItem(PhotoIcon.Remove, stringResource(R.string.hf_collage_cancel), tag = "photos:meta:cancel") { onClose() },
                BarItem(PhotoIcon.Check, stringResource(R.string.hf_edit_save), on = ready, tag = "photos:meta:save") {
                    if (ready) {
                        saving = true
                        scope.launch {
                            val saved = withContext(Dispatchers.IO) { saveWithMeta(context, photo, moment, place, clear) }
                            MetroToast.show(context, if (saved != null) R.string.hf_meta_saved else R.string.hf_meta_failed)
                            saving = false
                            if (saved != null) onClose()
                        }
                    }
                },
            ),
            Modifier.padding(top = 16.dp),
        )
    }
}
