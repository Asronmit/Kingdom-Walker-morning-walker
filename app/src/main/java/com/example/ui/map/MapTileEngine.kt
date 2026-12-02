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
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

enum class MapTileStyle(val key: String, val attribution: String) {
    SATELLITE("sat", "Imagery © Esri"),
    STREET("street", "Map © CARTO • OSM")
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

object MapTileCache {
    private const val TAG = "MapTileCache"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Keep up to 160 decoded 256x256 map tiles (~40MB max) in fast memory
    private val memoryCache = object : LruCache<String, ImageBitmap>(160) {}
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val failedAttempts = ConcurrentHashMap<String, Long>()

    private val _tileRevision = MutableStateFlow(0L)
    val tileRevision: StateFlow<Long> = _tileRevision.asStateFlow()

    @Volatile
    private var cacheDir: File? = null

    fun init(context: Context) {
        if (cacheDir == null) {
            cacheDir = File(context.applicationContext.cacheDir, "step_kingdom_map_tiles")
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

        // Avoid hammering a failed tile continuously (retry after 12s)
        val lastFail = failedAttempts[key]
        if (lastFail != null && System.currentTimeMillis() - lastFail < 12_000L) {
            return null
        }

        if (inFlight.add(key)) {
            scope.launch {
                try {
                    val bitmap = loadFromDiskOrNetwork(style, z, wrappedX, y, key)
                    if (bitmap != null) {
                        memoryCache.put(key, bitmap)
                        failedAttempts.remove(key)
                        _tileRevision.value = _tileRevision.value + 1L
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

    fun getParentFallbackTile(
        style: MapTileStyle,
        z: Int,
        x: Int,
        y: Int
    ): ImageBitmap? {
        if (z <= 1) return null
        val parentZ = z - 1
        val parentX = WebMercator.wrapTileX(x shr 1, parentZ)
        val parentY = y shr 1
        return memoryCache.get(cacheKey(style, parentZ, parentX, parentY))
    }

    fun retryFailedTiles() {
        failedAttempts.clear()
        _tileRevision.value = _tileRevision.value + 1L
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
        val sub = listOf("a", "b", "c")[(x + y).and(Int.MAX_VALUE) % 3]
        return when (style) {
            MapTileStyle.SATELLITE -> listOf(
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x",
                "https://$sub.basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png",
                "https://tile.openstreetmap.org/$z/$x/$y.png"
            )
            MapTileStyle.STREET -> listOf(
                "https://$sub.basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$y.png",
                "https://tile.openstreetmap.org/$z/$x/$y.png",
                "https://$sub.basemaps.cartocdn.com/dark_all/$z/$x/$y.png"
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
                setRequestProperty("User-Agent", "KingdomWalkerAndroid/1.0 (com.aistudio.stepkingdom.rkvmqz)")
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
