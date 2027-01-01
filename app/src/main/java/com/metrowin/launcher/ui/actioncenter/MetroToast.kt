package com.metrowin.launcher.ui.actioncenter

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.metrowin.launcher.MainActivity
import com.metrowin.launcher.R
import com.metrowin.launcher.model.AppItem
import com.metrowin.launcher.model.Launch
import com.metrowin.launcher.notifications.NotificationEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicInteger

/**
 * The toast of Windows Phone: the banner of the launcher, with the icon of the app, that comes down from the top and goes by itself.
 * Every screen of the launcher and of the mini apps has a host, so use this and not `Toast.makeText`: the banner is the same everywhere. Where no
 * [MetroToastHost] is on screen (a service) it falls back to the plain Android toast, so the message is never lost (and an [action] is not offered:
 * shortcut: a window over other apps needs a permission the launcher does not ask for, and Android blocks custom toast views from the background).
 *
 * With an [action] the banner has a button (the "Undo" after a deletion): ask for it instead of a dialog that asks "are you sure?".
 */
object MetroToast {
    internal data class Message(val id: Long, val text: String, val packageName: String, val until: Long, val action: String? = null, val onAction: (() -> Unit)? = null)

    private val now = MutableStateFlow<Message?>(null)
    internal val current: StateFlow<Message?> = now
    private val hosts = AtomicInteger()
    private var last = 0L

    fun show(context: Context, text: CharSequence, action: String? = null, onAction: (() -> Unit)? = null) {
        if (hosts.get() == 0) {
            Toast.makeText(context.applicationContext, text, Toast.LENGTH_LONG).show()
            return
        }
        synchronized(this) {
            last = maxOf(last + 1, System.currentTimeMillis())
            now.value = Message(last, text.toString(), context.packageName, System.currentTimeMillis() + BANNER_MS + FADE_MS, action, onAction)
        }
    }

    fun show(context: Context, @StringRes id: Int) = show(context, context.getString(id), id)

    fun show(context: Context, @StringRes id: Int, vararg args: Any) = show(context, context.getString(id, *args), id)

    /** A message the app says when something went wrong (see [isFailure]): the banner offers "Report", the plain toast says where to report. */
    private fun show(context: Context, text: String, @StringRes id: Int) {
        if (!isFailure(runCatching { context.resources.getResourceEntryName(id) }.getOrNull().orEmpty())) return show(context, text)
        if (hosts.get() == 0) return show(context, text + "\n" + context.getString(R.string.bug_report_hint))
        show(context, text, context.getString(R.string.bug_report_action)) { openReport(context) }
    }

    /** The settings page of the bug ticket, from anywhere (a mini app too). Never throws. */
    fun openReport(context: Context) {
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SETTINGS, true).putExtra(MainActivity.EXTRA_SETTINGS_PAGE, "BugReport")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** By the name of the string: a failure of the app is worth a report; a wrong password, a login or a missing permission or network is the user's to fix, not a bug. */
    fun isFailure(name: String): Boolean = FAILURE.containsMatchIn(name) && !USER_SIDE.containsMatchIn(name)

    private val FAILURE = Regex("fail|error|cannot|could_not|couldnt|unable")
    private val USER_SIDE = Regex("pass|login|auth|pin_|network|offline|permission|denied|no_error|last_error|invalid|limit")

    internal fun attach() { hosts.incrementAndGet() }
    internal fun detach() { hosts.decrementAndGet() }
    internal fun clear(id: Long) { now.compareAndSet(now.value?.takeIf { it.id == id }, null) }

    private const val FADE_MS = 600L
}

/** Where the toasts of [MetroToast] show: once per screen (the launcher, a mini app). Give it the top centre of a Box that fills the screen: the banner leaves the room of the status bar and of the camera hole. */
@Composable
fun MetroToastHost(modifier: Modifier = Modifier, topInset: androidx.compose.ui.unit.Dp? = null) {
    // Counted only while its screen is started: a launcher stopped behind another app must not swallow a toast.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        var counted = false
        fun count(on: Boolean) {
            if (on == counted) return
            counted = on
            if (on) MetroToast.attach() else MetroToast.detach()
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) count(true) else if (event == Lifecycle.Event.ON_STOP) count(false)
        }
        count(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); count(false) }
    }
    val message by MetroToast.current.collectAsState()
    val m = message?.takeIf { it.until > System.currentTimeMillis() } ?: return
    val context = LocalContext.current
    val entry = remember(m.id) {
        NotificationEntry(key = "toast:${m.id}", packageName = m.packageName, title = "", text = m.text, postTime = m.id, contentIntent = null, autoCancel = true)
    }
    val app = remember(m.packageName) { AppItem(id = "toast:${m.packageName}", label = "", launch = Launch.Link(""), packageName = context.packageName, pinOnly = true) }
    ToastBanner(
        entry = entry, app = app, hideText = false, onOpen = { MetroToast.clear(m.id) }, onDismiss = { MetroToast.clear(m.id) }, modifier = modifier, topInset = topInset,
        action = m.action, onAction = { m.onAction?.invoke(); MetroToast.clear(m.id) },
    )
}
