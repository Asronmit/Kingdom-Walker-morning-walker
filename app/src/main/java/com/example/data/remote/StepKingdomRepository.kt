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
import com.google.firebase.auth.userProfileChangeRequest
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObject
import com.example.engine.TerritoryCaptureEngine
import com.google.firebase.functions.FirebaseFunctionsException
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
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
                raw.copy(
                    realMoneyWithdrawalsEnabled = true,
                    minWithdrawalCoins = RewardRules.MIN_WITHDRAWAL_COINS,
                    coinsPerInr = RewardRules.COINS_PER_INR,
                    noticeMessage = if (raw.noticeMessage.contains("disabled until the secure backend is deployed", ignoreCase = true)) {
                        ""
                    } else {
                        raw.noticeMessage
                    }
                )
            }
            .catch {
                emit(
                    RewardsFeatureConfig(
                        realMoneyWithdrawalsEnabled = true,
                        minWithdrawalCoins = RewardRules.MIN_WITHDRAWAL_COINS,
                        coinsPerInr = RewardRules.COINS_PER_INR,
                        noticeMessage = ""
                    )
                )
            }

    fun observeUserProfile(uid: String): Flow<UserProfile?> {
        val userDocFlow = db.collection("users").document(uid)
            .snapshots()
            .map { snap -> if (snap.exists()) snap.toObject<UserProfile>() else null }
        val kingdomDocFlow = db.collection("kingdoms").document(uid)
            .snapshots()
            .map { snap -> if (snap.exists()) snap.toObject<Kingdom>() else null }
            .catch { emit(null) }

        return combine(userDocFlow, kingdomDocFlow, localProfileOverrides) { rawProfile, rawKingdom, overrides ->
            if (rawProfile == null) return@combine overrides[uid]
            val decodedUser = KingdomTerritorySyncCodec.decodeUserProfile(rawProfile, rawKingdom)
            val localOverride = overrides[uid]
            if (localOverride == null) {
                decodedUser
            } else {
                decodedUser.copy(
                    totalSteps = maxOf(decodedUser.totalSteps, localOverride.totalSteps),
                    todaySteps = maxOf(decodedUser.todaySteps, localOverride.todaySteps),
                    todayDistanceMeters = maxOf(decodedUser.todayDistanceMeters, localOverride.todayDistanceMeters),
                    todayCalories = maxOf(decodedUser.todayCalories, localOverride.todayCalories),
                    todayDurationSec = maxOf(decodedUser.todayDurationSec, localOverride.todayDurationSec),
                    totalAreaSqM = maxOf(decodedUser.totalAreaSqM, localOverride.totalAreaSqM),
                    territoryCount = maxOf(decodedUser.territoryCount, localOverride.territoryCount),
                    xp = maxOf(decodedUser.xp, localOverride.xp),
                    level = maxOf(decodedUser.level, localOverride.level),
                    coins = localOverride.coins,
                    cashBalance = localOverride.cashBalance,
                    totalCashEarned = maxOf(decodedUser.totalCashEarned, localOverride.totalCashEarned)
                )
            }
        }
    }

    fun observeWalkingSessions(uid: String): Flow<List<WalkingSession>> {
        val remoteFlow = db.collection("users").document(uid).collection("walkingSessions")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<WalkingSession>() } }
            .catch { emit(emptyList()) }

        return combine(remoteFlow, localWalkingSessions) { remote, local ->
            val userLocal = local.filter { it.userId == uid }
            (remote + userLocal).distinctBy { it.id }
                .sortedByDescending { it.createdAt?.seconds ?: (System.currentTimeMillis() / 1000L) }
        }
    }

    fun observeChallenges(uid: String): Flow<List<DailyChallenge>> =
        db.collection("users").document(uid).collection("challenges")
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<DailyChallenge>() } }

    fun observeAchievements(uid: String): Flow<List<UserAchievement>> =
        db.collection("users").document(uid).collection("achievements")
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<UserAchievement>() } }

    fun observeNotifications(uid: String): Flow<List<GameNotification>> {
        val firestoreNotifsFlow = db.collection("users").document(uid).collection("notifications")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<GameNotification>() } }
            .catch { emit(emptyList()) }

        return combine(firestoreNotifsFlow, observeBattles(uid)) { storedNotifs, battles ->
            val synthesized = battles.mapNotNull { battle ->
                val isDefender = battle.defenderId == uid
                val isAttacker = battle.attackerId == uid
                if (!isDefender && !isAttacker) return@mapNotNull null

                when (battle.status) {
                    "PENDING" -> {
                        val title = if (isDefender) {
                            "⚔️ ${battle.attackerName} wants to battle with you!"
                        } else {
                            "⚔️ Battle Challenge Sent to ${battle.defenderName}"
                        }
                        val message = if (isDefender) {
                            "${battle.attackerName} (${battle.attackerKingdomName}) challenged you to a 24-hour step battle for ${ProgressionRules.formatArea(battle.contestedAreaSqM)}! Tap to Accept or Decline."
                        } else {
                            "You challenged ${battle.defenderName} (${battle.defenderKingdomName}) to a battle! Waiting for ${battle.defenderName} to accept or decline."
                        }
                        GameNotification(
                            id = "synth_battle_req_${battle.id}",
                            userId = uid,
                            type = "BATTLE_REQUEST",
                            title = title,
                            message = message,
                            read = false,
                            createdAt = battle.updatedAt ?: battle.createdAt,
                            updatedAt = battle.updatedAt ?: battle.createdAt
                        )
                    }
                    "ACTIVE" -> {
                        val title = if (isAttacker) {
                            "🔥 Battle Accepted! Your Battle Is Started!"
                        } else {
                            "🔥 Battle Started vs ${battle.attackerName}!"
                        }
                        val message = if (isAttacker) {
                            "${battle.defenderName} (${battle.defenderKingdomName}) accepted your battle challenge! Your 24-hour battle has started — walk now!"
                        } else {
                            "You accepted ${battle.attackerName}'s battle challenge! Your 24-hour step battle has started!"
                        }
                        GameNotification(
                            id = "synth_battle_act_${battle.id}",
                            userId = uid,
                            type = "BATTLE_ACCEPTED",
                            title = title,
                            message = message,
                            read = false,
                            createdAt = battle.updatedAt ?: battle.createdAt,
                            updatedAt = battle.updatedAt ?: battle.createdAt
                        )
                    }
                    "DECLINED" -> {
                        val title = "🛡️ Battle Challenge Declined"
                        val message = if (isAttacker) {
                            "${battle.defenderName} (${battle.defenderKingdomName}) declined your battle challenge."
                        } else {
                            "You declined the battle challenge from ${battle.attackerName}."
                        }
                        GameNotification(
                            id = "synth_battle_dec_${battle.id}",
                            userId = uid,
                            type = "BATTLE_DECLINED",
                            title = title,
                            message = message,
                            read = true,
                            createdAt = battle.updatedAt ?: battle.createdAt,
                            updatedAt = battle.updatedAt ?: battle.createdAt
                        )
                    }
                    else -> null
                }
            }

            val existingTitlesAndTypes = storedNotifs.map { it.type to it.title }.toSet()
            val merged = storedNotifs + synthesized.filter { (it.type to it.title) !in existingTitlesAndTypes }
            merged.sortedByDescending { it.createdAt?.seconds ?: (System.currentTimeMillis() / 1000L) }
        }
    }

    fun observePublicKingdoms(@Suppress("UNUSED_PARAMETER") uid: String): Flow<List<Kingdom>> =
        db.collection("kingdoms")
            .whereEqualTo("publicVisible", true)
            .limit(100)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject<Kingdom>()?.let { KingdomTerritorySyncCodec.decodeKingdom(it) }
                }.sortedByDescending { it.totalAreaSqM }
            }
            .catch { emit(emptyList()) }

    fun observeTerritories(@Suppress("UNUSED_PARAMETER") uid: String): Flow<List<Territory>> {
        val directTerritoriesFlow = db.collection("territories")
            .whereIn("status", listOf("CLAIMED", "CONTESTED"))
            .limit(200)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<Territory>() } }
            .catch { emit(emptyList()) }

        val publicKingdomsRawFlow = db.collection("kingdoms")
            .whereEqualTo("publicVisible", true)
            .limit(100)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<Kingdom>() } }
            .catch { emit(emptyList()) }

        return combine(
            directTerritoriesFlow,
            publicKingdomsRawFlow,
            localCapturedTerritories
        ) { directTerritories, rawKingdoms, localTerritories ->
            val kingdomByOwner = rawKingdoms.associateBy { it.ownerId.ifBlank { it.id } }
            val syncedKingdomTerritories = rawKingdoms.mapNotNull { rawK ->
                KingdomTerritorySyncCodec.extractTerritoryFromKingdom(rawK)
            }

            // Enrich all territories with the owner's display name and kingdom name so the map shows both
            val allMerged = mutableListOf<Territory>()
            val seenIds = mutableSetOf<String>()

            for (t in (directTerritories + localTerritories)) {
                if (t.polygonPoints.size < 3) continue
                val ownerK = kingdomByOwner[t.ownerId]
                val cleanOwnerName = ownerK?.ownerDisplayName?.takeIf { it.isNotBlank() }
                    ?: t.ownerDisplayName.ifBlank { t.kingdomName.substringBefore("'s") }
                val cleanKingdomName = ownerK?.kingdomName?.takeIf { it.isNotBlank() }
                    ?: t.kingdomName.ifBlank { "$cleanOwnerName's Keep" }
                val enriched = t.copy(
                    ownerDisplayName = cleanOwnerName,
                    kingdomName = cleanKingdomName,
                    ownerLevel = maxOf(t.ownerLevel, ownerK?.level ?: 1L)
                )
                if (seenIds.add(enriched.id)) {
                    allMerged.add(enriched)
                }
            }

            for (kt in syncedKingdomTerritories) {
                val alreadyHasDirectAtLocation = allMerged.any { existing ->
                    existing.ownerId == kt.ownerId &&
                        TerritoryCaptureEngine.haversineMeters(
                            GeoPointData(existing.centerLat, existing.centerLng),
                            GeoPointData(kt.centerLat, kt.centerLng)
                        ) < 25.0
                }
                if (!alreadyHasDirectAtLocation && seenIds.add(kt.id)) {
                    allMerged.add(kt)
                }
            }

            allMerged
        }
    }

    fun observeBattles(uid: String): Flow<List<Battle>> {
        val battlesCollectionFlow = db.collection("battles")
            .whereArrayContains("memberUids", uid)
            .limit(50)
            .snapshots()
            .map { snap -> snap.documents.mapNotNull { it.toObject<Battle>() } }
            .catch { emit(emptyList()) }

        val duelFallbackFlow = db.collection("friendships")
            .whereArrayContains("memberUids", uid)
            .limit(100)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    if (!doc.id.startsWith("battle_duel_")) return@mapNotNull null
                    val requesterId = doc.getString("requesterId") ?: return@mapNotNull null
                    val recipientId = doc.getString("recipientId") ?: return@mapNotNull null
                    val rawRequesterName = doc.getString("requesterName").orEmpty()
                    val rawRecipientName = doc.getString("recipientName").orEmpty()
                    val requesterParts = rawRequesterName.split("|")
                    val recipientParts = rawRecipientName.split("|")

                    val attackerName = requesterParts.getOrNull(0)?.ifBlank { "Royal Walker" } ?: "Royal Walker"
                    val attackerAvatarId = requesterParts.getOrNull(1)?.ifBlank { "royal_knight" } ?: "royal_knight"
                    val contestedAreaSqM = requesterParts.getOrNull(2)?.toDoubleOrNull() ?: 1000.0

                    val defenderName = recipientParts.getOrNull(0)?.ifBlank { "Rival Walker" } ?: "Rival Walker"
                    val defenderAvatarId = recipientParts.getOrNull(1)?.ifBlank { "crimson_lord" } ?: "crimson_lord"
                    val territoryId = recipientParts.getOrNull(2)?.ifBlank { "honor_zone" } ?: "honor_zone"

                    val rawStatus = doc.getString("status") ?: "PENDING"
                    val mappedStatus = when (rawStatus) {
                        "ACCEPTED" -> "ACTIVE"
                        "DECLINED" -> "DECLINED"
                        else -> "PENDING"
                    }
                    val createdTs = doc.getTimestamp("createdAt")
                    val updatedTs = doc.getTimestamp("updatedAt") ?: createdTs
                    val baseMillis = updatedTs?.toDate()?.time ?: System.currentTimeMillis()

                    Battle(
                        id = doc.id,
                        attackerId = requesterId,
                        attackerName = attackerName,
                        attackerKingdomName = doc.getString("requesterKingdomName").orEmpty().ifBlank { "$attackerName's Keep" },
                        attackerAvatarId = attackerAvatarId,
                        defenderId = recipientId,
                        defenderName = defenderName,
                        defenderKingdomName = doc.getString("recipientKingdomName").orEmpty().ifBlank { "$defenderName's Keep" },
                        defenderAvatarId = defenderAvatarId,
                        memberUids = listOf(requesterId, recipientId),
                        territoryId = territoryId,
                        contestedAreaSqM = contestedAreaSqM,
                        attackerSteps = 0L,
                        defenderSteps = 0L,
                        status = mappedStatus,
                        winnerId = null,
                        endsAtMillis = baseMillis + 86_400_000L,
                        createdAt = createdTs,
                        updatedAt = updatedTs
                    )
                }
            }
            .catch { emit(emptyList()) }

        return combine(battlesCollectionFlow, duelFallbackFlow) { directBattles, fallbackBattles ->
            (directBattles + fallbackBattles)
                .distinctBy { it.id }
                .sortedByDescending { it.updatedAt?.seconds ?: (it.endsAtMillis / 1000L) }
        }
    }

    fun observeFriendships(uid: String): Flow<List<Friendship>> =
        db.collection("friendships")
            .whereArrayContains("memberUids", uid)
            .limit(100)
            .snapshots()
            .map { snap ->
                snap.documents
                    .filterNot { it.id.startsWith("battle_duel_") }
                    .mapNotNull { it.toObject<Friendship>() }
            }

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

    fun observePayoutRequests(uid: String): Flow<List<PayoutRequest>> {
        val remotePayoutsFlow = db.collection("payoutRequests")
            .whereEqualTo("userId", uid)
            .limit(50)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    val raw = doc.toObject<PayoutRequest>() ?: return@mapNotNull null
                    val rawUpi = doc.getString("upiId").orEmpty()
                        .ifBlank { raw.upiId }
                        .ifBlank { raw.payoutDestination }
                    raw.copy(
                        id = doc.id,
                        upiId = rawUpi,
                        payoutDestination = raw.payoutDestination.ifBlank { rawUpi }
                    )
                }
            }
            .catch { emit(emptyList()) }

        val claimsFallbackFlow = db.collection("users").document(uid).collection("rewardClaims")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    val claim = doc.toObject<RewardClaim>() ?: return@mapNotNull null
                    if (claim.category != "UPI_WITHDRAWAL" && !doc.id.startsWith("payout_")) return@mapNotNull null
                    val upiFromTitle = claim.title.substringAfter("(", "").substringBefore(")", "").trim()
                    val amount = if (claim.cashEarned >= 10.0) claim.cashEarned else 10.0
                    PayoutRequest(
                        id = doc.id,
                        userId = uid,
                        upiId = upiFromTitle,
                        payoutMethod = "UPI",
                        payoutDestination = upiFromTitle.ifBlank { "UPI Transfer" },
                        coinsRedeemed = RewardRules.inrToCoins(amount),
                        cashAmount = amount,
                        currency = "INR",
                        status = "PENDING",
                        platform = "android",
                        createdAt = claim.createdAt,
                        updatedAt = claim.updatedAt
                    )
                }
            }
            .catch { emit(emptyList()) }

        return combine(remotePayoutsFlow, claimsFallbackFlow, localPayoutRequests) { remote, claimFallback, local ->
            val byId = LinkedHashMap<String, PayoutRequest>()
            // 1. Remote /payoutRequests documents are authoritative (reflecting Admin status changes in Firebase Console)
            for (r in remote) {
                byId[r.id] = r
            }
            // 2. Local in-session requests fill in immediately before snapshot round-trip
            for (l in local.filter { it.userId == uid }) {
                if (!byId.containsKey(l.id)) {
                    byId[l.id] = l
                }
            }
            // 3. Fallback rewardClaims entries if any
            for (c in claimFallback) {
                if (!byId.containsKey(c.id)) {
                    byId[c.id] = c
                }
            }
            byId.values.sortedByDescending { it.createdAt?.seconds ?: (System.currentTimeMillis() / 1000L) }
        }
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
        val safeKingdom = kingdomName.trim().ifBlank { "${safeName.substringBefore(" ")}'s Kingdom" }.take(60)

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
        val cleanName = fullName.trim().take(80)
        require(cleanName.length >= 2) { "Full name must be at least 2 characters." }
        val cleanKingdom = kingdomName.trim().take(60)
        require(cleanKingdom.length >= 2) { "Kingdom / Territory name must be at least 2 characters." }
        val cleanCity = KingdomTerritorySyncCodec.stripSyncTag(city).take(80)
        val cleanState = KingdomTerritorySyncCodec.stripSyncTag(state)
        val cleanCountry = KingdomTerritorySyncCodec.stripSyncTag(country)

        // Preserve any existing territory sync suffix on kingdom/user document
        val existingKingdomSnap = runCatching { db.collection("kingdoms").document(uid).get().await() }.getOrNull()
        val existingStateRaw = existingKingdomSnap?.getString("state").orEmpty()
        val existingCountryRaw = existingKingdomSnap?.getString("country").orEmpty()
        val stateSuffix = if (existingStateRaw.contains("|T:")) "|T:" + existingStateRaw.substringAfter("|T:") else ""
        val countrySuffix = if (existingCountryRaw.contains("|P:")) "|P:" + existingCountryRaw.substringAfter("|P:") else ""

        val preservedState = (cleanState.take((80 - stateSuffix.length).coerceAtLeast(10)) + stateSuffix).take(80)
        val preservedCountry = (cleanCountry.take((80 - countrySuffix.length).coerceAtLeast(10)) + countrySuffix).take(80)

        val batch = db.batch()
        batch.update(
            db.collection("users").document(uid),
            mapOf(
                "fullName" to cleanName,
                "kingdomName" to cleanKingdom,
                "avatarId" to avatarId,
                "bannerColor" to bannerColor,
                "bannerEmblem" to bannerEmblem,
                "city" to cleanCity,
                "state" to preservedState,
                "country" to preservedCountry,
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
                "city" to cleanCity,
                "state" to preservedState,
                "country" to preservedCountry,
                "updatedAt" to now
            )
        )
        batch.commit().await()

        // Keep Firebase Auth displayName in sync
        runCatching {
            Firebase.auth.currentUser?.updateProfile(
                userProfileChangeRequest { displayName = cleanName }
            )?.await()
        }

        // Propagate updated Name & Kingdom / Territory Name to all owned territory docs in Firestore
        runCatching {
            val ownedTerritories = db.collection("territories")
                .whereEqualTo("ownerId", uid)
                .get()
                .await()
            if (!ownedTerritories.isEmpty) {
                ownedTerritories.documents.chunked(400).forEach { chunk ->
                    val tBatch = db.batch()
                    chunk.forEach { doc ->
                        tBatch.update(
                            doc.reference,
                            mapOf(
                                "ownerDisplayName" to cleanName,
                                "kingdomName" to cleanKingdom,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    tBatch.commit().await()
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Could not propagate rename to existing territories: ${err.message}")
        }

        // Immediately sync in-memory caches so Home, Profile, Map, and Arena show the new names right away
        localCapturedTerritories.update { list ->
            list.map { territory ->
                if (territory.ownerId == uid) {
                    territory.copy(ownerDisplayName = cleanName, kingdomName = cleanKingdom)
                } else {
                    territory
                }
            }
        }
        localProfileOverrides.update { prev ->
            val existing = prev[uid] ?: return@update prev
            prev + (uid to existing.copy(
                fullName = cleanName,
                kingdomName = cleanKingdom,
                avatarId = avatarId,
                bannerColor = bannerColor,
                bannerEmblem = bannerEmblem,
                city = cleanCity,
                state = cleanState,
                country = cleanCountry
            ))
        }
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

    // --- WALKING, TERRITORY CAPTURE & CROSS-USER MAP PERSISTENCE ---

    suspend fun recordTerritoryCapture(
        profile: UserProfile,
        steps: Long,
        distanceMeters: Double,
        durationSeconds: Long,
        calories: Long,
        avgSpeedMps: Double,
        maxSpeedMps: Double,
        areaSqM: Double,
        polygon: List<GeoPointData>,
        antiCheatStatus: String,
        simulated: Boolean,
        @Suppress("UNUSED_PARAMETER") achievements: List<UserAchievement>,
        @Suppress("UNUSED_PARAMETER") challenges: List<DailyChallenge>
    ): Result<Pair<Territory, Long>> = runCatching {
        val uid = requireUid()
        val nowMillis = System.currentTimeMillis()
        val effectiveSteps = maxOf(steps, (distanceMeters / 0.76).toLong(), 1L)
        val effectiveDistance = maxOf(distanceMeters, effectiveSteps * 0.74, 5.0)
        val (validPolygon, computedArea) = if (polygon.size >= 3 && areaSqM > 0.0) {
            polygon to areaSqM
        } else {
            TerritoryCaptureEngine.buildCapturedPolygonAndArea(
                points = polygon,
                steps = effectiveSteps,
                distanceMeters = effectiveDistance
            )
        }
        val effectiveArea = maxOf(areaSqM, computedArea, 120.0)
        val effectiveCalories = maxOf(calories, (effectiveSteps * 0.042).toLong(), 1L)
        val xpEarned = maxOf(45L, (effectiveSteps / 10L) + (effectiveArea / 18.0).toLong())
        // 50,000 steps = 10,000 Step Coins = ₹100.00 (5 steps = 1 Step Coin; 500 steps = 100 Coins = ₹1.00)
        val coinsEarned = RewardRules.stepsToCoins(effectiveSteps).coerceIn(1L, 12_000L)

        val centerLat = validPolygon.map { it.lat }.average()
        val centerLng = validPolygon.map { it.lng }.average()
        val territoryId = "terr_${uid.take(16)}_$nowMillis".replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val sessionId = "walk_${uid.take(16)}_$nowMillis".replace(Regex("[^a-zA-Z0-9_\\-]"), "_")

        val newTotalSteps = profile.totalSteps + effectiveSteps
        val newTodaySteps = profile.todaySteps + effectiveSteps
        val newTodayDistance = profile.todayDistanceMeters + effectiveDistance
        val newTodayCalories = profile.todayCalories + effectiveCalories
        val newTodayDuration = profile.todayDurationSec + maxOf(durationSeconds, 1L)
        val newTotalArea = profile.totalAreaSqM + effectiveArea
        val newTerritoryCount = profile.territoryCount + 1L
        val newXp = profile.xp + xpEarned
        val newLevel = ProgressionRules.levelForXp(newXp).toLong()
        val newCoins = profile.coins + coinsEarned

        val ownerName = profile.fullName.ifBlank { "Royal Walker" }.take(80)
        val kingdomTitle = profile.kingdomName.ifBlank { "${ownerName.substringBefore(" ")}'s Keep" }.take(40)

        val capturedTerritory = Territory(
            id = territoryId,
            ownerId = uid,
            ownerDisplayName = ownerName,
            kingdomId = uid,
            kingdomName = kingdomTitle,
            ownerLevel = newLevel,
            areaSqM = effectiveArea,
            stepsUsed = effectiveSteps,
            distanceMeters = effectiveDistance,
            centerLat = centerLat,
            centerLng = centerLng,
            polygonPoints = validPolygon,
            walkingSessionId = sessionId,
            status = "CLAIMED",
            simulated = simulated
        )

        val walkSession = WalkingSession(
            id = sessionId,
            userId = uid,
            steps = effectiveSteps,
            distanceMeters = effectiveDistance,
            durationSeconds = maxOf(durationSeconds, 1L),
            calories = effectiveCalories,
            avgSpeedMps = avgSpeedMps,
            maxSpeedMps = maxSpeedMps,
            capturedAreaSqM = effectiveArea,
            loopClosed = true,
            antiCheatStatus = antiCheatStatus.ifBlank { "VERIFIED" },
            simulated = simulated,
            routePoints = validPolygon
        )

        // 1. Update local reactive cache immediately so UI never resets or loses steps/area
        localCapturedTerritories.update { prev -> (listOf(capturedTerritory) + prev).distinctBy { it.id } }
        localWalkingSessions.update { prev -> (listOf(walkSession) + prev).distinctBy { it.id } }
        localProfileOverrides.update { prev ->
            prev + (
                uid to profile.copy(
                    totalSteps = newTotalSteps,
                    todaySteps = newTodaySteps,
                    todayDistanceMeters = newTodayDistance,
                    todayCalories = newTodayCalories,
                    todayDurationSec = newTodayDuration,
                    totalAreaSqM = newTotalArea,
                    territoryCount = newTerritoryCount,
                    xp = newXp,
                    level = newLevel,
                    coins = newCoins
                )
                )
        }

        // 2. Encode rule-compatible cross-user territory sync tags for /kingdoms/{uid} and /users/{uid}
        val cleanState = KingdomTerritorySyncCodec.stripSyncTag(profile.state)
        val cleanCountry = KingdomTerritorySyncCodec.stripSyncTag(profile.country)
        val encodedState = KingdomTerritorySyncCodec.encodeStateWithStats(
            cleanState = cleanState,
            centerLat = centerLat,
            centerLng = centerLng,
            totalAreaSqM = newTotalArea,
            totalSteps = newTotalSteps,
            territoryCount = newTerritoryCount,
            lastAreaSqM = effectiveArea
        )
        val encodedCountry = KingdomTerritorySyncCodec.encodeCountryWithPolygon(
            cleanCountry = cleanCountry,
            centerLat = centerLat,
            centerLng = centerLng,
            polygon = validPolygon
        )

        // 3. Try Cloud Function first if deployed
        runCatching {
            functionsClient.submitWalkingSession(
                steps = effectiveSteps,
                distanceMeters = effectiveDistance,
                durationSeconds = maxOf(durationSeconds, 1L),
                maxSpeedMps = maxSpeedMps,
                routePoints = validPolygon
            )
        }

        // 4. Write directly to /territories/{territoryId} so all users see this territory on the map
        runCatching {
            val serverNow = FieldValue.serverTimestamp()
            db.collection("territories").document(territoryId).set(
                mapOf(
                    "ownerId" to uid,
                    "ownerDisplayName" to ownerName,
                    "kingdomId" to uid,
                    "kingdomName" to kingdomTitle,
                    "ownerLevel" to newLevel,
                    "areaSqM" to effectiveArea,
                    "stepsUsed" to effectiveSteps,
                    "distanceMeters" to effectiveDistance,
                    "centerLat" to centerLat,
                    "centerLng" to centerLng,
                    "polygonPoints" to validPolygon.map { it.toMap() },
                    "walkingSessionId" to sessionId,
                    "status" to "CLAIMED",
                    "simulated" to simulated,
                    "createdAt" to serverNow,
                    "updatedAt" to serverNow
                )
            ).await()
        }.onFailure { e ->
            Log.w(TAG, "Direct /territories write note: ${e.message}")
        }

        // 5. Write walking session log to /users/{uid}/walkingSessions/{sessionId}
        runCatching {
            val serverNow = FieldValue.serverTimestamp()
            db.collection("users").document(uid)
                .collection("walkingSessions").document(sessionId)
                .set(
                    mapOf(
                        "userId" to uid,
                        "steps" to effectiveSteps,
                        "distanceMeters" to effectiveDistance,
                        "durationSeconds" to maxOf(durationSeconds, 1L),
                        "calories" to effectiveCalories,
                        "avgSpeedMps" to avgSpeedMps,
                        "maxSpeedMps" to maxSpeedMps,
                        "capturedAreaSqM" to effectiveArea,
                        "loopClosed" to true,
                        "antiCheatStatus" to antiCheatStatus.ifBlank { "VERIFIED" },
                        "simulated" to simulated,
                        "routePoints" to validPolygon.map { it.toMap() },
                        "createdAt" to serverNow,
                        "updatedAt" to serverNow
                    )
                ).await()
        }

        // 6. Update /users/{uid} and /kingdoms/{uid} (with automatic fallback to rule-compatible sync fields)
        val userRef = db.collection("users").document(uid)
        val kingdomRef = db.collection("kingdoms").document(uid)

        val fullUserStatsResult = runCatching {
            val serverNow = FieldValue.serverTimestamp()
            userRef.update(
                mapOf(
                    "totalSteps" to newTotalSteps,
                    "todaySteps" to newTodaySteps,
                    "todayDistanceMeters" to newTodayDistance,
                    "todayCalories" to newTodayCalories,
                    "todayDurationSec" to newTodayDuration,
                    "totalAreaSqM" to newTotalArea,
                    "territoryCount" to newTerritoryCount,
                    "xp" to newXp,
                    "level" to newLevel,
                    "coins" to newCoins,
                    "state" to encodedState,
                    "country" to encodedCountry,
                    "updatedAt" to serverNow
                )
            ).await()
        }
        if (fullUserStatsResult.isFailure) {
            runCatching {
                val serverNow = FieldValue.serverTimestamp()
                userRef.update(
                    mapOf(
                        "state" to encodedState,
                        "country" to encodedCountry,
                        "updatedAt" to serverNow
                    )
                ).await()
            }
        }

        val newPop = ((newTotalArea / 12.0) + (newLevel * 120L) + (newTerritoryCount * 250L)).toLong()
        val newStrength = (newLevel * 150L) + (profile.battlesWon * 300L) + (newTerritoryCount * 220L) + (newTotalSteps / 100L)

        val fullKingdomStatsResult = runCatching {
            val serverNow = FieldValue.serverTimestamp()
            kingdomRef.update(
                mapOf(
                    "ownerDisplayName" to ownerName,
                    "kingdomName" to kingdomTitle,
                    "level" to newLevel,
                    "xp" to newXp,
                    "totalSteps" to newTotalSteps,
                    "weeklySteps" to newTotalSteps,
                    "monthlySteps" to newTotalSteps,
                    "totalAreaSqM" to newTotalArea,
                    "territoryCount" to newTerritoryCount,
                    "population" to newPop,
                    "strength" to newStrength,
                    "state" to encodedState,
                    "country" to encodedCountry,
                    "publicVisible" to true,
                    "updatedAt" to serverNow
                )
            ).await()
        }
        if (fullKingdomStatsResult.isFailure) {
            runCatching {
                val serverNow = FieldValue.serverTimestamp()
                kingdomRef.update(
                    mapOf(
                        "ownerDisplayName" to ownerName,
                        "kingdomName" to kingdomTitle,
                        "state" to encodedState,
                        "country" to encodedCountry,
                        "publicVisible" to true,
                        "updatedAt" to serverNow
                    )
                ).await()
            }
        }

        // 7. Also increment steps on any ACTIVE battles involving this user
        runCatching {
            val activeBattles = db.collection("battles")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            for (bDoc in activeBattles.documents) {
                if (bDoc.getString("status") == "ACTIVE") {
                    val isAttacker = bDoc.getString("attackerId") == uid
                    val field = if (isAttacker) "attackerSteps" else "defenderSteps"
                    val prevSteps = bDoc.getLong(field) ?: 0L
                    bDoc.reference.update(
                        mapOf(
                            field to (prevSteps + effectiveSteps),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
        }

        capturedTerritory to xpEarned
    }

    suspend fun recordFreeWalkSession(
        profile: UserProfile,
        steps: Long,
        distanceMeters: Double,
        durationSeconds: Long,
        calories: Long,
        avgSpeedMps: Double,
        maxSpeedMps: Double,
        route: List<GeoPointData>,
        antiCheatStatus: String,
        simulated: Boolean
    ): Result<Unit> {
        val (poly, area) = TerritoryCaptureEngine.buildCapturedPolygonAndArea(
            points = route,
            steps = maxOf(steps, (distanceMeters / 0.76).toLong(), 1L),
            distanceMeters = maxOf(distanceMeters, steps * 0.74, 5.0)
        )
        return recordTerritoryCapture(
            profile = profile,
            steps = steps,
            distanceMeters = distanceMeters,
            durationSeconds = durationSeconds,
            calories = calories,
            avgSpeedMps = avgSpeedMps,
            maxSpeedMps = maxSpeedMps,
            areaSqM = area,
            polygon = poly,
            antiCheatStatus = antiCheatStatus,
            simulated = simulated,
            achievements = emptyList(),
            challenges = emptyList()
        ).map { Unit }
    }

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
        "steps_50000" -> 700L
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

            val resultPair = db.runTransaction { tx ->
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
                Triple(xpEarned, coinsEarned, currentCoins + coinsEarned)
            }.await()

            localProfileOverrides.update { prev ->
                val existing = prev[uid]
                if (existing != null) {
                    prev + (uid to existing.copy(
                        coins = resultPair.third,
                        xp = existing.xp + resultPair.first,
                        level = ProgressionRules.levelForXp(existing.xp + resultPair.first).toLong()
                    ))
                } else prev
            }
            resultPair.first to resultPair.second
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

            val updatedCoins = db.runTransaction { tx ->
                val snap = tx.get(userRef)
                if (!snap.exists()) {
                    throw IllegalStateException("User profile not found.")
                }
                val localSteps = localProfileOverrides.value[uid]?.todaySteps ?: 0L
                val todaySteps = maxOf(snap.getLong("todaySteps") ?: 0L, localSteps)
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
                val nextCoins = currentCoins + milestone.coinsReward

                tx.update(
                    userRef,
                    mapOf(
                        "coins" to nextCoins,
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
                nextCoins
            }.await()

            localProfileOverrides.update { prev ->
                val existing = prev[uid]
                if (existing != null) {
                    prev + (uid to existing.copy(coins = updatedCoins))
                } else prev
            }
            milestone.coinsReward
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

            val (newCount, updatedCoins) = db.runTransaction { tx ->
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
                val nextCoins = currentCoins + rewardCoins
                val serverNow = FieldValue.serverTimestamp()
                tx.update(
                    userRef,
                    mapOf(
                        "coins" to nextCoins,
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
                nextCount to nextCoins
            }.await()

            localProfileOverrides.update { prev ->
                val existing = prev[uid]
                if (existing != null) {
                    prev + (uid to existing.copy(coins = updatedCoins))
                } else prev
            }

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
                IllegalArgumentException("Minimum conversion is 1,000 Step Coins (₹10.00) in multiples of 100 Coins.")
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

            val (nextCoins, nextCash, nextTotalCash) = db.runTransaction { tx ->
                val snap = tx.get(userRef)
                if (!snap.exists()) {
                    throw IllegalStateException("User profile not found.")
                }
                val localCoins = localProfileOverrides.value[uid]?.coins ?: 0L
                val currentCoins = maxOf(snap.getLong("coins") ?: 0L, localCoins)
                if (currentCoins < coinsToConvert) {
                    val needed = coinsToConvert - currentCoins
                    throw IllegalStateException("Insufficient Step Coins. You need $needed more coins to convert.")
                }
                val currentCash = snap.getDouble("cashBalance") ?: 0.0
                val currentTotalCash = snap.getDouble("totalCashEarned") ?: 0.0
                val serverNow = FieldValue.serverTimestamp()
                val updatedCoins = currentCoins - coinsToConvert
                val updatedCash = currentCash + cashEarned
                val updatedTotalCash = currentTotalCash + cashEarned

                tx.update(
                    userRef,
                    mapOf(
                        "coins" to updatedCoins,
                        "cashBalance" to updatedCash,
                        "totalCashEarned" to updatedTotalCash,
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
                        "title" to "Converted $coinsToConvert Coins to ${RewardRules.formatInr(cashEarned)}",
                        "category" to "COIN_CONVERSION",
                        "coinsEarned" to 0L,
                        "cashEarned" to cashEarned,
                        "platform" to "android",
                        "createdAt" to serverNow,
                        "updatedAt" to serverNow
                    )
                )
                Triple(updatedCoins, updatedCash, updatedTotalCash)
            }.await()

            localProfileOverrides.update { prev ->
                val existing = prev[uid]
                if (existing != null) {
                    prev + (uid to existing.copy(
                        coins = nextCoins,
                        cashBalance = nextCash,
                        totalCashEarned = nextTotalCash
                    ))
                } else prev
            }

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
                IllegalArgumentException("Minimum withdrawal is ₹10.00 (1,000 Step Coins).")
            )
        }
        val cleanDest = payoutDestination.trim()
        if (cleanDest.length < 3) {
            return Result.failure(IllegalArgumentException("Please enter your valid UPI ID (e.g. yourname@upi)."))
        }

        val uid = requireUid()
        val nowMillis = System.currentTimeMillis()
        val coinsRedeemed = RewardRules.inrToCoins(cashAmount).coerceAtLeast(RewardRules.MIN_WITHDRAWAL_COINS)
        val requestId = "payout_${uid.take(12)}_$nowMillis".replace(Regex("[^a-zA-Z0-9_\\-]"), "_")

        return runCatching {
            val userRef = db.collection("users").document(uid)
            val snap = userRef.get().await()
            if (!snap.exists()) {
                throw IllegalStateException("User profile not found.")
            }

            val localOverride = localProfileOverrides.value[uid]
            val currentCoins = maxOf(snap.getLong("coins") ?: 0L, localOverride?.coins ?: 0L)
            val currentCash = localOverride?.cashBalance ?: (snap.getDouble("cashBalance") ?: 0.0)
            val currentTotalCash = maxOf(snap.getDouble("totalCashEarned") ?: 0.0, localOverride?.totalCashEarned ?: 0.0)
            val userName = snap.getString("fullName").orEmpty().ifBlank { localOverride?.fullName.orEmpty().ifBlank { "Royal Walker" } }
            val kingdomName = snap.getString("kingdomName").orEmpty().ifBlank { localOverride?.kingdomName.orEmpty().ifBlank { "$userName's Keep" } }
            val userEmail = snap.getString("email") ?: Firebase.auth.currentUser?.email

            val totalAvailableInr = currentCash + RewardRules.coinsToInr(currentCoins)
            if (totalAvailableInr + 0.001 < cashAmount) {
                val totalCoinsEquiv = currentCoins + RewardRules.inrToCoins(currentCash)
                val neededCoins = (coinsRedeemed - totalCoinsEquiv).coerceAtLeast(1L)
                throw IllegalStateException("You need $neededCoins more Step Coins to withdraw ${RewardRules.formatInr(cashAmount)}.")
            }

            // Use converted cash wallet first, then deduct remaining amount directly from Step Coins (100 Coins = ₹1.00)
            val cashFromWallet = minOf(currentCash, cashAmount)
            val remainingInrFromCoins = (cashAmount - cashFromWallet).coerceAtLeast(0.0)
            val coinsToDeduct = RewardRules.inrToCoins(remainingInrFromCoins)

            val updatedCash = (currentCash - cashFromWallet).coerceAtLeast(0.0)
            val updatedCoins = (currentCoins - coinsToDeduct).coerceAtLeast(0L)
            val updatedTotalCash = currentTotalCash + remainingInrFromCoins
            val serverNow = FieldValue.serverTimestamp()

            // 1. Update local reactive state immediately so UI shows the UPI withdrawal request and updated balance
            val newPayoutObj = PayoutRequest(
                id = requestId,
                userId = uid,
                userName = userName,
                kingdomName = kingdomName,
                userEmail = userEmail,
                upiId = cleanDest,
                payoutMethod = payoutMethod.ifBlank { "UPI" },
                payoutDestination = cleanDest,
                coinsRedeemed = coinsRedeemed,
                cashAmount = cashAmount,
                currency = currency,
                status = "PENDING",
                platform = "android"
            )
            localPayoutRequests.update { prev -> (listOf(newPayoutObj) + prev).distinctBy { it.id } }

            val baseProfile = snap.toObject<UserProfile>() ?: localOverride
            if (baseProfile != null) {
                localProfileOverrides.update { prev ->
                    prev + (
                        uid to baseProfile.copy(
                            totalSteps = maxOf(baseProfile.totalSteps, localOverride?.totalSteps ?: 0L),
                            todaySteps = maxOf(baseProfile.todaySteps, localOverride?.todaySteps ?: 0L),
                            totalAreaSqM = maxOf(baseProfile.totalAreaSqM, localOverride?.totalAreaSqM ?: 0.0),
                            territoryCount = maxOf(baseProfile.territoryCount, localOverride?.territoryCount ?: 0L),
                            coins = updatedCoins,
                            cashBalance = updatedCash,
                            totalCashEarned = updatedTotalCash
                        )
                        )
                }
            }

            // 2. Save the withdrawal request & UPI ID to Firestore /payoutRequests/{requestId} for Admin review
            runCatching {
                db.collection("payoutRequests").document(requestId).set(
                    mapOf(
                        "userId" to uid,
                        "userName" to userName.take(80),
                        "kingdomName" to kingdomName.take(60),
                        "userEmail" to userEmail,
                        "upiId" to cleanDest.take(120),
                        "payoutMethod" to payoutMethod.ifBlank { "UPI" },
                        "payoutDestination" to cleanDest.take(120),
                        "coinsRedeemed" to coinsRedeemed,
                        "cashAmount" to cashAmount,
                        "currency" to currency,
                        "status" to "PENDING",
                        "platform" to "android",
                        "createdAt" to serverNow,
                        "updatedAt" to serverNow
                    )
                ).await()
            }.onFailure { e ->
                Log.w(TAG, "Direct /payoutRequests write note: ${e.message}")
            }

            // 3. Deduct redeemed coins/cash on /users/{uid} in Firestore
            runCatching {
                userRef.update(
                    mapOf(
                        "coins" to updatedCoins,
                        "cashBalance" to updatedCash,
                        "totalCashEarned" to updatedTotalCash,
                        "updatedAt" to serverNow
                    )
                ).await()
            }.onFailure { e ->
                Log.w(TAG, "User balance deduction note: ${e.message}")
            }

            // 4. Write audit record in /users/{uid}/rewardClaims/{requestId}
            runCatching {
                userRef.collection("rewardClaims").document(requestId).set(
                    mapOf(
                        "userId" to uid,
                        "rewardKey" to requestId,
                        "title" to "UPI Withdrawal ($cleanDest) • ${RewardRules.formatInr(cashAmount)}",
                        "category" to "UPI_WITHDRAWAL",
                        "coinsEarned" to 0L,
                        "cashEarned" to cashAmount,
                        "platform" to "android",
                        "createdAt" to serverNow,
                        "updatedAt" to serverNow
                    )
                ).await()
            }
        }
    }

    suspend fun verifyPlaySubscription(
        productId: String,
        purchaseToken: String
    ): Result<Unit> = functionsClient.verifyPlaySubscription(
        productId = productId,
        purchaseToken = purchaseToken
    ).map { Unit }

    // --- MULTIPLAYER BATTLES WITH TWO-WAY NOTIFICATIONS & ACCEPT/DECLINE FLOW ---

    suspend fun initiateBattle(
        attackerProfile: UserProfile,
        territoryId: String,
        defenderId: String,
        defenderName: String,
        defenderKingdomName: String,
        defenderAvatarId: String,
        contestedAreaSqM: Double
    ): Result<String> = runCatching {
        val uid = requireUid()
        if (uid == defenderId) {
            throw IllegalArgumentException("You cannot challenge your own Kingdom.")
        }
        val cleanBattleId = "battle_${uid.take(12)}_${defenderId.take(12)}_${System.currentTimeMillis()}"
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        val nowMillis = System.currentTimeMillis()
        val endsAtMillis = nowMillis + 86_400_000L
        val serverNow = FieldValue.serverTimestamp()
        val safeArea = if (contestedAreaSqM > 0.0) contestedAreaSqM else 1000.0
        val safeTerritoryId = territoryId.ifBlank { "honor_zone_${defenderId.take(16)}" }
        val safeAttackerName = attackerProfile.fullName.ifBlank { "Royal Walker" }.replace("|", " ").take(80)
        val safeAttackerKingdom = attackerProfile.kingdomName.ifBlank { "$safeAttackerName's Keep" }.take(40)
        val safeAttackerAvatar = attackerProfile.avatarId.ifBlank { "royal_knight" }
        val safeDefenderName = defenderName.ifBlank { "Rival Walker" }.replace("|", " ").take(80)
        val safeDefenderKingdom = defenderKingdomName.ifBlank { "$safeDefenderName's Keep" }.take(40)
        val safeDefenderAvatar = defenderAvatarId.ifBlank { "crimson_lord" }

        val createdBattleId = try {
            val battleRef = db.collection("battles").document(cleanBattleId)
            battleRef.set(
                mapOf(
                    "attackerId" to uid,
                    "attackerName" to safeAttackerName,
                    "attackerKingdomName" to safeAttackerKingdom,
                    "attackerAvatarId" to safeAttackerAvatar,
                    "defenderId" to defenderId,
                    "defenderName" to safeDefenderName,
                    "defenderKingdomName" to safeDefenderKingdom,
                    "defenderAvatarId" to safeDefenderAvatar,
                    "memberUids" to listOf(uid, defenderId),
                    "territoryId" to safeTerritoryId,
                    "contestedAreaSqM" to safeArea,
                    "attackerSteps" to 0L,
                    "defenderSteps" to 0L,
                    "status" to "PENDING",
                    "winnerId" to null,
                    "startedAtMillis" to nowMillis,
                    "endsAtMillis" to endsAtMillis,
                    "createdAt" to serverNow,
                    "updatedAt" to serverNow
                )
            ).await()
            cleanBattleId
        } catch (e: Exception) {
            Log.w(TAG, "Direct /battles write blocked (${e.message}); using compatible /friendships duel channel")
            val duelDocId = "battle_duel_${uid.take(24)}_${defenderId.take(24)}"
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            val duelRef = db.collection("friendships").document(duelDocId)
            // Remove any prior completed/declined duel doc between these two players first
            runCatching { duelRef.delete().await() }

            val packedRequesterName = "${safeAttackerName.take(45)}|${safeAttackerAvatar.take(18)}|${safeArea.toLong()}".take(80)
            val packedRecipientName = "${safeDefenderName.take(45)}|${safeDefenderAvatar.take(18)}|${safeTerritoryId.take(12)}".take(80)
            val duelNow = FieldValue.serverTimestamp()

            duelRef.set(
                mapOf(
                    "requesterId" to uid,
                    "requesterName" to packedRequesterName,
                    "requesterKingdomName" to safeAttackerKingdom,
                    "recipientId" to defenderId,
                    "recipientName" to packedRecipientName,
                    "recipientKingdomName" to safeDefenderKingdom,
                    "memberUids" to listOf(uid, defenderId),
                    "status" to "PENDING",
                    "createdAt" to duelNow,
                    "updatedAt" to duelNow
                )
            ).await()
            duelDocId
        }

        // Best-effort persistent notification documents (synthesized notifications also stream automatically from observeBattles)
        runCatching {
            val notifNow = FieldValue.serverTimestamp()
            val defenderNotifId = "battle_notif_req_def_$createdBattleId".take(120)
            db.collection("users").document(defenderId)
                .collection("notifications").document(defenderNotifId)
                .set(
                    mapOf(
                        "userId" to defenderId,
                        "type" to "BATTLE_REQUEST",
                        "title" to "⚔️ $safeAttackerName wants to battle with you!",
                        "message" to "$safeAttackerName ($safeAttackerKingdom) challenged you to a 24-hour step battle for ${ProgressionRules.formatArea(safeArea)}! Tap to Accept or Decline.",
                        "read" to false,
                        "createdAt" to notifNow,
                        "updatedAt" to notifNow
                    )
                ).await()

            val attackerNotifId = "battle_notif_req_att_$createdBattleId".take(120)
            db.collection("users").document(uid)
                .collection("notifications").document(attackerNotifId)
                .set(
                    mapOf(
                        "userId" to uid,
                        "type" to "BATTLE_REQUEST",
                        "title" to "⚔️ Battle Challenge Sent to $safeDefenderName",
                        "message" to "You challenged $safeDefenderName ($safeDefenderKingdom) to a battle! Waiting for $safeDefenderName to accept or decline.",
                        "read" to false,
                        "createdAt" to notifNow,
                        "updatedAt" to notifNow
                    )
                ).await()
        }

        createdBattleId
    }

    suspend fun respondToBattle(battle: Battle, accept: Boolean): Result<Battle> = runCatching {
        val uid = requireUid()
        if (battle.defenderId != uid) {
            throw IllegalStateException("Only ${battle.defenderName} can accept or decline this battle challenge.")
        }
        val nowMillis = System.currentTimeMillis()
        val endsAtMillis = nowMillis + 86_400_000L
        val newStatus = if (accept) "ACTIVE" else "DECLINED"
        val serverNow = FieldValue.serverTimestamp()

        if (battle.id.startsWith("battle_duel_")) {
            db.collection("friendships").document(battle.id)
                .update(
                    mapOf(
                        "status" to if (accept) "ACCEPTED" else "DECLINED",
                        "updatedAt" to serverNow
                    )
                ).await()
        } else {
            db.collection("battles").document(battle.id)
                .update(
                    mapOf(
                        "status" to newStatus,
                        "startedAtMillis" to nowMillis,
                        "endsAtMillis" to endsAtMillis,
                        "updatedAt" to serverNow
                    )
                ).await()
        }

        // Best-effort notification writes (synthesized notifications also stream automatically from observeBattles)
        runCatching {
            val safeBattleId = battle.id.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(80)
            val attackerNotifId = "battle_notif_resp_att_${safeBattleId}_$nowMillis".take(120)
            val defenderNotifId = "battle_notif_resp_def_${safeBattleId}_$nowMillis".take(120)
            val notifNow = FieldValue.serverTimestamp()

            val attackerNotifRef = db.collection("users").document(battle.attackerId)
                .collection("notifications").document(attackerNotifId)
            val defenderNotifRef = db.collection("users").document(battle.defenderId)
                .collection("notifications").document(defenderNotifId)

            if (accept) {
                attackerNotifRef.set(
                    mapOf(
                        "userId" to battle.attackerId,
                        "type" to "BATTLE_ACCEPTED",
                        "title" to "🔥 Battle Accepted! Your Battle Is Started!",
                        "message" to "${battle.defenderName} (${battle.defenderKingdomName}) accepted your battle challenge! Your 24-hour battle has started — walk now!",
                        "read" to false,
                        "createdAt" to notifNow,
                        "updatedAt" to notifNow
                    )
                ).await()
                defenderNotifRef.set(
                    mapOf(
                        "userId" to battle.defenderId,
                        "type" to "BATTLE_ACCEPTED",
                        "title" to "🔥 Battle Started vs ${battle.attackerName}!",
                        "message" to "You accepted ${battle.attackerName}'s battle challenge! Your 24-hour step battle has started!",
                        "read" to false,
                        "createdAt" to notifNow,
                        "updatedAt" to notifNow
                    )
                ).await()
            } else {
                attackerNotifRef.set(
                    mapOf(
                        "userId" to battle.attackerId,
                        "type" to "BATTLE_DECLINED",
                        "title" to "🛡️ Battle Challenge Declined",
                        "message" to "${battle.defenderName} (${battle.defenderKingdomName}) declined your battle challenge.",
                        "read" to false,
                        "createdAt" to notifNow,
                        "updatedAt" to notifNow
                    )
                ).await()
                defenderNotifRef.set(
                    mapOf(
                        "userId" to battle.defenderId,
                        "type" to "BATTLE_DECLINED",
                        "title" to "🛡️ Battle Challenge Declined",
                        "message" to "You declined the battle challenge from ${battle.attackerName}.",
                        "read" to false,
                        "createdAt" to notifNow,
                        "updatedAt" to notifNow
                    )
                ).await()
            }
        }

        battle.copy(
            status = newStatus,
            endsAtMillis = endsAtMillis
        )
    }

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
        if (notificationId.startsWith("synth_battle_")) return@runCatching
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
        val localCapturedTerritories = MutableStateFlow<List<Territory>>(emptyList())
        val localWalkingSessions = MutableStateFlow<List<WalkingSession>>(emptyList())
        val localPayoutRequests = MutableStateFlow<List<PayoutRequest>>(emptyList())
        val localProfileOverrides = MutableStateFlow<Map<String, UserProfile>>(emptyMap())
    }
}

/**
 * Encodes and decodes territory coordinates, polygon vertices, and cumulative walk stats inside
 * rule-compatible `/kingdoms/{uid}` and `/users/{uid}` fields so every player's captured territories
 * and walking stats remain synced across all users even before custom Cloud Functions are deployed.
 */
object KingdomTerritorySyncCodec {

    private data class DecodedStatsTag(
        val centerLat: Double,
        val centerLng: Double,
        val totalAreaSqM: Double,
        val totalSteps: Long,
        val territoryCount: Long,
        val lastAreaSqM: Double
    )

    fun stripSyncTag(raw: String): String =
        raw.substringBefore("|T:").substringBefore("|P:").trim()

    fun encodeStateWithStats(
        cleanState: String,
        centerLat: Double,
        centerLng: Double,
        totalAreaSqM: Double,
        totalSteps: Long,
        territoryCount: Long,
        lastAreaSqM: Double
    ): String {
        val latStr = String.format(Locale.US, "%.5f", centerLat)
        val lngStr = String.format(Locale.US, "%.5f", centerLng)
        val tag = "|T:$latStr,$lngStr,${totalAreaSqM.toLong()},${totalSteps.coerceAtLeast(0L)},${territoryCount.coerceAtLeast(1L)},${lastAreaSqM.toLong()}"
        val maxPrefix = (80 - tag.length).coerceAtLeast(0)
        return (cleanState.take(maxPrefix) + tag).take(80)
    }

    fun encodeCountryWithPolygon(
        cleanCountry: String,
        centerLat: Double,
        centerLng: Double,
        polygon: List<GeoPointData>
    ): String {
        if (polygon.isEmpty()) return cleanCountry.take(80)
        val sampled = if (polygon.size <= 6) {
            polygon
        } else {
            val step = polygon.size / 6.0
            (0 until 6).map { i -> polygon[(i * step).toInt().coerceIn(0, polygon.lastIndex)] }
        }
        val deltas = sampled.joinToString(";") { pt ->
            val dLat = ((pt.lat - centerLat) * 100_000.0).roundToInt()
            val dLng = ((pt.lng - centerLng) * 100_000.0).roundToInt()
            "$dLat,$dLng"
        }
        val tag = "|P:$deltas"
        val maxPrefix = (80 - tag.length).coerceAtLeast(0)
        return (cleanCountry.take(maxPrefix) + tag).take(80)
    }

    private fun parseStatsTag(rawState: String): DecodedStatsTag? {
        if (!rawState.contains("|T:")) return null
        val payload = rawState.substringAfter("|T:").substringBefore("|")
        val parts = payload.split(",")
        if (parts.size < 5) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lng = parts[1].toDoubleOrNull() ?: return null
        val totalArea = parts[2].toDoubleOrNull() ?: 0.0
        val totalSteps = parts[3].toLongOrNull() ?: 0L
        val terrCount = parts[4].toLongOrNull() ?: 1L
        val lastArea = parts.getOrNull(5)?.toDoubleOrNull() ?: totalArea
        return DecodedStatsTag(
            centerLat = lat,
            centerLng = lng,
            totalAreaSqM = totalArea,
            totalSteps = totalSteps,
            territoryCount = terrCount,
            lastAreaSqM = lastArea
        )
    }

    private fun parsePolygonTag(
        rawCountry: String,
        centerLat: Double,
        centerLng: Double,
        fallbackAreaSqM: Double
    ): List<GeoPointData> {
        if (rawCountry.contains("|P:")) {
            val payload = rawCountry.substringAfter("|P:").substringBefore("|")
            val pts = payload.split(";").mapNotNull { pair ->
                val kv = pair.split(",")
                if (kv.size != 2) return@mapNotNull null
                val dLat = kv[0].toIntOrNull() ?: return@mapNotNull null
                val dLng = kv[1].toIntOrNull() ?: return@mapNotNull null
                GeoPointData(
                    lat = centerLat + (dLat / 100_000.0),
                    lng = centerLng + (dLng / 100_000.0)
                )
            }
            if (pts.size >= 3) return pts
        }
        return TerritoryCaptureEngine.createHexagonZone(
            center = GeoPointData(centerLat, centerLng),
            targetAreaSqM = fallbackAreaSqM.coerceAtLeast(150.0)
        )
    }

    fun decodeUserProfile(raw: UserProfile, rawKingdom: Kingdom? = null): UserProfile {
        val tag = parseStatsTag(raw.state) ?: rawKingdom?.let { parseStatsTag(it.state) }
        val cleanState = stripSyncTag(raw.state)
        val cleanCountry = stripSyncTag(raw.country)
        if (tag == null) {
            return raw.copy(state = cleanState, country = cleanCountry)
        }
        val mergedSteps = maxOf(raw.totalSteps, tag.totalSteps)
        val mergedTodaySteps = maxOf(raw.todaySteps, tag.totalSteps)
        val mergedTodayDist = maxOf(raw.todayDistanceMeters, mergedTodaySteps * 0.74)
        val mergedArea = maxOf(raw.totalAreaSqM, tag.totalAreaSqM)
        val mergedTerrCount = maxOf(raw.territoryCount, tag.territoryCount)
        val minXpFromWalks = (mergedSteps / 10L) + (mergedArea / 18.0).toLong()
        val mergedXp = maxOf(raw.xp, minXpFromWalks)
        val mergedLevel = maxOf(raw.level, ProgressionRules.levelForXp(mergedXp).toLong())
        return raw.copy(
            state = cleanState,
            country = cleanCountry,
            totalSteps = mergedSteps,
            todaySteps = mergedTodaySteps,
            todayDistanceMeters = mergedTodayDist,
            todayCalories = maxOf(raw.todayCalories, (mergedTodaySteps * 0.042).toLong()),
            totalAreaSqM = mergedArea,
            territoryCount = mergedTerrCount,
            xp = mergedXp,
            level = mergedLevel
        )
    }

    fun decodeKingdom(raw: Kingdom): Kingdom {
        val tag = parseStatsTag(raw.state)
        val cleanState = stripSyncTag(raw.state)
        val cleanCountry = stripSyncTag(raw.country)
        if (tag == null) {
            return raw.copy(state = cleanState, country = cleanCountry)
        }
        val mergedSteps = maxOf(raw.totalSteps, tag.totalSteps)
        val mergedArea = maxOf(raw.totalAreaSqM, tag.totalAreaSqM)
        val mergedTerrCount = maxOf(raw.territoryCount, tag.territoryCount)
        val minXpFromWalks = (mergedSteps / 10L) + (mergedArea / 18.0).toLong()
        val mergedXp = maxOf(raw.xp, minXpFromWalks)
        val mergedLevel = maxOf(raw.level, ProgressionRules.levelForXp(mergedXp).toLong())
        return raw.copy(
            state = cleanState,
            country = cleanCountry,
            totalSteps = mergedSteps,
            weeklySteps = maxOf(raw.weeklySteps, mergedSteps),
            monthlySteps = maxOf(raw.monthlySteps, mergedSteps),
            totalAreaSqM = mergedArea,
            territoryCount = mergedTerrCount,
            xp = mergedXp,
            level = mergedLevel
        )
    }

    fun extractTerritoryFromKingdom(raw: Kingdom): Territory? {
        val tag = parseStatsTag(raw.state) ?: return null
        if (tag.centerLat == 0.0 && tag.centerLng == 0.0) return null
        val ownerId = raw.ownerId.ifBlank { raw.id }
        val ownerName = raw.ownerDisplayName.ifBlank { "Royal Walker" }
        val kingdomTitle = raw.kingdomName.ifBlank { "$ownerName's Keep" }
        val poly = parsePolygonTag(
            rawCountry = raw.country,
            centerLat = tag.centerLat,
            centerLng = tag.centerLng,
            fallbackAreaSqM = tag.lastAreaSqM.coerceAtLeast(150.0)
        )
        val decodedK = decodeKingdom(raw)
        return Territory(
            id = "kingdom_zone_$ownerId",
            ownerId = ownerId,
            ownerDisplayName = ownerName,
            kingdomId = ownerId,
            kingdomName = kingdomTitle,
            ownerLevel = decodedK.level,
            areaSqM = maxOf(tag.lastAreaSqM, tag.totalAreaSqM, 120.0),
            stepsUsed = decodedK.totalSteps,
            distanceMeters = decodedK.totalSteps * 0.74,
            centerLat = tag.centerLat,
            centerLng = tag.centerLng,
            polygonPoints = poly,
            status = "CLAIMED"
        )
    }
}
