package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.toArgb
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.model.DemoZone
import com.example.data.model.GeoPointData
import com.example.data.model.ProgressionRules
import com.example.data.model.Territory
import com.example.data.model.UserProfile
import com.example.data.model.ZoneColorType
import com.example.engine.DemoLoopShape
import com.example.engine.DemoWorldProvider
import com.example.tracking.LiveTrackingSnapshot
import com.example.tracking.TrackingMode
import com.example.ui.components.DemoModeBadge
import com.example.ui.components.ElectricPurpleButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GoldenCrownEmblem
import com.example.ui.map.MapTileCache
import com.example.ui.map.MapTileStyle
import com.example.ui.map.WebMercator
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.DemoAmber
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.TerritoryBlue
import com.example.ui.theme.TerritoryGold
import com.example.ui.theme.TerritoryGreen
import com.example.ui.theme.TerritoryPurple
import com.example.ui.theme.TerritoryRed
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolygonOptions
import com.google.android.gms.maps.model.PolylineOptions
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow

@SuppressLint("MissingPermission")
@Composable
fun MapAndCaptureScreen(
    profile: UserProfile,
    currentUserId: String,
    territories: List<Territory>,
    demoZones: List<DemoZone>,
    tracking: LiveTrackingSnapshot,
    demoModeActive: Boolean,
    selectedDemoShape: DemoLoopShape,
    onToggleDemoMode: (Boolean) -> Unit,
    onSelectDemoShape: (DemoLoopShape) -> Unit,
    onStartCapture: (useDemoMode: Boolean) -> Unit,
    onPauseCapture: () -> Unit,
    onResumeCapture: () -> Unit,
    onStopCapture: () -> Unit,
    onFastForwardDemo: () -> Unit
) {
    val context = LocalContext.current
    val fusedLocationClient = remember(context) {
        LocationServices.getFusedLocationProviderClient(context)
    }

    var satelliteMode by remember { mutableStateOf(true) }
    var showSafetyDialog by remember { mutableStateOf(false) }
    var showRulesDialog by remember { mutableStateOf(false) }
    var zoomLevel by remember { mutableFloatStateOf(16.0f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var pendingStartLive by remember { mutableStateOf(false) }
    var liveDeviceLocation by remember { mutableStateOf<GeoPointData?>(null) }

    val hasValidGoogleMapsKey = remember {
        BuildConfig.MAPS_API_KEY.isNotBlank() &&
            BuildConfig.MAPS_API_KEY != "YOUR_GOOGLE_MAPS_API_KEY" &&
            !BuildConfig.MAPS_API_KEY.contains("MY_")
    }

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshDeviceLocation() {
        if (!hasLocationPermission()) return
        runCatching {
            fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null && loc.latitude != 0.0 && loc.longitude != 0.0) {
                    liveDeviceLocation = GeoPointData(loc.latitude, loc.longitude)
                } else {
                    fusedLocationClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                        .addOnSuccessListener { fresh ->
                            if (fresh != null && fresh.latitude != 0.0 && fresh.longitude != 0.0) {
                                liveDeviceLocation = GeoPointData(fresh.latitude, fresh.longitude)
                            }
                        }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        MapTileCache.init(context)
        refreshDeviceLocation()
    }

    val requiredPermissions = remember {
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
            refreshDeviceLocation()
        }
        if (locGranted && pendingStartLive) {
            pendingStartLive = false
            onStartCapture(false)
        } else {
            pendingStartLive = false
        }
    }

    fun launchCaptureFlow() {
        if (demoModeActive) {
            onStartCapture(true)
            return
        }
        if (hasLocationPermission()) {
            onStartCapture(false)
        } else {
            pendingStartLive = true
            permissionLauncher.launch(requiredPermissions)
        }
    }

    fun applyZoomChange(newZoom: Float) {
        val clamped = newZoom.coerceIn(11.0f, 18.5f)
        val factor = 2f.pow(clamped - zoomLevel)
        zoomLevel = clamped
        panOffset = Offset(panOffset.x * factor, panOffset.y * factor)
    }

    val mapCenter = if (demoModeActive) {
        tracking.currentLocation ?: DemoWorldProvider.DEFAULT_CENTER
    } else {
        tracking.currentLocation
            ?: liveDeviceLocation
            ?: territories.firstOrNull { it.ownerId == currentUserId }?.let { GeoPointData(it.centerLat, it.centerLng) }
            ?: DemoWorldProvider.DEFAULT_CENTER
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightNavy)
    ) {
        // 1. Live Google Maps SDK when MAPS_API_KEY is configured, or Live Multi-Tile Satellite/Street Map Engine
        if (hasValidGoogleMapsKey && !demoModeActive) {
            OfficialGoogleMapsLayer(
                center = mapCenter,
                zoom = zoomLevel,
                satelliteMode = satelliteMode,
                currentUserId = currentUserId,
                territories = territories,
                routePoints = tracking.routePoints
            )
        } else {
            TacticalKingdomMapCanvas(
                center = mapCenter,
                zoomLevel = zoomLevel,
                panOffset = panOffset,
                onPanZoom = { panDelta, zoomFactor ->
                    val nextZoom = (zoomLevel + (zoomFactor - 1f) * 2.4f).coerceIn(11.0f, 18.5f)
                    val scaleRatio = 2f.pow(nextZoom - zoomLevel)
                    zoomLevel = nextZoom
                    panOffset = Offset(
                        panOffset.x * scaleRatio + panDelta.x,
                        panOffset.y * scaleRatio + panDelta.y
                    )
                },
                satelliteMode = satelliteMode,
                currentUserId = currentUserId,
                territories = territories,
                demoZones = if (demoModeActive) demoZones else emptyList(),
                tracking = tracking
            )
        }

        // 2. Top Overlay Header (Walk & Capture + Mode Switch + Info)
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
                                tracking.simulated -> "Demo Simulated Loop Active"
                                tracking.mode == TrackingMode.ACTIVE -> "Live GPS • Accuracy ${tracking.gpsAccuracyMeters.toInt()}m"
                                hasValidGoogleMapsKey && !demoModeActive -> "Google Maps Live • Tap Start Capture"
                                satelliteMode -> "Satellite Map Live • Tap Start Capture"
                                else -> "Street Map Live • Tap Start Capture"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (demoModeActive) DemoAmber else NeonCyan
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (demoModeActive) DemoAmber.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.1f),
                            border = BorderStroke(1.dp, if (demoModeActive) DemoAmber else Color.White.copy(alpha = 0.2f)),
                            modifier = Modifier
                                .clickable { onToggleDemoMode(!demoModeActive) }
                                .testTag("map_demo_toggle_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Science, contentDescription = null, tint = if (demoModeActive) DemoAmber else Color.White, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (demoModeActive) "DEMO" else "LIVE GPS",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (demoModeActive) DemoAmber else Color.White
                                )
                            }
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

            if (demoModeActive) {
                DemoModeBadge(onDisable = { onToggleDemoMode(false) })
                if (tracking.mode == TrackingMode.IDLE) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DemoLoopShape.entries) { shape ->
                            val selected = shape == selectedDemoShape
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) TerritoryPurple.copy(alpha = 0.85f) else Color(0xCC0E1B30),
                                border = BorderStroke(1.dp, if (selected) RoyalGold else Color.White.copy(alpha = 0.22f)),
                                modifier = Modifier
                                    .clickable { onSelectDemoShape(shape) }
                                    .testTag("demo_shape_${shape.name.lowercase()}")
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                                    Text(shape.label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                                    Text(shape.targetAreaLabel, style = MaterialTheme.typography.labelSmall, color = RoyalGold)
                                }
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
            MapControlButton(Icons.Filled.MyLocation, "Recenter Map", NeonCyan, "map_recenter_btn") {
                panOffset = Offset.Zero
                zoomLevel = 16.0f
                MapTileCache.retryFailedTiles()
                if (!demoModeActive) {
                    if (hasLocationPermission()) {
                        refreshDeviceLocation()
                    } else {
                        permissionLauncher.launch(requiredPermissions)
                    }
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

            // Metrics Bar
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                goldBorder = tracking.loopReadyToClose,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    HudMetric(Icons.Filled.DirectionsWalk, RoyalGold, "Steps", "%,d".format(tracking.steps))
                    HudMetric(Icons.Filled.Route, NeonCyan, "Distance", ProgressionRules.formatDistance(tracking.distanceMeters))
                    HudMetric(Icons.Filled.Timer, Color.White, "Time", ProgressionRules.formatDuration(tracking.durationSeconds))
                }
            }

            // Action Controls
            if (tracking.mode == TrackingMode.IDLE) {
                ElectricPurpleButton(
                    text = if (demoModeActive) "Start Simulated Capture" else "Start Capture",
                    icon = Icons.Filled.Flag,
                    onClick = {
                        if (profile.safetyWarningsEnabled && !demoModeActive) {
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

                    // Fast-Forward button ONLY in Demo Mode so testers can close loop quickly
                    if (tracking.simulated && !tracking.loopReadyToClose) {
                        Button(
                            onClick = onFastForwardDemo,
                            colors = ButtonDefaults.buttonColors(containerColor = DemoAmber, contentColor = MidnightNavy),
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.height(50.dp).testTag("demo_complete_loop_btn")
                        ) {
                            Icon(Icons.Filled.FastForward, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Close Demo Loop", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                        }
                        Spacer(Modifier.width(14.dp))
                    }

                    // Stop / Capture circular red/emerald button
                    Surface(
                        shape = CircleShape,
                        color = if (tracking.loopReadyToClose) EmeraldSuccess else DangerCrimson,
                        border = BorderStroke(2.dp, Color.White),
                        modifier = Modifier
                            .size(62.dp)
                            .clickable { onStopCapture() }
                            .testTag("map_stop_capture_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (tracking.loopReadyToClose) Icons.Filled.Flag else Icons.Filled.Stop,
                                contentDescription = "Stop & Evaluate Capture",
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
}

@Composable
private fun OfficialGoogleMapsLayer(
    center: GeoPointData,
    zoom: Float,
    satelliteMode: Boolean,
    currentUserId: String,
    territories: List<Territory>,
    routePoints: List<GeoPointData>
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mapView = remember { MapView(context).apply { onCreate(Bundle()) } }
    var googleMapRef by remember { mutableStateOf<GoogleMap?>(null) }

    DisposableEffect(lifecycleOwner, mapView) {
        val currentState = lifecycleOwner.lifecycle.currentState
        if (currentState.isAtLeast(Lifecycle.State.STARTED)) {
            mapView.onStart()
        }
        if (currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    AndroidView(
        factory = {
            mapView.apply {
                getMapAsync { gMap ->
                    googleMapRef = gMap
                    gMap.uiSettings.isZoomControlsEnabled = false
                    gMap.uiSettings.isCompassEnabled = true
                }
            }
        },
        update = {
            googleMapRef?.let { gMap ->
                gMap.mapType = if (satelliteMode) GoogleMap.MAP_TYPE_SATELLITE else GoogleMap.MAP_TYPE_NORMAL
                gMap.clear()
                territories.forEach { t ->
                    if (t.polygonPoints.size >= 3) {
                        val isOwn = t.ownerId == currentUserId
                        val strokeCol = if (isOwn) TerritoryPurple else TerritoryRed
                        gMap.addPolygon(
                            PolygonOptions()
                                .addAll(t.polygonPoints.map { LatLng(it.lat, it.lng) })
                                .fillColor(strokeCol.copy(alpha = 0.32f).toArgb())
                                .strokeColor(strokeCol.toArgb())
                                .strokeWidth(6f)
                        )
                        gMap.addMarker(
                            MarkerOptions()
                                .position(LatLng(t.centerLat, t.centerLng))
                                .title("${t.kingdomName} (Lv.${t.ownerLevel})")
                                .snippet(ProgressionRules.formatArea(t.areaSqM))
                        )
                    }
                }
                if (routePoints.size >= 2) {
                    gMap.addPolyline(
                        PolylineOptions()
                            .addAll(routePoints.map { LatLng(it.lat, it.lng) })
                            .color(NeonCyan.toArgb())
                            .width(12f)
                    )
                }
                gMap.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(center.lat, center.lng), zoom))
            }
        },
        modifier = Modifier.fillMaxSize()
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
    demoZones: List<DemoZone>,
    tracking: LiveTrackingSnapshot,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val textMeasurer = rememberTextMeasurer()
    val tileRevision by MapTileCache.tileRevision.collectAsStateWithLifecycle()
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
            // Read tileRevision so newly fetched map tiles immediately trigger redraw
            @Suppress("UNUSED_VARIABLE")
            val revisionTrigger = tileRevision

            val tileZoom = zoomLevel.toInt().coerceIn(3, 18)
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

            // 1. Render Real Slippy Map Tiles (Satellite Imagery or Street Map)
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
                        // Draw parent-zoom tile quadrant while high-res tile streams in
                        val parentBitmap = MapTileCache.getParentFallbackTile(tileStyle, tileZoom, tx, ty)
                        if (parentBitmap != null) {
                            val halfW = parentBitmap.width / 2
                            val halfH = parentBitmap.height / 2
                            val wrappedX = WebMercator.wrapTileX(tx, tileZoom)
                            val srcX = if ((wrappedX and 1) == 1) halfW else 0
                            val srcY = if ((ty and 1) == 1) halfH else 0
                            drawImage(
                                image = parentBitmap,
                                srcOffset = IntOffset(srcX, srcY),
                                srcSize = IntSize(halfW.coerceAtLeast(1), halfH.coerceAtLeast(1)),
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
                label: String? = null,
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

                if (!label.isNullOrBlank() && cx in -120f..(size.width + 120f) && cy in -60f..(size.height + 60f)) {
                    val measured = textMeasurer.measure(
                        text = label,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    val padH = 14f
                    val padV = 6f
                    val pillW = measured.size.width + padH * 2
                    val pillH = measured.size.height + padV * 2
                    val pillLeft = cx - pillW / 2f
                    val pillTop = cy - pillH - 16f
                    drawRoundRect(
                        color = Color(0xD907111F),
                        topLeft = Offset(pillLeft, pillTop),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(14f, 14f)
                    )
                    drawRoundRect(
                        color = stroke.copy(alpha = 0.9f),
                        topLeft = Offset(pillLeft, pillTop),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(14f, 14f),
                        style = Stroke(width = 2.2f)
                    )
                    drawText(
                        textLayoutResult = measured,
                        topLeft = Offset(pillLeft + padH, pillTop + padV)
                    )
                }
            }

            // 2. Draw Demo Zones (Rival=Red, Allied=Blue, Available=Green, Bonus=Gold)
            demoZones.forEach { z ->
                val col = when (z.type) {
                    ZoneColorType.OWN -> TerritoryPurple
                    ZoneColorType.RIVAL -> TerritoryRed
                    ZoneColorType.ALLIED -> TerritoryBlue
                    ZoneColorType.AVAILABLE -> TerritoryGreen
                    ZoneColorType.BONUS_GOLD -> TerritoryGold
                }
                val label = if (z.level > 0) "${z.name} • Lv.${z.level}" else z.name
                drawZonePolygon(
                    points = z.polygon,
                    fill = col.copy(alpha = 0.28f),
                    stroke = col,
                    label = label,
                    dashed = z.type == ZoneColorType.AVAILABLE
                )
            }

            // 3. Draw Real Captured Territories
            territories.forEach { t ->
                val col = if (t.ownerId == currentUserId) TerritoryPurple else TerritoryRed
                drawZonePolygon(
                    points = t.polygonPoints,
                    fill = col.copy(alpha = 0.34f),
                    stroke = col,
                    label = "${t.kingdomName} • Lv.${t.ownerLevel}"
                )
            }

            // 4. Draw Live Active Walking Route + Preview Polygon Fill
            val route = tracking.routePoints
            if (route.size >= 2) {
                if (route.size >= 3) {
                    val previewPoly = Path()
                    route.forEachIndexed { idx, p ->
                        val pt = project(p)
                        if (idx == 0) previewPoly.moveTo(pt.x, pt.y) else previewPoly.lineTo(pt.x, pt.y)
                    }
                    previewPoly.close()
                    drawPath(previewPoly, color = TerritoryGreen.copy(alpha = 0.32f))
                }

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

            // 5. Live Player GPS Beacon
            val playerPt = project(tracking.currentLocation ?: center)
            drawCircle(NeonCyan.copy(alpha = 0.28f), radius = 34f, center = playerPt)
            drawCircle(Color.White, radius = 13f, center = playerPt)
            drawCircle(Color(0xFF00A8FF), radius = 8.5f, center = playerPt)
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
