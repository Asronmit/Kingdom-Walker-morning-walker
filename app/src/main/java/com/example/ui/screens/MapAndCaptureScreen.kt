package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.GeoPointData
import com.example.data.model.ProgressionRules
import com.example.data.model.Territory
import com.example.data.model.UserProfile
import com.example.data.remote.LocalPreferences
import com.example.engine.TerritoryCaptureEngine
import com.example.tracking.LiveTrackingSnapshot
import com.example.tracking.PlaceSearchResult
import com.example.tracking.TrackingMode
import com.example.tracking.formatLatLngLabel
import com.example.tracking.hasDeviceLocationPermission
import com.example.tracking.rememberLiveDeviceLocation
import com.example.tracking.searchPlacesByQuery
import kotlinx.coroutines.launch
import com.example.ui.components.ElectricPurpleButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GoldenCrownEmblem
import com.example.ui.map.MapTileCache
import com.example.ui.map.MapTileStyle
import com.example.ui.map.WebMercator
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.TerritoryBlue
import com.example.ui.theme.TerritoryGold
import com.example.ui.theme.TerritoryGreen
import com.example.ui.theme.TerritoryPurple
import com.example.ui.theme.TerritoryRed
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow

@SuppressLint("MissingPermission")
@Composable
fun MapAndCaptureScreen(
    profile: UserProfile,
    currentUserId: String,
    territories: List<Territory>,
    tracking: LiveTrackingSnapshot,
    onStartCapture: () -> Unit,
    onPauseCapture: () -> Unit,
    onResumeCapture: () -> Unit,
    onStopCapture: (GeoPointData?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localPrefs = remember(context) { LocalPreferences(context.applicationContext) }
    val savedMapLocation by localPrefs.savedMapLocation.collectAsStateWithLifecycle(initialValue = null)

    // Default to free keyless Live Street Map (OpenStreetMap / CARTO Voyager) with roads & labels;
    // users can toggle to free Esri World Imagery Satellite anytime via the Layers button.
    var satelliteMode by remember { mutableStateOf(false) }
    var followLiveLocation by remember { mutableStateOf(true) }
    var showSafetyDialog by remember { mutableStateOf(false) }
    var showRulesDialog by remember { mutableStateOf(false) }
    var showSearchLocationDialog by remember { mutableStateOf(false) }
    var zoomLevel by remember { mutableFloatStateOf(16.2f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var pendingStartLive by remember { mutableStateOf(false) }
    var permissionGrantCount by remember { mutableIntStateOf(0) }
    var autoPromptedLocation by remember { mutableStateOf(false) }
    var attemptedProfileGeocode by remember { mutableStateOf(false) }

    val (deviceLocationState, refreshDeviceLocation) = rememberLiveDeviceLocation(
        enabled = tracking.mode != TrackingMode.ACTIVE,
        permissionGrantTrigger = permissionGrantCount
    )

    val locationOnlyPermissions = remember {
        arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
    }

    val requiredCapturePermissions = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val locGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locGranted) {
            permissionGrantCount++
            panOffset = Offset.Zero
            refreshDeviceLocation()
        }
        if (locGranted && pendingStartLive) {
            pendingStartLive = false
            onStartCapture()
        } else {
            pendingStartLive = false
        }
    }

    LaunchedEffect(Unit) {
        MapTileCache.init(context)
        if (!autoPromptedLocation && !context.hasDeviceLocationPermission()) {
            autoPromptedLocation = true
            permissionLauncher.launch(locationOnlyPermissions)
        }
    }

    // If running on an emulator whose virtual GPS is stuck in Mountain View, US, and the user entered
    // their own real city in their profile, geocode it automatically so the map opens near them.
    LaunchedEffect(deviceLocationState.isEmulatorDefaultGps, savedMapLocation, profile.city, profile.country) {
        if (!attemptedProfileGeocode &&
            savedMapLocation == null &&
            (deviceLocationState.isEmulatorDefaultGps || deviceLocationState.point == null)
        ) {
            val cityQuery = listOf(profile.city, profile.state, profile.country)
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals("San Francisco", ignoreCase = true) && !it.equals("California", ignoreCase = true) && !it.equals("United States", ignoreCase = true) }
                .joinToString(", ")
            if (cityQuery.isNotBlank()) {
                attemptedProfileGeocode = true
                val match = searchPlacesByQuery(context, cityQuery).firstOrNull()
                if (match != null) {
                    localPrefs.saveMapLocation(match.lat, match.lng, match.shortLabel)
                }
            }
        }
    }

    fun launchCaptureFlow() {
        followLiveLocation = true
        panOffset = Offset.Zero
        if (context.hasDeviceLocationPermission()) {
            onStartCapture()
        } else {
            pendingStartLive = true
            permissionLauncher.launch(requiredCapturePermissions)
        }
    }

    fun applyZoomChange(newZoom: Float) {
        val clamped = newZoom.coerceIn(4.0f, 19.0f)
        val factor = 2f.pow(clamped - zoomLevel)
        zoomLevel = clamped
        panOffset = if (followLiveLocation) Offset.Zero else Offset(panOffset.x * factor, panOffset.y * factor)
    }

    var sessionPinnedPlace by remember { mutableStateOf<PlaceSearchResult?>(null) }

    LaunchedEffect(tracking.mode) {
        if (tracking.mode == TrackingMode.ACTIVE) {
            sessionPinnedPlace = null
            followLiveLocation = true
            panOffset = Offset.Zero
        }
    }

    // Automatically center the map whenever the device's live location is detected
    LaunchedEffect(deviceLocationState.point) {
        if (deviceLocationState.point != null && sessionPinnedPlace == null && followLiveLocation) {
            panOffset = Offset.Zero
        }
    }

    // Live device location always takes priority automatically unless the user explicitly picked a
    // searched place during the current session (or if the device has no GPS/network fix yet).
    val usingPinnedLocation = sessionPinnedPlace != null ||
        (deviceLocationState.point == null && savedMapLocation != null)

    val activeLivePoint = when {
        tracking.currentLocation != null -> tracking.currentLocation
        sessionPinnedPlace != null -> GeoPointData(sessionPinnedPlace!!.lat, sessionPinnedPlace!!.lng)
        deviceLocationState.point != null -> deviceLocationState.point
        savedMapLocation != null -> savedMapLocation?.toGeoPoint()
        else -> null
    }

    val activePlaceLabel = when {
        sessionPinnedPlace != null -> sessionPinnedPlace?.shortLabel
        !deviceLocationState.placeLabel.isNullOrBlank() -> deviceLocationState.placeLabel
        savedMapLocation != null -> savedMapLocation?.label
        else -> "New Delhi, India"
    }

    val activeAccuracy = if (tracking.mode != TrackingMode.IDLE && tracking.gpsAccuracyMeters > 0f) {
        tracking.gpsAccuracyMeters
    } else if (usingPinnedLocation) {
        0f
    } else {
        deviceLocationState.accuracyMeters
    }

    val mapCenter = activeLivePoint
        ?: territories.firstOrNull { it.ownerId == currentUserId }?.let { GeoPointData(it.centerLat, it.centerLng) }
        ?: TerritoryCaptureEngine.DEFAULT_FALLBACK_CENTER

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightNavy)
    ) {
        TacticalKingdomMapCanvas(
            center = mapCenter,
            zoomLevel = zoomLevel,
            panOffset = panOffset,
            onPanZoom = { panDelta, zoomFactor ->
                val nextZoom = (zoomLevel + (zoomFactor - 1f) * 2.4f).coerceIn(4.0f, 19.0f)
                val scaleRatio = 2f.pow(nextZoom - zoomLevel)
                zoomLevel = nextZoom
                if (panDelta.getDistance() > 2f) {
                    followLiveLocation = false
                }
                panOffset = if (followLiveLocation) {
                    Offset.Zero
                } else {
                    Offset(
                        panOffset.x * scaleRatio + panDelta.x,
                        panOffset.y * scaleRatio + panDelta.y
                    )
                }
            },
            satelliteMode = satelliteMode,
            currentUserId = currentUserId,
            territories = territories,
            tracking = tracking,
            deviceLocation = activeLivePoint,
            deviceAccuracyMeters = activeAccuracy
        )

        // Top Overlay Header
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                cornerRadius = 16.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Walk & Capture", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text(
                            text = when {
                                tracking.mode == TrackingMode.ACTIVE -> "Live GPS • Accuracy ±${activeAccuracy.toInt()}m"
                                usingPinnedLocation && activePlaceLabel != null -> "Location • $activePlaceLabel"
                                activeLivePoint != null -> {
                                    if (!activePlaceLabel.isNullOrBlank()) "Live GPS • $activePlaceLabel"
                                    else "Live GPS • ${formatLatLngLabel(activeLivePoint)}"
                                }
                                !deviceLocationState.hasPermission -> "Tap Allow GPS or Search your city"
                                deviceLocationState.isLocating -> "Finding your live GPS location..."
                                satelliteMode -> "Satellite Map • Ready"
                                else -> "Street Map • Ready"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonCyan
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = { showSearchLocationDialog = true },
                            modifier = Modifier.size(36.dp).testTag("map_search_location_btn")
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = "Search City or Location", tint = RoyalGold)
                        }
                        IconButton(
                            onClick = { showRulesDialog = true },
                            modifier = Modifier.size(36.dp).testTag("map_rules_info_btn")
                        ) {
                            Icon(Icons.Filled.Info, contentDescription = "Capture Rules", tint = Color.White)
                        }
                    }
                }
            }

            // Live Device Location Pill / Permission Prompt Banner
            if (true) {
                when {
                    !deviceLocationState.hasPermission && savedMapLocation == null -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xDD0B1A33),
                            border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { permissionLauncher.launch(locationOnlyPermissions) }
                                .testTag("enable_device_gps_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.MyLocation, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Enable device GPS to show your live location",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                                Text(
                                    text = "Allow GPS",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = RoyalGold
                                )
                            }
                        }
                    }

                    deviceLocationState.locationServicesOff && savedMapLocation == null -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xDD2B1218),
                            border = BorderStroke(1.dp, DangerCrimson.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    runCatching {
                                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                }
                                .testTag("turn_on_gps_settings_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Device GPS is turned off. Tap to enable Location.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "Settings",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = RoyalGold
                                )
                            }
                        }
                    }

                    deviceLocationState.isEmulatorDefaultGps && savedMapLocation == null -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xDD1F1606),
                            border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.8f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showSearchLocationDialog = true }
                                .testTag("emulator_gps_search_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Emulator virtual GPS defaults to USA. Tap to set your real city (e.g. Gangtok).",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFFFE7B0)
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Set City",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = RoyalGold
                                )
                            }
                        }
                    }

                    activeLivePoint != null -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xCC071428),
                            border = BorderStroke(1.dp, if (usingPinnedLocation) RoyalGold.copy(alpha = 0.55f) else NeonCyan.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showSearchLocationDialog = true }
                                .testTag("live_gps_coords_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (usingPinnedLocation) RoyalGold else EmeraldSuccess)
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = buildString {
                                            if (usingPinnedLocation) {
                                                append("Pinned: ${activePlaceLabel ?: formatLatLngLabel(activeLivePoint)}")
                                            } else {
                                                append(activePlaceLabel ?: "Your GPS")
                                                append(" • ")
                                                append(formatLatLngLabel(activeLivePoint))
                                                if (activeAccuracy > 0f) append(" (±${activeAccuracy.toInt()}m)")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFD8ECFF)
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Change",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (usingPinnedLocation) RoyalGold else NeonCyan
                                )
                            }
                        }
                    }
                }
            }

            // Interactive "Kingdoms & Territories on Map" quick-jump bar so users can view their own
            // and every other user's captured territory, name, kingdom name, and covered area on the map
            if (territories.isNotEmpty()) {
                val sortedTerritories = remember(territories, currentUserId) {
                    territories.sortedWith(
                        compareByDescending<Territory> { it.ownerId == currentUserId }
                            .thenByDescending { it.areaSqM }
                    )
                }
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("map_kingdom_territories_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(sortedTerritories, key = { it.id }) { territory ->
                        val isMine = territory.ownerId == currentUserId
                        val ownerName = territory.ownerDisplayName.ifBlank {
                            if (isMine) profile.fullName else territory.kingdomName.substringBefore("'s")
                        }.ifBlank { "Walker" }
                        val kingdomTitle = territory.kingdomName.ifBlank { "$ownerName's Keep" }
                        val areaText = ProgressionRules.formatArea(territory.areaSqM)
                        val chipColor = if (isMine) TerritoryPurple else TerritoryRed

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xDD081529),
                            border = BorderStroke(1.2.dp, chipColor.copy(alpha = 0.85f)),
                            modifier = Modifier
                                .clickable {
                                    val tLat = if (territory.centerLat != 0.0) {
                                        territory.centerLat
                                    } else {
                                        territory.polygonPoints.map { it.lat }.average()
                                    }
                                    val tLng = if (territory.centerLng != 0.0) {
                                        territory.centerLng
                                    } else {
                                        territory.polygonPoints.map { it.lng }.average()
                                    }
                                    sessionPinnedPlace = PlaceSearchResult(
                                        shortLabel = "$ownerName • $kingdomTitle",
                                        displayName = "Area Covered: $areaText",
                                        lat = tLat,
                                        lng = tLng
                                    )
                                    followLiveLocation = true
                                    panOffset = Offset.Zero
                                    zoomLevel = 16.5f
                                }
                                .testTag("map_territory_chip_${territory.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(chipColor)
                                )
                                Text(
                                    text = "${if (isMine) "👑 You" else "⚔️ $ownerName"} • $kingdomTitle ($areaText)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            if (tracking.vehicleSpeedAlert) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DangerCrimson.copy(alpha = 0.9f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Vehicle speed detected! Steps & capture paused until walking pace resumes.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }
        }

        // 3. Right Side Map Controls (Satellite/Normal toggle, Zoom +, Zoom -, Recenter)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MapControlButton(
                icon = Icons.Filled.Layers,
                contentDesc = if (satelliteMode) "Switch to Street Map" else "Switch to Satellite Map",
                tint = if (satelliteMode) RoyalGold else Color.White,
                testTag = "map_layer_toggle_btn"
            ) { satelliteMode = !satelliteMode }
            MapControlButton(Icons.Filled.Add, "Zoom In", Color.White, "map_zoom_in_btn") {
                applyZoomChange(zoomLevel + 0.85f)
            }
            MapControlButton(Icons.Filled.Remove, "Zoom Out", Color.White, "map_zoom_out_btn") {
                applyZoomChange(zoomLevel - 0.85f)
            }
            MapControlButton(
                icon = Icons.Filled.MyLocation,
                contentDesc = "Recenter on Live GPS Location",
                tint = if (followLiveLocation && !usingPinnedLocation) EmeraldSuccess else NeonCyan,
                testTag = "map_recenter_btn"
            ) {
                sessionPinnedPlace = null
                scope.launch {
                    localPrefs.clearSavedMapLocation()
                }
                followLiveLocation = true
                panOffset = Offset.Zero
                zoomLevel = 16.2f
                MapTileCache.retryFailedTiles()
                if (context.hasDeviceLocationPermission()) {
                    refreshDeviceLocation()
                } else {
                    permissionLauncher.launch(locationOnlyPermissions)
                }
            }
        }

        // 4. Center Capture Area Badge when actively walking (matches prototype #5!)
        if (tracking.mode != TrackingMode.IDLE) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 110.dp),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xCC07111F),
                border = BorderStroke(
                    1.5.dp,
                    if (tracking.loopReadyToClose) EmeraldSuccess else RoyalGold.copy(alpha = 0.7f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    GoldenCrownEmblem(modifier = Modifier.size(28.dp))
                    Text(
                        text = if (tracking.loopReadyToClose) "LOOP CLOSED — READY!" else "Capture Area",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (tracking.loopReadyToClose) EmeraldSuccess else Color.White
                    )
                    Text(
                        text = ProgressionRules.formatArea(tracking.estimatedPolygonAreaSqM),
                        style = MaterialTheme.typography.titleLarge,
                        color = RoyalGold
                    )
                    if (!tracking.loopReadyToClose && tracking.routePoints.size >= 3) {
                        Text(
                            text = "${tracking.distanceToStartMeters.toInt()}m to start flag",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonCyan
                        )
                    }
                }
            }
        }

        // 5. Bottom Live Telemetry HUD & Controls matching prototype #5
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Color Legend Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xCC07111F))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MapLegendDot(TerritoryPurple, "Yours")
                MapLegendDot(TerritoryRed, "Rival")
                MapLegendDot(TerritoryBlue, "Allied")
                MapLegendDot(TerritoryGreen, "Open")
                MapLegendDot(TerritoryGold, "Bonus")
            }

            // Metrics Bar — shows live session telemetry while walking, and preserved saved steps & covered area after stopping capture
            val myClaimedTerritories = remember(territories, currentUserId) {
                territories.filter { it.ownerId == currentUserId }
            }
            val savedTotalSteps = remember(profile.todaySteps, profile.totalSteps, myClaimedTerritories) {
                maxOf(profile.todaySteps, profile.totalSteps, myClaimedTerritories.sumOf { it.stepsUsed })
            }
            val savedTotalDistance = remember(profile.todayDistanceMeters, savedTotalSteps, myClaimedTerritories) {
                maxOf(profile.todayDistanceMeters, savedTotalSteps * 0.74, myClaimedTerritories.sumOf { it.distanceMeters })
            }
            val savedTotalArea = remember(profile.totalAreaSqM, myClaimedTerritories) {
                maxOf(profile.totalAreaSqM, myClaimedTerritories.sumOf { it.areaSqM })
            }

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                goldBorder = tracking.loopReadyToClose || (tracking.mode == TrackingMode.IDLE && savedTotalArea > 0.0),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (tracking.mode != TrackingMode.IDLE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        HudMetric(Icons.Filled.DirectionsWalk, RoyalGold, "Steps", "%,d".format(tracking.steps))
                        HudMetric(Icons.Filled.Route, NeonCyan, "Distance", ProgressionRules.formatDistance(tracking.distanceMeters))
                        HudMetric(Icons.Filled.Flag, EmeraldSuccess, "Area", ProgressionRules.formatArea(tracking.estimatedPolygonAreaSqM))
                        HudMetric(Icons.Filled.Timer, Color.White, "Time", ProgressionRules.formatDuration(tracking.durationSeconds))
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        HudMetric(Icons.Filled.DirectionsWalk, RoyalGold, "Saved Steps", "%,d".format(savedTotalSteps))
                        HudMetric(Icons.Filled.Route, NeonCyan, "Distance", ProgressionRules.formatDistance(savedTotalDistance))
                        HudMetric(Icons.Filled.Flag, EmeraldSuccess, "Area Covered", ProgressionRules.formatArea(savedTotalArea))
                    }
                }
            }

            // Action Controls
            if (tracking.mode == TrackingMode.IDLE) {
                ElectricPurpleButton(
                    text = "Start Capture",
                    icon = Icons.Filled.Flag,
                    onClick = {
                        if (profile.safetyWarningsEnabled) {
                            showSafetyDialog = true
                        } else {
                            launchCaptureFlow()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "map_start_capture_btn"
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Pause / Resume circular control
                    Surface(
                        shape = CircleShape,
                        color = Color(0xE6152744),
                        border = BorderStroke(2.dp, Color.White.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .size(62.dp)
                            .clickable {
                                if (tracking.mode == TrackingMode.PAUSED) onResumeCapture() else onPauseCapture()
                            }
                            .testTag("map_pause_resume_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (tracking.mode == TrackingMode.PAUSED) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = if (tracking.mode == TrackingMode.PAUSED) "Resume Walk" else "Pause Walk",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    Spacer(Modifier.width(18.dp))

                    // Stop / Save Capture button
                    Surface(
                        shape = CircleShape,
                        color = if (tracking.loopReadyToClose) EmeraldSuccess else DangerCrimson,
                        border = BorderStroke(2.dp, Color.White),
                        modifier = Modifier
                            .size(62.dp)
                            .clickable { onStopCapture(activeLivePoint ?: mapCenter) }
                            .testTag("map_stop_capture_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (tracking.loopReadyToClose) Icons.Filled.Flag else Icons.Filled.Stop,
                                contentDescription = "Stop & Save Capture",
                                tint = if (tracking.loopReadyToClose) MidnightNavy else Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSafetyDialog) {
        AlertDialog(
            onDismissRequest = { showSafetyDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Walk Safely, Sovereign", color = RoyalGold) },
            text = {
                Text(
                    "Stay alert to traffic, crosswalks, and surroundings. Never trespass on private property or enter unsafe areas to close a territory loop. Your live GPS is never broadcast to other players.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSafetyDialog = false
                        launchCaptureFlow()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy),
                    modifier = Modifier.testTag("confirm_safety_start_btn")
                ) {
                    Text("I Understand — Start")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSafetyDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showRulesDialog) {
        AlertDialog(
            onDismissRequest = { showRulesDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Territory Capture & Anti-Cheat Rules", color = RoyalGold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("• Minimum 200 verified steps & 100m walked", style = MaterialTheme.typography.bodySmall)
                    Text("• Return within 20m of start flag to close loop", style = MaterialTheme.typography.bodySmall)
                    Text("• Minimum enclosed area: 500 m²", style = MaterialTheme.typography.bodySmall)
                    Text("• Self-intersecting or vehicle-speed (>15 km/h) routes are rejected", style = MaterialTheme.typography.bodySmall)
                    Text("• Overlapping rival territory starts a 24h Multiplayer Step Battle!", style = MaterialTheme.typography.bodySmall, color = RoyalGold)
                }
            },
            confirmButton = {
                TextButton(onClick = { showRulesDialog = false }) { Text("Got It", color = RoyalGold) }
            }
        )
    }

    if (showSearchLocationDialog) {
        SearchLocationDialog(
            currentPlaceLabel = activePlaceLabel,
            isEmulatorDefaultGps = deviceLocationState.isEmulatorDefaultGps,
            hasPinnedLocation = usingPinnedLocation,
            onSelectPlace = { place ->
                sessionPinnedPlace = place
                scope.launch {
                    localPrefs.saveMapLocation(place.lat, place.lng, place.shortLabel)
                }
                followLiveLocation = true
                panOffset = Offset.Zero
                zoomLevel = 15.6f
                showSearchLocationDialog = false
            },
            onUseLiveHardwareGps = {
                sessionPinnedPlace = null
                scope.launch {
                    localPrefs.clearSavedMapLocation()
                }
                followLiveLocation = true
                panOffset = Offset.Zero
                zoomLevel = 16.2f
                if (context.hasDeviceLocationPermission()) {
                    refreshDeviceLocation()
                } else {
                    permissionLauncher.launch(locationOnlyPermissions)
                }
                showSearchLocationDialog = false
            },
            onDismiss = { showSearchLocationDialog = false }
        )
    }
}

@Composable
private fun SearchLocationDialog(
    currentPlaceLabel: String?,
    isEmulatorDefaultGps: Boolean,
    hasPinnedLocation: Boolean,
    onSelectPlace: (PlaceSearchResult) -> Unit,
    onUseLiveHardwareGps: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<PlaceSearchResult>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun runSearch(q: String) {
        val trimmed = q.trim()
        if (trimmed.length < 2) {
            errorMsg = "Enter a city, town, or area name (e.g. Gangtok, Sikkim)."
            return
        }
        errorMsg = null
        searching = true
        scope.launch {
            val found = searchPlacesByQuery(context, trimmed)
            searching = false
            results = found
            if (found.isEmpty()) {
                errorMsg = "No matching place found. Try adding your state or country (e.g. Gangtok, Sikkim, India)."
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Set Your Map Location", color = RoyalGold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isEmulatorDefaultGps) {
                        "This emulator's virtual GPS is fixed to California, USA. Search your real city below (e.g. Gangtok, Sikkim, India) to center the map on your area. On a real phone, live GPS locks automatically."
                    } else {
                        "Search any city, neighborhood, or landmark worldwide to center the map, or switch back to live device GPS."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!currentPlaceLabel.isNullOrBlank()) {
                    Text(
                        text = "Current: $currentPlaceLabel",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = NeonCyan
                    )
                }

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; errorMsg = null },
                    label = { Text("City, Town, or Area") },
                    placeholder = { Text("e.g. Gangtok, Sikkim, India") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = RoyalGold,
                        focusedLabelColor = RoyalGold
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_location_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { runSearch(query) },
                        enabled = !searching,
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("search_location_submit_btn")
                    ) {
                        if (searching) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MidnightNavy)
                        } else {
                            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Search")
                        }
                    }

                    if (hasPinnedLocation) {
                        TextButton(
                            onClick = onUseLiveHardwareGps,
                            modifier = Modifier.testTag("use_live_gps_btn")
                        ) {
                            Text("Live GPS", color = NeonCyan)
                        }
                    }
                }

                if (errorMsg != null) {
                    Text(
                        text = errorMsg ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = DangerCrimson
                    )
                }

                results.take(4).forEach { place ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0x440D1E38),
                        border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectPlace(place) }
                            .testTag("search_result_${place.shortLabel}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = place.shortLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                                Text(
                                    text = place.displayName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = RoyalGold) }
        }
    )
}

@Composable
fun TacticalKingdomMapCanvas(
    center: GeoPointData,
    zoomLevel: Float,
    panOffset: Offset,
    onPanZoom: (Offset, Float) -> Unit,
    satelliteMode: Boolean,
    currentUserId: String,
    territories: List<Territory>,
    tracking: LiveTrackingSnapshot,
    modifier: Modifier = Modifier,
    deviceLocation: GeoPointData? = null,
    deviceAccuracyMeters: Float = 0f
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val textMeasurer = rememberTextMeasurer()
    val tileRevisionState = MapTileCache.tileRevision.collectAsStateWithLifecycle()
    val loadedTileCount by MapTileCache.loadedTileCount.collectAsStateWithLifecycle()
    val failedTileCount by MapTileCache.failedTileCount.collectAsStateWithLifecycle()
    val tileStyle = if (satelliteMode) MapTileStyle.SATELLITE else MapTileStyle.STREET
    val bgTop = if (satelliteMode) Color(0xFF0C1819) else Color(0xFF101C2C)
    val bgBottom = if (satelliteMode) Color(0xFF07111A) else Color(0xFF0A1422)

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(bgTop, bgBottom)))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        onPanZoom(pan, zoom)
                    }
                }
        ) {
            // Read tileRevisionState.value in draw phase so every newly fetched tile triggers an immediate redraw
            if (tileRevisionState.value < 0L) return@Canvas

            val tileZoom = zoomLevel.toInt().coerceIn(3, tileStyle.maxNativeZoom)
            val fractionalScale = 2.0.pow(zoomLevel.toDouble() - tileZoom.toDouble())
            val dpiTileScale = (density.toDouble() * 0.85).coerceIn(1.25, 3.0)
            val pxPerWorldUnit = dpiTileScale * fractionalScale

            val (centerWorldX, centerWorldY) = WebMercator.latLngToWorldPx(
                lat = center.lat,
                lng = center.lng,
                zoom = tileZoom.toDouble()
            )

            fun project(p: GeoPointData): Offset {
                val (wx, wy) = WebMercator.latLngToWorldPx(p.lat, p.lng, tileZoom.toDouble())
                val sx = size.width / 2f + ((wx - centerWorldX) * pxPerWorldUnit).toFloat() + panOffset.x
                val sy = size.height / 2f + ((wy - centerWorldY) * pxPerWorldUnit).toFloat() + panOffset.y
                return Offset(sx, sy)
            }

            // 1. Render Real Free Slippy Map Tiles (OpenStreetMap / CARTO Street or Esri Satellite)
            val minWorldX = centerWorldX + (-size.width / 2.0 - panOffset.x) / pxPerWorldUnit
            val maxWorldX = centerWorldX + (size.width / 2.0 - panOffset.x) / pxPerWorldUnit
            val minWorldY = centerWorldY + (-size.height / 2.0 - panOffset.y) / pxPerWorldUnit
            val maxWorldY = centerWorldY + (size.height / 2.0 - panOffset.y) / pxPerWorldUnit

            val maxTileIndex = (1 shl tileZoom) - 1
            val startTileX = floor(minWorldX / WebMercator.TILE_SIZE).toInt()
            val endTileX = floor(maxWorldX / WebMercator.TILE_SIZE).toInt()
            val startTileY = floor(minWorldY / WebMercator.TILE_SIZE).toInt().coerceIn(0, maxTileIndex)
            val endTileY = floor(maxWorldY / WebMercator.TILE_SIZE).toInt().coerceIn(0, maxTileIndex)

            for (ty in startTileY..endTileY) {
                for (tx in startTileX..endTileX) {
                    val leftF = size.width / 2f + ((tx * WebMercator.TILE_SIZE - centerWorldX) * pxPerWorldUnit).toFloat() + panOffset.x
                    val topF = size.height / 2f + ((ty * WebMercator.TILE_SIZE - centerWorldY) * pxPerWorldUnit).toFloat() + panOffset.y
                    val rightF = size.width / 2f + (((tx + 1) * WebMercator.TILE_SIZE - centerWorldX) * pxPerWorldUnit).toFloat() + panOffset.x
                    val bottomF = size.height / 2f + (((ty + 1) * WebMercator.TILE_SIZE - centerWorldY) * pxPerWorldUnit).toFloat() + panOffset.y

                    val dstX = floor(leftF).toInt()
                    val dstY = floor(topF).toInt()
                    val dstW = (ceil(rightF).toInt() - dstX + 1).coerceAtLeast(1)
                    val dstH = (ceil(bottomF).toInt() - dstY + 1).coerceAtLeast(1)

                    val tileBitmap = MapTileCache.getOrRequestTile(context, tileStyle, tileZoom, tx, ty)
                    if (tileBitmap != null) {
                        drawImage(
                            image = tileBitmap,
                            dstOffset = IntOffset(dstX, dstY),
                            dstSize = IntSize(dstW, dstH)
                        )
                    } else {
                        // Draw cached ancestor-zoom tile sub-quadrant while high-res tile streams in
                        val fallback = MapTileCache.getParentFallbackTile(tileStyle, tileZoom, tx, ty)
                        if (fallback != null) {
                            val divisor = 1 shl fallback.levelDiff
                            val mask = divisor - 1
                            val subW = (fallback.bitmap.width / divisor).coerceAtLeast(1)
                            val subH = (fallback.bitmap.height / divisor).coerceAtLeast(1)
                            val srcX = (fallback.wrappedChildX and mask) * subW
                            val srcY = (fallback.childY and mask) * subH
                            drawImage(
                                image = fallback.bitmap,
                                srcOffset = IntOffset(srcX, srcY),
                                srcSize = IntSize(subW, subH),
                                dstOffset = IntOffset(dstX, dstY),
                                dstSize = IntSize(dstW, dstH)
                            )
                        }
                    }
                }
            }

            // Subtle contrast veil so glowing territory polygons & neon routes stay crisp over bright imagery
            drawRect(
                color = if (satelliteMode) Color(0x2607111F) else Color(0x1607111F),
                size = size
            )

            fun drawZonePolygon(
                points: List<GeoPointData>,
                fill: Color,
                stroke: Color,
                titleLabel: String? = null,
                subtitleLabel: String? = null,
                dashed: Boolean = false
            ) {
                if (points.size < 3) return
                val projected = points.map { project(it) }
                val path = Path()
                projected.forEachIndexed { idx, pt ->
                    if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                }
                path.close()
                drawPath(path, color = fill)
                drawPath(path, color = stroke.copy(alpha = 0.42f), style = Stroke(width = 14f))
                drawPath(
                    path,
                    color = stroke,
                    style = Stroke(
                        width = 4.5f,
                        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(16f, 10f)) else null
                    )
                )

                val cx = projected.map { it.x }.average().toFloat()
                val cy = projected.map { it.y }.average().toFloat()
                drawCircle(stroke.copy(alpha = 0.30f), radius = 20f, center = Offset(cx, cy))
                drawCircle(stroke, radius = 8.5f, center = Offset(cx, cy))
                drawCircle(RoyalGold, radius = 3.8f, center = Offset(cx, cy))

                if (!titleLabel.isNullOrBlank() && cx in -160f..(size.width + 160f) && cy in -80f..(size.height + 80f)) {
                    val measuredTitle = textMeasurer.measure(
                        text = titleLabel,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    val measuredSub = if (!subtitleLabel.isNullOrBlank()) {
                        textMeasurer.measure(
                            text = subtitleLabel,
                            style = TextStyle(
                                color = RoyalGold,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        )
                    } else null

                    val padH = 14f
                    val padV = 7f
                    val contentW = maxOf(measuredTitle.size.width, measuredSub?.size?.width ?: 0)
                    val contentH = measuredTitle.size.height + (if (measuredSub != null) measuredSub.size.height + 4 else 0)
                    val pillW = contentW + padH * 2
                    val pillH = contentH + padV * 2
                    val pillLeft = cx - pillW / 2f
                    val pillTop = cy - pillH - 16f
                    drawRoundRect(
                        color = Color(0xE607111F),
                        topLeft = Offset(pillLeft, pillTop),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(14f, 14f)
                    )
                    drawRoundRect(
                        color = stroke.copy(alpha = 0.92f),
                        topLeft = Offset(pillLeft, pillTop),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(14f, 14f),
                        style = Stroke(width = 2.2f)
                    )
                    drawText(
                        textLayoutResult = measuredTitle,
                        topLeft = Offset(pillLeft + (pillW - measuredTitle.size.width) / 2f, pillTop + padV)
                    )
                    if (measuredSub != null) {
                        drawText(
                            textLayoutResult = measuredSub,
                            topLeft = Offset(
                                pillLeft + (pillW - measuredSub.size.width) / 2f,
                                pillTop + padV + measuredTitle.size.height + 4f
                            )
                        )
                    }
                }
            }

            // 2. Draw Real Captured Territories from Cloud Firestore (both Yours and Other Users' Kingdoms)
            territories.forEach { t ->
                val isMine = t.ownerId == currentUserId
                val col = if (isMine) TerritoryPurple else TerritoryRed
                val ownerName = t.ownerDisplayName.ifBlank {
                    t.kingdomName.substringBefore("'s")
                }.ifBlank { "Walker" }
                val kingdomTitle = t.kingdomName.ifBlank { "$ownerName's Keep" }
                val areaFormatted = ProgressionRules.formatArea(t.areaSqM)

                drawZonePolygon(
                    points = t.polygonPoints,
                    fill = col.copy(alpha = 0.36f),
                    stroke = col,
                    titleLabel = "${if (isMine) "👑" else "⚔️"} $ownerName • $kingdomTitle",
                    subtitleLabel = "Area: $areaFormatted • Lv.${t.ownerLevel}"
                )
            }

            // 3. Draw Live Active Walking Route + Preview Covered Territory Polygon Fill
            val route = tracking.routePoints
            val liveAnchor = deviceLocation ?: tracking.currentLocation ?: center
            if (tracking.mode != TrackingMode.IDLE && (route.isNotEmpty() || tracking.steps > 0L || tracking.distanceMeters > 0.0)) {
                val (previewPolyPoints, previewArea) = TerritoryCaptureEngine.buildCapturedPolygonAndArea(
                    points = route,
                    steps = tracking.steps,
                    distanceMeters = tracking.distanceMeters,
                    fallbackCenter = liveAnchor
                )
                if (previewPolyPoints.size >= 3) {
                    drawZonePolygon(
                        points = previewPolyPoints,
                        fill = TerritoryGreen.copy(alpha = 0.28f),
                        stroke = EmeraldSuccess,
                        titleLabel = "Capturing • ${ProgressionRules.formatArea(maxOf(tracking.estimatedPolygonAreaSqM, previewArea))}",
                        subtitleLabel = "${tracking.steps} steps • ${ProgressionRules.formatDistance(tracking.distanceMeters)}",
                        dashed = true
                    )
                }
            }

            if (route.size >= 2) {
                val routePath = Path()
                route.forEachIndexed { idx, p ->
                    val pt = project(p)
                    if (idx == 0) routePath.moveTo(pt.x, pt.y) else routePath.lineTo(pt.x, pt.y)
                }
                drawPath(routePath, color = NeonCyan.copy(alpha = 0.42f), style = Stroke(width = 18f))
                drawPath(routePath, color = NeonCyan, style = Stroke(width = 6.5f))

                route.forEachIndexed { idx, p ->
                    val pt = project(p)
                    if (idx == 0) {
                        drawCircle(RoyalGold.copy(alpha = 0.40f), radius = 22f, center = pt)
                        drawCircle(RoyalGold, radius = 10f, center = pt)
                        drawCircle(MidnightNavy, radius = 4f, center = pt)
                    } else if (idx % 2 == 0) {
                        drawCircle(Color.White, radius = 6f, center = pt)
                        drawCircle(NeonCyan, radius = 3.5f, center = pt)
                    }
                }
            }

            // 5. Live Device GPS Beacon + Pulsing Accuracy Halo + "You" Marker
            val liveLocation = deviceLocation ?: tracking.currentLocation ?: center
            val playerPt = project(liveLocation)
            val hasLiveFix = deviceLocation != null || tracking.currentLocation != null
            val accuracyHaloRadius = when {
                deviceAccuracyMeters > 0f -> (deviceAccuracyMeters * 1.4f).coerceIn(32f, 92f)
                else -> 40f
            }
            // Static translucent GPS accuracy ring (avoids 60-120 FPS full map redraws when idle)
            drawCircle(
                color = Color(0x2200A8FF),
                radius = accuracyHaloRadius,
                center = playerPt
            )
            drawCircle(
                color = NeonCyan.copy(alpha = 0.55f),
                radius = accuracyHaloRadius,
                center = playerPt,
                style = Stroke(width = 2.2f)
            )
            // Outer glow + crisp blue GPS dot
            drawCircle(NeonCyan.copy(alpha = 0.34f), radius = 26f, center = playerPt)
            drawCircle(Color.White, radius = 14f, center = playerPt)
            drawCircle(Color(0xFF0088FF), radius = 9.5f, center = playerPt)

            if (hasLiveFix) {
                val badgeText = if (tracking.mode == TrackingMode.ACTIVE) "Live" else "You"
                val measuredYou = textMeasurer.measure(
                    text = badgeText,
                    style = TextStyle(
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                val pH = 12f
                val pV = 5f
                val bW = measuredYou.size.width + pH * 2
                val bH = measuredYou.size.height + pV * 2
                val bLeft = playerPt.x - bW / 2f
                val bTop = playerPt.y + 18f
                drawRoundRect(
                    color = Color(0xDD07111F),
                    topLeft = Offset(bLeft, bTop),
                    size = Size(bW, bH),
                    cornerRadius = CornerRadius(12f, 12f)
                )
                drawRoundRect(
                    color = NeonCyan,
                    topLeft = Offset(bLeft, bTop),
                    size = Size(bW, bH),
                    cornerRadius = CornerRadius(12f, 12f),
                    style = Stroke(width = 2f)
                )
                drawText(
                    textLayoutResult = measuredYou,
                    topLeft = Offset(bLeft + pH, bTop + pV)
                )
            }
        }

        if (loadedTileCount == 0 && failedTileCount >= 4) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clickable { MapTileCache.retryFailedTiles() }
                    .testTag("map_retry_tiles_pill"),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xDD0B172B),
                border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.65f))
            ) {
                Text(
                    text = "Map tiles offline — Tap to Reload",
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        // Subtle Map Imagery Attribution Badge
        Surface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 10.dp, bottom = 6.dp),
            shape = RoundedCornerShape(8.dp),
            color = Color(0x9907111F)
        ) {
            Text(
                text = tileStyle.attribution,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun MapControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    tint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = Color(0xDD0B172B),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        modifier = Modifier
            .size(44.dp)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDesc, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun MapLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
    }
}

@Composable
private fun HudMetric(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    label: String,
    value: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
        }
    }
}
