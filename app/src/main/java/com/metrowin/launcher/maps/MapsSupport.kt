package com.metrowin.launcher.maps

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.OpenableColumns
import android.view.MotionEvent
import androidx.core.content.ContextCompat
import com.metrowin.launcher.R
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val MAX_IMPORT_BYTES = 2L * 1024 * 1024 * 1024
private const val MAX_TEXT_BYTES = 2L * 1024 * 1024

internal fun mapsDir(context: Context) = File(context.filesDir, "maps")

/** The imported maps: every .mbtiles of the folder (the one of the first version is offline.mbtiles). */
internal fun mapFiles(context: Context): List<File> = mapsDir(context).listFiles { f -> f.extension == "mbtiles" }.orEmpty().sortedBy { it.name }

internal fun hasLocationPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

internal tailrec fun Context.activity(): Activity? = when (this) { is Activity -> this; is ContextWrapper -> baseContext.activity(); else -> null }

/** A round dot: the place the preview looks at (not a marker of a place, which is a [pin]). */
internal fun dot(context: Context, color: Int, sizeDp: Int = 22): GradientDrawable {
    val px = (sizeDp * context.resources.displayMetrics.density).toInt()
    return GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke((3 * context.resources.displayMetrics.density).toInt(), Color.WHITE)
        setSize(px, px)
    }
}

/**
 * The marker of Metro: a square of the color with a white letter (or the number of a result, or the count of a group), or the sign of the kind when it
 * has one. [contrast] makes the edge black and thicker, for the high-contrast option.
 */
internal fun tile(context: Context, text: String, color: Int, kind: String? = null, contrast: Boolean = false): Drawable =
    ArtCache.get("tile|$text|$color|$kind|$contrast|${context.resources.displayMetrics.density}") { makeTile(context, text, color, kind, contrast) }

private fun makeTile(context: Context, text: String, color: Int, kind: String?, contrast: Boolean): Drawable {
    val d = context.resources.displayMetrics.density
    val px = (30 * d).toInt()
    val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val edge = if (contrast) 4 * d else 2 * d
    canvas.drawColor(if (contrast) Color.BLACK else Color.WHITE)
    canvas.drawRect(edge, edge, px - edge, px - edge, Paint().apply { this.color = if (contrast) darker(color) else color })
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = MapsStyle.ink(if (contrast) darker(color) else color); textSize = px * 0.55f; textAlign = Paint.Align.CENTER }
    if (kind != null && hasGlyph(kind)) drawGlyph(canvas, kind, px / 2f, px / 2f, px * 0.27f, paint)
    else canvas.drawText(text.take(3).uppercase(), px / 2f, px / 2f - (paint.ascent() + paint.descent()) / 2, paint)
    return BitmapDrawable(context.resources, bitmap)
}

/** The three sizes of a marker (MG2), by the zoom: small when the whole city is in view, large when a street is. */
internal enum class PinSize(val dp: Int) {
    Small(22), Medium(30), Large(40);

    companion object { fun of(zoom: Double) = if (zoom < 13) Small else if (zoom < 16) Medium else Large }
}

/**
 * The marker of Metro (MG1): a square of the color with the number (or the sign of the kind when [text] is empty) and a point under it that sits on the place; the anchor is the tip.
 * The letters take black or white by the color (MG96). With [contrast] the edge is black and thick.
 */
internal fun pin(context: Context, text: String, color: Int, kind: String? = null, contrast: Boolean = false, size: PinSize = PinSize.Medium): MarkerArt =
    ArtCache.get("pin|$text|$color|$kind|$contrast|${size.dp}|${context.resources.displayMetrics.density}") { makePin(context, text, color, kind, contrast, size) }

private fun makePin(context: Context, text: String, color: Int, kind: String?, contrast: Boolean, size: PinSize): MarkerArt {
    val d = context.resources.displayMetrics.density
    val side = (size.dp * d).toInt()
    val tip = (size.dp * 0.3f * d).toInt()
    val bitmap = Bitmap.createBitmap(side, side + tip, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val edge = if (contrast) 3 * d else 1.5f * d
    val rim = if (contrast) Color.BLACK else Color.WHITE
    val fill = if (contrast) darker(color) else color
    val half = side / 2f
    val reach = tip * 0.9f
    val point = Path().apply { moveTo(half - reach, side - 1f); lineTo(half + reach, side - 1f); lineTo(half, side + tip.toFloat()); close() }
    canvas.drawPath(point, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = rim })
    canvas.drawRect(0f, 0f, side.toFloat(), side.toFloat(), Paint().apply { this.color = rim })
    val inner = Path().apply { moveTo(half - reach + edge, side - 1f); lineTo(half + reach - edge, side - 1f); lineTo(half, side + tip - edge * 1.6f); close() }
    canvas.drawPath(inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = fill })
    canvas.drawRect(edge, edge, side - edge, side - edge, Paint().apply { this.color = fill })
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = MapsStyle.ink(fill); textAlign = Paint.Align.CENTER; textSize = side * if (text.length > 2) 0.4f else 0.55f }
    if (text.isEmpty() && kind != null && hasGlyph(kind)) drawGlyph(canvas, kind, half, half, side * 0.28f, ink)
    else canvas.drawText(text.take(3).uppercase(), half, half - (ink.ascent() + ink.descent()) / 2, ink)
    return MarkerArt(BitmapDrawable(context.resources, bitmap), 0.5f, 1f)
}

/** Black or white, whichever reads on [accent]. */
internal fun onAccentInt(accent: Int): Int = MapsStyle.ink(accent)

/** A color 35% darker: white letters keep their contrast on it. */
internal fun darker(color: Int): Int = Color.rgb((Color.red(color) * 0.65f).toInt(), (Color.green(color) * 0.65f).toInt(), (Color.blue(color) * 0.65f).toInt())

/** What the touch on the map tells us beyond what osmdroid does: two fingers that tap together zoom out; a finger that drags ends the follow mode; a turn that ends near north snaps to it. */
internal class Gestures(private val onTwoTap: () -> Unit, private val onDrag: () -> Unit, private val snap: () -> Boolean = { false }) : Overlay() {
    private var downAt = 0L
    private var two = false
    /** Two fingers are on the map (MG10: the number of the zoom shows while they are). */
    var pinching = false
        private set
    private var moved = false
    private var x = 0f
    private var y = 0f

    // The slop of the phone (in dp), not a number of pixels: 24 px is a finger of 8 dp on a dense screen and a whole 24 dp on a thin one.
    private fun slop(map: MapView) = android.view.ViewConfiguration.get(map.context).scaledTouchSlop

    override fun onTouchEvent(e: MotionEvent, map: MapView): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { two = false; moved = false; x = e.x; y = e.y }
            MotionEvent.ACTION_POINTER_DOWN -> if (e.pointerCount == 2) { two = true; pinching = true; downAt = e.eventTime; moved = false }
            MotionEvent.ACTION_MOVE -> if (abs(e.x - x) > slop(map) || abs(e.y - y) > slop(map)) { moved = true; if (e.pointerCount == 1) onDrag() }
            MotionEvent.ACTION_POINTER_UP -> { if (two && !moved && e.eventTime - downAt < 250) onTwoTap(); two = false }
            // A turn that ends within a few degrees of north goes to north (not while the map turns with the drive).
            MotionEvent.ACTION_UP -> { pinching = false; if (snap()) map.mapOrientation = snapNorth(map.mapOrientation) }
            MotionEvent.ACTION_CANCEL -> pinching = false
        }
        return false
    }
}

/** Whether the window of the map is hidden from screenshots and the list of recent apps now (MT82): with the option, during a drive, on Saved and while Home or Work is shown. */
internal fun secureNeeded(option: Boolean, driving: Boolean, saved: Boolean, shown: Place?, home: Place?, work: Place?): Boolean =
    option && (driving || saved || (shown != null && (home?.same(shown) == true || work?.same(shown) == true)))

/** The place a link or a shared text points to, or the words to search when it is only text; null when the intent has nothing for the map. */
internal fun placeOf(intent: Intent?): Pair<Place?, String?>? {
    intent ?: return null
    val text = when (intent.action) {
        // A file another app opens (content:) is for the importers, not words to search.
        Intent.ACTION_VIEW -> intent.dataString?.takeIf { intent.data?.scheme != "content" }
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
        else -> null
    }?.trim()?.takeIf { it.isNotEmpty() && it.length <= Geo.MAX_LINK * 2 } ?: return null
    // geo:0,0?q=45.1,9.2(Label) and geo:45.1,9.2?q=Words
    val q = Regex("""[?&]q=([^&]+)""").find(text)?.groupValues?.get(1)?.let { Uri.decode(it) }
    val label = q?.let { Regex("""\((.+)\)""").find(it)?.groupValues?.get(1) }?.let { Names.clean(it, 80) }?.ifEmpty { null }
    // geo:0,0 is "no place": the words after q= are what to search.
    val whole = listOf(text, text.lineSequence().first()).filter { !it.startsWith("geo:0,0") }
    val point = (q?.substringBefore('(')?.let { Geo.parse(it) }) ?: whole.firstNotNullOfOrNull { Geo.parse(it) }
        ?: Regex("""https?://\S+""").findAll(text).firstNotNullOfOrNull { Geo.parse(it.value) }
    if (point != null) return Place(label ?: Geo.decimal(point.first, point.second), point.first, point.second) to null
    // The words of a Google link with no point in it; else the first line of the text, without a link in it (a share of Maps is "Name, address, link").
    val words = Geo.linkWords(text) ?: Names.clean((q ?: text).substringBefore('(').lineSequence().first().replace(Regex("""https?://\S+"""), " "), 100)
    return if (words.length >= 2) null to words else null
}

internal fun durationText(context: Context, seconds: Double): String {
    val minutes = Math.round(seconds / 60.0).toInt()
    return if (minutes < 60) context.getString(R.string.mp_minutes, minutes) else context.getString(R.string.mp_hours_minutes, minutes / 60, minutes % 60)
}

internal fun openInOtherApp(context: Context, place: Place, round: Boolean = false) {
    val at = String.format(Locale.ROOT, "%.6f,%.6f", Geo.rounded(place.lat, round), Geo.rounded(place.lon, round))
    val uri = Uri.parse("geo:$at?q=$at(${Uri.encode(place.name)})")
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Blocking. The text of a small file, or null when it is longer than [MAX_TEXT_BYTES]. */
internal fun readText(context: Context, uri: Uri): String? = context.contentResolver.openInputStream(uri)?.use { input ->
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        out.write(buffer, 0, n)
        if (out.size() > MAX_TEXT_BYTES) return null
    }
    out.toString(Charsets.UTF_8.name())
}

/** Blocking. The result of [block] (the reading of a GPX the user brings), or null when the file is over the limits ([GpxTooBig]). */
internal inline fun <T : Any> gpxOrNull(block: () -> T): T? = try { block() } catch (e: GpxTooBig) { null }

/** A name for a map that comes in: the name of the file as it was offered, made safe, never over one that is there. */
internal fun newMapFile(context: Context, uri: Uri): File {
    val shown = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()
    val base = (shown ?: "map").substringBeforeLast('.').replace(Regex("[^\\p{L}\\p{N} ._-]"), "_").take(60).ifBlank { "map" }
    val dir = mapsDir(context)
    var file = File(dir, "$base.mbtiles")
    var n = 2
    while (file.exists()) file = File(dir, "$base-${n++}.mbtiles")
    return file
}

/** Blocking. Copies what [uri] holds to [target] (made whole or not at all), at most [MAX_IMPORT_BYTES]. */
internal fun copyBounded(context: Context, uri: Uri, target: File): Boolean {
    target.parentFile?.mkdirs()
    val temporary = File(target.parentFile, target.name + ".part")
    var total = 0L
    // A copy that breaks half way (the file goes away, the disk is full) leaves nothing behind (MT48).
    val copied = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            temporary.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_IMPORT_BYTES) { temporary.delete(); return false }
                    out.write(buffer, 0, n)
                }
            }
        } != null
    }.getOrDefault(false)
    if (!copied) { temporary.delete(); return false }
    // An MBTiles file is a SQLite file: anything else is not kept.
    val ok = total > 16 && temporary.inputStream().use { s -> ByteArray(15).also { s.read(it) }.decodeToString() == "SQLite format 3" }
    if (!ok || !temporary.renameTo(target)) { temporary.delete(); return false }
    return true
}

/** A map turned to within [within] degrees of north is put to north: 0 for 359 and for 4. */
internal fun snapNorth(orientation: Float, within: Float = 6f): Float {
    val o = ((orientation % 360f) + 360f) % 360f
    return if (o <= within || o >= 360f - within) 0f else orientation
}

/** The north and south edges of a box moved out so that, with [top] and [bottom] (fractions of the screen) covered by the search box and by a sheet, the whole box stays in view between them. */
internal fun padded(north: Double, south: Double, top: Double, bottom: Double): Pair<Double, Double> {
    val t = top.coerceAtLeast(0.0)
    val b = bottom.coerceIn(0.0, 0.8 - t)
    val whole = (north - south) / (1 - t - b)
    return (north + whole * t) to (south - whole * b)
}

internal fun Drawable.bitmap(): Bitmap = (this as? BitmapDrawable)?.bitmap ?: Bitmap.createBitmap(intrinsicWidth.coerceAtLeast(1), intrinsicHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
    val c = Canvas(it); setBounds(0, 0, c.width, c.height); draw(c)
}

/**
 * The pictures of the markers, kept by what makes them (kind, text, color, density): a redraw of the overlays asks for the same few pictures again and again, and
 * drawing a bitmap each time costs time and memory. At most [MAX] are kept, the least used go first; [clear] empties it when the system is short of memory.
 */
internal object ArtCache {
    const val MAX = 96
    private val kept = object : LinkedHashMap<String, Any>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any>?) = size > MAX
    }
    /** How many pictures were made (not found) since the start: the test counts them. */
    @Volatile var made = 0
        private set

    @Suppress("UNCHECKED_CAST")
    @Synchronized fun <T : Any> get(key: String, make: () -> T): T = (kept[key] as T?) ?: make().also { kept[key] = it; made++ }

    @Synchronized fun clear() = kept.clear()

    @get:Synchronized val size get() = kept.size
}

/** A marker picture and the point of it that sits on the place (as fractions of the picture). */
internal class MarkerArt(val drawable: Drawable, val anchorX: Float = 0.5f, val anchorY: Float = 0.5f)

/** The icon with the name under it, in dark letters with a light halo (readable on every style); the anchor stays on the middle of the icon. */
internal fun labelled(context: Context, icon: Drawable, text: String, key: String? = null, anchorY: Float = 0.5f, dark: Boolean = false): MarkerArt =
    if (key == null) makeLabelled(context, icon, text, anchorY, dark) else ArtCache.get("label|$key|$text|$anchorY|$dark|${context.resources.displayMetrics.density}") { makeLabelled(context, icon, text, anchorY, dark) }

/** The halo of a name on the map (MG3): thin and of the opposite tone, so that the name reads on every style, on the dark map too. */
private fun makeLabelled(context: Context, icon: Drawable, text: String, anchorY: Float, dark: Boolean): MarkerArt {
    val d = context.resources.displayMetrics.density
    val base = icon.bitmap()
    val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) Color.BLACK else Color.WHITE; textSize = 12 * d; style = Paint.Style.STROKE; strokeWidth = 2.5f * d; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (dark) Color.WHITE else Color.BLACK; textSize = 12 * d; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    val label = if (text.length > 22) text.take(21) + "…" else text
    val w = maxOf(base.width.toFloat(), ink.measureText(label) + 6 * d).toInt()
    val labelH = (16 * d).toInt()
    val out = Bitmap.createBitmap(w, base.height + labelH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawBitmap(base, (w - base.width) / 2f, 0f, null)
    val y = base.height + 12 * d
    canvas.drawText(label, w / 2f, y, halo)
    canvas.drawText(label, w / 2f, y, ink)
    return MarkerArt(BitmapDrawable(context.resources, out), 0.5f, base.height * anchorY / out.height)
}

/** The time of a route on the line: a flat box of [color] with white letters. */
internal fun bubble(context: Context, text: String, color: Int): Drawable =
    ArtCache.get("bubble|$text|$color|${context.resources.displayMetrics.density}") { makeBubble(context, text, color) }

private fun makeBubble(context: Context, text: String, color: Int): Drawable {
    val d = context.resources.displayMetrics.density
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE; textSize = 13 * d; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    val w = (paint.measureText(text) + 14 * d).toInt()
    val h = (24 * d).toInt()
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(Color.WHITE)
    canvas.drawRect(1.5f * d, 1.5f * d, w - 1.5f * d, h - 1.5f * d, Paint().apply { this.color = color })
    canvas.drawText(text, w / 2f, h / 2f - (paint.ascent() + paint.descent()) / 2, paint)
    return BitmapDrawable(context.resources, out)
}

/** The start of a route (MG58): a full square of [color] with a white edge. */
internal fun startRing(context: Context, color: Int): Drawable =
    ArtCache.get("ring|$color|${context.resources.displayMetrics.density}") { makeRing(context, color) }

private fun makeRing(context: Context, color: Int): Drawable {
    val d = context.resources.displayMetrics.density
    val px = (22 * d).toInt()
    val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(Color.WHITE)
    canvas.drawRect(3 * d, 3 * d, px - 3 * d, px - 3 * d, Paint().apply { this.color = color })
    return BitmapDrawable(context.resources, out)
}

/** The arrival of a route (MG58): a square of black and white checks inside a edge of [color]; the anchor is its middle. */
internal fun finishFlag(context: Context, color: Int): MarkerArt =
    ArtCache.get("flag|$color|${context.resources.displayMetrics.density}") { makeFlag(context, color) }

private fun makeFlag(context: Context, color: Int): MarkerArt {
    val d = context.resources.displayMetrics.density
    val px = (28 * d).toInt()
    val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(color)
    val edge = 3 * d
    val cell = (px - 2 * edge) / 4
    for (r in 0 until 4) for (c in 0 until 4) canvas.drawRect(edge + c * cell, edge + r * cell, edge + (c + 1) * cell, edge + (r + 1) * cell, Paint().apply { this.color = if ((r + c) % 2 == 0) Color.WHITE else Color.BLACK })
    return MarkerArt(BitmapDrawable(context.resources, out), 0.5f, 0.5f)
}

/**
 * The position in the look of Windows Phone: a disc of the accent with a white edge, a ring of the accent, and a cone where the phone points.
 * The map is drawn again only when something shows: the spot moved by more than [MOVE_METERS], the phone turned by more than [TURN_DEGREES], or the
 * ring swells (once for [PULSE_MS] after a move, then not again for [PULSE_REST_MS]); a still phone costs nothing.
 */
internal class LocationDot(private val accent: Int, private val density: Float, private val animate: Boolean = true) : Overlay() {
    /** The last position the phone gave (the place the dot is going to). */
    var at: GeoPoint? = null
        private set
    /** Where the dot is drawn now: it glides towards [at], pushed a little ahead by the speed and the heading, so it moves between two fixes instead of jumping. */
    var shown: GeoPoint? = null
        private set
    private var speed = 0f
    private var bearing = 0f
    /** The phone has not moved for 20 s (MT52): the glide stops (and the loop that drives it waits longer). */
    var resting = false
    private var fixAt = 0L
    private var stepAt = 0L
    /** Degrees clockwise from true north where the phone points, or null when the compass does not answer. */
    private var filtered: Float? = null
    var heading: Float? = null
        private set
    /** The difference between magnetic and true north here, degrees east (set from the fix; the compass of the phone answers in magnetic). */
    var declination = 0f
    private var pulseStart = 0L
    private var pulseUntil = 0L
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cone = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; alpha = 90 }
    private val point = android.graphics.Point()
    private val arrow = Path()

    /** A new place (with the speed in m/s and the heading when the GPS knows them): true when it is far enough from the drawn one to show as a move. */
    fun moveTo(here: GeoPoint, now: Long = System.currentTimeMillis(), speed: Float = 0f, bearing: Float = 0f): Boolean {
        val old = shown
        at = here; fixAt = now; this.speed = speed; this.bearing = bearing
        if (old == null) { shown = here; stepAt = now; return true }
        val far = Geo.distance(old.latitude, old.longitude, here.latitude, here.longitude)
        // A jump (the first fix after a pause) is not crossed on the screen.
        if (far > SNAP_METERS) shown = here
        if (far < MOVE_METERS) return false
        if (animate && now >= pulseUntil + PULSE_REST_MS) { pulseStart = now; pulseUntil = now + PULSE_MS }
        return true
    }

    /** One step of the glide: true when the drawn dot moved enough to draw it again. */
    fun glide(now: Long = System.currentTimeMillis()): Boolean {
        val goal = at ?: return false
        val from = shown ?: return false
        if (resting) return false
        val ahead = if (speed > MIN_SPEED) minOf(now - fixAt, AHEAD_MS) / 1000.0 * speed else 0.0
        val rad = Math.toRadians(bearing.toDouble())
        val lat = goal.latitude + ahead * Math.cos(rad) / METERS_PER_DEGREE
        val lon = goal.longitude + ahead * Math.sin(rad) / (METERS_PER_DEGREE * Math.cos(Math.toRadians(goal.latitude)).coerceAtLeast(0.01))
        val k = ((now - stepAt) / CHASE_MS.toDouble()).coerceIn(0.0, 1.0)
        stepAt = now
        val next = GeoPoint(from.latitude + (lat - from.latitude) * k, Geo.wrapLon(from.longitude + Geo.lonDelta(from.longitude, lon) * k))
        if (Geo.distance(from.latitude, from.longitude, next.latitude, next.longitude) < 0.05) return false
        shown = next
        return true
    }

    /** The compass says [magnetic] degrees: true when it differs enough from the drawn one to show. */
    fun turnTo(magnetic: Float): Boolean {
        val raw = ((magnetic + declination) % 360f + 360f) % 360f
        // A low-pass filter: each reading moves the estimate a part of the way (the compass trembles by some degrees, and the dot would tremble with it).
        val before = filtered
        var d = if (before == null) 0f else raw - before
        if (d > 180f) d -= 360f else if (d < -180f) d += 360f
        val next = if (before == null) raw else ((before + d * 0.4f) % 360f + 360f) % 360f
        filtered = next
        val old = heading
        if (old != null && angleBetween(old, next) < TURN_DEGREES) return false
        heading = next
        return true
    }

    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val here = shown ?: return
        map.projection.toPixels(here, point)
        val x = point.x.toFloat()
        val y = point.y.toFloat()
        val now = System.currentTimeMillis()
        val pulsing = now < pulseUntil
        val phase = if (pulsing) (now - pulseStart).toFloat() / PULSE_MS else 0f
        ring.color = accent
        ring.alpha = if (pulsing) (110 * (1 - phase)).toInt() else 40
        canvas.drawCircle(x, y, density * (if (pulsing) 9 + 20 * phase else 13f), ring)
        if (moving(speed, resting)) {
            // On the move (MG5): the point of an arrow in the way it goes, with a white edge and square corners.
            canvas.save()
            canvas.rotate(bearing, x, y)
            arrow.reset()
            arrow.moveTo(x, y - 13 * density); arrow.lineTo(x + 9 * density, y + 9 * density); arrow.lineTo(x, y + 4 * density); arrow.lineTo(x - 9 * density, y + 9 * density); arrow.close()
            disc.style = Paint.Style.STROKE; disc.strokeWidth = 4 * density; disc.strokeJoin = Paint.Join.MITER; disc.color = Color.WHITE
            canvas.drawPath(arrow, disc)
            disc.style = Paint.Style.FILL; disc.color = accent
            canvas.drawPath(arrow, disc)
            canvas.restore()
        } else {
            // Still: the cone where the phone points, and the disc with its ring.
            heading?.let { canvas.drawArc(RectF(x - 38 * density, y - 38 * density, x + 38 * density, y + 38 * density), it - 90f - 28f, 56f, true, cone) }
            disc.color = Color.WHITE
            canvas.drawCircle(x, y, 9 * density, disc)
            disc.color = accent
            canvas.drawCircle(x, y, 6.5f * density, disc)
        }
        if (pulsing) map.postInvalidateDelayed(90)
    }

    companion object {
        const val MOVE_METERS = 3.0
        const val SNAP_METERS = 40.0
        const val MIN_SPEED = 0.5f
        const val AHEAD_MS = 1500L
        const val CHASE_MS = 250L
        const val METERS_PER_DEGREE = 111_320.0
        const val TURN_DEGREES = 5f
        const val PULSE_MS = 2400L
        const val PULSE_REST_MS = 6000L

        /** The arrow (instead of the disc and the cone) shows while the phone moves and has not been still for 20 s. */
        fun moving(speed: Float, resting: Boolean) = !resting && speed > MIN_SPEED

        /** The smaller angle between two bearings, 0 to 180. */
        fun angleBetween(a: Float, b: Float): Float {
            val d = abs(a - b) % 360f
            return if (d > 180f) 360f - d else d
        }
    }
}

/** The picture of a selected marker with a small bounce when it lands: it swells past its size and settles in [BOUNCE_MS], drawn again only while that lasts. */
internal class BounceDrawable(private val map: MapView, private val base: Drawable, private val animate: Boolean = true) : Drawable() {
    private val start = System.currentTimeMillis()

    override fun draw(canvas: Canvas) {
        val t = if (animate) ((System.currentTimeMillis() - start).toFloat() / BOUNCE_MS).coerceIn(0f, 1f) else 1f
        val scale = bounceScale(t)
        base.bounds = bounds
        canvas.save()
        canvas.scale(scale, scale, bounds.exactCenterX(), bounds.exactCenterY())
        base.draw(canvas)
        canvas.restore()
        if (t < 1f) map.postInvalidateDelayed(32)
    }

    override fun getIntrinsicWidth() = base.intrinsicWidth

    override fun getIntrinsicHeight() = base.intrinsicHeight

    override fun setAlpha(alpha: Int) { base.alpha = alpha }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { base.colorFilter = colorFilter }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT

    companion object {
        const val BOUNCE_MS = 420L

        /** 1 at the start and the end, swelling by a quarter and dipping a little in between: a damped swing. [t] is 0 to 1. */
        fun bounceScale(t: Float): Float = 1f + 0.3f * (1 - t) * sin(2.5f * Math.PI.toFloat() * t)
    }
}

/**
 * The chosen place pulses as a square, not a circle (MG4): a square outline swells from the place and fades, [REPEATS] times, then nothing is drawn and nothing is asked for.
 * With reduced motion it is one still square.
 */
internal class SquarePulse(private val at: GeoPoint, private val color: Int, private val density: Float, private val animate: Boolean = true) : Overlay() {
    private val start = android.os.SystemClock.uptimeMillis()
    private val paint = Paint().apply { style = Paint.Style.STROKE }
    private val point = android.graphics.Point()

    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val phase = phase(android.os.SystemClock.uptimeMillis() - start, animate) ?: return
        map.projection.toPixels(at, point)
        val half = density * (14 + 34 * phase)
        paint.color = color
        paint.alpha = ((1 - phase) * 200).toInt()
        paint.strokeWidth = 2.5f * density
        canvas.drawRect(point.x - half, point.y - half, point.x + half, point.y + half, paint)
        if (animate) map.postInvalidateDelayed(32)
    }

    companion object {
        const val PERIOD_MS = 1100L
        const val REPEATS = 3

        /** How far the square has swollen, 0 to 1, [elapsed] ms after it began; null when it has rested. A still square is at 0.4. */
        fun phase(elapsed: Long, animate: Boolean): Float? = when {
            !animate -> 0.4f
            elapsed >= PERIOD_MS * REPEATS -> null
            else -> (elapsed % PERIOD_MS) / PERIOD_MS.toFloat()
        }
    }
}

/** Small arrowheads along a line, in the way it goes, about every 110 dp. */
internal class RouteArrows(points: List<Pair<Double, Double>>, private val density: Float) : Overlay() {
    private val line = Geo.resample(points, 400).map { GeoPoint(it.first, it.second) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val point = android.graphics.Point()
    private val arrow = Path()

    override fun draw(canvas: Canvas, map: MapView, shadow: Boolean) {
        if (shadow || line.size < 2) return
        val pj = map.projection
        var carried = 0f
        var px = 0f
        var py = 0f
        val gap = 110 * density
        line.forEachIndexed { i, g ->
            pj.toPixels(g, point)
            val x = point.x.toFloat()
            val y = point.y.toFloat()
            if (i > 0) {
                val dx = x - px
                val dy = y - py
                val len = kotlin.math.hypot(dx, dy)
                carried += len
                if (carried >= gap && len > 0f) {
                    carried = 0f
                    val a = kotlin.math.atan2(dy, dx)
                    val s = 5 * density
                    arrow.reset()
                    arrow.moveTo(x + cos(a) * s, y + sin(a) * s)
                    arrow.lineTo(x + cos(a + 2.5f) * s, y + sin(a + 2.5f) * s)
                    arrow.lineTo(x + cos(a - 2.5f) * s, y + sin(a - 2.5f) * s)
                    arrow.close()
                    paint.color = Color.WHITE
                    canvas.drawPath(arrow, paint)
                }
            }
            px = x; py = y
        }
    }
}

/** The scale of the map (MG7): a thick bar with large text in the tone of the map (light on the dark one); a touch on it changes the unit, miles or kilometers. It rises with the sheet. */
internal class MetroScale(map: MapView, private val density: Float, private val onTap: () -> Unit) : org.osmdroid.views.overlay.ScaleBarOverlay(map) {
    private var lift = 0

    init {
        setAlignBottom(true)
        setLineWidth(4 * density)
        setTextSize(14 * density)
        setScaleBarOffset((14 * density).toInt(), (34 * density).toInt())
        look(false)
    }

    /** The bar and the letters in the tone that reads on the tiles, with a thin halo of the opposite one. */
    fun look(dark: Boolean) {
        val ink = if (dark) Color.WHITE else Color.BLACK
        setBarPaint(Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; style = Paint.Style.STROKE; strokeWidth = 4 * density; strokeCap = Paint.Cap.SQUARE })
        setTextPaint(Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 14 * density; isFakeBoldText = true; setShadowLayer(3 * density, 0f, 0f, if (dark) Color.BLACK else Color.WHITE) })
    }

    /** The pixels of the bottom of the map under a sheet: the bar stays above them. */
    fun lift(px: Int) {
        if (px == lift) return
        lift = px
        setScaleBarOffset((14 * density).toInt(), px + (34 * density).toInt())
    }

    override fun onSingleTapConfirmed(e: MotionEvent, map: MapView): Boolean {
        val hit = e.x < 190 * density && e.y < map.height - lift && e.y > map.height - lift - 84 * density
        if (hit) onTap()
        return hit
    }
}

/** The map blurs for a moment when a button zooms it, as the zoom of Windows Phone does (MG11, the simple version: Android 12 and later, not with reduced motion, not for a pinch). */
internal fun zoomBlur(map: MapView, reduced: Boolean) {
    if (reduced || android.os.Build.VERSION.SDK_INT < 31) return
    map.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(5f, 5f, android.graphics.Shader.TileMode.CLAMP))
    map.postDelayed({ map.setRenderEffect(null) }, 220)
}

/** The dashes of a route on foot. */
internal fun dashed(density: Float) = DashPathEffect(floatArrayOf(10 * density, 7 * density), 0f)

/** The middle of the map as a small picture for the tile of Start (MG99): drawn now, cut to a square and saved off the main thread; nothing is made when the map has no size yet. */
internal fun saveStartCrop(context: Context, map: MapView) {
    if (map.width < 2 || map.height < 2) return
    val whole = Bitmap.createBitmap(map.width, map.height, Bitmap.Config.RGB_565)
    map.draw(Canvas(whole))
    val file = com.metrowin.launcher.data.MiniTiles.cropFile(context)
    Thread {
        runCatching {
            val side = (minOf(whole.width, whole.height) * 0.8f).toInt()
            val piece = Bitmap.createBitmap(whole, (whole.width - side) / 2, (whole.height - side) / 2, side, side)
            file.outputStream().use { Bitmap.createScaledBitmap(piece, 360, 360, true).compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }.start()
}

/** Dots: a point as long as the line is wide, then a gap (with a round cap): the stretches on foot (MG60). */
internal fun dotPath(density: Float, width: Float) = DashPathEffect(floatArrayOf(0.1f, width * 1.8f + 2 * density), 0f)

/** Whether the phone has a network that reaches the internet (not a promise that it works). */
internal fun hasNetwork(context: Context): Boolean {
    val manager = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return true
    return manager.getNetworkCapabilities(manager.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

/**
 * The position of the phone, GPS first: a position of the network (cell, wifi) counts only until the GPS has spoken and not for 15 s after, so the dot does not jump to a place a hundred
 * meters off. Every GPS fix goes through [FixFilter] (poor accuracy and impossible jumps thrown away, a Kalman smoothing at a walking pace, MT49 and MT50). A stop of 20 s (MT52) is
 * known as [resting] and the GPS is asked every 5 s instead of every second until the phone moves again (MT53). A provider that is switched on again during the use is asked again
 * (MT54); the last position stays meanwhile.
 */
internal class GpsFirstProvider(
    private val context: android.content.Context,
    /** A monotonic clock in milliseconds: the one of the phone, or one a test moves. */
    private val clock: () -> Long = android.os.SystemClock::elapsedRealtime,
) : org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider(context) {
    private val arbiter = FixArbiter()
    private val filter = FixFilter()
    private val rest = RestWatch()
    private var consumer: org.osmdroid.views.overlay.mylocation.IMyLocationConsumer? = null
    private val manager = context.getSystemService(android.location.LocationManager::class.java)

    @Volatile var resting = false
        private set

    init {
        // Every source the phone has: osmdroid knows the satellites ("gps") and the network; the fused provider of Android 12 and later (satellites, Wi-Fi, cell and sensors in one) is added.
        if (android.os.Build.VERSION.SDK_INT >= 31) addLocationSource(android.location.LocationManager.FUSED_PROVIDER)
    }

    override fun startLocationProvider(myLocationConsumer: org.osmdroid.views.overlay.mylocation.IMyLocationConsumer?): Boolean {
        consumer = myLocationConsumer
        filter.reset(); arbiter.reset(); rest.reset(); resting = false
        return super.startLocationProvider(myLocationConsumer)
    }

    override fun stopLocationProvider() {
        consumer = null
        super.stopLocationProvider()
    }

    override fun onLocationChanged(location: android.location.Location) {
        // The satellites' fix goes through the filter first; only a fix that passed counts as "the satellites spoke" (a fix thrown away used to silence the network too, and the dot froze
        // with fixes still arriving). Then the arbiter: the network is heard when the satellites are silent, or when it is much better.
        val good = (if (location.provider == android.location.LocationManager.GPS_PROVIDER) filter.accept(location) else location) ?: return
        if (!arbiter.allow(good, clock())) return
        GpsHealth.fix(FixArbiter.isSatellite(good.provider))
        lastFixMs = clock()
        if (rest.update(good)) { resting = rest.resting; request(true) }
        // Not through the parent: it has a rule of its own (a fix that is not "gps" is ignored for 15 s after a satellite fix, by the wall clock), which also silenced the fused provider
        // and overruled the arbiter above. The consumer is told here.
        consumer?.onLocationChanged(good, this)
    }

    override fun onProviderEnabled(provider: String) {
        GpsHealth.providerChanged()
        super.onProviderEnabled(provider)
        if (provider in locationSources) request(false, provider)
    }

    override fun onProviderDisabled(provider: String) {
        GpsHealth.providerChanged()
        super.onProviderDisabled(provider)
    }

    /** Asks the providers again with the pace of now (every [REST_MS] at rest), all of them or just [only]; [renew] first lets go of the old request. */
    @android.annotation.SuppressLint("MissingPermission")
    private fun request(renew: Boolean, only: String? = null) {
        if (consumer == null) return
        val time = if (resting) REST_MS else locationUpdateMinTime
        runCatching {
            if (renew) manager.removeUpdates(this)
            for (p in manager.getProviders(true)) if (p in locationSources && (only == null || p == only)) manager.requestLocationUpdates(p, time, locationUpdateMinDistance, this)
        }
    }

    private var lastFixMs = 0L
    private var lastNudgeMs = 0L

    /** Called now and then by the screen: with no fix for 20 s the providers are asked again (some phones let one sleep after a long gap), at most once in 20 s. */
    fun nudge() {
        val now = clock()
        if (consumer == null || lastFixMs == 0L || now - lastFixMs < 20_000L || now - lastNudgeMs < 20_000L) return
        lastNudgeMs = now
        request(true)
    }

    private companion object { const val REST_MS = 5_000L }
}

/** The messages of the map in turn (MG44): a message waits for the one before it; the same twice in a row is one, and when more than [max] wait the oldest go. */
internal class ToastQueue(private val max: Int = 4) {
    private val waiting = ArrayDeque<String>()

    @Synchronized
    fun add(text: String) {
        if (waiting.lastOrNull() == text) return
        waiting.addLast(text)
        while (waiting.size > max) waiting.removeFirst()
    }

    @Synchronized
    fun next(): String? = waiting.removeFirstOrNull()

    companion object { const val GAP_MS = 2_500L }
}
