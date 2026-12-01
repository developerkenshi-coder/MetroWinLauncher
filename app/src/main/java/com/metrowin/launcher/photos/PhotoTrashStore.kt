package com.metrowin.launcher.photos

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import com.metrowin.launcher.data.AtomicEncryptedFile
import com.metrowin.launcher.notes.NoteCrypt
import java.io.File
import java.util.UUID
import kotlin.concurrent.thread

/** Writes the text as it is: the index of the trash holds only names and dates, and the pictures beside it are the pictures themselves, as they were. */
internal object PlainText : NoteCrypt {
    override fun encrypt(plain: String) = plain
    override fun decrypt(text: String): String? = text
}

/**
 * The trash of the hub. A picture that is deleted from the hub is first copied whole into a folder of the app (a file for each, and an index), and only then
 * does the hub ask Android to delete the original. So at every moment the picture is somewhere: before the copy is done, only in the gallery (a copy cut short is
 * a `.tmp` that the next start throws away); between the copy and the delete, in both (the next start finds the original still there and drops the copy, or finds it
 * gone and keeps the copy); after it, in the trash. After [TrashPolicy.DAYS] days the picture is deleted for good, by a job of Android that runs a day apart and by
 * a look when the hub opens; "empty the trash" and "restore" are done by hand. Everything here is blocking, off the main thread.
 *
 * Why a folder of the app and not the trash of the system (`MediaStore.createTrashRequest`, Android 11 and later): the system trash does not exist before Android 11,
 * its time and its visibility to an app that did not put the picture there are the phone's to decide, and the app cannot promise "30 days" on it. The price is the space
 * of the copy while the picture is in the trash.
 */
class PhotoTrash(private val context: Context) {
    private val dir = File(context.filesDir, "photo_trash").apply { mkdirs() }
    private val index = AtomicEncryptedFile(File(dir, INDEX), PlainText)

    @Synchronized
    fun list(): List<TrashEntry> = if (index.exists()) index.read()?.let(TrashPolicy::decode).orEmpty() else emptyList()

    private fun save(entries: List<TrashEntry>): Boolean = index.write(TrashPolicy.encode(entries))

    private fun bin(entry: TrashEntry) = File(dir, "${entry.id}.bin")

    /** The bytes of a picture of the trash, to show it. */
    fun file(entry: TrashEntry): File = bin(entry)

    /**
     * Copies [photo] into the trash and notes it as waiting for the delete of the original. Null when it could not be done (no room, the picture cannot be read): then
     * nothing is left and the picture must not be deleted.
     */
    fun put(photo: Photo, now: Long = System.currentTimeMillis(), onBytes: (Long) -> Unit = {}): TrashEntry? {
        val entry = TrashEntry(
            UUID.randomUUID().toString().replace("-", ""), photo.name.ifEmpty { "${photo.id}.${if (photo.video) "mp4" else "jpg"}" }, photo.mime, photo.path, photo.volume, photo.takenAt, now,
            photo.bytes, photo.video, photo.width, photo.height, photo.durationMs, PhotoReader.uriOf(photo).toString(), pending = true,
        )
        val part = File(dir, "${entry.id}.bin.tmp")
        val ok = runCatching {
            val copied = context.contentResolver.openInputStream(PhotoReader.uriOf(photo))?.use { input -> part.outputStream().use { PhotoMedia.copy(input, it, onBytes) } } ?: -1L
            copied > 0 && (photo.bytes <= 0 || copied == photo.bytes) && part.renameTo(bin(entry))
        }.getOrDefault(false)
        if (!ok) { part.delete(); bin(entry).delete(); return null }
        // The copy takes as long as the file is big and holds nothing; only the note in the index is made under the lock.
        synchronized(this) { if (!save(list() + entry)) { bin(entry).delete(); return null } }
        return entry
    }

    /** The original is gone: the entries are in the trash for real now. */
    @Synchronized
    fun commit(entries: List<TrashEntry>) {
        val ids = entries.map { it.id }.toSet()
        save(list().map { if (it.id in ids) it.copy(pending = false) else it })
    }

    /** The delete of the originals was refused: the copies are not needed. */
    @Synchronized
    fun cancel(entries: List<TrashEntry>) {
        val ids = entries.map { it.id }.toSet()
        if (save(list().filter { it.id !in ids })) entries.forEach { bin(it).delete() }
    }

    /**
     * Puts [entry] back in the gallery, where it was; the copy is deleted only after the gallery has it whole. Null when it could not be done (the copy stays).
     * An album that listed the picture finds it again by its path.
     */
    fun restore(entry: TrashEntry, onBytes: (Long) -> Unit = {}): Uri? {
        val source = bin(entry)
        if (!source.exists()) { synchronized(this) { save(list().filter { it.id != entry.id }) }; return null }
        val uri = PhotoMedia.insert(context, entry.name, entry.mime, entry.path, entry.takenAt, entry.video) { out -> source.inputStream().use { PhotoMedia.copy(it, out, onBytes) } } ?: return null
        synchronized(this) { if (save(list().filter { it.id != entry.id })) source.delete() }
        return uri
    }

    /** A file of a backup into the trash, under its own number; nothing changes when that number is in the trash already. False when it could not be kept. */
    fun adopt(entry: TrashEntry, data: java.io.InputStream): Boolean {
        if (!PhotoBackup.validId(entry.id)) return false
        if (synchronized(this) { list().any { it.id == entry.id } }) return true
        val part = File(dir, "${entry.id}.bin.tmp")
        val ok = runCatching { part.outputStream().use { PhotoMedia.copy(data, it) } > 0 && part.renameTo(bin(entry)) }.getOrDefault(false)
        if (!ok) { part.delete(); bin(entry).delete(); return false }
        synchronized(this) { if (!save(list() + entry.copy(pending = false))) { bin(entry).delete(); return false } }
        return true
    }

    /** Deletes [entries] for good. */
    @Synchronized
    fun delete(entries: List<TrashEntry>) {
        val ids = entries.map { it.id }.toSet()
        if (save(list().filter { it.id !in ids })) entries.forEach { bin(it).delete() }
    }

    /** What is past its month goes; returns how many. */
    @Synchronized
    fun purge(now: Long = System.currentTimeMillis()): Int {
        val old = TrashPolicy.expired(list(), now)
        if (old.isNotEmpty()) delete(old)
        return old.size
    }

    /**
     * The look at a start: copies of pictures that are still where they were are dropped, the others are real entries; entries whose file is missing are forgotten; files that
     * no entry owns (and are not being written, so an hour old) are thrown away.
     */
    @Synchronized
    fun settle(now: Long = System.currentTimeMillis()) {
        val entries = list()
        val settled = TrashPolicy.settle(entries) { runCatching { PhotoMedia.exists(context, Uri.parse(it.source)) }.getOrDefault(false) }
        val kept = settled.kept.filter { bin(it).exists() }
        if (kept != entries && save(kept)) settled.dropped.forEach { bin(it).delete() }
        TrashPolicy.stray(dir.list().orEmpty().toList(), kept, INDEX).forEach { name -> File(dir, name).takeIf { now - it.lastModified() > HOUR } ?.delete() }
    }

    companion object {
        private const val INDEX = "index.json"
        private const val HOUR = 3_600_000L
        private const val JOB_ID = 7351

        /** Plans the daily purge; asking again when it is planned already changes nothing. */
        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(JOB_ID) != null) return
            runCatching {
                scheduler.schedule(JobInfo.Builder(JOB_ID, ComponentName(context, PhotoTrashJob::class.java)).setPeriodic(24 * 3_600_000L).setRequiresBatteryNotLow(true).setPersisted(true).build())
            }
        }
    }
}

/** The purge of the trash of the photo hub, once a day. */
class PhotoTrashJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "photo-trash-purge") {
            runCatching { PhotoTrash(applicationContext).purge() }
            runCatching { PhotoTrashNotice.run(applicationContext) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true
}

/** The notice, once for each picture, of what the trash is about to delete (three days before): a quiet notification that opens the hub. */
object PhotoTrashNotice {
    private const val CHANNEL = "photo_trash"
    private const val ID = 0x5054

    fun run(context: Context, now: Long = System.currentTimeMillis()) {
        if (!context.getSharedPreferences(PhotoPrefs.FILE, Context.MODE_PRIVATE).getBoolean(PhotoOption.TrashNotice.key, true)) return
        if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val seen = context.getSharedPreferences("photo_trash_notice", Context.MODE_PRIVATE)
        val told = seen.getStringSet("told", emptySet()).orEmpty()
        val soon = TrashPolicy.expiring(PhotoTrash(context).list(), now)
        val fresh = soon.filter { it.id !in told }
        // What is gone from the trash is forgotten here too.
        seen.edit().putStringSet("told", (told + fresh.map { it.id }).intersect(PhotoTrash(context).list().map { it.id }.toSet())).apply()
        if (fresh.isEmpty()) return
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        manager.createNotificationChannel(android.app.NotificationChannel(CHANNEL, context.getString(com.metrowin.launcher.R.string.hf_trash_channel), android.app.NotificationManager.IMPORTANCE_LOW))
        val open = android.app.PendingIntent.getActivity(context, 0, android.content.Intent(context, PhotosActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
        val days = soon.minOf { TrashPolicy.daysLeft(it, now) }.coerceAtLeast(1)
        manager.notify(
            ID,
            androidx.core.app.NotificationCompat.Builder(context, CHANNEL).setSmallIcon(com.metrowin.launcher.R.drawable.ic_stat_metro)
                .setContentTitle(context.resources.getQuantityString(com.metrowin.launcher.R.plurals.hf_trash_notice, soon.size, soon.size, days))
                .setContentIntent(open).setAutoCancel(true).build(),
        )
    }
}
