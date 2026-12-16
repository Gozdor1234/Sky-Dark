package com.nate.skydark

import android.util.LruCache
import android.webkit.WebResourceResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/**
 * Map tiles the radar page asks for under the app's own origin, fetched here and handed back.
 * Same-origin responses sidestep cross-site rules in the WebView. Finished radar tiles are kept in
 * memory so reopening the tab, or a tile warmed up in advance, shows instantly.
 *
 * Radar tiles are requested as /iemv/{layer}/{z}/{x}/{y}.raw and come back as raw intensity bytes
 * (see [RadarPaint]). Forecast (HRRR) data is ~3 km, so those are fetched one zoom level coarser and
 * enlarged here: a quarter of the downloads for the same detail.
 */
object TileProxy {
    private const val IEM = "https://mesonet.agron.iastate.edu/cache/tile.py/1.0.0/"
    private const val ESRI = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"
    private val headers = mapOf("Access-Control-Allow-Origin" to "*")

    private class Entry(val bytes: ByteArray, val type: String, val time: Long)

    // ~64 MB of finished tiles (a full set of frames for a view is ~25 MB).
    private val memory = object : LruCache<String, Entry>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Entry) = value.bytes.size
    }

    /** Forecast tiles change when a new model run arrives; dated observed tiles never do. */
    private fun maxAgeMs(key: String): Long = if (key.contains("hrrr::")) 30 * 60_000L else 6 * 60 * 60_000L

    private class Tile(val layer: String, val z: Int, val x: Int, val y: Int) {
        val model get() = layer.startsWith("hrrr::")
        val key get() = "radar/$layer/$z/$x/$y"
    }

    /** "/iemv/{layer}/{z}/{x}/{y}.raw" -> tile, or null if malformed. */
    private fun parse(path: String): Tile? {
        val p = path.removePrefix("/iemv/").substringBeforeLast('.').split('/')
        if (p.size != 4) return null
        val z = p[1].toIntOrNull() ?: return null
        val x = p[2].toIntOrNull() ?: return null
        val y = p[3].toIntOrNull() ?: return null
        return Tile(p[0], z, x, y)
    }

    fun handle(path: String): WebResourceResponse? = when {
        path.startsWith("/iemv/") -> parse(path)?.let { radar(it) }?.let { ok(it, "application/octet-stream") } ?: empty(404)
        path.startsWith("/esri/") -> esri(path)?.let { ok(it.bytes, it.type) } ?: empty(404)
        else -> null
    }

    private fun ok(bytes: ByteArray, type: String) =
        WebResourceResponse(type, null, 200, "OK", headers, ByteArrayInputStream(bytes))

    /** Satellite imagery, passed through as is. */
    private fun esri(path: String): Entry? = cached("esri$path") {
        download(ESRI + path.removePrefix("/esri/")) { bytes, type -> Entry(bytes, type, now()) }
    }

    /** Intensity bytes for a radar tile: forecast tiles from the enlarged parent, observed ones directly. */
    private fun radar(t: Tile): ByteArray? {
        if (t.model && t.z > 3) {
            val parent = source(Tile(t.layer, t.z - 1, t.x shr 1, t.y shr 1)) ?: return null
            return RadarPaint.quadrant(parent.bytes, t.x and 1, t.y and 1)
        }
        return source(t)?.bytes
    }

    private fun source(t: Tile): Entry? = cached(t.key) {
        download(IEM + "${t.layer}/${t.z}/${t.x}/${t.y}.png") { png, _ ->
            // A truncated download fails to decode: retry it.
            RadarPaint.intensity(png, t.z, t.model)?.let { Entry(it, "application/octet-stream", now()) }
        }
    }

    private fun now() = System.currentTimeMillis()

    // Upstream politeness and reliability: a few downloads at a time (a burst of dozens made the
    // tile server drop some), one download per tile even if two callers ask, and retries on hiccups.
    private val gate = java.util.concurrent.Semaphore(8)
    private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    /** The finished entry, from memory if fresh, otherwise made by [load] (retried on hiccups). */
    private fun cached(key: String, load: () -> Any): Entry? {
        fresh(key)?.let { return it }
        val lock = locks.getOrPut(key) { Any() }
        try {
            synchronized(lock) {
                fresh(key)?.let { return it }   // another caller just finished it
                for (attempt in 0 until 3) {
                    if (attempt > 0) Thread.sleep(400L * attempt * attempt)
                    when (val r = load()) {
                        is Entry -> { memory.put(key, r); return r }
                        GONE -> return null          // a real 404: no point retrying
                        else -> {}                   // timeout or server hiccup: try again
                    }
                }
                return null
            }
        } finally {
            locks.remove(key, lock)
        }
    }

    private fun fresh(key: String): Entry? =
        memory.get(key)?.takeIf { now() - it.time < maxAgeMs(key) }

    private val GONE = Any()
    private val RETRY = Any()

    /** Downloads [url] and turns the body into an entry with [make] (null = unusable, retry). */
    private fun download(url: String, make: (ByteArray, String) -> Entry?): Any {
        gate.acquire()
        try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 8_000
            conn.readTimeout = 12_000
            conn.useCaches = true
            conn.setRequestProperty("User-Agent", "WeatherCast/1.0 (personal Android weather app)")
            // No disconnect(): reading each response to the end lets the connection be reused for the
            // next tile, instead of a new secure connection per tile.
            val code = conn.responseCode
            if (code != 200) {
                runCatching { conn.errorStream?.use { it.readBytes() } }
                return if (code == 404) GONE else RETRY
            }
            val bytes = conn.inputStream.use { it.readBytes() }
            val type = conn.contentType?.substringBefore(';')?.trim() ?: "image/png"
            return make(bytes, type) ?: RETRY
        } catch (e: Exception) {
            return RETRY
        } finally {
            gate.release()
        }
    }

    // Android rejects 3xx codes here, so anything unusual becomes a plain 404.
    private fun empty(code: Int): WebResourceResponse {
        val safe = if (code in 400..599) code else 404
        return WebResourceResponse("text/plain", null, safe, "Unavailable", headers, ByteArrayInputStream(ByteArray(0)))
    }

    /** Download + process a radar tile ahead of time (no-op if already fresh in memory). */
    fun warm(layer: String, z: Int, x: Int, y: Int) {
        radar(Tile(layer, z, x, y))
    }
}

/**
 * Gets the radar ready before the tab is opened: the newest HRRR run time, and the latest observed
 * radar tiles around the selected place at the zoom the map opens at.
 */
object RadarWarmup {
    private const val HRRR_STATUS = "https://mesonet.agron.iastate.edu/data/gis/images/4326/hrrr/refd_1080.json"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Main-thread scope that outlives a single screen (the radar WebView is kept between visits). */
    val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Volatile private var hrrrInit: String? = null
    @Volatile private var hrrrFetchedAt = 0L
    @Volatile private var lastWarm: Triple<Double, Double, Long>? = null

    /** Newest HRRR run time (ISO, UTC), cached for 10 minutes. Null if the status file can't be read. */
    suspend fun hrrrInit(): String? {
        val cached = hrrrInit
        if (cached != null && System.currentTimeMillis() - hrrrFetchedAt < 10 * 60_000) return cached
        val fresh = runCatching { Net.getJson(HRRR_STATUS).text("model_init_utc").ifBlank { null } }.getOrNull()
        if (fresh != null) {
            hrrrInit = fresh
            hrrrFetchedAt = System.currentTimeMillis()
        }
        return fresh ?: cached
    }

    private const val LATEST_SCAN = "https://mesonet.agron.iastate.edu/data/gis/images/4326/USCOMP/n0q_0.json"
    @Volatile private var latest: String? = null
    @Volatile private var latestFetchedAt = 0L

    /**
     * Valid time (ISO, UTC) of the newest finished national radar mosaic, cached for 2 minutes.
     * The page asks for that exact scan by its timestamp: the server's "latest" alias could hand back
     * tiles from different scans, some of them blank while a new one was still being drawn.
     */
    suspend fun latestScan(): String? {
        val cached = latest
        if (cached != null && System.currentTimeMillis() - latestFetchedAt < 2 * 60_000) return cached
        val fresh = runCatching {
            Net.getJson(LATEST_SCAN).optJSONObject("meta")?.text("valid")?.ifBlank { null }
        }.getOrNull()
        if (fresh != null) {
            latest = fresh
            latestFetchedAt = System.currentTimeMillis()
        }
        return fresh ?: cached
    }

    private const val MIN = 60_000L

    /** "yyyyMMddHHmm" in UTC, as the page's stamp() builds it. */
    private fun stamp(ms: Long): String = java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmm")
        .withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.ofEpochMilli(ms))

    private fun isoMs(iso: String?): Long? = iso?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }

    /** Observed frames exactly as radar.html's buildObserved() names them: latest scan first, then newest to oldest. */
    private fun observedLayers(scanIso: String?): Pair<Long, List<String>> {
        val now = System.currentTimeMillis()
        var scanT = isoMs(scanIso)
        if (scanT == null || now - scanT >= 60 * MIN) scanT = Math.floorDiv(now - 10 * MIN, 5 * MIN) * 5 * MIN
        val layers = (0..12).map { k -> "ridge::USCOMP-N0Q-" + stamp(scanT - k * 5 * MIN) }
        return scanT to layers
    }

    /** Forecast frames exactly as radar.html's setForecast() names them, soonest first. */
    private fun forecastLayers(scanT: Long, hrrrIso: String?): List<String> {
        val init = isoMs(hrrrIso) ?: return emptyList()
        val first = Math.floorDiv(scanT + 10 * MIN + 15 * MIN - 1, 15 * MIN) * 15 * MIN
        return generateSequence(first) { it + 15 * MIN }.takeWhile { it <= scanT + 180 * MIN }
            .mapNotNull { v ->
                val f = Math.round((v - init) / MIN.toDouble())
                if (f < 0 || f > 1080) null else "hrrr::REFD-F" + f.toString().padStart(4, '0') + "-" + stamp(init)
            }.toList()
    }

    /**
     * The radar tiles radar.html asks for when it opens (zoom 6.3, centered on the place): same zoom
     * rule, padding and tile budget as its wantedGrid(), for a map the size of the screen.
     */
    private fun openingTiles(lat: Double, lon: Double): Pair<Int, List<Pair<Int, Int>>> {
        val dm = android.content.res.Resources.getSystem().displayMetrics
        val w = dm.widthPixels / dm.density
        val h = dm.heightPixels / dm.density
        val zoom = 6.3
        val world = 512.0 * Math.pow(2.0, zoom)
        fun mercY(la: Double): Double {
            val r = la.coerceIn(-85.0, 85.0) * PI / 180.0
            return (1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0
        }
        fun latOf(y: Double) = Math.toDegrees(kotlin.math.atan(kotlin.math.sinh(PI * (1 - 2 * y))))
        val cy = mercY(lat) * world
        val west = lon - w / 2 / world * 360
        val east = lon + w / 2 / world * 360
        val north = latOf((cy - h / 2) / world)
        val south = latOf((cy + h / 2) / world)
        var z = Math.round(zoom + 0.5).toInt().coerceIn(3, 9)
        while (true) {
            val n = 1 shl z
            val padX = (east - west) * 0.15
            val x0 = floor((west - padX + 180) / 360 * n).toInt()
            val x1 = floor((east + padX + 180) / 360 * n).toInt()
            val padY = (north - south) * 0.15
            val y0 = maxOf(0, floor(mercY(north + padY) * n).toInt())
            val y1 = minOf(n - 1, floor(mercY(south - padY) * n).toInt())
            if ((x1 - x0 + 1) * (y1 - y0 + 1) <= 42 || z <= 3) {
                return z to (y0..y1).flatMap { y -> (x0..x1).map { x -> ((x % n) + n) % n to y } }
            }
            z--
        }
    }

    /**
     * Downloads every frame the radar tab will show for this place in the background (latest scan
     * first), so opening the tab and pressing play are instant. Past scans never change and stay
     * cached, so later warm-ups only fetch the newest ones.
     */
    fun warm(lat: Double, lon: Double) {
        val last = lastWarm
        val now = System.currentTimeMillis()
        if (last != null && last.first == lat && last.second == lon && now - last.third < 3 * 60_000) return
        lastWarm = Triple(lat, lon, now)
        scope.launch {
            val hrrr = async { hrrrInit() }
            val (z, tiles) = openingTiles(lat, lon)
            val (scanT, observed) = observedLayers(latestScan())
            val gate = Semaphore(6)
            suspend fun frame(layer: String) = tiles.map { (x, y) ->
                async { gate.withPermit { TileProxy.warm(layer, z, x, y) } }
            }.awaitAll()
            frame(observed.first())   // what the tab shows first
            // Then outward from "now", the order the page plays and asks for them.
            val forecast = forecastLayers(scanT, hrrr.await())
            val rest = observed.drop(1)
            for (i in 0 until maxOf(rest.size, forecast.size)) {
                rest.getOrNull(i)?.let { frame(it) }
                forecast.getOrNull(i)?.let { frame(it) }
            }
        }
    }
}
