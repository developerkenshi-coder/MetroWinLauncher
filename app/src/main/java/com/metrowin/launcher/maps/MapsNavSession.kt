package com.metrowin.launcher.maps

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.metrowin.launcher.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date
import kotlin.math.roundToInt

/**
 * The voice of the navigation: the speech of Android itself, in the language of the app, started only when the first instruction is spoken. While it speaks it
 * asks for the audio focus with the use "navigation guidance", so the music of another app goes down and comes back (and the volume is that of the guidance).
 */
internal class NavVoice(private val context: Context, private val onProblem: (Int) -> Unit = {}) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var waiting: String? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs).setOnAudioFocusChangeListener { }.build()

    fun speak(text: String) {
        if (tts == null) tts = TextToSpeech(context) { status ->
            // The voice of the language of the app (MT66): no engine, or the language not installed, is told once, with what to do; the drive goes on without voice.
            if (status != TextToSpeech.SUCCESS) onProblem(R.string.mt3_tts_none)
            else if (tts?.setLanguage(context.resources.configuration.locales[0]).let { it == null || it == TextToSpeech.LANG_MISSING_DATA || it == TextToSpeech.LANG_NOT_SUPPORTED }) onProblem(R.string.mt3_tts_missing)
            else ready = true
            if (ready) {
                tts?.setAudioAttributes(attrs)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) { audio.abandonAudioFocusRequest(focus) }
                    @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) { audio.abandonAudioFocusRequest(focus) }
                })
                waiting?.let { say(it) }
            }
        }
        if (ready) say(text) else waiting = text
    }

    private fun say(text: String) {
        audio.requestAudioFocus(focus)
        // A word that could not be queued would never end, and the music would stay low: the focus is given back.
        if (tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "maps") != TextToSpeech.SUCCESS) audio.abandonAudioFocusRequest(focus)
    }

    fun shutdown() {
        tts?.stop(); tts?.shutdown(); tts = null; ready = false
        audio.abandonAudioFocusRequest(focus)
    }
}

/** What a drive is asked with: the servers, the numbers of the time, the flags of the route, and the unit. */
internal class NavConfig(val servers: MapsServers, val tuning: RouteTuning, val flags: Int, val miles: Boolean)

/**
 * The drive, kept out of the screen so that it goes on when the screen is not there (the phone in the pocket, the app in the background, the activity made
 * again). It listens to the GPS, follows the route, says the turns, warns, asks for a new route when the road is left and keeps the notification text. The
 * screen only shows what is in it. The drive is saved to a file, so that a restart of the app (or of the process) picks it up again.
 */
internal object NavSession {
    var active by mutableStateOf(false); private set
    var route by mutableStateOf<Route?>(null); private set
    var index by mutableIntStateOf(0); private set
    var toNext by mutableDoubleStateOf(0.0); private set
    var remaining by mutableDoubleStateOf(0.0); private set
    var etaSeconds by mutableDoubleStateOf(0.0); private set
    /** The index of the point of the line passed last (what is behind is drawn lighter). */
    var passed by mutableIntStateOf(0); private set
    var rerouting by mutableStateOf(false); private set
    var paused by mutableStateOf(false); private set
    /** On a line that came from a file the drive does not make a new route: it only says that you are off it. */
    var offTrack by mutableStateOf(false); private set
    var overLimit by mutableStateOf(false); private set
    var arrived by mutableStateOf(false); private set
    /** The name of the stop just reached (not the end), once, for the screen to show. */
    var stopReached by mutableStateOf<String?>(null)
    var simulating by mutableStateOf(false); private set
    var simKmh by mutableIntStateOf(50)
    var fix by mutableStateOf<Location?>(null); private set
    var snapped by mutableStateOf<NavMath.Snap?>(null); private set
    var stopsLeft by mutableStateOf<List<Place>>(emptyList()); private set
    var level by mutableIntStateOf(0)
    var limit by mutableIntStateOf(0)
    /** A word for the user that the screen shows once as a toast (a string resource): the voice that is missing, a road marked closed. */
    var tell by mutableStateOf<Int?>(null)
    /** The last instruction said or shown, for the touch on the strip and the volume keys. */
    var travel = Travel.Car; private set

    @Volatile var noticeTitle = ""; private set
    @Volatile var noticeText = ""; private set
    @Volatile var notice = false; private set
    @Volatile var lockScreen = false; private set

    private lateinit var app: Context
    /** The clock of the session: the phone's, or one a test moves (the waits of the reroute, the saves, the tunnel guess). */
    internal var clock: () -> Long = System::currentTimeMillis
    /** The store of the options, made once (it reads the preferences live): a new one for every word spoken was a migration check and a clock each time. */
    private val store by lazy { MapsStore(app) }
    private var cfg = NavConfig(MapsServers(), RouteTuning(), 0, false)
    private var voice: NavVoice? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val stops = ArrayList<Place>()
    private var n = Nav()
    private var cum = DoubleArray(0)
    private var starts = DoubleArray(0)
    private var total = 0.0
    private var speeds = NavMath.Speeds()
    private var gps = NavMath.Gps(2000, 5f)
    private var follow = Follower(emptyList(), DoubleArray(0))
    private val filter = FixFilter()
    private var lastReal = 0L
    private val arbiter = FixArbiter()
    private var lastWake = 0L
    /** The clock of the GPS at the last real fix: the follower keeps the times of the GPS, so the tunnel guess must be made on that clock, not on the one of the phone. */
    private var lastGpsTime = 0L
    /** Since when the phone has not moved (speed under 0.5 m/s), or 0: at a red light the next turn is not announced again and again. */
    private var stillSince = 0L
    private var ticker: Job? = null
    private var listening = false
    private var lastSave = 0L
    private var lastReroute = 0L
    private var sim: Job? = null
    private var rerouteJob: Job? = null
    /** Requests for a new route that found none, in a row: each makes the wait before the next longer (8, 16, 32, 64 s). */
    private var rerouteFails = 0
    private var simMeters = 0.0

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            // The satellites' fix goes through the filter, and only one that passed counts as "the signal is there" (a fix thrown away must not stop the guess through a tunnel); then the
            // arbiter lets the network in when the satellites are silent.
            val good = (if (location.provider == LocationManager.GPS_PROVIDER) filter.accept(location) else location) ?: return
            if (!arbiter.allow(good, android.os.SystemClock.elapsedRealtime())) return
            GpsHealth.fix(FixArbiter.isSatellite(good.provider))
            lastReal = clock()
            lastGpsTime = good.time
            GpsHealth.estimated = false
            onFix(good)
        }
        // The phone's GPS switched off and on during a drive (MT54): the state of the drive stays, the GPS is asked again when it is back.
        override fun onProviderEnabled(provider: String) { GpsHealth.providerChanged(); if (active && !simulating) listen() }
        override fun onProviderDisabled(provider: String) { GpsHealth.providerChanged() }
        @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
    }

    /** The drive begins on [r]: [destinations] are the stops still to reach, the last one is the end. [at] is the step it is already at (a drive taken up again). */
    fun start(context: Context, r: Route, mode: Travel, destinations: List<Place>, config: NavConfig, simulate: Boolean = false, at: Int = 0) {
        if (r.points.isEmpty()) return // nothing to follow
        app = context.applicationContext
        cfg = config
        travel = mode
        level = store.navVoice
        limit = store.speedLimit
        notice = store.on(MapsOption.NavNotice)
        lockScreen = store.on(MapsOption.NavLock)
        stops.clear()
        stops += destinations.ifEmpty { listOf(Place("", r.points.last().first, r.points.last().second)) }
        stopsLeft = stops.toList()
        n = Nav().also { it.index = at }
        speeds = NavMath.Speeds()
        rerouteFails = 0
        paused = false; rerouting = false; offTrack = false; overLimit = false; arrived = false; stopReached = null; fix = null; snapped = null
        filter.reset(); arbiter.reset(); lastReal = 0L; lastGpsTime = 0L; stillSince = 0L; GpsHealth.estimated = false
        useRoute(r)
        index = at
        active = true
        simulating = simulate
        if (at == 0) r.steps.firstOrNull()?.let { say(stepText(app, it), true) }
        refresh(null)
        save()
        if (simulate) simulate() else {
            listen()
            GpsHealth.start(app, "drive")
            // The drive keeps going with the screen off (MT62): a foreground service of the location kind, always for a real drive; [notice] only says how much its notification shows.
            if (!Tracks.command(app, Tracks.NAV)) tell = R.string.mt3_need_precise
            ticker?.cancel()
            ticker = scope.launch { while (active) { delay(1000); estimate() } }
        }
    }

    /** The signal is gone (a tunnel, MT61): after three seconds the position goes on along the route at the speed it had, for at most two minutes. */
    private fun estimate() {
        if (paused || simulating) return
        // No fix of any kind for 20 s: some phones let a provider fall asleep after a long gap (a tunnel, a car park); asking again wakes it. At most once in 20 s.
        if (lastReal != 0L && clock() - lastReal > 20_000L && clock() - lastWake > 20_000L) { lastWake = clock(); listen() }
        if (clock() - lastReal < 3000) return
        val f = follow.blind(lastGpsTime + (clock() - lastReal), lastGpsTime) ?: return
        GpsHealth.estimated = true
        onFix(f)
    }

    /** A drive saved before the app was closed is taken up again; false when there is none, or it is too old. */
    fun restore(context: Context, config: NavConfig): Boolean {
        if (active) return false
        val file = File(mapsDir(context), FILE)
        // A file that is not there, is empty, is cut short or says something no drive can follow is dropped and nothing starts (MT69).
        val saved = runCatching { NavMath.decode(file.readText(), clock()) }.getOrNull()
        if (saved == null) { file.delete(); return false }
        start(context, saved.route, saved.travel, saved.stops, config, at = saved.index)
        return true
    }

    fun stop() {
        if (!active) return
        end()
        File(mapsDir(app), FILE).delete()
        route = null
    }

    /** The screen has shown the arrival. */
    fun clearArrived() { arrived = false }

    private fun end(keepVoice: Boolean = false) {
        active = false
        sim?.cancel(); sim = null; simulating = false
        ticker?.cancel(); ticker = null
        // An answer still on its way must not land on the next drive.
        rerouteJob?.cancel(); rerouteJob = null
        GpsHealth.estimated = false
        GpsHealth.stop(app, "drive")
        stopListening()
        if (!keepVoice) { voice?.shutdown(); voice = null }
        rerouting = false
    }

    private fun useRoute(r: Route) {
        route = r
        cum = NavMath.cumulative(r.points)
        total = cum.lastOrNull() ?: 0.0
        starts = NavMath.stepStarts(r.steps, total)
        passed = 0
        follow = Follower(r.points, cum)
        remaining = total
        etaSeconds = r.seconds
        n.far = -1; n.near = -1
    }

    // --- the position

    @SuppressLint("MissingPermission")
    private fun listen() {
        val lm = app.getSystemService(LocationManager::class.java)
        runCatching { lm.removeUpdates(listener) }
        // Every source the phone has, the satellites first (all the constellations behind "gps"), the fused provider and the network as the way on when the sky cannot be seen:
        // asking only the satellites left the drive without a position in a street between tall buildings, in a car park, or on a phone with no GPS chip.
        val sources = Gps.sources(lm, Gps.precise(app))
        val asked = sources.count { p ->
            val slow = p == LocationManager.NETWORK_PROVIDER
            runCatching { lm.requestLocationUpdates(p, if (slow) maxOf(3000L, gps.minTimeMs) else gps.minTimeMs, if (slow) 0f else gps.minMeters, listener, Looper.getMainLooper()) }.isSuccess
        }
        listening = asked > 0
        // No source at all: the permission is gone, or the location is switched off (the screen already says it): the drive would look alive and never get a fix.
        if (asked == 0) tell = R.string.mt3_need_precise
    }

    private fun stopListening() {
        if (listening) runCatching { app.getSystemService(LocationManager::class.java).removeUpdates(listener) }
        listening = false
    }

    /** The GPS asked again only when the best way to ask has changed. */
    private fun adapt(speedMs: Double) {
        val next = NavMath.gps(speedMs, toNext)
        if (!simulating && (next.minTimeMs != gps.minTimeMs)) { gps = next; listen() }
    }

    fun onFix(f: Location) {
        fix = f
        val r = route ?: return
        if (!active || paused) return
        val now = clock()
        val speed = if (f.hasSpeed()) f.speed.toDouble() else 0.0
        // A fix of the network has no speed: it is not a reading of 0 m/s (that would pull the average, the ETA and the "waiting" down).
        if (f.hasSpeed()) {
            speeds.add(now, speed)
            if (speed < 0.5) { if (stillSince == 0L) stillSince = now } else stillSince = 0L
        }
        // On the road: the position is put on the line (by the guess of [Follower]), and what remains is measured along it.
        val result = follow.update(f, travel)
        val snap = result.snap
        val onRoad = result.onRoad
        snapped = snap
        val before = n.index
        if (onRoad && snap != null) {
            passed = snap.index
            val along = cum[snap.index] + snap.along
            remaining = (total - along).coerceAtLeast(0.0)
            // The step by the position alone may be one ahead of the one by the way along (a close turn), never more: two turns close together are not both skipped by one fix.
            val byAlong = NavMath.advanceAlong(starts, n.index, along)
            n.index = maxOf(minOf(Navigation.advance(r.steps, n.index, f.latitude, f.longitude), byAlong + 1), byAlong)
            toNext = r.steps.getOrNull(n.index + 1)?.let { (starts[n.index + 1] - along).coerceAtLeast(0.0) } ?: 0.0
        } else {
            n.index = Navigation.advance(r.steps, n.index, f.latitude, f.longitude)
            toNext = Navigation.toNext(r.steps, n.index, f.latitude, f.longitude)
        }
        index = n.index
        repeat(NavMath.passedStops(r.steps, before, n.index)) { reachedStop() }
        val end = r.points.last()
        val arriveRadius = if (travel == Travel.Car) 40.0 else 25.0
        if (NavMath.arrived(total, remaining, n.index >= r.steps.lastIndex, Geo.distance(f.latitude, f.longitude, end.first, end.second), arriveRadius)) return arrive()
        etaSeconds = NavMath.eta(remaining, total, r.seconds, speeds.average(), speeds.spanSeconds(), travel)

        // The speed over the limit chosen by the user.
        val over = NavMath.over(speed * 3.6, limit, n.over)
        if (over && !n.over) { say(app.getString(R.string.mp4_slow_down), false); buzz(longArrayOf(0, 150, 100, 150)) }
        n.over = over
        overLimit = over

        // The road left: a new route (or, on a line from a file, only the word that you are off it).
        if (onRoad) {
            if (result.offBefore >= NavMath.OFF_FIXES && offTrack) { say(app.getString(R.string.mp4_back_on_track), false); offTrack = false }
            n.offSaid = false
        }
        if (follow.off >= NavMath.OFF_FIXES) {
            if (r.fromFile) {
                if (!offTrack) { offTrack = true; say(app.getString(R.string.mp4_off_track), true); buzz(longArrayOf(0, 400, 150, 400)) }
            } else reroute(f)
        }

        // The words and the buzz: the far call, the near call (once for each step).
        val next = NavMath.upcoming(r.steps, n.index, 0)
        val waiting = stillSince != 0L && now - stillSince > 20_000L
        if (next != null && !rerouting && follow.off == 0 && !waiting) when (NavMath.due(n, n.index + 1, toNext, speed)) {
            1 -> say(Speech.instruction(app, toNext, next, cfg.miles), NavMath.important(next))
            2 -> { say(stepText(app, next), NavMath.important(next)); NavMath.vibration(next)?.let { buzz(it) } }
        }
        adapt(speed)
        refresh(f)
        if (now - lastSave > 15_000) save()
    }

    // --- stops, the end

    private fun reachedStop() {
        if (stops.size < 2) return
        val name = stops.removeAt(0).name.ifBlank { app.getString(R.string.mp2_to) }
        stopsLeft = stops.toList()
        stopReached = name
        say(app.getString(R.string.mp4_stop_reached, name), true)
        buzz(longArrayOf(0, 200, 100, 200))
        save()
    }

    private fun arrive() {
        say(app.getString(R.string.mp_step_arrive), true)
        buzz(longArrayOf(0, 500))
        val place = stops.lastOrNull()
        val talking = voice
        end(keepVoice = true)
        // The last words are let finish before the voice is let go.
        scope.launch { delay(8000); if (!active) { talking?.shutdown(); if (voice === talking) voice = null } }
        File(mapsDir(app), FILE).delete()
        arrivedAt = place
        arrived = true
    }

    /** The end of the last drive (where it was going), for the dialog of the arrival. */
    var arrivedAt: Place? = null; private set

    /** Skips the stop that is next: the route is made again from where you are to the stops after it. With one stop left it does nothing. */
    fun skipStop() {
        if (!active || stops.size < 2) return
        // The stop is taken out only when the new route is in place: a request that is swallowed or fails leaves the stop where it was.
        fix?.let { lastReroute = 0; follow.off = NavMath.OFF_FIXES; reroute(it, force = true, skip = true) }
    }

    /** The user says the road ahead is closed (MT72): a point 120 m ahead on the route is kept for 12 hours, and a new route is asked for at once, among whose alternatives the ones that pass near it come last. */
    fun reportClosed() {
        val r = route ?: return
        val f = fix ?: return
        if (!active || simulating) return
        val (lat, lon, _) = NavMath.along(r.points, (follow.along + 120.0).coerceAtMost(total))
        ClosedRoads.add(app, lat, lon, clock())
        tell = R.string.mt3_closed_done
        lastReroute = 0
        reroute(f, force = true)
    }

    fun togglePause() {
        paused = !paused
        refresh(fix)
    }

    // --- a new route

    private fun reroute(f: Location, force: Boolean = false, skip: Boolean = false) {
        val now = clock()
        if (rerouting || (!force && now - lastReroute < 8000L shl rerouteFails.coerceAtMost(3))) return
        // Standing still is not leaving the road: the position wanders by itself.
        if (!force && f.hasSpeed() && f.speed < 1f) return
        lastReroute = now
        rerouting = true
        if (!n.offSaid) { n.offSaid = true; say(app.getString(R.string.mp4_nav_recalc), true) }
        val ask = RouteOptions(cfg.flags).usable(cfg.servers)
        val skipped = if (skip) stops.firstOrNull() else null
        val through = listOf(Place("", f.latitude, f.longitude)) + (if (skip) stops.drop(1) else stops)
        val mode = travel
        // The way the phone goes (MT70, MT71) and the roads the user said are closed (MT72).
        val heading = if (Gps.trustHeading(f)) f.bearing.toDouble() else null
        val closed = ClosedRoads.active(app, now)
        rerouteJob?.cancel()
        rerouteJob = scope.launch {
            var found: Route? = null
            var tries = 0
            // A slow or missing server is asked again, a few times, a little later each time; the road is not announced as left again meanwhile.
            // Only the first try carries the heading: a road with no segment that way would otherwise be "no route".
            while (found == null && tries < 3 && active) {
                tries++
                val bearing = heading?.takeIf { tries == 1 }?.roundToInt()
                val answer = netIo { MapsNet.answer(mode, through, ask.exclude(mode), cfg.servers, ask.profile(mode), bearing) }
                found = answer.routes?.take(3)?.map { Trip.timed(it, mode, cfg.tuning) }?.let { NavMath.pickReroute(it, heading, closed, ask.has(RouteOptions.SHORT)) }
                if (found == null) { if (answer.unreachable) break; delay(4000L * tries) }
            }
            rerouting = false
            if (found == null) { rerouteFails++; if (active) tell = R.string.mp_route_failed } else rerouteFails = 0
            if (found != null && active) {
                if (closed.isNotEmpty() && ClosedRoads.touches(found, closed)) tell = R.string.mt3_closed_unavoidable
                if (skipped != null && stops.firstOrNull() === skipped) { stops.removeAt(0); stopsLeft = stops.toList() }
                useRoute(found); n.index = 0; index = 0; n.offSaid = false; refresh(fix); save()
            }
        }
    }

    // --- the words and the buzz

    /** [important] is for what the level "main turns" still says; the levels "vibration only" and "mute" say nothing. */
    private fun say(text: String, important: Boolean) {
        lastSaid = text
        val effective = if (!store.on(MapsOption.Voice)) maxOf(level, 2) else level
        if (effective == 0 || (effective == 1 && important)) voiceOrNew().speak(text)
    }

    private fun voiceOrNew() = voice ?: NavVoice(app) { tell = it }.also { voice = it }

    private var lastSaid = ""

    private fun buzz(pattern: LongArray) {
        if (level >= 3) return
        runCatching { app.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(pattern, -1)) }
    }

    /** Says the next instruction again (the touch on the strip, the volume keys). */
    fun again() {
        val r = route ?: return
        val next = NavMath.upcoming(r.steps, index, 0) ?: return
        val text = Speech.instruction(app, toNext, next, cfg.miles)
        val effective = if (!store.on(MapsOption.Voice)) maxOf(level, 2) else level
        // Asked for by hand, the voice answers at every level that has a voice.
        if (effective <= 1) voiceOrNew().speak(text)
    }

    fun chooseLevel(value: Int) { level = value; store.navVoice = value }

    // --- the notification text (read by the service) and the file

    private fun refresh(f: Location?) {
        val r = route ?: return
        val next = NavMath.upcoming(r.steps, index, 0)
        noticeTitle = if (paused) app.getString(R.string.mp4_nav_paused) else if (rerouting) app.getString(R.string.mp4_nav_recalc) else if (next == null) app.getString(R.string.mp_step_arrive) else app.getString(R.string.mp_nav_in, distanceText(toNext, miles = cfg.miles), stepText(app, next))
        noticeText = app.getString(R.string.mp_arrive_at, arriveAt(app, etaSeconds)) + " · " + distanceText(remaining, miles = cfg.miles)
    }

    /** The drive written now (a crash is about to end the process, see [NavCrash]). */
    fun saveNow() = save()

    private fun save() {
        val r = route ?: return
        lastSave = clock()
        // Never half written (MT69): a crash while saving leaves the file of before.
        AtomicText.write(File(mapsDir(app), FILE), NavMath.encode(r, stops, travel, n.index, lastSave))
    }

    // --- a simulated drive (T70)

    private fun simulate() {
        val r = route ?: return
        simMeters = 0.0
        sim?.cancel() // two starts in a row would run two feeders
        sim = scope.launch {
            while (active) {
                val (lat, lon, heading) = NavMath.along(r.points, simMeters)
                val l = Location("sim").apply { latitude = lat; longitude = lon; bearing = heading; speed = (simKmh / 3.6).toFloat(); accuracy = 5f; time = clock() }
                onFix(l)
                delay(1000)
                if (!paused) simMeters += simKmh / 3.6
                if (simMeters > total + 60) break
            }
        }
    }

    private const val FILE = "nav.json"

    /** The clock time of an arrival [seconds] from now, as the phone writes the time. */
    fun arriveAt(context: Context, seconds: Double): String = DateFormat.getTimeFormat(context).format(Date(clock() + (seconds * 1000).toLong()))
}
