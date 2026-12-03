package com.example.ui.map

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/**
 * 100% free, keyless live map tile styles (OpenStreetMap & Esri World Street / Imagery).
 * Zero Google Maps SDK, CARTO key, or Maps API key is required.
 */
enum class MapTileStyle(val key: String, val attribution: String, val maxNativeZoom: Int) {
    STREET("street", "Free Live Map • © OpenStreetMap & Esri", 19),
    SATELLITE("sat", "Free Satellite • © Esri World Imagery", 17)
}

object WebMercator {
    const val TILE_SIZE = 256.0
    private const val MAX_LAT = 85.05112878

    fun worldSizePx(zoom: Double): Double = TILE_SIZE * 2.0.pow(zoom)

    fun latLngToWorldPx(lat: Double, lng: Double, zoom: Double): Pair<Double, Double> {
        val clampedLat = lat.coerceIn(-MAX_LAT, MAX_LAT)
        val worldSize = worldSizePx(zoom)
        val x = ((lng + 180.0) / 360.0) * worldSize
        val sinLat = sin(Math.toRadians(clampedLat))
        val y = (0.5 - ln((1.0 + sinLat) / (1.0 - sinLat)) / (4.0 * PI)) * worldSize
        return x to y
    }

    fun wrapTileX(tileX: Int, tileZoom: Int): Int {
        val count = 1 shl tileZoom
        val mod = tileX % count
        return if (mod < 0) mod + count else mod
    }
}

data class ParentTileFallback(
    val bitmap: ImageBitmap,
    val levelDiff: Int,
    val wrappedChildX: Int,
    val childY: Int
)

object MapTileCache {
    private const val TAG = "MapTileCache"

    @OptIn(ExperimentalCoroutinesApi::class)
    private val tileDispatcher = Dispatchers.IO.limitedParallelism(6)
    private val scope = CoroutineScope(SupervisorJob() + tileDispatcher)

    // Keep up to 180 decoded 256x256 map tiles (~45MB max) in fast memory
    private val memoryCache = object : LruCache<String, ImageBitmap>(180) {}
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val failedAttempts = ConcurrentHashMap<String, Long>()

    private val _tileRevision = MutableStateFlow(0L)
    val tileRevision: StateFlow<Long> = _tileRevision.asStateFlow()

    private val _loadedTileCount = MutableStateFlow(0)
    val loadedTileCount: StateFlow<Int> = _loadedTileCount.asStateFlow()

    private val _failedTileCount = MutableStateFlow(0)
    val failedTileCount: StateFlow<Int> = _failedTileCount.asStateFlow()

    @Volatile
    private var cacheDir: File? = null

    fun init(context: Context) {
        if (cacheDir == null) {
            val baseCache = context.applicationContext.cacheDir
            cacheDir = File(baseCache, "kingdom_walker_osm_esri_tiles_v1")
            // Purge any legacy tile cache folders so old CARTO watermark tiles are removed on upgrade
            scope.launch {
                runCatching {
                    baseCache.listFiles()?.forEach { f ->
                        if (f.isDirectory && f.name.startsWith("kingdom_walker_free_tiles")) {
                            f.deleteRecursively()
                        }
                    }
                }
            }
        }
    }

    private fun cacheKey(style: MapTileStyle, z: Int, x: Int, y: Int): String =
        "${style.key}_${z}_${x}_${y}"

    fun getOrRequestTile(
        context: Context,
        style: MapTileStyle,
        z: Int,
        x: Int,
        y: Int
    ): ImageBitmap? {
        if (cacheDir == null) init(context)
        val maxIndex = (1 shl z) - 1
        if (y < 0 || y > maxIndex) return null
        val wrappedX = WebMercator.wrapTileX(x, z)
        val key = cacheKey(style, z, wrappedX, y)

        memoryCache.get(key)?.let { return it }

        // Avoid hammering a failed tile continuously (retry after 8s)
        val lastFail = failedAttempts[key]
        if (lastFail != null && System.currentTimeMillis() - lastFail < 8_000L) {
            return null
        }

        if (inFlight.add(key)) {
            scope.launch {
                try {
                    val bitmap = loadFromDiskOrNetwork(style, z, wrappedX, y, key)
                    if (bitmap != null) {
                        memoryCache.put(key, bitmap)
                        failedAttempts.remove(key)
                        _loadedTileCount.update { it + 1 }
                        _tileRevision.update { it + 1L }
                    } else {
                        failedAttempts[key] = System.currentTimeMillis()
                        _failedTileCount.update { it + 1 }
                    }
                } catch (e: Exception) {
                    failedAttempts[key] = System.currentTimeMillis()
                    _failedTileCount.update { it + 1 }
                    Log.w(TAG, "Tile load error for $key: ${e.message}")
                } finally {
                    inFlight.remove(key)
                }
            }
        }
        return null
    }

    /**
     * Checks up to 2 ancestor zoom levels in memory so panning/zooming never flashes empty tiles.
     */
    fun getParentFallbackTile(
        style: MapTileStyle,
        z: Int,
        x: Int,
        y: Int
    ): ParentTileFallback? {
        val wrappedX = WebMercator.wrapTileX(x, z)
        for (diff in 1..2) {
            val parentZ = z - diff
            if (parentZ < 1) break
            val parentX = WebMercator.wrapTileX(wrappedX shr diff, parentZ)
            val parentY = y shr diff
            val bmp = memoryCache.get(cacheKey(style, parentZ, parentX, parentY))
            if (bmp != null) {
                return ParentTileFallback(
                    bitmap = bmp,
                    levelDiff = diff,
                    wrappedChildX = wrappedX,
                    childY = y
                )
            }
        }
        return null
    }

    fun retryFailedTiles() {
        failedAttempts.clear()
        _failedTileCount.value = 0
        _tileRevision.update { it + 1L }
    }

    private fun loadFromDiskOrNetwork(
        style: MapTileStyle,
        z: Int,
        x: Int,
        y: Int,
        key: String
    ): ImageBitmap? {
        val dir = cacheDir?.also { if (!it.exists()) it.mkdirs() }
        val diskFile = dir?.let { File(it, "$key.tile") }
        if (diskFile != null && diskFile.exists() && diskFile.length() > 100L) {
            val decoded = BitmapFactory.decodeFile(diskFile.absolutePath)
            if (decoded != null) {
                return decoded.asImageBitmap()
            } else {
                diskFile.delete()
            }
        }

        val urls = tileUrlsFor(style, z, x, y)
        for (urlStr in urls) {
            val bytes = downloadTileBytes(urlStr) ?: continue
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (decoded != null) {
                runCatching {
                    diskFile?.writeBytes(bytes)
                }
                return decoded.asImageBitmap()
            }
        }
        return null
    }

    private fun tileUrlsFor(style: MapTileStyle, z: Int, x: Int, y: Int): List<String> {
        return when (style) {
            MapTileStyle.STREET -> listOf(
                // 1. Free keyless official OpenStreetMap street tiles
                "https://tile.openstreetmap.org/$z/$x/$y.png",
                // 2. Free keyless Esri World Street Map tiles
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/$z/$y/$x",
                // 3. Free keyless Esri World Topographic street tiles
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/$z/$y/$x"
            )
            MapTileStyle.SATELLITE -> listOf(
                // 1. Free keyless Esri World Imagery satellite tiles
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x",
                // 2. Free keyless Esri World Street Map fallback
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/$z/$y/$x",
                // 3. Free keyless OpenStreetMap fallback
                "https://tile.openstreetmap.org/$z/$x/$y.png"
            )
        }
    }

    private fun downloadTileBytes(urlStr: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "KingdomWalker/1.0 (Android; com.aistudio.stepkingdom.rkvmqz)")
                setRequestProperty("Accept", "image/png,image/jpeg,image/webp,*/*")
            }
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                val contentType = conn.contentType.orEmpty()
                if (contentType.isNotBlank() && !contentType.startsWith("image/", ignoreCase = true)) {
                    return null
                }
                conn.inputStream.use { it.readBytes() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
