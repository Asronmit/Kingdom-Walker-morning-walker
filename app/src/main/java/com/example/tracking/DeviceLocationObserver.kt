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
        Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
        Build.FINGERPRINT.contains("sdk", ignoreCase = true) ||
        Build.MODEL.contains("google_sdk", ignoreCase = true) ||
        Build.MODEL.contains("Emulator", ignoreCase = true) ||
        Build.MODEL.contains("Cuttlefish", ignoreCase = true) ||
        Build.MODEL.contains("Android SDK", ignoreCase = true) ||
        Build.MANUFACTURER.contains("Genymotion", ignoreCase = true) ||
        Build.PRODUCT.contains("sdk", ignoreCase = true) ||
        Build.PRODUCT.contains("emulator", ignoreCase = true) ||
        Build.PRODUCT.contains("cf_", ignoreCase = true) ||
        Build.PRODUCT.contains("cuttlefish", ignoreCase = true) ||
        Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
        Build.HARDWARE.contains("goldfish", ignoreCase = true) ||
        Build.HARDWARE.contains("cutf", ignoreCase = true) ||
        Build.HARDWARE.contains("vsoc", ignoreCase = true)
}

/**
 * Detects the Android Emulator's hardcoded Googleplex (Mountain View / San Francisco, California)
 * virtual GPS coordinates so the map never snaps to California for users in India.
 */
fun isHardcodedEmulatorCoordinate(lat: Double, lng: Double): Boolean {
    val distMountainView = FloatArray(1)
    Location.distanceBetween(lat, lng, 37.4219983, -122.084, distMountainView)
    if (distMountainView[0] < 15_000f) return true

    val distSanFrancisco = FloatArray(1)
    Location.distanceBetween(lat, lng, 37.7749, -122.4194, distSanFrancisco)
    return distSanFrancisco[0] < 15_000f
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
    var hasRealHardwareGpsFix by remember { mutableStateOf(false) }

    fun applyLocation(location: Location, isFreshLiveUpdate: Boolean = false) {
        if (location.latitude == 0.0 && location.longitude == 0.0) return

        // Never allow the Android Emulator's hardcoded Mountain View / San Francisco, California
        // virtual GPS coordinate to override the user's map in India.
        if (isHardcodedEmulatorCoordinate(location.latitude, location.longitude)) {
            state = state.copy(
                hasPermission = true,
                isLocating = false,
                locationServicesOff = false,
                isEmulatorDefaultGps = true
            )
            return
        }

        val fixTime = if (location.time > 0L) location.time else System.currentTimeMillis()
        if (!isFreshLiveUpdate && bestFixTimeMillis > 0L && fixTime < bestFixTimeMillis) {
            return
        }
        bestFixTimeMillis = fixTime
        hasRealHardwareGpsFix = true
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
            isEmulatorDefaultGps = false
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
                ).filter { !isHardcodedEmulatorCoordinate(it.latitude, it.longitude) }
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

    // 6. If no real hardware GPS fix has arrived yet (e.g. indoor device before GPS lock or emulator),
    // try network IP geolocation so Indian devices immediately center on their real Indian city.
    LaunchedEffect(enabled, refreshNonce, state.isEmulatorDefaultGps) {
        if (!enabled || hasRealHardwareGpsFix) return@LaunchedEffect
        val netLoc = withContext(Dispatchers.IO) { fetchIndiaAwareNetworkLocation() }
        if (netLoc != null && !hasRealHardwareGpsFix) {
            state = state.copy(
                point = GeoPointData(netLoc.lat, netLoc.lng),
                placeLabel = netLoc.shortLabel,
                isLocating = false
            )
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
 * Fetches approximate device location over the network when hardware GPS has not locked yet.
 * If the device is on an Indian network, returns its real Indian city; if running in a cloud preview
 * container outside India, returns null so the app falls back to the user's Indian profile city / India center.
 */
private fun fetchIndiaAwareNetworkLocation(): PlaceSearchResult? {
    val endpoints = listOf(
        "https://ipwho.is/",
        "https://ipapi.co/json/"
    )
    for (endpoint in endpoints) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(endpoint)
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 3_500
                readTimeout = 3_500
                setRequestProperty("User-Agent", "KingdomWalker/1.0")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) continue
            val obj = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            if (obj.has("success") && !obj.optBoolean("success", true)) continue
            val countryCode = (obj.optString("country_code").ifBlank { obj.optString("country") }).uppercase(Locale.US)
            val lat = obj.optDouble("latitude", Double.NaN)
            val lng = obj.optDouble("longitude", Double.NaN)
            if (lat.isNaN() || lng.isNaN()) continue
            if (isHardcodedEmulatorCoordinate(lat, lng)) continue
            // Only apply network IP geolocation automatically when the network is in India,
            // never when a cloud preview container IP is in the US/California or Europe.
            if (countryCode != "IN") continue
            val city = obj.optString("city").takeIf { it.isNotBlank() }
            val region = obj.optString("region").takeIf { it.isNotBlank() }
            val label = listOfNotNull(city, region, "India").distinct().take(2).joinToString(", ")
            return PlaceSearchResult(
                displayName = listOfNotNull(city, region, "India").joinToString(", "),
                shortLabel = label.ifBlank { "India" },
                lat = lat,
                lng = lng
            )
        } catch (_: Exception) {
            // Try next endpoint
        } finally {
            conn?.disconnect()
        }
    }
    return null
}

private val INDIA_KNOWN_PLACES = listOf(
    PlaceSearchResult("Gangtok, Sikkim, India", "Gangtok, Sikkim", 27.3314, 88.6138),
    PlaceSearchResult("Tadong, Gangtok, Sikkim, India", "Tadong, Gangtok", 27.3132, 88.6000),
    PlaceSearchResult("Ranipool, Gangtok, Sikkim, India", "Ranipool, Gangtok", 27.2942, 88.5896),
    PlaceSearchResult("Namchi, Sikkim, India", "Namchi, Sikkim", 27.1667, 88.3639),
    PlaceSearchResult("Pakyong, Sikkim, India", "Pakyong, Sikkim", 27.2289, 88.6471),
    PlaceSearchResult("Mangan, Sikkim, India", "Mangan, Sikkim", 27.5097, 88.5322),
    PlaceSearchResult("Gyalshing, Sikkim, India", "Gyalshing, Sikkim", 27.2892, 88.2575),
    PlaceSearchResult("Singtam, Sikkim, India", "Singtam, Sikkim", 27.2320, 88.4971),
    PlaceSearchResult("Rangpo, Sikkim, India", "Rangpo, Sikkim", 27.1744, 88.5303),
    PlaceSearchResult("Siliguri, West Bengal, India", "Siliguri, West Bengal", 26.7271, 88.3953),
    PlaceSearchResult("Darjeeling, West Bengal, India", "Darjeeling, West Bengal", 27.0410, 88.2663),
    PlaceSearchResult("Kalimpong, West Bengal, India", "Kalimpong, West Bengal", 27.0594, 88.4695),
    PlaceSearchResult("New Delhi, Delhi, India", "New Delhi, Delhi", 28.6139, 77.2090),
    PlaceSearchResult("Mumbai, Maharashtra, India", "Mumbai, Maharashtra", 19.0760, 72.8777),
    PlaceSearchResult("Bengaluru, Karnataka, India", "Bengaluru, Karnataka", 12.9716, 77.5946),
    PlaceSearchResult("Kolkata, West Bengal, India", "Kolkata, West Bengal", 22.5726, 88.3639),
    PlaceSearchResult("Chennai, Tamil Nadu, India", "Chennai, Tamil Nadu", 13.0827, 80.2707),
    PlaceSearchResult("Hyderabad, Telangana, India", "Hyderabad, Telangana", 17.3850, 78.4867),
    PlaceSearchResult("Pune, Maharashtra, India", "Pune, Maharashtra", 18.5204, 73.8567),
    PlaceSearchResult("Patna, Bihar, India", "Patna, Bihar", 25.5941, 85.1376),
    PlaceSearchResult("Lucknow, Uttar Pradesh, India", "Lucknow, UP", 26.8467, 80.9462),
    PlaceSearchResult("Jaipur, Rajasthan, India", "Jaipur, Rajasthan", 26.9124, 75.7873),
    PlaceSearchResult("Guwahati, Assam, India", "Guwahati, Assam", 26.1445, 91.7362),
    PlaceSearchResult("Ahmedabad, Gujarat, India", "Ahmedabad, Gujarat", 23.0225, 72.5714),
    PlaceSearchResult("Chandigarh, India", "Chandigarh, India", 30.7333, 76.7794),
    PlaceSearchResult("Bhopal, Madhya Pradesh, India", "Bhopal, MP", 23.2599, 77.4126),
    PlaceSearchResult("Ranchi, Jharkhand, India", "Ranchi, Jharkhand", 23.3441, 85.3096),
    PlaceSearchResult("Bhubaneswar, Odisha, India", "Bhubaneswar, Odisha", 20.2961, 85.8245),
    PlaceSearchResult("Dehradun, Uttarakhand, India", "Dehradun, Uttarakhand", 30.3165, 78.0322),
    PlaceSearchResult("Varanasi, Uttar Pradesh, India", "Varanasi, UP", 25.3176, 82.9739)
)

private fun isInsideIndiaBounds(lat: Double, lng: Double): Boolean =
    lat in 6.0..37.6 && lng in 68.0..97.6

/**
 * Searches real places prioritizing India first (Nominatim `countrycodes=in` + built-in Indian cities + Android Geocoder)
 * so Indian city/town/locality searches never jump to Ukraine or California.
 */
suspend fun searchPlacesByQuery(context: Context, query: String): List<PlaceSearchResult> {
    val trimmed = query.trim()
    if (trimmed.length < 2) return emptyList()
    return withContext(Dispatchers.IO) {
        val localMatches = INDIA_KNOWN_PLACES.filter {
            it.displayName.contains(trimmed, ignoreCase = true) ||
                it.shortLabel.contains(trimmed, ignoreCase = true)
        }

        // 1. Search OpenStreetMap Nominatim restricted to India (countrycodes=in) first
        val indiaNominatim = queryNominatimSearch(trimmed, countryCodes = "in")
        if (indiaNominatim.isNotEmpty() || localMatches.isNotEmpty()) {
            return@withContext (indiaNominatim + localMatches)
                .distinctBy { "${(it.lat * 100).toInt()}_${(it.lng * 100).toInt()}" }
                .take(6)
        }

        // 2. Try Android Geocoder with ", India" suffix
        val queryWithIndia = if (trimmed.contains("india", ignoreCase = true)) trimmed else "$trimmed, India"
        val geocoderIndia = queryAndroidGeocoderSearch(context, queryWithIndia)
            .filter { isInsideIndiaBounds(it.lat, it.lng) }
        if (geocoderIndia.isNotEmpty()) {
            return@withContext geocoderIndia.take(6)
        }

        // 3. Fallback to global search only if the user explicitly searched a non-Indian location,
        // still ranking any Indian matches first.
        val globalNominatim = queryNominatimSearch(trimmed, countryCodes = null)
            .sortedByDescending { isInsideIndiaBounds(it.lat, it.lng) }
        if (globalNominatim.isNotEmpty()) {
            globalNominatim.take(6)
        } else {
            queryAndroidGeocoderSearch(context, trimmed)
                .sortedByDescending { isInsideIndiaBounds(it.lat, it.lng) }
                .take(6)
        }
    }
}

private fun queryNominatimSearch(query: String, countryCodes: String? = "in"): List<PlaceSearchResult> {
    var conn: HttpURLConnection? = null
    return try {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val countryParam = if (!countryCodes.isNullOrBlank()) "&countrycodes=$countryCodes" else ""
        val url = URL("https://nominatim.openstreetmap.org/search?format=json&addressdetails=1&accept-language=en&limit=6$countryParam&q=$encoded")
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
                        ?: address?.optString("suburb")?.takeIf { it.isNotBlank() }
                        ?: address?.optString("county")?.takeIf { it.isNotBlank() },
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
        val geocoder = Geocoder(context, Locale("en", "IN"))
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
