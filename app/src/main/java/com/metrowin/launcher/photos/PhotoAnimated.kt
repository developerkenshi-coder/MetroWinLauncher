package com.metrowin.launcher.photos

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.os.Build
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** True for the kinds of file that can move: GIF and WebP (a still WebP is told apart when it is opened). */
internal fun canAnimate(photo: Photo): Boolean =
    !photo.video && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && (photo.gif || photo.mime.equals("image/webp", ignoreCase = true))

/** The moving picture of [photo], or null when the file is not animated (or cannot be read). Blocking. */
@RequiresApi(Build.VERSION_CODES.P)
internal fun decodeAnimated(context: Context, photo: Photo): android.graphics.drawable.Drawable? = runCatching {
    ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.contentResolver, PhotoReader.uriOf(photo.id))) as? AnimatedImageDrawable
}.getOrNull()

/** Plays [drawable] fitted in the space it is given, over and over; stops when it leaves the screen. */
@RequiresApi(Build.VERSION_CODES.P)
@Composable
internal fun AnimatedPicture(drawable: AnimatedImageDrawable, modifier: Modifier) {
    DisposableEffect(drawable) { onDispose { drawable.stop() } }
    AndroidView(
        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        update = { it.setImageDrawable(drawable); drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE; drawable.start() },
        modifier = modifier,
    )
}
