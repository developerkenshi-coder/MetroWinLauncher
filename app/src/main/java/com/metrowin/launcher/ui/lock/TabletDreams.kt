package com.metrowin.launcher.ui.lock

import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import android.text.format.DateFormat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.data.ClockFormat
import com.metrowin.launcher.data.LockInfo
import com.metrowin.launcher.data.LockText
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.ui.components.MetroText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The time (and the date, and the next alarm) over a black page or a photo. */
@Composable
private fun BigTime(info: LockInfo, size: Int, color: Color, modifier: Modifier = Modifier) {
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val locale = Locale.getDefault()
    val now = Instant.ofEpochMilli(info.nowMillis).atZone(ZoneId.systemDefault())
    Column(modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MetroText(ClockFormat.time(now.toLocalTime(), is24, locale), size = size.sp, color = color, weight = FontWeight.Light)
        MetroText(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(now), size = (size / 6).sp, color = color)
        info.nextAlarmMillis?.let { MetroText("⏰ " + LockText.alarm(it, info.nowMillis, ZoneId.systemDefault(), is24, locale), size = (size / 6).sp, color = color) }
    }
}

/** A screen saver for the night: a large dim clock with the alarm, red-free and quiet. A touch leaves it. */
class MetroNightService : MetroDreamService() {
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isScreenBright = false
    }

    @Composable
    override fun Screen(settings: com.metrowin.launcher.data.LauncherSettings) {
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { finish() }, contentAlignment = Alignment.Center) {
            BigTime(rememberLockInfo(), 160, Color.White.copy(alpha = 0.45f))
        }
    }
}

/** A screen saver that turns the latest photos, one after the other. Without the permission for photos it is a clock. */
class MetroPhotoFrameService : MetroDreamService() {
    @Composable
    override fun Screen(settings: com.metrowin.launcher.data.LauncherSettings) {
        val shown by produceState<ImageBitmap?>(null) {
            val all = withContext(Dispatchers.IO) { latestPhotos(this@MetroPhotoFrameService) }.shuffled()
            var at = 0
            while (all.isNotEmpty()) {
                withContext(Dispatchers.IO) { decode(this@MetroPhotoFrameService, all[at++ % all.size]) }?.let { value = it }
                delay(PHOTO_MS)
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black).clickable { finish() }) {
            Crossfade(shown, animationSpec = tween(FADE_MS), label = "frame") { picture ->
                if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            BigTime(rememberLockInfo(), 56, Color.White, Modifier.align(Alignment.BottomStart))
        }
    }
}

private fun latestPhotos(context: Context): List<Uri> = runCatching {
    val table = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    context.contentResolver.query(table, arrayOf(MediaStore.Images.Media._ID), null, null, MediaStore.Images.Media.DATE_ADDED + " DESC")?.use { c ->
        buildList { while (size < MAX_PHOTOS && c.moveToNext()) add(ContentUris.withAppendedId(table, c.getLong(0))) }
    }
}.getOrNull().orEmpty()

private fun decode(context: Context, uri: Uri): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
    val screen = context.resources.displayMetrics.let { maxOf(it.widthPixels, it.heightPixels) }
    val options = BitmapFactory.Options().apply { inSampleSize = 1; while (maxOf(bounds.outWidth, bounds.outHeight) / (inSampleSize * 2) >= screen) inSampleSize *= 2 }
    context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }?.asImageBitmap()
}.getOrNull()

private const val MAX_PHOTOS = 300
private const val PHOTO_MS = 20_000L
private const val FADE_MS = 1_200
