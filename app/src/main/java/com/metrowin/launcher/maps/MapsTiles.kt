package com.metrowin.launcher.maps

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import org.osmdroid.tileprovider.MapTileProviderBase
import org.osmdroid.views.MapView
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.StringRes
import com.metrowin.launcher.R
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.MapTileProviderArray
import org.osmdroid.tileprovider.modules.ArchiveFileFactory
import org.osmdroid.tileprovider.modules.IFilesystemCache
import org.osmdroid.tileprovider.modules.INetworkAvailablityCheck
import org.osmdroid.tileprovider.modules.MapTileDownloader
import org.osmdroid.tileprovider.modules.MapTileFileArchiveProvider
import org.osmdroid.tileprovider.modules.MapTileModuleProviderBase
import org.osmdroid.tileprovider.modules.MapTileSqlCacheProvider
import org.osmdroid.tileprovider.modules.SqlTileWriter
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.tileprovider.util.SimpleRegisterReceiver
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File

/** The looks of the map: each style has its tiles and the credit its servers ask for. The default is the standard map of OpenStreetMap. */
enum class MapStyle(val id: String, @param:StringRes val label: Int, val credit: String) {
    Standard("standard", R.string.mp_style_standard, "© OpenStreetMap"),
    Cycle("cycle", R.string.mp_style_cycle, "© OpenStreetMap, CyclOSM"),
    Transport("transport", R.string.mp_style_transport, "© OpenStreetMap, ÖPNVKarte"),
    Topo("topo", R.string.mp_style_topo, "© OpenStreetMap, SRTM, OpenTopoMap (CC-BY-SA)"),
    /** The map of Metro (MG14): the standard tiles, flat and drawn toward the accent by [MapFilters]; no tiles of its own. */
    Metro("metro", R.string.mg_style_metro, "© OpenStreetMap"),
    /** The dark map (MG15): the standard tiles with the colors turned by [MapFilters.dark]; the dark tiles of CARTO now ask for a key, so no request goes anywhere else. */
    Dark("dark", R.string.mp_style_dark, "© OpenStreetMap");

    val source: OnlineTileSourceBase
        get() = when (this) {
            Standard, Metro, Dark -> TileSourceFactory.MAPNIK
            Cycle -> XYTileSource("CyclOSM", 0, 20, 256, ".png", arrayOf("https://a.tile-cyclosm.openstreetmap.fr/cyclosm/", "https://b.tile-cyclosm.openstreetmap.fr/cyclosm/", "https://c.tile-cyclosm.openstreetmap.fr/cyclosm/"))
            Transport -> TRANSPORT
            Topo -> TileSourceFactory.OpenTopo
        }

    companion object {
        /** The ÖPNVKarte of MeMoMaps: the address osmdroid ships (openptmap.org) no longer answers. */
        private val TRANSPORT = XYTileSource("OePNVKarte", 0, 18, 256, ".png", arrayOf("https://tileserver.memomaps.de/tilegen/"))

        fun of(id: String) = entries.firstOrNull { it.id == id } ?: Standard
    }
}

/** What the tiles of the map are made of this time: the style (or the server of your own), the imported file if one is in use, and the network rules. */
class TileChoice(val style: MapStyle, val custom: String, val file: File?, val fallback: Boolean, val net: Boolean, val wifiOnly: Boolean)

/** What an imported file of tiles says about itself (the `metadata` table of MBTiles). */
class MbInfo(val name: String, val format: String, val minZoom: Int, val maxZoom: Int)

/** A look into an imported MBTiles before it is used: is it one, and are its tiles pictures this map can show. */
object MbTiles {
    /** Blocking. The facts of the file, or null when it is not an MBTiles with picture tiles (a file of vector tiles ("pbf") cannot be drawn by this map). */
    fun inspect(file: File): MbInfo? = runCatching {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type IN ('table','view')", null).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
            if ("tiles" !in tables) return null
            val meta = HashMap<String, String>()
            if ("metadata" in tables) db.rawQuery("SELECT name, value FROM metadata", null).use { c -> while (c.moveToNext()) meta[c.getString(0)] = c.getString(1) ?: "" }
            val zooms = db.rawQuery("SELECT MIN(zoom_level), MAX(zoom_level) FROM tiles", null).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getInt(0) to c.getInt(1) else return null }
            val format = meta["format"]?.lowercase().orEmpty().ifEmpty { "png" }
            if (format == "pbf" || format == "mvt") return null
            MbInfo(meta["name"].orEmpty(), format, meta["minzoom"]?.toIntOrNull() ?: zooms.first, meta["maxzoom"]?.toIntOrNull() ?: zooms.second)
        }
    }.getOrNull()
}

object MapsTiles {
    const val CREDIT_PAGE = "https://www.openstreetmap.org/copyright"
    val hikingSource = XYTileSource("WaymarkedHiking", 0, 18, 256, ".png", arrayOf("https://tile.waymarkedtrails.org/hiking/"))

    /** A server of your own: the address with {z}, {x} and {y} where the numbers of the tile go. The name has the address in it: tiles kept for another server are not shown for this one. */
    private fun customSource(template: String): ITileSource = object : OnlineTileSourceBase("CustomTiles" + Integer.toHexString(template.hashCode()), 0, 19, 256, ".png", arrayOf(template.substringBefore("{"))) {
        override fun getTileURLString(index: Long) = template
            .replace("{z}", MapTileIndex.getZoom(index).toString()).replace("{x}", MapTileIndex.getX(index).toString()).replace("{y}", MapTileIndex.getY(index).toString())
    }

    /** The settings of osmdroid for the launcher: its files in the cache folder (no storage permission), a cache with the limit of the user, the name of the launcher. */
    fun configure(context: Context, cacheMb: Int) {
        val config = Configuration.getInstance()
        // The tiles of OpenStreetMap ask for a name that says what the app is and how to reach it (the policy of the tile servers).
        config.userAgentValue = Transit.userAgent(context)
        config.osmdroidBasePath = File(context.cacheDir, "osmdroid")
        config.osmdroidTileCache = File(config.osmdroidBasePath, "tiles")
        config.tileFileSystemCacheMaxBytes = cacheMb * 1024L * 1024
        config.tileFileSystemCacheTrimBytes = cacheMb * 1024L * 1024 * 3 / 4
        // The tiles kept in memory beyond those on the screen: as many as the memory of the phone allows, none on a phone short of it.
        val am = context.getSystemService(android.app.ActivityManager::class.java)
        config.cacheMapTileOvershoot = extraTiles(am?.memoryClass ?: 0, am?.isLowRamDevice ?: true).toShort()
    }

    /**
     * The tiles (256 KB each) to keep in memory beyond those the screen shows: an eighth of the memory an app may use ([memoryClassMb]) less about thirty for the screen,
     * at most 64, none on a [lowRam] phone. osmdroid grows its cache to the tiles the screen needs by itself; this is the ceiling of what it adds.
     */
    fun extraTiles(memoryClassMb: Int, lowRam: Boolean): Int = if (lowRam) 0 else (memoryClassMb / 2 - 30).coerceIn(0, 64)

    /** What to let go of when the system says (by the level of onTrimMemory) that memory is short: the pictures of the markers, and the tiles kept in memory. */
    class Trim(val art: Boolean, val tiles: Boolean)

    fun trimFor(level: Int): Trim = Trim(art = level >= 10, tiles = level >= 40 || level in 15..19)

    /** Wi-Fi or a cable when asked for; the tiles are not fetched on mobile data. With the option "no requests on a metered network" (MT29) they are not fetched on any network the phone calls metered. */
    private class Net(context: Context, private val wifiOnly: Boolean) : INetworkAvailablityCheck {
        private val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        private val store = MapsStore(context.applicationContext)

        private fun caps() = manager?.getNetworkCapabilities(manager.activeNetwork)

        override fun getNetworkAvailable() = caps()?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true && (!wifiOnly || !cellular()) &&
            !(manager?.isActiveNetworkMetered == true && store.on(MapsOption.MeteredStop)) && !store.on(MapsOption.LocalOnly)
        override fun getWiFiNetworkAvailable() = caps()?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        override fun getCellularDataNetworkAvailable() = cellular()
        override fun getRouteToPathExists(hostType: Int) = true
        private fun cellular() = caps()?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    }

    /**
     * The provider for a choice: an imported map first (when in use), then the tiles kept on the phone, then the network (when it may be used).
     * With an imported map and no fallback the network is out, as the switch of the first version promised.
     */
    fun provider(context: Context, choice: TileChoice, source: ITileSource, track: Boolean = true): MapTileProviderArray {
        val receiver = SimpleRegisterReceiver(context.applicationContext)
        val modules = ArrayList<MapTileModuleProviderBase>()
        val archive = choice.file?.let { runCatching { ArchiveFileFactory.getArchiveFile(it) }.getOrNull() }
        if (archive != null) modules.add(MapTileFileArchiveProvider(receiver, source, arrayOf(archive)))
        val online = choice.net && (archive == null || choice.fallback)
        modules.add(MapTileSqlCacheProvider(receiver, source))
        if (online) modules.add(TrackedDownloader(source, SqlTileWriter(), Net(context, choice.wifiOnly)).also { if (track) downloader = it })
        else if (track) downloader = null
        return MapTileProviderArray(source, receiver, modules.toTypedArray())
    }

    /** The downloader of the layer on screen, to know whether tiles are on their way. */
    @Volatile private var downloader: TrackedDownloader? = null

    private class TrackedDownloader(source: ITileSource, cache: IFilesystemCache, net: INetworkAvailablityCheck) : MapTileDownloader(source, cache, net) {
        val busy: Boolean get() = synchronized(mQueueLockObject) { mPending.isNotEmpty() || mWorking.isNotEmpty() }
    }

    /** True while tiles are being fetched from the network. */
    fun loading(): Boolean = downloader?.busy == true

    fun sourceOf(choice: TileChoice): ITileSource = if (choice.custom.isNotEmpty()) customSource(choice.custom) else choice.style.source

    /** The layer of the hiking trails: tiles with a clear background over the map. */
    fun hikingOverlay(context: Context, choice: TileChoice): TilesOverlay =
        TilesOverlay(provider(context, TileChoice(MapStyle.Standard, "", null, false, choice.net, choice.wifiOnly), hikingSource, track = false), context).apply { loadingBackgroundColor = Color.TRANSPARENT; loadingLineColor = Color.TRANSPARENT }

    /** The bytes the kept tiles take on the phone. */
    fun cacheBytes(): Long = Configuration.getInstance().osmdroidTileCache.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Removes the tiles that have expired and keeps the rest; how many were removed. */
    fun purgeOld(): Int = runCatching {
        val db = File(Configuration.getInstance().osmdroidTileCache, SqlTileWriter.DATABASE_FILENAME)
        if (!db.exists()) return 0
        SQLiteDatabase.openDatabase(db.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.delete("tiles", "expires < ?", arrayOf(System.currentTimeMillis().toString())) }
    }.getOrDefault(0)
}

/**
 * The colors of the tiles (MG14, MG15, MG16): one matrix for what the look asks, made of steps that follow each other. No request is made for any of it: the tiles are the standard ones.
 * The dark map turns every color to its dark opposite and the hue back (water stays blue, roads stay light), the style of Metro lets the colors go flat and leans toward the accent, high contrast
 * widens the difference between light and dark, and the option of the accent leans a little toward it.
 */
internal object MapFilters {
    /** Invert, then turn the hue by 180 degrees: -(hue rotation) + 255, a row of the matrix adds up to 1 so white goes to black and a gray stays a gray. */
    fun dark(): FloatArray = floatArrayOf(
        0.574f, -1.430f, -0.144f, 0f, 255f,
        -0.426f, -0.430f, -0.144f, 0f, 255f,
        -0.426f, -1.430f, 0.856f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f,
    )

    /** The difference of light and dark made [k] times larger around the middle gray. */
    fun contrast(k: Float): FloatArray {
        val o = 128f * (1 - k)
        return floatArrayOf(k, 0f, 0f, 0f, o, 0f, k, 0f, 0f, o, 0f, 0f, k, 0f, o, 0f, 0f, 0f, 1f, 0f)
    }

    /** Each color keeps 1 - [amount] and takes [amount] of [accent]. */
    fun tint(accent: Int, amount: Float): FloatArray {
        val keep = 1 - amount
        return floatArrayOf(
            keep, 0f, 0f, 0f, Color.red(accent) * amount, 0f, keep, 0f, 0f, Color.green(accent) * amount,
            0f, 0f, keep, 0f, Color.blue(accent) * amount, 0f, 0f, 0f, 1f, 0f,
        )
    }

    /** What the tiles are drawn through, or null when they go as they are (the light theme, the standard style). */
    fun filter(style: MapStyle, contrast: Boolean, accentTint: Boolean, accent: Int): ColorFilter? {
        val m = ColorMatrix()
        var any = false
        fun add(step: ColorMatrix) { m.postConcat(step); any = true }
        if (style == MapStyle.Metro) { add(ColorMatrix().apply { setSaturation(0.35f) }); add(ColorMatrix(contrast(1.12f))) }
        if (style == MapStyle.Dark) add(ColorMatrix(dark()))
        if (contrast) { add(ColorMatrix(contrast(1.4f))); add(ColorMatrix().apply { setSaturation(0.75f) }) }
        val amount = if (style == MapStyle.Metro) 0.22f else if (accentTint) 0.16f else 0f
        if (amount > 0f) add(ColorMatrix(tint(accent, amount)))
        return if (any) ColorMatrixColorFilter(m) else null
    }

    /** The tile that has not come (MG12): squares of two near tones, in the colors of the theme, not an empty gray. */
    fun missing(context: Context, ground: Int, ink: Int): Drawable {
        val px = (256 * context.resources.displayMetrics.density).toInt().coerceAtLeast(64)
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(ground)
        val shade = Paint().apply { color = Color.argb(22, Color.red(ink), Color.green(ink), Color.blue(ink)) }
        val step = px / 8f
        for (i in 0 until 8) for (j in 0 until 8) if ((i + j) % 2 == 0) canvas.drawRect(i * step, j * step, (i + 1) * step, (j + 1) * step, shade)
        return BitmapDrawable(context.resources, bitmap)
    }
}

/** The tiles of the map (MG13): a tile that comes in is drawn from 35% to full in [FADE_MS] instead of at once (and plain with reduced motion); it asks to be drawn again only while one is coming in. */
internal class FadingTiles(provider: MapTileProviderBase, context: Context, private val map: MapView, private val reduced: Boolean) : TilesOverlay(provider, context) {
    private val seen = java.util.WeakHashMap<Drawable, Long>()

    override fun onTileReadyToDraw(c: Canvas, tile: Drawable, rect: Rect) {
        if (reduced) return super.onTileReadyToDraw(c, tile, rect)
        val now = SystemClock.uptimeMillis()
        val k = ((now - seen.getOrPut(tile) { now }) / FADE_MS.toFloat()).coerceIn(0f, 1f)
        if (k < 1f) { tile.alpha = (255 * (0.35f + 0.65f * k)).toInt(); map.postInvalidateDelayed(16) }
        super.onTileReadyToDraw(c, tile, rect)
        tile.alpha = 255
    }

    companion object { const val FADE_MS = 150L }
}
