package com.metrowin.launcher.ui.theme

import androidx.compose.foundation.LocalOverscrollFactory
import com.metrowin.launcher.ui.anim.CompressionFactory
import com.metrowin.launcher.ui.anim.metroTween
import com.metrowin.launcher.ui.components.LocalHubPanorama
import com.metrowin.launcher.data.PagePadding
import com.metrowin.launcher.ui.anim.MotionSpeed
import com.metrowin.launcher.ui.anim.MotionStyle
import androidx.compose.ui.platform.LocalLayoutDirection
import com.metrowin.launcher.data.ActionBarStyle
import com.metrowin.launcher.ui.components.LocalActionBar
import com.metrowin.launcher.ui.components.LocalHubHeadings
import com.metrowin.launcher.ui.components.LocalPagePadding
import com.metrowin.launcher.ui.anim.LocalParallaxSpeed
import com.metrowin.launcher.ui.anim.LocalTiltStrength
import android.app.Activity
import android.content.Context
import android.os.Build
import android.content.ContextWrapper
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.ThemeMode
import com.metrowin.launcher.data.ThemeStyle
import com.metrowin.launcher.ui.anim.LaunchedWhileStarted
import kotlinx.coroutines.delay
import java.time.LocalTime

/** Text and glyphs on a tile are white in every theme, as on Windows Phone. */
val TileWhite = Color(0xFFFFFFFF)

/** The red of what is wrong or about to run out: a low battery, a failed message, hanging up, recording. Same in every theme, like the accent palette's red. */
val Danger = Color(0xFFE51400)

/** The cyan of the Windows Phone 8 accent palette, used as the default accent colour. */
val DefaultAccent = Color(0xFF1BA1E2)

/**
 * The 21 accent colours of Windows Phone 8.1, in the order of its colour picker (taupe is the last, so saved indices keep their colour). Microsoft only
 * published the table as an image, so these come from transcriptions of it and may be a shade off.
 */
val MetroAccents: List<Color> = listOf(
    Color(0xFFA4C400), // lime
    Color(0xFF60A917), // green
    Color(0xFF008A00), // emerald
    Color(0xFF00ABA9), // teal
    Color(0xFF1BA1E2), // cyan
    Color(0xFF0050EF), // cobalt
    Color(0xFF6A00FF), // indigo
    Color(0xFFAA00FF), // violet
    Color(0xFFF472D0), // pink
    Color(0xFFD80073), // magenta
    Color(0xFFA20025), // crimson
    Color(0xFFE51400), // red
    Color(0xFFFA6800), // orange
    Color(0xFFF0A30A), // amber
    Color(0xFFD8C100), // yellow
    Color(0xFF825A2C), // brown
    Color(0xFF6D8764), // olive
    Color(0xFF647687), // steel
    Color(0xFF76608A), // mauve
    Color(0xFF7A3B3F), // sienna
    Color(0xFF87794E), // taupe
)

/** The two Windows Phone backgrounds: dark (the default) and light. */
// A data class: onTile() builds a new instance on every recomposition, and a static local only skips when the value is equal.
@Immutable
data class MetroColors(
    val dark: Boolean,
    val background: Color,
    val foreground: Color,
    /** Secondary text. */
    val subtle: Color,
    /** Menus and other surfaces that sit on the background. */
    val surface: Color,
    /** Jump list letters that have no apps, and switched-off toggles. */
    val inactive: Color,
    /** Text and glyphs on a tile: white on the accent color, but ink on the light containers of Modern Droid. */
    val tileContent: Color = Color.White,
    /** Modern Droid: the colors the tiles take in turn, and the text color that goes on each. Empty in the other themes. */
    val containers: List<Color> = emptyList(),
    val onContainers: List<Color> = emptyList(),
)

val DarkColors = MetroColors(
    dark = true,
    background = Color(0xFF000000),
    foreground = Color(0xFFFFFFFF),
    subtle = Color(0xFF999999),
    surface = Color(0xFF1F1F1F),
    inactive = Color(0xFF2B2B2B),
)

val LightColors = MetroColors(
    dark = false,
    background = Color(0xFFFFFFFF),
    // 87% black, as Windows Phone's light theme (`PhoneForegroundColor` #DE000000 over white). Its grey for secondary text (#999) is under 4.5:1, so subtle stays.
    foreground = Color(0xFF212121),
    subtle = Color(0xFF666666),
    surface = Color(0xFFE6E6E6),
    inactive = Color(0xFFD6D6D6),
)

/** The colours for what is drawn on a coloured tile: white text and glyphs, in either theme. */
fun MetroColors.onTile(content: Color = tileContent) = MetroColors(
    dark = true,
    background = background,
    foreground = content,
    subtle = content.copy(alpha = 0.8f),
    surface = surface,
    inactive = inactive,
    tileContent = content,
    containers = containers,
    onContainers = onContainers,
)

val LocalMetroColors = staticCompositionLocalOf { DarkColors }
val LocalAccent = staticCompositionLocalOf { DefaultAccent }

/** What the accent becomes where the user turned it off: a grey that suits the theme, so that nothing there is coloured. */
@Composable
fun AccentScope(use: Boolean, content: @Composable () -> Unit) {
    if (use) {
        content()
        return
    }
    val grey = if (LocalMetroColors.current.dark) Color(0xFF5C5C5C) else Color(0xFF8C8C8C)
    CompositionLocalProvider(LocalAccent provides grey, content = content)
}

/**
 * Selawik stands in for Segoe WP, which is proprietary. Microsoft made it as the open font with the metrics of Segoe UI, the
 * successor of Segoe WP: the same humanist shapes and the Light weight that gives Windows Phone its look.
 */
val MetroFont = FontFamily(
    Font(R.font.selawik_light, FontWeight.Light),
    Font(R.font.selawik_semilight, FontWeight(350)),
    Font(R.font.selawik_regular, FontWeight.Normal),
    Font(R.font.selawik_semibold, FontWeight.SemiBold),
)

@Composable
fun MetroTheme(
    accent: Color = DefaultAccent,
    dark: Boolean = true,
    reduceMotion: Boolean = false,
    highContrast: Boolean = false,
    style: ThemeStyle = ThemeStyle.Classic,
    /** For Modern Droid: the palette (the wallpaper's, or made from the accent). */
    droid: DroidPalette? = null,
    /** OLED screens: pure black in the dark theme. */
    oled: Boolean = false,
    /** The size of the text of the launcher: 1 is the size of the phone, 1.3 is 30 percent bigger. */
    textScale: Float = 1f,
    /** Heavier text; the bold text of Android (12 and later) counts too. */
    boldText: Boolean = false,
    /** The font of the phone instead of the one the look brings. */
    systemFont: Boolean = false,
    /** The font the user picked (see [AppFonts]; "" is the one of the look) and the number of times they brought a file of their own. */
    appFont: String = "",
    fontRevision: Int = 0,
    /** How far a press tilts the tiles and buttons (1 as designed, 0 not at all) and how fast the animations go (2 is twice as fast). */
    tilt: Float = 1f,
    /** How fast the Start photo moves when Start scrolls, as a share of the speed of the tiles. */
    parallaxSpeed: Float = 0.2f,
    speed: Float = 1f,
    /** How much room the pages leave at the sides. */
    pagePadding: PagePadding = PagePadding.Normal,
    /** Which action bar the mini apps and the edit bar of Start draw. */
    actionBar: ActionBarStyle = ActionBarStyle.Super,
    /** The headings of the sections of the hubs in the large size of Windows Phone. */
    hubHeadings: Boolean = false,
    panoramaTitles: Boolean = false,
    content: @Composable () -> Unit,
) {
    SideEffect { MotionSpeed.factor = speed.coerceIn(0.25f, 4f) }
    val rtl = LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    SideEffect { MotionStyle.rtl = rtl }
    val adjustment = if (Build.VERSION.SDK_INT >= 31) LocalConfiguration.current.fontWeightAdjustment else 0
    // "Undefined" is a very large number, not a bold setting.
    val systemBold = adjustment != ADJUSTMENT_UNDEFINED && adjustment >= SYSTEM_BOLD_ADJUSTMENT
    val resolved = remember(style, dark, accent, droid, oled) { Themes.resolve(style, dark, accent, droid, oled) }
    val context = LocalContext.current
    val chosen = remember(appFont, fontRevision) { if (systemFont) null else AppFonts.family(context, appFont, fontRevision) }
    val typed = remember(resolved.style, boldText, systemBold, systemFont, chosen) { resolved.style.withType(boldText || systemBold, systemFont, chosen) }
    val density = LocalDensity.current
    val colors = if (highContrast) resolved.colors.highContrast() else resolved.colors
    val top = pageTopColor(resolved.style.kind, colors, resolved.accent, oled && dark)
    SystemBarIcons(light = pageIsLight(resolved.style.kind, colors, resolved.accent, oled && dark), top = top)
    CompositionLocalProvider(
        LocalAccent provides resolved.accent,
        LocalMetroColors provides colors.eased(reduceMotion),
        LocalStyle provides typed,
        LocalOled provides (oled && dark),
        LocalReduceMotion provides reduceMotion,
        LocalHighContrast provides highContrast,
        LocalTiltStrength provides tilt,
        LocalParallaxSpeed provides parallaxSpeed,
        LocalPagePadding provides pagePadding,
        LocalActionBar provides actionBar,
        LocalHubHeadings provides hubHeadings,
        LocalHubPanorama provides panoramaTitles,
        // The text of the phone times the launcher's own, never beyond what the screens can hold without cutting a word (the one fix for every page).
        LocalDensity provides density.let { Density(it.density, (it.fontScale * textScale).coerceAtMost(MAX_FONT_SCALE)) },
        // Past the end of a list: the squash of Windows Phone; the other looks keep Android's own.
        LocalOverscrollFactory provides if (typed.isClassic) CompressionFactory else LocalOverscrollFactory.current,
        content = content,
    )
}

/**
 * The colours of the page easing to the new ones when the theme changes (dark to light by the clock, another look), not all jumping at once.
 * The colours the Droid tiles take in turn change at once. Nothing eases with reduced motion; the first composition never animates.
 */
@Composable
private fun MetroColors.eased(reduceMotion: Boolean): MetroColors {
    if (reduceMotion) return this
    val fade = metroTween<Color>(THEME_FADE_MS)
    return copy(
        background = animateColorAsState(background, fade, label = "background").value,
        foreground = animateColorAsState(foreground, fade, label = "foreground").value,
        subtle = animateColorAsState(subtle, fade, label = "subtle").value,
        surface = animateColorAsState(surface, fade, label = "surface").value,
        inactive = animateColorAsState(inactive, fade, label = "inactive").value,
        tileContent = animateColorAsState(tileContent, fade, label = "tileContent").value,
    )
}

/** The biggest text, as a multiple of the size asked for, that every page draws; more is cut to this. */
const val MAX_FONT_SCALE = 1.6f

private const val THEME_FADE_MS = 400

/** Dark icons in the status and navigation bars on a light page (see [pageIsLight]), light icons on a dark one. */
@Composable
private fun SystemBarIcons(light: Boolean, top: Color) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val page = top.toArgb() or (0xFF shl 24)
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
        // The navigation bar of the launcher (Smart colour) takes the colour of the page of the screen that is in front, only that one.
        if (owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) com.metrowin.launcher.gestures.NavBarColor.publishOwn(page)
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { com.metrowin.launcher.gestures.NavBarColor.publishOwn(page) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_PAUSE) { com.metrowin.launcher.gestures.NavBarColor.leave() }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Whether the launcher is dark now: fixed, as Android's theme, or by the hour. Only the schedule needs a
 * clock, and it checks twice a minute, so the switch happens within seconds of the hour.
 */
@Composable
fun rememberIsDark(settings: LauncherSettings, sunrise: LocalTime? = null, sunset: LocalTime? = null): Boolean {
    val systemDark = isSystemInDarkTheme()
    var minute by remember { mutableIntStateOf(LocalTime.now().let { it.hour * 60 + it.minute }) }
    if (settings.themeMode == ThemeMode.Schedule || settings.themeMode == ThemeMode.Sun) {
        // Only while on screen: coming back after a night, the time is read at once.
        LaunchedWhileStarted(Unit) {
            while (true) {
                minute = LocalTime.now().let { it.hour * 60 + it.minute }
                delay(30_000)
            }
        }
    }
    return ThemeMode.isDark(
        settings.themeMode, systemDark, minute / 60, settings.darkFromHour, settings.darkToHour,
        minuteOfDay = minute, sunriseMinute = sunrise?.let { it.hour * 60 + it.minute }, sunsetMinute = sunset?.let { it.hour * 60 + it.minute },
    )
}

/** The Android setting "bold text" adds 300 to the weights; a smaller adjustment is not that setting. */
private const val SYSTEM_BOLD_ADJUSTMENT = 300

/** The value of Configuration.FONT_WEIGHT_ADJUSTMENT_UNDEFINED (a constant of Android 12, written out so it is no inlined API). */
private const val ADJUSTMENT_UNDEFINED = Int.MAX_VALUE
