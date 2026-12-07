package com.metrowin.launcher.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import com.metrowin.launcher.data.AppSearch
import com.metrowin.launcher.data.NavBarOptions
import com.metrowin.launcher.data.NavBarOpts
import com.metrowin.launcher.data.NavButtons
import com.metrowin.launcher.gestures.LockAccessibilityService
import com.metrowin.launcher.gestures.NavBarOverlay
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.MetroTextField
import com.metrowin.launcher.ui.components.SettingLabel

/** The name of what a long or double press can do (a button, nothing, the app before, close the app in front). */
@Composable
private fun actionName(code: Char): String = when (code) {
    NavBarOpts.NOTHING -> stringResource(R.string.nav_act_none)
    NavBarOpts.LAST_APP -> stringResource(R.string.nav_act_last)
    NavBarOpts.CLOSE_APP -> stringResource(R.string.nav_act_close)
    else -> NavButtons.Kind.of(code)?.let { navKindName(it) }.orEmpty()
}

/**
 * Where the phone was last known to be, rounded to a tenth of a degree (about ten kilometres: plenty for the sun, and no street). It is read here, at
 * the user's asking, and kept in the preferences of the bar on this phone only (see [NavBarOpts.sunLat]); it is not in the backup and goes when the switch goes.
 */
@SuppressLint("MissingPermission")
private fun lastPlace(context: Context): Pair<Double, Double>? {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    val here = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time } ?: return null
    return Math.round(here.latitude * 10) / 10.0 to Math.round(here.longitude * 10) / 10.0
}

/** The hours the bar is dark, in the lists: none chosen (it follows the phone) or a night from one hour to another. */
private val NIGHTS = listOf(-1 to -1, 21 to 7, 20 to 6, 22 to 8)

/**
 * Everything the bar can be asked beyond its colour, its order and its distance: what a finger does on it, its signs, its colours, what it tells, what it
 * does on other phones. Each choice is kept at once (see [NavBarOptions]) and the bar over the apps follows (see [LockAccessibilityService.syncNavBar]).
 */
@Composable
fun NavBarMoreSettings(env: SettingsEnv) {
    val context = LocalContext.current
    val store = remember { NavBarOptions.of(context) }
    var o by remember { mutableStateOf(store.load()) }
    val set = { f: (NavBarOpts) -> NavBarOpts ->
        o = f(o)
        store.save(o)
        LockAccessibilityService.syncNavBar()
    }
    fun toggle(title: Int, hint: Int, id: String, value: Boolean, write: (NavBarOpts, Boolean) -> NavBarOpts) = @Composable {
        ToggleSetting(stringResource(title), value, onChange = { v -> set { write(it, v) } }, hint = stringResource(hint), tag = "gestures:$id", id = "nav.$id")
    }
    // The sun: asked once, when the switch goes on; read again, quietly, whenever this page opens with it on and the permission given.
    val place = { lastPlace(context) }
    val sunOn = {
        val here = place()
        if (here == null) com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, R.string.nav_sun_nolocation)
        else set { it.copy(sunNight = true, sunLat = here.first, sunLon = here.second) }
    }
    val askPlace = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) sunOn() }
    LaunchedEffect(Unit) { if (o.sunNight) place()?.let { here -> set { it.copy(sunLat = here.first, sunLon = here.second) } } }
    val actions = NavBarOpts.ACTIONS
    val actionNames = actions.map { actionName(it) }
    @Composable
    fun actionList(title: Int, hint: Int, id: String, value: Char, write: (NavBarOpts, Char) -> NavBarOpts) {
        DropdownSetting(stringResource(title), actionNames, actions.indexOf(value).coerceAtLeast(0), { i -> set { write(it, actions[i]) } }, tag = "gestures:$id", id = "nav.$id")
        SettingHint(stringResource(hint))
    }
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SettingHeading(stringResource(R.string.nav_h_touch))
        toggle(R.string.nav_pressfill_t, R.string.nav_pressfill_h, "pressfill", o.pressFill) { x, v -> x.copy(pressFill = v) }()
        toggle(R.string.nav_holdring_t, R.string.nav_holdring_h, "holdring", o.holdRing) { x, v -> x.copy(holdRing = v) }()
        actionList(R.string.nav_holdaction_t, R.string.nav_holdaction_h, "holdaction", o.holdAction) { x, v -> x.copy(holdAction = v) }
        actionList(R.string.nav_backhold_t, R.string.nav_backhold_h, "backhold", o.backHold) { x, v -> x.copy(backHold = v) }
        actionList(R.string.nav_searchhold_t, R.string.nav_searchhold_h, "searchhold", o.searchHold) { x, v -> x.copy(searchHold = v) }
        actionList(R.string.nav_doublestart_t, R.string.nav_doublestart_h, "doublestart", o.doubleStart) { x, v -> x.copy(doubleStart = v) }
        actionList(R.string.nav_triplestart_t, R.string.nav_triplestart_h, "triplestart", o.tripleStart) { x, v -> x.copy(tripleStart = v) }
        toggle(R.string.nav_swipeapps_t, R.string.nav_swipeapps_h, "swipeapps", o.swipeApps) { x, v -> x.copy(swipeApps = v) }()
        toggle(R.string.nav_swipeup_t, R.string.nav_swipeup_h, "swipeup", o.swipeUp) { x, v -> x.copy(swipeUp = v) }()
        ToggleSetting(
            stringResource(R.string.nav_swipehide_t), o.swipeHide,
            onChange = { v ->
                if (v && !com.metrowin.launcher.data.ShizukuShell.ready()) com.metrowin.launcher.ui.actioncenter.MetroToast.show(context, R.string.nav_hide_no_shizuku)
                else set { it.copy(swipeHide = v) }
            },
            hint = stringResource(R.string.nav_swipehide_h), tag = "gestures:swipehide", id = "nav.swipehide",
        )
        toggle(R.string.nav_doubleempty_t, R.string.nav_doubleempty_h, "doubleempty", o.doubleEmpty) { x, v -> x.copy(doubleEmpty = v) }()
        toggle(R.string.nav_twofingers_t, R.string.nav_twofingers_h, "twofingers", o.twoFingers) { x, v -> x.copy(twoFingers = v) }()
        toggle(R.string.nav_deadzones_t, R.string.nav_deadzones_h, "deadzones", o.deadZones) { x, v -> x.copy(deadZones = v) }()
        toggle(R.string.nav_debounce_t, R.string.nav_debounce_h, "debounce", o.debounce) { x, v -> x.copy(debounce = v) }()
        toggle(R.string.nav_holdempty_t, R.string.nav_holdempty_h, "holdempty", o.holdEmpty) { x, v -> x.copy(holdEmpty = v) }()
        toggle(R.string.nav_finger_t, R.string.nav_finger_h, "finger", o.fingerprint) { x, v -> x.copy(fingerprint = v) }()
        if (o.fingerprint && LockAccessibilityService.fingerprintReady() == false) SettingHint(stringResource(R.string.nav_finger_unavailable))
        actionList(R.string.nav_fingerup_t, R.string.nav_fingerup_h, "fingerup", o.fingerUp) { x, v -> x.copy(fingerUp = v) }

        SettingHeading(stringResource(R.string.nav_h_buttons))
        StepperSetting(
            stringResource(R.string.nav_glyph_t), "${o.glyphScale}%",
            { set { it.copy(glyphScale = (it.glyphScale - 5).coerceAtLeast(NavBarOpts.GLYPH_MIN)) } }, { set { it.copy(glyphScale = (it.glyphScale + 5).coerceAtMost(NavBarOpts.GLYPH_MAX)) } },
            canDecrement = o.glyphScale > NavBarOpts.GLYPH_MIN, canIncrement = o.glyphScale < NavBarOpts.GLYPH_MAX, hint = stringResource(R.string.nav_glyph_h), tag = "gestures:glyph", id = "nav.glyph",
        )
        StepperSetting(
            stringResource(R.string.nav_stroke_t), "%.1f dp".format(o.stroke / 10f),
            { set { it.copy(stroke = (it.stroke - 5).coerceAtLeast(NavBarOpts.STROKE_MIN)) } }, { set { it.copy(stroke = (it.stroke + 5).coerceAtMost(NavBarOpts.STROKE_MAX)) } },
            canDecrement = o.stroke > NavBarOpts.STROKE_MIN, canIncrement = o.stroke < NavBarOpts.STROKE_MAX, hint = stringResource(R.string.nav_stroke_h), tag = "gestures:stroke", id = "nav.stroke",
        )
        toggle(R.string.nav_accentglyphs_t, R.string.nav_accentglyphs_h, "accentglyphs", o.accentGlyphs) { x, v -> x.copy(accentGlyphs = v) }()
        val same = stringResource(R.string.nav_same)
        StepperSetting(
            stringResource(R.string.nav_landscape_t), if (o.spacingLandscape == 0) same else "${o.spacingLandscape}%",
            { set { it.copy(spacingLandscape = if (it.spacingLandscape <= com.metrowin.launcher.data.LauncherSettings.NAV_SPACING_MIN) 0 else it.spacingLandscape - 10) } },
            { set { it.copy(spacingLandscape = if (it.spacingLandscape == 0) 100 else (it.spacingLandscape + 10).coerceAtMost(com.metrowin.launcher.data.LauncherSettings.NAV_SPACING_MAX)) } },
            canDecrement = o.spacingLandscape > 0, canIncrement = o.spacingLandscape < com.metrowin.launcher.data.LauncherSettings.NAV_SPACING_MAX, hint = stringResource(R.string.nav_landscape_h), tag = "gestures:landscape", id = "nav.landscape",
        )
        OptionList(
            stringResource(R.string.nav_align_t), listOf(R.string.nav_align_mid, R.string.nav_align_left, R.string.nav_align_right).map { stringResource(it) }, o.align,
            { i -> set { it.copy(align = i) } }, hint = stringResource(R.string.nav_align_h), tag = "gestures:align", id = "nav.align",
        )
        toggle(R.string.nav_imechevron_t, R.string.nav_imechevron_h, "imechevron", o.imeChevron) { x, v -> x.copy(imeChevron = v) }()
        toggle(R.string.nav_dim_t, R.string.nav_dim_h, "dim", o.dim) { x, v -> x.copy(dim = v) }()
        toggle(R.string.nav_animate_t, R.string.nav_animate_h, "animate", o.animate) { x, v -> x.copy(animate = v) }()

        SettingHeading(stringResource(R.string.nav_h_look))
        StepperSetting(
            stringResource(R.string.nav_veil_t), "${o.veil}%",
            { set { it.copy(veil = (it.veil - 5).coerceAtLeast(NavBarOpts.VEIL_MIN)) } }, { set { it.copy(veil = (it.veil + 5).coerceAtMost(NavBarOpts.VEIL_MAX)) } },
            canDecrement = o.veil > NavBarOpts.VEIL_MIN, canIncrement = o.veil < NavBarOpts.VEIL_MAX, hint = stringResource(R.string.nav_veil_h), tag = "gestures:veil", id = "nav.veil",
        )
        StepperSetting(
            stringResource(R.string.nav_blur_t), "${o.blur}",
            { set { it.copy(blur = (it.blur - 20).coerceAtLeast(NavBarOpts.BLUR_MIN)) } }, { set { it.copy(blur = (it.blur + 20).coerceAtMost(NavBarOpts.BLUR_MAX)) } },
            canDecrement = o.blur > NavBarOpts.BLUR_MIN, canIncrement = o.blur < NavBarOpts.BLUR_MAX, hint = stringResource(R.string.nav_blur_h), tag = "gestures:blur", id = "nav.blur",
        )
        toggle(R.string.nav_accentline_t, R.string.nav_accentline_h, "accentline", o.accentLine) { x, v -> x.copy(accentLine = v) }()
        val phone = stringResource(R.string.nav_night_phone)
        OptionList(
            stringResource(R.string.nav_night_t), NIGHTS.map { (from, to) -> if (from < 0) phone else "%02d:00 – %02d:00".format(from, to) },
            NIGHTS.indexOf(o.nightFrom to o.nightTo).coerceAtLeast(0), { i -> set { it.copy(nightFrom = NIGHTS[i].first, nightTo = NIGHTS[i].second) } },
            hint = stringResource(R.string.nav_night_h), tag = "gestures:night", id = "nav.night",
        )
        ToggleSetting(
            stringResource(R.string.nav_sun_t), o.sunNight,
            onChange = { v ->
                if (!v) set { it.copy(sunNight = false, sunLat = Double.NaN, sunLon = Double.NaN) }
                else if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) sunOn()
                else askPlace.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            },
            hint = stringResource(R.string.nav_sun_h), tag = "gestures:sun", id = "nav.sun",
        )
        PerAppColours(env, o) { f -> set(f) }
        toggle(R.string.nav_car_t, R.string.nav_car_h, "car", o.carBig) { x, v -> x.copy(carBig = v) }()
        toggle(R.string.nav_kids_t, R.string.nav_kids_h, "kids", o.kidsTwo) { x, v -> x.copy(kidsTwo = v) }()

        SettingHeading(stringResource(R.string.nav_h_info))
        toggle(R.string.nav_notifdot_t, R.string.nav_notifdot_h, "notifdot", o.notifDot) { x, v -> x.copy(notifDot = v) }()
        toggle(R.string.nav_batterydot_t, R.string.nav_batterydot_h, "batterydot", o.batteryDot) { x, v -> x.copy(batteryDot = v) }()
        toggle(R.string.nav_callgreen_t, R.string.nav_callgreen_h, "callgreen", o.callGreen) { x, v -> x.copy(callGreen = v) }()
        toggle(R.string.nav_strip_t, R.string.nav_strip_h, "strip", o.recentsStrip) { x, v -> x.copy(recentsStrip = v) }()

        SettingHeading(stringResource(R.string.nav_h_more))
        toggle(R.string.nav_side_t, R.string.nav_side_h, "side", o.sideBar) { x, v -> x.copy(sideBar = v) }()
        toggle(R.string.nav_handle_t, R.string.nav_handle_h, "handle", o.gestureStrip) { x, v -> x.copy(gestureStrip = v) }()
        NavDiagnostics()
    }
}

/** The apps that give the bar a colour of their own: a search finds an app, a touch on it goes through the colours. */
@Composable
private fun PerAppColours(env: SettingsEnv, o: NavBarOpts, set: ((NavBarOpts) -> NavBarOpts) -> Unit) {
    var query by remember { mutableStateOf("") }
    val colours = listOf(0, 0xFFE6E6E6.toInt(), 0xFF000000.toInt(), 0xFF1F1F1F.toInt(), 0xFFE51400.toInt(), 0xFF60A917.toInt(), 0xFF0050EF.toInt(), 0xFFFA6800.toInt())
    Column(Modifier.settingAnchor("nav.perapp").testTag("gestures:perapp"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        WithInfo("nav.perapp", stringResource(R.string.nav_perapp_t), Modifier) { Column { SettingLabel(stringResource(R.string.nav_perapp_t)) } }
        MetroTextField(query, { query = it }, stringResource(R.string.search_apps), Modifier.testTag("gestures:perapp:query"))
        val choices = remember(env.apps, query, o.perApp) {
            val byPackage = env.apps.filter { it.packageName != null }.distinctBy { it.packageName }
            if (query.isBlank()) byPackage.filter { it.packageName in o.perApp } else AppSearch.filter(byPackage, query).take(PER_APP_SHOWN)
        }
        choices.forEach { app ->
            val pkg = app.packageName ?: return@forEach
            val current = o.perApp[pkg] ?: 0
            Row(
                Modifier.fillMaxWidth().testTag("gestures:perapp:$pkg").metroPress(onClick = {
                    val next = colours[(colours.indexOf(current) + 1) % colours.size]
                    set { it.copy(perApp = if (next == 0) it.perApp - pkg else it.perApp + (pkg to next)) }
                }).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetroText(app.label, size = 18.sp, modifier = Modifier.weight(1f))
                androidx.compose.foundation.layout.Box(Modifier.size(28.dp).background(if (current == 0) Color.Transparent else Color(current)))
            }
        }
        if (o.perApp.isNotEmpty()) {
            SettingHint(stringResource(R.string.nav_perapp_n, o.perApp.size))
            ActionSetting(stringResource(R.string.nav_perapp_clear), { set { it.copy(perApp = emptyMap()) } }, tag = "gestures:perapp:clear")
        }
        SettingHint(stringResource(R.string.nav_perapp_h))
    }
}

private const val PER_APP_SHOWN = 30

/** What the phone tells the bar, in a few lines: the mode of navigation, the height of its own bar, whether its buttons are at the side, the blur, the service. */
@Composable
private fun NavDiagnostics() {
    val context = LocalContext.current
    val yes = stringResource(R.string.nav_yes)
    val no = stringResource(R.string.nav_no)
    val mode = when (android.provider.Settings.Secure.getInt(context.contentResolver, "navigation_mode", 0)) {
        0 -> stringResource(R.string.nav_diag_mode_3)
        1 -> stringResource(R.string.nav_diag_mode_2)
        else -> stringResource(R.string.nav_diag_mode_g)
    }
    val blur = android.os.Build.VERSION.SDK_INT >= 31 && context.getSystemService(android.view.WindowManager::class.java).isCrossWindowBlurEnabled
    val running = LockAccessibilityService.isRunning()
    Column(Modifier.testTag("gestures:navdiag"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SettingLabel(stringResource(R.string.nav_diag_t))
        SettingHint(stringResource(R.string.nav_diag_mode, mode))
        SettingHint(stringResource(R.string.nav_diag_height, NavBarOverlay.barHeight(context)))
        SettingHint(stringResource(R.string.nav_diag_side, if (NavBarOverlay.onSide(context)) yes else no))
        SettingHint(stringResource(R.string.nav_diag_blur, if (blur) yes else no))
        SettingHint(stringResource(R.string.nav_diag_service, stringResource(if (running) R.string.nav_running else R.string.nav_stopped)))
    }
}

/** The first time the bar is on: what it does, in three lines, and the button that says it was read (it never comes back). */
@Composable
fun NavFirstRun(barOn: Boolean) {
    val context = LocalContext.current
    val prefs = remember { com.metrowin.launcher.data.Prefs.open(context, NavBarOptions.FILE) }
    var seen by remember { mutableStateOf(prefs.getBoolean("firstRunSeen", false)) }
    if (!barOn || seen) return
    Column(Modifier.testTag("gestures:navfirst"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SettingLabel(stringResource(R.string.nav_first_t))
        SettingHint(stringResource(R.string.nav_first_b))
        ActionSetting(stringResource(R.string.nav_first_ok), { seen = true; prefs.edit().putBoolean("firstRunSeen", true).apply() }, tag = "gestures:navfirst:ok")
    }
}
