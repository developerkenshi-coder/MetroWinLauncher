package com.metrowin.launcher.ui.mini

import android.app.ActivityOptions
import com.metrowin.launcher.ui.components.PageMaxWidth
import com.metrowin.launcher.ui.components.PageMaxWidthPanes
import com.metrowin.launcher.ui.components.centeredContent
import com.metrowin.launcher.ui.components.pageSide
import android.app.ActivityManager
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.metrowin.launcher.data.BatteryInfo
import com.metrowin.launcher.data.StatusItem
import com.metrowin.launcher.gestures.LockAccessibilityService
import com.metrowin.launcher.ui.components.LocalMetroStatusBar
import com.metrowin.launcher.ui.components.MetroStatusBar
import com.metrowin.launcher.ui.components.metroStatusBarHeight
import com.metrowin.launcher.ui.components.rememberBroadcast
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.metrowin.launcher.ui.components.LocalAppTitle
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import com.metrowin.launcher.data.LauncherSettings
import com.metrowin.launcher.data.MiniApps
import com.metrowin.launcher.ui.theme.MetroAccents
import androidx.compose.ui.graphics.toArgb
import com.metrowin.launcher.data.Prefs
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalOled
import com.metrowin.launcher.ui.theme.LocalStyle
import com.metrowin.launcher.ui.theme.pageIsLight
import androidx.lifecycle.lifecycleScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import com.metrowin.launcher.ui.components.AppBarOptions
import com.metrowin.launcher.ui.components.BarHost
import com.metrowin.launcher.ui.components.LocalBarHost
import androidx.compose.ui.platform.LocalHapticFeedback
import com.metrowin.launcher.ui.anim.rememberMetroHaptics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrowin.launcher.R
import com.metrowin.launcher.photos.VaultAuth
import androidx.compose.foundation.layout.padding
import com.metrowin.launcher.data.IconLoader
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.notifications.OverlayTheme
import com.metrowin.launcher.data.MetroSound
import com.metrowin.launcher.ui.anim.MetroSoundPlayer
import com.metrowin.launcher.ui.anim.rotateOnTurn
import com.metrowin.launcher.ui.gesture.twoFingerSwipe
import com.metrowin.launcher.ui.components.cutoutSidesPadding
import com.metrowin.launcher.ui.components.LocalBottomBarsPadded
import com.metrowin.launcher.ui.components.navigationBarsPaddingWithButtons
import com.metrowin.launcher.ui.components.navigationSidesPadding
import com.metrowin.launcher.ui.components.topBarsPadding
import com.metrowin.launcher.ui.theme.pageBackground

/**
 * The shell of a mini app of the launcher: an activity of its own in the look of the launcher (accent, light or dark, style), edge to
 * edge. Back leaves the app unless [Content] handles it first (a `BackHandler`).
 */
abstract class MiniActivity : ComponentActivity() {
    @Composable
    protected abstract fun Content()

    private val turn by lazy { PageTurn(intent.getBooleanExtra(PageTurn.EXTRA, false) || intent.getBooleanExtra(PageTurn.INSIDE, false)) }

    /** The question "close it or keep it open" is on screen (see [MiniLeave]). */
    private var askLeave by mutableStateOf(false)

    /** This app started another one (or an app of the phone) and stays open under it: leaving is no "leave". */
    private var handover = false

    /** The page was turned away to leave it open in the background: it faces the screen again when it comes back. */
    private var parked = false

    private val fromLauncher get() = intent.hasExtra(PageTurn.EXTRA)

    /** True for an app that shows nothing until the person proves themselves with the fingerprint or the PIN of the phone (see [VaultAuth]); read at each start and stop. */
    protected open fun lockWanted(): Boolean = false

    private var locked by mutableStateOf(false)

    // The lock screen of a phone before Android 10 answers here (later ones have the dialog of the platform).
    private val keyguard = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { VaultAuth.legacyResult(it.resultCode == RESULT_OK) }

    /** Asks for the fingerprint or the PIN of the phone; [onResult] gets true only when they proved themselves (an app that guards a part of itself, see [VaultAuth]). */
    fun askLock(onResult: (Boolean) -> Unit) = VaultAuth.authenticate(this, getString(R.string.mini_lock_title), getString(R.string.mini_lock_hint), { keyguard.launch(it) }, onResult)

    private fun unlock() {
        VaultAuth.authenticate(this, getString(R.string.mini_lock_title), getString(R.string.mini_lock_hint), { keyguard.launch(it) }) { ok -> if (ok) locked = false }
    }

    /** The settings in use; read again at each start, and whenever they are saved while this app is on screen (the launcher is in this process). */
    private var settings by mutableStateOf(LauncherSettings())
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> settings = SettingsStore.of(this).load() }

    /** The sounds of Start (the same setting): a glide up when the app opens and down when it closes. Made only when the setting is on. */
    private var sounds: MetroSoundPlayer? = null
    private var closeSounded = false

    private fun sound(which: MetroSound) {
        if (!settings.metroSounds) return
        (sounds ?: MetroSoundPlayer(this).also { sounds = it; Thread { it.prepare() }.start() }).play(which)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        settings = SettingsStore.of(this).load()
        com.metrowin.launcher.data.TabletOptions.load(this)
        // A turn of the screen does not lock again (see onSaveInstanceState).
        locked = savedInstanceState?.getBoolean(UNLOCKED) != true && lockWanted() && VaultAuth.available(this)
        // Not again when the screen only turns or the font changes and the app is made anew.
        if (savedInstanceState == null) sound(MetroSound.Open)
        setContent {
            // An app the user gave its own accent (Settings, Theme) opens in it; the others follow the theme.
            val own = MiniApps.activities.entries.firstOrNull { it.value.isAssignableFrom(javaClass) }?.key?.let { settings.miniAccents[it] }?.let { MetroAccents[it] }
            // The look of the bar this app chose for itself (a long press on its "…"), if any, over the one of the launcher.
            val miniId = remember { com.metrowin.launcher.recents.OpenMiniApps.idOf(javaClass) }
            val styleTick = AppBarOptions.styleTick
            val effective = remember(settings, miniId, styleTick) { AppBarOptions.styleFor(this@MiniActivity, miniId)?.let { settings.copy(actionBar = it) } ?: settings }
            OverlayTheme(effective, remember { IconLoader(applicationContext) }, own) {
                // Light page: dark icons in the bars. The page knows its real color up there (look, accent, wallpaper), so this follows it.
                val light = pageIsLight(LocalStyle.current.kind, LocalMetroColors.current, LocalAccent.current, LocalOled.current)
                val accent = LocalAccent.current.toArgb() or 0xFF000000.toInt()
                LaunchedEffect(light) {
                    val bar = if (light) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT) else SystemBarStyle.dark(Color.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
                }
                // The Recents of Android show the name of the app and the accent of the theme.
                LaunchedEffect(accent) {
                    @Suppress("DEPRECATION")
                    setTaskDescription(ActivityManager.TaskDescription(title.toString(), null as Bitmap?, accent))
                }
                val swipe = with(LocalDensity.current) { HOME_SWIPE.toPx() }
                // The bar of Windows Phone inside the app, if asked; the bar over the apps (when it works) already covers this one.
                val overApps = remember(settings.metroStatusBarOverApps) { settings.metroStatusBarOverApps && LockAccessibilityService.isEnabled(this@MiniActivity) }
                val ownBar = settings.metroStatusBar && settings.miniStatusBar && !overApps
                DisposableEffect(ownBar) {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    if (ownBar) controller.hide(WindowInsetsCompat.Type.statusBars()) else controller.show(WindowInsetsCompat.Type.statusBars())
                    onDispose { }
                }
                CompositionLocalProvider(
                    LocalMetroStatusBar provides if (ownBar) metroStatusBarHeight() else 0.dp,
                    LocalAppTitle provides title.toString(),
                    com.metrowin.launcher.ui.components.LocalAppBarId provides miniId,
                    LocalHapticFeedback provides rememberMetroHaptics(settings.tapHaptics, settings.vibrationStrength),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        TurnPage(turn, onBack = ::leave) {
                            BackHandler(onBack = ::leave)
                            // Two fingers up or down close the app and go back to Start (the gesture of Start's own two-finger actions; off by default).
                            Box(Modifier.twoFingerSwipe(settings.miniHomeSwipe, swipe, onDown = ::leave, onUp = ::leave).rotateOnTurn()) {
                                if (locked) MiniLockGate(::unlock) else Content()
                            }
                        }
                        if (ownBar) MiniStatusBar(settings, Modifier.align(Alignment.TopStart))
                        if (askLeave) MiniLeaveDialog(title.toString(), onClose = { answered(true, it) }, onKeep = { answered(false, it) })
                    }
                }
            }
        }
    }

    @Suppress("RestrictedApi") // as in MainActivity: a public method of Activity
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        com.metrowin.launcher.ui.tablet.TabletKeys.before(this, event) || super.dispatchKeyEvent(event) || com.metrowin.launcher.ui.tablet.TabletKeys.after(event)

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        com.metrowin.launcher.ui.tablet.TabletKeys.note(event.metaState)
        return super.dispatchTouchEvent(event)
    }

    @androidx.annotation.RequiresApi(24)
    override fun onProvideKeyboardShortcuts(data: MutableList<android.view.KeyboardShortcutGroup>, menu: android.view.Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data += com.metrowin.launcher.ui.tablet.TabletKeys.shortcutGroup(this)
    }

    override fun onResume() {
        super.onResume()
        handover = false
        if (parked) { parked = false; turn.face(lifecycleScope, animated = false) }
        com.metrowin.launcher.recents.OpenMiniApps.resumed(this)
    }

    // The picture for the card in the recent apps (only when the user allowed it, see MiniThumbs).
    override fun onPause() {
        // No picture of an app that asks for the lock.
        if (!lockWanted()) com.metrowin.launcher.recents.MiniThumbs.capture(this)
        rememberWindow()
        super.onPause()
    }

    /** A free window is opened next time where this one was left. */
    private fun rememberWindow() {
        // The windowing mode has no public getter: split screen is "multi window" too, and its place must not be kept.
        if (android.os.Build.VERSION.SDK_INT < 30 || !isInMultiWindowMode || "mWindowingMode=freeform" !in resources.configuration.toString()) return
        val b = windowManager.currentWindowMetrics.bounds
        com.metrowin.launcher.data.TabletApps.saveArea(this, javaClass.name, com.metrowin.launcher.data.Area(b.left, b.top, b.right, b.bottom))
    }

    override fun onStart() {
        super.onStart()
        settings = SettingsStore.of(this).load()
        Prefs.main(this).registerOnSharedPreferenceChangeListener(settingsListener)
    }

    override fun onDestroy() {
        if (isFinishing) com.metrowin.launcher.recents.OpenMiniApps.gone(this)
        // The close sound is short but is played as the window goes: give it the time before the pool is let go.
        sounds?.let { player -> android.os.Handler(mainLooper).postDelayed({ player.release() }, SOUND_TAIL_MS) }
        super.onDestroy()
    }

    override fun onStop() {
        Prefs.main(this).unregisterOnSharedPreferenceChangeListener(settingsListener)
        // Leaving the app (not a turn of the screen, not a picker this app started) shuts it again.
        if (!isChangingConfigurations && !handover && lockWanted() && VaultAuth.available(this)) locked = true
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(UNLOCKED, !locked && isChangingConfigurations)
    }

    /**
     * Back, or the two-finger swipe: the app is not closed. It stays open in the background unless the user is asked (see [MiniLeave]); only a
     * screen that is not a mini app of [MiniApps] (the recent apps, the power menu) simply ends.
     */
    internal fun leave() {
        val id = com.metrowin.launcher.recents.OpenMiniApps.idOf(javaClass) ?: return finish()
        when (MiniLeave.decide(this, id, fromLauncher)) {
            MiniLeave.Action.Ask -> { askLeave = true; turn.face(lifecycleScope, animated = true) }
            MiniLeave.Action.Close -> finish()
            MiniLeave.Action.Keep -> keepOpen()
        }
    }

    private fun answered(close: Boolean, remember: Boolean) {
        askLeave = false
        if (remember) com.metrowin.launcher.recents.RecentsOptions.rememberLeave(this, close)
        if (close) finish() else keepOpen()
    }

    /** To Start (or to the app that opened this one) with this app left open; its card in the recent apps closes it. */
    private fun keepOpen() {
        parked = true
        if (fromLauncher && isTaskRoot) returnToLauncher(true) else moveTaskToBack(true)
    }

    // The user went to Start or to another app by himself: Start asks about it (see MainActivity). Not when this app started the other one.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!handover && fromLauncher && !isFinishing) com.metrowin.launcher.recents.OpenMiniApps.idOf(javaClass)?.let { com.metrowin.launcher.recents.OpenMiniApps.leftNow(it) }
    }

    @Suppress("DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        handover = true
        // A page of the launcher opened from a page that turned turns in too, not with the window animation of Android.
        val inside = turn.on && intent.component?.let { it.packageName == packageName && isMiniPage(it.className) } == true
        super.startActivityForResult(
            if (inside) intent.putExtra(PageTurn.INSIDE, true) else intent,
            requestCode,
            if (inside) options ?: ActivityOptions.makeCustomAnimation(this, 0, R.anim.launcher_hold).toBundle() else options,
        )
    }

    private fun isMiniPage(name: String) = runCatching { MiniActivity::class.java.isAssignableFrom(Class.forName(name)) }.getOrDefault(false)

    /** The cross of the recent apps: the app ends without the page turn, the sound or a trip back to Start (the recent apps are in front, not this app). */
    fun endQuietly() {
        closeSounded = true
        super.finish()
    }

    /** With the original animation the page turns away first, and the window closes without its own animation. */
    override fun finish() {
        if (!closeSounded) { closeSounded = true; sound(MetroSound.Close) }
        if (!turn.leave(lifecycleScope) { returnToLauncher(); super.finish(); overridePendingTransition(0, 0) }) { returnToLauncher(); super.finish() }
    }

}

/** The narrowest frame that puts the bar at its side. */
private val RAIL_FROM = 700.dp

/**
 * The page of a mini app: the background of the look in use, clear of the bars and of the camera hole. [backdrop] draws the page
 * behind it (a cover, a picture): the default is the background of the look; pass `{ this }` for none, when the content draws its own.
 * The sides of the content: see [miniPageSide], which the screens use in place of a fixed 24 dp.
 */
@Composable
fun MiniFrame(
    modifier: Modifier = Modifier,
    backdrop: @Composable Modifier.() -> Modifier = { pageBackground() },
    /** The page is lifted by the keyboard. */
    ime: Boolean = false,
    /** The page has two panes side by side: it goes as wide as [PageMaxWidthPanes], not the 640 dp of a single column. */
    panes: Boolean = false,
    /** The page takes the whole window, however wide: a map is not a column of text. */
    full: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    // shortcut: this frame adds only what "wide" says, because the screens have their own 24 dp inside; they move to miniPageSide(24.dp) one by one.
    // The bar of the screen (if it has one) tells the frame when it is open, so that a touch on the page closes it, and a list scrolled down takes it away.
    val host = remember { BarHost() }
    val choices = AppBarOptions.current()
    var top by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.then(modifier).fillMaxSize().backdrop().onGloballyPositioned { top = it.positionInWindow().y }
            .then(if (choices.hideOnScroll) Modifier.nestedScroll(host.connection) else Modifier)
            .onPreviewKeyEvent { event ->
                val letter = event.key.nativeKeyCode.let { android.view.KeyEvent.keyCodeToString(it).removePrefix("KEYCODE_") }.singleOrNull()
                val action = if ((event.isCtrlPressed || event.isMetaPressed) && event.type == KeyEventType.KeyDown && letter != null) host.shortcuts[letter] else null
                action?.invoke() != null
            },
    ) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
        // Only a frame as wide as a page of its own has room for the bar at its side: a pane of two keeps it below.
        val roomy = maxWidth >= RAIL_FROM
        host.railOn = remember(context, configuration, roomy) { roomy && com.metrowin.launcher.data.TabletOptions.active(context) && configuration.screenWidthDp > configuration.screenHeightDp }
        CompositionLocalProvider(LocalBarHost provides host) {
            androidx.compose.foundation.layout.Row(Modifier.fillMaxSize()) {
            if (host.railOn) com.metrowin.launcher.ui.components.BarRail(host)
            Column(
                Modifier.weight(1f).fillMaxSize().topBarsPadding().then(if (LocalBottomBarsPadded.current) Modifier.navigationSidesPadding() else Modifier.navigationBarsPaddingWithButtons()).then(if (ime) Modifier.imePadding() else Modifier)
                    .cutoutSidesPadding().then(if (full) Modifier else Modifier.centeredContent(if (panes) PageMaxWidthPanes else PageMaxWidth).padding(horizontal = pageSide(0.dp))).padding(contentPadding),
                verticalArrangement = verticalArrangement,
                content = content,
            )
            }
        }
        if (host.open) {
            // A touch above the bar closes it and does nothing else (the bar itself is below this and stays touchable).
            Box(
                Modifier.fillMaxWidth().height(with(density) { (host.barTop - top).coerceAtLeast(0f).toDp() }).testTag("appbar:scrim")
                    .pointerInput(Unit) { detectTapGestures { host.close?.invoke() } },
            )
        }
    }
}

/** The status bar of Windows Phone over the top of a mini app (the pages start under it, see `LocalMetroStatusBar`). */
@Composable
private fun MiniStatusBar(settings: LauncherSettings, modifier: Modifier) {
    val context = LocalContext.current
    // The percentage follows Android's own: the phone says every change, and the first answer comes at once (the broadcast is sticky).
    val intent = rememberBroadcast(Intent.ACTION_BATTERY_CHANGED)
    val battery = remember(intent) { intent?.let { BatteryInfo.from(it, context) } ?: BatteryInfo.read(context) }
    MetroStatusBar(battery, modifier, hidden = StatusItem.hiddenIds(settings.statusBarHidden), chargeAnimation = settings.chargeAnimation, mainSim = settings.statusMainSim)
}

/** What an app that asks for the lock shows until it is opened: the question comes by itself, and a button asks it again. */
@Composable
private fun MiniLockGate(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    MiniFrame(verticalArrangement = Arrangement.Center, contentPadding = PaddingValues(horizontal = 24.dp)) {
        com.metrowin.launcher.ui.components.MetroText(androidx.compose.ui.res.stringResource(com.metrowin.launcher.R.string.mini_lock_title), size = 34.sp, weight = androidx.compose.ui.text.font.FontWeight.Light)
        com.metrowin.launcher.ui.components.MetroButton(androidx.compose.ui.res.stringResource(com.metrowin.launcher.R.string.mini_lock_open), Modifier.fillMaxWidth().padding(top = 16.dp).testTag("mini:unlock")) { onUnlock() }
    }
}

private const val UNLOCKED = "unlocked"
private const val SOUND_TAIL_MS = 600L
private val HOME_SWIPE = 96.dp
