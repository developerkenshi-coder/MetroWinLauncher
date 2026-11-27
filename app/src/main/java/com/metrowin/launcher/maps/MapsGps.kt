package com.metrowin.launcher.maps

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** What the position of the phone is worth (MT49 to MT56, MT63): all pure or nearly, a test feeds it `Location`s. */
internal object Gps {
    /** A heading is trusted to turn the map or to lean the dot only when the phone moves and says its own direction is not guesswork (MT55). */
    fun trustHeading(speed: Float, hasBearing: Boolean, bearingAccuracy: Float?, speedAccuracy: Float?): Boolean =
        hasBearing && speed >= 1f && (bearingAccuracy == null || bearingAccuracy <= 30f) && (speedAccuracy == null || speedAccuracy <= speed * 0.5f)

    fun trustHeading(f: Location) = trustHeading(
        if (f.hasSpeed()) f.speed else 0f, f.hasBearing(), f.bearingAccuracyDegrees.takeIf { f.hasBearingAccuracy() }, f.speedAccuracyMetersPerSecond.takeIf { f.hasSpeedAccuracy() },
    )

    /** The height above the sea (the geoid) when Android 14 or later knows it, the height above the ellipsoid (what the GPS gives, some 50 m off in places) when not, null when there is none (MT56). */
    fun altitude(f: Location): Double? = when {
        Build.VERSION.SDK_INT >= 34 && f.hasMslAltitude() -> f.mslAltitudeMeters
        f.hasAltitude() -> f.altitude
        else -> null
    }

    /** True when the phone may give the precise position (the user may allow only the approximate one since Android 12). */
    fun precise(context: Context) = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * The providers to ask for the position, the best first, among those the phone has switched on: the satellites ("gps": every constellation the chip hears, with the precise
     * permission), the fused provider of Android 12 and later, and the network. A phone with no GPS chip, or with only the approximate position allowed, is left with the last ones.
     */
    fun sources(manager: LocationManager?, precise: Boolean): List<String> {
        val on = runCatching { manager?.getProviders(true) }.getOrNull().orEmpty()
        return buildList {
            if (precise && LocationManager.GPS_PROVIDER in on) add(LocationManager.GPS_PROVIDER)
            if (Build.VERSION.SDK_INT >= 31 && LocationManager.FUSED_PROVIDER in on) add(LocationManager.FUSED_PROVIDER)
            if (LocationManager.NETWORK_PROVIDER in on) add(LocationManager.NETWORK_PROVIDER)
        }
    }

    fun angle(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return if (d > 180.0) 360.0 - d else d
    }
}

/**
 * Between the phone's GPS and the map (MT49, MT50): a fix whose accuracy is too poor for the speed, or that is too far from the one before to be possible, is thrown away
 * (after four in a row the new place is taken as the true one), and at a walking pace the place is smoothed by a Kalman filter of one number for each axis (written here,
 * no library). Only fixes of the GPS are touched; those of the network, and the made-up ones of a test drive, pass as they are.
 */
internal class FixFilter {
    private var last: Location? = null
    private var rejects = 0
    private var lat = 0.0
    private var lon = 0.0
    private var variance = -1.0
    private var at = 0L

    fun reset() { last = null; rejects = 0; variance = -1.0 }

    /** The fix to use, or null when it is thrown away. */
    fun accept(f: Location): Location? {
        if (f.provider != LocationManager.GPS_PROVIDER) return f
        val prev = last
        if (prev != null) {
            val age = f.time - prev.time
            if (poor(prev, f)) {
                // Too poor for the speed: thrown away while the last good fix is still fresh. When the signal fades (a street between tall buildings, a car park) the poor fix is the
                // best the phone has, and a dot that stops is worse than a dot that is a bit wide: it is taken after 3 s if it is not terrible, after 10 s whatever it is.
                val taken = (age >= POOR_AFTER_MS && f.hasAccuracy() && f.accuracy <= 3 * maxAccuracy(speedOf(prev, f))) || age >= GIVE_UP_MS
                if (!taken) return null
                variance = -1.0
            } else if (jump(prev, f) && ++rejects <= MAX_REJECTS) return null
            else if (rejects > MAX_REJECTS || jump(prev, f)) variance = -1.0
        }
        rejects = 0
        last = f
        return smooth(f)
    }

    private fun smooth(f: Location): Location {
        val speed = if (f.hasSpeed()) f.speed else 0f
        if (speed >= LOW_SPEED || !f.hasAccuracy() || f.accuracy <= 0f) { variance = -1.0; return f }
        val acc = f.accuracy.toDouble().coerceAtLeast(1.0)
        val dt = (f.time - at) / 1000.0
        at = f.time
        if (variance < 0 || dt < 0 || dt > 30) { lat = f.latitude; lon = f.longitude; variance = acc * acc; return f }
        // The estimate walks on with the speed and the heading the phone reports, so the filter does not lag behind a walker.
        if (f.hasBearing() && speed >= 0.3f) {
            val rad = Math.toRadians(f.bearing.toDouble())
            lat += dt * speed * cos(rad) / METERS_PER_DEGREE
            lon += dt * speed * sin(rad) / (METERS_PER_DEGREE * cos(Math.toRadians(lat)).coerceAtLeast(0.01))
        }
        val process = maxOf(1.0, speed.toDouble())
        variance += dt * process * process
        val k = variance / (variance + acc * acc)
        lat += k * (f.latitude - lat)
        lon += k * (f.longitude - lon)
        variance *= 1 - k
        return Location(f).apply { latitude = lat; longitude = lon; accuracy = minOf(f.accuracy, sqrt(variance).toFloat().coerceAtLeast(1f)) }
    }

    companion object {
        const val MAX_REJECTS = 4
        /** How long a poor fix is refused while the last good one is fresh, and when a fix is taken however poor it is. */
        const val POOR_AFTER_MS = 3_000L
        const val GIVE_UP_MS = 10_000L
        const val LOW_SPEED = 3f
        /** What no car, train or phone on a plane near the ground does in a second: more than this, in meters a second, and the fix is a jump of the GPS. */
        const val MAX_SPEED = 70.0
        private const val METERS_PER_DEGREE = 111_320.0

        /** The worst accuracy that is believed: the faster the phone goes, the less a wide circle is worth. */
        fun maxAccuracy(speed: Float) = if (speed < 2f) 100f else if (speed < 10f) 60f else 40f

        fun implausible(prev: Location, f: Location): Boolean = poor(prev, f) || jump(prev, f)

        private fun speedOf(prev: Location, f: Location) = if (f.hasSpeed()) f.speed else if (prev.hasSpeed()) prev.speed else 0f

        fun poor(prev: Location, f: Location): Boolean = f.hasAccuracy() && f.accuracy > maxAccuracy(speedOf(prev, f))

        fun jump(prev: Location, f: Location): Boolean {
            val dt = ((f.time - prev.time) / 1000.0).coerceAtLeast(0.2)
            return Geo.distance(prev.latitude, prev.longitude, f.latitude, f.longitude) > prev.accuracy + f.accuracy + MAX_SPEED * dt
        }
    }
}

/**
 * Which source the position comes from, whatever the phone has: the satellites (the GPS and every constellation with it, Galileo, GLONASS, BeiDou, are all behind the provider "gps"),
 * the fused provider of Android 12 and later (satellites, Wi-Fi, cell and sensors together), and the network (Wi-Fi and cell, with no satellite at all, on a phone with no GPS or
 * where the sky cannot be seen). A fix of the satellites or the fused provider is always good to use; a fix of the network only when they are silent for [staleMs], or when it is much
 * better than what the satellites gave a moment ago (Wi-Fi indoors: some meters, against a satellite circle of sixty). Pure: the clock is given.
 */
internal class FixArbiter(private val staleMs: Long = STALE_MS) {
    private var goodAt = Long.MIN_VALUE
    private var gpsAt = Long.MIN_VALUE
    private var goodAccuracy = 0f
    private var goodSpeed = 0f

    fun reset() { goodAt = Long.MIN_VALUE; gpsAt = Long.MIN_VALUE }

    private fun remember(f: Location, nowMs: Long) {
        goodAt = nowMs
        goodAccuracy = if (f.hasAccuracy()) f.accuracy else 20f
        goodSpeed = if (f.hasSpeed()) f.speed else 0f
    }

    /**
     * True when the fix is to be used; [nowMs] is a monotonic clock in milliseconds. One source at a time: while the satellites ("gps") speak the other two are silent, unless they are
     * much better (they used to be mixed, and the dot went back and forth between two places of a few meters' difference, on the wrong side of the road half of the time).
     */
    fun allow(f: Location, nowMs: Long): Boolean {
        if (f.provider == LocationManager.GPS_PROVIDER) { gpsAt = nowMs; remember(f, nowMs); return true }
        val gpsFresh = gpsAt != Long.MIN_VALUE && nowMs - gpsAt <= staleMs
        val fused = isSatellite(f.provider)
        // The fused provider is the first choice only where the satellites do not speak (the approximate position only, a phone with no chip, a long silence).
        if (fused && !gpsFresh) { remember(f, nowMs); return true }
        if (!fused && (goodAt == Long.MIN_VALUE || nowMs - goodAt > staleMs)) return true
        // Much better than the last good circle: Wi-Fi indoors (some meters, against a satellite circle of sixty). Not at a driving pace: a scan of Wi-Fi or cells is old by the time it arrives.
        if (goodSpeed >= DRIVING) return false
        val better = f.hasAccuracy() && f.accuracy + MARGIN < goodAccuracy
        if (better && fused) remember(f, nowMs)
        return better
    }

    companion object {
        const val STALE_MS = 6_000L
        private const val MARGIN = 15f
        private const val DRIVING = 3f

        /** The providers whose fixes are the first choice. */
        fun isSatellite(provider: String?) = provider == LocationManager.GPS_PROVIDER || (Build.VERSION.SDK_INT >= 31 && provider == LocationManager.FUSED_PROVIDER)
    }
}

/** A stop (MT52): under 0.5 m/s for 20 s. Fixes with no speed count as slow while they stay within 10 m of where the stop began. */
internal class RestWatch(private val needMs: Long = 20_000) {
    var resting = false
        private set
    private var since = -1L
    private var anchor: Location? = null

    fun reset() { resting = false; since = -1L; anchor = null }

    /** True when the state changed. */
    fun update(f: Location): Boolean {
        val a = anchor
        val slow = if (f.hasSpeed()) f.speed < 0.5f else a == null || Geo.distance(a.latitude, a.longitude, f.latitude, f.longitude) < 10.0
        val was = resting
        if (!slow) { since = -1L; anchor = null; resting = false; return was }
        if (since < 0) { since = f.time; anchor = f }
        resting = f.time - since >= needMs
        return resting != was
    }
}

/** "Weak signal" (MT51): shown only after [showAfterMs] of bad signal and hidden only after [hideAfterMs] of good, so the line does not blink. */
internal class SignalWatch(private val showAfterMs: Long = 8_000, private val hideAfterMs: Long = 4_000) {
    var weak = false
        private set
    private var badSince = -1L
    private var goodSince = -1L

    fun update(nowMs: Long, bad: Boolean): Boolean {
        if (bad) {
            goodSince = -1L
            if (badSince < 0) badSince = nowMs
            if (nowMs - badSince >= showAfterMs) weak = true
        } else {
            badSince = -1L
            if (goodSince < 0) goodSince = nowMs
            if (weak && nowMs - goodSince >= hideAfterMs) weak = false
        }
        return weak
    }
}

/** The one line the map says about the position, in order of importance. */
internal enum class GpsNote(@param:StringRes val text: Int) {
    None(0), Estimated(R.string.mt3_gps_estimated), Off(R.string.mt3_gps_off), Approx(R.string.mt3_gps_approx), Weak(R.string.mt3_gps_weak),
}

/**
 * How the position is doing (MT51, MT54, MT63): the satellites used (`GnssStatus`), the age of the last fix, whether the GPS is on and whether the precise position is allowed.
 * The screen and the drive start it ([start]) and let it go ([stop]); it listens to the satellites only while someone needs it.
 */
internal object GpsHealth {
    @Volatile private var lastFixAt = 0L
    /** The last fix of the satellites (or of the fused provider): the network may go on giving fixes when the sky is hidden, and that is a weak signal, not a good one. */
    @Volatile private var lastSatelliteAt = 0L
    @Volatile private var used = -1
    @Volatile private var constellations = ""
    @Volatile var estimated = false
    private var off = false
    private var checkedAt = 0L
    private val watch = SignalWatch()
    private val owners = HashSet<String>()
    private var callback: GnssStatus.Callback? = null

    fun fix(satellite: Boolean = true) {
        val now = SystemClock.elapsedRealtime()
        lastFixAt = now
        if (satellite) lastSatelliteAt = now
    }

    /** The satellites in use by constellation, e.g. "GPS 9 · Galileo 6 · BeiDou 4", or empty when the phone has not said. */
    fun satellites(): String = constellations

    /** A provider was switched on or off: the next [note] asks again. */
    fun providerChanged() { checkedAt = 0L }

    @SuppressLint("MissingPermission")
    fun start(context: Context, owner: String) {
        owners += owner
        if (callback != null || !Gps.precise(context)) return
        val manager = context.getSystemService(LocationManager::class.java) ?: return
        lastFixAt = SystemClock.elapsedRealtime(); lastSatelliteAt = lastFixAt
        val cb = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                val count = HashMap<Int, Int>()
                for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) count.merge(status.getConstellationType(i), 1, Int::plus)
                used = count.values.sum()
                constellations = count.entries.sortedByDescending { it.value }.joinToString(" · ") { constellationName(it.key) + " " + it.value }
            }
        }
        val ok = runCatching {
            if (Build.VERSION.SDK_INT >= 30) manager.registerGnssStatusCallback(ContextCompat.getMainExecutor(context), cb)
            else @Suppress("DEPRECATION") manager.registerGnssStatusCallback(cb, Handler(Looper.getMainLooper()))
        }.isSuccess
        if (ok) callback = cb
    }

    fun stop(context: Context, owner: String) {
        owners -= owner
        val cb = callback ?: return
        if (owners.isNotEmpty()) return
        runCatching { context.getSystemService(LocationManager::class.java)?.unregisterGnssStatusCallback(cb) }
        callback = null
        used = -1
    }

    /** The names of the constellations (proper names, not translated). */
    fun constellationName(type: Int): String = when (type) {
        GnssStatus.CONSTELLATION_GPS -> "GPS"
        GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
        GnssStatus.CONSTELLATION_GALILEO -> "Galileo"
        GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou"
        GnssStatus.CONSTELLATION_QZSS -> "QZSS"
        GnssStatus.CONSTELLATION_SBAS -> "SBAS"
        GnssStatus.CONSTELLATION_IRNSS -> "NavIC"
        else -> "?"
    }

    /** The line to say now. Bad signal is: one to three satellites in use, or no fix of the satellites for ten seconds (fixes of the network do not make the signal good). */
    fun note(context: Context, nowReal: Long = SystemClock.elapsedRealtime()): GpsNote {
        if (!hasLocationPermission(context)) return GpsNote.None
        if (estimated) return GpsNote.Estimated
        // A phone or tablet with no GPS chip has only the network: its position is approximate by nature, and "GPS off" would be a wrong thing to say.
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION_GPS)) return GpsNote.Approx
        if (nowReal - checkedAt > 2000) {
            checkedAt = nowReal
            off = runCatching { context.getSystemService(LocationManager::class.java)?.isProviderEnabled(LocationManager.GPS_PROVIDER) == false }.getOrDefault(false)
        }
        if (off) return GpsNote.Off
        if (!Gps.precise(context)) return GpsNote.Approx
        // 0 satellites with a fix arriving is no reading yet (some phones and the emulator say so): it is not counted.
        val bad = (used in 1..3) || (lastSatelliteAt != 0L && nowReal - lastSatelliteAt > 10_000)
        return if (watch.update(nowReal, bad)) GpsNote.Weak else GpsNote.None
    }
}

/**
 * Roads the user said are closed (MT72): a point each, kept 12 hours, in a file of the private folder. The servers (the public one for sure, and OSRM in general) cannot be
 * told to leave out a point, so a new route is chosen among the alternatives that do not pass near one.
 */
internal object ClosedRoads {
    const val TTL_MS = 12 * 3_600_000L
    const val NEAR_METERS = 30.0
    private const val MAX = 20

    private fun file(context: Context) = File(mapsDir(context), "closed.json")

    private fun read(context: Context, now: Long): List<Triple<Double, Double, Long>> = runCatching {
        val a = JSONArray(file(context).readText())
        (0 until a.length()).map { a.getJSONObject(it) }.map { Triple(it.getDouble("la"), it.getDouble("lo"), it.getLong("t")) }.filter { now - it.third in 0 until TTL_MS }
    }.getOrDefault(emptyList())

    fun active(context: Context, now: Long): List<Pair<Double, Double>> = read(context, now).map { it.first to it.second }

    fun add(context: Context, lat: Double, lon: Double, now: Long) {
        val all = (read(context, now) + Triple(lat, lon, now)).takeLast(MAX)
        AtomicText.write(file(context), JSONArray(all.map { JSONObject().put("la", it.first).put("lo", it.second).put("t", it.third) }).toString())
    }

    fun clear(context: Context) { file(context).delete() }

    /** True when the route passes within [NEAR_METERS] of one of the points. */
    fun touches(route: Route, closed: List<Pair<Double, Double>>): Boolean =
        closed.any { c -> NavMath.snap(route.points, c.first, c.second, 0, route.points.size)?.let { it.distance < NEAR_METERS } == true }
}
