package com.metrowin.launcher.photos

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.data.AtomicEncryptedFile
import com.metrowin.launcher.notes.KeystoreCrypt
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/** One file in the vault: the name, the type and the moment it had in the gallery, so it can be put back as it was. The file itself is `[id].enc`. */
data class VaultEntry(
    val id: String,
    val name: String,
    val mime: String,
    val path: String,
    val takenAt: Long,
    val addedAt: Long,
    val bytes: Long,
    val video: Boolean,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0,
)

object VaultCodec {
    fun encode(entries: List<VaultEntry>): String = JSONArray(
        entries.map {
            JSONObject().put("id", it.id).put("name", it.name).put("mime", it.mime).put("path", it.path).put("taken", it.takenAt).put("added", it.addedAt)
                .put("bytes", it.bytes).put("video", it.video).put("w", it.width).put("h", it.height).put("dur", it.durationMs)
        },
    ).toString()

    fun decode(text: String): List<VaultEntry>? = runCatching {
        val list = JSONArray(text)
        (0 until list.length()).map { i ->
            val o = list.getJSONObject(i)
            VaultEntry(o.getString("id"), o.optString("name"), o.optString("mime"), o.optString("path"), o.optLong("taken"), o.optLong("added"), o.optLong("bytes"), o.optBoolean("video"), o.optInt("w"), o.optInt("h"), o.optLong("dur"))
        }
    }.getOrNull()
}

/**
 * The private zone of the hub: files sealed with AES-256-GCM ([VaultCrypt]) in a folder of the app, listed in an index that is sealed too. The key is 32 random bytes made
 * once, kept in a file that the Android Keystore key of the app seals (the same one the notes and the mail passwords use). That key does not need the lock screen to be used
 * and does not die when the lock screen is changed or removed (a key tied to the lock screen would, and the vault with it): the lock screen is asked of the person at the door
 * ([VaultAuth]), not of the key. If the key cannot be read (the phone was restored from a backup, the Keystore was wiped) the vault says so and touches nothing: the sealed files and
 * the key file stay as they are, for the day the key is back; a new key is never made over an old one. Blocking, off the main thread.
 */
class PhotoVault(private val context: Context) {
    private val dir = File(context.filesDir, "photo_vault").apply { mkdirs() }
    private val keyFile = AtomicEncryptedFile(File(dir, "key.dat"), KeystoreCrypt)

    /** What opening the vault found. */
    sealed interface State {
        /** The key is there and the index was read ([entries] may be empty). */
        class Ready(internal val key: SecretKey, val entries: List<VaultEntry>) : State

        /** The key or the index cannot be read; the files are kept as they are. */
        object Lost : State

        /** The Keystore cannot make a key now (nothing was written). */
        object Unavailable : State
    }

    fun fileOf(entry: VaultEntry) = File(dir, "${entry.id}.enc")

    private fun indexFile(key: SecretKey) = AtomicEncryptedFile(File(dir, "index.dat"), VaultCrypt.Text(key))

    @Synchronized
    fun open(): State {
        val key: SecretKey = if (keyFile.exists()) {
            val text = keyFile.read() ?: return State.Lost
            val bytes = runCatching { Base64.decode(text, Base64.NO_WRAP) }.getOrNull()?.takeIf { it.size == 32 } ?: return State.Lost
            SecretKeySpec(bytes, "AES")
        } else {
            // Without a key file and with sealed files about, this is no new vault: the key is lost, and a new one would hide them for good.
            if (dir.list { _, n -> n.endsWith(".enc") }.orEmpty().isNotEmpty()) return State.Lost
            val bytes = ByteArray(32).also(SecureRandom()::nextBytes)
            if (!keyFile.write(Base64.encodeToString(bytes, Base64.NO_WRAP))) return State.Unavailable
            SecretKeySpec(bytes, "AES")
        }
        val index = indexFile(key)
        if (!index.exists()) return State.Ready(key, emptyList())
        val entries = index.read()?.let(VaultCodec::decode) ?: return State.Lost
        return State.Ready(key, entries)
    }

    /**
     * Seals the picture at [uri] into the vault and checks that the sealed file opens whole before it is noted in the index. The caller deletes the original only after this
     * returns an entry. Null when it could not be done; nothing is left then.
     */
    fun add(state: State.Ready, photo: Photo, now: Long = System.currentTimeMillis(), onBytes: (Long) -> Unit = {}): VaultEntry? {
        val entry = VaultEntry(
            UUID.randomUUID().toString().replace("-", ""), photo.name.ifEmpty { "${photo.id}.${if (photo.video) "mp4" else "jpg"}" }, photo.mime, photo.path, photo.takenAt, now,
            photo.bytes, photo.video, photo.width, photo.height, photo.durationMs,
        )
        return seal(state, entry, { context.contentResolver.openInputStream(PhotoReader.uriOf(photo)) }, photo.bytes, onBytes)
    }

    /**
     * Seals a file the camera wrote for the vault (never in the gallery) and checks it opens; the caller deletes the file after. Null when it could not be done; nothing is left then.
     */
    fun addFile(state: State.Ready, file: File, mime: String, video: Boolean, now: Long = System.currentTimeMillis(), onBytes: (Long) -> Unit = {}): VaultEntry? {
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date(now))
        val name = (if (video) "VID_" else "IMG_") + stamp + if (video) ".mp4" else ".jpg"
        val entry = VaultEntry(UUID.randomUUID().toString().replace("-", ""), name, mime, PhotoMedia.defaultPath(video), now, now, file.length(), video)
        return seal(state, entry, { file.inputStream() }, file.length(), onBytes)
    }

    private fun seal(state: State.Ready, entry: VaultEntry, source: () -> InputStream?, expected: Long, onBytes: (Long) -> Unit): VaultEntry? {
        val file = fileOf(entry)
        val part = File(dir, "${entry.id}.enc.tmp")
        val ok = runCatching {
            val plain = source()?.use { input -> part.outputStream().buffered().use { VaultCrypt.encrypt(state.key, CountingInput(input, onBytes), it) } } ?: -1L
            plain > 0 && (expected <= 0 || plain == expected) && part.inputStream().buffered().use { VaultCrypt.verify(state.key, CountingInput(it, onBytes)) } && part.renameTo(file)
        }.getOrDefault(false)
        if (!ok) { part.delete(); file.delete(); return null }
        synchronized(this) { if (!indexFile(state.key).write(VaultCodec.encode(entries(state) + entry))) { file.delete(); return null } }
        return entry
    }

    /** Whether the vault has anything to lose: a key or a sealed file is there. */
    fun exists(): Boolean = keyFile.exists() || dir.list { _, n -> n.endsWith(".enc") }.orEmpty().isNotEmpty()

    /** A file of a backup, in the clear, sealed with the key of this vault under its own number; nothing changes when that number is in the vault already. False when it could not be kept. */
    fun adopt(state: State.Ready, entry: VaultEntry, plain: InputStream): Boolean {
        if (!PhotoBackup.validId(entry.id)) return false
        if (synchronized(this) { entries(state).any { it.id == entry.id } }) return true
        val file = fileOf(entry)
        val part = File(dir, "${entry.id}.enc.tmp")
        val ok = runCatching {
            part.outputStream().buffered().use { VaultCrypt.encrypt(state.key, plain, it) } > 0 || entry.bytes == 0L
        }.getOrDefault(false) && runCatching { part.inputStream().buffered().use { VaultCrypt.verify(state.key, it) } && part.renameTo(file) }.getOrDefault(false)
        if (!ok) { part.delete(); file.delete(); return false }
        synchronized(this) { if (!indexFile(state.key).write(VaultCodec.encode(entries(state) + entry))) { file.delete(); return false } }
        return true
    }

    /** The list after [add]: read again, so the screen shows what is on disk. */
    @Synchronized
    fun entries(state: State.Ready): List<VaultEntry> = indexFile(state.key).read()?.let(VaultCodec::decode).orEmpty()

    fun stream(state: State.Ready, entry: VaultEntry): InputStream = VaultCrypt.decrypt(state.key, fileOf(entry).inputStream().buffered())

    /** A small picture of [entry] (its longest side about [px]), made in memory from the sealed file; null for a video or a file that does not open. */
    fun thumb(state: State.Ready, entry: VaultEntry, px: Int): Bitmap? {
        if (entry.video) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            stream(state, entry).use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
            stream(state, entry).use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        }.getOrNull()
    }

    /** Puts [entry] back in the gallery where it was and removes it from the vault, in that order. */
    fun restore(state: State.Ready, entry: VaultEntry, onBytes: (Long) -> Unit = {}): Uri? {
        val uri = PhotoMedia.insert(context, entry.name, entry.mime, entry.path, entry.takenAt, entry.video) { out -> stream(state, entry).use { PhotoMedia.copy(it, out, onBytes) } } ?: return null
        synchronized(this) { if (indexFile(state.key).write(VaultCodec.encode(entries(state).filter { it.id != entry.id }))) fileOf(entry).delete() }
        return uri
    }

    /** Deletes [entry] for good. */
    @Synchronized
    fun delete(state: State.Ready, entry: VaultEntry): Boolean {
        if (!indexFile(state.key).write(VaultCodec.encode(entries(state).filter { it.id != entry.id }))) return false
        fileOf(entry).delete()
        return true
    }

    /** Throws away half-written files left by a start that was cut short. */
    @Synchronized
    fun clean(now: Long = System.currentTimeMillis()) {
        dir.listFiles { f -> f.name.endsWith(".tmp") && now - f.lastModified() > 3_600_000L }?.forEach { it.delete() }
    }
}

/**
 * What stands at the door of the vault: the credential of the phone (PIN, pattern, password) or its biometrics. From Android 11 the platform dialog takes both in one
 * (`BiometricPrompt` with the strong biometric or the credential); on Android 10 the same dialog with the credential allowed; before that only the screen of the lock
 * screen can ask ([KeyguardManager.createConfirmDeviceCredentialIntent]). A phone with no lock screen gives no answer at all: the vault stays shut, it is never open to everyone.
 */
object VaultAuth {
    fun available(context: Context): Boolean = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    /**
     * Asks the person. [onResult] gets true only when they proved themselves. Before Android 10 [legacy] is used to start the screen of the lock screen; what it returns must be
     * given to [legacyResult].
     */
    @Suppress("DEPRECATION")
    fun authenticate(activity: Activity, title: String, subtitle: String, legacy: (Intent) -> Unit, onResult: (Boolean) -> Unit) {
        if (!available(activity)) return onResult(false)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val intent = activity.getSystemService(KeyguardManager::class.java).createConfirmDeviceCredentialIntent(title, subtitle)
            if (intent == null) onResult(false) else { pending = onResult; legacy(intent) }
            return
        }
        val builder = BiometricPrompt.Builder(activity).setTitle(title).setSubtitle(subtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        else builder.setDeviceCredentialAllowed(true)
        var answered = false
        fun answer(ok: Boolean) { if (!answered) { answered = true; onResult(ok) } }
        runCatching {
            builder.build().authenticate(
                CancellationSignal(), activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = answer(true)
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = answer(false)
                },
            )
        }.onFailure { answer(false) }
    }

    private var pending: ((Boolean) -> Unit)? = null

    /** The answer of the lock screen that [authenticate] started before Android 10. */
    fun legacyResult(ok: Boolean) {
        pending?.invoke(ok)
        pending = null
    }
}

/** Whether the vault is open: it shuts when the screen turns off or the hub leaves the screen. Kept in the activity, which shuts it. */
class VaultSession {
    var state by mutableStateOf<PhotoVault.State.Ready?>(null)
        private set


    val open get() = state != null

    fun unlock(ready: PhotoVault.State.Ready) { state = ready }

    fun lock() {
        state = null
        VaultShots.clear()
    }
}

/** The small pictures of the vault, kept in memory only and thrown away when it shuts. */
object VaultShots {
    private val cache = HashMap<String, Bitmap>()

    @Synchronized fun get(id: String): Bitmap? = cache[id]

    @Synchronized fun put(id: String, bitmap: Bitmap) { cache[id] = bitmap }

    @Synchronized fun clear() = cache.clear()
}
