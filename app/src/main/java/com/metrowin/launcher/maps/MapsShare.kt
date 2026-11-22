package com.metrowin.launcher.maps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.core.content.FileProvider
import org.osmdroid.views.MapView
import java.io.File

/** A text in the folder the launcher shares, as a uri another app may read for a moment. */
internal fun sharedFileUri(context: Context, name: String, text: String): Uri {
    val file = File(File(context.cacheDir, "shared").also { it.mkdirs() }, name)
    file.writeText(text)
    return FileProvider.getUriForFile(context, context.packageName + ".files", file)
}

/** The map as it is on the screen with [title] (and [sub] under it) in a band of the accent and the credit of OpenStreetMap; null when the map has no size yet. Main thread. */
internal fun mapPicture(map: MapView, accent: Int, density: Float, title: String, sub: String): Bitmap? {
    if (map.width <= 0 || map.height <= 0) return null
    val bitmap = Bitmap.createBitmap(map.width, map.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    map.draw(canvas)
    val band = 64 * density
    canvas.drawRect(0f, bitmap.height - band, bitmap.width.toFloat(), bitmap.height.toFloat(), Paint().apply { color = accent })
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = onAccentInt(accent); textSize = 20 * density }
    canvas.drawText(title.take(40), 14 * density, bitmap.height - band + 26 * density, ink)
    ink.textSize = 13 * density
    if (sub.isNotBlank()) canvas.drawText(sub.take(60), 14 * density, bitmap.height - band + 44 * density, ink)
    ink.textSize = 11 * density
    canvas.drawText("© OpenStreetMap", 14 * density, bitmap.height - 8 * density, ink)
    return bitmap
}

/** Blocking. The picture as a PNG in the folder the launcher shares, and its uri. */
internal fun savePicture(context: Context, bitmap: Bitmap): Uri {
    val file = File(File(context.cacheDir, "shared").also { it.mkdirs() }, "place.png")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return FileProvider.getUriForFile(context, context.packageName + ".files", file)
}
