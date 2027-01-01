package com.metrowin.launcher.photos

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import com.metrowin.launcher.data.AtomicEncryptedFile
import java.io.File
import kotlin.math.floor

/** What a scan learned about one picture: its look as a 64 bit number ([hash], 0 when it could not be read), where it was taken ([lat] and [lon], NaN when it says nothing) and its main colour ([color], see [PhotoColors]). */
data class ScanRecord(val key: Long, val modified: Long, val hash: Long, val lat: Double, val lon: Double, val color: Int = PhotoColors.UNKNOWN, val sharp: Int = PhotoColors.UNKNOWN, val luma: Int = PhotoColors.UNKNOWN) {
    val hasPlace get() = !lat.isNaN() && !lon.isNaN()
}

/** A place where pictures were taken: the middle of a square of the map and the pictures in it, newest first. */
class Place(val lat: Double, val lon: Double, val photos: List<Photo>)

/**
 * The look of a picture as a number, and what is made of it: pictures whose numbers differ in a few bits show the same scene (a burst, the same shot twice, an edited copy).
 * The number is the "difference hash": the picture is made 9 by 8 pixels of grey, and each bit says whether a pixel is brighter than the one to its right. Pure, so it is tested.
 */
object PerceptualHash {
    const val WIDTH = 9
    const val HEIGHT = 8

    /** The hash of [grey], [WIDTH] by [HEIGHT] brightness values row by row. */
    fun dhash(grey: IntArray): Long {
        require(grey.size == WIDTH * HEIGHT)
        var hash = 0L
        for (row in 0 until HEIGHT) for (col in 0 until WIDTH - 1) {
            hash = (hash shl 1) or if (grey[row * WIDTH + col] > grey[row * WIDTH + col + 1]) 1L else 0L
        }
        return hash
    }

    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** A flat picture (a black screen, a plain wall) has no look worth comparing: all its bits are alike. */
    private fun flat(hash: Long) = hash == 0L || hash == -1L

    /**
     * The groups of at least two pictures whose hashes are within [maxDistance] bits, by their keys. Cut in six pieces, two hashes that differ in at most five bits agree entirely on one
     * piece, so only the pictures that share a piece are compared: a library of tens of thousands is grouped in moments, not in a night.
     */
    fun groups(hashes: Map<Long, Long>, maxDistance: Int = 5): List<List<Long>> {
        require(maxDistance <= 5) { "six pieces catch up to five differing bits" }
        val keys = hashes.filterValues { !flat(it) }.keys.toList()
        val parent = HashMap<Long, Long>()
        fun find(x: Long): Long { var r = x; while ((parent[r] ?: r) != r) r = parent[r]!!; var c = x; while (c != r) { val n = parent[c] ?: c; parent[c] = r; c = n }; return r }
        val buckets = HashMap<Long, MutableList<Long>>()
        for (key in keys) {
            val h = hashes.getValue(key)
            for (piece in 0 until 6) {
                val shift = piece * 11
                val bits = (h ushr shift) and 0x7FF
                buckets.getOrPut(piece * 4096L + bits) { ArrayList() } += key
            }
        }
        for (list in buckets.values) {
            // A piece that thousands of pictures share says nothing: it is not walked through.
            if (list.size < 2 || list.size > 400) continue
            for (i in list.indices) for (j in i + 1 until list.size) {
                if (distance(hashes.getValue(list[i]), hashes.getValue(list[j])) <= maxDistance) parent[find(list[i])] = find(list[j])
            }
        }
        return keys.groupBy { find(it) }.values.filter { it.size > 1 }
    }
}

/** Where pictures were taken, as squares of the map. */
object Places {
    const val CELL = 0.05

    /** The places of [located] (each with its place), the one with the most pictures first. */
    fun group(located: List<Pair<Photo, Pair<Double, Double>>>): List<Place> =
        located.groupBy { (_, at) -> floor(at.first / CELL).toLong() to floor(at.second / CELL).toLong() }
            .map { (cell, list) -> Place((cell.first + 0.5) * CELL, (cell.second + 0.5) * CELL, list.map { it.first }.sortedByDescending { it.takenAt }) }
            .sortedByDescending { it.photos.size }
}

/**
 * Reads the pictures to learn their look and their place (blocking, off the main thread). What is learned is kept in a file of the app, so a picture is read once: the next scan reads
 * only the new and the changed ones. The place needs the permission to see the location of the pictures (without it Android hides the place and the scan finds none).
 */
class PhotoScanner(private val context: Context) {
    private val store = AtomicEncryptedFile(File(context.filesDir, "photo_scan.txt"), PlainText)

    fun load(): MutableMap<Long, ScanRecord> {
        val text = if (store.exists()) store.read().orEmpty() else ""
        val out = HashMap<Long, ScanRecord>()
        text.lineSequence().forEach { line ->
            val p = line.split(',')
            if (p.size >= 5) runCatching { out[p[0].toLong()] = ScanRecord(p[0].toLong(), p[1].toLong(), p[2].toLong(16), p[3].toDouble(), p[4].toDouble(), p.getOrNull(5)?.toInt() ?: PhotoColors.UNKNOWN, p.getOrNull(6)?.toInt() ?: PhotoColors.UNKNOWN, p.getOrNull(7)?.toInt() ?: PhotoColors.UNKNOWN) }
        }
        return out
    }

    private fun save(records: Collection<ScanRecord>) {
        store.write(records.joinToString("\n") { "${it.key},${it.modified},${java.lang.Long.toHexString(it.hash)},${it.lat},${it.lon},${it.color},${it.sharp},${it.luma}" }.ifEmpty { "\n" })
    }

    /** Scans [photos] (pictures only) newest first; [onStep] hears each picture done. Returns the records of every picture asked, new and kept. */
    fun scan(photos: List<Photo>, onStep: () -> Unit = {}, cancelled: () -> Boolean = { false }): Map<Long, ScanRecord> {
        val records = load()
        var fresh = 0
        for (photo in photos) {
            if (cancelled()) break
            val known = records[photo.key]
            if (known != null && known.modified == photo.modified && known.sharp != PhotoColors.UNKNOWN) { onStep(); continue }
            val look = lookOf(photo)
            records[photo.key] = ScanRecord(photo.key, photo.modified, look.hash, Double.NaN, Double.NaN, look.color, look.sharp, look.luma).let { r -> placeOf(photo)?.let { r.copy(lat = it.first, lon = it.second) } ?: r }
            onStep()
            if (++fresh % 400 == 0) save(records.values)
        }
        save(records.values)
        return records
    }

    /** What one small thumbnail tells of a picture; every field is [PhotoColors.NONE] (and the hash 0) when it cannot be read. */
    private class Look(val hash: Long, val color: Int, val sharp: Int, val luma: Int)

    private fun lookOf(photo: Photo): Look = runCatching {
        val uri = PhotoReader.uriOf(photo)
        val thumb: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) context.contentResolver.loadThumbnail(uri, Size(160, 160), null)
        else @Suppress("DEPRECATION") MediaStore.Images.Thumbnails.getThumbnail(context.contentResolver, photo.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
        thumb ?: return Look(0L, PhotoColors.NONE, PhotoColors.NONE, PhotoColors.NONE)
        val small = Bitmap.createScaledBitmap(thumb, PerceptualHash.WIDTH, PerceptualHash.HEIGHT, true)
        val pixels = IntArray(PerceptualHash.WIDTH * PerceptualHash.HEIGHT) { i -> small.getPixel(i % PerceptualHash.WIDTH, i / PerceptualHash.WIDTH) }
        val grey = IntArray(pixels.size) { i -> PhotoQuality.grey(pixels[i]) }
        // Sharpness and brightness are read on a bigger copy (128 wide): the 9 by 8 one has no edges left.
        val w = 128
        val h = (128f * thumb.height / thumb.width).toInt().coerceAtLeast(3)
        val big = Bitmap.createScaledBitmap(thumb, w, h, true)
        val all = IntArray(w * h).also { big.getPixels(it, 0, w, 0, 0, w, h) }.map(PhotoQuality::grey).toIntArray()
        Look(PerceptualHash.dhash(grey), PhotoColors.of(pixels), PhotoQuality.laplacianVariance(all, w, h), PhotoQuality.meanGrey(all))
    }.getOrDefault(Look(0L, PhotoColors.NONE, PhotoColors.NONE, PhotoColors.NONE))

    private fun placeOf(photo: Photo): Pair<Double, Double>? {
        if (photo.mime != "image/jpeg" && photo.mime != "image/heic" && photo.mime != "image/heif") return null
        return runCatching {
            var uri = PhotoReader.uriOf(photo)
            // Without this Android removes the place from the file it hands over.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) uri = MediaStore.setRequireOriginal(uri)
            context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).latLong }?.let { it[0] to it[1] }
        }.getOrNull()
    }
}

/** The results of a scan, for the pages: the groups of similar pictures and the places. */
class ScanResult(val similar: List<List<Photo>>, val places: List<Place>, val colors: Map<Long, Int> = emptyMap(), val sharp: Map<Long, Int> = emptyMap(), val luma: Map<Long, Int> = emptyMap(), val located: List<Pair<Photo, Pair<Double, Double>>> = emptyList()) {
    companion object {
        val Empty = ScanResult(emptyList(), emptyList())

        fun of(photos: List<Photo>, records: Map<Long, ScanRecord>): ScanResult {
            val byKey = photos.associateBy { it.key }
            val hashes = records.values.filter { it.key in byKey && it.hash != 0L }.associate { it.key to it.hash }
            val similar = PerceptualHash.groups(hashes).map { g -> g.mapNotNull(byKey::get).sortedByDescending { it.takenAt } }.filter { it.size > 1 }.sortedByDescending { it.first().takenAt }
            val located = records.values.filter { it.key in byKey && it.hasPlace }.map { byKey.getValue(it.key) to (it.lat to it.lon) }
            return ScanResult(similar, Places.group(located), records.values.filter { it.key in byKey && it.color >= 0 }.associate { it.key to it.color },
                records.values.filter { it.key in byKey && it.sharp >= 0 }.associate { it.key to it.sharp }, records.values.filter { it.key in byKey && it.luma >= 0 }.associate { it.key to it.luma }, located)
        }
    }
}

/** A coordinate as text for a person: 45.46, 9.19. */
internal fun coordinates(lat: Double, lon: Double): String = "%.2f, %.2f".format(java.util.Locale.US, lat, lon)

/**
 * The main colour of a picture, as a number from 0 ([NAMES]): the colour most of the pixels of its small copy fall in. Black, white and grey are told by brightness, the rest by hue.
 * Pure, so it is tested. A picture of no one colour still gets the commonest, which is what a person searching "red" or "blue" expects to find.
 */
object PhotoColors {
    /** Not scanned yet; asked again at the next scan. */
    const val UNKNOWN = -1
    /** Scanned but not readable; not asked again. */
    const val NONE = -2

    /** English names, in the order of the numbers; the words of the language of the phone are added by the page (see `ph_color_*`). */
    val NAMES = listOf("red", "orange", "yellow", "green", "cyan", "blue", "purple", "pink", "black", "white", "grey", "brown")

    /** Hue (degrees), saturation and value of an ARGB pixel; plain arithmetic, so it runs in a unit test too. */
    private fun hsv(pixel: Int): FloatArray {
        val r = (pixel shr 16 and 0xff) / 255f
        val g = (pixel shr 8 and 0xff) / 255f
        val b = (pixel and 0xff) / 255f
        val max = maxOf(r, g, b)
        val d = max - minOf(r, g, b)
        val h = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }.let { if (it < 0f) it + 360f else it }
        return floatArrayOf(h, if (max == 0f) 0f else d / max, max)
    }

    /** The colour number of one pixel (ARGB). */
    fun of(pixel: Int): Int {
        val (h, s, v) = hsv(pixel).let { Triple(it[0], it[1], it[2]) }
        return when {
            v < 0.2f -> 8
            s < 0.15f -> if (v > 0.85f) 9 else 10
            h < 15f || h >= 345f -> if (v < 0.5f) 11 else 0
            h < 45f -> if (v < 0.55f) 11 else 1
            h < 70f -> 2
            h < 165f -> 3
            h < 200f -> 4
            h < 255f -> 5
            h < 300f -> 6
            else -> 7
        }
    }

    /** The commonest colour among [pixels]. */
    fun of(pixels: IntArray): Int {
        if (pixels.isEmpty()) return NONE
        val counts = IntArray(NAMES.size)
        pixels.forEach { counts[of(it)]++ }
        return counts.indices.maxByOrNull { counts[it] } ?: NONE
    }
}

/**
 * Blurry, dark and burnt-out pictures, told from two numbers read off a small thumbnail: the variance of its Laplacian (how much sharp edge there is) and its mean grey.
 * Pure, so it is tested. shortcut: the limits below are chosen, not measured on a library; a plain wall or a clear sky also has few edges, so the page lists the blurriest first and
 * leaves the deciding to the person, and it never deletes by itself.
 */
object PhotoQuality {
    /** Under this variance a picture of ordinary light counts as blurry. */
    const val BLUR = 25
    /** Mean grey (0 to 255) under which a picture is dark, and over which it is burnt out. */
    const val DARK = 35
    const val BRIGHT = 238

    fun grey(pixel: Int): Int = ((pixel shr 16 and 0xff) * 299 + (pixel shr 8 and 0xff) * 587 + (pixel and 0xff) * 114) / 1000

    fun meanGrey(grey: IntArray): Int = if (grey.isEmpty()) 0 else (grey.sumOf { it.toLong() } / grey.size).toInt()

    /** The variance of the 4-neighbour Laplacian of [grey] ([w] by [h]), as a whole number; a flat picture is 0. */
    fun laplacianVariance(grey: IntArray, w: Int, h: Int): Int {
        if (w < 3 || h < 3 || grey.size < w * h) return 0
        var sum = 0.0
        var sumSq = 0.0
        var n = 0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val l = 4 * grey[y * w + x] - grey[(y - 1) * w + x] - grey[(y + 1) * w + x] - grey[y * w + x - 1] - grey[y * w + x + 1]
            sum += l; sumSq += l.toDouble() * l; n++
        }
        val mean = sum / n
        return (sumSq / n - mean * mean).toInt().coerceAtLeast(0)
    }

    fun dark(luma: Int) = luma in 0 until DARK
    fun bright(luma: Int) = luma > BRIGHT
    /** Soft: few edges, in light that is neither too dark nor too bright (those have a group of their own). */
    fun blurry(sharp: Int, luma: Int) = sharp in 0 until BLUR && luma in DARK..BRIGHT

    /** The most defined of [group] by the sharpness in [sharp]; null when none of them was read. A tie goes to the first. */
    fun best(group: List<Photo>, sharp: Map<Long, Int>): Photo? = group.filter { sharp[it.key] != null }.maxByOrNull { sharp.getValue(it.key) }
}

/** The same place seen again: the oldest and the newest picture taken in about the same spot, [years] apart. */
class Revisit(val before: Photo, val after: Photo, val years: Int, val lat: Double, val lon: Double)

/** Finds the places that were photographed again at least a year later. Pure, so it is tested. */
object PlaceTime {
    /** The side of a cell, in degrees: about 110 m north-south. shortcut: two shots a few metres apart on either side of a cell edge are not matched; neighbouring cells could be merged if that shows. */
    const val CELL = 0.001
    private const val YEAR_MS = 365.25 * 86_400_000

    /** For each cell with pictures at least [minYears] years apart, the oldest and the newest of them; the biggest gap first. */
    fun revisits(located: List<Pair<Photo, Pair<Double, Double>>>, minYears: Int = 1): List<Revisit> =
        located.filter { it.first.takenAt > 0 }.groupBy { (_, at) -> floor(at.first / CELL).toLong() to floor(at.second / CELL).toLong() }.values.mapNotNull { cell ->
            val oldest = cell.minBy { it.first.takenAt }
            val newest = cell.maxBy { it.first.takenAt }
            val years = ((newest.first.takenAt - oldest.first.takenAt) / YEAR_MS).toInt()
            if (years < minYears) null else Revisit(oldest.first, newest.first, years, oldest.second.first, oldest.second.second)
        }.sortedByDescending { it.years }
}
