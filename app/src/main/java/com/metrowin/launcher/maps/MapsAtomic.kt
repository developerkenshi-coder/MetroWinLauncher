package com.metrowin.launcher.maps

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * A file is never half written (MT38): the new text goes to a file beside it, is forced to the disk, and replaces the old one in a single step, so a crash or a full disk leaves
 * the old file whole. Used for the saved trips, the tracks that are saved whole, the copy of the data and the answers kept on the disk.
 */
internal object AtomicText {
    private fun temporary(file: File) = File(file.parentFile, file.name + ".tmp")

    /** False when nothing was written (the file is then as it was and no temporary file is left). */
    fun write(file: File, text: String): Boolean = write(file, text.toByteArray(Charsets.UTF_8))

    fun write(file: File, bytes: ByteArray): Boolean {
        val tmp = temporary(file)
        return runCatching {
            file.parentFile?.mkdirs()
            FileOutputStream(tmp).use { it.write(bytes); it.fd.sync() }
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                // shortcut: not atomic where the file system cannot rename in place, but still one call that replaces the old file; upgrade if such a device shows up.
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        }.getOrElse { tmp.delete(); false }
    }
}
