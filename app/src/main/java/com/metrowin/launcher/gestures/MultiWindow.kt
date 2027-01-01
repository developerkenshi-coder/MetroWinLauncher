package com.metrowin.launcher.gestures

import android.app.Activity
import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.provider.Settings
import com.metrowin.launcher.data.Area
import com.metrowin.launcher.data.MiniApps
import com.metrowin.launcher.data.ShizukuShell
import com.metrowin.launcher.data.TabletApps
import com.metrowin.launcher.files.FilesWindowActivity
import com.metrowin.launcher.mail.MailWindowActivity
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.notes.NotesWindowActivity
import kotlin.concurrent.thread

/** Apps side by side and in free windows. Owner's apps only: the components are started as the owner's. */
object MultiWindow {
    private const val FREEFORM = 5
    /** One line of `am stack list`: the task and the activity on top of it. */
    private val TASK = Regex("taskId=(\\d+): ([\\w.]+/[\\w.$]+)")
    /** The mini apps that can be open twice, and the screen of the second window. */
    private val SECOND: Map<String, Class<out Activity>> = mapOf(
        "notes" to NotesWindowActivity::class.java,
        "files" to FilesWindowActivity::class.java,
        "mail" to MailWindowActivity::class.java,
    )

    fun component(item: AppItem?): ComponentName? {
        val launch = item?.launch as? Launch.Activity ?: return null
        return launch.component.takeIf { !item.isWork && !item.isPrivate }
    }

    /** The class of a new window of the mini app behind [component], or null when it has only one. */
    fun second(component: ComponentName?, ownPackage: String): Class<out Activity>? {
        if (component == null || component.packageName != ownPackage) return null
        return SECOND.entries.firstOrNull { MiniApps.activities[it.key]?.name == component.className }?.value
    }

    /**
     * Whether free windows can be asked for. An app may only give the bounds, which Android honours when it is already showing free windows
     * (a desktop mode); everywhere else the window is asked for through Shizuku, and the system must have them switched on.
     */
    fun freeform(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT) ||
            (ShizukuShell.ready() && Settings.Global.getInt(context.contentResolver, "enable_freeform_support", 0) == 1)

    /** The launcher's own screens that are not exported cannot be started by the shell: with no desktop mode they get no free window. */
    fun freeform(context: Context, component: ComponentName): Boolean = freeform(context) && (
        component.packageName != context.packageName || context.packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT) ||
            runCatching { context.packageManager.getActivityInfo(component, 0).exported }.getOrDefault(false)
        )

    /** The task of [component] in the output of `am stack list`, or null. Pure. */
    fun taskOf(list: String, component: ComponentName): String? = TASK.findAll(list).firstOrNull {
        ComponentName.unflattenFromString(it.groupValues[2]) == component
    }?.groupValues?.get(1)

    /** Blocking: a free window at [area] with the rights of the shell. */
    private fun shellWindow(component: ComponentName, area: Area): Boolean {
        val name = component.flattenToString()
        if (!ShizukuShell.run(arrayOf("am", "start", "--windowingMode", "$FREEFORM", "-n", name)).ok) return false
        val task = taskOf(ShizukuShell.run(arrayOf("am", "stack", "list")).stdout, component) ?: return true
        ShizukuShell.run(arrayOf("am", "task", "resize", task, "${area.left}", "${area.top}", "${area.right}", "${area.bottom}"))
        return true
    }

    private fun intent(component: ComponentName) = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun newWindow(context: Context, second: Class<out Activity>): Boolean = runCatching {
        context.startActivity(
            Intent(context, second).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT),
        )
    }.isSuccess

    /** [component] beside [other] (the app used before it); with none, only the "adjacent" flag is left. */
    fun adjacent(context: Context, component: ComponentName, other: ComponentName?): Boolean =
        if (other != null && other != component) group(context, listOf(other, component))
        else runCatching { context.startActivity(intent(component).addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)) }.isSuccess

    private fun screen(context: Context): Pair<Int, Int> = context.resources.displayMetrics.let { it.widthPixels to it.heightPixels }

    private fun start(context: Context, component: ComponentName, area: Area) = runCatching {
        val options = ActivityOptions.makeBasic().setLaunchBounds(Rect(area.left, area.top, area.right, area.bottom))
        val multiple = if (component.packageName == context.packageName) 0 else Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        context.startActivity(intent(component).addFlags(multiple), options.toBundle())
    }.isSuccess

    /** Each app at its place: through Shizuku when it is there (off the main thread, one after the other), else the bounds alone. */
    private fun windows(context: Context, places: List<Pair<ComponentName, Area>>) {
        if (!ShizukuShell.ready()) return places.forEach { (c, area) -> start(context, c, area) }
        val app = context.applicationContext
        // The launcher's own screens that are not exported cannot be started by the shell: they fall back to the launcher.
        thread { places.forEach { (c, area) -> if (!shellWindow(c, area)) start(app, c, area) } }
    }

    /** One app in a free window: where it was left last time (mini apps), else in the middle. */
    fun freeWindow(context: Context, component: ComponentName) {
        val (w, h) = screen(context)
        windows(context, listOf(component to (TabletApps.savedArea(context, component.className, w, h) ?: TabletApps.areas(1, w, h)[0])))
    }

    /** A saved group: two go in split screen, three or four (or two, where windows are free) get a window each. */
    fun group(context: Context, components: List<ComponentName>): Boolean {
        if (components.isEmpty()) return false
        // An app that can get no free window leaves the group to the split screen (its first two).
        if (components.all { freeform(context, it) }) {
            val (w, h) = screen(context)
            windows(context, components.zip(TabletApps.areas(components.size, w, h)))
            return true
        }
        return if (components.size >= 2) DockLaunch.pair(context, components[0], components[1]) else DockLaunch.open(context, components[0])
    }
}
