package com.metrowin.launcher.fdroid

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint

/**
 * The picture of the face of the F-Droid tile that says how many updates wait (FG94): up to three flat squares, each the colour of its app (the one of its icon
 * when it is known, else one taken from its name) with its first letter, side by side. The tile turns over to it as it does between its faces, so the icons
 * seem to rotate in. Drawn from what the phone keeps; nothing is fetched.
 */
object FdTileArt {
    const val SIDE = 96
    private const val GAP = 10

    /** One square for each of [letters] with its colour from [colors] (ARGB), at most three. */
    fun draw(letters: List<String>, colors: List<Int>): Bitmap {
        val n = letters.size.coerceIn(1, 3)
        val bitmap = Bitmap.createBitmap(n * SIDE + (n - 1) * GAP, SIDE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val fill = Paint()
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = SIDE * 0.55f; textAlign = Paint.Align.CENTER }
        for (i in 0 until n) {
            val x = i * (SIDE + GAP).toFloat()
            fill.color = colors.getOrElse(i) { 0xFF647687.toInt() }
            canvas.drawRect(x, 0f, x + SIDE, SIDE.toFloat(), fill)
            canvas.drawText(letters.getOrElse(i) { "" }.take(1).uppercase(), x + SIDE / 2f, SIDE * 0.7f, ink)
        }
        return bitmap
    }
}
