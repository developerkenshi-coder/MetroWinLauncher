package com.metrowin.launcher.photos

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * The small pictures of the grids: made by MediaStore (it keeps its own), away from the screen, and kept for the next time. A picture that
 * cannot be read stays a plain square. The cache is counted in bytes (an eighth of the memory of the app, 24 MB at most), keyed by the picture
 * and the moment it was last changed, so an edited picture does not keep its old thumbnail.
 */
object PhotoThumbs {
    private const val SIDE = 256

    private data class Key(val id: Long, val modified: Long, val video: Boolean = false)

    /** A sixth of the memory of the app, at least 16 MB and at most 64 MB: a phone that gives more room keeps more small pictures, so a fast scroll back finds them. */
    internal fun budget(maxMemory: Long): Int = (maxMemory / 6).coerceIn(16L * 1024 * 1024, 64L * 1024 * 1024).toInt()

    /** Only a few thumbnails are made at a time: a fling that goes past a thousand of them must not start a thousand reads. */
    private val decoders = kotlinx.coroutines.sync.Semaphore(4)

    private val cache = object : LruCache<Key, ImageBitmap>(budget(Runtime.getRuntime().maxMemory())) {
        override fun sizeOf(key: Key, value: ImageBitmap): Int = value.width * value.height * 4
    }

    /** The phone is short of memory: half of the cache goes, or all of it at the worst levels. */
    fun trim(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) cache.evictAll()
        else if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) cache.trimToSize(cache.size() / 2)
    }

    @Suppress("DEPRECATION")
    private fun decode(context: Context, key: Key): ImageBitmap? = runCatching {
        val bitmap: Bitmap? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) context.contentResolver.loadThumbnail(PhotoReader.uriOf(Photo(key.id, "", 0, false, video = key.video)), Size(SIDE, SIDE), null)
            else if (key.video) MediaStore.Video.Thumbnails.getThumbnail(context.contentResolver, key.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
            else MediaStore.Images.Thumbnails.getThumbnail(context.contentResolver, key.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
        bitmap?.asImageBitmap()
    }.getOrNull()

    fun cached(photo: Photo): ImageBitmap? = cache.get(Key(photo.id, photo.modified, photo.video))

    @Composable
    fun load(photo: Photo): ImageBitmap? {
        val context = LocalContext.current.applicationContext
        val key = Key(photo.id, photo.modified, photo.video)
        val bitmap by produceState(cache.get(key), key) {
            if (value == null) value = decoders.withPermit { withContext(Dispatchers.IO) { decode(context, key) } }?.also { cache.put(key, it) }
        }
        return bitmap
    }
}
