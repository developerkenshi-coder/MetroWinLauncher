package com.metrowin.launcher.photos

import com.metrowin.launcher.data.SyncCrypto
import com.metrowin.launcher.data.readAtMost
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * A backup of what the hub keeps that is too big for the backup of the launcher (a vault of videos is gigabytes): the trash and the vault, in one `.zip` the user saves where they want.
 * The trash goes as it is (those were ordinary pictures). The vault goes as it is too, still sealed: its files are copied untouched, its index is sealed, and its key is sealed with a
 * passphrase the user chooses ([SyncCrypto], the way the sync files of the launcher are), so a backup opens on another phone, where the Keystore key of this one does not exist. Restoring
 * seals the files again with the key of the phone they come to. Nothing is read twice and nothing is held whole in memory.
 */
object PhotoBackup {
    const val FORMAT = "metrowin-photos"
    const val VERSION = 1
    const val MANIFEST = "photos-backup.json"
    private const val MAX_MANIFEST = 20 * 1024 * 1024

    /** The ids the stores make (32 hex digits): the only names a file of a backup may take. */
    internal fun validId(id: String) = id.length == 32 && id.all { it in '0'..'9' || it in 'a'..'f' }

    /** What goes in a backup: the entries and where their files are. [vaultKey] is null when the vault is empty or was not opened. */
    class Source(
        val trash: List<TrashEntry>, val trashFile: (TrashEntry) -> File,
        val vault: List<VaultEntry>, val vaultFile: (VaultEntry) -> File, val vaultKey: SecretKey?,
    ) {
        val files get() = trash.size + vault.size
        val bytes get() = trash.sumOf { trashFile(it).length() } + vault.sumOf { vaultFile(it).length() }
    }

    /** Writes the backup; [onBytes] hears each piece of the files as it goes. Returns what went in as (trash, vault). */
    fun write(source: Source, passphrase: String, out: OutputStream, exportedAt: Long, onBytes: (Long) -> Unit = {}, iterations: Int = SyncCrypto.ITERATIONS): Pair<Int, Int> {
        val key = source.vaultKey?.takeIf { source.vault.isNotEmpty() }
        val manifest = JSONObject().put("format", FORMAT).put("version", VERSION).put("exportedAt", exportedAt)
            .put("trash", JSONArray(TrashPolicy.encode(source.trash)))
        if (key != null) {
            manifest.put("vaultKey", Base64.getEncoder().encodeToString(SyncCrypto.encrypt(key.encoded, passphrase, iterations)))
            manifest.put("vaultIndex", VaultCrypt.seal(key, VaultCodec.encode(source.vault)))
        }
        var trash = 0
        var vault = 0
        ZipOutputStream(out).use { zip ->
            // The files are pictures and sealed bytes: they do not shrink, so they are stored.
            zip.setLevel(Deflater.NO_COMPRESSION)
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(manifest.toString().toByteArray())
            zip.closeEntry()
            source.trash.forEach { entry ->
                val file = source.trashFile(entry).takeIf { it.isFile } ?: return@forEach
                zip.putNextEntry(ZipEntry("trash/${entry.id}.bin"))
                file.inputStream().use { PhotoMedia.copy(it, zip, onBytes) }
                zip.closeEntry()
                trash++
            }
            if (key != null) source.vault.forEach { entry ->
                val file = source.vaultFile(entry).takeIf { it.isFile } ?: return@forEach
                zip.putNextEntry(ZipEntry("vault/${entry.id}.enc"))
                file.inputStream().use { PhotoMedia.copy(it, zip, onBytes) }
                zip.closeEntry()
                vault++
            }
        }
        return trash to vault
    }

    /** What a backup holds, read from its first entry only. */
    class Peek(val trash: Int, val vault: Int)

    fun peek(input: InputStream): Peek? = runCatching {
        ZipInputStream(input).use { zip ->
            val entry = zip.nextEntry
            if (entry?.name != MANIFEST) return null
            val json = JSONObject(String(zip.readAtMost(MAX_MANIFEST) ?: return null))
            if (json.optString("format") != FORMAT || json.optInt("version", Int.MAX_VALUE) > VERSION) return null
            val trash = json.optJSONArray("trash")?.length() ?: 0
            val vault = json.optString("vaultIndex").takeIf { it.isNotEmpty() } != null
            // The number of files of the vault is in the index, which only the key opens: any is enough to know the vault is there.
            Peek(trash, if (vault) 1 else 0)
        }
    }.getOrNull()

    /** Where a restored file goes. Each returns whether the file was taken (an entry that is there already is a success that changes nothing). */
    interface Sink {
        fun trash(entry: TrashEntry, data: InputStream): Boolean

        /** The key of the vault of this phone, opened; null when it is not (then the vault of the backup is skipped). */
        fun vaultKey(): SecretKey?

        fun vault(entry: VaultEntry, plain: InputStream): Boolean
    }

    sealed interface Result {
        class Done(val trash: Int, val vault: Int, val failed: Int) : Result
        data object WrongPassphrase : Result
        data object NotABackup : Result
    }

    /** Puts the backup in [input] back through [sink]; the vault only with the right [passphrase]. */
    fun read(input: InputStream, passphrase: String, sink: Sink, onBytes: (Long) -> Unit = {}): Result {
        var trash = 0
        var vault = 0
        var failed = 0
        ZipInputStream(input).use { zip ->
            val first = zip.nextEntry
            if (first?.name != MANIFEST) return Result.NotABackup
            val json = runCatching { JSONObject(String(zip.readAtMost(MAX_MANIFEST) ?: return Result.NotABackup)) }.getOrNull() ?: return Result.NotABackup
            if (json.optString("format") != FORMAT || json.optInt("version", Int.MAX_VALUE) > VERSION) return Result.NotABackup
            val trashEntries = TrashPolicy.decode(json.optJSONArray("trash")?.toString() ?: "[]").filter { validId(it.id) }.associateBy { it.id }
            var backupKey: SecretKey? = null
            var vaultEntries = emptyMap<String, VaultEntry>()
            val sealedKey = json.optString("vaultKey")
            if (sealedKey.isNotEmpty()) {
                val raw = runCatching { SyncCrypto.decrypt(Base64.getDecoder().decode(sealedKey), passphrase) }.getOrNull() ?: return Result.WrongPassphrase
                backupKey = SecretKeySpec(raw, "AES")
                vaultEntries = VaultCrypt.open(backupKey, json.optString("vaultIndex"))?.let(VaultCodec::decode).orEmpty().filter { validId(it.id) }.associateBy { it.id }
            }
            // The zip stays open while a file is read: what reads it must not close it.
            val file = object : FilterInputStream(zip) {
                override fun close() = Unit
                override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) onBytes(it.toLong()) }
            }
            val localKey by lazy(LazyThreadSafetyMode.NONE) { sink.vaultKey() }
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                when {
                    name.startsWith("trash/") && name.endsWith(".bin") -> {
                        val e = trashEntries[name.removePrefix("trash/").removeSuffix(".bin")]
                        if (e != null && runCatching { sink.trash(e, file) }.getOrDefault(false)) trash++ else failed++
                    }
                    name.startsWith("vault/") && name.endsWith(".enc") && backupKey != null -> {
                        val e = vaultEntries[name.removePrefix("vault/").removeSuffix(".enc")]
                        if (e == null || localKey == null) failed++
                        else if (runCatching { sink.vault(e, VaultCrypt.decrypt(backupKey, file)) }.getOrDefault(false)) vault++ else failed++
                    }
                }
            }
        }
        return Result.Done(trash, vault, failed)
    }
}
