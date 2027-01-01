package com.metrowin.launcher

import com.metrowin.launcher.ui.actioncenter.MetroToast
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Display
import android.view.FrameMetrics
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import com.metrowin.launcher.data.PerfJournal
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.metrowin.launcher.ui.components.BurnInShift
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.metrowin.launcher.data.LauncherSettings
import kotlinx.coroutines.launch
import com.metrowin.launcher.data.DisplayModeInfo
import com.metrowin.launcher.data.RefreshChoice
import com.metrowin.launcher.data.RefreshRate

/** The Home screen. Android starts it for the Home button because of the HOME category in the manifest. */
class MainActivity : ComponentActivity() {
    private val viewModel: LauncherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        applyDisplaySettings(viewModel.settings.value)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.settings.collect(::applyDisplaySettings) }
                // Saving battery gives the 120 Hz up, and the phone's own rate takes over.
                launch {
                    viewModel.powerSaving.collect {
                        saving = it
                        requestHighestRefreshRate()
                    }
                }
            }
        }
        // Started by something that asked for a screen (the settings): a recreated activity gets the same intent again, and does not ask twice.
        if (savedInstanceState == null) openWhatTheIntentAsks(intent)
        // The time from the start of the process to the first frame (a young process is a cold start), for the bug ticket.
        timeNextFrame("start.firstFrame", Process.getStartElapsedRealtime(), "processAge=${SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()}ms")
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            // Against burn-in: everything moves a few pixels every minute (see [BurnIn]).
            BurnInShift(settings.antiBurnIn) { LauncherApp(viewModel) }
        }
    }

    /** Writes how long the next frame takes to come after [from] (a time of [SystemClock.elapsedRealtime]), see [PerfJournal]. */
    private fun timeNextFrame(label: String, from: Long, extra: String = "") {
        val decor = window.decorView
        var done = false
        val listener = object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                if (done) return
                done = true
                PerfJournal.note(label, SystemClock.elapsedRealtime() - from, extra)
                decor.post { decor.viewTreeObserver.removeOnDrawListener(this) }
            }
        }
        decor.viewTreeObserver.addOnDrawListener(listener)
    }

    /**
     * A frame that took long, with where the time went: [FrameMetrics.UNKNOWN_DELAY_DURATION] is the main thread busy before the frame began, "anim" is the
     * frame callbacks (the composition of Compose runs there), layout and draw are the views, gpu is the hand-over to the screen. Off the main thread, and only while the launcher is on screen.
     */
    private val frameWatch = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        fun ms(metric: Int) = metrics.getMetric(metric) / 1_000_000
        val total = ms(FrameMetrics.TOTAL_DURATION)
        if (total >= SLOW_FRAME_MS) {
            PerfJournal.note(
                "frame", total,
                "wait=${ms(FrameMetrics.UNKNOWN_DELAY_DURATION)} input=${ms(FrameMetrics.INPUT_HANDLING_DURATION)} anim=${ms(FrameMetrics.ANIMATION_DURATION)} layout=${ms(FrameMetrics.LAYOUT_MEASURE_DURATION)} " +
                    "draw=${ms(FrameMetrics.DRAW_DURATION)} sync=${ms(FrameMetrics.SYNC_DURATION)} gpu=${ms(FrameMetrics.COMMAND_ISSUE_DURATION) + ms(FrameMetrics.SWAP_BUFFERS_DURATION)}",
            )
        }
    }

    private val frameThread by lazy { HandlerThread("perf-frames").apply { start() } }

    override fun onStart() {
        super.onStart()
        window.addOnFrameMetricsAvailableListener(frameWatch, Handler(frameThread.looper))
        // The phone stopped the service of the buttons to save battery: said once, with what to do.
        // Looked at a few seconds later: right after the launcher starts the service is still being connected, and it would be told it was stopped.
        window.decorView.postDelayed({
            if (isFinishing) return@postDelayed
            if (com.metrowin.launcher.gestures.LockAccessibilityService.barStopped(this)) com.metrowin.launcher.ui.actioncenter.MetroToast.show(this, R.string.nav_stopped_note)
            else if (com.metrowin.launcher.gestures.LockAccessibilityService.barTurnedOff(this)) com.metrowin.launcher.ui.actioncenter.MetroToast.show(this, R.string.nav_service_off_note)
        }, STOPPED_CHECK_MS)
    }

    private fun openWhatTheIntentAsks(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_SETTINGS, false)) {
            viewModel.settingsPageAsked = intent.getStringExtra(EXTRA_SETTINGS_PAGE)
            viewModel.requestSettings()
        }
        if (intent.getBooleanExtra(EXTRA_VOICE, false)) viewModel.requestVoice()
        if (intent.getBooleanExtra(EXTRA_VPN_CHOICE, false)) viewModel.requestVpnChoice()
        if (intent.getBooleanExtra(EXTRA_SEARCH, false)) viewModel.requestSearch()
        if (intent.getBooleanExtra(EXTRA_ACTION_CENTER, false)) viewModel.requestActionCenter()
        // A note or a contact of a mini app asks to be kept on Start (see [StartPin]).
        intent.getStringExtra(EXTRA_PIN_URI)?.let { viewModel.pinFromApp(it, intent.getStringExtra(EXTRA_PIN_LABEL).orEmpty(), intent.getStringExtra(EXTRA_PIN_PHOTO)) }
        // An album of the Photo hub asks for a tile of its own: an info tile that turns the photos of that folder.
        intent.getStringExtra(EXTRA_PIN_ALBUM)?.let { viewModel.pinAlbum(it, intent.getStringExtra(EXTRA_PIN_LABEL).orEmpty()) }
        // An event of the calendar asks for a countdown tile to its day.
        if (intent.hasExtra(EXTRA_PIN_COUNTDOWN)) {
            viewModel.addCountdown(intent.getStringExtra(EXTRA_PIN_LABEL).orEmpty(), intent.getLongExtra(EXTRA_PIN_COUNTDOWN, 0L), 0)
            MetroToast.show(this, R.string.pin_done)
        }
        // An app just installed from a mini app asks to be put on Start (the banner after an install).
        intent.getStringExtra(EXTRA_PIN_PACKAGE)?.let { viewModel.pinPackage(it) }
        // "Share" in any browser lists the launcher: the page is pinned to Start.
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val shared = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val link = Regex("https?://\\S+").find(shared)?.value
            val title = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
            val pinned = link != null && viewModel.pinSite(title, link, 0)
            MetroToast.show(this, if (pinned) R.string.share_pinned else R.string.share_not_a_link)
        }
    }

    private var refreshChoice = RefreshChoice.Dynamic
    private var saving = false

    /** When the screen was last touched, or the launcher came on screen (uptime), for the high refresh rate. */
    private var lastTouchAt = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val idleCheck = Runnable { requestHighestRefreshRate() }

    /** The settings lock the rotation to portrait (the start on a phone), free it or fix landscape, and choose the refresh rate. */
    private fun applyDisplaySettings(settings: LauncherSettings) {
        if (requestedOrientation != settings.orientation.requested) requestedOrientation = settings.orientation.requested
        refreshChoice = settings.refreshRate
        requestHighestRefreshRate()
    }

    /** Called with the result of a widget's own setup screen (see [com.metrowin.launcher.data.WidgetService.configure]). */
    var onWidgetConfigured: ((resultCode: Int) -> Unit)? = null

    @Suppress("OVERRIDE_DEPRECATION") // the widget host still answers through onActivityResult
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CONFIGURE_WIDGET) onWidgetConfigured?.invoke(resultCode)
    }

    override fun onResume() {
        super.onResume()
        // Coming on screen is the time of the entry animations: the same as a touch. The display can also change under us
        // (a foldable opened, an external screen).
        touched()
        com.metrowin.launcher.gestures.LockAccessibilityService.launcherFront(true)
        // A hub album can give the Start background, a new picture each day.
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) { com.metrowin.launcher.photos.StartRotation.pickIfDue(applicationContext) }
        timeNextFrame("start.resumeFrame", SystemClock.elapsedRealtime())
    }

    override fun onPause() {
        com.metrowin.launcher.gestures.LockAccessibilityService.launcherFront(false)
        super.onPause()
    }

    override fun onStop() {
        window.removeOnFrameMetricsAvailableListener(frameWatch)
        handler.removeCallbacks(idleCheck)
        super.onStop()
    }

    @androidx.annotation.RequiresApi(24)
    override fun onProvideKeyboardShortcuts(data: MutableList<android.view.KeyboardShortcutGroup>, menu: android.view.Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        data += com.metrowin.launcher.ui.tablet.TabletKeys.shortcutGroup(this)
    }

    /** Ctrl and the wheel: one column of tiles more or less. */
    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        val wheel = ev.getAxisValue(MotionEvent.AXIS_VSCROLL)
        if (ev.actionMasked == MotionEvent.ACTION_SCROLL && ev.metaState and KeyEvent.META_CTRL_ON != 0 && wheel != 0f &&
            com.metrowin.launcher.data.TabletOptions.on
        ) {
            viewModel.zoomColumns(if (wheel > 0) -1 else 1, resources.configuration.screenWidthDp)
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        com.metrowin.launcher.ui.tablet.TabletKeys.note(ev.metaState)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> touched()
            // The finger lifts: the rate is kept for the fling and the settling after it, then let go.
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                lastTouchAt = SystemClock.uptimeMillis()
                scheduleIdleCheck()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun touched() {
        val wasIdle = !RefreshRate.wantsHigh(true, false, lastTouchAt, SystemClock.uptimeMillis())
        lastTouchAt = SystemClock.uptimeMillis()
        if (wasIdle) requestHighestRefreshRate()
        scheduleIdleCheck()
    }

    private fun scheduleIdleCheck() {
        handler.removeCallbacks(idleCheck)
        handler.postDelayed(idleCheck, RefreshRate.IDLE_MS + IDLE_SLACK_MS)
    }

    /**
     * Asks for the fastest refresh rate the screen has (120 Hz and more) at its current resolution, while the screen is being
     * used, and for the slowest one that is still 60 Hz when it is not (see [RefreshRate.wantsHigh], [RefreshRate.atRest]).
     * Without the request Android keeps many phones at 60 Hz for apps that do not ask. The tile animations are time based, so
     * they run the same at any rate, only smoother. Where the phone cannot go between the rates without a flash, the rate is
     * simply kept as asked.
     */
    private fun requestHighestRefreshRate() {
        val wants = RefreshRate.wantsHigh(true, saving, lastTouchAt, SystemClock.uptimeMillis())
        if (saving) {
            releaseRefreshRequest()
            return
        }
        @Suppress("DEPRECATION")
        val screen = (if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay) ?: return
        fun Display.Mode.info() = DisplayModeInfo(
            modeId, physicalWidth, physicalHeight, refreshRate,
            if (Build.VERSION.SDK_INT >= 31) alternativeRefreshRates.toList() else emptyList(),
        )
        val current = screen.mode.info()
        val modes = screen.supportedModes.map { it.info() }
        if (refreshChoice == RefreshChoice.Sixty) {
            val sixty = RefreshRate.sixty(current, modes) ?: return releaseRefreshRequest()
            requestMode(sixty.id)
            if (Build.VERSION.SDK_INT >= 35) window.decorView.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_NORMAL)
            return
        }
        val best = RefreshRate.best(current, modes) ?: return
        if (refreshChoice == RefreshChoice.Max || wants || !RefreshRate.canLeave(current)) {
            requestMode(best.id)
            if (Build.VERSION.SDK_INT >= 35) window.decorView.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_HIGH)
        } else {
            // Nobody is touching it, and the screen can change rate cleanly: ask for the slowest rate that still looks smooth.
            // Only letting go would leave the choice to the phone, and one whose ceiling is 120 Hz stays there (measured on a vivo).
            val rest = RefreshRate.atRest(current, modes)
            if (rest == null) {
                releaseRefreshRequest()
            } else {
                requestMode(rest.id)
                // The mode alone is only a hint for the base mode (measured: the screen stayed at 120 Hz with it); the category is
                // what the display service weighs against the content. NORMAL is about 60 Hz, never the 30 of LOW.
                if (Build.VERSION.SDK_INT >= 35) window.decorView.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_NORMAL)
            }
        }
    }

    private fun requestMode(modeId: Int) {
        if (window.attributes.preferredDisplayModeId != modeId) {
            window.attributes = window.attributes.also { it.preferredDisplayModeId = modeId }
        }
    }

    private fun releaseRefreshRequest() {
        if (window.attributes.preferredDisplayModeId != 0) {
            window.attributes = window.attributes.also { it.preferredDisplayModeId = 0 }
        }
        if (Build.VERSION.SDK_INT >= 35) window.decorView.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE)
    }

    companion object {
        const val REQUEST_CONFIGURE_WIDGET = 0x4D58

        /** Boolean extra of the intent that starts the launcher: open its settings. */
        const val EXTRA_SETTINGS = "open_settings"

        /** Boolean extra of the intent that starts the launcher: open the search. */
        const val EXTRA_SEARCH = "open_search"

        private const val STOPPED_CHECK_MS = 6_000L

        /** A frame at least this long goes in the timing journal (see [PerfJournal]). */
        private const val SLOW_FRAME_MS = 100L

        /** Opens the voice search (the microphone of the search box). */
        const val EXTRA_VOICE = "open_voice"

        /** With [EXTRA_SETTINGS]: the name of the `SettingsSection` to open instead of the first screen. */
        const val EXTRA_SETTINGS_PAGE = "open_settings_page"

        /** Boolean extra of the intent that starts the launcher: open its own Action Center (a button of the navigation bar, with the launcher in front). */
        const val EXTRA_ACTION_CENTER = "open_action_center"

        /** Boolean extra of the intent that starts the launcher: ask which VPN app the VPN button opens. */
        const val EXTRA_VPN_CHOICE = "vpn_choice"

        /** String extras of the intent that starts the launcher to keep something on Start: its address (a note link or a contact) and its name. */
        const val EXTRA_PIN_URI = "pin_uri"
        const val EXTRA_PIN_LABEL = "pin_label"
        const val EXTRA_PIN_PHOTO = "pin_photo"
        const val EXTRA_PIN_PACKAGE = "pin_package"
        const val EXTRA_PIN_ALBUM = "pin_album"
        const val EXTRA_PIN_COUNTDOWN = "pin_countdown_day"

        /** The check for an idle screen comes a moment after the rate would run out. */
        private const val IDLE_SLACK_MS = 100L
    }

    /** The volume key whose press the panel took, so its release is taken too (and Android's own panel does not come on). */
    private var volumeKeyTaken = 0

    /**
     * The volume keys, while the launcher is on screen: the Metro panel moves what is sounding (see LauncherViewModel.onVolumeKey).
     * When the panel is off in the settings, or has nothing to move, Android handles them as always.
     */
    // The lint check on ComponentActivity.dispatchKeyEvent (a restricted override of a public method of Activity) is wrong for an app.
    @Suppress("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = event.keyCode
        if (key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN) {
            when (event.action) {
                KeyEvent.ACTION_DOWN ->
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && viewModel.onVolumeKey(raise = key == KeyEvent.KEYCODE_VOLUME_UP)) {
                        volumeKeyTaken = key
                        return true
                    }
                KeyEvent.ACTION_UP -> if (volumeKeyTaken == key) {
                    volumeKeyTaken = 0
                    return true
                }
            }
        }
        if (com.metrowin.launcher.ui.tablet.TabletKeys.before(this, event)) return true
        return super.dispatchKeyEvent(event) || com.metrowin.launcher.ui.tablet.TabletKeys.after(event)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        viewModel.icons.trim(level)
    }

    /**
     * Home pressed while the launcher is already running (the activity is singleTask). When another app was
     * on screen we are still stopped at this point: onStart comes right after.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openWhatTheIntentAsks(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            viewModel.onHomePressed(fromBackground = !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
            // The user left a mini app by Home: without the recent apps of the launcher in place of Android's, it asks whether to close it or keep it open.
            com.metrowin.launcher.recents.OpenMiniApps.takeLeft()?.let { id ->
                when (com.metrowin.launcher.ui.mini.MiniLeave.decide(this, id, true)) {
                    com.metrowin.launcher.ui.mini.MiniLeave.Action.Ask -> viewModel.askMini.value = id
                    com.metrowin.launcher.ui.mini.MiniLeave.Action.Close -> com.metrowin.launcher.recents.OpenMiniApps.close(id, context = this)
                    com.metrowin.launcher.ui.mini.MiniLeave.Action.Keep -> Unit
                }
            }
        }
    }
}
