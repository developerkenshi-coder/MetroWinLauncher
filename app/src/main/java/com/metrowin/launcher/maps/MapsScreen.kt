package com.metrowin.launcher.maps

import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clipToBounds
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import com.metrowin.launcher.R
import com.metrowin.launcher.data.ParkedCar
import com.metrowin.launcher.data.ParkedCarStore
import com.metrowin.launcher.data.SettingsStore
import com.metrowin.launcher.ui.actioncenter.MetroToast
import com.metrowin.launcher.ui.anim.metroPress
import com.metrowin.launcher.ui.components.AppBarItem
import com.metrowin.launcher.ui.components.Mark
import com.metrowin.launcher.ui.components.MetroProgressBar
import com.metrowin.launcher.ui.components.MetroText
import com.metrowin.launcher.ui.components.PageSwitch
import com.metrowin.launcher.ui.mini.MiniFrame
import com.metrowin.launcher.ui.theme.LocalAccent
import com.metrowin.launcher.ui.theme.LocalMetroColors
import com.metrowin.launcher.ui.theme.LocalReduceMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.ScaleBarOverlay
import org.osmdroid.views.overlay.compass.InternalCompassOrientationProvider
import org.osmdroid.views.overlay.gestures.RotationGestureOverlay
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File
import java.util.Date
import java.util.Locale

private sealed interface MapsDialog {
    data object Search : MapsDialog
    data object Offline : MapsDialog
    data object Layers : MapsDialog
    data object Options : MapsDialog
    data object Servers : MapsDialog
    data object Space : MapsDialog
    data object Health : MapsDialog
    data object Privacy : MapsDialog
    data object LocationOff : MapsDialog
    data object Guide : MapsDialog
    data object Legend : MapsDialog
    data object Prefs : MapsDialog
    data object Chips : MapsDialog
    data object City : MapsDialog
    data class Edit(val place: Place) : MapsDialog
}

/** What a place picked in the search is for, when the search was opened from the page Go. */
private enum class Pick { Start, Stop }

/**
 * The map in the way of Google Maps, drawn as Windows Phone: the map fills the screen with a search box and chips over it, a sheet of three heights for the
 * place, the results and the route, and a bar of four: Explore (the map), Go and Saved (pages over the map) and More (a menu in groups).
 */
@Composable
fun MapsScreen(incoming: Intent? = null, onIncomingDone: () -> Unit = {}) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val store = remember { MapsStore(context) }
    val parkedStore = remember { ParkedCarStore(context) }
    val accent = LocalAccent.current.toArgb() or 0xFF000000.toInt()
    val colors = LocalMetroColors.current
    val darkTheme = colors.dark
    var options by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") options
    fun on(option: MapsOption) = store.on(option)

    var favorites by remember { mutableStateOf(store.favorites()) }
    var home by remember { mutableStateOf(store.special("home")) }
    var work by remember { mutableStateOf(store.special("work")) }
    var parked by remember { mutableStateOf(parkedStore.load()) }
    // The place, the plan and the page live in the ViewModel (and in the saved state): see [MapsViewModel].
    val model: MapsViewModel = viewModel(factory = viewModelFactory { initializer { MapsViewModel(createSavedStateHandle()) } })
    var selected by model.selected
    var address by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var plan by model.plan
    var routes by remember { mutableStateOf<List<Route>>(emptyList()) }
    var routeIndex by remember { mutableIntStateOf(0) }
    var travel by remember { mutableStateOf(store.travel) }
    var routeFlags by remember { mutableIntStateOf(store.routeFlags) }
    var tuning by remember { mutableStateOf(store.tuning) }
    var recentRoutes by remember { mutableStateOf(store.recentRoutes()) }
    var times by remember { mutableStateOf<Map<Travel, Double>>(emptyMap()) }
    var mapPick by remember { mutableStateOf<Pick?>(null) }
    var focus by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var focusStep by remember { mutableIntStateOf(-1) }
    var animating by remember { mutableStateOf(false) }
    var climbs by remember { mutableStateOf<Map<Int, Pair<Double, Double>>>(emptyMap()) }
    var loopTurn by remember { mutableIntStateOf(0) }
    var heights by remember { mutableStateOf<List<Double>?>(null) }
    var busy by remember { mutableStateOf(false) }
    // The first time the squares of the map come together (MG100), then the guide; for someone who has seen the guide already the squares are not shown.
    var intro by remember { mutableStateOf(!store.seen("intro") && !store.seen("guide")) }
    var dialog by remember { mutableStateOf<MapsDialog?>(if (store.seen("guide") || intro) null else MapsDialog.Guide) }
    var page by model.page
    var more by remember { mutableStateOf(false) }
    var routesOpen by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf<Pick?>(null) }
    var searchFor by remember { mutableStateOf("") }
    var style by remember { mutableStateOf(MapStyle.of(store.style)) }
    var hiking by remember { mutableStateOf(store.hiking) }
    var useFile by remember { mutableStateOf(store.useFile) }
    var selectedFile by remember { mutableStateOf(store.fileName) }
    var files by remember { mutableStateOf(mapFiles(context)) }
    var cacheMb by remember { mutableIntStateOf(store.cacheMb) }
    var cacheBytes by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var servers by remember { mutableStateOf(store.servers) }
    val tr = remember {
        TransitSession(store).also { t ->
            // A trip that was being followed when the launcher was closed goes on where it was.
            TransitResume.decode(store.resumeTrip, System.currentTimeMillis())?.let { (trip, leg) -> t.plan = TPlan(listOf(trip), "", ""); t.leg = leg; t.guiding = true }
        }
    }
    LaunchedEffect(tr.guiding, tr.leg) { store.resumeTrip = if (tr.guiding) tr.shown?.let { TransitResume.encode(it, tr.leg) } else null }
    val news = remember { NewsSession(store) }
    val live = remember { LiveState() }
    val vehicleLayer = remember { VehicleLayer(density) }
    val stopsState = remember { StopsState() }
    val stopLayer = remember { StopLayer(density) { stop -> scope.launch { tr.openBoard(context, servers, TStop(stop.name, stop.id, stop.lat, stop.lon, 0L, 0L)) } } }
    var askStops by remember { mutableStateOf(false) }
    var hereLevel by remember { mutableIntStateOf(0) }
    val jr = remember { JourneyState(store, context) }
    var fix by remember { mutableStateOf<Location?>(null) }
    var follow by remember { mutableIntStateOf(0) }
    var compass by remember { mutableFloatStateOf(0f) }
    var zoomStep by remember { mutableIntStateOf(0) }
    // The drive lives in [NavSession] (it goes on without the screen); the screen only shows it.
    val navOn = NavSession.active
    val navPassed = NavSession.passed
    var navPrefs by remember { mutableStateOf(false) }
    var navBarPx by remember { mutableFloatStateOf(0f) }
    var navTopPx by remember { mutableFloatStateOf(0f) }
    var trackInfos by remember { mutableStateOf<Map<String, TrackInfo>>(emptyMap()) }
    var labels by remember { mutableStateOf(store.labels()) }
    var trackNames by remember { mutableStateOf(store.trackNames()) }
    var labelFilter by remember { mutableStateOf("") }
    var tool by remember { mutableStateOf<TrackTool?>(null) }
    var trashTrack by remember { mutableStateOf<File?>(null) }
    var trashRoute by remember { mutableStateOf<SavedRoute?>(null) }
    var mine by remember { mutableStateOf(store.myTracks) }
    var myLines by remember { mutableStateOf<List<MyLine>>(emptyList()) }
    // The clock of the zoom of the drive: when the map last zoomed by itself, and until when a zoom by hand is left alone.
    val zoomClock = remember { longArrayOf(0L, 0L) }
    val overviewJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    var recording by remember { mutableStateOf(Tracks.recording) }
    var tracks by remember { mutableStateOf(Tracks.list(context)) }
    var saved by remember { mutableStateOf(store.savedRoutes()) }
    var sheetLevel by remember { mutableIntStateOf(store.sheetLevel) }
    var sheetPx by remember { mutableFloatStateOf(0f) }
    var online by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(false) }
    val miles = on(MapsOption.Miles)
    var tapped by remember { mutableStateOf<Place?>(null) }
    var area by remember { mutableStateOf<AreaSearch?>(null) }
    var areaMoved by remember { mutableStateOf(false) }
    var chipIds by remember { mutableStateOf(store.chips) }
    var viewed by remember { mutableStateOf(store.viewed()) }
    var listIcons by remember { mutableStateOf(store.listIcons()) }
    val tapJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    // The request of a search, a route or a kind of place that is on its way: another one that starts calls it off (MT23), and its connection is closed.
    val netJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }

    val map = remember {
        MapsTiles.configure(context, store.cacheMb)
        MapView(context).apply {
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 2.0
            maxZoomLevel = 19.0
            isTilesScaledToDpi = true
            val last = store.view()
            controller.setZoom(last?.third ?: 5.0)
            controller.setCenter(GeoPoint(last?.first ?: 45.0, last?.second ?: 12.0))
        }
    }
    val gpsProvider = remember { GpsFirstProvider(context) }
    val me = remember { MyLocationNewOverlay(gpsProvider, map) }
    var gpsNote by remember { mutableStateOf(GpsNote.None) }
    val reduced = LocalReduceMotion.current
    val dotLayer = remember { LocationDot(accent, density, !reduced) }
    // One object while the three switches do not change: a new one each time would redraw everything that reads it.
    val lookContrast = on(MapsOption.Contrast); val lookCompact = on(MapsOption.Compact); val lookBig = on(MapsOption.BigButtons)
    val look = remember(lookContrast, lookCompact, lookBig) { MapsLook(lookContrast, lookCompact, lookBig) }
    val leftHand = on(MapsOption.LeftHand)
    val oneHand = on(MapsOption.OneHand)
    val config = LocalConfiguration.current
    val side = sheetSide(config.screenWidthDp, config.screenHeightDp)
    var dictated by remember { mutableIntStateOf(0) }
    val circle = remember {
        Polygon(map).apply {
            fillPaint.color = Color.argb(26, Color.red(accent), Color.green(accent), Color.blue(accent)); outlinePaint.color = Color.argb(150, Color.red(accent), Color.green(accent), Color.blue(accent))
            // The edge of the accuracy circle is dashed (MG6): it says "about here".
            outlinePaint.strokeWidth = 2 * density; outlinePaint.pathEffect = dashed(density); infoWindow = null
        }
    }
    val scale = remember { MetroScale(map, density) { store.set(MapsOption.Miles, !store.on(MapsOption.Miles)); options++ } }
    val zoomShown = remember { mutableStateOf<Double?>(null) }
    val rotation = remember { RotationGestureOverlay(map).apply { isEnabled = true } }
    // The box of the search is reduced to the lens while the finger drags the map, and comes back 2.5 s after it stops (MG21, with the option).
    var searchShrunk by remember { mutableStateOf(false) }
    val lastDrag = remember { longArrayOf(0L) }
    LaunchedEffect(searchShrunk) { while (searchShrunk) { delay(500); if (System.currentTimeMillis() - lastDrag[0] > 2500) searchShrunk = false } }
    val gestures = remember { Gestures({ map.controller.zoomOut() }, { if (follow > 0) follow = 0; if (store.on(MapsOption.SearchShrink)) { lastDrag[0] = System.currentTimeMillis(); searchShrunk = true } }, { follow != 2 }) }
    val compassProvider = remember { InternalCompassOrientationProvider(context) }
    var located by remember { mutableStateOf(hasLocationPermission(context)) }
    val firstFixWaiting = remember { booleanArrayOf(false) }
    /** The heading the map is turning to while it follows (NaN: none yet); the loop of the dot turns it there by steps. */
    val orientationGoal = remember { floatArrayOf(Float.NaN) }

    // The last position known: the dot's (or, in a drive, the drive's, whose GPS the dot rests for).
    fun here(): Place? = (me.myLocation?.let { it.latitude to it.longitude } ?: fix?.let { it.latitude to it.longitude })?.let { Place("", it.first, it.second) }

    fun listenToLocation() {
        located = true
        me.enableMyLocation()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        // A refusal is told (and after "don't ask again" the dialog never shows, so this is the only word the user gets).
        if (granted.values.any { it }) listenToLocation() else MetroToast.show(context, R.string.mt3_need_precise)
    }
    fun ask() = permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))

    // The messages of the map come one after the other (MG44), not one over the other: each stays a moment, the same twice in a row is one.
    val toasts = remember { ToastQueue() }
    val toastPing = remember { kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED) }
    LaunchedEffect(Unit) {
        for (ping in toastPing) while (true) { val text = toasts.next() ?: break; MetroToast.show(context, text); delay(ToastQueue.GAP_MS) }
    }
    fun say(text: String) { toasts.add(text); toastPing.trySend(Unit) }
    fun toast(id: Int) = say(context.getString(id))
    fun share(text: String) {
        runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    fun copy(text: String) {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("map", text))
        toast(R.string.mp_copied)
    }

    fun sharedFile(name: String, text: String): Uri = sharedFileUri(context, name, text)

    /** The pixels at the bottom of the map that the sheet will cover (at most half the screen), so that what is looked at stays above it. */
    fun cover(): Float = if (navOn || tr.guiding) (if (navOn) navBarPx else 0f) else if (side) 0f else sheetTargets(map.height.toFloat(), density)[sheetLevel.coerceAtMost(1)]

    /** The camera glides to the place, a little lower than the middle so that the sheet does not hide it. */
    fun goTo(place: Place, zoom: Double = 16.0, lift: Boolean = true) {
        map.controller.setZoom(zoom)
        var target = GeoPoint(place.lat, place.lon)
        if (lift && map.height > 0) {
            val pj = map.projection
            val at = pj.toPixels(target, null)
            pj.fromPixels(at.x, at.y + (cover() / 2).toInt()).let { target = GeoPoint(it.latitude, it.longitude) }
        }
        map.controller.animateTo(target)
    }

    /** The whole line in view, above the sheet and under the search box. */
    fun fit(line: List<Pair<Double, Double>>) {
        if (line.size < 2) return goTo(Place("", line.first().first, line.first().second))
        val box = BoundingBox.fromGeoPoints(line.map { GeoPoint(it.first, it.second) })
        val h = map.height.toDouble().coerceAtLeast(1.0)
        val (north, south) = padded(box.latNorth, box.latSouth, 120 * density / h, (cover() + 24 * density) / h)
        val wide = BoundingBox(north, box.lonEast, south, box.lonWest)
        map.post { map.zoomToBoundingBox(wide, true, (32 * density).toInt()) }
    }

    /** After a search the button "Search this area" waits for the map to be moved or zoomed far enough from where the search was made. */
    fun checkAreaMoved() {
        val a = area ?: return
        if (areaMoved) return
        val c = map.mapCenter as? GeoPoint ?: return
        val b = map.boundingBox
        if (a.moved(c.latitude, c.longitude, map.zoomLevelDouble, Geo.distance(c.latitude, b.lonWest, c.latitude, b.lonEast))) areaMoved = true
    }

    /** The camera takes a moment to settle on the results: the place of the search is noted after it, so that the settling is not taken for a move. */
    fun markArea(words: String?, kind: Nearby?) {
        area = null; areaMoved = false
        scope.launch {
            delay(1400)
            (map.mapCenter as? GeoPoint)?.let { area = AreaSearch(words, kind, it.latitude, it.longitude, map.zoomLevelDouble) }
        }
    }

    // --- the tiles: again whenever a choice that changes them changes
    // In the evening a drive darkens the map by itself (an option), so that it does not dazzle.
    val dark = navOn && NavMath.night(
        System.currentTimeMillis(), fix?.latitude ?: store.view()?.first, fix?.longitude ?: store.view()?.second, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
    )
    val night = dark && on(MapsOption.NavNight)
    val darkTiles = (on(MapsOption.DarkAuto) && darkTheme) || night || style == MapStyle.Dark
    val choice = TileChoice(
        if (darkTiles) MapStyle.Dark else style, servers.tiles,
        if (useFile) File(mapsDir(context), selectedFile).takeIf { it.exists() } else null,
        on(MapsOption.Fallback), on(MapsOption.TilesNet), on(MapsOption.WifiOnly),
    )
    val tint = on(MapsOption.AccentTint)
    // The layer of the walking trails is only made (a provider, threads, a SQLite file) while it is on, and let go of when it is not or when the network rules change.
    val hikingLayer: Overlay = remember(hiking, choice.net, choice.wifiOnly) { if (hiking) MapsTiles.hikingOverlay(context, choice) else object : Overlay() {} }
    DisposableEffect(hikingLayer) { onDispose { (hikingLayer as? org.osmdroid.views.overlay.TilesOverlay)?.onDetach(map) } }
    LaunchedEffect(choice.style, choice.custom, choice.file, choice.fallback, choice.net, choice.wifiOnly, tint, accent, colors.background, look.contrast, reduced) {
        val source = MapsTiles.sourceOf(choice)
        map.setTileProvider(MapsTiles.provider(context, choice, source))
        map.setUseDataConnection(choice.net)
        map.maxZoomLevel = minOf(19.0, source.maximumZoomLevel.toDouble())
        // The tiles that come in fade in (MG13); those that have not come yet are squares of the ground of the theme (MG12); the colors follow the look (MG14 to MG16).
        map.overlayManager.tilesOverlay = FadingTiles(map.tileProvider, context, map, reduced).apply {
            setLoadingDrawable(MapFilters.missing(context, colors.background.toArgb(), colors.foreground.toArgb()))
            setColorFilter(MapFilters.filter(choice.style, look.contrast, tint, accent))
        }
        map.invalidate()
    }

    // True from the start of the screen to its stop: the loops that only draw wait for it.
    val owner = LocalLifecycleOwner.current
    val awake = remember { MutableStateFlow(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { awake.value = true }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { awake.value = false }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        map.onResume()
        if (hasLocationPermission(context) && !NavSession.active) listenToLocation()
        GpsHealth.start(context, "screen")
        compassProvider.startOrientationProvider { degrees, _ -> if (dotLayer.turnTo(degrees)) map.postInvalidate() }
        options++
        parked = parkedStore.load()
        recording = Tracks.recording
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        me.disableMyLocation()
        GpsHealth.stop(context, "screen")
        compassProvider.stopOrientationProvider()
        (map.mapCenter as? GeoPoint)?.let { store.setView(it.latitude, it.longitude, map.zoomLevelDouble) }
        // The face of the tile of Start with a piece of the map (MG99): only while its switch is on, and never with the screen of the map kept secret.
        if (com.metrowin.launcher.data.MiniTiles.on(context, "maps") && !on(MapsOption.SecureScreen)) saveStartCrop(context, map) else com.metrowin.launcher.data.MiniTiles.cropFile(context).delete()
        map.onPause()
    }
    DisposableEffect(Unit) {
        val listener = object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean { checkAreaMoved(); return false }
            override fun onZoom(event: ZoomEvent?): Boolean {
                val step = map.zoomLevelDouble.toInt()
                // A light tick each time a pinch crosses a whole level, as a ruler (the zoom by the buttons or by a double touch is an animation and stays quiet).
                if (step != zoomStep && gestures.pinching) map.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                zoomStep = step
                if (gestures.pinching) zoomShown.value = Math.round(map.zoomLevelDouble * 10) / 10.0
                checkAreaMoved()
                // A zoom that the drive did not make is the user's: the drive leaves the zoom alone for twenty seconds.
                if (NavSession.active && System.currentTimeMillis() - zoomClock[0] > 1500) zoomClock[1] = System.currentTimeMillis() + 20_000
                return false
            }
        }
        map.addMapListener(listener)
        onDispose {
            map.removeMapListener(listener)
            compassProvider.destroy()
            map.onDetach()
            context.activity()?.window?.let { w -> w.attributes = w.attributes.also { it.screenBrightness = -1f } }
        }
    }

    // When the system is short of memory the pictures of the markers and the tiles kept in memory are let go (they come again when needed); the map itself stays.
    DisposableEffect(Unit) {
        val callbacks = object : android.content.ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                val trim = MapsTiles.trimFor(level)
                if (trim.art) ArtCache.clear()
                if (trim.tiles) map.tileProvider.clearTileCache()
            }
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) = Unit
            override fun onLowMemory() = onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        }
        context.registerComponentCallbacks(callbacks)
        onDispose { context.unregisterComponentCallbacks(callbacks) }
    }

    // The screen stays on during a drive, a little dimmer when the option asks for it.
    LaunchedEffect(navOn, options, dark, tr.guiding) {
        map.keepScreenOn = navOn || tr.guiding
        // The brightness of the window of the map only (no setting of the system, no permission): lower still at night.
        context.activity()?.window?.let { w -> w.attributes = w.attributes.also { it.screenBrightness = NavMath.brightness(navOn && on(MapsOption.Dim), dark) } }
        // With the option, the drive shows over the lock screen.
        context.activity()?.let { a ->
            val show = navOn && on(MapsOption.NavLock)
            // Android 8.1 and later have the call; Android 8.0 has the window flag.
            if (android.os.Build.VERSION.SDK_INT >= 27) a.setShowWhenLocked(show)
            else @Suppress("DEPRECATION") if (show) a.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED) else a.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    // The picture of the chosen place: the dot with its name, and a small bounce when it lands (the same picture, so that a zoom does not repeat it).
    val selectedArt = remember(selected, look.contrast, darkTiles) {
        selected?.let { sel ->
            val big = pin(context, "", MapsStyle.kindColor(sel.kind, MapsStyle.Red), sel.kind, look.contrast, PinSize.Large)
            labelled(context, big.drawable, sel.name, anchorY = 1f, dark = darkTiles).let { MarkerArt(BounceDrawable(map, it.drawable, !reduced), it.anchorX, it.anchorY) }
        }
    }

    /** The phone's position as a place that has a name (for the start of a route that was swapped, or a loop). */
    fun herePlace(): Place? = here()?.let { Place(context.getString(R.string.mp_my_position).replaceFirstChar { c -> c.uppercase() }, it.lat, it.lon) }

    fun unreachableText(mode: Travel) = when (mode) { Travel.Car -> R.string.mp3_unreach_car; Travel.Bike -> R.string.mp3_unreach_bike; Travel.Foot -> R.string.mp3_unreach_foot }

    fun findRoutes() {
        val start = plan.start ?: here()
        if (start == null) {
            toast(R.string.mp_no_location)
            if (!hasLocationPermission(context)) ask()
            return
        }
        val used = plan
        val stops = listOf(start) + used.stops
        val mode = travel
        val tune = tuning
        val chosen = RouteOptions(routeFlags).usable(servers)
        val exclude = chosen.exclude(mode)
        val profile = chosen.profile(mode)
        netJob[0]?.cancel()
        netJob[0] = scope.launch {
            busy = true
            var answer = netIo { MapsNet.answer(mode, stops, exclude, servers, profile) }
            // The server may not know how to leave things out: the route is asked again without, and the user is told.
            if (answer.routes == null && exclude.isNotEmpty() && !answer.unreachable) {
                answer = netIo { MapsNet.answer(mode, stops, "", servers, profile) }
                if (answer.routes != null) toast(R.string.mp_exclude_unsupported)
            }
            busy = false
            val list = answer.routes ?: return@launch toast(if (answer.unreachable) unreachableText(mode) else R.string.mp_route_failed)
            // Three at most, at your own pace; the shortest first when that was asked for.
            val shown = list.take(3).map { Trip.timed(it, mode, tune) }
            routes = shown
            tr.clear()
            jr.reset()
            routeIndex = Trip.pick(shown, chosen.has(RouteOptions.SHORT))
            heights = null
            selected = null
            dialog = null
            page = null
            // The map shows the whole route, not the position that follows you.
            follow = 0
            if (on(MapsOption.History)) { store.addRecentRoute(RecentRoute(mode, used.start, used.stops)); recentRoutes = store.recentRoutes() }
            used.stops.lastOrNull()?.let { end ->
                if (home?.same(end) == true) store.setModeFor("home", mode)
                if (work?.same(end) == true) store.setModeFor("work", mode)
            }
            fit(shown[routeIndex].points)
        }
    }

    /** Public transport: one request for the trips from the start (or where you are) to the end of the plan; with [cursor] the ones after or before the last search. */
    fun findTransit(cursor: String? = null) {
        val start = if (cursor != null) tr.from else plan.start ?: here()
        val end = if (cursor != null) tr.to else plan.stops.lastOrNull()
        if (start == null) {
            toast(R.string.mp_no_location)
            if (!hasLocationPermission(context)) ask()
            return
        }
        if (end == null) return
        // One search at a time: a newer one calls the older off, so the older answer cannot land over the newer.
        netJob[0]?.cancel()
        netJob[0] = scope.launch {
            val error = tr.search(context, servers, start, end, tuning.walkKmh, cursor)
            if (error != null) return@launch toast(error)
            routes = emptyList(); selected = null; dialog = null; page = null; follow = 0
            jr.carLeg = null
            tr.shown?.let { t -> fit(t.legs.flatMap { it.points }) }
        }
    }

    // A company chosen in the sheet of the trips: the same search again, asking for more trips.
    tr.research = {
        val a = tr.from
        val b = tr.to
        if (a != null && b != null) { netJob[0]?.cancel(); netJob[0] = scope.launch {
            val error = tr.search(context, servers, a, b, tuning.walkKmh)
            if (error != null) return@launch toast(error)
            tr.shown?.let { t -> fit(t.legs.flatMap { it.points }) }
        } }
    }

    /** One touch home (#16): the route from here to Home the way last used for it, or the trips from here when the way is public transport (the first one is the next vehicle). */
    fun backHome() {
        val target = home ?: run { page = MapsPage.Saved; return }
        plan = Plan(null, listOf(target))
        if (tr.selected) { tr.time = null; tr.arriveBy = false; findTransit() }
        else { store.modeFor("home")?.let { travel = it; store.travel = it }; findRoutes() }
    }

    /** The stops put in the order that makes the shortest way in a straight line (#11). */
    fun shortest() {
        val from = plan.start ?: herePlace()
        val order = Journey.shortest(from, plan.stops)
        if (order.indices.all { order[it] === plan.stops[it] }) return toast(R.string.mp10_shortest_same)
        val gain = Journey.straight(from, plan.stops) - Journey.straight(from, order)
        plan = Plan(plan.start, order)
        say(context.getString(R.string.mp10_shortest_done, distanceText(gain, miles = miles)))
    }

    /** The start and the end of the plan for a search of the extras, or null (with the question or the message already given) when one is missing or the switch is off. */
    fun extraEnds(): Pair<Place, Place>? {
        if (!on(MapsOption.RouteExtras)) { jr.dialog = JDialog.Ask; return null }
        val start = plan.start ?: here()
        if (start == null) { toast(R.string.mp_no_location); if (!hasLocationPermission(context)) ask(); return null }
        return start to (plan.stops.lastOrNull() ?: return null)
    }

    /** By car to a car park near the end, then on foot (#12). */
    fun parkWalk() {
        val (start, end) = extraEnds() ?: return
        val chosen = RouteOptions(routeFlags).usable(servers)
        scope.launch {
            jr.busy = true
            val r = jr.parkWalk(servers, tuning, Locale.getDefault().toLanguageTag(), context.getString(R.string.mp2_kind_parking), listOf(start) + plan.stops.dropLast(1), end, chosen.exclude(Travel.Car), chosen.profile(Travel.Car))
            jr.busy = false
            val found = r.route ?: return@launch toast(r.error)
            routes = listOf(found); routeIndex = 0; jr.reset(); tr.clear(); heights = null; selected = null; dialog = null; page = null; follow = 0; travel = Travel.Car
            fit(found.points)
        }
    }

    /** By car to a station on the way, then public transport (#13): needs the switch of public transport too. */
    fun parkRide() {
        val (start, end) = extraEnds() ?: return
        if (!on(MapsOption.PublicTransit)) { tr.ask = true; return }
        val chosen = RouteOptions(routeFlags).usable(servers)
        scope.launch {
            jr.busy = true
            val r = jr.parkRide(context, servers, tuning, Locale.getDefault().toLanguageTag(), context.getString(R.string.mp10_station), start, end, chosen.exclude(Travel.Car), chosen.profile(Travel.Car), tr)
            jr.busy = false
            val car = r.route ?: return@launch toast(r.error)
            routes = emptyList(); selected = null; dialog = null; page = null; follow = 0
            fit(car.points + (tr.shown?.legs?.flatMap { it.points } ?: emptyList()))
        }
    }

    /** The arrival going each way (#17): a few requests, once, when the user asks. */
    fun compareWays() {
        val start = plan.start ?: here()
        val end = plan.stops.lastOrNull() ?: return
        if (start == null) { toast(R.string.mp_no_location); if (!hasLocationPermission(context)) ask(); return }
        scope.launch { jr.compare(context, servers, tuning, start, end, on(MapsOption.PublicTransit)) }
    }

    /** A tap on the map, zoomed in: what is there (one request, with the option of the address on, after a moment so that taps in a row make one), on a card with no pin. */
    fun tapInfo(p: GeoPoint) {
        tapped = null
        tapJob[0]?.cancel()
        if (!on(MapsOption.Reverse) || map.zoomLevelDouble < 15.0 || mapPick != null) return
        tapJob[0] = scope.launch {
            delay(350)
            val language = Locale.getDefault().toLanguageTag()
            tapped = netIo { MapsNet.tapPlace(p.latitude, p.longitude, language, servers) }
        }
    }

    // The overlays are put together again whenever what they show changes; each group is made again only when its own inputs changed (see [LayerCache] and [LayerGroups]).
    val layers = remember { LayerCache<Overlay>() }
    LaunchedEffect(selected, plan, page) { model.keep() }
    // With the option the window is secure while a drive is on, on Saved and while Home or Work is shown (MT82).
    val secure = secureNeeded(on(MapsOption.SecureScreen), navOn, page == MapsPage.Saved, selected, home, work)
    LaunchedEffect(secure) { context.activity()?.window?.let { if (secure) it.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) else it.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) } }
    val overlayState = OverlayInputs(
        hiking, hikingLayer, style, navOn, navPassed, accent, look.contrast, darkTiles, zoomStep, mine, myLines, plan, routes, routeIndex, travel, heights, jr.tint, tr.shown, tr.plan, jr.carLeg, jr.station,
        favorites, home, work, parked, results, selected, selectedArt, focus,
    )
    val overlayActions = OverlayActions(
        fixed = listOf(rotation, gestures),
        // The style of public transport: a touch asks for the stops there (a stop is a small target, so a few steps around), when the switch is on.
        tap = { p, st ->
            if (st == MapStyle.Transport && on(MapsOption.PublicTransit)) { scope.launch { tr.openNear(context, servers, p.latitude, p.longitude, 150) }; true } else { tapInfo(p); false }
        },
        longPress = { p ->
            map.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            selected = Place(context.getString(R.string.mp_pin), p.latitude, p.longitude, kind = "pin")
        },
        pick = { p -> selected = p },
        chosen = { i -> routeIndex = i; heights = null },
        via = { from, route, grab, to ->
            val starts = listOf(from.start?.let { it.lat to it.lon } ?: route.points.first()) + from.stops.dropLast(1).map { it.lat to it.lon }
            plan = from.withVia(Trip.legOf(route.points, starts, grab), Place(context.getString(R.string.mp3_via_point), to.latitude, to.longitude))
            findRoutes()
        },
        moved = { selected = it },
    )
    LaunchedEffect(overlayState) {
        val env = OverlayEnv(map, context, density, overlayState, map.zoomLevelDouble, !reduced)
        val all = ArrayList<Overlay>(LayerGroups.assemble(layers, overlayState, env, overlayActions))
        stopLayer.accent = accent
        all += listOf(stopLayer, vehicleLayer, circle, dotLayer, scale)
        map.overlays.clear()
        map.overlays.addAll(all)
        map.invalidate()
    }
    SideEffect { scale.lift(if (navOn) navBarPx.toInt() else sheetPx.toInt()) }
    LaunchedEffect(darkTiles) { scale.look(darkTiles) }
    LaunchedEffect(miles) { scale.setUnitsOfMeasure(if (miles) ScaleBarOverlay.UnitsOfMeasure.imperial else ScaleBarOverlay.UnitsOfMeasure.metric); map.invalidate() }

    // The places seen lately (only with the history on), and the photos of places no longer saved taken away.
    LaunchedEffect(selected) {
        tapped = null
        val sel = selected ?: return@LaunchedEffect
        if (on(MapsOption.History) && sel.kind != "pin") { store.addViewed(sel); viewed = store.viewed() }
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { PlaceMedia.prune(context, favorites) } }
    LaunchedEffect(results) { if (results.isEmpty()) { area = null; areaMoved = false } }

    // The address of a point put with a long press: one request, only if the option is on.
    LaunchedEffect(selected) {
        address = null
        val place = selected ?: return@LaunchedEffect
        if (place.kind != "pin" || !on(MapsOption.Reverse)) return@LaunchedEffect
        val language = Locale.getDefault().toLanguageTag()
        address = netIo { MapsNet.address(place.lat, place.lon, language, servers) }
    }

    // The network is told by the system when it changes (a call back), not asked four times a second.
    DisposableEffect(Unit) {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        online = hasNetwork(context)
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) { online = true }
            // The network that was the default is gone and there is no other (a new one would call onAvailable): asking the system now can still answer with the lost one.
            override fun onLost(network: android.net.Network) { online = false }
            override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) { online = caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) }
        }
        runCatching { manager?.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { manager?.unregisterNetworkCallback(callback) } }
    }

    // What the phone says about itself, four times a second: the position, the compass of the map, the recording of a track and the tiles on their way.
    // Both loops stop with the screen off or the app behind another ([awake]): the drive goes on in its own service, and the map looks again when it is back.
    LaunchedEffect(located) {
        runWhileActive(awake) {
            while (true) {
                fix = if (NavSession.active) NavSession.fix ?: me.lastFix else me.lastFix
                compass = map.mapOrientation
                recording = Tracks.recording
                gpsNote = GpsHealth.note(context)
                gpsProvider.nudge()
                loading = MapsTiles.loading()
                delay(250)
            }
        }
    }

    // The dot (and the camera, when it follows) glides between two fixes, once a frame, only while it moves. The map that turns with the drive turns a part of the way
    // each time towards the heading of the last fix (it used to turn at once, once a second).
    LaunchedEffect(located) {
        runWhileActive(awake) {
            while (located) {
                // At rest (MT52) the dot does not move: the loop only looks now and then.
                // Once a frame (the screen's own clock), not by a timer: a timer of 33 ms drifts against the frames and the dot moves by fits.
                if (dotLayer.resting) delay(500) else androidx.compose.runtime.withFrameNanos { }
                dotLayer.resting = gpsProvider.resting && !NavSession.active
                var drawAgain = dotLayer.glide()
                if (drawAgain && follow > 0) dotLayer.shown?.let { map.controller.setCenter(it) }
                val goal = orientationGoal[0]
                if (follow == 2 && !goal.isNaN()) {
                    var d = goal - map.mapOrientation
                    while (d > 180f) d -= 360f
                    while (d < -180f) d += 360f
                    if (Math.abs(d) > 0.3f) { map.mapOrientation = map.mapOrientation + d * 0.2f; drawAgain = true }
                }
                if (drawAgain) map.invalidate()
            }
        }
    }

    // What belongs to one set of routes: the heights of each, the step looked at, the preview that runs.
    LaunchedEffect(routes) { climbs = emptyMap() }
    LaunchedEffect(routes, routeIndex) { focus = null; focusStep = -1; animating = false }
    LaunchedEffect(page) { if (page != null) mapPick = null }
    // The moving vehicles (public transport and the layer on): only with the map itself in front.
    val liveOn = on(MapsOption.PublicTransit) && on(MapsOption.TransitLive)
    LiveVehicles(map, vehicleLayer, live, liveOn && page == null, servers, store)
    val stopsOn = on(MapsOption.PublicTransit) && on(MapsOption.TransitStops)
    ShownStops(map, stopLayer, stopsState, stopsOn && page == null, servers)
    // The button of the stops: one touch shows or hides them (the first touch asks for public transport, as every other entry does); the other looks for the stops near you.
    fun toggleStops() {
        if (!on(MapsOption.PublicTransit)) { askStops = true; tr.ask = true; return }
        store.set(MapsOption.TransitStops, !on(MapsOption.TransitStops)); options++
        if (on(MapsOption.TransitStops) && map.zoomLevelDouble < Stops.MIN_ZOOM) toast(R.string.mp14_stops_zoom)
    }
    fun searchStops() {
        if (!on(MapsOption.PublicTransit)) { tr.ask = true; return }
        val c = map.mapCenter
        val at = herePlace()
        scope.launch { tr.openNear(context, servers, at?.lat ?: c.latitude, at?.lon ?: c.longitude, 600) }
    }

    // The time of the trip for each way, only when the switch is on (three routes are asked for): a moment after the plan stops changing.
    // Keyed on the switch itself, not on the counter of the options: that one moves at every resume and would ask the public server three times each time.
    val modeTimesOn = remember(options) { on(MapsOption.ModeTimes) }
    LaunchedEffect(plan, page, modeTimesOn, servers, tuning) {
        if (!modeTimesOn || page != MapsPage.Go || plan.stops.isEmpty()) { times = emptyMap(); return@LaunchedEffect }
        val start = plan.start ?: here() ?: return@LaunchedEffect
        delay(700)
        val stops = listOf(start) + plan.stops
        val found = netIo { Travel.entries.mapNotNull { t -> MapsNet.routes(t, stops, "", servers)?.firstOrNull()?.let { t to Trip.seconds(it, t, tuning) } }.toMap() }
        times = found
    }

    // The real time to Home and Work on the tiles of Saved (MG52): one request for each, once when the page opens, kept ten minutes; with the switch off the estimate stays.
    val wayTimes = remember { WayTimes() }
    var homeWork by remember { mutableStateOf(emptyMap<String, Double>()) }
    LaunchedEffect(page, home, work, travel, tuning, servers, modeTimesOn) {
        if (!modeTimesOn || page != MapsPage.Saved) { homeWork = emptyMap(); return@LaunchedEffect }
        homeWork = emptyMap()
        val start = here() ?: return@LaunchedEffect
        for ((kind, place) in listOf("home" to home, "work" to work)) {
            if (place == null) continue
            val key = wayTimes.key(kind, travel, start, place)
            val seconds = wayTimes.get(key) ?: netIo { MapsNet.routes(travel, listOf(start, place), "", servers)?.firstOrNull()?.let { Trip.seconds(it, travel, tuning) } }?.also { wayTimes.put(key, it) }
            if (seconds != null) homeWork = homeWork + (kind to seconds)
        }
    }

    // The preview: the camera runs along the route, a little above the sheet; it stops when the route or the page changes.
    LaunchedEffect(animating) {
        if (!animating) return@LaunchedEffect
        val r = routes.getOrNull(routeIndex)
        if (r == null) { animating = false; return@LaunchedEffect }
        map.controller.setZoom(16.0)
        for (p in Geo.resample(r.points, 200)) {
            val pj = map.projection
            val at = pj.toPixels(GeoPoint(p.first, p.second), null)
            pj.fromPixels(at.x, at.y + (cover() / 2).toInt()).let { map.controller.setCenter(GeoPoint(it.latitude, it.longitude)) }
            delay(70)
        }
        animating = false
        fit(r.points)
    }

    // The hint of the long press: once, for a few seconds, after the guide.
    LaunchedEffect(hint) { if (hint) { delay(7000); hint = false } }
    LaunchedEffect(Unit) { if (store.seen("guide") && !store.seen("hint")) { store.setSeen("hint"); hint = true } }

    val notices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** The alerts of a trip are notifications: the permission is asked (once Android 13 or later is in use) when the first one is set. */
    fun askNotices() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) notices.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** The place of public transport in a selector: it is chosen when the switch is on, otherwise the switch is offered. */
    fun transitTouched() { if (on(MapsOption.PublicTransit)) tr.select(true) else tr.ask = true }

    var guideNow by remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    val guideNote by remember { derivedStateOf { val t = tr.shown; val f = fix; if (tr.guiding && t != null && f != null) TransitGuide.note(t, tr.leg, f.latitude, f.longitude, guideNow) else null } }
    // The stretch moves on with the position and with the clock (underground there is no position): looked at again at each fix and every few seconds.
    LaunchedEffect(tr.guiding) { while (tr.guiding) { guideNow = System.currentTimeMillis(); delay(5000) } }
    LaunchedEffect(fix, guideNow, tr.guiding) {
        val t = tr.shown ?: return@LaunchedEffect
        val f = fix ?: return@LaunchedEffect
        if (!tr.guiding) return@LaunchedEffect
        val next = TransitGuide.leg(t, tr.leg, f.latitude, f.longitude, guideNow)
        if (next != tr.leg) { tr.leg = next; if (follow == 0) follow = 1 }
    }

    fun clearRoute() { netJob[0]?.cancel(); tapJob[0]?.cancel(); overviewJob[0]?.cancel(); NavSession.stop(); tr.clear(); jr.reset(); routes = emptyList(); plan = Plan(); heights = null; follow = 0; map.mapOrientation = 0f }

    fun navConfig() = NavConfig(servers, tuning, routeFlags, miles)

    /** The drive begins on the route in view, or, with [simulate], an imagined one at the speed chosen (no GPS, nothing leaves the phone). */
    fun startNav(simulate: Boolean = false, route: Route? = null, mode: Travel = travel, stops: List<Place> = plan.stops) {
        val r = route ?: routes.getOrNull(routeIndex) ?: return
        if (!simulate && !hasLocationPermission(context)) return ask()
        // A drive needs the precise position (MT63): with only the approximate one allowed, it is asked for again (Android lets the user upgrade it).
        if (!simulate && !Gps.precise(context)) { toast(R.string.mt3_need_precise); return ask() }
        if (r.steps.isEmpty()) return toast(R.string.mp_nav_no_steps)
        // The GPS of the drive is its own (asked less often on a long straight): the one of the dot rests meanwhile.
        me.disableMyLocation()
        follow = 2
        dialog = null
        selected = null
        zoomClock[1] = 0L
        NavSession.start(context, r, mode, stops, navConfig(), simulate)
        if (!simulate && on(MapsOption.NavNotice) && android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) notices.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** The trip by public transport is followed with the position of the phone: the sheet goes down, the strip says what to do, the map follows the dot. */
    fun startGuide(t: TItin) {
        if (!hasLocationPermission(context)) return ask()
        val h = here()
        tr.leg = if (h != null) TransitGuide.leg(t, 0, h.lat, h.lon, System.currentTimeMillis()) else 0
        tr.guiding = true
        selected = null
        guideNow = System.currentTimeMillis()
        follow = 1
        map.controller.setZoom(17.0)
    }

    /** The whole route in view for a moment; after eight seconds the map goes back to following. */
    fun overview() {
        val r = NavSession.route ?: return
        follow = 0; map.mapOrientation = 0f; map.setMapCenterOffset(0, 0)
        fit(r.points)
        overviewJob[0]?.cancel()
        overviewJob[0] = scope.launch { delay(8000); if (NavSession.active) follow = 2 }
    }

    // What the drive shows is in it; the screen follows its route (a new one after a road left, or a drive taken up again) and its stops.
    val driveRoute = NavSession.route
    LaunchedEffect(driveRoute, navOn) {
        if (navOn && driveRoute != null && routes.getOrNull(routeIndex) !== driveRoute) {
            routes = listOf(driveRoute); routeIndex = 0; heights = null; selected = null
            plan = Plan(null, NavSession.stopsLeft)
            travel = NavSession.travel
            if (follow == 0) follow = 2
        }
    }
    LaunchedEffect(NavSession.stopsLeft) { if (NavSession.active) plan = Plan(null, NavSession.stopsLeft) }
    LaunchedEffect(navOn) {
        if (!navOn) {
            follow = 0; map.mapOrientation = 0f; map.setMapCenterOffset(0, 0)
            if (hasLocationPermission(context)) listenToLocation()
        }
    }
    // A drive that was running when the app was closed is taken up again.
    // After a crash during a drive (the mark of [NavCrash]) the map says so when it takes the drive up again (MT99).
    LaunchedEffect(Unit) { if (!NavSession.active && hasLocationPermission(context) && NavSession.restore(context, navConfig())) { follow = 2; toast(if (NavCrash.take(context)) R.string.mt4_crash_resumed else R.string.mp4_nav_resumed) } else NavCrash.take(context) }
    LaunchedEffect(NavSession.tell) { NavSession.tell?.let { say(context.getString(it)); NavSession.tell = null } }
    LaunchedEffect(NavSession.stopReached) { NavSession.stopReached?.let { say(context.getString(R.string.mp4_stop_reached, it)); NavSession.stopReached = null } }

    // The position and what follows it: the dot, the accuracy circle and the camera (which, in a drive, rests on the road, a little above the middle, turned the way
    // you go and zoomed by the speed and the next turn).
    // Read outside the composition: a reading of the drive's GPS (every second near a turn) must not draw the whole screen again, only what shows it changed.
    LaunchedEffect(Unit) { snapshotFlow { NavSession.fix }.collect { f -> if (f != null && NavSession.active) fix = f } }
    LaunchedEffect(fix) {
        val f = fix ?: return@LaunchedEffect
        val here = GeoPoint(f.latitude, f.longitude)
        val onRoad = NavSession.snapped?.takeIf { NavSession.active }?.let { GeoPoint(it.lat, it.lon) }
        // The map is drawn again only when something on it changed enough to be seen (the dot moved, the view follows, the accuracy circle is on).
        // The heading turns the map and leans the dot only when the phone moves and is sure of its direction (MT55).
        val trusted = Gps.trustHeading(f)
        val moved = dotLayer.moveTo(onRoad ?: here, speed = if (trusted) f.speed else 0f, bearing = f.bearing)
        dotLayer.declination = android.hardware.GeomagneticField(f.latitude.toFloat(), f.longitude.toFloat(), f.altitude.toFloat(), f.time.takeIf { it > 0 } ?: System.currentTimeMillis()).declination
        circle.points = Polygon.pointsAsCircle(here, f.accuracy.toDouble().coerceAtLeast(5.0))
        // A weak position (a circle of more than 50 m) turns the circle orange: the dot is "about here", and the colour says so before the number does.
        val tone = if (f.hasAccuracy() && f.accuracy > 50f) MapsStyle.Orange else accent
        circle.fillPaint.color = Color.argb(26, Color.red(tone), Color.green(tone), Color.blue(tone))
        circle.outlinePaint.color = Color.argb(150, Color.red(tone), Color.green(tone), Color.blue(tone))
        if (follow > 0) {
            if (follow == 2 && trusted) orientationGoal[0] = -f.bearing
            if (follow == 2 && NavSession.active) {
                // The dot rides a little below the middle of what the strip and the bar leave free.
                val free = (map.height - navBarPx - navTopPx).coerceAtLeast(0f)
                map.setMapCenterOffset(0, (navTopPx + free / 2 + free * 0.2f - map.height / 2f).toInt())
                val now = System.currentTimeMillis()
                val want = NavMath.zoomFor(f.speed.toDouble(), NavSession.toNext, travel).coerceAtMost(map.maxZoomLevel)
                if (now > zoomClock[1] && now - zoomClock[0] > 3000 && kotlin.math.abs(map.zoomLevelDouble - want) >= 0.5) { zoomClock[0] = now; map.controller.zoomTo(want, 700L) }
            } else map.setMapCenterOffset(0, 0)
        }
        if (moved || follow > 0 || NavSession.active) map.invalidate()
    }

    // A link or a text shared to the map: the place, or the words in the search.
    LaunchedEffect(incoming) {
        if (incoming?.getBooleanExtra(MapsActivity.EXTRA_NEWS, false) == true) { if (on(MapsOption.PublicTransit)) page = MapsPage.News; onIncomingDone(); return@LaunchedEffect }
        val (place, words) = placeOf(incoming) ?: return@LaunchedEffect
        if (place != null) { goTo(place); selected = place } else if (words != null) { searchFor = words; dialog = MapsDialog.Search }
        onIncomingDone()
    }

    // The news of the city are read when their page opens (not before), and, only with the switch on, once when the map opens to tell of new alerts.
    LaunchedEffect(page, news.city) { if (page == MapsPage.News && news.city != null && on(MapsOption.PublicTransit)) news.load(context, servers) }
    LaunchedEffect(Unit) {
        val c = news.city
        if (c != null && on(MapsOption.PublicTransit) && on(MapsOption.NewsNotice)) netIo { NewsNotice.check(context, store, servers, c) }?.let { news.digest = it; news.state = 2 }
    }

    fun locationEnabled() = LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))

    fun center() {
        if (!hasLocationPermission(context)) return ask()
        if (!locationEnabled()) { dialog = MapsDialog.LocationOff; return }
        listenToLocation()
        // One touch follows the position, a second turns the map the way you go, a third lets go.
        follow = (follow + 1) % 3
        if (follow == 0) map.mapOrientation = 0f
        val p = here()
        if (p != null) { if (follow == 1) goTo(p, lift = false) } else {
            toast(R.string.mp_no_location)
            // Once, and only if the user still wants to follow when the first fix comes.
            if (!firstFixWaiting[0]) { firstFixWaiting[0] = true; me.runOnFirstFix { map.post { firstFixWaiting[0] = false; if (follow != 0) here()?.let { goTo(it, lift = false) } } } }
        }
    }

    fun record() {
        if (!hasLocationPermission(context)) ask() else if (!Gps.precise(context)) { toast(R.string.mt3_need_precise); ask() }
        else if (!locationEnabled()) dialog = MapsDialog.LocationOff
        else if (Tracks.command(context, Tracks.START)) recording = true else toast(R.string.mt3_track_denied)
    }

    // --- files and sharing
    var pendingExport by remember { mutableStateOf<String?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val text = pendingExport
        pendingExport = null
        if (uri != null && text != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null }.getOrDefault(false) }
            toast(if (ok) R.string.mp_export_done else R.string.mp_export_failed)
        }
    }
    fun export(name: String, text: String) { pendingExport = text; exporter.launch(name) }

    val placesImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { readText(context, uri) }.getOrNull() }
            // A file over the limit of [readText] is said so, not taken for an empty one.
            if (text == null) return@launch toast(R.string.mt_file_too_big)
            val list = withContext(Dispatchers.IO) { MapsFiles.importPlaces(text) }
            val fresh = list.filter { p -> favorites.none { it.same(p) } }
            if (fresh.isNotEmpty()) { favorites = favorites + fresh; store.setFavorites(favorites) }
            say(context.resources.getQuantityString(R.plurals.mp_imported_places, fresh.size, fresh.size))
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val target = newMapFile(context, uri)
                    // A file that is not a map of pictures (an MBTiles of vector tiles, a database of something else) is not kept: it would only show an empty map.
                    copyBounded(context, uri, target) && (MbTiles.inspect(target) != null).also { if (!it) target.delete() }
                }.getOrDefault(false)
            }
            toast(if (ok) R.string.mp_import_done else R.string.mp_import_failed)
            files = mapFiles(context)
        }
    }

    fun parkHere(place: Place?) {
        val p = place ?: here() ?: return toast(R.string.mp_no_location)
        parkedStore.save(ParkedCar(p.lat, p.lon, address, System.currentTimeMillis()))
        parked = parkedStore.load()
        toast(R.string.mp_parked_saved)
    }

    /** The link of a place for a message: the position to 3 decimals with the option (MT83). */
    fun linkOf(place: Place) = Geo.osmLink(Geo.rounded(place.lat, on(MapsOption.RoundPosition)), Geo.rounded(place.lon, on(MapsOption.RoundPosition)))

    /** A kind of place near the phone, or near [at] (Nominatim, only because it was touched): the answers are the results on the map. */
    fun nearby(n: Nearby, at: Place? = null) {
        val p = at ?: here() ?: run { toast(R.string.mp_no_location); if (!hasLocationPermission(context)) ask(); return }
        netJob[0]?.cancel()
        netJob[0] = scope.launch {
            busy = true
            val language = Locale.getDefault().toLanguageTag()
            // With the option the server gets the middle of the box to 3 decimals (about 100 m); the results are put in order by the real distance here (MT84).
            val round = on(MapsOption.RoundPosition)
            val list = netIo { MapsNet.nearby(Geo.rounded(p.lat, round), Geo.rounded(p.lon, round), n.tag, language, context.getString(n.label), servers) }
                ?.let { l -> if (round) l.sortedBy { Geo.distance(p.lat, p.lon, it.lat, it.lon) } else l }
            busy = false
            when {
                list == null -> toast(R.string.mp_search_failed)
                list.isEmpty() -> toast(R.string.mp_none)
                else -> {
                    results = list.map { it.with(kind = n.kind) }
                    selected = null
                    fit(list.map { it.lat to it.lon } + (p.lat to p.lon))
                    markArea(null, n)
                }
            }
        }
    }

    /** The search that is on the map again, in the part of the map in view: the words (only what is in view) or the kind of place. */
    fun searchArea() {
        val a = area ?: return
        val b = map.boundingBox
        val box = doubleArrayOf(b.lonWest, b.latSouth, b.lonEast, b.latNorth)
        val language = Locale.getDefault().toLanguageTag()
        val kind = a.kind
        netJob[0]?.cancel()
        netJob[0] = scope.launch {
            busy = true
            val list = netIo {
                if (kind != null) MapsNet.inArea(box, kind.tag, language, context.getString(kind.label), servers) else MapsNet.search(a.words.orEmpty(), language, box, servers, bounded = true)
            }
            busy = false
            when {
                list == null -> toast(R.string.mp_search_failed)
                list.isEmpty() -> toast(R.string.mp_none)
                else -> { results = if (kind != null) list.map { it.with(kind = kind.kind) } else list; selected = null; markArea(a.words, kind) }
            }
        }
    }

    val dictation = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
        if (!said.isNullOrEmpty()) { searchFor = said.take(100); dictated++; dialog = MapsDialog.Search }
    }
    /** The voice service of the phone listens (only when the option is on and the mic was touched); the words come back as the search. */
    fun dictate() {
        runCatching {
            dictation.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.mp2_dictate_prompt)).putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag()),
            )
        }.onFailure { toast(R.string.mp_no_app) }
    }

    fun open(intent: Intent) { runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { toast(R.string.mp_no_app) } }

    /** A list of saved places as a text, or as a file in the format chosen (the file goes to the chooser of the system like a track). */
    fun shareList(name: String, places: List<Place>, format: PlaceFormat?) {
        if (places.isEmpty()) return
        if (format == null) return share(ListShare.text(name, places, on(MapsOption.RoundPosition)))
        val uri = sharedFile(name.filter { it.isLetterOrDigit() }.ifEmpty { "list" } + "." + format.extension, MapsFiles.exportPlaces(format, places))
        open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(format.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }

    /** The map as it is on the screen, with [title] (and [sub] under it) in a band and the credit of OpenStreetMap, shared as a picture with [text]. */
    fun shareImage(title: String, sub: String, text: String) {
        val bitmap = mapPicture(map, accent, density, title, sub) ?: return
        scope.launch {
            val uri = withContext(Dispatchers.IO) { savePicture(context, bitmap) }
            open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
        }
    }

    fun openGo() {
        selected?.let { if (plan.stops.isEmpty()) plan = Plan(plan.start, listOf(it)) }
        page = MapsPage.Go
    }

    /** The name of the route kept and shared: "Home → Work" (the position of the phone when there is no start), or the length when there is no end. */
    fun routeName(): String {
        fun label(p: Place?) = p?.let { if (home?.same(it) == true) context.getString(R.string.mp_home) else if (work?.same(it) == true) context.getString(R.string.mp_work) else it.name }?.ifBlank { null }
        return Trip.autoName(label(plan.start) ?: context.getString(R.string.mp_my_position), label(plan.stops.lastOrNull()), distanceText(routes[routeIndex.coerceIn(0, routes.lastIndex)].meters, miles = miles))
    }

    /** The route, the plan, the note and the part of the map in view kept as a trip (#20). */
    fun saveTrip(name: String, note: String) {
        val c = map.mapCenter
        val ok = jr.saveTrip(SavedTrip(name, note, System.currentTimeMillis(), travel, plan.start, plan.stops, routes.getOrNull(routeIndex), c.latitude, c.longitude, map.zoomLevelDouble))
        jr.dialog = null
        toast(if (ok) R.string.mp10_trip_saved else R.string.mp_route_failed)
    }

    fun openTrip(t: SavedTrip) {
        plan = Plan(t.start, t.stops); travel = t.travel; routes = listOfNotNull(t.route); routeIndex = 0; tr.clear(); jr.reset(); jr.note = t.note
        heights = null; selected = null; page = null; follow = 0
        map.controller.setZoom(t.zoom)
        map.controller.setCenter(GeoPoint(t.lat, t.lon))
    }

    fun routeSummary(r: Route) = listOf(durationText(context, r.seconds), distanceText(r.meters, miles = miles)).joinToString(" · ")

    /** The stops of the route as named points for a file: the start (the first point of the line when it was the phone), the stops in between, the end. */
    fun routeStops(r: Route): List<Place> =
        listOf(plan.start ?: Place(context.getString(R.string.mp_my_position), r.points.first().first, r.points.first().second)) + plan.stops

    /** The instructions of the route as lines of text, each with its length. */
    fun routeLines(r: Route) = r.steps.map { stepText(context, it) + if (it.meters > 0) " (" + distanceText(it.meters, miles = miles) + ")" else "" }

    /** A line from a file or a recording as the route on the map, with the time at your pace and the turns found in its shape. */
    fun showLine(line: List<Pair<Double, Double>>) {
        val meters = MapsFiles.lengthOf(line)
        routes = listOf(Route(line, meters, Trip.estimate(meters, travel, tuning), Trip.stepsFromLine(line), fromFile = true))
        routeIndex = 0; plan = Plan(); heights = null; selected = null; page = null
        fit(line)
    }

    val routeImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            // A file over the limits is said so (null), a file that is no GPX is a failed import (empty).
            val line = withContext(Dispatchers.IO) { gpxOrNull { runCatching { context.contentResolver.openInputStream(uri)?.use { MapsFiles.linePoints(it) } }.getOrNull().orEmpty() } }
            if (line == null) toast(R.string.mt_file_too_big) else if (line.size < 2) toast(R.string.mp3_import_route_failed) else showLine(line)
        }
    }

    /** A track on the map; with [start] the drive follows it (a warning if you leave it). */
    fun openTrack(f: File, start: Boolean) {
        scope.launch {
            val line = withContext(Dispatchers.IO) { MapsFiles.linePoints(f) }
            if (line.size < 2) return@launch toast(R.string.mp_track_empty)
            showLine(line)
            if (start) startNav()
        }
    }

    /** Several GPX files taken in at once (chosen together from a folder): each becomes a track, dated by its first point. */
    val manyImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            var big = 0
            val made = withContext(Dispatchers.IO) {
                uris.take(100).count { u ->
                    gpxOrNull { runCatching { context.contentResolver.openInputStream(u)?.use { MapsTracks.parse(it) }?.let { MapsTracks.save(context, it, byFirstPoint = true) } }.getOrNull() != null } ?: false.also { big++ }
                }
            }
            tracks = Tracks.list(context)
            say(context.resources.getQuantityString(R.plurals.mp4_imported_tracks, made, made))
            if (big > 0) toast(R.string.mt_file_too_big)
        }
    }

    // A GPX or KML file that another app opened here: a track is shown as a route, places as results; nothing is kept. Not a file of the launcher itself (its own provider).
    LaunchedEffect(incoming) {
        val uri = incoming?.takeIf { it.action == Intent.ACTION_VIEW }?.data?.takeIf { it.scheme == "content" && it.authority?.startsWith(context.packageName) != true } ?: return@LaunchedEffect
        val line = withContext(Dispatchers.IO) { gpxOrNull { runCatching { context.contentResolver.openInputStream(uri)?.use { MapsFiles.linePoints(it) } }.getOrNull().orEmpty() } }
        val places = if (line != null && line.size < 2) withContext(Dispatchers.IO) { runCatching { readText(context, uri) }.getOrNull()?.let { MapsFiles.importPlaces(it) }.orEmpty() } else emptyList()
        onIncomingDone()
        when {
            line == null -> toast(R.string.mt_file_too_big)
            line.size >= 2 -> showLine(line)
            places.isNotEmpty() -> { results = places; selected = null; fit(places.map { it.lat to it.lon }) }
            else -> toast(R.string.mp3_import_route_failed)
        }
    }

    // A route or a track that was taken away stays for a few seconds, and Undo has it back; then it is really gone.
    fun pending() {
        trashTrack?.delete()
        trashRoute?.let { r -> saved = saved.filterNot { it === r }; store.setSavedRoutes(saved) }
        trashTrack = null; trashRoute = null
    }
    LaunchedEffect(trashTrack, trashRoute) { if (trashTrack != null || trashRoute != null) { delay(7000); pending() } }
    LaunchedEffect(tracks, page) {
        if (page == MapsPage.Go) trackInfos = withContext(Dispatchers.IO) { tracks.take(40).associate { it.name to MapsTracks.info(it) } }
    }
    LaunchedEffect(mine, tracks) {
        myLines = if (!mine) emptyList() else withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            tracks.take(30).mapNotNull { f ->
                val line = MapsTracks.simplify(MapsTracks.parse(f), 8.0).map { it.pair }
                if (line.size < 2) null else MyLine(line, MapsTracks.ageClass(now - MapsTracks.startOf(f)))
            }
        }
    }

    /** Moves the map to the [i]th instruction and marks it. */
    fun showStep(i: Int) {
        val st = routes.getOrNull(routeIndex)?.steps?.getOrNull(i) ?: return
        focusStep = i
        focus = st.lat to st.lon
        goTo(Place("", st.lat, st.lon), 17.0)
    }

    /** Takes a point chosen with the cross at the middle of the map as the start or a stop; its address (the first words) follows when the switch for it is on. */
    fun setPicked() {
        val c = map.mapCenter as? GeoPoint ?: return
        val target = mapPick ?: return
        mapPick = null
        val base = Place(Geo.decimal(c.latitude, c.longitude), c.latitude, c.longitude, kind = "pin")
        plan = if (target == Pick.Start) plan.withStart(base) else plan.withStop(base)
        page = MapsPage.Go
        if (on(MapsOption.Reverse)) scope.launch {
            val language = Locale.getDefault().toLanguageTag()
            val name = netIo { MapsNet.address(base.lat, base.lon, language, servers) }?.substringBefore(',')?.take(60)?.trim()
            if (!name.isNullOrBlank()) plan = plan.named(base, name)
        }
    }

    fun closeGuide() { dialog = null; store.setSeen("guide"); if (!store.seen("hint")) { store.setSeen("hint"); hint = true } }

    // The sheet, the page and the menu close one after the other with Back; the page itself is closed by the turnstile.
    // During a drive Back never ends it (the route would be lost): with nothing left to close it leaves the app open in the background; "end" of the drive stops it.
    BackHandler(enabled = page == null && ((!navOn && (routes.isNotEmpty() || tr.plan != null)) || selected != null || results.isNotEmpty() || mapPick != null || tapped != null)) {
        when {
            tr.guiding -> tr.guiding = false
            mapPick != null -> { mapPick = null; page = MapsPage.Go }
            tapped != null -> tapped = null
            selected != null -> selected = null
            results.isNotEmpty() -> results = emptyList()
            else -> clearRoute()
        }
    }
    // The menu "More" is closed first (it lies over everything else).
    BackHandler(enabled = more) { more = false }

    // The position the lists and the sheets use is rounded (about 55 m): they are drawn again when it changes by that much, not at each reading.
    val coarse by remember { derivedStateOf { here()?.let { Math.round(it.lat * 2000) to Math.round(it.lon * 2000) } } }
    val position = coarse?.let { Place("", it.first / 2000.0, it.second / 2000.0) }
    // The data bar is made of text: it is drawn again when the text changes (whole km/h, whole meters, the coordinates), not at each reading.
    // The drive's strip and bar likewise: the distance to the turn in steps of 10 m (50 m beyond 200 m), the arrival, the time left and the distance left as text.
    val toNextShown by remember { derivedStateOf { NavSession.toNext.let { if (it < 200) Math.round(it / 10) * 10.0 else Math.round(it / 50) * 50.0 } } }
    val barText by remember(miles) {
        derivedStateOf { Triple(NavSession.arriveAt(context, NavSession.etaSeconds), durationText(context, NavSession.etaSeconds), distanceText(NavSession.remaining, miles = miles)) }
    }
    val dataText by remember(miles) {
        derivedStateOf {
            fix?.let { f ->
                Triple(
                    String.format(Locale.getDefault(), "%.0f %s", f.speed * if (miles) 2.23694f else 3.6f, if (miles) "mph" else "km/h") + if (f.hasBearing()) " · ${f.bearing.toInt()}°" else "",
                    String.format(Locale.getDefault(), "%.0f %s", f.altitude * if (miles) 3.28084 else 1.0, if (miles) "ft" else "m"), Geo.decimal(f.latitude, f.longitude),
                )
            }
        }
    }
    val openSearch = { searchFor = ""; pick = null; searchShrunk = false; dialog = MapsDialog.Search }
    // The chip whose kind the results on the map are of is the one in use: filled, with a tick and the number of the results (MG20).
    val resultKind = results.firstOrNull()?.kind?.takeIf { k -> results.all { it.kind == k } }
    val chips = chipIds.mapNotNull { id ->
        when (id) {
            "home" -> MapChip(stringResource(R.string.mp_home), "home") { home?.let { goTo(it); selected = it } ?: run { page = MapsPage.Saved } }
            "work" -> MapChip(stringResource(R.string.mp_work), "work") { work?.let { goTo(it); selected = it } ?: run { page = MapsPage.Saved } }
            else -> QuickChips.nearby(id)?.let { n -> MapChip(stringResource(n.label), n.kind, n.kind == resultKind, results.size.takeIf { n.kind == resultKind }) { nearby(n) } }
        }
    }

    // The status bar of Android goes while the map is open (when the option asks and the launcher does not draw its own bar there).
    val fullscreen = on(MapsOption.Fullscreen)
    DisposableEffect(fullscreen) {
        val window = context.activity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val own = SettingsStore.of(context).load().let { it.metroStatusBar && it.miniStatusBar }
        if (fullscreen) controller?.hide(WindowInsetsCompat.Type.statusBars())
        onDispose { if (fullscreen && !own) controller?.show(WindowInsetsCompat.Type.statusBars()) }
    }

    CompositionLocalProvider(LocalMapsLook provides look, LocalCascade provides on(MapsOption.Cascade)) {
    val tablet = remember(config) { com.metrowin.launcher.data.TabletOptions.active(context) }
    MiniFrame(full = tablet) {
        Box(Modifier.weight(1f).fillMaxSize().clipToBounds().semantics { isTraversalGroup = true }) {
            PageSwitch(
                page = page,
                onBack = { page = null },
                list = {
                    Box(Modifier.fillMaxSize()) {
                        // TalkBack reads the bar, then the controls over the map, the map, and last the sheet.
                        AndroidView({ map }, Modifier.fillMaxSize().testTag("maps:map").semantics { contentDescription = context.getString(R.string.mp_map_description); traversalIndex = 1f })
                        val driveNow = NavSession.route
                        Column(Modifier.align(Alignment.TopStart).then(if (tablet) Modifier.widthIn(max = 560.dp) else Modifier).onSizeChanged { navTopPx = it.height.toFloat() }) {
                            if (navOn && driveNow != null) {
                                val status = when {
                                    NavSession.paused -> stringResource(R.string.mp4_nav_paused)
                                    NavSession.rerouting -> stringResource(R.string.mp4_nav_recalc)
                                    NavSession.offTrack -> stringResource(R.string.mp4_off_track)
                                    NavSession.overLimit -> stringResource(R.string.mp4_nav_over, speedText(NavSession.limit.toDouble(), miles))
                                    gpsNote != GpsNote.None -> stringResource(gpsNote.text)
                                    else -> null
                                }
                                NavStrip(NavMath.upcoming(driveNow.steps, NavSession.index, 0), NavMath.upcoming(driveNow.steps, NavSession.index, 1), toNextShown, miles, status, onRepeat = { NavSession.again() }, rerouting = NavSession.rerouting, night = night)
                            } else if (tr.guiding && tr.shown != null) {
                                GuideStrip(guideNote ?: GuideNote(GuideNote.Kind.Arrived), miles, onEnd = { tr.guiding = false }, night = night)
                            } else if (mapPick == null) {
                                ExploreTop(
                                    clearable = selected != null || results.isNotEmpty() || routes.isNotEmpty(), dictation = on(MapsOption.Dictation), searchOnTop = !oneHand, chips = chips,
                                    onSearch = openSearch,
                                    onClear = { selected = null; results = emptyList(); if (routes.isNotEmpty()) clearRoute() },
                                    onDictate = ::dictate,
                                    onDirections = ::openGo,
                                    onLayers = { dialog = MapsDialog.Layers }, stopsOn = stopsOn, onStops = ::toggleStops, onStopSearch = ::searchStops, onChips = { dialog = MapsDialog.Chips }, style = style, shrunk = searchShrunk,
                                )
                                if (gpsNote != GpsNote.None && follow > 0) GpsBanner(gpsNote, onApprox = ::ask)
                                if (!online && choice.net) NoNetBanner { files = mapFiles(context); cacheBytes = MapsTiles.cacheBytes(); dialog = MapsDialog.Offline }
                                if (areaMoved && results.isNotEmpty() && area != null && !busy) AreaButton(onClick = { searchArea() })
                                tapped?.let { t -> TapCard(t, onOpen = { goTo(t); selected = t }, onClose = { tapped = null }) }
                                if (liveOn) LiveBadge(live, onSources = { openUrl(context, Transit.SOURCES) })
                                if (stopsOn && stopsState.status.intValue != 0 && routes.isEmpty() && tr.plan == null && selected == null) MetroText(stringResource(if (stopsState.status.intValue == 1) R.string.mp14_stops_zoom else R.string.mp14_stops_failed), size = 15.sp, maxLines = 2, modifier = Modifier.padding(horizontal = 8.dp).onMap().padding(10.dp).testTag("maps:stops:note"))
                            }
                            val bar = dataText
                            if (bar != null && on(MapsOption.DataBar) && (follow > 0 || navOn)) {
                                DataBar(bar.first, bar.second, bar.third, onCopy = { copy(bar.third) }, modifier = Modifier.padding(horizontal = 8.dp))
                            }
                            if (hint) MetroText(stringResource(R.string.mp2_hint_pin), size = 15.sp, maxLines = 2, modifier = Modifier.padding(8.dp).onMap().metroPress(onClick = { hint = false }).padding(10.dp).testTag("maps:hint"))
                        }
                        if (loading || busy) MetroProgressBar(Modifier.align(Alignment.TopStart).fillMaxWidth())
                        ZoomBadge(zoomShown, Modifier.align(Alignment.Center))
                        val sheetKind = when {
                            selected != null -> 1
                            routes.isNotEmpty() && !navOn -> 2
                            tr.plan != null && !navOn && !tr.guiding -> 4
                            results.isNotEmpty() -> 3
                            on(MapsOption.PublicTransit) && on(MapsOption.TransitSheet) && !navOn && !tr.guiding -> 5
                            else -> 0
                        }
                        // The buttons and the credit rise with the sheet; with the sheet nearly full they would be out of the screen.
                        // In one-hand mode the search box sits at the bottom (while no sheet is open), and the buttons rise above it.
                        val searchBelow = oneHand && sheetKind == 0 && !navOn
                        if (searchBelow) SearchRow(
                            clearable = false, dictation = on(MapsOption.Dictation), modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                            onSearch = openSearch, onClear = {}, onDictate = ::dictate, onDirections = ::openGo,
                        )
                        if (!(sheetKind != 0 && sheetLevel == 2 && !side)) {
                            Column(
                                Modifier.align(if (leftHand) Alignment.BottomStart else Alignment.BottomEnd).padding(bottom = with(LocalDensity.current) { (if (navOn) navBarPx else sheetPx).toDp() }).padding(bottom = if (searchBelow) 64.dp else 0.dp).padding(6.dp),
                                horizontalAlignment = if (leftHand) Alignment.Start else Alignment.End, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                            ) {
                                MapButtons(
                                    compass, if (follow > 0) MeState.Following else if (located && (me.myLocation != null || fix != null)) MeState.On else MeState.Off, on(MapsOption.ZoomButtons), leftHand,
                                    onMe = { center() }, onNorth = { map.mapOrientation = 0f; if (follow == 2) follow = 1 },
                                    onZoomIn = { zoomBlur(map, reduced); zoomShown.value = Math.min(map.maxZoomLevel, Math.round(map.zoomLevelDouble) + 1.0); map.controller.zoomIn() },
                                    onZoomOut = { zoomBlur(map, reduced); zoomShown.value = Math.max(map.minZoomLevel, Math.round(map.zoomLevelDouble) - 1.0); map.controller.zoomOut() },
                                    onZoomHint = { toast(R.string.mg_zoom_hint) },
                                    // A phone on its side is not tall: the four buttons go in a row, not in a column that reaches the buttons at the top.
                                    row = config.screenHeightDp < 480,
                                )
                                // The credit of the style in use: a touch opens the page of the copyright.
                                MetroText(
                                    choice.style.credit.takeIf { choice.custom.isEmpty() } ?: "© OpenStreetMap", size = 11.sp, color = LocalMetroColors.current.subtle,
                                    modifier = Modifier.metroPress(onClick = {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MapsTiles.CREDIT_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                    }).testTag("maps:credit"),
                                )
                            }
                        }
                        if (navOn && driveNow != null) {
                            val kmh by remember { derivedStateOf { Math.round((NavSession.fix?.speed ?: 0f) * 3.6f) } }
                            NavSpeed(
                                kmh, NavSession.limit, miles, NavSession.overLimit,
                                Modifier.align(if (leftHand) Alignment.BottomEnd else Alignment.BottomStart).padding(bottom = with(LocalDensity.current) { navBarPx.toDp() }).padding(8.dp),
                            )
                            NavBar(
                                NavBarState(
                                    barText.first, barText.second, barText.third, NavSession.paused, recording, NavSession.level,
                                    NavSession.stopsLeft.size > 1, NavSession.simulating, speedText(NavSession.simKmh.toDouble(), miles),
                                ),
                                NavBarActions(
                                    onPause = { NavSession.togglePause() }, onOverview = { overview() }, onVoice = { NavSession.chooseLevel((NavSession.level + 1) % 4) },
                                    onRecord = { if (recording) { Tracks.command(context, Tracks.STOP); recording = false; scope.launch { delay(500); tracks = Tracks.list(context) } } else record() },
                                    onShare = {
                                        val arrive = NavSession.arriveAt(context, NavSession.etaSeconds)
                                        val name = NavSession.stopsLeft.lastOrNull()?.name.orEmpty()
                                        share(if (name.isBlank()) context.getString(R.string.mp4_nav_eta_text, arrive) else context.getString(R.string.mp4_nav_eta_to, arrive, name))
                                    },
                                    onSkip = { NavSession.skipStop() }, onClosed = { NavSession.reportClosed() },
                                    onSimSpeed = { NavSession.simKmh = listOf(30, 60, 120, 250).let { l -> l[(l.indexOf(NavSession.simKmh) + 1) % l.size] } },
                                    onPrefs = { navPrefs = true }, onEnd = { NavSession.stop() },
                                ),
                                Modifier.align(Alignment.BottomCenter).onSizeChanged { navBarPx = it.height.toFloat() },
                            )
                        }
                        if (mapPick != null) MapPick(stringResource(R.string.mp3_pick_hint), onSet = { setPicked() }, onCancel = { mapPick = null; page = MapsPage.Go })
                        if (sheetKind != 0 && mapPick == null) MapSheet(
                            // The sheet that is always there with public transport on (the stop here) stays a strip under the map; the level the user keeps is for the sheets of a place, a route, a list.
                            level = if (sheetKind == 5) hereLevel else sheetLevel, onLevel = { if (sheetKind == 5) hereLevel = it else { sheetLevel = it; store.sheetLevel = it } }, onHeight = { sheetPx = it }, side = side, atEnd = leftHand,
                            stickyTitle = if (sheetKind == 1) selected?.name else null,
                            // A route is not closed by pulling the sheet down: it has its own cross.
                            onDismiss = when (sheetKind) { 1 -> ({ selected = null }); 3 -> ({ results = emptyList() }); 5 -> ({ store.set(MapsOption.TransitSheet, false); options++ }); else -> null },
                        ) {
                            when (sheetKind) {
                                1 -> selected?.let { place ->
                                    val isSaved = favorites.any { it.same(place) }
                                    val stored = favorites.firstOrNull { it.same(place) } ?: place
                                    val isParked = parked?.let { Place("", it.latitude, it.longitude).same(place) } == true
                                    PlaceSheetContent(
                                        stored, address, isSaved, isParked, home?.same(place) == true, work?.same(place) == true, position, miles, travel, onTravel = { travel = it; store.travel = it; tr.select(false) },
                                        actions = PlaceActions(
                                            onRoute = { t -> plan = Plan(null, listOf(place)); travel = t; if (tr.selected) findTransit() else findRoutes() },
                                            onStop = { plan = plan.withStop(place); selected = null; page = MapsPage.Go },
                                            onStart = { plan = plan.withStart(place); selected = null; page = MapsPage.Go },
                                            onSave = {
                                                // A pin takes the first words of its address for a name.
                                                val named = if (place.kind == "pin") place.with(name = address?.substringBefore(',')?.take(60)?.ifBlank { null } ?: place.name) else place
                                                favorites = if (isSaved) favorites.filterNot { it.same(place) } else favorites + named
                                                store.setFavorites(favorites)
                                            },
                                            onEdit = { dialog = MapsDialog.Edit(stored) },
                                            onHome = { home = place.also { store.setSpecial("home", it) }; toast(R.string.mp_home_saved) },
                                            onWork = { work = place.also { store.setSpecial("work", it) }; toast(R.string.mp_work_saved) },
                                            onPark = { parkHere(place) },
                                            onForgetCar = { parkedStore.save(null); parked = null },
                                            onOpen = { openInOtherApp(context, place, on(MapsOption.RoundPosition)) },
                                            onCall = { open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(it)))) },
                                            onWeb = { open(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
                                            onMail = { open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(it)))) },
                                            onShareImage = { shareImage(place.name, "", place.name + "\n" + linkOf(place)) },
                                            onChange = { edited -> favorites = favorites.map { if (it.same(edited)) edited else it }; store.setFavorites(favorites) },
                                            onAround = { n -> nearby(n, place) },
                                            onNear = { goTo(it); selected = it },
                                        ),
                                        onCopy = ::copy,
                                        onShare = { share(place.name + "\n" + linkOf(place)) },
                                        onClose = { selected = null },
                                        transit = TransitSlot(tr.selected) { transitTouched() },
                                        lists = (favorites.map { it.category } + listIcons.keys).filter { it.isNotBlank() }.distinct().sortedBy { it.lowercase() }, voiceNotes = on(MapsOption.VoiceNote),
                                        mini = MiniTiles(map.tileProvider, MapFilters.filter(choice.style, look.contrast, tint, accent)), loading = place.kind == "pin" && address == null && on(MapsOption.Reverse),
                                        nearSaved = remember(place, favorites) { store.favoritesNear(place.lat, place.lon, 1000.0, 6).filterNot { it.same(place) } },
                                    )
                                }
                                2 -> RouteSheetContent(
                                    routes, routeIndex.coerceIn(0, routes.lastIndex), DateFormat.getTimeFormat(context).format(Date(Journey.arrival(System.currentTimeMillis(), jr.delayMin, routes[routeIndex.coerceIn(0, routes.lastIndex)].seconds))),
                                    heights, on(MapsOption.Elevation), miles, onIndex = { routeIndex = it; heights = null },
                                    RouteActions(
                                        onNavigate = { startNav() },
                                        onSimulate = { startNav(simulate = true) },
                                        onSave = {
                                            val route = routes[routeIndex.coerceIn(0, routes.lastIndex)]
                                            saved = (listOf(SavedRoute(routeName(), travel, route, System.currentTimeMillis())) + saved).take(20)
                                            store.setSavedRoutes(saved)
                                            toast(R.string.mp_route_saved)
                                        },
                                        onShareLink = {
                                            val route = routes[routeIndex.coerceIn(0, routes.lastIndex)]
                                            share(Geo.routeLink(travel, (listOf(plan.start?.let { it.lat to it.lon } ?: route.points.first()) + plan.stops.map { it.lat to it.lon }).ifEmpty { listOf(route.points.first(), route.points.last()) }))
                                        },
                                        onExport = { export("route.gpx", MapsFiles.routeGpx(routeName(), routes[routeIndex.coerceIn(0, routes.lastIndex)].points, routeStops(routes[routeIndex.coerceIn(0, routes.lastIndex)]))) },
                                        onOpenInApp = {
                                            val uri = sharedFile("route.gpx", MapsFiles.routeGpx(routeName(), routes[routeIndex.coerceIn(0, routes.lastIndex)].points, routeStops(routes[routeIndex.coerceIn(0, routes.lastIndex)])))
                                            runCatching {
                                                context.startActivity(
                                                    Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/gpx+xml").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                )
                                            }.onFailure { toast(R.string.mp_no_app) }
                                        },
                                        onElevation = {
                                            val at = routeIndex
                                            val route = routes.getOrNull(at)
                                            if (route != null) scope.launch {
                                                val h = netIo { MapsNet.elevations(Geo.resample(route.points, 60)) }
                                                // The answer is for the route that was asked about: not for another one chosen, or none left, meanwhile.
                                                if (h == null) toast(R.string.mp_elevation_failed)
                                                else if (routes.getOrNull(at) === route) { if (routeIndex == at) heights = h; climbs = climbs + (at to Geo.climb(h)) }
                                            }
                                        },
                                        onClear = { clearRoute() },
                                        onShareImage = { routes.getOrNull(routeIndex)?.let { r -> shareImage(routeName(), routeSummary(r), routeName() + "\n" + routeSummary(r)) } },
                                        onPrint = {
                                            routes.getOrNull(routeIndex)?.let { r ->
                                                if (!printItinerary(context, routeName(), Trip.itineraryHtml(routeName(), routeSummary(r), routeLines(r)))) toast(R.string.mp_no_app)
                                            }
                                        },
                                        onCopyText = { routes.getOrNull(routeIndex)?.let { r -> copy(Trip.itineraryText(routeName(), routeSummary(r), routeLines(r))) } },
                                        onStep = { showStep(it) },
                                        onProbe = { f -> routes.getOrNull(routeIndex)?.let { focus = Trip.pointAt(it.points, f) } },
                                        onAnimate = { animating = !animating },
                                    ),
                                    RouteInfo(travel, tuning, climbs, focusStep, animating, plan.stops.isNotEmpty() && !navOn),
                                    extra = {
                                        val target = home
                                        JourneyRouteExtras(
                                            jr, routes[routeIndex.coerceIn(0, routes.lastIndex)], travel, heights, tuning, miles, target != null && plan.stops.lastOrNull()?.same(target) != true,
                                            JourneyRouteActions(
                                                onCost = { jr.dialog = JDialog.Costs },
                                                onStops = { jr.dialog = if (on(MapsOption.RouteExtras)) JDialog.Stops else JDialog.Ask },
                                                onSave = { jr.dialog = JDialog.Save },
                                                onHome = { backHome() },
                                            ),
                                        )
                                    },
                                )
                                4 -> { TransitSheetContent(
                                    tr,
                                    TransitActions(
                                        onClose = { tr.clear() },
                                        onStop = { stop -> scope.launch { tr.openBoard(context, servers, stop) } },
                                        onLater = { tr.plan?.next?.takeIf { it.isNotEmpty() }?.let { findTransit(it) } },
                                        onEarlier = { tr.plan?.prev?.takeIf { it.isNotEmpty() }?.let { findTransit(it) } },
                                        onNearEnd = { scope.launch { tr.preload(context, servers, tuning.walkKmh) } },
                                        onRemind = { t -> askNotices(); toast(tr.toggleRemind(context, t)) },
                                        onAlert = { leg -> askNotices(); toast(tr.toggleAlert(context, leg)) },
                                        onFocus = { leg -> fit(leg.points) },
                                        onStart = { t -> startGuide(t) },
                                        onLast = {
                                            val a = tr.from; val b = tr.to
                                            if (a != null && b != null) scope.launch { tr.more.loadTripLast(context, servers, a, b, tr.filters, tuning.walkKmh) }
                                        },
                                        onAlarmLast = { t ->
                                            askNotices()
                                            val first = t.legs.firstOrNull { it.onLine }
                                            toast(tr.more.toggleAlarm(context, "last${t.start}", (first?.start ?: t.start), first?.line.orEmpty(), first?.start ?: t.start, first?.from?.name.orEmpty()))
                                        },
                                    ),
                                    lead = { jr.carLeg?.let { car -> PnrNote(car, jr.station, miles) { startNav(route = car, mode = Travel.Car, stops = listOfNotNull(jr.station)) } } },
                                ); JourneyTransitExtras(jr, tr.shown) { jr.dialog = JDialog.Costs } }
                                5 -> HereContent(
                                    tr.more, miles,
                                    onFind = {
                                        val at = herePlace()
                                        if (at == null) { toast(R.string.mp_no_location); if (!hasLocationPermission(context)) ask() }
                                        else scope.launch { tr.more.loadHere(context, servers, at.lat, at.lon) }
                                    },
                                    onStop = { stop -> scope.launch { tr.openBoard(context, servers, stop) } },
                                    onClose = { store.set(MapsOption.TransitSheet, false); options++ },
                                )
                                3 -> ResultsSheetContent(results, position?.let { it.lat to it.lon }, miles, sheetLevel, onLevel = { sheetLevel = it; store.sheetLevel = it }, onPick = { goTo(it); selected = it }, onClose = { results = emptyList() })
                            }
                        }
                    }
                },
                detail = { current ->
                    when (current) {
                        MapsPage.Go, MapsPage.Saved -> {
                            val recents = remember(page, dialog) { store.recents() }
                            val named = herePlace()
                            val goState =
                                    GoState(
                                        plan, travel, RouteOptions(routeFlags), tuning, servers.route == MapsServers.DEFAULT_ROUTE, named, home, work, recents, recentRoutes,
                                        times.mapValues { durationText(context, it.value) }, miles, tr, news,
                                    )
                            val goActions =
                                    GoActions(
                                        onPlan = { plan = it }, onTravel = { travel = it; store.travel = it; tr.select(false) },
                                        onOptions = { routeFlags = it.bits; store.routeFlags = it.bits },
                                        onNeedsServer = { flag -> say(context.getString(R.string.mp3_own_server, RouteOptions.needs(flag))) },
                                        onCompute = { if (tr.selected) findTransit() else findRoutes() },
                                        onPickStart = { pick = Pick.Start; searchFor = ""; dialog = MapsDialog.Search },
                                        onPickStop = { pick = Pick.Stop; searchFor = ""; dialog = MapsDialog.Search },
                                        onMapStart = { mapPick = Pick.Start; page = null; selected = null },
                                        onMapStop = { mapPick = Pick.Stop; page = null; selected = null },
                                        onRecent = { pick = Pick.Stop; searchFor = it; dialog = MapsDialog.Search },
                                        onRecentRoute = { r -> plan = Plan(r.start, r.stops); travel = r.travel; store.travel = r.travel; tr.select(false); findRoutes() },
                                        onClearRecentRoutes = { store.clearRecentRoutes(); recentRoutes = emptyList() },
                                        onLoop = { meters ->
                                            val from = plan.start ?: herePlace()
                                            if (from == null) { toast(R.string.mp_no_location); if (!hasLocationPermission(context)) ask() } else {
                                                val name = context.getString(R.string.mp3_via_point)
                                                val through = Trip.loop(from.lat, from.lon, meters, loopTurn++).map { Place(name, it.first, it.second) }
                                                plan = Plan(plan.start, through + from)
                                                findRoutes()
                                            }
                                        },
                                        onPrefs = { dialog = MapsDialog.Prefs },
                                        onTransit = { transitTouched() }, onNews = { page = MapsPage.News },
                                        onBackHome = { backHome() },
                                        extra = {
                                            JourneyGoExtras(
                                                jr, plan.stops.size,
                                                JourneyGoActions(
                                                    onShortest = { shortest() },
                                                    onDelay = { m -> jr.delayMin = m; jr.arrivals = null; tr.time = if (m == 0) null else System.currentTimeMillis() + m * 60_000L; tr.arriveBy = false },
                                                    onCompare = { compareWays() }, onParkWalk = { parkWalk() }, onParkRide = { parkRide() },
                                                ),
                                            )
                                        },
                                        onNear = { val at = herePlace(); if (at == null) toast(R.string.mp_no_location) else scope.launch { tr.openNear(context, servers, at.lat, at.lon) } },
                                        onHomeWork = { isHome ->
                                            val place = if (isHome) home else work
                                            if (place == null) page = MapsPage.Saved else {
                                                plan = plan.withEnd(place)
                                                store.modeFor(if (isHome) "home" else "work")?.let { travel = it; store.travel = it }
                                            }
                                        },
                                    )
                            MapPivot(
                                current, { page = it }, bottom = if (goState.plan.stops.isNotEmpty()) ({ GoRouteButton(goState, goActions) }) else null,
                                go = {
                                GoContent(goState, goActions)
                                // The routes and tracks wait closed under the way to go (open while a track is recorded): they are tools, not the first thing to see.
                                val routesShown = routesOpen || recording
                                PageChip(stringResource(R.string.mp_routes_title) + if (routesShown) " ▲" else " ▼", routesShown, "maps:go:routes") { routesOpen = !routesOpen }
                                if (routesShown) RoutesContent(
                                    RoutesState(
                                        saved.filter { it !== trashRoute }, tracks.filter { it != trashTrack }, trackInfos, trackNames, labels, labelFilter, recording, Tracks.paused, Tracks.meters, miles,
                                        trashRoute != null || trashTrack != null,
                                    ),
                                    RoutesActions(
                                        onOpenRoute = { s ->
                                            routes = listOf(s.route); routeIndex = 0; travel = s.travel; plan = Plan(); heights = null; selected = null; page = null
                                            fit(s.route.points)
                                        },
                                        onFollowRoute = { s ->
                                            routes = listOf(s.route); routeIndex = 0; travel = s.travel; plan = Plan(); heights = null; selected = null; page = null
                                            startNav()
                                        },
                                        onDeleteRoute = { s -> pending(); trashRoute = s },
                                        onRecord = { record() },
                                        onPause = { Tracks.command(context, Tracks.PAUSE) },
                                        onStopRecording = { Tracks.command(context, Tracks.STOP); recording = false; scope.launch { delay(500); tracks = Tracks.list(context) } },
                                        onOpenTrack = { f -> openTrack(f, start = false) },
                                        onFollowTrack = { f -> openTrack(f, start = true) },
                                        onShareTrack = { f ->
                                            // The file is read and opened (a sealed one needs the Keystore, which can fail) off the main thread; a track that cannot be read is told, not a crash.
                                            scope.launch {
                                                val uri = withContext(Dispatchers.IO) { runCatching { sharedFile(f.name, Tracks.text(f)) }.getOrNull() }
                                                if (uri == null) MetroToast.show(context, R.string.mp_export_failed)
                                                else runCatching {
                                                    context.startActivity(
                                                        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/gpx+xml").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                    )
                                                }
                                            }
                                        },
                                        onDeleteTrack = { f -> pending(); trashTrack = f },
                                        onImportRoute = { routeImporter.launch(arrayOf("*/*")) },
                                        onImportMany = { manyImporter.launch(arrayOf("*/*")) },
                                        onTool = { tool = it },
                                        onFilter = { labelFilter = it },
                                        onUndo = { trashRoute = null; trashTrack = null },
                                    ),
                                )
                                },
                                saved = {
                            PlacesContent(
                                favorites, home, work, parked?.let { Place(stringResource(R.string.mp_parked), it.latitude, it.longitude) }, position, miles,
                                onPick = { goTo(it); if (parked != null && it.same(Place("", parked!!.latitude, parked!!.longitude))) travel = Travel.Foot; selected = it; page = null },
                                onHome = { plan = Plan(null, listOf(home ?: return@PlacesContent)); travel = store.modeFor("home") ?: store.travel; findRoutes() },
                                onExport = { f, list -> export("places.${f.extension}", MapsFiles.exportPlaces(f, list)) },
                                onImport = { placesImporter.launch(arrayOf("*/*")) },
                                onAddFirst = { page = null; openSearch() },
                                onRemove = { gone -> favorites = favorites.filterNot { f -> gone.any { it.same(f) } }; store.setFavorites(favorites) },
                                onRestore = { gone -> favorites = favorites + gone.filter { g -> favorites.none { it.same(g) } }; store.setFavorites(favorites) },
                                onMove = { moved, name -> favorites = favorites.map { f -> if (moved.any { it.same(f) }) f.with(category = name) else f }; store.setFavorites(favorites) },
                                lists = SavedLists(
                                    icons = listIcons, viewed = if (on(MapsOption.History)) viewed else emptyList(),
                                    onIcon = { name, icon -> store.setListIcon(name, icon); listIcons = store.listIcons() },
                                    onRename = { old, new -> store.renameList(old, new).also { if (it) { favorites = store.favorites(); listIcons = store.listIcons() } } },
                                    onNew = { name -> store.setListIcon(name, "·"); listIcons = store.listIcons() },
                                    onDelete = { name -> store.removeList(name); listIcons = store.listIcons() },
                                    onShare = ::shareList,
                                    onReplace = { favorites = it; store.setFavorites(it) },
                                    onClearViewed = { store.clearViewed(); viewed = emptyList() },
                                    travel = travel, tuning = tuning, realTimes = homeWork,
                                ),
                            )
                            TripsSection(jr) { t -> openTrip(t) }
                            if (on(MapsOption.PublicTransit)) TransitSavedRow(tr.more.favs.size) { tr.more.favOpen = true }
                                },
                            )
                        }
                        MapsPage.News -> NewsPage(news, onLoad = { scope.launch { news.load(context, servers) } }, onCity = { dialog = MapsDialog.City })
                    }
                },
            )
            if (more) MoreMenu(
                listOf<Pair<String, List<MoreItem>>>(
                    stringResource(R.string.mp2_g_routes) to listOfNotNull(
                        MoreItem(stringResource(R.string.mp_routes_title), "arrow") { tracks = Tracks.list(context); saved = store.savedRoutes(); routesOpen = true; page = MapsPage.Go },
                        MoreItem(stringResource(R.string.mp_track_start), "data") { record() }.takeIf { !recording },
                    ),
                    stringResource(R.string.mp2_g_map) to listOf(
                        MoreItem(stringResource(R.string.mp_layers), "look") { dialog = MapsDialog.Layers },
                        MoreItem(stringResource(R.string.mp_offline), "lock") { files = mapFiles(context); cacheBytes = MapsTiles.cacheBytes(); dialog = MapsDialog.Offline },
                        MoreItem(stringResource(R.string.mp2_legend), null) { dialog = MapsDialog.Legend },
                    ),
                    stringResource(R.string.mp2_g_places) to listOf(
                        MoreItem(stringResource(R.string.mp_pin_center), "locate") { page = null; (map.mapCenter as? GeoPoint)?.let { selected = Place(context.getString(R.string.mp_pin), it.latitude, it.longitude, kind = "pin") } },
                        MoreItem(stringResource(R.string.mp_park_here), "parking") { parkHere(null) },
                    ),
                    stringResource(R.string.mp8_g_transit) to listOfNotNull(MoreItem(stringResource(R.string.mp12_news), "alert") { page = MapsPage.News }.takeIf { on(MapsOption.PublicTransit) }),
                    stringResource(R.string.mp2_g_settings) to listOf(
                        MoreItem(stringResource(R.string.mp_options), "works") { dialog = MapsDialog.Options },
                        MoreItem(stringResource(R.string.mp2_guide), null) { dialog = MapsDialog.Guide },
                    ),
                ).filter { it.second.isNotEmpty() },
                onDismiss = { more = false },
            )
            if (intro) FirstRunIntro { intro = false; store.setSeen("intro"); if (!store.seen("guide")) dialog = MapsDialog.Guide }
        }
        // The bar goes while a drive or a sheet is on the map (MG26): the sheet and the strip of the drive have what is needed, Back closes them.
        val sheetOpen = page == null && !more && (selected != null || (routes.isNotEmpty() && !navOn) || (tr.plan != null && !navOn && !tr.guiding) || results.isNotEmpty())
        if (!navOn && !sheetOpen) Box(Modifier.semantics { isTraversalGroup = true; traversalIndex = -1f }) { MapsBar(
            listOf(
                AppBarItem("◎", stringResource(R.string.mp2_explore)) { more = false; page = null }.icon(Mark.Pin).marked(page == null && !more),
                AppBarItem(Mark.Arrow, stringResource(R.string.mp2_go)) { more = false; openGo() }.marked(page == MapsPage.Go && !more),
                AppBarItem(Mark.StarFill, stringResource(R.string.mp2_saved_tab)) { more = false; page = MapsPage.Saved }.marked(page == MapsPage.Saved && !more),
                AppBarItem(Mark.Menu, stringResource(R.string.mail_more)) { more = !more }.marked(more),
            ),
        ) }
    }

    TransitWheels(tr)
    when (val d = dialog) {
        null -> Unit
        MapsDialog.Search -> {
            val box = map.boundingBox
            key(dictated) { SearchDialog(
                store, favorites, home, work, position, doubleArrayOf(box.lonWest, box.latSouth, box.lonEast, box.latNorth), miles, searchFor, on(MapsOption.Dictation), onDictate = ::dictate, onNearby = { dialog = null; nearby(it) },
                onPick = {
                    dialog = null
                    when (pick) {
                        Pick.Start -> { plan = plan.withStart(it); page = MapsPage.Go }
                        Pick.Stop -> { val first = plan.stops.isEmpty() || tr.selected; plan = if (tr.selected) plan.withEnd(it) else plan.withStop(it); page = MapsPage.Go; if (first) { if (tr.selected) findTransit() else findRoutes() } }
                        null -> { goTo(it); selected = it }
                    }
                    pick = null
                },
                onShowAll = { list, words ->
                    results = list; selected = null; dialog = null; page = null; pick = null
                    fit(list.map { it.lat to it.lon })
                    markArea(words, null)
                },
                onClose = { dialog = null; pick = null },
            ) }
        }
        is MapsDialog.Edit -> EditPlaceDialog(d.place, onSave = { edited ->
            favorites = favorites.map { if (it.same(edited)) edited else it }
            store.setFavorites(favorites)
            if (selected?.same(edited) == true) selected = edited
            dialog = null
        }, onClose = { dialog = null })
        MapsDialog.Offline -> OfflineDialog(
            files, selectedFile, useFile, on(MapsOption.Fallback), cacheBytes, cacheMb,
            onSelect = { name ->
                if (name == null) { useFile = false; store.useFile = false } else { selectedFile = name; store.fileName = name; useFile = true; store.useFile = true }
            },
            onFallback = { store.set(MapsOption.Fallback, it); options++ },
            onImport = { importer.launch(arrayOf("*/*")) },
            onDelete = { f ->
                // The map is let go of before the file is deleted (the tiles read from it).
                if (f.name == selectedFile && useFile) { useFile = false; store.useFile = false }
                f.delete()
                files = mapFiles(context)
            },
            onRename = { f, name ->
                val clean = name.trim().replace(Regex("[^\\p{L}\\p{N} ._-]"), "_").take(60).ifBlank { return@OfflineDialog }
                val target = File(f.parentFile, "$clean.mbtiles")
                if (!target.exists() && f.renameTo(target)) {
                    if (f.name == selectedFile) { selectedFile = target.name; store.fileName = target.name }
                    files = mapFiles(context)
                }
            },
            onCacheLimit = { mb -> cacheMb = mb; store.cacheMb = mb; MapsTiles.configure(context, mb) },
            onPurgeOld = { scope.launch { val n = withContext(Dispatchers.IO) { MapsTiles.purgeOld() }; cacheBytes = MapsTiles.cacheBytes(); say(context.resources.getQuantityString(R.plurals.mp_cache_old_done, n, n)) } },
            onClearCache = {
                scope.launch {
                    // The file of the tiles is opened, emptied and closed off the main thread; the word "cleared" is said only when it was.
                    val ok = withContext(Dispatchers.IO) { runCatching { SqlTileWriter().let { w -> try { w.purgeCache() } finally { w.onDetach() } } }.isSuccess }
                    cacheBytes = MapsTiles.cacheBytes()
                    if (ok) toast(R.string.mp_cache_cleared)
                }
            },
            onLink = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
            onClose = { dialog = null },
        )
        MapsDialog.Layers -> LayersDialog(
            style, hiking, mine, if (on(MapsOption.PublicTransit)) liveOn else null,
            onLive = { store.set(MapsOption.TransitLive, it); options++; live.asked = 0L; live.status = 0 },
            stops = if (on(MapsOption.PublicTransit)) on(MapsOption.TransitStops) else null, onStops = { store.set(MapsOption.TransitStops, it); options++ },
            sheet = on(MapsOption.TransitSheet), onSheet = { store.set(MapsOption.TransitSheet, it); options++ },
            onStyle = { style = it; store.style = it.id },
            onHiking = { hiking = it; store.hiking = it },
            onMine = { mine = it; store.myTracks = it },
            onClose = { dialog = null },
        )
        MapsDialog.Options -> OptionsDialog(store, onPrefs = { dialog = MapsDialog.Prefs }, onNavPrefs = { dialog = null; navPrefs = true }, onServers = { dialog = MapsDialog.Servers }, onPrivacy = { dialog = MapsDialog.Privacy }, onGuide = { dialog = MapsDialog.Guide }, onChanged = { options++ }, onClose = { dialog = null }, onChips = { dialog = MapsDialog.Chips }, onCity = { dialog = MapsDialog.City }, onData = { cacheBytes = MapsTiles.cacheBytes(); dialog = MapsDialog.Space }, onHealth = { dialog = MapsDialog.Health })
        MapsDialog.Health -> HealthDialog(store) { dialog = MapsDialog.Options }
        MapsDialog.Space -> DataDialog(store, cacheBytes, cacheMb, onRestored = { favorites = store.favorites(); home = store.special("home"); work = store.special("work"); saved = store.savedRoutes(); listIcons = store.listIcons(); labels = store.labels(); chipIds = store.chips; recentRoutes = store.recentRoutes(); viewed = store.viewed(); options++ }, onClose = { dialog = MapsDialog.Options })
        MapsDialog.Servers -> ServersDialog(servers, onSave = { servers = it; store.servers = it; dialog = MapsDialog.Options }, onClose = { dialog = MapsDialog.Options })
        MapsDialog.Privacy -> PrivacyDialog(onClose = { dialog = MapsDialog.Options })
        MapsDialog.LocationOff -> LocationOffDialog(
            onSettings = { runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; dialog = null },
            onClose = { dialog = null },
        )
        MapsDialog.Guide -> GuideDialog(onClose = { closeGuide() })
        MapsDialog.Legend -> LegendDialog(onClose = { dialog = null })
        MapsDialog.Prefs -> RoutePrefsDialog(tuning, onChange = { tuning = it; store.tuning = it }, onClose = { dialog = null })
        MapsDialog.City -> CityDialog(store, onPick = { news.pickCity(it); dialog = if (page == MapsPage.News) null else MapsDialog.Options }, onClose = { dialog = if (page == MapsPage.News) null else MapsDialog.Options })
        MapsDialog.Chips -> ChipsDialog(chipIds, onChange = { chipIds = it; store.chips = it }, onClose = { dialog = null })
    }
    when (jr.dialog) {
        null -> Unit
        JDialog.Ask -> JourneyAskDialog(onOn = { store.set(MapsOption.RouteExtras, true); options++; jr.dialog = null }, onClose = { jr.dialog = null })
        JDialog.Costs -> CostDialog(
            jr, routes.getOrNull(routeIndex), tuning, if (routes.isEmpty()) tr.shown?.legs?.filter { it.onLine }?.map { it.agency }.orEmpty() else emptyList(),
            lines = if (routes.isEmpty()) tr.shown?.legs?.filter { it.onLine }?.map { it.agency to it.line }.orEmpty() else emptyList(), onClose = { jr.dialog = null },
        )
        JDialog.Stops -> StopsDialog(
            jr, miles,
            onFind = { kind, meters ->
                jr.stopKind = kind
                routes.getOrNull(routeIndex)?.let { r -> scope.launch { jr.findStops(servers, Locale.getDefault().toLanguageTag(), context.getString(kind.label), r, meters) } }
            },
            onPick = { jr.dialog = null; goTo(it); selected = it }, onClose = { jr.dialog = null },
        )
        JDialog.Save -> SaveTripDialog(if (routes.isEmpty()) "" else routeName(), onSave = ::saveTrip, onClose = { jr.dialog = null })
    }
    if (tr.ask) TransitAskDialog(onOn = { store.set(MapsOption.PublicTransit, true); if (askStops) { store.set(MapsOption.TransitStops, true); askStops = false } else tr.select(true); options++; tr.ask = false }, onClose = { tr.ask = false; askStops = false })
    tr.board?.let { b -> BoardDialog(b, onClose = { tr.board = null }, tr = tr, servers = servers, onNotices = { askNotices() }, onGo = { stop -> tr.board = null; plan = Plan(null, listOf(Place(stop.name, stop.lat, stop.lon))); tr.select(true); findTransit() }) }
    if (tr.more.favOpen) FavoritesDialog(tr, servers, onStop = { stop -> scope.launch { tr.openBoard(context, servers, stop) } }, onClose = { tr.more.favOpen = false })
    tr.nearBoard?.let { n -> NearDialog(n, miles, onStop = { stop -> tr.nearBoard = null; scope.launch { tr.openBoard(context, servers, stop) } }, onClose = { tr.nearBoard = null }) }
    if (navPrefs) NavPrefsDialog(
        store.speedLimit, store.navVoice, miles,
        onLimit = { store.speedLimit = it; if (NavSession.active) NavSession.limit = it }, onLevel = { store.navVoice = it; if (NavSession.active) NavSession.level = it },
        onClose = { navPrefs = false },
    )
    tool?.let { t ->
        TrackToolDialog(
            t, tracks, trackNames, labels, miles,
            onName = { f, text -> store.setTrackName(f.name, text); trackNames = store.trackNames() },
            onLabel = { key, text -> store.setLabel(key, text); labels = store.labels(); if (labelFilter.isNotBlank() && labelFilter !in labels.values) labelFilter = "" },
            onSaved = { id -> tracks = Tracks.list(context); toast(id) },
            onClose = { tool = null },
        )
    }
    if (NavSession.arrived) {
        val end = NavSession.arrivedAt
        val left = end?.let { e -> fix?.let { Geo.distance(it.latitude, it.longitude, e.lat, e.lon) } } ?: 0.0
        ArrivedDialog(
            end?.name.orEmpty(), travel == Travel.Car, left > 25.0,
            onPark = { parkHere(null); NavSession.clearArrived(); clearRoute() },
            onWalk = { if (end != null) { NavSession.clearArrived(); plan = Plan(null, listOf(end)); travel = Travel.Foot; store.travel = Travel.Foot; findRoutes() } },
            onClose = { NavSession.clearArrived(); clearRoute() },
        )
    }
    }
}
