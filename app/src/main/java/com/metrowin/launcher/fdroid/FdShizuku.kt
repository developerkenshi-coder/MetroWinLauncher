package com.metrowin.launcher.fdroid

import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import com.metrowin.launcher.R
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.data.ShizukuRadio
import com.metrowin.launcher.data.ShizukuShell
import com.metrowin.launcher.shizukuterminal.PACKAGE_NAME
import com.metrowin.launcher.shizukuterminal.protectedPackages
import com.metrowin.launcher.shizukuterminal.rolePackages
import rikka.shizuku.Shizuku
import java.io.File

/** What the mini app asks Shizuku to do for an app (F216 to F218, F276 to F285). */
enum class FdOp { Install, Uninstall, Freeze, Unfreeze, Grant, Revoke, SetInstaller, Whitelist, ClearCache, ForceStop, Restore }

/** Whether a command may run: the rules of the Terminal (read-only mode, the protected list) apply here too (F287, F289). */
enum class FdGate { Ok, ReadOnly, Protected, Own, BadName }

/** One user of the phone: the owner, a second user or a work profile (F284). */
class FdUser(val id: Int, val name: String)

/** The commands and the rules, as plain data so they are tested without Shizuku: every command is a list of arguments, never a line for a shell. */
object FdShizukuRules {
    /** The oldest Shizuku (its API level) that is known to work (F295). */
    const val MIN_VERSION = 11

    private val PERMISSION = Regex("[A-Za-z0-9_.]+")

    /** What each operation may do to an app that must not be touched (the system, the launcher, the apps that hold a role, F289). */
    private val SAFE_ON_PROTECTED = setOf(FdOp.Install, FdOp.ForceStop, FdOp.Grant, FdOp.Whitelist, FdOp.Unfreeze, FdOp.Restore, FdOp.SetInstaller)
    private val NEVER_ON_OWN = setOf(FdOp.Uninstall, FdOp.Freeze, FdOp.ClearCache, FdOp.ForceStop, FdOp.Revoke)

    fun gate(op: FdOp, pkg: String, readOnly: Boolean, protected: Set<String>, own: String): FdGate = when {
        !PACKAGE_NAME.matches(pkg) -> FdGate.BadName
        readOnly -> FdGate.ReadOnly
        pkg == own && op in NEVER_ON_OWN -> FdGate.Own
        pkg in protected && op !in SAFE_ON_PROTECTED -> FdGate.Protected
        else -> FdGate.Ok
    }

    fun supported(version: Int) = version >= MIN_VERSION

    private fun user(user: Int) = arrayOf("--user", user.toString())

    /** `pm install` reading the APK from the standard input, which the shell may not read from the folder of the app (F217); the installer is set to the launcher (F278). */
    fun install(size: Long, installer: String, user: Int, grant: Boolean, downgrade: Boolean): Array<String> =
        arrayOf("pm", "install", "-r", "-i", installer) + (if (grant) arrayOf("-g") else emptyArray()) + (if (downgrade) arrayOf("-d") else emptyArray()) + user(user) + arrayOf("-S", size.toString())

    fun uninstall(pkg: String, keepData: Boolean, user: Int): Array<String> = arrayOf("pm", "uninstall") + (if (keepData) arrayOf("-k") else emptyArray()) + user(user) + pkg

    fun freeze(pkg: String, user: Int) = arrayOf("pm", "disable-user") + user(user) + pkg

    fun unfreeze(pkg: String, user: Int) = arrayOf("pm", "enable") + user(user) + pkg

    fun permission(pkg: String, permission: String, grant: Boolean, user: Int): Array<String>? =
        if (PERMISSION.matches(permission)) arrayOf("pm", if (grant) "grant" else "revoke") + user(user) + arrayOf(pkg, permission) else null

    fun setInstaller(pkg: String, installer: String) = arrayOf("pm", "set-installer", pkg, installer)

    fun whitelist(pkg: String) = arrayOf("cmd", "deviceidle", "whitelist", "+$pkg")

    /** The cache of one app only: `pm trim-caches` trims every app until a size is free, which is more than was asked (F280). */
    fun clearCache(pkg: String, user: Int) = arrayOf("pm", "clear", "--cache-only") + user(user) + pkg

    fun forceStop(pkg: String) = arrayOf("am", "force-stop", pkg)

    fun restore(pkg: String, user: Int) = arrayOf("cmd", "package", "install-existing") + user(user) + pkg

    fun listUsers() = arrayOf("pm", "list", "users")

    /** The commands as the user reads them before they run (F286). */
    fun describe(args: Array<String>) = args.joinToString(" ")

    /** The users in the text `pm list users` writes: `UserInfo{10:Work profile:30} running`. */
    fun parseUsers(text: String): List<FdUser> = Regex("""UserInfo\{(\d+):([^:}]*)""").findAll(text).map { FdUser(it.groupValues[1].toInt(), it.groupValues[2].ifBlank { "#" + it.groupValues[1] }) }.toList()

    /** `pm install` says "Success" at the end of its output when it worked. */
    fun installed(output: String) = output.lineSequence().any { it.trim() == "Success" }

    /** The runtime permissions worth offering: the ones Android asks the user for, not the ones the system gives (F277). */
    fun grantable(requested: List<String>): List<String> = requested.filter { it.startsWith("android.permission.") || it.contains(".permission.") }.distinct().sorted()
}

/** The result of a command: refused by the rules, or run (with what Shizuku answered). */
class FdRun(val gate: FdGate, val out: ShizukuShell.Result?) {
    val ok get() = gate == FdGate.Ok && out?.ok == true
    val text get() = out?.output.orEmpty()
}

/**
 * The bridge to Shizuku for the mini app. Everything here is optional: without Shizuku, or with it off, not allowed, too old or in read-only mode, the
 * mini app installs and removes apps with the question of Android, with the same screens (F291). Every command that runs is written to the log (F288).
 */
object FdShizuku {
    const val PACKAGE = "moe.shizuku.privileged.api"

    enum class Status(@param:StringRes val text: Int) {
        Missing(R.string.fd_sz_missing), NotRunning(R.string.fd_sz_off), NotAllowed(R.string.fd_sz_denied), TooOld(R.string.fd_sz_old), ReadOnly(R.string.fd_sz_readonly), Ready(R.string.fd_sz_ready),
    }

    fun readOnly(context: Context) = Prefs.open(context, Prefs.SHIZUKU).getBoolean("opt_readonly", false)

    private fun there(context: Context) = runCatching { context.packageManager.getPackageInfo(PACKAGE, 0); true }.getOrDefault(false)

    fun version(): Int = runCatching { Shizuku.getVersion() }.getOrDefault(0)

    fun status(context: Context): Status = when {
        !ShizukuRadio.running() -> if (there(context)) Status.NotRunning else Status.Missing
        !ShizukuRadio.granted() -> Status.NotAllowed
        !FdShizukuRules.supported(version()) -> Status.TooOld
        readOnly(context) -> Status.ReadOnly
        else -> Status.Ready
    }

    /** Silent installs and removals: the switch is on and Shizuku can do it, and no bank app is in front: then the launcher does nothing behind it (F217, F292, F315). */
    fun silent(context: Context, store: FdStore = FdStore(context)): Boolean =
        store.on(FdOption.ShizukuInstall) && status(context) == Status.Ready && !com.metrowin.launcher.gestures.LockAccessibilityService.safe

    /** The Shizuku tools of the page of an app: the switch is on and Shizuku is ready. */
    fun tools(context: Context, store: FdStore = FdStore(context)): Boolean = store.on(FdOption.ShizukuTools) && status(context) == Status.Ready

    fun protectedList(context: Context): Set<String> = protectedPackages(context.packageName, *rolePackages(context).toTypedArray())

    /** Asks Shizuku for the right to run commands, now (F290). */
    fun ask() = ShizukuRadio.requestPermission()

    /** Opens the app of Shizuku so it can be started (F294); false when it is not there. */
    fun open(context: Context): Boolean = runCatching {
        context.startActivity(context.packageManager.getLaunchIntentForPackage(PACKAGE)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    }.getOrDefault(false)

    /** The user the app runs as (`pm --user`): a work profile or a second user is not user 0. */
    fun myUser(): Int = android.os.Process.myUid() / 100_000

    /** Blocking. Runs [args] for [op] on [pkg] when the rules allow it, and writes it to the log. [input] is a file given as the standard input. */
    fun run(context: Context, op: FdOp, pkg: String, args: Array<String>, input: File? = null, timeoutMs: Long = 20_000L): FdRun {
        val gate = FdShizukuRules.gate(op, pkg, readOnly(context), protectedList(context), context.packageName)
        if (gate != FdGate.Ok) return FdRun(gate, null)
        val out = if (input != null) ShizukuShell.runWithInput(args, input, timeoutMs) else ShizukuShell.run(args, timeoutMs = timeoutMs)
        val ok = out.ok && (op != FdOp.Install || FdShizukuRules.installed(out.output))
        FdStore(context).logCommand(FdCommandLog(System.currentTimeMillis(), FdShizukuRules.describe(args) + if (input != null) " < apk" else "", ok))
        return FdRun(gate, out)
    }

    /** Installs [apk] for the user [user] (-1 for the one of the app), over what is there; false in the result when it did not say "Success". */
    fun install(context: Context, apk: File, pkg: String, user: Int, downgrade: Boolean, store: FdStore = FdStore(context)): FdRun =
        run(context, FdOp.Install, pkg, FdShizukuRules.install(apk.length(), context.packageName, if (user < 0) myUser() else user, store.on(FdOption.ShizukuGrant), downgrade), apk, 600_000L)
            .let { r -> if (r.gate == FdGate.Ok && r.out != null && r.out.ok && !FdShizukuRules.installed(r.out.output)) FdRun(r.gate, ShizukuShell.Result(1, r.out.output)) else r }

    fun uninstall(context: Context, pkg: String, keepData: Boolean) = run(context, FdOp.Uninstall, pkg, FdShizukuRules.uninstall(pkg, keepData, myUser()))

    /** The users of the phone, or only the current one when Shizuku cannot say (F284). */
    fun users(context: Context): List<FdUser> {
        if (status(context) != Status.Ready) return emptyList()
        return FdShizukuRules.parseUsers(ShizukuShell.run(FdShizukuRules.listUsers()).output)
    }

    /** The line that says how an install will go, before anything is fetched (F219, F292, F293). */
    @StringRes
    fun line(context: Context, store: FdStore = FdStore(context)): Int = when {
        !store.on(FdOption.ShizukuInstall) -> R.string.fd_sz_line_android
        status(context) == Status.Ready -> R.string.fd_sz_line_silent
        else -> R.string.fd_sz_line_fallback
    }
}
