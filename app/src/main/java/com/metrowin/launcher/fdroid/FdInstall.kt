package com.metrowin.launcher.fdroid

import androidx.core.content.pm.PackageInfoCompat

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import com.metrowin.launcher.R
import java.io.File
import java.security.MessageDigest

/** What Android says of an APK and of the apps on the phone, for the checks of F149, F150, F158, F195 to F198. */
object FdInstall {
    @Suppress("DEPRECATION")
    private fun flags() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    /** The SHA-256 (hex) of every certificate the package is signed with, past ones of a rotated key included. */
    @Suppress("DEPRECATION")
    fun signersOf(info: PackageInfo?): Set<String> {
        info ?: return emptySet()
        val certs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.let { (if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory)?.toList() } else info.signatures?.toList()
        return certs.orEmpty().map { FdNet.hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) }.toSet()
    }

    fun installed(context: Context, id: String): PackageInfo? = runCatching { context.packageManager.getPackageInfo(id, flags()) }.getOrNull()

    /** The app has a service that Android runs as an accessibility service (F317): it can read the screen. */
    fun accessibility(context: Context, id: String): Boolean = runCatching {
        context.packageManager.getPackageInfo(id, PackageManager.GET_SERVICES).services?.any { it.permission == "android.permission.BIND_ACCESSIBILITY_SERVICE" } == true
    }.getOrDefault(false)

    /** The file read as Android reads it; null when it is not an APK it can understand. */
    fun archive(context: Context, file: File): FdArchive? = runCatching {
        val info = context.packageManager.getPackageArchiveInfo(file.path, flags() or PackageManager.GET_PERMISSIONS) ?: return null
        FdArchive(info.packageName, PackageInfoCompat.getLongVersionCode(info), signersOf(info), info.requestedPermissions?.toSet().orEmpty())
    }.getOrNull()

    /** Who put the app on the phone: the package of the installer, or null (a file, `adb`), and when. */
    fun source(context: Context, id: String): Pair<String?, Long>? = runCatching {
        val pm = context.packageManager
        val from = if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(id).let { it.installingPackageName ?: it.initiatingPackageName } else @Suppress("DEPRECATION") pm.getInstallerPackageName(id)
        from to pm.getPackageInfo(id, 0).firstInstallTime
    }.getOrNull()

    /** Who installed the app, as a name to show: the label of the installer app, or null for a file or `adb`. */
    fun sourceName(context: Context, installer: String?): String? {
        if (installer == null || installer.contains("packageinstaller") || installer == "com.android.shell") return null
        return runCatching { context.packageManager.getApplicationInfo(installer, 0).loadLabel(context.packageManager).toString() }.getOrDefault(installer)
    }

    /** When the app was last used (0 for never) and the space it takes, in bytes; each null when Android does not say (no usage access, F177). */
    fun usage(context: Context, id: String): Pair<Long?, Long?> {
        val now = System.currentTimeMillis()
        val last = runCatching {
            context.getSystemService(android.app.usage.UsageStatsManager::class.java).queryAndAggregateUsageStats(now - 90 * 86_400_000L, now).let { m -> if (m.isNullOrEmpty()) null else m[id]?.lastTimeUsed ?: 0L }
        }.getOrNull()
        val bytes = runCatching {
            context.getSystemService(android.app.usage.StorageStatsManager::class.java).queryStatsForPackage(android.os.storage.StorageManager.UUID_DEFAULT, id, android.os.Process.myUserHandle())
                .let { it.appBytes + it.dataBytes + it.cacheBytes }
        }.getOrNull()
        return last to bytes
    }

    /** When each app was last used in the last 90 days (0 for none), or null when Android gives no log: the usage access is not granted (F354, F355). */
    fun usageAll(context: Context): Map<String, Long>? = runCatching {
        val now = System.currentTimeMillis()
        context.getSystemService(android.app.usage.UsageStatsManager::class.java).queryAndAggregateUsageStats(now - 90 * 86_400_000L, now).takeIf { it.isNotEmpty() }?.mapValues { it.value.lastTimeUsed }
    }.getOrNull()

    /** The space the app takes, or null (F356). */
    fun sizeOf(context: Context, id: String): Long? = runCatching {
        context.getSystemService(android.app.usage.StorageStatsManager::class.java).queryStatsForPackage(android.os.storage.StorageManager.UUID_DEFAULT, id, android.os.Process.myUserHandle()).let { it.appBytes + it.dataBytes + it.cacheBytes }
    }.getOrNull()

    /** The space of the code of the app alone (no data, no cache), or null (FD12). */
    fun appBytes(context: Context, id: String): Long? = runCatching {
        context.getSystemService(android.app.usage.StorageStatsManager::class.java).queryStatsForPackage(android.os.storage.StorageManager.UUID_DEFAULT, id, android.os.Process.myUserHandle()).appBytes
    }.getOrNull()

    /** The app was on screen in the last ten minutes and not put away since: installing over it closes it (F212, F271). False when Android gives no usage log (no usage access). */
    fun inUse(context: Context, id: String): Boolean = runCatching {
        val now = System.currentTimeMillis()
        val events = context.getSystemService(android.app.usage.UsageStatsManager::class.java).queryEvents(now - 600_000L, now)
        val e = android.app.usage.UsageEvents.Event()
        var on = false
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.packageName != id) continue
            when (e.eventType) {
                android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED -> on = true
                android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED, android.app.usage.UsageEvents.Event.ACTIVITY_STOPPED -> on = false
            }
        }
        on
    }.getOrDefault(false)

    /** The reasons of a refused file: a retry would give the same answer (F195 to F197). */
    val refused = setOf(R.string.fd_v_unreadable, R.string.fd_v_package, R.string.fd_v_version, R.string.fd_v_signature, R.string.fd_v_older)

    /** The text for each way an install can end badly, with what to do about it (F176). */
    @StringRes
    fun failureRes(status: Int): Int = when (status) {
        android.content.pm.PackageInstaller.STATUS_FAILURE_STORAGE -> R.string.fd_fail_storage
        android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT -> R.string.fd_fail_conflict
        android.content.pm.PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> R.string.fd_fail_incompatible
        android.content.pm.PackageInstaller.STATUS_FAILURE_INVALID -> R.string.fd_fail_invalid
        android.content.pm.PackageInstaller.STATUS_FAILURE_BLOCKED -> R.string.fd_fail_blocked
        android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED -> R.string.fd_fail_aborted
        android.content.pm.PackageInstaller.STATUS_FAILURE_TIMEOUT -> R.string.fd_fail_timeout
        else -> R.string.fd_install_failed
    }

    /** The words for a refused APK (F195 to F197). */
    @StringRes
    fun verdictRes(v: FdVerdict): Int = when (v) {
        FdVerdict.Unreadable -> R.string.fd_v_unreadable
        FdVerdict.WrongPackage -> R.string.fd_v_package
        FdVerdict.WrongVersion -> R.string.fd_v_version
        FdVerdict.SignatureMismatch -> R.string.fd_v_signature
        FdVerdict.Older -> R.string.fd_v_older
        FdVerdict.Ok -> R.string.fd_dl_ok
    }
}
