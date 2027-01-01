package com.metrowin.launcher.photos.video

import kotlin.math.max
import kotlin.math.min

/** The crop of the video as a shape, a closeness and a place: the same three the photo editor has. Pure, so it is tested. */
enum class CropShape(val ratio: Float?) { Original(null), Square(1f), R43(4f / 3f), R169(16f / 9f), R916(9f / 16f) }

object CropMath {
    /**
     * The crop for a picture [w] by [h]: the largest rectangle of [shape] (the picture's own shape for [CropShape.Original]), made [zoom] times smaller (1 to 4) and placed by [panX] and [panY]
     * (each from -1 to 1, 0 in the middle). Always inside the picture.
     */
    fun rect(w: Int, h: Int, shape: CropShape, zoom: Float, panX: Float, panY: Float): Crop {
        if (w <= 0 || h <= 0) return Crop()
        val ratio = shape.ratio ?: (w.toFloat() / h)
        // The largest rectangle of this shape in the picture, in fractions.
        var cw = min(1f, h * ratio / w)
        var ch = min(1f, w / ratio / h)
        if (cw * w / (ch * h) > ratio) cw = ch * h * ratio / w else ch = cw * w / ratio / h
        val z = max(1f, zoom)
        cw /= z; ch /= z
        val left = (1f - cw) / 2f * (1f + panX.coerceIn(-1f, 1f))
        val top = (1f - ch) / 2f * (1f + panY.coerceIn(-1f, 1f))
        return Crop(left, top, left + cw, top + ch).clamped()
    }
}
