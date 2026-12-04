package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.Alliance
import com.example.data.model.Battle
import com.example.data.model.DailyChallenge
import com.example.data.model.Friendship
import com.example.data.model.GameNotification
import com.example.data.model.GeoPointData
import com.example.data.model.Kingdom
import com.example.data.model.PayoutRequest
import com.example.data.model.ProgressionRules
import com.example.data.model.RewardClaim
import com.example.data.model.RewardRules
import com.example.data.model.RewardsFeatureConfig
import com.example.data.model.StepMilestone
import com.example.data.model.Territory
import com.example.data.model.UiState
import com.example.data.model.UserAchievement
import com.example.data.model.UserProfile
import com.example.data.model.WalkingSession
import com.example.data.remote.StepKingdomRepository
import com.example.engine.CaptureValidationResult
import com.example.engine.TerritoryCaptureEngine
import com.example.tracking.LiveTrackingSnapshot
import com.example.tracking.StepTrackingService
import com.example.tracking.TrackingSessionBus
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CaptureCelebrationData(
    val territory: Territory,
    val xpEarned: Long,
    val updatedTotalAreaSqM: Double
)

data class PendingBattlePrompt(
    val territoryId: String,
    val defenderId: String,
    val defenderName: String,
    val defenderKingdomName: String,
    val defenderAvatarId: String,
    val defenderLevel: Long,
    val contestedAreaSqM: Double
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
    private val repository: StepKingdomRepository,
    val currentUserId: String
) : ViewModel() {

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
        repository.observeUserProfile(currentUserId).toSafeUiState("profile")

    val territoriesState: StateFlow<UiState<List<Territory>>> =
        repository.observeTerritories(currentUserId).toSafeUiState("territories")

    val kingdomsState: StateFlow<UiState<List<Kingdom>>> =
        repository.observePublicKingdoms(currentUserId).toSafeUiState("kingdoms")

    val battlesState: StateFlow<UiState<List<Battle>>> =
        repository.observeBattles(currentUserId).toSafeUiState("battles")

    val sessionsState: StateFlow<UiState<List<WalkingSession>>> =
        repository.observeWalkingSessions(currentUserId).toSafeUiState("sessions")

    val challengesState: StateFlow<UiState<List<DailyChallenge>>> =
        repository.observeChallenges(currentUserId).toSafeUiState("challenges")

    val achievementsState: StateFlow<UiState<List<UserAchievement>>> =
        repository.observeAchievements(currentUserId).toSafeUiState("achievements")

    val notificationsState: StateFlow<UiState<List<GameNotification>>> =
        repository.observeNotifications(currentUserId).toSafeUiState("notifications")

    val friendshipsState: StateFlow<UiState<List<Friendship>>> =
        repository.observeFriendships(currentUserId).toSafeUiState("friendships")

    val alliancesState: StateFlow<UiState<List<Alliance>>> =
        repository.observeAlliances(currentUserId).toSafeUiState("alliances")

    val rewardClaimsState: StateFlow<UiState<List<RewardClaim>>> =
        repository.observeRewardClaims(currentUserId).toSafeUiState("rewardClaims")

    val payoutRequestsState: StateFlow<UiState<List<PayoutRequest>>> =
        repository.observePayoutRequests(currentUserId).toSafeUiState("payoutRequests")

    val rewardsConfigState: StateFlow<RewardsFeatureConfig> =
        repository.observeRewardsConfig()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = RewardsFeatureConfig()
            )

    val trackingState: StateFlow<LiveTrackingSnapshot> = TrackingSessionBus.snapshot

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _captureCelebration = MutableStateFlow<CaptureCelebrationData?>(null)
    val captureCelebration: StateFlow<CaptureCelebrationData?> = _captureCelebration.asStateFlow()

    private val _pendingBattlePrompt = MutableStateFlow<PendingBattlePrompt?>(null)
    val pendingBattlePrompt: StateFlow<PendingBattlePrompt?> = _pendingBattlePrompt.asStateFlow()

    private val _incomingBattleInvite = MutableStateFlow<Battle?>(null)
    val incomingBattleInvite: StateFlow<Battle?> = _incomingBattleInvite.asStateFlow()

    private val _battleStartedModal = MutableStateFlow<Battle?>(null)
    val battleStartedModal: StateFlow<Battle?> = _battleStartedModal.asStateFlow()

    private val _systemBattleAlert = MutableStateFlow<Pair<String, String>?>(null)
    val systemBattleAlert: StateFlow<Pair<String, String>?> = _systemBattleAlert.asStateFlow()

    private val _battleOutcomeModal = MutableStateFlow<BattleOutcomeModal?>(null)
    val battleOutcomeModal: StateFlow<BattleOutcomeModal?> = _battleOutcomeModal.asStateFlow()

    private val _levelUpModal = MutableStateFlow<LevelUpModal?>(null)
    val levelUpModal: StateFlow<LevelUpModal?> = _levelUpModal.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val knownBattleStatuses = mutableMapOf<String, String>()
    private val dismissedIncomingBattleIds = mutableSetOf<String>()
    private val animatedActiveBattleIds = mutableSetOf<String>()
    private var initialBattlesSnapshotProcessed = false

    init {
        observeRealtimeBattleEvents()
    }

    private fun observeRealtimeBattleEvents() {
        viewModelScope.launch {
            battlesState.collect { state ->
                val battles = (state as? UiState.Success)?.data ?: return@collect
                if (!initialBattlesSnapshotProcessed) {
                    initialBattlesSnapshotProcessed = true
                    battles.forEach { b ->
                        knownBattleStatuses[b.id] = b.status
                        if (b.status == "ACTIVE") {
                            animatedActiveBattleIds.add(b.id)
                        }
                    }
                    // If there is a pending incoming battle for this user on launch, prompt them to Accept or Decline
                    val latestIncoming = battles.firstOrNull {
                        it.status == "PENDING" && it.defenderId == currentUserId && it.id !in dismissedIncomingBattleIds
                    }
                    if (latestIncoming != null && _incomingBattleInvite.value == null) {
                        _incomingBattleInvite.value = latestIncoming
                    }
                    return@collect
                }

                for (battle in battles) {
                    val prevStatus = knownBattleStatuses[battle.id]
                    knownBattleStatuses[battle.id] = battle.status

                    // 1. New incoming PENDING battle request for Defender
                    if (battle.status == "PENDING" && battle.defenderId == currentUserId && prevStatus == null) {
                        if (battle.id !in dismissedIncomingBattleIds) {
                            _incomingBattleInvite.value = battle
                        }
                        _systemBattleAlert.value = (
                            "⚔️ ${battle.attackerName} wants to battle with you!" to
                                "${battle.attackerName} (${battle.attackerKingdomName}) challenged you to a 24-hour step battle! Tap to Accept or Decline."
                        )
                    }

                    // 2. Battle transitioned from PENDING -> ACTIVE (Battle Accepted!)
                    if (battle.status == "ACTIVE" && battle.id !in animatedActiveBattleIds && (prevStatus == "PENDING" || prevStatus == null)) {
                        animatedActiveBattleIds.add(battle.id)
                        if (_incomingBattleInvite.value?.id == battle.id) {
                            _incomingBattleInvite.value = null
                        }
                        _battleStartedModal.value = battle
                        val opponentName = if (battle.attackerId == currentUserId) battle.defenderName else battle.attackerName
                        _systemBattleAlert.value = (
                            "🔥 Your Battle Is Started vs $opponentName!" to
                                "The 24-hour step battle between ${battle.attackerKingdomName} and ${battle.defenderKingdomName} has begun!"
                        )
                    }

                    // 3. Battle transitioned from PENDING -> DECLINED
                    if (battle.status == "DECLINED" && prevStatus == "PENDING") {
                        if (_incomingBattleInvite.value?.id == battle.id) {
                            _incomingBattleInvite.value = null
                        }
                        if (battle.attackerId == currentUserId) {
                            _snackbarMessage.value = "🛡️ ${battle.defenderName} declined your battle challenge."
                            _systemBattleAlert.value = (
                                "🛡️ Battle Challenge Declined" to
                                    "${battle.defenderName} (${battle.defenderKingdomName}) declined your battle challenge."
                            )
                        }
                    }
                }
            }
        }
    }

    fun currentProfile(): UserProfile? = (profileState.value as? UiState.Success)?.data

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun consumeSystemBattleAlert() {
        _systemBattleAlert.value = null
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

    fun dismissIncomingBattleInvite() {
        _incomingBattleInvite.value?.id?.let { dismissedIncomingBattleIds.add(it) }
        _incomingBattleInvite.value = null
    }

    fun dismissBattleStartedModal() {
        _battleStartedModal.value = null
    }

    fun dismissBattleOutcomeModal() {
        _battleOutcomeModal.value = null
    }

    fun dismissLevelUpModal() {
        _levelUpModal.value = null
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
            val result = repository.createInitialProfileAndKingdom(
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
            )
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
        if (currentProfile() == null) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.updateProfileAndKingdom(
                fullName, kingdomName, avatarId, bannerColor, bannerEmblem, city, state, country
            )
            _isBusy.value = false
            res.onSuccess { _snackbarMessage.value = "Name & Territory updated everywhere!" }
                .onFailure { _snackbarMessage.value = it.message ?: "Update failed." }
        }
    }

    fun updateSettings(
        hideHomeZone: Boolean? = null,
        safetyWarningsEnabled: Boolean? = null,
        notificationsEnabled: Boolean? = null,
        darkModeEnabled: Boolean? = null
    ) {
        if (currentProfile() == null) return
        viewModelScope.launch {
            val res = repository.updateUserSettings(
                hideHomeZone = hideHomeZone,
                safetyWarningsEnabled = safetyWarningsEnabled,
                notificationsEnabled = notificationsEnabled,
                darkModeEnabled = darkModeEnabled
            )
            res.onFailure { _snackbarMessage.value = it.message ?: "Could not save setting." }
        }
    }

    // --- LIVE GPS WALKING & TERRITORY CAPTURE ---

    fun startCaptureSession(context: Context) {
        StepTrackingService.sendAction(context, StepTrackingService.ACTION_START)
    }

    fun pauseCaptureSession(context: Context) {
        StepTrackingService.sendAction(context, StepTrackingService.ACTION_PAUSE)
    }

    fun resumeCaptureSession(context: Context) {
        StepTrackingService.sendAction(context, StepTrackingService.ACTION_RESUME)
    }

    fun stopAndEvaluateCapture(context: Context, fallbackCenter: GeoPointData? = null) {
        val snap = trackingState.value
        val profile = currentProfile()
        StepTrackingService.sendAction(context, StepTrackingService.ACTION_STOP)

        if (profile == null) {
            TrackingSessionBus.reset()
            return
        }

        val effectiveSteps = maxOf(
            snap.steps,
            (snap.distanceMeters / 0.76).toLong(),
            if (snap.durationSeconds >= 2L) (snap.durationSeconds / 2L).coerceAtLeast(1L) else 0L
        )
        val effectiveDistance = maxOf(
            snap.distanceMeters,
            effectiveSteps * 0.74
        )
        val effectiveAnchor = snap.currentLocation ?: fallbackCenter

        val existingTerritories = (territoriesState.value as? UiState.Success)?.data.orEmpty()
        val validation = TerritoryCaptureEngine.validateCapture(
            points = snap.routePoints,
            steps = effectiveSteps,
            distanceMeters = effectiveDistance,
            maxSpeedMps = snap.maxSpeedMps,
            mockDetected = snap.mockLocationDetected,
            teleportCount = snap.teleportCount,
            currentUserId = currentUserId,
            existingTerritories = existingTerritories,
            fallbackCenter = effectiveAnchor
        )

        val effectiveSnap = snap.copy(
            steps = effectiveSteps,
            distanceMeters = effectiveDistance,
            estimatedCalories = maxOf(snap.estimatedCalories, (effectiveSteps * 0.042).toLong()),
            currentLocation = effectiveAnchor
        )

        when (validation) {
            is CaptureValidationResult.ValidCapture -> {
                // Always save the user's walked steps, distance, and captured territory first
                commitTerritoryCapture(profile, effectiveSnap, validation)

                val rival = validation.overlappingRivalTerritory
                if (rival != null) {
                    _pendingBattlePrompt.value = PendingBattlePrompt(
                        territoryId = rival.id,
                        defenderId = rival.ownerId,
                        defenderName = rival.ownerDisplayName.ifBlank { rival.kingdomName },
                        defenderKingdomName = rival.kingdomName,
                        defenderAvatarId = "crimson_lord",
                        defenderLevel = rival.ownerLevel,
                        contestedAreaSqM = validation.areaSqM
                    )
                }
            }

            is CaptureValidationResult.InvalidRoute -> {
                if (effectiveSteps >= 1L || effectiveDistance >= 1.0) {
                    viewModelScope.launch {
                        val avgSpeed = if (effectiveSnap.durationSeconds > 0) {
                            effectiveDistance / effectiveSnap.durationSeconds
                        } else 1.2
                        repository.recordFreeWalkSession(
                            profile = profile,
                            steps = effectiveSteps,
                            distanceMeters = effectiveDistance,
                            durationSeconds = maxOf(effectiveSnap.durationSeconds, 1L),
                            calories = effectiveSnap.estimatedCalories,
                            avgSpeedMps = avgSpeed,
                            maxSpeedMps = effectiveSnap.maxSpeedMps,
                            route = effectiveSnap.routePoints.ifEmpty { listOfNotNull(effectiveAnchor) },
                            antiCheatStatus = validation.antiCheat.status,
                            simulated = false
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

            val result = repository.recordTerritoryCapture(
                profile = profile,
                steps = snap.steps,
                distanceMeters = snap.distanceMeters,
                durationSeconds = maxOf(snap.durationSeconds, 1L),
                calories = snap.estimatedCalories,
                avgSpeedMps = avgSpeed,
                maxSpeedMps = snap.maxSpeedMps,
                areaSqM = valid.areaSqM,
                polygon = valid.polygon,
                antiCheatStatus = valid.antiCheat.status,
                simulated = false,
                achievements = achievements,
                challenges = challenges
            )
            _isBusy.value = false
            TrackingSessionBus.reset()

            result.onSuccess { (territory, xpEarned) ->
                val newLevel = ProgressionRules.levelForXp(profile.xp + xpEarned)
                _captureCelebration.value = CaptureCelebrationData(
                    territory = territory,
                    xpEarned = xpEarned,
                    updatedTotalAreaSqM = profile.totalAreaSqM + territory.areaSqM
                )
                if (newLevel > oldLevel) {
                    _levelUpModal.value = LevelUpModal(
                        newLevel = newLevel,
                        newRankTitle = ProgressionRules.rankForLevel(newLevel)
                    )
                }
            }.onFailure { err ->
                _snackbarMessage.value = err.message ?: "Failed to save captured territory."
            }
        }
    }

    // --- BATTLE ACTIONS ---

    fun launchPendingBattle() {
        val prompt = _pendingBattlePrompt.value ?: return
        val profile = currentProfile() ?: return
        _pendingBattlePrompt.value = null
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.initiateBattle(
                attackerProfile = profile,
                territoryId = prompt.territoryId,
                defenderId = prompt.defenderId,
                defenderName = prompt.defenderName,
                defenderKingdomName = prompt.defenderKingdomName,
                defenderAvatarId = prompt.defenderAvatarId,
                contestedAreaSqM = prompt.contestedAreaSqM
            )
            _isBusy.value = false
            res.onSuccess { battleId ->
                knownBattleStatuses[battleId] = "PENDING"
                _snackbarMessage.value = "⚔️ Battle request sent to ${prompt.defenderName}! Waiting for them to accept or decline."
                _systemBattleAlert.value = (
                    "⚔️ Battle Request Sent to ${prompt.defenderName}" to
                        "You challenged ${prompt.defenderName} (${prompt.defenderKingdomName})! Waiting for them to accept or decline."
                )
            }.onFailure {
                _snackbarMessage.value = it.message ?: "Failed to send battle challenge."
            }
        }
    }

    fun challengeKingdomToBattle(target: Kingdom) {
        if (currentProfile() == null) return
        if (target.ownerId == currentUserId) {
            _snackbarMessage.value = "You cannot challenge your own Kingdom."
            return
        }
        val existingTerritories = (territoriesState.value as? UiState.Success)?.data.orEmpty()
        val rivalTerritory = existingTerritories.firstOrNull {
            it.ownerId == target.ownerId && it.status == "CLAIMED"
        }
        val territoryId = rivalTerritory?.id ?: "honor_zone_${target.ownerId}"
        val contestedArea = rivalTerritory?.areaSqM ?: maxOf(target.totalAreaSqM, 1000.0)

        _pendingBattlePrompt.value = PendingBattlePrompt(
            territoryId = territoryId,
            defenderId = target.ownerId,
            defenderName = target.ownerDisplayName.ifBlank { target.kingdomName },
            defenderKingdomName = target.kingdomName,
            defenderAvatarId = target.avatarId.ifBlank { "crimson_lord" },
            defenderLevel = target.level,
            contestedAreaSqM = contestedArea
        )
    }

    fun respondToBattle(battleId: String, accept: Boolean) {
        val battles = (battlesState.value as? UiState.Success)?.data.orEmpty()
        val battle = battles.firstOrNull { it.id == battleId }
            ?: _incomingBattleInvite.value?.takeIf { it.id == battleId }
        if (battle == null) {
            _snackbarMessage.value = "Battle challenge no longer available."
            return
        }
        if (battle.defenderId != currentUserId) {
            _snackbarMessage.value = "Waiting for ${battle.defenderName} to accept or decline this challenge."
            return
        }
        dismissIncomingBattleInvite()
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.respondToBattle(battle, accept)
            _isBusy.value = false
            res.onSuccess { updatedBattle ->
                knownBattleStatuses[updatedBattle.id] = updatedBattle.status
                if (accept) {
                    animatedActiveBattleIds.add(updatedBattle.id)
                    _battleStartedModal.value = updatedBattle
                    _snackbarMessage.value = "🔥 Battle accepted! Your battle vs ${updatedBattle.attackerName} has started!"
                    _systemBattleAlert.value = (
                        "🔥 Your Battle Is Started!" to
                            "You accepted ${updatedBattle.attackerName}'s challenge! Walk more steps over the next 24h to win!"
                    )
                } else {
                    _snackbarMessage.value = "Battle challenge from ${updatedBattle.attackerName} declined."
                }
            }.onFailure {
                _snackbarMessage.value = it.message ?: "Failed to respond to battle."
            }
        }
    }

    fun concludeBattleNow(battle: Battle) {
        if (currentProfile() == null) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.concludeBattle(battle.id)
            _isBusy.value = false
            res.onSuccess { won ->
                val isAttacker = battle.attackerId == currentUserId
                _battleOutcomeModal.value = BattleOutcomeModal(
                    victory = won,
                    opponentKingdomName = if (isAttacker) battle.defenderKingdomName else battle.attackerKingdomName,
                    contestedAreaSqM = battle.contestedAreaSqM,
                    yourSteps = if (isAttacker) battle.attackerSteps else battle.defenderSteps,
                    opponentSteps = if (isAttacker) battle.defenderSteps else battle.attackerSteps,
                    xpEarned = if (won) 200L else 0L
                )
            }.onFailure {
                _snackbarMessage.value = it.message ?: "Could not conclude battle."
            }
        }
    }

    // --- REWARDS, WALLET & PAYOUTS ---

    fun claimDailyReward() {
        val profile = currentProfile() ?: return
        val todayEpoch = System.currentTimeMillis() / 86_400_000L
        if (profile.lastDailyRewardEpochDay == todayEpoch) {
            _snackbarMessage.value = "Today's check-in reward is already claimed!"
            return
        }
        val nextDay = ((profile.lastDailyRewardDay % 7L) + 1L).toInt()
        viewModelScope.launch {
            _isBusy.value = true
            val oldLevel = profile.level.toInt()
            val res = repository.claimDailyLoginReward(profile, nextDay, todayEpoch)
            _isBusy.value = false
            res.onSuccess { (xp, coins) ->
                _snackbarMessage.value = "Day $nextDay Check-In Claimed: +$coins Coins & +$xp XP!"
                val newLevel = ProgressionRules.levelForXp(profile.xp + xp)
                if (newLevel > oldLevel) {
                    _levelUpModal.value = LevelUpModal(newLevel, ProgressionRules.rankForLevel(newLevel))
                }
            }.onFailure { _snackbarMessage.value = it.message ?: "Could not claim reward." }
        }
    }

    fun claimStepMilestone(milestone: StepMilestone) {
        val profile = currentProfile() ?: return
        val todayEpoch = System.currentTimeMillis() / 86_400_000L
        val key = RewardRules.dailyMilestoneKey(todayEpoch, milestone.id)
        if (profile.todaySteps < milestone.targetSteps) {
            _snackbarMessage.value = "Walk ${milestone.targetSteps - profile.todaySteps} more steps to unlock this reward."
            return
        }
        if (key in profile.claimedMilestoneKeys) {
            _snackbarMessage.value = "Already claimed today!"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.claimStepMilestoneReward(milestone.id)
            _isBusy.value = false
            res.onSuccess { coins ->
                _snackbarMessage.value = "Claimed +$coins Step Coins!"
            }.onFailure {
                _snackbarMessage.value = it.message ?: "Could not claim milestone."
            }
        }
    }

    fun convertCoinsToCash(coinsToConvert: Long) {
        if (currentProfile() == null) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.convertCoinsToCash(coinsToConvert)
            _isBusy.value = false
            res.onSuccess { cashEarned ->
                _snackbarMessage.value = "Converted $coinsToConvert Coins → ${RewardRules.formatInr(cashEarned)} added to Wallet!"
            }.onFailure {
                _snackbarMessage.value = it.message ?: "Could not convert coins."
            }
        }
    }

    fun requestPayout(
        payoutMethod: String,
        payoutDestination: String,
        cashAmount: Double,
        onSubmitted: () -> Unit = {}
    ) {
        if (currentProfile() == null) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.submitPayoutRequest(
                payoutMethod = payoutMethod,
                payoutDestination = payoutDestination,
                cashAmount = cashAmount,
                currency = "INR"
            )
            _isBusy.value = false
            res.onSuccess {
                _snackbarMessage.value = "UPI withdrawal for ${RewardRules.formatInr(cashAmount)} ($payoutDestination) saved to database!"
                onSubmitted()
            }.onFailure {
                _snackbarMessage.value = it.message ?: "Could not submit payout request."
            }
        }
    }

    fun recordRewardedAdEarned() {
        if (currentProfile() == null) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.recordRewardedAdEarned()
            _isBusy.value = false
            res.onSuccess { (coins, count) ->
                val remaining = (RewardRules.MAX_DAILY_REWARDED_ADS - count).coerceAtLeast(0)
                _snackbarMessage.value = "Ad #$count completed: +$coins Coins! ($remaining ads left today)"
            }.onFailure {
                _snackbarMessage.value = it.message ?: "Could not credit ad reward."
            }
        }
    }

    fun verifyPlaySubscription(productId: String, purchaseToken: String, plan: String) {
        viewModelScope.launch {
            val res = repository.verifyPlaySubscription(productId, purchaseToken)
            res.onSuccess {
                _snackbarMessage.value = "Kingdom Pro ($plan) verified! Ads are now disabled."
            }.onFailure {
                _snackbarMessage.value = it.message ?: "Could not verify Play subscription on backend."
            }
        }
    }

    fun claimChallenge(challenge: DailyChallenge) {
        val profile = currentProfile() ?: return
        viewModelScope.launch {
            val oldLevel = profile.level.toInt()
            val res = repository.claimChallengeReward(profile, challenge)
            res.onSuccess {
                _snackbarMessage.value = "Quest Claimed: +${challenge.rewardCoins} Coins & +${challenge.rewardXp} XP!"
                val newLevel = ProgressionRules.levelForXp(profile.xp + challenge.rewardXp)
                if (newLevel > oldLevel) {
                    _levelUpModal.value = LevelUpModal(newLevel, ProgressionRules.rankForLevel(newLevel))
                }
            }.onFailure { _snackbarMessage.value = it.message ?: "Could not claim quest." }
        }
    }

    // --- SOCIAL & NOTIFICATIONS ---

    fun sendFriendRequest(target: Kingdom) {
        val profile = currentProfile() ?: return
        viewModelScope.launch {
            val res = repository.sendFriendRequest(profile, target)
            res.onSuccess { _snackbarMessage.value = "Friend request sent to ${target.kingdomName}!" }
                .onFailure { _snackbarMessage.value = it.message ?: "Could not send request." }
        }
    }

    fun respondToFriendRequest(friendshipId: String, accept: Boolean) {
        viewModelScope.launch {
            val res = repository.respondToFriendRequest(friendshipId, accept)
            res.onSuccess {
                _snackbarMessage.value = if (accept) "Friend added!" else "Request declined."
            }.onFailure { _snackbarMessage.value = it.message ?: "Failed to respond." }
        }
    }

    fun createAlliance(name: String, tag: String, description: String, emblem: String) {
        if (currentProfile() == null) return
        viewModelScope.launch {
            val res = repository.createAlliance(name, tag, description, emblem)
            res.onSuccess { _snackbarMessage.value = "Alliance [$tag] $name created!" }
                .onFailure { _snackbarMessage.value = it.message ?: "Could not create alliance." }
        }
    }

    fun joinAlliance(alliance: Alliance) {
        if (currentProfile() == null) return
        viewModelScope.launch {
            val res = repository.joinAlliance(alliance)
            res.onSuccess { _snackbarMessage.value = "Joined [${alliance.tag}] ${alliance.name}!" }
                .onFailure { _snackbarMessage.value = it.message ?: "Could not join alliance." }
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            repository.markNotificationRead(notificationId)
        }
    }

    fun deleteAccountData(onDeleted: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.deleteAccountData()
            _isBusy.value = false
            res.onSuccess { onDeleted() }
                .onFailure { _snackbarMessage.value = it.message ?: "Could not delete account data." }
        }
    }

    private companion object {
        const val TAG = "StepKingdomVM"
    }
}
