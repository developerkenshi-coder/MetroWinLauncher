package com.metrowin.launcher.music

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import com.metrowin.launcher.data.logged
import java.text.Normalizer
import java.util.Locale

/** One video of the phone, as MediaStore lists it. */
data class VideoItem(
    val id: Long,
    val title: String,
    val durationMs: Long = 0L,
    val addedAt: Long = 0L,
    /** The folder it is in (the album of the camera, "Movies"…), empty when MediaStore does not say. */
    val folder: String = "",
    val bytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
)

/** What the Videos page of the hub shows from the list of videos: pure, so it is tested without a phone. */
object VideoLibrary {
    private fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

    /** The videos added last, newest first. */
    fun newest(videos: List<VideoItem>, count: Int = 12): List<VideoItem> = videos.sortedByDescending { it.addedAt }.take(count)

    /** The videos whose title or folder holds every word of [query] (no case, no accents); an empty query is everything. */
    fun search(videos: List<VideoItem>, query: String): List<VideoItem> {
        val words = fold(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return videos
        return videos.filter { v -> fold("${v.title} ${v.folder}").let { hay -> words.all { it in hay } } }
    }

    /** "1080p", "4K"… from the height of the picture; nothing when it is not known. */
    fun quality(height: Int): String = when {
        height <= 0 -> ""
        height >= 2000 -> "4K"
        height >= 1400 -> "2K"
        height >= 1000 -> "1080p"
        height >= 700 -> "720p"
        else -> "${height}p"
    }
}

/** Reads the videos of the phone from MediaStore (read only). Needs the permission to read video; without it the list is empty. */
object VideoReader {
    const val LIMIT = 5_000

    val uri: Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    fun uriOf(id: Long): Uri = ContentUris.withAppendedId(uri, id)

    private val projection = arrayOf(
        MediaStore.Video.Media._ID, MediaStore.Video.Media.TITLE, MediaStore.Video.Media.DURATION, MediaStore.Video.Media.DATE_ADDED,
        MediaStore.Video.Media.BUCKET_DISPLAY_NAME, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT,
    )

    /** Blocking, off the main thread. */
    fun read(context: Context, limit: Int = LIMIT): List<VideoItem> = runCatching {
        val args = Bundle().apply {
            putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaStore.Video.Media.DATE_ADDED} DESC")
        }
        context.contentResolver.query(uri, projection, args, null)?.use(::parse).orEmpty()
    }.logged("video.read", withMessage = false).getOrDefault(emptyList())

    /** The rows of [cursor] as videos; a column that is missing is read as empty. */
    fun parse(cursor: Cursor): List<VideoItem> {
        fun col(name: String) = cursor.getColumnIndex(name)
        val id = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val title = col(MediaStore.Video.Media.TITLE)
        val duration = col(MediaStore.Video.Media.DURATION)
        val added = col(MediaStore.Video.Media.DATE_ADDED)
        val folder = col(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
        val size = col(MediaStore.Video.Media.SIZE)
        val width = col(MediaStore.Video.Media.WIDTH)
        val height = col(MediaStore.Video.Media.HEIGHT)
        fun text(i: Int) = i.takeIf { it >= 0 }?.let(cursor::getString).orEmpty().trim()
        fun long(i: Int) = i.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L
        val out = ArrayList<VideoItem>()
        while (cursor.moveToNext()) {
            out += VideoItem(cursor.getLong(id), text(title), long(duration), long(added), text(folder), long(size), long(width).toInt(), long(height).toInt())
        }
        return out
    }
}

/** The small pictures of the videos, decoded off the main thread and kept in memory (32 of them). */
object VideoThumbs {
    private val memory = LruCache<Long, Bitmap>(32)
    private val missing = HashSet<Long>()

    /** Blocking. A picture of the video about [width] pixels wide, or null when there is none (before Android 10 the picture is not asked for). */
    @Synchronized
    fun load(context: Context, id: Long, width: Int): Bitmap? {
        memory.get(id)?.let { return it }
        if (id in missing || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val bitmap = runCatching { context.contentResolver.loadThumbnail(VideoReader.uriOf(id), Size(width, width * 9 / 16), null) }.getOrNull()
        if (bitmap == null) missing += id else memory.put(id, bitmap)
        return bitmap
    }

    fun trim() = memory.evictAll()
}
