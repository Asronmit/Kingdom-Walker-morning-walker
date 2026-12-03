package com.example.ui.map

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
 * 100% free, keyless live map tile styles (OpenStreetMap, CARTO, and Esri World Imagery).
 * No Google Maps SDK or Maps API key is required.
 */
enum class MapTileStyle(val key: String, val attribution: String, val maxNativeZoom: Int) {
    STREET("street", "Live Map • © OpenStreetMap & CARTO", 19),
    SATELLITE("sat", "Live Satellite • © Esri", 17)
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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Keep up to 180 decoded map tiles in fast memory for smooth live panning/zooming
    private val memoryCache = object : LruCache<String, ImageBitmap>(180) {}
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val failedAttempts = ConcurrentHashMap<String, Long>()

    private val _tileRevision = MutableStateFlow(0L)
    val tileRevision: StateFlow<Long> = _tileRevision.asStateFlow()

    @Volatile
    private var cacheDir: File? = null

    fun init(context: Context) {
        if (cacheDir == null) {
            cacheDir = File(context.applicationContext.cacheDir, "kingdom_walker_free_tiles_v2")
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

        // Avoid hammering a failed tile continuously (retry after 10s)
        val lastFail = failedAttempts[key]
        if (lastFail != null && System.currentTimeMillis() - lastFail < 10_000L) {
            return null
        }

        if (inFlight.add(key)) {
            scope.launch {
                try {
                    val bitmap = loadFromDiskOrNetwork(style, z, wrappedX, y, key)
                    if (bitmap != null) {
                        memoryCache.put(key, bitmap)
                        failedAttempts.remove(key)
                        _tileRevision.update { it + 1L }
                    } else {
                        failedAttempts[key] = System.currentTimeMillis()
                    }
                } catch (e: Exception) {
                    failedAttempts[key] = System.currentTimeMillis()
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
        val sub = listOf("a", "b", "c", "d")[(x + y).and(Int.MAX_VALUE) % 4]
        return when (style) {
            MapTileStyle.STREET -> listOf(
                // Free keyless HiDPI street map with full roads, places, parks, and labels
                "https://$sub.basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y@2x.png",
                // Free keyless standard OpenStreetMap tiles fallback
                "https://tile.openstreetmap.org/$z/$x/$y.png",
                // Free keyless dark street map fallback
                "https://$sub.basemaps.cartocdn.com/dark_all/$z/$x/$y.png"
            )
            MapTileStyle.SATELLITE -> listOf(
                // Free keyless Esri World Imagery satellite tiles
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x",
                // Graceful fallback to free street tiles if imagery unavailable
                "https://$sub.basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png",
                "https://tile.openstreetmap.org/$z/$x/$y.png"
            )
        }
    }

    private fun downloadTileBytes(urlStr: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "KingdomWalker/1.0 (Android; com.aistudio.stepkingdom.rkvmqz)")
                setRequestProperty("Accept", "image/png,image/jpeg,image/webp,*/*")
            }
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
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
