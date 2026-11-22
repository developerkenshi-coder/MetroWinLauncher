package com.metrowin.launcher.fdroid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File

/**
 * The icons of the catalog: fetched once through [FdNet] (so only from the hosts of the repositories, over the proxy when there is one), kept as
 * files in the cache of the app and decoded at the size they are shown at. The files never take more than the limit the user chose, and the
 * oldest go first (F34). Screenshots are not fetched at all (F24): the index keeps only their addresses.
 */
object FdImages {
    /** The pictures kept in memory weigh at most this much, not so many of them: a few big screenshots must not push every icon out, nor fill the memory (F422, F435). */
    const val MEMORY_BYTES = 12 * 1024 * 1024
    private val memory = object : LruCache<String, Bitmap>(MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    /** The picture already in memory at this size, or null: a list draws it at once, without the fade of one that arrives (FG3). */
    fun peek(url: String, maxPx: Int): Bitmap? = memory.get(url + "#" + maxPx)

    // The colour most of an icon is made of (FG1): worked out once, from a bitmap of 16 pixels, and kept as a number for each icon, so it costs no request.
    private val tones = java.util.concurrent.ConcurrentHashMap<String, Int>()
    @Volatile private var tonesRead = false

    private fun toneKey(url: String) = FdNet.hex(java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray())).take(16)

    private fun tonePrefs(context: Context) = context.getSharedPreferences("fd_tones", Context.MODE_PRIVATE)

    /** The colour of the icon at [url] if it is known already, else null (0 means the icon has no colour of its own). */
    fun toneOf(context: Context, url: String): Int? {
        if (!tonesRead) synchronized(this) { if (!tonesRead) { tonePrefs(context).all.forEach { (k, v) -> (v as? Int)?.let { tones[k] = it } }; tonesRead = true } }
        return tones[toneKey(url)]
    }

    /** Blocking, off the main thread: the colour of [bitmap], the icon at [url]; kept for the next time. */
    fun tone(context: Context, url: String, bitmap: Bitmap): Int {
        toneOf(context, url)?.let { return it }
        val small = Bitmap.createScaledBitmap(bitmap, 16, 16, true)
        val pixels = IntArray(256).also { small.getPixels(it, 0, 16, 0, 0, 16, 16) }
        val tone = FdStyle.dominant(pixels)
        tones[toneKey(url)] = tone
        tonePrefs(context).edit().putInt(toneKey(url), tone).apply()
        return tone
    }

    /** Whether the icons are fetched at all: off, every app is a coloured letter (F453). Set by the screen from the switch. */
    @Volatile var icons = true

    /** The files not used for this long are taken away, whatever the limit of space says (F440). */
    const val MAX_AGE_MS = 7L * 24 * 3_600_000

    @Volatile private var hosts: Set<String> = emptySet()
    @Volatile private var hostsAt = 0L
    @Volatile private var writes = 0

    private fun dir(context: Context) = File(context.cacheDir, "fdroid-images").apply { mkdirs() }

    private fun allowed(context: Context): Set<String> {
        val now = System.currentTimeMillis()
        if (now - hostsAt > 60_000L || hosts.isEmpty()) {
            hosts = FdDb.of(context).repos().flatMap { FdNet.hostsOf(it) }.toSet()
            hostsAt = now
        }
        return hosts
    }

    /** Blocking, off the main thread. The icon at [url] no wider than [maxPx], or null when it cannot be had. */
    fun load(context: Context, url: String, maxPx: Int, maxBytes: Long = MAX_FILE): Bitmap? {
        val key = url + "#" + maxPx
        memory.get(key)?.let { return it }
        val file = File(dir(context), FdNet.hex(java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray())).take(32))
        if (!file.exists() && !fetch(context, url, file, maxBytes)) return null
        file.setLastModified(System.currentTimeMillis())
        val bitmap = decode(file, maxPx) ?: run { file.delete(); return null }
        memory.put(key, bitmap)
        return bitmap
    }

    private fun fetch(context: Context, url: String, target: File, maxBytes: Long): Boolean = runCatching {
        val part = File(target.parentFile, target.name + ".part")
        FdNet.download(listOf(url), allowed(context), FdNet.proxyOf(FdStore(context)), part, null, 0, maxBytes, resume = false)
        // What is kept as a picture has to start like one (F305), and to fit in memory once decoded (F306).
        if (!FdGuard.isPicture(part.inputStream().use { i -> ByteArray(12).also { i.read(it) } })) { part.delete(); return false }
        if (!part.renameTo(target)) { part.delete(); return false }
        if (++writes % 40 == 0) trim(context, FdStore(context).imageMb)
        true
    }.getOrDefault(false)

    private fun decode(file: File, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (!FdGuard.pictureSizeOk(bounds.outWidth, bounds.outHeight)) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Takes away the files not used for [maxAgeMs], then the oldest until what is kept is at most [limitMb] megabytes (F34, F440). */
    fun trim(context: Context, limitMb: Int, maxAgeMs: Long = MAX_AGE_MS, now: Long = System.currentTimeMillis()) {
        val all = dir(context).listFiles().orEmpty().sortedBy { it.lastModified() }
        val (old, files) = all.partition { now - it.lastModified() > maxAgeMs }
        old.forEach { it.delete() }
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= limitMb * 1024L * 1024L) break
            total -= f.length()
            f.delete()
        }
    }

    fun size(context: Context): Long = dir(context).listFiles().orEmpty().sumOf { it.length() }

    fun clear(context: Context) { dir(context).listFiles()?.forEach { it.delete() }; memory.evictAll(); tones.clear(); tonePrefs(context).edit().clear().apply() }

    private const val MAX_FILE = 2L * 1024 * 1024

    /** The most a screenshot or a cover picture may weigh (F131, F132). */
    const val MAX_PICTURE = 6L * 1024 * 1024
}
