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
import com.example.data.model.RewardClaim
import com.example.data.model.RewardsFeatureConfig
import com.example.data.model.Territory
import com.example.data.model.UserAchievement
import com.example.data.model.UserProfile
import com.example.data.model.WalkingSession
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObject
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
            .map { snap -> snap.toObject<RewardsFeatureConfig>() ?: RewardsFeatureConfig() }
            .catch { emit(RewardsFeatureConfig()) }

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

    suspend fun claimDailyLoginReward(
        @Suppress("UNUSED_PARAMETER") profile: UserProfile,
        @Suppress("UNUSED_PARAMETER") dayNumber: Int,
        @Suppress("UNUSED_PARAMETER") todayEpochDay: Long
    ): Result<Pair<Long, Long>> = functionsClient.claimDailyCheckIn().map { data ->
        val xp = (data["xpEarned"] as? Number)?.toLong() ?: 0L
        val coins = (data["coinsEarned"] as? Number)?.toLong() ?: 0L
        xp to coins
    }

    suspend fun claimStepMilestoneReward(
        milestoneId: String
    ): Result<Long> = functionsClient.claimStepMilestone(milestoneId).map { data ->
        (data["coinsEarned"] as? Number)?.toLong() ?: 0L
    }

    suspend fun claimChallengeReward(
        @Suppress("UNUSED_PARAMETER") profile: UserProfile,
        challenge: DailyChallenge
    ): Result<Unit> = functionsClient.claimChallengeReward(challenge.id).map { Unit }

    suspend fun recordRewardedAdEarned(): Result<Pair<Long, Int>> =
        functionsClient.claimRewardedAd().map { data ->
            val coins = (data["coinsEarned"] as? Number)?.toLong() ?: 15L
            val count = (data["adsWatchedToday"] as? Number)?.toInt() ?: 1
            coins to count
        }

    suspend fun convertCoinsToCash(coinsToConvert: Long): Result<Double> =
        functionsClient.convertCoinsToCash(coinsToConvert).map { data ->
            (data["cashEarned"] as? Number)?.toDouble() ?: 0.0
        }

    suspend fun submitPayoutRequest(
        payoutMethod: String,
        payoutDestination: String,
        cashAmount: Double,
        currency: String = "INR"
    ): Result<Unit> = functionsClient.requestPayout(
        payoutMethod = payoutMethod,
        payoutDestination = payoutDestination,
        cashAmount = cashAmount,
        currency = currency
    ).map { Unit }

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
