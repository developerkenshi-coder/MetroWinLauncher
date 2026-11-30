package com.metrowin.launcher.photos

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import com.metrowin.launcher.data.logged

/** Reads the pictures of the phone from MediaStore (read only here; deleting and marking go through the system dialogs). Needs the permission to read images; without it the list is empty. */
object PhotoReader {
    /** The most pictures read at once: a phone with a hundred thousand of them must not make the page wait. The rest is read a page at a time ([read] with an offset). */
    const val LIMIT = 3000

    private val images: Uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    private val videos: Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    fun uriOf(id: Long): Uri = ContentUris.withAppendedId(images, id)

    /** The address of a picture or of a video. */
    fun uriOf(photo: Photo): Uri = ContentUris.withAppendedId(if (photo.video) videos else images, photo.id)

    private fun projection(video: Boolean) = buildList {
        add(MediaStore.Images.Media._ID)
        add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
        add(MediaStore.Images.Media.DATE_TAKEN)
        add(MediaStore.Images.Media.DATE_ADDED)
        add(MediaStore.Images.Media.DATE_MODIFIED)
        add(MediaStore.Images.Media.WIDTH)
        add(MediaStore.Images.Media.HEIGHT)
        add(MediaStore.Images.Media.SIZE)
        add(MediaStore.Images.Media.MIME_TYPE)
        add(MediaStore.Images.Media.BUCKET_ID)
        add(MediaStore.Images.Media.DISPLAY_NAME)
        if (video) add(MediaStore.Video.Media.DURATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(MediaStore.MediaColumns.VOLUME_NAME)
            add(MediaStore.MediaColumns.RELATIVE_PATH)
            add(MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
        }
        // Favourites exist from Android 11.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) add(MediaStore.MediaColumns.IS_FAVORITE)
    }.toTypedArray()

    /**
     * Blocking, off the main thread. The pictures and videos added last first, at most [limit] of them after the first [offset]; the caller sorts them by the day taken.
     * Videos need the permission to read videos (a phone that did not give it simply has none).
     */
    fun read(context: Context, limit: Int = LIMIT, offset: Int = 0): List<Photo> {
        val both = query(context, images, false, limit + offset) + query(context, videos, true, limit + offset)
        return both.sortedByDescending { it.takenAt }.drop(offset).take(limit)
    }

    private fun query(context: Context, uri: Uri, video: Boolean, limit: Int): List<Photo> = runCatching {
        // The limit goes in the query arguments: a "LIMIT" in the sort order is refused by Android 10 and later.
        val args = Bundle().apply {
            putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
            putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaStore.Images.Media.DATE_ADDED} DESC")
        }
        context.contentResolver.query(uri, projection(video), args, null)?.use { parse(it, video) }.orEmpty()
    }.logged("photos.read", withMessage = false).getOrDefault(emptyList())

    /** The rows of [cursor] as pictures; a column that is missing is read as empty. The date taken falls back to the date added (in seconds). */
    fun parse(cursor: Cursor, video: Boolean = false): List<Photo> {
        val id = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        val album = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
        val taken = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
        val added = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
        val favorite = cursor.getColumnIndex(MediaStore.MediaColumns.IS_FAVORITE)
        val modified = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
        val width = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
        val height = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
        val size = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
        val mime = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
        val volume = cursor.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
        val bucket = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
        val file = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
        val duration = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
        val path = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
        val owner = cursor.getColumnIndex(MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
        val out = ArrayList<Photo>()
        while (cursor.moveToNext()) {
            val takenAt = taken.takeIf { it >= 0 }?.let(cursor::getLong)?.takeIf { it > 0 }
                ?: added.takeIf { it >= 0 }?.let { cursor.getLong(it) * 1000 } ?: 0L
            out += Photo(
                id = cursor.getLong(id),
                album = album.takeIf { it >= 0 }?.let(cursor::getString).orEmpty(),
                takenAt = takenAt,
                favorite = favorite >= 0 && cursor.getInt(favorite) == 1,
                volume = volume.takeIf { it >= 0 }?.let(cursor::getString).orEmpty(),
                width = width.takeIf { it >= 0 }?.let(cursor::getInt) ?: 0,
                height = height.takeIf { it >= 0 }?.let(cursor::getInt) ?: 0,
                bytes = size.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                mime = mime.takeIf { it >= 0 }?.let(cursor::getString).orEmpty(),
                modified = modified.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                video = video,
                durationMs = if (video) duration.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L else 0L,
                bucketId = bucket.takeIf { it >= 0 }?.let(cursor::getLong) ?: 0L,
                path = path.takeIf { it >= 0 }?.let(cursor::getString).orEmpty(),
                name = file.takeIf { it >= 0 }?.let(cursor::getString).orEmpty(),
                owner = owner.takeIf { it >= 0 }?.let(cursor::getString).orEmpty(),
            )
        }
        return out
    }
}
