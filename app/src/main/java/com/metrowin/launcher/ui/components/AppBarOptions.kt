package com.metrowin.launcher.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.metrowin.launcher.data.ActionBarStyle
import com.metrowin.launcher.data.Prefs

/** The choices about the action bar that the settings do not keep in `LauncherSettings` (it has no room for more fields). */
data class AppBarChoices(
    /** The Retro bar stays open on the names of its buttons. */
    val namesAlways: Boolean = false,
    /** The Super bar without the names under its buttons. */
    val compact: Boolean = false,
    /** The Retro bar in the accent of the theme instead of the grey of Windows Phone. */
    val retroAccent: Boolean = false,
    /** The size of the round buttons, in percent (see [SCALE_MIN] and [SCALE_MAX]). */
    val scale: Int = 100,
    /** The line around the round buttons, in tenths of a dp (see [STROKE_MIN] and [STROKE_MAX]). */
    val stroke: Int = 20,
    /** The bar goes away while a list is scrolled down and comes back when it is scrolled up. */
    val hideOnScroll: Boolean = false,
) {
    companion object {
        const val SCALE_MIN = 90
        const val SCALE_MAX = 120
        const val SCALE_STEP = 5
        const val STROKE_MIN = 15
        const val STROKE_MAX = 30
        const val STROKE_STEP = 5
    }
}

/**
 * The action bar's own choices, in a preference file of their own (`metrowin_appbar`), and the look each mini app has chosen for its bar
 * (an app with none follows the setting of the launcher). Read by the bars as state: a change shows at once, in the same process.
 */
object AppBarOptions {
    private const val FILE = "metrowin_appbar"
    private const val STYLE_PREFIX = "style."

    private val state = mutableStateOf(AppBarChoices())
    private var loaded = false

    /** For a test: the file was emptied, so the choices are read again. */
    internal fun forget() { loaded = false; state.value = AppBarChoices() }

    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        val p = Prefs.open(context, FILE)
        state.value = AppBarChoices(
            namesAlways = p.getBoolean("namesAlways", false), compact = p.getBoolean("compact", false), retroAccent = p.getBoolean("retroAccent", false),
            scale = p.getInt("scale", 100).coerceIn(AppBarChoices.SCALE_MIN, AppBarChoices.SCALE_MAX),
            stroke = p.getInt("stroke", 20).coerceIn(AppBarChoices.STROKE_MIN, AppBarChoices.STROKE_MAX),
            hideOnScroll = p.getBoolean("hideOnScroll", false),
        )
    }

    /** The choices now; a composable that reads them is composed again when they change. */
    @Composable
    fun current(): AppBarChoices {
        load(LocalContext.current.applicationContext)
        return state.value
    }

    fun get(context: Context): AppBarChoices {
        load(context.applicationContext)
        return state.value
    }

    fun update(context: Context, change: (AppBarChoices) -> AppBarChoices) {
        load(context.applicationContext)
        val c = change(state.value)
        state.value = c
        Prefs.open(context, FILE).edit().putBoolean("namesAlways", c.namesAlways).putBoolean("compact", c.compact).putBoolean("retroAccent", c.retroAccent)
            .putInt("scale", c.scale).putInt("stroke", c.stroke).putBoolean("hideOnScroll", c.hideOnScroll).apply()
    }

    /** The look app [id] (see `MiniApps.activities`) chose for its bar, or null when it follows the launcher. */
    fun styleFor(context: Context, id: String?): ActionBarStyle? =
        id?.let { Prefs.open(context, FILE).getString(STYLE_PREFIX + it, null) }?.let { code -> ActionBarStyle.entries.firstOrNull { it.code == code } }

    /** Changes whenever an app's look changes, so a screen that reads it (see [styleFor]) is composed again. */
    var styleTick by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun setStyle(context: Context, id: String, style: ActionBarStyle?) {
        styleTick++
        val e = Prefs.open(context, FILE).edit()
        if (style == null) e.remove(STYLE_PREFIX + id) else e.putString(STYLE_PREFIX + id, style.code)
        e.apply()
    }
}

/** Where the bar of this screen is, for the screens that dismiss it with a touch outside (see [BarHost]). */
val LocalBarHost = staticCompositionLocalOf<BarHost?> { null }

/** The mini app whose screen this is (its id in `MiniApps.activities`), for what an app chooses for itself; null in the launcher's own pages. */
val LocalAppBarId = staticCompositionLocalOf<String?> { null }

/** A long press on the "…": this app's bar takes the next look (Super, Retro, Retro minimized) and says which. Null where no app is named. */
@Composable
internal fun rememberStyleCycle(): (() -> Unit)? {
    val id = LocalAppBarId.current ?: return null
    val context = LocalContext.current
    val current = LocalActionBar.current
    return {
        val next = ActionBarStyle.entries[(current.ordinal + 1) % ActionBarStyle.entries.size]
        AppBarOptions.setStyle(context, id, next)
        com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, context.getString(next.label))
    }
}
