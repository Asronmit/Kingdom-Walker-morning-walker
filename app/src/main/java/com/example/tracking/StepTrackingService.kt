package com.example.tracking

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.GeoPointData
import com.example.data.model.ProgressionRules
import com.example.engine.CaptureRulesConfig
import com.example.engine.TerritoryCaptureEngine
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class TrackingMode { IDLE, ACTIVE, PAUSED }

data class LiveTrackingSnapshot(
    val mode: TrackingMode = TrackingMode.IDLE,
    val simulated: Boolean = false,
    val steps: Long = 0L,
    val distanceMeters: Double = 0.0,
    val durationSeconds: Long = 0L,
    val currentSpeedMps: Double = 0.0,
    val maxSpeedMps: Double = 0.0,
    val estimatedCalories: Long = 0L,
    val currentLocation: GeoPointData? = null,
    val routePoints: List<GeoPointData> = emptyList(),
    val distanceToStartMeters: Double = 0.0,
    val estimatedPolygonAreaSqM: Double = 0.0,
    val loopReadyToClose: Boolean = false,
    val gpsAccuracyMeters: Float = 0f,
    val mockLocationDetected: Boolean = false,
    val teleportCount: Int = 0,
    val vehicleSpeedAlert: Boolean = false,
    val stepSensorAvailable: Boolean = false
)

object TrackingSessionBus {
    private val _snapshot = MutableStateFlow(LiveTrackingSnapshot())
    val snapshot: StateFlow<LiveTrackingSnapshot> = _snapshot.asStateFlow()

    fun update(transform: (LiveTrackingSnapshot) -> LiveTrackingSnapshot) {
        _snapshot.update(transform)
    }

    fun reset() {
        _snapshot.value = LiveTrackingSnapshot()
    }
}

class StepTrackingService : Service(), SensorEventListener {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var sensorManager: SensorManager
    private var stepCounterSensor: Sensor? = null
    private var stepDetectorSensor: Sensor? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var timerJob: Job? = null

    private var initialStepCounterBaseline: Float? = null
    private var accumulatedStepsBeforePause: Long = 0L
    private var isPaused = false
    private var lastLocation: Location? = null
    private val rules = CaptureRulesConfig()

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            if (isPaused) return
            for (loc in result.locations) {
                processRealLocation(loc)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        stepCounterSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        stepDetectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startSession()
            ACTION_PAUSE -> pauseSession()
            ACTION_RESUME -> resumeSession()
            ACTION_STOP -> stopSession()
        }
        return START_NOT_STICKY
    }

    private fun startSession() {
        isPaused = false
        initialStepCounterBaseline = null
        accumulatedStepsBeforePause = 0L
        lastLocation = null

        val hasStepSensor = stepCounterSensor != null || stepDetectorSensor != null
        TrackingSessionBus.update {
            LiveTrackingSnapshot(
                mode = TrackingMode.ACTIVE,
                simulated = false,
                stepSensorAvailable = hasStepSensor
            )
        }

        startForeground(NOTIFICATION_ID, buildNotification(TrackingSessionBus.snapshot.value))
        registerStepSensors()
        startLocationUpdates()
        startDurationTimer()
    }

    private fun pauseSession() {
        isPaused = true
        accumulatedStepsBeforePause = TrackingSessionBus.snapshot.value.steps
        initialStepCounterBaseline = null
        // Stop GPS radio, step sensors, and timer completely while paused to save battery
        timerJob?.cancel()
        fusedLocationClient.removeLocationUpdates(locationCallback)
        sensorManager.unregisterListener(this)
        TrackingSessionBus.update { it.copy(mode = TrackingMode.PAUSED) }
        updateNotification(TrackingSessionBus.snapshot.value)
    }

    private fun resumeSession() {
        if (!isPaused) return
        isPaused = false
        TrackingSessionBus.update { it.copy(mode = TrackingMode.ACTIVE) }
        registerStepSensors()
        startLocationUpdates()
        startDurationTimer()
        updateNotification(TrackingSessionBus.snapshot.value)
    }

    private fun stopSession() {
        timerJob?.cancel()
        fusedLocationClient.removeLocationUpdates(locationCallback)
        sensorManager.unregisterListener(this)
        TrackingSessionBus.update { it.copy(mode = TrackingMode.IDLE) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun registerStepSensors() {
        val hasActivityPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
        } else true
        if (!hasActivityPerm) return

        // Use low-power NORMAL rate with 3-second hardware FIFO batching so CPU stays asleep between steps
        val maxReportLatencyUs = 3_000_000
        stepCounterSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, maxReportLatencyUs)
        } ?: stepDetectorSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, maxReportLatencyUs)
        }
    }

    private fun startLocationUpdates() {
        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        // Battery-efficient walking GPS: 5s interval, 3s min interval, 8s hardware batching, 4m displacement filter
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
            .setMinUpdateIntervalMillis(3_000L)
            .setMaxUpdateDelayMillis(8_000L)
            .setMinUpdateDistanceMeters(4.0f)
            .build()
        try {
            fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null && !isPaused) {
                    processRealLocation(loc)
                }
            }
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        } catch (_: SecurityException) {
        }
    }

    private fun startDurationTimer() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            var tickCount = 0
            while (isActive) {
                delay(1000L)
                if (!isPaused) {
                    tickCount++
                    TrackingSessionBus.update { snap ->
                        val nextDur = snap.durationSeconds + 1L
                        snap.copy(durationSeconds = nextDur)
                    }
                    // Throttle SystemUI notification IPC updates to every 10 seconds to save CPU/battery
                    if (tickCount % 10 == 0) {
                        updateNotification(TrackingSessionBus.snapshot.value)
                    }
                }
            }
        }
    }

    private fun processRealLocation(location: Location) {
        if (isHardcodedEmulatorCoordinate(location.latitude, location.longitude)) {
            return
        }
        val newPoint = GeoPointData(location.latitude, location.longitude)
        // Always seed initial point even if accuracy is coarse; only skip noisy updates > 150m accuracy after start
        if (location.hasAccuracy() && location.accuracy > 150f && TrackingSessionBus.snapshot.value.routePoints.isNotEmpty()) {
            TrackingSessionBus.update { snap ->
                snap.copy(
                    gpsAccuracyMeters = location.accuracy,
                    currentLocation = snap.currentLocation ?: newPoint
                )
            }
            return
        }

        val isMock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            location.isMock
        } else {
            @Suppress("DEPRECATION")
            location.isFromMockProvider
        }

        val prev = lastLocation
        var segmentDist = 0.0
        var computedSpeed = if (location.hasSpeed()) location.speed.toDouble() else 0.0
        var isTeleport = false

        if (prev != null) {
            segmentDist = TerritoryCaptureEngine.haversineMeters(
                GeoPointData(prev.latitude, prev.longitude),
                newPoint
            )
            val dtSec = ((location.time - prev.time) / 1000.0).coerceAtLeast(0.5)
            if (computedSpeed <= 0.0) {
                computedSpeed = segmentDist / dtSec
            }
            if (segmentDist > rules.maxTeleportJumpMeters * 2.0 && dtSec < 4.0) {
                isTeleport = true
            }
        }

        val isVehicleSpeed = computedSpeed > rules.maxWalkingSpeedMps * 1.5
        lastLocation = location

        TrackingSessionBus.update { snap ->
            if (isTeleport) {
                return@update snap.copy(
                    teleportCount = snap.teleportCount + 1,
                    gpsAccuracyMeters = location.accuracy,
                    mockLocationDetected = snap.mockLocationDetected || isMock
                )
            }

            val updatedRoute = if (snap.routePoints.isEmpty() || segmentDist >= 2.0) {
                snap.routePoints + newPoint
            } else snap.routePoints

            val newDistance = snap.distanceMeters + if (isVehicleSpeed) 0.0 else segmentDist
            val effectiveSteps = if (!isVehicleSpeed) {
                maxOf(snap.steps, (newDistance / 0.76).toLong())
            } else {
                snap.steps
            }

            val distToStart = if (updatedRoute.size >= 2) {
                TerritoryCaptureEngine.distanceToStartMeters(updatedRoute)
            } else 0.0
            val (_, estArea) = TerritoryCaptureEngine.buildCapturedPolygonAndArea(
                points = updatedRoute,
                steps = effectiveSteps,
                distanceMeters = newDistance,
                fallbackCenter = newPoint
            )
            val readyToClose = effectiveSteps >= 10L || newDistance >= 10.0

            snap.copy(
                steps = effectiveSteps,
                distanceMeters = newDistance,
                currentSpeedMps = computedSpeed,
                maxSpeedMps = maxOf(snap.maxSpeedMps, computedSpeed),
                estimatedCalories = (effectiveSteps * 0.042).toLong(),
                currentLocation = newPoint,
                routePoints = updatedRoute,
                distanceToStartMeters = distToStart,
                estimatedPolygonAreaSqM = estArea,
                loopReadyToClose = readyToClose,
                gpsAccuracyMeters = location.accuracy,
                mockLocationDetected = snap.mockLocationDetected || isMock,
                vehicleSpeedAlert = isVehicleSpeed
            )
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || isPaused) return
        val currentSnap = TrackingSessionBus.snapshot.value
        // Prevent vehicle step inflation
        if (currentSnap.vehicleSpeedAlert) return

        when (event.sensor.type) {
            Sensor.TYPE_STEP_COUNTER -> {
                val totalSinceBoot = event.values.firstOrNull() ?: return
                if (initialStepCounterBaseline == null) {
                    initialStepCounterBaseline = totalSinceBoot
                }
                val sessionDelta = (totalSinceBoot - (initialStepCounterBaseline ?: totalSinceBoot)).toLong().coerceAtLeast(0L)
                val updatedSteps = maxOf(currentSnap.steps, accumulatedStepsBeforePause + sessionDelta)
                val updatedDist = maxOf(currentSnap.distanceMeters, updatedSteps * 0.74)
                val (_, estArea) = TerritoryCaptureEngine.buildCapturedPolygonAndArea(
                    points = currentSnap.routePoints,
                    steps = updatedSteps,
                    distanceMeters = updatedDist,
                    fallbackCenter = currentSnap.currentLocation
                )
                TrackingSessionBus.update { snap ->
                    snap.copy(
                        steps = updatedSteps,
                        distanceMeters = updatedDist,
                        estimatedCalories = (updatedSteps * 0.042).toLong(),
                        estimatedPolygonAreaSqM = estArea,
                        loopReadyToClose = updatedSteps >= 10L || updatedDist >= 10.0,
                        stepSensorAvailable = true
                    )
                }
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                TrackingSessionBus.update { snap ->
                    val nextSteps = snap.steps + 1L
                    val nextDist = maxOf(snap.distanceMeters, nextSteps * 0.74)
                    val (_, estArea) = TerritoryCaptureEngine.buildCapturedPolygonAndArea(
                        points = snap.routePoints,
                        steps = nextSteps,
                        distanceMeters = nextDist,
                        fallbackCenter = snap.currentLocation
                    )
                    snap.copy(
                        steps = nextSteps,
                        distanceMeters = nextDist,
                        estimatedCalories = (nextSteps * 0.042).toLong(),
                        estimatedPolygonAreaSqM = estArea,
                        loopReadyToClose = nextSteps >= 10L || nextDist >= 10.0,
                        stepSensorAvailable = true
                    )
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_tracking),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_tracking_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(snap: LiveTrackingSnapshot): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val statusText = if (snap.mode == TrackingMode.PAUSED) "Paused" else "Capturing Territory"
        val content = "$statusText • ${snap.steps} steps • ${ProgressionRules.formatDistance(snap.distanceMeters)} • ${ProgressionRules.formatDuration(snap.durationSeconds)}"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Step Kingdom — Active Walk")
            .setContentText(content)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotification(snap: LiveTrackingSnapshot) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification(snap))
    }

    override fun onDestroy() {
        super.onDestroy()
        timerJob?.cancel()
        fusedLocationClient.removeLocationUpdates(locationCallback)
        sensorManager.unregisterListener(this)
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "step_kingdom_tracking_channel"
        const val NOTIFICATION_ID = 7041
        const val ACTION_START = "com.example.action.START_TRACKING"
        const val ACTION_PAUSE = "com.example.action.PAUSE_TRACKING"
        const val ACTION_RESUME = "com.example.action.RESUME_TRACKING"
        const val ACTION_STOP = "com.example.action.STOP_TRACKING"

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, StepTrackingService::class.java).apply {
                this.action = action
            }
            if (action == ACTION_START && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
