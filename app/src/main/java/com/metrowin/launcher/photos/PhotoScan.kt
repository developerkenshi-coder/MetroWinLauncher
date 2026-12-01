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

/** What a scan learned about one picture: its look as a 64 bit number ([hash], 0 when it could not be read) and where it was taken ([lat] and [lon], NaN when it says nothing). */
data class ScanRecord(val key: Long, val modified: Long, val hash: Long, val lat: Double, val lon: Double) {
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
            if (p.size == 5) runCatching { out[p[0].toLong()] = ScanRecord(p[0].toLong(), p[1].toLong(), p[2].toLong(16), p[3].toDouble(), p[4].toDouble()) }
        }
        return out
    }

    private fun save(records: Collection<ScanRecord>) {
        store.write(records.joinToString("\n") { "${it.key},${it.modified},${java.lang.Long.toHexString(it.hash)},${it.lat},${it.lon}" }.ifEmpty { "\n" })
    }

    /** Scans [photos] (pictures only) newest first; [onStep] hears each picture done. Returns the records of every picture asked, new and kept. */
    fun scan(photos: List<Photo>, onStep: () -> Unit = {}, cancelled: () -> Boolean = { false }): Map<Long, ScanRecord> {
        val records = load()
        var fresh = 0
        for (photo in photos) {
            if (cancelled()) break
            val known = records[photo.key]
            if (known != null && known.modified == photo.modified) { onStep(); continue }
            records[photo.key] = ScanRecord(photo.key, photo.modified, hashOf(photo), Double.NaN, Double.NaN).let { r -> placeOf(photo)?.let { r.copy(lat = it.first, lon = it.second) } ?: r }
            onStep()
            if (++fresh % 400 == 0) save(records.values)
        }
        save(records.values)
        return records
    }

    private fun hashOf(photo: Photo): Long = runCatching {
        val uri = PhotoReader.uriOf(photo)
        val thumb: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) context.contentResolver.loadThumbnail(uri, Size(72, 72), null)
        else @Suppress("DEPRECATION") MediaStore.Images.Thumbnails.getThumbnail(context.contentResolver, photo.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
        val small = thumb?.let { Bitmap.createScaledBitmap(it, PerceptualHash.WIDTH, PerceptualHash.HEIGHT, true) } ?: return 0L
        val grey = IntArray(PerceptualHash.WIDTH * PerceptualHash.HEIGHT) { i ->
            val c = small.getPixel(i % PerceptualHash.WIDTH, i / PerceptualHash.WIDTH)
            ((c shr 16 and 0xff) * 299 + (c shr 8 and 0xff) * 587 + (c and 0xff) * 114) / 1000
        }
        PerceptualHash.dhash(grey)
    }.getOrDefault(0L)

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
class ScanResult(val similar: List<List<Photo>>, val places: List<Place>) {
    companion object {
        val Empty = ScanResult(emptyList(), emptyList())

        fun of(photos: List<Photo>, records: Map<Long, ScanRecord>): ScanResult {
            val byKey = photos.associateBy { it.key }
            val hashes = records.values.filter { it.key in byKey && it.hash != 0L }.associate { it.key to it.hash }
            val similar = PerceptualHash.groups(hashes).map { g -> g.mapNotNull(byKey::get).sortedByDescending { it.takenAt } }.filter { it.size > 1 }.sortedByDescending { it.first().takenAt }
            val located = records.values.filter { it.key in byKey && it.hasPlace }.map { byKey.getValue(it.key) to (it.lat to it.lon) }
            return ScanResult(similar, Places.group(located))
        }
    }
}

/** A coordinate as text for a person: 45.46, 9.19. */
internal fun coordinates(lat: Double, lon: Double): String = "%.2f, %.2f".format(java.util.Locale.US, lat, lon)
