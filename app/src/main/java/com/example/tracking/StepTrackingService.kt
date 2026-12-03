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
        return START_STICKY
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
        TrackingSessionBus.update { it.copy(mode = TrackingMode.PAUSED) }
        updateNotification(TrackingSessionBus.snapshot.value)
    }

    private fun resumeSession() {
        isPaused = false
        TrackingSessionBus.update { it.copy(mode = TrackingMode.ACTIVE) }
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

        stepCounterSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        } ?: stepDetectorSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    private fun startLocationUpdates() {
        val hasFine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2500L)
            .setMinUpdateDistanceMeters(3f)
            .build()
        try {
            fusedLocationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
        } catch (_: SecurityException) {
        }
    }

    private fun startDurationTimer() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                if (!isPaused) {
                    TrackingSessionBus.update { snap ->
                        val nextDur = snap.durationSeconds + 1L
                        snap.copy(durationSeconds = nextDur)
                    }
                    updateNotification(TrackingSessionBus.snapshot.value)
                }
            }
        }
    }

    private fun processRealLocation(location: Location) {
        if (isHardcodedEmulatorCoordinate(location.latitude, location.longitude)) {
            return
        }
        // GPS accuracy filtering (still seed initial map center if no location recorded yet)
        if (location.hasAccuracy() && location.accuracy > rules.maxGpsAccuracyMeters) {
            TrackingSessionBus.update { snap ->
                snap.copy(
                    gpsAccuracyMeters = location.accuracy,
                    currentLocation = snap.currentLocation ?: GeoPointData(location.latitude, location.longitude)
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

        val newPoint = GeoPointData(location.latitude, location.longitude)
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
            if (segmentDist > rules.maxTeleportJumpMeters && dtSec < 5.0) {
                isTeleport = true
            }
        }

        val isVehicleSpeed = computedSpeed > rules.maxWalkingSpeedMps
        lastLocation = location

        TrackingSessionBus.update { snap ->
            if (isTeleport) {
                return@update snap.copy(
                    teleportCount = snap.teleportCount + 1,
                    gpsAccuracyMeters = location.accuracy,
                    mockLocationDetected = snap.mockLocationDetected || isMock
                )
            }

            val updatedRoute = if (snap.routePoints.isEmpty() || segmentDist >= 3.0) {
                snap.routePoints + newPoint
            } else snap.routePoints

            val newDistance = snap.distanceMeters + if (isVehicleSpeed) 0.0 else segmentDist
            // Fallback step estimation ONLY if device lacks hardware step sensor and user is walking (not driving)
            val fallbackSteps = if (!snap.stepSensorAvailable && !isVehicleSpeed && segmentDist >= 2.0) {
                snap.steps + (segmentDist / 0.76).toLong()
            } else snap.steps

            val distToStart = if (updatedRoute.size >= 3) {
                TerritoryCaptureEngine.distanceToStartMeters(updatedRoute)
            } else 0.0
            val estArea = if (updatedRoute.size >= 3) {
                TerritoryCaptureEngine.calculatePolygonAreaSqM(updatedRoute)
            } else 0.0
            val readyToClose = updatedRoute.size >= 4 &&
                newDistance >= rules.minDistanceMeters &&
                fallbackSteps >= rules.minVerifiedSteps &&
                distToStart <= rules.loopClosureRadiusMeters &&
                estArea >= rules.minAreaSqM

            snap.copy(
                steps = fallbackSteps,
                distanceMeters = newDistance,
                currentSpeedMps = computedSpeed,
                maxSpeedMps = maxOf(snap.maxSpeedMps, computedSpeed),
                estimatedCalories = (fallbackSteps * 0.042).toLong(),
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
                val updatedSteps = accumulatedStepsBeforePause + sessionDelta
                TrackingSessionBus.update { snap ->
                    snap.copy(
                        steps = updatedSteps,
                        estimatedCalories = (updatedSteps * 0.042).toLong(),
                        stepSensorAvailable = true
                    )
                }
            }
            Sensor.TYPE_STEP_DETECTOR -> {
                TrackingSessionBus.update { snap ->
                    val nextSteps = snap.steps + 1L
                    snap.copy(
                        steps = nextSteps,
                        estimatedCalories = (nextSteps * 0.042).toLong(),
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
