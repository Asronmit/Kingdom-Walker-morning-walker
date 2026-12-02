package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.Alliance
import com.example.data.model.Battle
import com.example.data.model.DailyChallenge
import com.example.data.model.DemoZone
import com.example.data.model.Friendship
import com.example.data.model.GameNotification
import com.example.data.model.GeoPointData
import com.example.data.model.Kingdom
import com.example.data.model.ProgressionRules
import com.example.data.model.Territory
import com.example.data.model.UiState
import com.example.data.model.UserAchievement
import com.example.data.model.UserProfile
import com.example.data.model.WalkingSession
import com.example.data.remote.LocalStepKingdomBackend
import com.example.data.remote.StepKingdomRepository
import com.example.engine.CaptureValidationResult
import com.example.engine.DemoLoopShape
import com.example.engine.DemoWorldProvider
import com.example.engine.TerritoryCaptureEngine
import com.example.tracking.LiveTrackingSnapshot
import com.example.tracking.StepTrackingService
import com.example.tracking.TrackingMode
import com.example.tracking.TrackingSessionBus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class CaptureCelebrationData(
    val territory: Territory,
    val xpEarned: Long,
    val updatedTotalAreaSqM: Double,
    val simulated: Boolean
)

data class PendingBattlePrompt(
    val territoryId: String,
    val defenderId: String,
    val defenderName: String,
    val defenderKingdomName: String,
    val defenderAvatarId: String,
    val defenderLevel: Long,
    val contestedAreaSqM: Double,
    val simulated: Boolean
)

data class BattleOutcomeModal(
    val victory: Boolean,
    val opponentKingdomName: String,
    val contestedAreaSqM: Double,
    val yourSteps: Long,
    val opponentSteps: Long,
    val xpEarned: Long
)

data class LevelUpModal(
    val newLevel: Int,
    val newRankTitle: String
)

class StepKingdomViewModel(
    private val repository: StepKingdomRepository?,
    val currentUserId: String,
    private val localBackend: LocalStepKingdomBackend? = null
) : ViewModel() {

    val isLocalOfflineMode: Boolean = repository == null

    private fun <T> Flow<T>.toSafeUiState(tag: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Stream error [$tag]", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load $tag"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val profileState: StateFlow<UiState<UserProfile?>> =
        (repository?.observeUserProfile(currentUserId)
            ?: requireNotNull(localBackend).observeUserProfile()).toSafeUiState("profile")

    val territoriesState: StateFlow<UiState<List<Territory>>> =
        (repository?.observeTerritories(currentUserId)
            ?: requireNotNull(localBackend).observeTerritories()).toSafeUiState("territories")

    val kingdomsState: StateFlow<UiState<List<Kingdom>>> =
        (repository?.observePublicKingdoms(currentUserId)
            ?: requireNotNull(localBackend).observePublicKingdoms()).toSafeUiState("kingdoms")

    val battlesState: StateFlow<UiState<List<Battle>>> =
        (repository?.observeBattles(currentUserId)
            ?: requireNotNull(localBackend).observeBattles()).toSafeUiState("battles")

    val sessionsState: StateFlow<UiState<List<WalkingSession>>> =
        (repository?.observeWalkingSessions(currentUserId)
            ?: requireNotNull(localBackend).observeWalkingSessions()).toSafeUiState("sessions")

    val challengesState: StateFlow<UiState<List<DailyChallenge>>> =
        (repository?.observeChallenges(currentUserId)
            ?: requireNotNull(localBackend).observeChallenges()).toSafeUiState("challenges")

    val achievementsState: StateFlow<UiState<List<UserAchievement>>> =
        (repository?.observeAchievements(currentUserId)
            ?: requireNotNull(localBackend).observeAchievements()).toSafeUiState("achievements")

    val notificationsState: StateFlow<UiState<List<GameNotification>>> =
        (repository?.observeNotifications(currentUserId)
            ?: requireNotNull(localBackend).observeNotifications()).toSafeUiState("notifications")

    val friendshipsState: StateFlow<UiState<List<Friendship>>> =
        (repository?.observeFriendships(currentUserId)
            ?: requireNotNull(localBackend).observeFriendships()).toSafeUiState("friendships")

    val alliancesState: StateFlow<UiState<List<Alliance>>> =
        (repository?.observeAlliances(currentUserId)
            ?: requireNotNull(localBackend).observeAlliances()).toSafeUiState("alliances")

    val trackingState: StateFlow<LiveTrackingSnapshot> = TrackingSessionBus.snapshot

    private val _demoModeActive = MutableStateFlow(false)
    val demoModeActive: StateFlow<Boolean> = _demoModeActive.asStateFlow()

    private val _selectedDemoShape = MutableStateFlow(DemoLoopShape.CITADEL_HEX)
    val selectedDemoShape: StateFlow<DemoLoopShape> = _selectedDemoShape.asStateFlow()

    private val _demoZones = MutableStateFlow(DemoWorldProvider.generateDemoZones())
    val demoZones: StateFlow<List<DemoZone>> = _demoZones.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _captureCelebration = MutableStateFlow<CaptureCelebrationData?>(null)
    val captureCelebration: StateFlow<CaptureCelebrationData?> = _captureCelebration.asStateFlow()

    private val _pendingBattlePrompt = MutableStateFlow<PendingBattlePrompt?>(null)
    val pendingBattlePrompt: StateFlow<PendingBattlePrompt?> = _pendingBattlePrompt.asStateFlow()

    private val _battleOutcomeModal = MutableStateFlow<BattleOutcomeModal?>(null)
    val battleOutcomeModal: StateFlow<BattleOutcomeModal?> = _battleOutcomeModal.asStateFlow()

    private val _levelUpModal = MutableStateFlow<LevelUpModal?>(null)
    val levelUpModal: StateFlow<LevelUpModal?> = _levelUpModal.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private var demoWalkJob: Job? = null
    private var demoRouteWaypoints: List<GeoPointData> = emptyList()
    private var demoWaypointIndex = 0

    fun currentProfile(): UserProfile? = (profileState.value as? UiState.Success)?.data

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun dismissCaptureCelebration() {
        _captureCelebration.value = null
    }

    fun dismissPendingBattlePrompt() {
        _pendingBattlePrompt.value = null
    }

    fun dismissBattleOutcomeModal() {
        _battleOutcomeModal.value = null
    }

    fun dismissLevelUpModal() {
        _levelUpModal.value = null
    }

    fun setDemoLoopShape(shape: DemoLoopShape) {
        _selectedDemoShape.value = shape
    }

    fun toggleDemoMode(enabled: Boolean) {
        _demoModeActive.value = enabled
        viewModelScope.launch {
            val profile = currentProfile()
            if (profile != null) {
                repository?.updateUserSettings(demoModeEnabled = enabled)
                    ?: localBackend?.updateUserSettings(profile, demoModeEnabled = enabled)
            }
        }
        if (enabled) {
            _snackbarMessage.value = "Demo Mode enabled — simulated GPS routes, sample kingdoms & test battles active."
        } else {
            demoWalkJob?.cancel()
            if (trackingState.value.simulated) {
                TrackingSessionBus.reset()
            }
            _snackbarMessage.value = "Switched to Live GPS & Hardware Step Sensor Mode."
        }
    }

    fun createProfileAndKingdom(
        fullName: String,
        kingdomName: String,
        email: String?,
        phoneNumber: String?,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        city: String,
        state: String,
        country: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository?.createInitialProfileAndKingdom(
                fullName = fullName,
                kingdomName = kingdomName,
                email = email,
                phoneNumber = phoneNumber,
                avatarId = avatarId,
                bannerColor = bannerColor,
                bannerEmblem = bannerEmblem,
                country = country,
                state = state,
                city = city
            ) ?: localBackend?.createInitialProfileAndKingdom(
                fullName = fullName,
                kingdomName = kingdomName,
                phoneNumber = phoneNumber,
                avatarId = avatarId,
                bannerColor = bannerColor,
                bannerEmblem = bannerEmblem,
                country = country,
                state = state,
                city = city
            ) ?: Result.failure(IllegalStateException("Backend unavailable"))
            _isBusy.value = false
            result.onFailure { _snackbarMessage.value = it.message ?: "Could not create kingdom." }
        }
    }

    fun updateProfile(
        fullName: String,
        kingdomName: String,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        city: String,
        state: String,
        country: String
    ) {
        val current = currentProfile() ?: return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository?.updateProfileAndKingdom(
                fullName, kingdomName, avatarId, bannerColor, bannerEmblem, city, state, country
            ) ?: localBackend?.updateProfileAndKingdom(
                current, fullName, kingdomName, avatarId, bannerColor, bannerEmblem, city, state, country
            ) ?: Result.failure(IllegalStateException("Backend unavailable"))
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.value = "Kingdom decree updated!" }
                .onFailure { _snackbarMessage.value = it.message ?: "Update failed." }
        }
    }

    fun updateSettings(
        hideHomeZone: Boolean? = null,
        safetyWarningsEnabled: Boolean? = null,
        notificationsEnabled: Boolean? = null,
        darkModeEnabled: Boolean? = null
    ) {
        val current = currentProfile() ?: return
        viewModelScope.launch {
            val res = repository?.updateUserSettings(
                hideHomeZone = hideHomeZone,
                safetyWarningsEnabled = safetyWarningsEnabled,
                notificationsEnabled = notificationsEnabled,
                darkModeEnabled = darkModeEnabled
            ) ?: localBackend?.updateUserSettings(
                current = current,
                hideHomeZone = hideHomeZone,
                safetyWarningsEnabled = safetyWarningsEnabled,
                notificationsEnabled = notificationsEnabled,
                darkModeEnabled = darkModeEnabled
            ) ?: Result.failure(IllegalStateException("Backend unavailable"))
            res.onFailure { _snackbarMessage.value = it.message ?: "Could not save setting." }
        }
    }

    // --- WALKING & TERRITORY CAPTURE CONTROLS ---

    fun startCaptureSession(context: Context, useDemoMode: Boolean) {
        if (useDemoMode) {
            _demoModeActive.value = true
            startSimulatedDemoWalk()
        } else {
            demoWalkJob?.cancel()
            StepTrackingService.sendAction(context, StepTrackingService.ACTION_START)
        }
    }

    fun pauseCaptureSession(context: Context) {
        if (trackingState.value.simulated) {
            TrackingSessionBus.update { it.copy(mode = TrackingMode.PAUSED) }
        } else {
            StepTrackingService.sendAction(context, StepTrackingService.ACTION_PAUSE)
        }
    }

    fun resumeCaptureSession(context: Context) {
        if (trackingState.value.simulated) {
            TrackingSessionBus.update { it.copy(mode = TrackingMode.ACTIVE) }
        } else {
            StepTrackingService.sendAction(context, StepTrackingService.ACTION_RESUME)
        }
    }

    fun stopAndEvaluateCapture(context: Context) {
        val snap = trackingState.value
        val profile = currentProfile()
        if (snap.simulated) {
            demoWalkJob?.cancel()
        } else {
            StepTrackingService.sendAction(context, StepTrackingService.ACTION_STOP)
        }

        if (profile == null) {
            TrackingSessionBus.reset()
            return
        }

        val existingTerritories = (territoriesState.value as? UiState.Success)?.data.orEmpty()
        val validation = TerritoryCaptureEngine.validateCapture(
            points = snap.routePoints,
            steps = snap.steps,
            distanceMeters = snap.distanceMeters,
            maxSpeedMps = snap.maxSpeedMps,
            mockDetected = snap.mockLocationDetected,
            teleportCount = snap.teleportCount,
            simulated = snap.simulated,
            currentUserId = currentUserId,
            existingTerritories = existingTerritories,
            demoZones = if (snap.simulated) _demoZones.value else emptyList()
        )

        when (validation) {
            is CaptureValidationResult.ValidCapture -> {
                val rival = validation.overlappingRivalTerritory
                val demoRival = validation.overlappingDemoZone
                if (rival != null) {
                    _pendingBattlePrompt.value = PendingBattlePrompt(
                        territoryId = rival.id,
                        defenderId = rival.ownerId,
                        defenderName = rival.kingdomName,
                        defenderKingdomName = rival.kingdomName,
                        defenderAvatarId = "crimson_lord",
                        defenderLevel = rival.ownerLevel,
                        contestedAreaSqM = validation.areaSqM,
                        simulated = snap.simulated
                    )
                    TrackingSessionBus.reset()
                } else if (demoRival != null) {
                    _pendingBattlePrompt.value = PendingBattlePrompt(
                        territoryId = demoRival.id,
                        defenderId = "demo_rival_uid",
                        defenderName = demoRival.ownerName,
                        defenderKingdomName = demoRival.name,
                        defenderAvatarId = "crimson_lord",
                        defenderLevel = demoRival.level.toLong(),
                        contestedAreaSqM = validation.areaSqM,
                        simulated = true
                    )
                    TrackingSessionBus.reset()
                } else {
                    commitTerritoryCapture(profile, snap, validation)
                }
            }

            is CaptureValidationResult.InvalidRoute -> {
                // Save as free walk session if meaningful steps were taken
                if (snap.steps >= 20L) {
                    viewModelScope.launch {
                        val avgSpeed = if (snap.durationSeconds > 0) snap.distanceMeters / snap.durationSeconds else 0.0
                        repository?.recordFreeWalkSession(
                            profile = profile,
                            steps = snap.steps,
                            distanceMeters = snap.distanceMeters,
                            durationSeconds = snap.durationSeconds,
                            calories = snap.estimatedCalories,
                            avgSpeedMps = avgSpeed,
                            maxSpeedMps = snap.maxSpeedMps,
                            route = snap.routePoints,
                            antiCheatStatus = validation.antiCheat.status,
                            simulated = snap.simulated
                        ) ?: localBackend?.recordFreeWalkSession(
                            profile = profile,
                            steps = snap.steps,
                            distanceMeters = snap.distanceMeters,
                            durationSeconds = snap.durationSeconds,
                            calories = snap.estimatedCalories,
                            avgSpeedMps = avgSpeed,
                            maxSpeedMps = snap.maxSpeedMps,
                            route = snap.routePoints,
                            antiCheatStatus = validation.antiCheat.status,
                            simulated = snap.simulated
                        )
                    }
                }
                _snackbarMessage.value = validation.reason
                TrackingSessionBus.reset()
            }
        }
    }

    private fun commitTerritoryCapture(
        profile: UserProfile,
        snap: LiveTrackingSnapshot,
        valid: CaptureValidationResult.ValidCapture
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val oldLevel = profile.level.toInt()
            val avgSpeed = if (snap.durationSeconds > 0) snap.distanceMeters / snap.durationSeconds else 1.4
            val challenges = (challengesState.value as? UiState.Success)?.data.orEmpty()
            val achievements = (achievementsState.value as? UiState.Success)?.data.orEmpty()

            val result = repository?.recordTerritoryCapture(
                profile = profile,
                steps = snap.steps,
                distanceMeters = snap.distanceMeters,
                durationSeconds = snap.durationSeconds,
                calories = snap.estimatedCalories,
                avgSpeedMps = avgSpeed,
                maxSpeedMps = snap.maxSpeedMps,
                areaSqM = valid.areaSqM,
                polygon = valid.polygon,
                antiCheatStatus = valid.antiCheat.status,
                simulated = snap.simulated,
                achievements = achievements,
                challenges = challenges
            ) ?: localBackend?.recordTerritoryCapture(
                profile = profile,
                steps = snap.steps,
                distanceMeters = snap.distanceMeters,
                durationSeconds = snap.durationSeconds,
                calories = snap.estimatedCalories,
                avgSpeedMps = avgSpeed,
                maxSpeedMps = snap.maxSpeedMps,
                areaSqM = valid.areaSqM,
                polygon = valid.polygon,
                antiCheatStatus = valid.antiCheat.status,
                simulated = snap.simulated
            ) ?: Result.failure(IllegalStateException("Backend unavailable"))
            _isBusy.value = false
            TrackingSessionBus.reset()

            result.onSuccess { (territory, xpEarned) ->
                val newLevel = ProgressionRules.levelForXp(profile.xp + xpEarned)
                _captureCelebration.value = CaptureCelebrationData(
                    territory = territory,
                    xpEarned = xpEarned,
                    updatedTotalAreaSqM = profile.totalAreaSqM + valid.areaSqM,
                    simulated = snap.simulated
                )
                if (newLevel > oldLevel) {
                    _levelUpModal.value = LevelUpModal(
                        newLevel = newLevel,
                        newRankTitle = ProgressionRules.rankForLevel(newLevel)
                    )
                }
                // Sync steps into any active battle automatically
                syncStepsIntoActiveBattles(snap.steps)
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Failed to save captured territory."
            }
        }
    }

    private fun startSimulatedDemoWalk() {
        demoWalkJob?.cancel()
        val anchor = trackingState.value.currentLocation ?: DemoWorldProvider.DEFAULT_CENTER
        demoRouteWaypoints = DemoWorldProvider.generateSimulatedRoute(anchor, _selectedDemoShape.value)
        demoWaypointIndex = 1

        TrackingSessionBus.update {
            LiveTrackingSnapshot(
                mode = TrackingMode.ACTIVE,
                simulated = true,
                steps = 45L,
                distanceMeters = 32.0,
                durationSeconds = 18L,
                currentSpeedMps = 1.45,
                maxSpeedMps = 1.65,
                estimatedCalories = 2L,
                currentLocation = demoRouteWaypoints.first(),
                routePoints = listOf(demoRouteWaypoints.first()),
                gpsAccuracyMeters = 4.2f,
                stepSensorAvailable = true
            )
        }

        demoWalkJob = viewModelScope.launch {
            while (isActive && demoWaypointIndex < demoRouteWaypoints.size) {
                delay(750L)
                if (trackingState.value.mode == TrackingMode.PAUSED) continue
                val nextPoint = demoRouteWaypoints[demoWaypointIndex]
                demoWaypointIndex++

                TrackingSessionBus.update { snap ->
                    val prev = snap.routePoints.lastOrNull() ?: nextPoint
                    val segDist = TerritoryCaptureEngine.haversineMeters(prev, nextPoint)
                    val newRoute = snap.routePoints + nextPoint
                    val totalDist = snap.distanceMeters + segDist
                    val stepDelta = (segDist / 0.72).toLong().coerceAtLeast(35L)
                    val newSteps = snap.steps + stepDelta
                    val distToStart = TerritoryCaptureEngine.distanceToStartMeters(newRoute)
                    val areaSqM = TerritoryCaptureEngine.calculatePolygonAreaSqM(newRoute)
                    val ready = demoWaypointIndex >= demoRouteWaypoints.size || (
                        newRoute.size >= 4 && distToStart <= 20.0 && newSteps >= 200L && areaSqM >= 500.0
                    )
                    snap.copy(
                        steps = newSteps,
                        distanceMeters = totalDist,
                        durationSeconds = snap.durationSeconds + 22L,
                        currentSpeedMps = 1.48,
                        maxSpeedMps = 1.72,
                        estimatedCalories = (newSteps * 0.042).toLong(),
                        currentLocation = nextPoint,
                        routePoints = newRoute,
                        distanceToStartMeters = distToStart,
                        estimatedPolygonAreaSqM = areaSqM,
                        loopReadyToClose = ready
                    )
                }
            }
        }
    }

    fun fastForwardDemoLoop() {
        val snap = trackingState.value
        if (!snap.simulated || demoRouteWaypoints.isEmpty()) return
        demoWalkJob?.cancel()
        val totalDist = TerritoryCaptureEngine.totalPathDistanceMeters(demoRouteWaypoints)
        val totalSteps = (totalDist / 0.72).toLong().coerceAtLeast(1240L)
        val areaSqM = TerritoryCaptureEngine.calculatePolygonAreaSqM(demoRouteWaypoints.dropLast(1))
        TrackingSessionBus.update {
            it.copy(
                mode = TrackingMode.ACTIVE,
                simulated = true,
                steps = totalSteps,
                distanceMeters = totalDist,
                durationSeconds = (totalSteps / 1.8).toLong(),
                currentSpeedMps = 1.45,
                maxSpeedMps = 1.75,
                estimatedCalories = (totalSteps * 0.042).toLong(),
                currentLocation = demoRouteWaypoints.last(),
                routePoints = demoRouteWaypoints,
                distanceToStartMeters = 0.0,
                estimatedPolygonAreaSqM = areaSqM,
                loopReadyToClose = true
            )
        }
    }

    // --- BATTLE ACTIONS ---

    fun launchPendingBattle() {
        val prompt = _pendingBattlePrompt.value ?: return
        val profile = currentProfile() ?: return
        _pendingBattlePrompt.value = null
        viewModelScope.launch {
            _isBusy.value = true
            val initialOpponentSteps = if (prompt.simulated) 2450L else 0L
            val res = repository?.initiateBattle(
                attacker = profile,
                defenderId = prompt.defenderId,
                defenderName = prompt.defenderName,
                defenderKingdomName = prompt.defenderKingdomName,
                defenderAvatarId = prompt.defenderAvatarId,
                defenderLevel = prompt.defenderLevel,
                territoryId = prompt.territoryId,
                contestedAreaSqM = prompt.contestedAreaSqM,
                startImmediately = true,
                simulated = prompt.simulated,
                initialDefenderSteps = initialOpponentSteps
            ) ?: localBackend?.initiateBattle(
                attacker = profile,
                defenderId = prompt.defenderId,
                defenderName = prompt.defenderName,
                defenderKingdomName = prompt.defenderKingdomName,
                defenderAvatarId = prompt.defenderAvatarId,
                defenderLevel = prompt.defenderLevel,
                territoryId = prompt.territoryId,
                contestedAreaSqM = prompt.contestedAreaSqM,
                startImmediately = true,
                simulated = prompt.simulated,
                initialDefenderSteps = initialOpponentSteps
            ) ?: Result.failure(IllegalStateException("Backend unavailable"))
            _isBusy.value = false
            res.onSuccess {
                _snackbarMessage.value = "Battle started vs ${prompt.defenderKingdomName}! Walk more steps in 24h to win."
            }.onFailure {
                _snackbarMessage.value = it.message ?: "Failed to declare battle."
            }
        }
    }

    fun challengeKingdomToBattle(target: Kingdom, simulated: Boolean) {
        val profile = currentProfile() ?: return
        _pendingBattlePrompt.value = PendingBattlePrompt(
            territoryId = "border_${target.ownerId.take(16)}",
            defenderId = target.ownerId,
            defenderName = target.ownerDisplayName,
            defenderKingdomName = target.kingdomName,
            defenderAvatarId = target.avatarId,
            defenderLevel = target.level,
            contestedAreaSqM = (target.totalAreaSqM * 0.15).coerceIn(18_500.0, 420_000.0),
            simulated = simulated
        )
    }

    fun respondToBattle(battleId: String, accept: Boolean) {
        viewModelScope.launch {
            val res = repository?.respondToBattle(battleId, accept)
                ?: localBackend?.respondToBattle(battleId, accept)
                ?: Result.failure(IllegalStateException("Backend unavailable"))
            res.onSuccess {
                _snackbarMessage.value = if (accept) "Battle accepted! Start walking!" else "Challenge declined."
            }.onFailure { _snackbarMessage.value = it.message ?: "Failed to respond to battle." }
        }
    }

    fun addDemoBattleSteps(battle: Battle, stepsToAdd: Long = 850L) {
        viewModelScope.launch {
            val res = repository?.syncBattleSteps(battle, stepsToAdd)
                ?: localBackend?.syncBattleSteps(battle, stepsToAdd)
                ?: Result.failure(IllegalStateException("Backend unavailable"))
            res.onSuccess {
                _snackbarMessage.value = "+$stepsToAdd Demo steps synced to battle!"
            }.onFailure { _snackbarMessage.value = it.message ?: "Could not sync battle steps." }
        }
    }

    fun concludeBattleNow(battle: Battle) {
        val profile = currentProfile() ?: return
        val achievements = (achievementsState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository?.concludeBattle(
                profile = profile,
                battle = battle,
                finalAttackerSteps = battle.attackerSteps,
                finalDefenderSteps = battle.defenderSteps,
                achievements = achievements
            ) ?: localBackend?.concludeBattle(profile, battle)
                ?: Result.failure(IllegalStateException("Backend unavailable"))
            _isBusy.value = false
            res.onSuccess { won ->
                val isAttacker = battle.attackerId == currentUserId
                _battleOutcomeModal.value = BattleOutcomeModal(
                    victory = won,
                    opponentKingdomName = if (isAttacker) battle.defenderKingdomName else battle.attackerKingdomName,
                    contestedAreaSqM = battle.contestedAreaSqM,
                    yourSteps = if (isAttacker) battle.attackerSteps else battle.defenderSteps,
                    opponentSteps = if (isAttacker) battle.defenderSteps else battle.attackerSteps,
                    xpEarned = if (won) 650L else 150L
                )
            }.onFailure {
                _snackbarMessage.value = it.message ?: "Could not conclude battle."
            }
        }
    }

    private fun syncStepsIntoActiveBattles(steps: Long) {
        val battles = (battlesState.value as? UiState.Success)?.data.orEmpty()
        battles.filter { it.status == "ACTIVE" }.forEach { battle ->
            viewModelScope.launch {
                repository?.syncBattleSteps(battle, steps)
                    ?: localBackend?.syncBattleSteps(battle, steps)
            }
        }
    }

    // --- REWARDS, CHALLENGES, SOCIAL & NOTIFICATIONS ---

    fun claimDailyReward() {
        val profile = currentProfile() ?: return
        val todayEpoch = System.currentTimeMillis() / 86_400_000L
        if (profile.lastDailyRewardEpochDay == todayEpoch) {
            _snackbarMessage.value = "Today's royal tribute is already claimed!"
            return
        }
        val nextDay = ((profile.lastDailyRewardDay % 7L) + 1L).toInt()
        viewModelScope.launch {
            val oldLevel = profile.level.toInt()
            val res = repository?.claimDailyLoginReward(profile, nextDay, todayEpoch)
                ?: localBackend?.claimDailyLoginReward(profile, nextDay, todayEpoch)
                ?: Result.failure(IllegalStateException("Backend unavailable"))
            res.onSuccess { (xp, coins) ->
                _snackbarMessage.value = "Day $nextDay Tribute Claimed: +$xp XP & +$coins Gold!"
                val newLevel = ProgressionRules.levelForXp(profile.xp + xp)
                if (newLevel > oldLevel) {
                    _levelUpModal.value = LevelUpModal(newLevel, ProgressionRules.rankForLevel(newLevel))
                }
            }.onFailure { _snackbarMessage.value = it.message ?: "Could not claim reward." }
        }
    }

    fun claimChallenge(challenge: DailyChallenge) {
        val profile = currentProfile() ?: return
        viewModelScope.launch {
            val oldLevel = profile.level.toInt()
            val res = repository?.claimChallengeReward(profile, challenge)
                ?: localBackend?.claimChallengeReward(profile, challenge)
                ?: Result.failure(IllegalStateException("Backend unavailable"))
            res.onSuccess {
                _snackbarMessage.value = "Quest Reward Claimed: +${challenge.rewardXp} XP & +${challenge.rewardCoins} Gold!"
                val newLevel = ProgressionRules.levelForXp(profile.xp + challenge.rewardXp)
                if (newLevel > oldLevel) {
                    _levelUpModal.value = LevelUpModal(newLevel, ProgressionRules.rankForLevel(newLevel))
                }
            }.onFailure { _snackbarMessage.value = it.message ?: "Could not claim quest." }
        }
    }

    fun sendFriendRequest(target: Kingdom) {
        val profile = currentProfile() ?: return
        viewModelScope.launch {
            val res = repository?.sendFriendRequest(profile, target)
                ?: localBackend?.sendFriendRequest(profile, target)
                ?: Result.failure(IllegalStateException("Backend unavailable"))
            res.onSuccess { _snackbarMessage.value = "Friend request sent to ${target.kingdomName}!" }
                .onFailure { _snackbarMessage.value = it.message ?: "Could not send request." }
        }
    }

    fun respondToFriendRequest(friendshipId: String, accept: Boolean) {
        viewModelScope.launch {
            val res = repository?.respondToFriendRequest(friendshipId, accept)
                ?: localBackend?.respondToFriendRequest(friendshipId, accept)
                ?: Result.failure(IllegalStateException("Backend unavailable"))
            res.onSuccess {
                _snackbarMessage.value = if (accept) "Alliance of friendship forged!" else "Request declined."
            }.onFailure { _snackbarMessage.value = it.message ?: "Failed to respond." }
        }
    }

    fun createAlliance(name: String, tag: String, description: String, emblem: String) {
        val profile = currentProfile() ?: return
        viewModelScope.launch {
            val res = repository?.createAlliance(profile, name, tag, description, emblem)
                ?: localBackend?.createAlliance(profile, name, tag, description, emblem)
                ?: Result.failure(IllegalStateException("Backend unavailable"))
            res.onSuccess { _snackbarMessage.value = "Alliance [$tag] $name founded!" }
                .onFailure { _snackbarMessage.value = it.message ?: "Could not found alliance." }
        }
    }

    fun joinAlliance(alliance: Alliance) {
        val profile = currentProfile() ?: return
        viewModelScope.launch {
            val res = repository?.joinAlliance(profile, alliance)
                ?: localBackend?.joinAlliance(profile, alliance)
                ?: Result.failure(IllegalStateException("Backend unavailable"))
            res.onSuccess { _snackbarMessage.value = "Joined Alliance [${alliance.tag}] ${alliance.name}!" }
                .onFailure { _snackbarMessage.value = it.message ?: "Could not join alliance." }
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            repository?.markNotificationRead(notificationId)
                ?: localBackend?.markNotificationRead(notificationId)
        }
    }

    fun deleteAccountData(onDeleted: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository?.deleteAccountData()
                ?: localBackend?.deleteAccountData()
                ?: Result.failure(IllegalStateException("Backend unavailable"))
            _isBusy.value = false
            res.onSuccess { onDeleted() }
                .onFailure { _snackbarMessage.value = it.message ?: "Could not delete account data." }
        }
    }

    override fun onCleared() {
        super.onCleared()
        demoWalkJob?.cancel()
    }

    private companion object {
        const val TAG = "StepKingdomVM"
    }
}
