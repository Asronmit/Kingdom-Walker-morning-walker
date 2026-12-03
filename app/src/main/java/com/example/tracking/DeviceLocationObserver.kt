package com.example.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.example.data.model.GeoPointData
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class DeviceLocationState(
    val point: GeoPointData? = null,
    val accuracyMeters: Float = 0f,
    val placeLabel: String? = null,
    val hasPermission: Boolean = false,
    val isLocating: Boolean = false,
    val locationServicesOff: Boolean = false,
    val isEmulatorDefaultGps: Boolean = false
)

data class PlaceSearchResult(
    val displayName: String,
    val shortLabel: String,
    val lat: Double,
    val lng: Double
)

fun Context.hasDeviceLocationPermission(): Boolean {
    return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
}

fun isEmulatorDevice(): Boolean {
    return Build.FINGERPRINT.startsWith("generic") ||
        Build.FINGERPRINT.startsWith("unknown") ||
        Build.MODEL.contains("google_sdk") ||
        Build.MODEL.contains("Emulator") ||
        Build.MODEL.contains("Android SDK built for x86") ||
        Build.MANUFACTURER.contains("Genymotion") ||
        Build.PRODUCT.contains("sdk") ||
        Build.PRODUCT.contains("emulator") ||
        Build.HARDWARE.contains("ranchu") ||
        Build.HARDWARE.contains("goldfish")
}

private fun isHardcodedEmulatorCoordinate(lat: Double, lng: Double): Boolean {
    if (!isEmulatorDevice()) return false
    val distMountainView = FloatArray(1)
    Location.distanceBetween(lat, lng, 37.4219983, -122.084, distMountainView)
    if (distMountainView[0] < 3_000f) return true

    val distSanFrancisco = FloatArray(1)
    Location.distanceBetween(lat, lng, 37.7749, -122.4194, distSanFrancisco)
    return distSanFrancisco[0] < 3_000f
}

/**
 * Observes the real device GPS / Wi-Fi / Cell location via both FusedLocationProviderClient and
 * Android LocationManager, cleaning up all listeners automatically on dispose.
 */
@SuppressLint("MissingPermission")
@Composable
fun rememberLiveDeviceLocation(
    enabled: Boolean = true,
    permissionGrantTrigger: Int = 0
): Pair<DeviceLocationState, () -> Unit> {
    val context = LocalContext.current
    val fusedClient = remember(context) {
        LocationServices.getFusedLocationProviderClient(context)
    }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var state by remember {
        mutableStateOf(
            DeviceLocationState(hasPermission = context.hasDeviceLocationPermission())
        )
    }
    var lastGeocodedPoint by remember { mutableStateOf<GeoPointData?>(null) }
    var bestFixTimeMillis by remember { mutableStateOf(0L) }

    fun applyLocation(location: Location, isFreshLiveUpdate: Boolean = false) {
        if (location.latitude == 0.0 && location.longitude == 0.0) return
        val fixTime = if (location.time > 0L) location.time else System.currentTimeMillis()
        if (!isFreshLiveUpdate && bestFixTimeMillis > 0L && fixTime < bestFixTimeMillis) {
            return
        }
        bestFixTimeMillis = fixTime
        val point = GeoPointData(
            lat = location.latitude,
            lng = location.longitude
        )
        state = state.copy(
            point = point,
            accuracyMeters = location.accuracy,
            hasPermission = true,
            isLocating = false,
            locationServicesOff = false,
            isEmulatorDefaultGps = isHardcodedEmulatorCoordinate(location.latitude, location.longitude)
        )
    }

    DisposableEffect(enabled, permissionGrantTrigger, refreshNonce) {
        val permitted = context.hasDeviceLocationPermission()
        val locManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val gpsEnabled = runCatching { locManager?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true }.getOrDefault(false)
        val netEnabled = runCatching { locManager?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true }.getOrDefault(false)
        val gpsOrNetOn = gpsEnabled || netEnabled

        if (!enabled || !permitted) {
            state = state.copy(
                hasPermission = permitted,
                isLocating = false,
                locationServicesOff = !gpsOrNetOn
            )
            onDispose {}
        } else {
            state = state.copy(
                hasPermission = true,
                isLocating = state.point == null,
                locationServicesOff = !gpsOrNetOn
            )

            // 1. Seed immediately from Android LocationManager last known fix (GPS / Network / Passive)
            runCatching {
                val candidates = listOfNotNull(
                    locManager?.getLastKnownLocation(LocationManager.GPS_PROVIDER),
                    locManager?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER),
                    locManager?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                )
                candidates.maxByOrNull { it.time }?.let { applyLocation(it, isFreshLiveUpdate = false) }
            }

            // 2. Seed from Play Services FusedLocationProvider lastLocation
            runCatching {
                fusedClient.lastLocation.addOnSuccessListener { loc ->
                    if (loc != null) applyLocation(loc, isFreshLiveUpdate = false)
                }
            }

            // 3. Request fast balanced (Wi-Fi/Cell) AND high-accuracy (GPS) immediate fixes
            val balancedToken = CancellationTokenSource()
            val highAccToken = CancellationTokenSource()
            runCatching {
                fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, balancedToken.token)
                    .addOnSuccessListener { fresh ->
                        if (fresh != null) applyLocation(fresh, isFreshLiveUpdate = true)
                    }
            }
            runCatching {
                fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, highAccToken.token)
                    .addOnSuccessListener { fresh ->
                        if (fresh != null) {
                            applyLocation(fresh, isFreshLiveUpdate = true)
                        } else {
                            state = state.copy(isLocating = false)
                        }
                    }
                    .addOnFailureListener {
                        state = state.copy(isLocating = false)
                    }
            }

            // 4. Subscribe to live continuous Play Services FusedLocation updates
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2500L)
                .setMinUpdateIntervalMillis(1200L)
                .setMinUpdateDistanceMeters(1f)
                .build()

            val fusedCallback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    result.lastLocation?.let { applyLocation(it, isFreshLiveUpdate = true) }
                }
            }
            runCatching {
                fusedClient.requestLocationUpdates(request, fusedCallback, Looper.getMainLooper())
            }

            // 5. Also listen to Android LocationManager (GPS + Network) so indoor/offline phones lock fast
            val nativeListener = LocationListener { loc ->
                applyLocation(loc, isFreshLiveUpdate = true)
            }
            runCatching {
                if (gpsEnabled) {
                    locManager?.requestLocationUpdates(
                        LocationManager.GPS_PROVIDER,
                        2500L,
                        1f,
                        nativeListener,
                        Looper.getMainLooper()
                    )
                }
            }
            runCatching {
                if (netEnabled) {
                    locManager?.requestLocationUpdates(
                        LocationManager.NETWORK_PROVIDER,
                        3000L,
                        5f,
                        nativeListener,
                        Looper.getMainLooper()
                    )
                }
            }

            onDispose {
                runCatching { balancedToken.cancel() }
                runCatching { highAccToken.cancel() }
                runCatching { fusedClient.removeLocationUpdates(fusedCallback) }
                runCatching { locManager?.removeUpdates(nativeListener) }
            }
        }
    }

    // Reverse-geocode readable neighborhood/city label when device location changes significantly
    LaunchedEffect(state.point) {
        val pt = state.point ?: return@LaunchedEffect
        val prev = lastGeocodedPoint
        if (prev != null) {
            val results = FloatArray(1)
            Location.distanceBetween(prev.lat, prev.lng, pt.lat, pt.lng, results)
            if (results[0] < 150f) return@LaunchedEffect
        }
        lastGeocodedPoint = pt
        val resolved = withContext(Dispatchers.IO) {
            resolvePlaceLabel(context, pt.lat, pt.lng)
        }
        if (!resolved.isNullOrBlank()) {
            state = state.copy(placeLabel = resolved)
        }
    }

    val refreshNow: () -> Unit = {
        refreshNonce++
    }
    return state to refreshNow
}

/**
 * Searches real places worldwide using OpenStreetMap Nominatim with Android Geocoder fallback.
 */
suspend fun searchPlacesByQuery(context: Context, query: String): List<PlaceSearchResult> {
    val trimmed = query.trim()
    if (trimmed.length < 2) return emptyList()
    return withContext(Dispatchers.IO) {
        val nominatimResults = queryNominatimSearch(trimmed)
        if (nominatimResults.isNotEmpty()) {
            nominatimResults
        } else {
            queryAndroidGeocoderSearch(context, trimmed)
        }
    }
}

private fun queryNominatimSearch(query: String): List<PlaceSearchResult> {
    var conn: HttpURLConnection? = null
    return try {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = URL("https://nominatim.openstreetmap.org/search?format=json&addressdetails=1&limit=5&q=$encoded")
        conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "KingdomWalker/1.0 (Android; com.aistudio.stepkingdom.rkvmqz)")
            setRequestProperty("Accept", "application/json")
        }
        if (conn.responseCode != HttpURLConnection.HTTP_OK) return emptyList()
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val arr = JSONArray(body)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val lat = obj.optString("lat").toDoubleOrNull() ?: continue
                val lon = obj.optString("lon").toDoubleOrNull() ?: continue
                val displayName = obj.optString("display_name").ifBlank { query }
                val address = obj.optJSONObject("address")
                val shortParts = listOfNotNull(
                    address?.optString("city")?.takeIf { it.isNotBlank() }
                        ?: address?.optString("town")?.takeIf { it.isNotBlank() }
                        ?: address?.optString("village")?.takeIf { it.isNotBlank() }
                        ?: address?.optString("suburb")?.takeIf { it.isNotBlank() },
                    address?.optString("state")?.takeIf { it.isNotBlank() },
                    address?.optString("country")?.takeIf { it.isNotBlank() }
                ).distinct().take(2)
                val shortLabel = shortParts.joinToString(", ").ifBlank {
                    displayName.split(",").take(2).joinToString(",").trim()
                }
                add(PlaceSearchResult(displayName = displayName, shortLabel = shortLabel, lat = lat, lng = lon))
            }
        }
    } catch (_: Exception) {
        emptyList()
    } finally {
        conn?.disconnect()
    }
}

private fun queryAndroidGeocoderSearch(context: Context, query: String): List<PlaceSearchResult> {
    if (!Geocoder.isPresent()) return emptyList()
    return runCatching {
        val geocoder = Geocoder(context, Locale.getDefault())
        @Suppress("DEPRECATION")
        val list = geocoder.getFromLocationName(query, 5).orEmpty()
        list.map { addr ->
            val shortLabel = listOfNotNull(
                addr.locality?.takeIf { it.isNotBlank() },
                addr.adminArea?.takeIf { it.isNotBlank() },
                addr.countryName?.takeIf { it.isNotBlank() }
            ).distinct().take(2).joinToString(", ").ifBlank { query }
            val fullLine = (0..addr.maxAddressLineIndex).mapNotNull { addr.getAddressLine(it) }
                .joinToString(", ")
                .ifBlank { shortLabel }
            PlaceSearchResult(
                displayName = fullLine,
                shortLabel = shortLabel,
                lat = addr.latitude,
                lng = addr.longitude
            )
        }
    }.getOrDefault(emptyList())
}

private fun resolvePlaceLabel(context: Context, lat: Double, lng: Double): String? {
    // 1. Try Android Geocoder first
    if (Geocoder.isPresent()) {
        val androidLabel = runCatching {
            val geocoder = Geocoder(context, Locale.getDefault())
            @Suppress("DEPRECATION")
            val addresses = geocoder.getFromLocation(lat, lng, 1)
            val addr = addresses?.firstOrNull() ?: return@runCatching null
            listOfNotNull(
                addr.subLocality?.takeIf { it.isNotBlank() },
                addr.locality?.takeIf { it.isNotBlank() },
                addr.adminArea?.takeIf { it.isNotBlank() }
            ).distinct().take(2).joinToString(", ").ifBlank { null }
        }.getOrNull()
        if (!androidLabel.isNullOrBlank()) return androidLabel
    }

    // 2. Fallback to OpenStreetMap Nominatim reverse geocoding
    var conn: HttpURLConnection? = null
    return try {
        val url = URL("https://nominatim.openstreetmap.org/reverse?format=json&lat=$lat&lon=$lng&zoom=14&addressdetails=1")
        conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", "KingdomWalker/1.0 (Android; com.aistudio.stepkingdom.rkvmqz)")
            setRequestProperty("Accept", "application/json")
        }
        if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
        val obj = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        val address = obj.optJSONObject("address") ?: return null
        listOfNotNull(
            address.optString("suburb").takeIf { it.isNotBlank() }
                ?: address.optString("neighbourhood").takeIf { it.isNotBlank() },
            address.optString("city").takeIf { it.isNotBlank() }
                ?: address.optString("town").takeIf { it.isNotBlank() }
                ?: address.optString("village").takeIf { it.isNotBlank() },
            address.optString("state").takeIf { it.isNotBlank() }
        ).distinct().take(2).joinToString(", ").ifBlank { null }
    } catch (_: Exception) {
        null
    } finally {
        conn?.disconnect()
    }
}

fun formatLatLngLabel(point: GeoPointData): String {
    val latDir = if (point.lat >= 0) "N" else "S"
    val lngDir = if (point.lng >= 0) "E" else "W"
    return String.format(
        Locale.US,
        "%.4f°%s, %.4f°%s",
        kotlin.math.abs(point.lat),
        latDir,
        kotlin.math.abs(point.lng),
        lngDir
    )
}
