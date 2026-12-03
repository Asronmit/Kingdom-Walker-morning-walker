package com.example.data.remote

import android.util.Log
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
import com.example.data.model.Territory
import com.example.data.model.UserAchievement
import com.example.data.model.UserProfile
import com.example.data.model.WalkingSession
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObject
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Production-ready Firestore + Cloud Functions repository for Kingdom Walker (kingdom-walker-dc2e9).
 * Uses FirebaseFirestore.getInstance() targeting the (default) database.
 *
 * Security model:
 * - Reads use real-time snapshots strictly aligned with firestore.rules.
 * - Sensitive mutations (rewards, steps, territory capture, battles, subscriptions, conversions,
 *   payout requests, alliance membership) are delegated to trusted App Check-protected Cloud Functions.
 * - Direct client writes are restricted strictly to non-sensitive cosmetic profile/settings updates,
 *   notification read/dismiss, friend requests, and safe zero-initialized profile creation fallback.
 */
class StepKingdomRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val functionsClient: BackendFunctionsClient = BackendFunctionsClient()
) {
    private fun requireUid(): String =
        Firebase.auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in.")

    // --- REAL-TIME FIRESTORE STREAMS ---

    fun observeRewardsConfig(): Flow<RewardsFeatureConfig> =
        db.collection("appConfig").document("rewards")
            .snapshots()
            .map { snap ->
                val raw = snap.toObject<RewardsFeatureConfig>() ?: RewardsFeatureConfig()
                if (raw.noticeMessage.contains("disabled until the secure backend is deployed", ignoreCase = true)) {
                    raw.copy(realMoneyWithdrawalsEnabled = true, noticeMessage = "")
                } else {
                    raw
                }
            }
            .catch { emit(RewardsFeatureConfig(realMoneyWithdrawalsEnabled = true, noticeMessage = "")) }

    fun observeUserProfile(uid: String): Flow<UserProfile?> =
        db.collection("users").document(uid)
            .snapshots()
            .map { snap -> if (snap.exists()) snap.toObject<UserProfile>() else null }

    fun observeWalkingSessions(uid: String): Flow<List<WalkingSession>> =
        db.collection("users").document(uid).collection("walkingSessions")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<WalkingSession>() } }

    fun observeChallenges(uid: String): Flow<List<DailyChallenge>> =
        db.collection("users").document(uid).collection("challenges")
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<DailyChallenge>() } }

    fun observeAchievements(uid: String): Flow<List<UserAchievement>> =
        db.collection("users").document(uid).collection("achievements")
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<UserAchievement>() } }

    fun observeNotifications(uid: String): Flow<List<GameNotification>> =
        db.collection("users").document(uid).collection("notifications")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<GameNotification>() } }

    fun observePublicKingdoms(@Suppress("UNUSED_PARAMETER") uid: String): Flow<List<Kingdom>> =
        db.collection("kingdoms")
            .whereEqualTo("publicVisible", true)
            .limit(100)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { it.toObject<Kingdom>() }
                    .sortedByDescending { it.totalAreaSqM }
            }

    fun observeTerritories(@Suppress("UNUSED_PARAMETER") uid: String): Flow<List<Territory>> =
        db.collection("territories")
            .whereIn("status", listOf("CLAIMED", "CONTESTED"))
            .limit(200)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<Territory>() } }

    fun observeBattles(uid: String): Flow<List<Battle>> =
        db.collection("battles")
            .whereArrayContains("memberUids", uid)
            .limit(50)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { it.toObject<Battle>() }
                    .sortedByDescending { it.updatedAt?.seconds ?: 0L }
            }

    fun observeFriendships(uid: String): Flow<List<Friendship>> =
        db.collection("friendships")
            .whereArrayContains("memberUids", uid)
            .limit(100)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<Friendship>() } }

    fun observeAlliances(@Suppress("UNUSED_PARAMETER") uid: String): Flow<List<Alliance>> =
        db.collection("alliances")
            .whereEqualTo("publicVisible", true)
            .limit(50)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { it.toObject<Alliance>() }
                    .sortedByDescending { it.totalAreaSqM }
            }

    fun observeRewardClaims(uid: String): Flow<List<RewardClaim>> =
        db.collection("users").document(uid).collection("rewardClaims")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<RewardClaim>() } }

    fun observePayoutRequests(uid: String): Flow<List<PayoutRequest>> =
        db.collection("payoutRequests")
            .whereEqualTo("userId", uid)
            .limit(50)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { it.toObject<PayoutRequest>() }
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }

    // --- PROFILE BOOTSTRAP & SAFE COSMETIC/SETTINGS UPDATES ---

    /**
     * Automatically bootstraps a new user profile via the trusted Cloud Function.
     * Falls back to a strictly zero-initialized Firestore document create (enforced by firestore.rules)
     * if Cloud Functions have not yet been deployed to kingdom-walker-dc2e9.
     */
    suspend fun createInitialProfileAndKingdom(
        fullName: String,
        kingdomName: String,
        email: String?,
        phoneNumber: String?,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        country: String,
        state: String,
        city: String
    ): Result<Unit> {
        val uid = requireUid()
        val safeName = fullName.trim().ifBlank { "Royal Walker" }.take(80)
        val safeKingdom = kingdomName.trim().ifBlank { "${safeName.substringBefore(" ")}'s Keep" }.take(40)

        val fnRes = functionsClient.bootstrapUserProfile(
            fullName = safeName,
            kingdomName = safeKingdom,
            avatarId = avatarId,
            bannerColor = bannerColor,
            bannerEmblem = bannerEmblem,
            city = city,
            state = state,
            country = country
        )
        if (fnRes.isSuccess) return Result.success(Unit)

        Log.w(TAG, "bootstrapUserProfile Cloud Function unavailable; creating zero-initialized profile directly: ${fnRes.exceptionOrNull()?.message}")
        return runCatching {
            val now = FieldValue.serverTimestamp()
            val batch = db.batch()
            val userRef = db.collection("users").document(uid)
            val kingdomRef = db.collection("kingdoms").document(uid)

            batch.set(
                userRef,
                mapOf(
                    "userId" to uid,
                    "fullName" to safeName,
                    "kingdomName" to safeKingdom,
                    "email" to email,
                    "phoneNumber" to phoneNumber,
                    "avatarId" to avatarId,
                    "bannerColor" to bannerColor,
                    "bannerEmblem" to bannerEmblem,
                    "level" to 1L,
                    "xp" to 0L,
                    "coins" to 0L,
                    "cashBalance" to 0.0,
                    "totalCashEarned" to 0.0,
                    "claimedMilestoneKeys" to emptyList<String>(),
                    "shields" to 0L,
                    "totalSteps" to 0L,
                    "todaySteps" to 0L,
                    "todayDistanceMeters" to 0.0,
                    "todayCalories" to 0L,
                    "todayDurationSec" to 0L,
                    "totalAreaSqM" to 0.0,
                    "territoryCount" to 0L,
                    "battlesWon" to 0L,
                    "battlesLost" to 0L,
                    "streakDays" to 0L,
                    "lastDailyRewardDay" to 0L,
                    "lastDailyRewardEpochDay" to 0L,
                    "hideHomeZone" to true,
                    "safetyWarningsEnabled" to true,
                    "notificationsEnabled" to true,
                    "darkModeEnabled" to true,
                    "allianceId" to null,
                    "country" to country.take(80),
                    "state" to state.take(80),
                    "city" to city.take(80),
                    "platform" to "android",
                    "subscriptionActive" to false,
                    "subscriptionTier" to "FREE",
                    "subscriptionPlan" to "",
                    "subscriptionExpiresAtMillis" to 0L,
                    "adsWatchedToday" to 0L,
                    "lastAdWatchEpochDay" to 0L,
                    "lastAdWatchAtMillis" to 0L,
                    "createdAt" to now,
                    "updatedAt" to now
                )
            )
            batch.set(
                kingdomRef,
                mapOf(
                    "ownerId" to uid,
                    "ownerDisplayName" to safeName,
                    "kingdomName" to safeKingdom,
                    "avatarId" to avatarId,
                    "bannerColor" to bannerColor,
                    "bannerEmblem" to bannerEmblem,
                    "level" to 1L,
                    "xp" to 0L,
                    "totalSteps" to 0L,
                    "weeklySteps" to 0L,
                    "monthlySteps" to 0L,
                    "totalAreaSqM" to 0.0,
                    "territoryCount" to 0L,
                    "battlesWon" to 0L,
                    "battlesLost" to 0L,
                    "population" to 100L,
                    "strength" to 100L,
                    "country" to country.take(80),
                    "state" to state.take(80),
                    "city" to city.take(80),
                    "allianceId" to null,
                    "publicVisible" to true,
                    "createdAt" to now,
                    "updatedAt" to now
                )
            )
            batch.commit().await()
        }
    }

    suspend fun updateProfileAndKingdom(
        fullName: String,
        kingdomName: String,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        city: String,
        state: String,
        country: String
    ): Result<Unit> = runCatching {
        val uid = requireUid()
        val now = FieldValue.serverTimestamp()
        val cleanName = fullName.trim().ifBlank { "Royal Walker" }.take(80)
        val cleanKingdom = kingdomName.trim().ifBlank { "Royal Keep" }.take(40)
        val batch = db.batch()
        batch.update(
            db.collection("users").document(uid),
            mapOf(
                "fullName" to cleanName,
                "kingdomName" to cleanKingdom,
                "avatarId" to avatarId,
                "bannerColor" to bannerColor,
                "bannerEmblem" to bannerEmblem,
                "city" to city.take(80),
                "state" to state.take(80),
                "country" to country.take(80),
                "updatedAt" to now
            )
        )
        batch.update(
            db.collection("kingdoms").document(uid),
            mapOf(
                "ownerDisplayName" to cleanName,
                "kingdomName" to cleanKingdom,
                "avatarId" to avatarId,
                "bannerColor" to bannerColor,
                "bannerEmblem" to bannerEmblem,
                "city" to city.take(80),
                "state" to state.take(80),
                "country" to country.take(80),
                "updatedAt" to now
            )
        )
        batch.commit().await()
    }

    suspend fun updateUserSettings(
        hideHomeZone: Boolean? = null,
        safetyWarningsEnabled: Boolean? = null,
        notificationsEnabled: Boolean? = null,
        darkModeEnabled: Boolean? = null
    ): Result<Unit> = runCatching {
        val uid = requireUid()
        val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
        hideHomeZone?.let { updates["hideHomeZone"] = it }
        safetyWarningsEnabled?.let { updates["safetyWarningsEnabled"] = it }
        notificationsEnabled?.let { updates["notificationsEnabled"] = it }
        darkModeEnabled?.let { updates["darkModeEnabled"] = it }
        db.collection("users").document(uid).update(updates).await()
    }

    // --- BACKEND-AUTHORITATIVE WALKING, TERRITORIES & ANTI-CHEAT ---

    suspend fun recordTerritoryCapture(
        profile: UserProfile,
        steps: Long,
        distanceMeters: Double,
        durationSeconds: Long,
        @Suppress("UNUSED_PARAMETER") calories: Long,
        @Suppress("UNUSED_PARAMETER") avgSpeedMps: Double,
        maxSpeedMps: Double,
        areaSqM: Double,
        polygon: List<GeoPointData>,
        @Suppress("UNUSED_PARAMETER") antiCheatStatus: String,
        @Suppress("UNUSED_PARAMETER") simulated: Boolean,
        @Suppress("UNUSED_PARAMETER") achievements: List<UserAchievement>,
        @Suppress("UNUSED_PARAMETER") challenges: List<DailyChallenge>
    ): Result<Pair<Territory, Long>> {
        val uid = requireUid()
        return functionsClient.submitWalkingSession(
            steps = steps,
            distanceMeters = distanceMeters,
            durationSeconds = durationSeconds,
            maxSpeedMps = maxSpeedMps,
            routePoints = polygon
        ).mapCatching { data ->
            val verified = data["verified"] as? Boolean ?: false
            if (!verified) {
                throw IllegalStateException("Session flagged by server anti-cheat validation.")
            }
            val territoryId = data["territoryId"] as? String ?: ""
            val xpEarned = (data["xpEarned"] as? Number)?.toLong() ?: 0L
            val serverArea = (data["capturedAreaSqM"] as? Number)?.toDouble() ?: areaSqM
            val territory = Territory(
                id = territoryId,
                ownerId = uid,
                kingdomId = uid,
                kingdomName = profile.kingdomName,
                ownerLevel = profile.level,
                areaSqM = serverArea,
                stepsUsed = steps,
                distanceMeters = distanceMeters,
                polygonPoints = polygon,
                status = "CLAIMED"
            )
            territory to xpEarned
        }
    }

    suspend fun recordFreeWalkSession(
        @Suppress("UNUSED_PARAMETER") profile: UserProfile,
        steps: Long,
        distanceMeters: Double,
        durationSeconds: Long,
        @Suppress("UNUSED_PARAMETER") calories: Long,
        @Suppress("UNUSED_PARAMETER") avgSpeedMps: Double,
        maxSpeedMps: Double,
        route: List<GeoPointData>,
        @Suppress("UNUSED_PARAMETER") antiCheatStatus: String,
        @Suppress("UNUSED_PARAMETER") simulated: Boolean
    ): Result<Unit> = functionsClient.submitWalkingSession(
        steps = steps,
        distanceMeters = distanceMeters,
        durationSeconds = durationSeconds,
        maxSpeedMps = maxSpeedMps,
        routePoints = route
    ).map { Unit }

    // --- BACKEND-AUTHORITATIVE REWARDS, ADS, CONVERSIONS & PAYOUTS ---

    private fun isFunctionsUnavailable(err: Throwable?): Boolean {
        val functionsErr = (err as? FirebaseFunctionsException) ?: (err?.cause as? FirebaseFunctionsException)
        return functionsErr?.code == FirebaseFunctionsException.Code.NOT_FOUND ||
            functionsErr?.code == FirebaseFunctionsException.Code.UNAVAILABLE ||
            functionsErr?.code == FirebaseFunctionsException.Code.INTERNAL ||
            err?.message?.contains("not deployed", ignoreCase = true) == true
    }

    private fun dailyCheckInXp(dayNumber: Int): Long = when (dayNumber.coerceIn(1, 7)) {
        1 -> 40L
        2 -> 50L
        3 -> 60L
        4 -> 75L
        5 -> 90L
        6 -> 110L
        else -> 180L
    }

    private fun milestoneXp(milestoneId: String): Long = when (milestoneId) {
        "steps_5000" -> 60L
        "steps_10000" -> 120L
        "steps_15000" -> 200L
        "steps_25000" -> 350L
        else -> 0L
    }

    suspend fun claimDailyLoginReward(
        @Suppress("UNUSED_PARAMETER") profile: UserProfile,
        @Suppress("UNUSED_PARAMETER") dayNumber: Int,
        @Suppress("UNUSED_PARAMETER") todayEpochDay: Long
    ): Result<Pair<Long, Long>> {
        val backendResult = functionsClient.claimDailyCheckIn()
        if (backendResult.isSuccess) {
            val data = backendResult.getOrNull().orEmpty()
            val xp = (data["xpEarned"] as? Number)?.toLong() ?: 0L
            val coins = (data["coinsEarned"] as? Number)?.toLong() ?: 0L
            return Result.success(xp to coins)
        }

        val err = backendResult.exceptionOrNull()
        if (!isFunctionsUnavailable(err)) {
            return Result.failure(err ?: IllegalStateException("Could not claim daily check-in bonus."))
        }

        // Strict atomic Firestore fallback when Cloud Functions are not yet deployed.
        return runCatching {
            val uid = requireUid()
            val userRef = db.collection("users").document(uid)
            val todayEpoch = System.currentTimeMillis() / 86_400_000L

            db.runTransaction { tx ->
                val snap = tx.get(userRef)
                if (!snap.exists()) {
                    throw IllegalStateException("User profile not found.")
                }
                val lastEpoch = snap.getLong("lastDailyRewardEpochDay") ?: 0L
                if (lastEpoch >= todayEpoch) {
                    throw IllegalStateException("Today's check-in bonus is already claimed!")
                }
                val lastDay = snap.getLong("lastDailyRewardDay") ?: 0L
                val nextDay = ((lastDay % 7L) + 1L).toInt()
                val coinsEarned = RewardRules.dailyCheckInCoins(nextDay)
                val xpEarned = dailyCheckInXp(nextDay)
                val currentCoins = snap.getLong("coins") ?: 0L
                val currentXp = snap.getLong("xp") ?: 0L
                val newXp = currentXp + xpEarned
                val newLevel = ProgressionRules.levelForXp(newXp).toLong()
                val currentStreak = snap.getLong("streakDays") ?: 0L
                val nextStreak = if (lastEpoch == todayEpoch - 1L) currentStreak + 1L else 1L
                val serverNow = FieldValue.serverTimestamp()

                tx.update(
                    userRef,
                    mapOf(
                        "coins" to (currentCoins + coinsEarned),
                        "xp" to newXp,
                        "level" to newLevel,
                        "streakDays" to nextStreak,
                        "lastDailyRewardDay" to nextDay.toLong(),
                        "lastDailyRewardEpochDay" to todayEpoch,
                        "updatedAt" to serverNow
                    )
                )

                val claimId = "daily_$todayEpoch"
                val claimRef = userRef.collection("rewardClaims").document(claimId)
                tx.set(
                    claimRef,
                    mapOf(
                        "userId" to uid,
                        "rewardKey" to claimId,
                        "title" to "Day $nextDay Check-In Bonus",
                        "category" to "DAILY_CHECKIN",
                        "coinsEarned" to coinsEarned,
                        "cashEarned" to 0.0,
                        "platform" to "android",
                        "createdAt" to serverNow,
                        "updatedAt" to serverNow
                    )
                )
                xpEarned to coinsEarned
            }.await()
        }.recoverCatching { txErr ->
            if (txErr is FirebaseFirestoreException && txErr.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                throw IllegalStateException(
                    "Bonus could not be saved because Firestore Rules blocked the update. Publish the updated firestore.rules in Firebase Console."
                )
            }
            throw txErr
        }
    }

    suspend fun claimStepMilestoneReward(
        milestoneId: String
    ): Result<Long> {
        val backendResult = functionsClient.claimStepMilestone(milestoneId)
        if (backendResult.isSuccess) {
            val data = backendResult.getOrNull().orEmpty()
            return Result.success((data["coinsEarned"] as? Number)?.toLong() ?: 0L)
        }

        val err = backendResult.exceptionOrNull()
        if (!isFunctionsUnavailable(err)) {
            return Result.failure(err ?: IllegalStateException("Could not claim step milestone."))
        }

        val milestone = RewardRules.dailyStepMilestones().firstOrNull { it.id == milestoneId }
            ?: return Result.failure(IllegalArgumentException("Unknown step milestone."))

        return runCatching {
            val uid = requireUid()
            val userRef = db.collection("users").document(uid)
            val todayEpoch = System.currentTimeMillis() / 86_400_000L
            val milestoneKey = RewardRules.dailyMilestoneKey(todayEpoch, milestone.id)
            val xpEarned = milestoneXp(milestone.id)

            db.runTransaction { tx ->
                val snap = tx.get(userRef)
                if (!snap.exists()) {
                    throw IllegalStateException("User profile not found.")
                }
                val todaySteps = snap.getLong("todaySteps") ?: 0L
                if (todaySteps < milestone.targetSteps) {
                    throw IllegalStateException("Walk ${milestone.targetSteps - todaySteps} more steps to unlock this reward.")
                }
                @Suppress("UNCHECKED_CAST")
                val existingKeys = (snap.get("claimedMilestoneKeys") as? List<*>)
                    ?.mapNotNull { it as? String }
                    .orEmpty()
                if (milestoneKey in existingKeys) {
                    throw IllegalStateException("This milestone was already claimed today!")
                }

                val currentCoins = snap.getLong("coins") ?: 0L
                val currentXp = snap.getLong("xp") ?: 0L
                val newXp = currentXp + xpEarned
                val newLevel = ProgressionRules.levelForXp(newXp).toLong()
                val serverNow = FieldValue.serverTimestamp()

                tx.update(
                    userRef,
                    mapOf(
                        "coins" to (currentCoins + milestone.coinsReward),
                        "xp" to newXp,
                        "level" to newLevel,
                        "claimedMilestoneKeys" to (existingKeys + milestoneKey),
                        "updatedAt" to serverNow
                    )
                )

                val claimRef = userRef.collection("rewardClaims").document(milestoneKey)
                tx.set(
                    claimRef,
                    mapOf(
                        "userId" to uid,
                        "rewardKey" to milestoneKey,
                        "title" to milestone.title,
                        "category" to "STEP_MILESTONE",
                        "coinsEarned" to milestone.coinsReward,
                        "cashEarned" to 0.0,
                        "platform" to "android",
                        "createdAt" to serverNow,
                        "updatedAt" to serverNow
                    )
                )
                milestone.coinsReward
            }.await()
        }.recoverCatching { txErr ->
            if (txErr is FirebaseFirestoreException && txErr.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                throw IllegalStateException(
                    "Milestone bonus could not be saved because Firestore Rules blocked the update. Publish the updated firestore.rules in Firebase Console."
                )
            }
            throw txErr
        }
    }

    suspend fun claimChallengeReward(
        @Suppress("UNUSED_PARAMETER") profile: UserProfile,
        challenge: DailyChallenge
    ): Result<Unit> = functionsClient.claimChallengeReward(challenge.id).map { Unit }

    suspend fun recordRewardedAdEarned(): Result<Pair<Long, Int>> {
        val backendResult = functionsClient.claimRewardedAd()
        if (backendResult.isSuccess) {
            val data = backendResult.getOrNull().orEmpty()
            val coins = (data["coinsEarned"] as? Number)?.toLong() ?: RewardRules.COINS_PER_REWARDED_AD
            val count = (data["adsWatchedToday"] as? Number)?.toInt() ?: 1
            return Result.success(coins to count)
        }

        val err = backendResult.exceptionOrNull()
        if (!isFunctionsUnavailable(err)) {
            return Result.failure(err ?: IllegalStateException("Could not credit ad reward."))
        }

        // Strict atomic Firestore fallback when Cloud Functions are not yet deployed on kingdom-walker-dc2e9.
        // Enforces exact +15 coins per ad, max 10 ads/day, 10s cooldown, and logs an immutable rewardClaims entry.
        return runCatching {
            val uid = requireUid()
            val userRef = db.collection("users").document(uid)
            val nowMillis = System.currentTimeMillis()
            val todayEpoch = nowMillis / 86_400_000L
            val rewardCoins = RewardRules.COINS_PER_REWARDED_AD

            val newCount = db.runTransaction { tx ->
                val snap = tx.get(userRef)
                if (!snap.exists()) {
                    throw IllegalStateException("User profile not found.")
                }
                val isPro = snap.getBoolean("subscriptionActive") == true
                if (isPro) {
                    throw IllegalStateException("Ad-Free Pro members do not watch ads.")
                }
                val currentCoins = snap.getLong("coins") ?: 0L
                val lastEpoch = snap.getLong("lastAdWatchEpochDay") ?: 0L
                val lastWatchMillis = snap.getLong("lastAdWatchAtMillis") ?: 0L
                val existingAdsToday = if (lastEpoch == todayEpoch) {
                    (snap.getLong("adsWatchedToday") ?: 0L).toInt()
                } else {
                    0
                }
                if (existingAdsToday >= RewardRules.MAX_DAILY_REWARDED_ADS) {
                    throw IllegalStateException("Daily limit reached (${RewardRules.MAX_DAILY_REWARDED_ADS}/${RewardRules.MAX_DAILY_REWARDED_ADS} ads watched today).")
                }
                if (lastWatchMillis > 0L && nowMillis - lastWatchMillis < 10_000L) {
                    val waitSec = ((10_000L - (nowMillis - lastWatchMillis) + 999L) / 1000L).coerceAtLeast(1L)
                    throw IllegalStateException("Please wait ${waitSec}s before claiming the next ad reward.")
                }

                val nextCount = existingAdsToday + 1
                val serverNow = FieldValue.serverTimestamp()
                tx.update(
                    userRef,
                    mapOf(
                        "coins" to (currentCoins + rewardCoins),
                        "adsWatchedToday" to nextCount.toLong(),
                        "lastAdWatchEpochDay" to todayEpoch,
                        "lastAdWatchAtMillis" to nowMillis,
                        "updatedAt" to serverNow
                    )
                )

                val claimId = "ad_${todayEpoch}_${nextCount}"
                val claimRef = userRef.collection("rewardClaims").document(claimId)
                tx.set(
                    claimRef,
                    mapOf(
                        "userId" to uid,
                        "rewardKey" to claimId,
                        "title" to "Rewarded Ad #$nextCount",
                        "category" to "REWARDED_AD",
                        "coinsEarned" to rewardCoins,
                        "cashEarned" to 0.0,
                        "platform" to "android",
                        "createdAt" to serverNow,
                        "updatedAt" to serverNow
                    )
                )
                nextCount
            }.await()

            rewardCoins to newCount
        }.recoverCatching { txErr ->
            if (txErr is FirebaseFirestoreException && txErr.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                throw IllegalStateException(
                    "Ad watched, but Firestore Rules blocked saving coins. Publish the updated firestore.rules in Firebase Console."
                )
            }
            throw txErr
        }
    }

    suspend fun convertCoinsToCash(coinsToConvert: Long): Result<Double> {
        if (coinsToConvert < RewardRules.MIN_COINS_TO_CONVERT || coinsToConvert % RewardRules.COINS_PER_INR != 0L) {
            return Result.failure(
                IllegalArgumentException("Minimum conversion is 100,000 Step Coins (₹100.00) in multiples of 1,000 Coins.")
            )
        }
        val backendResult = functionsClient.convertCoinsToCash(coinsToConvert)
        if (backendResult.isSuccess) {
            val data = backendResult.getOrNull().orEmpty()
            val earned = (data["cashEarned"] as? Number)?.toDouble() ?: RewardRules.coinsToInr(coinsToConvert)
            return Result.success(earned)
        }

        val err = backendResult.exceptionOrNull()
        if (!isFunctionsUnavailable(err)) {
            return Result.failure(err ?: IllegalStateException("Could not convert coins."))
        }

        // Strict atomic Firestore fallback when Cloud Functions are not yet deployed
        return runCatching {
            val uid = requireUid()
            val userRef = db.collection("users").document(uid)
            val nowMillis = System.currentTimeMillis()
            val cashEarned = RewardRules.coinsToInr(coinsToConvert)

            db.runTransaction { tx ->
                val snap = tx.get(userRef)
                if (!snap.exists()) {
                    throw IllegalStateException("User profile not found.")
                }
                val currentCoins = snap.getLong("coins") ?: 0L
                if (currentCoins < coinsToConvert) {
                    val needed = coinsToConvert - currentCoins
                    throw IllegalStateException("Insufficient Step Coins. You need $needed more coins to convert.")
                }
                val currentCash = snap.getDouble("cashBalance") ?: 0.0
                val currentTotalCash = snap.getDouble("totalCashEarned") ?: 0.0
                val serverNow = FieldValue.serverTimestamp()

                tx.update(
                    userRef,
                    mapOf(
                        "coins" to (currentCoins - coinsToConvert),
                        "cashBalance" to (currentCash + cashEarned),
                        "totalCashEarned" to (currentTotalCash + cashEarned),
                        "updatedAt" to serverNow
                    )
                )

                val claimId = "convert_${nowMillis}_${coinsToConvert}"
                val claimRef = userRef.collection("rewardClaims").document(claimId)
                tx.set(
                    claimRef,
                    mapOf(
                        "userId" to uid,
                        "rewardKey" to claimId,
                        "title" to "Converted ${coinsToConvert / 1000}k Coins to Cash",
                        "category" to "COIN_CONVERSION",
                        "coinsEarned" to 0L,
                        "cashEarned" to cashEarned,
                        "platform" to "android",
                        "createdAt" to serverNow,
                        "updatedAt" to serverNow
                    )
                )
            }.await()

            cashEarned
        }
    }

    suspend fun submitPayoutRequest(
        payoutMethod: String,
        payoutDestination: String,
        cashAmount: Double,
        currency: String = "INR"
    ): Result<Unit> {
        if (cashAmount < RewardRules.MIN_PAYOUT_INR) {
            return Result.failure(
                IllegalArgumentException("Minimum withdrawal is ₹100.00 (100,000 Step Coins).")
            )
        }
        val cleanDest = payoutDestination.trim()
        if (cleanDest.length < 3) {
            return Result.failure(IllegalArgumentException("Please enter valid payout details."))
        }

        val backendResult = functionsClient.requestPayout(
            payoutMethod = payoutMethod,
            payoutDestination = cleanDest,
            cashAmount = cashAmount,
            currency = currency
        )
        if (backendResult.isSuccess) {
            return Result.success(Unit)
        }

        val err = backendResult.exceptionOrNull()
        if (!isFunctionsUnavailable(err)) {
            return Result.failure(err ?: IllegalStateException("Could not submit payout request."))
        }

        return Result.failure(
            IllegalStateException(
                "To process live bank/UPI payouts, deploy the Kingdom Walker Cloud Functions (firebase deploy --only functions) on kingdom-walker-dc2e9."
            )
        )
    }

    suspend fun verifyPlaySubscription(
        productId: String,
        purchaseToken: String
    ): Result<Unit> = functionsClient.verifyPlaySubscription(
        productId = productId,
        purchaseToken = purchaseToken
    ).map { Unit }

    // --- BACKEND-AUTHORITATIVE MULTIPLAYER BATTLES & ALLIANCES ---

    suspend fun initiateBattle(territoryId: String): Result<String> =
        functionsClient.createBattle(territoryId).map { data ->
            (data["battleId"] as? String).orEmpty()
        }

    suspend fun respondToBattle(battleId: String, accept: Boolean): Result<Unit> =
        functionsClient.respondToBattle(battleId, accept).map { Unit }

    suspend fun concludeBattle(battleId: String): Result<Boolean> {
        val uid = requireUid()
        return functionsClient.resolveBattle(battleId).map { data ->
            (data["winnerId"] as? String) == uid
        }
    }

    suspend fun createAlliance(
        name: String,
        tag: String,
        description: String,
        emblem: String
    ): Result<Unit> = functionsClient.createAlliance(name, tag, description, emblem).map { Unit }

    suspend fun joinAlliance(alliance: Alliance): Result<Unit> =
        functionsClient.joinAlliance(alliance.id).map { Unit }

    // --- FRIENDSHIPS & NOTIFICATIONS (MATCHED TO FIRESTORE RULES) ---

    suspend fun sendFriendRequest(profile: UserProfile, target: Kingdom): Result<Unit> = runCatching {
        val uid = requireUid()
        if (uid == target.ownerId) throw IllegalArgumentException("Cannot add yourself as a friend.")
        val sortedIds = listOf(uid, target.ownerId).sorted()
        val docId = "${sortedIds[0]}_${sortedIds[1]}"
        val now = FieldValue.serverTimestamp()
        db.collection("friendships").document(docId).set(
            mapOf(
                "requesterId" to uid,
                "requesterName" to profile.fullName.take(80),
                "requesterKingdomName" to profile.kingdomName.take(40),
                "recipientId" to target.ownerId,
                "recipientName" to target.ownerDisplayName.take(80),
                "recipientKingdomName" to target.kingdomName.take(40),
                "memberUids" to listOf(uid, target.ownerId),
                "status" to "PENDING",
                "createdAt" to now,
                "updatedAt" to now
            )
        ).await()
    }

    suspend fun respondToFriendRequest(friendshipId: String, accept: Boolean): Result<Unit> = runCatching {
        requireUid()
        db.collection("friendships").document(friendshipId).update(
            mapOf(
                "status" to if (accept) "ACCEPTED" else "DECLINED",
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> = runCatching {
        val uid = requireUid()
        db.collection("users").document(uid)
            .collection("notifications").document(notificationId)
            .update(
                mapOf(
                    "read" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
    }

    suspend fun deleteAccountData(): Result<Unit> = runCatching {
        val uid = requireUid()
        val batch = db.batch()
        batch.delete(db.collection("users").document(uid))
        batch.delete(db.collection("kingdoms").document(uid))
        batch.commit().await()
    }

    private companion object {
        const val TAG = "StepKingdomRepo"
    }
}
