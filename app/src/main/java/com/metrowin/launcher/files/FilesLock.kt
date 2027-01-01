package com.metrowin.launcher.files

import java.io.File

/** The folder the user chose to guard (see [FilesPrefs.lockedFolder]): what is in it is not listed, found or opened in this app until the phone's lock is proved. */
internal object FilesLock {
    /** The guarded folder and whether the lock was proved, as the screen has them: walks of the storage and the thumbnails read them. */
    @Volatile var folder: String? = null
    @Volatile var open = false

    /** True for what a walk of the storage must not enter. */
    fun shut(target: File): Boolean = !open && guards(folder, target)

    /** Where the guard goes when [from] becomes [to]; null when [from] is neither the guarded folder nor a folder over it. */
    fun moved(locked: String?, from: File, to: File): String? =
        locked?.takeIf { it == from.path || it.startsWith(from.path + File.separator) }?.let { to.path + it.removePrefix(from.path) }

    /** True for the guarded folder itself and everything inside it (compared by real path, so a link does not get round it). */
    fun guards(locked: String?, target: File): Boolean = locked != null && FileOps.isInside(target, File(locked))

    /** True for what must stay out of lists and searches while the folder is shut: the contents, not the folder itself (it is the door). */
    fun hidden(locked: String?, target: File): Boolean = guards(locked, target) && !FileOps.isInside(File(locked!!), target)
}
