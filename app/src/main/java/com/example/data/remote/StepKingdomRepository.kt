package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.model.Alliance
import com.example.data.model.Battle
import com.example.data.model.DailyChallenge
import com.example.data.model.Friendship
import com.example.data.model.GameNotification
import com.example.data.model.GeoPointData
import com.example.data.model.Kingdom
import com.example.data.model.ProgressionRules
import com.example.data.model.Territory
import com.example.data.model.UserAchievement
import com.example.data.model.UserProfile
import com.example.data.model.WalkingSession
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

class StepKingdomRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun <T> Flow<T>.logAndRethrow(uid: String, operation: OperationType, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(exceptionToLog, operation, path)
            }
            throw error
        }

    // --- REALTIME OBSERVATION STREAMS ---

    fun observeUserProfile(uid: String): Flow<UserProfile?> = flow {
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .logAndRethrow(uid, OperationType.GET, path)
        )
    }

    fun observeWalkingSessions(uid: String): Flow<List<WalkingSession>> = flow {
        val path = "users/$uid/walkingSessions"
        emitAll(
            db.collection("users").document(uid).collection("walkingSessions")
                .snapshots()
                .map { snap ->
                    snap.toObjects(WalkingSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrow(uid, OperationType.LIST, path)
        )
    }

    fun observeChallenges(uid: String): Flow<List<DailyChallenge>> = flow {
        val path = "users/$uid/challenges"
        emitAll(
            db.collection("users").document(uid).collection("challenges")
                .snapshots()
                .map { snap ->
                    snap.toObjects(DailyChallenge::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logAndRethrow(uid, OperationType.LIST, path)
        )
    }

    fun observeAchievements(uid: String): Flow<List<UserAchievement>> = flow {
        val path = "users/$uid/achievements"
        emitAll(
            db.collection("users").document(uid).collection("achievements")
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserAchievement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logAndRethrow(uid, OperationType.LIST, path)
        )
    }

    fun observeNotifications(uid: String): Flow<List<GameNotification>> = flow {
        val path = "users/$uid/notifications"
        emitAll(
            db.collection("users").document(uid).collection("notifications")
                .snapshots()
                .map { snap ->
                    snap.toObjects(GameNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrow(uid, OperationType.LIST, path)
        )
    }

    fun observePublicKingdoms(uid: String): Flow<List<Kingdom>> = flow {
        val path = "kingdoms"
        emitAll(
            db.collection("kingdoms")
                .whereEqualTo("publicVisible", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Kingdom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logAndRethrow(uid, OperationType.LIST, path)
        )
    }

    fun observeTerritories(uid: String): Flow<List<Territory>> = flow {
        val path = "territories"
        emitAll(
            db.collection("territories")
                .whereIn("status", listOf("CLAIMED", "CONTESTED"))
                .snapshots()
                .map { snap ->
                    snap.toObjects(Territory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrow(uid, OperationType.LIST, path)
        )
    }

    fun observeBattles(uid: String): Flow<List<Battle>> = flow {
        val path = "battles"
        emitAll(
            db.collection("battles")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Battle::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logAndRethrow(uid, OperationType.LIST, path)
        )
    }

    fun observeFriendships(uid: String): Flow<List<Friendship>> = flow {
        val path = "friendships"
        emitAll(
            db.collection("friendships")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Friendship::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logAndRethrow(uid, OperationType.LIST, path)
        )
    }

    fun observeAlliances(uid: String): Flow<List<Alliance>> = flow {
        val path = "alliances"
        emitAll(
            db.collection("alliances")
                .whereEqualTo("publicVisible", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Alliance::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.totalAreaSqM }
                }
                .logAndRethrow(uid, OperationType.LIST, path)
        )
    }

    // --- PROFILE & KINGDOM INITIALIZATION (LEVEL 1, ZERO TERRITORY) ---

    suspend fun createInitialProfileAndKingdom(
        fullName: String,
        kingdomName: String,
        email: String?,
        phoneNumber: String?,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        country: String = "United States",
        state: String = "California",
        city: String = "San Francisco"
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanFullName = fullName.trim().ifBlank { "Sovereign" }.take(80)
        val cleanKingdom = kingdomName.trim().take(40)
        if (cleanKingdom.length < 2) {
            return Result.failure(IllegalArgumentException("Kingdom name must be at least 2 characters."))
        }
        return try {
            val batch = db.batch()
            val userRef = db.collection("users").document(uid)
            val userMap = mutableMapOf<String, Any?>(
                "userId" to uid,
                "fullName" to cleanFullName,
                "kingdomName" to cleanKingdom,
                "email" to email?.take(160),
                "phoneNumber" to phoneNumber?.trim()?.takeIf { it.isNotEmpty() }?.take(30),
                "avatarId" to avatarId.take(60),
                "bannerColor" to bannerColor.take(30),
                "bannerEmblem" to bannerEmblem.take(40),
                "level" to 1L,
                "xp" to 0L,
                "coins" to 150L,
                "shields" to 1L,
                "totalSteps" to 0L,
                "todaySteps" to 0L,
                "todayDistanceMeters" to 0.0,
                "todayCalories" to 0L,
                "todayDurationSec" to 0L,
                "totalAreaSqM" to 0.0,
                "territoryCount" to 0L,
                "battlesWon" to 0L,
                "battlesLost" to 0L,
                "streakDays" to 1L,
                "lastDailyRewardDay" to 0L,
                "lastDailyRewardEpochDay" to 0L,
                "hideHomeZone" to true,
                "safetyWarningsEnabled" to true,
                "notificationsEnabled" to true,
                "darkModeEnabled" to true,
                "demoModeEnabled" to false,
                "country" to country.take(80),
                "state" to state.take(80),
                "city" to city.take(80),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            batch.set(userRef, userMap)

            val kingdomRef = db.collection("kingdoms").document(uid)
            val kingdomMap = mapOf(
                "ownerId" to uid,
                "ownerDisplayName" to cleanFullName,
                "kingdomName" to cleanKingdom,
                "avatarId" to avatarId.take(60),
                "bannerColor" to bannerColor.take(30),
                "bannerEmblem" to bannerEmblem.take(40),
                "level" to 1L,
                "xp" to 0L,
                "totalSteps" to 0L,
                "weeklySteps" to 0L,
                "monthlySteps" to 0L,
                "totalAreaSqM" to 0.0,
                "territoryCount" to 0L,
                "battlesWon" to 0L,
                "battlesLost" to 0L,
                "population" to 120L,
                "strength" to 150L,
                "country" to country.take(80),
                "state" to state.take(80),
                "city" to city.take(80),
                "publicVisible" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.set(kingdomRef, kingdomMap)

            // Seed initial Morning Walk Daily & Weekly Challenges
            val initialChallenges = listOf(
                Triple("daily_5k", "Morning Kickstart: 3,000 Steps", 3000L to 250L),
                Triple("daily_10k", "Dawn Champion: 8,000 Steps", 8000L to 500L),
                Triple("daily_capture", "Sunrise Loop: Capture Territory", 1L to 400L),
                Triple("daily_3km", "Morning Mile: Walk 3 Kilometres", 3000L to 300L),
                Triple("weekly_battle", "Win a Territory Battle", 1L to 600L),
                Triple("weekly_streak", "7-Day Morning Walk Streak", 7L to 800L)
            )
            initialChallenges.forEach { (cid, title, targetXp) ->
                val isWeekly = cid.startsWith("weekly_")
                val category = when {
                    cid.contains("capture") -> "CAPTURE"
                    cid.contains("3km") -> "DISTANCE"
                    cid.contains("battle") -> "BATTLE"
                    cid.contains("streak") -> "STREAK"
                    else -> "STEPS"
                }
                val cRef = userRef.collection("challenges").document(cid)
                batch.set(
                    cRef,
                    mapOf(
                        "userId" to uid,
                        "title" to title,
                        "description" to "Complete this royal quest to strengthen your realm.",
                        "category" to category,
                        "targetValue" to targetXp.first,
                        "currentValue" to if (category == "STREAK") 1L else 0L,
                        "rewardXp" to targetXp.second,
                        "rewardCoins" to (targetXp.second / 2L),
                        "claimed" to false,
                        "periodType" to if (isWeekly) "WEEKLY" else "DAILY",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            // Seed 8 Achievement Badges
            val initialAchievements = listOf(
                listOf("first_kingdom", "First Kingdom", "Capture your very first territory loop.", 1L, 300L),
                listOf("steps_10k", "10,000 Steps", "Accumulate 10,000 verified walking steps.", 10000L, 400L),
                listOf("first_victory", "First Battle Victory", "Triumph in a 24-hour territory battle.", 1L, 500L),
                listOf("territory_master", "Territory Master", "Control 5 distinct territories.", 5L, 750L),
                listOf("walking_champion", "Walking Champion", "Reach 50,000 lifetime verified steps.", 50000L, 900L),
                listOf("unstoppable_warrior", "Unstoppable Warrior", "Win 5 multiplayer territory battles.", 5L, 1000L),
                listOf("kingdom_defender", "Kingdom Defender", "Reach Kingdom Level 10.", 10L, 800L),
                listOf("legendary_emperor", "Legendary Emperor", "Ascend to Level 51 Emperor rank.", 51L, 2500L)
            )
            initialAchievements.forEach { item ->
                val key = item[0] as String
                val aRef = userRef.collection("achievements").document(key)
                batch.set(
                    aRef,
                    mapOf(
                        "userId" to uid,
                        "badgeKey" to key,
                        "title" to (item[1] as String),
                        "description" to (item[2] as String),
                        "unlocked" to false,
                        "progress" to if (key == "kingdom_defender" || key == "legendary_emperor") 1L else 0L,
                        "target" to (item[3] as Long),
                        "rewardXp" to (item[4] as Long),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            // Welcome Morning Walk Notification
            val notifRef = userRef.collection("notifications").document("welcome_scroll")
            batch.set(
                notifRef,
                mapOf(
                    "userId" to uid,
                    "type" to "WELCOME",
                    "title" to "Rise & Rule Step Kingdom!",
                    "message" to "Your realm '$cleanKingdom' starts at Level 1. Step out for a refreshing morning walk loop to claim your first territory!",
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid")
            Result.failure(e)
        }
    }

    // --- PROFILE & KINGDOM CUSTOMIZATION ---

    suspend fun updateProfileAndKingdom(
        fullName: String,
        kingdomName: String,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        city: String,
        state: String,
        country: String
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanKingdom = kingdomName.trim().take(40)
        val cleanName = fullName.trim().take(80)
        if (cleanKingdom.length < 2 || cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("Name and Kingdom name must be valid."))
        }
        return try {
            val batch = db.batch()
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "fullName" to cleanName,
                    "kingdomName" to cleanKingdom,
                    "avatarId" to avatarId.take(60),
                    "bannerColor" to bannerColor.take(30),
                    "bannerEmblem" to bannerEmblem.take(40),
                    "city" to city.trim().ifBlank { "San Francisco" }.take(80),
                    "state" to state.trim().ifBlank { "California" }.take(80),
                    "country" to country.trim().ifBlank { "United States" }.take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("kingdoms").document(uid),
                mapOf(
                    "ownerDisplayName" to cleanName,
                    "kingdomName" to cleanKingdom,
                    "avatarId" to avatarId.take(60),
                    "bannerColor" to bannerColor.take(30),
                    "bannerEmblem" to bannerEmblem.take(40),
                    "city" to city.trim().ifBlank { "San Francisco" }.take(80),
                    "state" to state.trim().ifBlank { "California" }.take(80),
                    "country" to country.trim().ifBlank { "United States" }.take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateUserSettings(
        hideHomeZone: Boolean? = null,
        safetyWarningsEnabled: Boolean? = null,
        notificationsEnabled: Boolean? = null,
        darkModeEnabled: Boolean? = null,
        demoModeEnabled: Boolean? = null
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
        hideHomeZone?.let { updates["hideHomeZone"] = it }
        safetyWarningsEnabled?.let { updates["safetyWarningsEnabled"] = it }
        notificationsEnabled?.let { updates["notificationsEnabled"] = it }
        darkModeEnabled?.let { updates["darkModeEnabled"] = it }
        demoModeEnabled?.let { updates["demoModeEnabled"] = it }
        return try {
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    // --- RECORD WALKING SESSION + TERRITORY CAPTURE ---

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
        achievements: List<UserAchievement>,
        challenges: List<DailyChallenge>
    ): Result<Pair<Territory, Long>> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (polygon.size < 3) {
            return Result.failure(IllegalArgumentException("A territory polygon requires at least 3 coordinates."))
        }
        val boundedPolygon = if (polygon.size > 100) {
            val step = (polygon.size / 95).coerceAtLeast(1)
            polygon.filterIndexed { idx, _ -> idx % step == 0 }.take(100)
        } else polygon

        val centerLat = boundedPolygon.map { it.lat }.average()
        val centerLng = boundedPolygon.map { it.lng }.average()
        val xpEarned = (steps / 5L) + (areaSqM / 25.0).toLong().coerceIn(50L, 2500L)
        val newXp = profile.xp + xpEarned
        val newLevel = ProgressionRules.levelForXp(newXp).toLong()
        val newTotalSteps = profile.totalSteps + steps
        val newTodaySteps = profile.todaySteps + steps
        val newTodayDistance = profile.todayDistanceMeters + distanceMeters
        val newTodayCalories = profile.todayCalories + calories
        val newTodayDuration = profile.todayDurationSec + durationSeconds
        val newTotalArea = profile.totalAreaSqM + areaSqM
        val newTerritoryCount = profile.territoryCount + 1L
        val newPopulation = ((newTotalArea / 12.0) + (newLevel * 120L) + (newTerritoryCount * 250L)).toLong()
        val newStrength = (newLevel * 150L) + (profile.battlesWon * 300L) + (newTerritoryCount * 220L) + (newTotalSteps / 100L)

        return try {
            val batch = db.batch()
            val userRef = db.collection("users").document(uid)
            val sessionRef = userRef.collection("walkingSessions").document()
            val territoryRef = db.collection("territories").document()

            batch.set(
                sessionRef,
                mapOf(
                    "userId" to uid,
                    "steps" to steps.coerceIn(0L, 250000L),
                    "distanceMeters" to distanceMeters.coerceAtLeast(0.0),
                    "durationSeconds" to durationSeconds.coerceIn(0L, 86400L),
                    "calories" to calories.coerceIn(0L, 50000L),
                    "avgSpeedMps" to avgSpeedMps.coerceAtLeast(0.0),
                    "maxSpeedMps" to maxSpeedMps.coerceAtLeast(0.0),
                    "capturedAreaSqM" to areaSqM.coerceAtLeast(0.0),
                    "loopClosed" to true,
                    "antiCheatStatus" to antiCheatStatus,
                    "simulated" to simulated,
                    "routePoints" to boundedPolygon.map { it.toMap() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.set(
                territoryRef,
                mapOf(
                    "ownerId" to uid,
                    "kingdomId" to uid,
                    "kingdomName" to profile.kingdomName,
                    "ownerLevel" to newLevel,
                    "areaSqM" to areaSqM.coerceAtLeast(0.0),
                    "stepsUsed" to steps.coerceAtLeast(0L),
                    "distanceMeters" to distanceMeters.coerceAtLeast(0.0),
                    "centerLat" to centerLat,
                    "centerLng" to centerLng,
                    "polygonPoints" to boundedPolygon.map { it.toMap() },
                    "walkingSessionId" to sessionRef.id,
                    "status" to "CLAIMED",
                    "simulated" to simulated,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.update(
                userRef,
                mapOf(
                    "level" to newLevel,
                    "xp" to newXp,
                    "coins" to (profile.coins + 75L),
                    "totalSteps" to newTotalSteps,
                    "todaySteps" to newTodaySteps,
                    "todayDistanceMeters" to newTodayDistance,
                    "todayCalories" to newTodayCalories,
                    "todayDurationSec" to newTodayDuration,
                    "totalAreaSqM" to newTotalArea,
                    "territoryCount" to newTerritoryCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.update(
                db.collection("kingdoms").document(uid),
                mapOf(
                    "level" to newLevel,
                    "xp" to newXp,
                    "totalSteps" to newTotalSteps,
                    "weeklySteps" to newTotalSteps,
                    "monthlySteps" to newTotalSteps,
                    "totalAreaSqM" to newTotalArea,
                    "territoryCount" to newTerritoryCount,
                    "population" to newPopulation,
                    "strength" to newStrength,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Update challenge progress
            challenges.forEach { c ->
                if (!c.claimed && c.id.isNotBlank()) {
                    val delta = when (c.category) {
                        "STEPS" -> steps
                        "CAPTURE" -> 1L
                        "DISTANCE" -> distanceMeters.toLong()
                        else -> 0L
                    }
                    if (delta > 0L) {
                        batch.update(
                            userRef.collection("challenges").document(c.id),
                            mapOf(
                                "currentValue" to (c.currentValue + delta).coerceAtMost(c.targetValue),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }

            // Update achievements
            achievements.forEach { a ->
                if (a.id.isNotBlank()) {
                    val newProg = when (a.badgeKey) {
                        "first_kingdom", "territory_master" -> newTerritoryCount
                        "steps_10k", "walking_champion" -> newTotalSteps
                        "kingdom_defender", "legendary_emperor" -> newLevel
                        else -> a.progress
                    }
                    val nowUnlocked = a.unlocked || newProg >= a.target
                    if (newProg != a.progress || nowUnlocked != a.unlocked) {
                        batch.update(
                            userRef.collection("achievements").document(a.id),
                            mapOf(
                                "progress" to newProg.coerceAtMost(a.target),
                                "unlocked" to nowUnlocked,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }

            // Capture Notification
            val notifRef = userRef.collection("notifications").document()
            batch.set(
                notifRef,
                mapOf(
                    "userId" to uid,
                    "type" to "CAPTURE",
                    "title" to "Territory Captured!",
                    "message" to "Claimed ${ProgressionRules.formatArea(areaSqM)} (+$xpEarned XP) for ${profile.kingdomName}.",
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.commit().await()
            val createdTerritory = Territory(
                id = territoryRef.id,
                ownerId = uid,
                kingdomId = uid,
                kingdomName = profile.kingdomName,
                ownerLevel = newLevel,
                areaSqM = areaSqM,
                stepsUsed = steps,
                distanceMeters = distanceMeters,
                centerLat = centerLat,
                centerLng = centerLng,
                polygonPoints = boundedPolygon,
                walkingSessionId = sessionRef.id,
                status = "CLAIMED",
                simulated = simulated
            )
            Result.success(createdTerritory to xpEarned)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "territories")
            Result.failure(e)
        }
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
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val xpEarned = (steps / 6L).coerceAtLeast(10L)
        val newXp = profile.xp + xpEarned
        val newLevel = ProgressionRules.levelForXp(newXp).toLong()
        val newTotalSteps = profile.totalSteps + steps
        val boundedRoute = route.take(100)
        return try {
            val batch = db.batch()
            val userRef = db.collection("users").document(uid)
            val sessionRef = userRef.collection("walkingSessions").document()
            batch.set(
                sessionRef,
                mapOf(
                    "userId" to uid,
                    "steps" to steps.coerceIn(0L, 250000L),
                    "distanceMeters" to distanceMeters.coerceAtLeast(0.0),
                    "durationSeconds" to durationSeconds.coerceIn(0L, 86400L),
                    "calories" to calories.coerceIn(0L, 50000L),
                    "avgSpeedMps" to avgSpeedMps.coerceAtLeast(0.0),
                    "maxSpeedMps" to maxSpeedMps.coerceAtLeast(0.0),
                    "capturedAreaSqM" to 0.0,
                    "loopClosed" to false,
                    "antiCheatStatus" to antiCheatStatus,
                    "simulated" to simulated,
                    "routePoints" to boundedRoute.map { it.toMap() },
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                userRef,
                mapOf(
                    "level" to newLevel,
                    "xp" to newXp,
                    "totalSteps" to newTotalSteps,
                    "todaySteps" to (profile.todaySteps + steps),
                    "todayDistanceMeters" to (profile.todayDistanceMeters + distanceMeters),
                    "todayCalories" to (profile.todayCalories + calories),
                    "todayDurationSec" to (profile.todayDurationSec + durationSeconds),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("kingdoms").document(uid),
                mapOf(
                    "level" to newLevel,
                    "xp" to newXp,
                    "totalSteps" to newTotalSteps,
                    "weeklySteps" to newTotalSteps,
                    "monthlySteps" to newTotalSteps,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/walkingSessions")
            Result.failure(e)
        }
    }

    // --- DAILY REWARDS & CHALLENGES ---

    suspend fun claimDailyLoginReward(profile: UserProfile, dayNumber: Int, epochDay: Long): Result<Pair<Long, Long>> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val rewardXp = dayNumber * 120L
        val rewardCoins = dayNumber * 50L
        val rewardShields = if (dayNumber == 7) 2L else if (dayNumber == 3) 1L else 0L
        val newXp = profile.xp + rewardXp
        val newLevel = ProgressionRules.levelForXp(newXp).toLong()
        return try {
            val batch = db.batch()
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "xp" to newXp,
                    "level" to newLevel,
                    "coins" to (profile.coins + rewardCoins),
                    "shields" to (profile.shields + rewardShields),
                    "streakDays" to dayNumber.toLong(),
                    "lastDailyRewardDay" to dayNumber.toLong(),
                    "lastDailyRewardEpochDay" to epochDay,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("kingdoms").document(uid),
                mapOf(
                    "xp" to newXp,
                    "level" to newLevel,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(rewardXp to rewardCoins)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun claimChallengeReward(profile: UserProfile, challenge: DailyChallenge): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (challenge.id.isBlank() || challenge.claimed) return Result.success(Unit)
        val newXp = profile.xp + challenge.rewardXp
        val newLevel = ProgressionRules.levelForXp(newXp).toLong()
        return try {
            val batch = db.batch()
            batch.update(
                db.collection("users").document(uid).collection("challenges").document(challenge.id),
                mapOf("claimed" to true, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf(
                    "xp" to newXp,
                    "level" to newLevel,
                    "coins" to (profile.coins + challenge.rewardCoins),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("kingdoms").document(uid),
                mapOf("xp" to newXp, "level" to newLevel, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/challenges/${challenge.id}")
            Result.failure(e)
        }
    }

    // --- MULTIPLAYER TERRITORY BATTLES ---

    suspend fun initiateBattle(
        attacker: UserProfile,
        defenderId: String,
        defenderName: String,
        defenderKingdomName: String,
        defenderAvatarId: String,
        defenderLevel: Long,
        territoryId: String,
        contestedAreaSqM: Double,
        startImmediately: Boolean,
        simulated: Boolean,
        initialDefenderSteps: Long = 0L
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val now = System.currentTimeMillis()
        val endsAt = now + TimeUnit.HOURS.toMillis(24)
        return try {
            val battleRef = db.collection("battles").document()
            val payload = mapOf(
                "attackerId" to uid,
                "attackerName" to attacker.fullName.take(80),
                "attackerKingdomName" to attacker.kingdomName.take(40),
                "attackerAvatarId" to attacker.avatarId.take(60),
                "attackerLevel" to attacker.level,
                "defenderId" to defenderId.take(128),
                "defenderName" to defenderName.take(80),
                "defenderKingdomName" to defenderKingdomName.take(40),
                "defenderAvatarId" to defenderAvatarId.take(60),
                "defenderLevel" to defenderLevel.coerceIn(1L, 500L),
                "memberUids" to listOf(uid, defenderId),
                "territoryId" to territoryId.take(128),
                "contestedAreaSqM" to contestedAreaSqM.coerceAtLeast(500.0),
                "attackerSteps" to 0L,
                "defenderSteps" to initialDefenderSteps.coerceAtLeast(0L),
                "status" to if (startImmediately) "ACTIVE" else "PENDING",
                "durationHours" to 24L,
                "startsAtMillis" to now,
                "endsAtMillis" to endsAt,
                "simulated" to simulated,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            battleRef.set(payload).await()

            // Create in-app notification
            db.collection("users").document(uid).collection("notifications").document().set(
                mapOf(
                    "userId" to uid,
                    "type" to "BATTLE",
                    "title" to "Territory Battle Declared!",
                    "message" to "24h step showdown vs $defenderKingdomName for ${ProgressionRules.formatArea(contestedAreaSqM)}.",
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(battleRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "battles")
            Result.failure(e)
        }
    }

    suspend fun respondToBattle(battleId: String, accept: Boolean): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val now = System.currentTimeMillis()
        val endsAt = now + TimeUnit.HOURS.toMillis(24)
        return try {
            db.collection("battles").document(battleId).update(
                mapOf(
                    "status" to if (accept) "ACTIVE" else "DECLINED",
                    "startsAtMillis" to now,
                    "endsAtMillis" to endsAt,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "battles/$battleId")
            Result.failure(e)
        }
    }

    suspend fun syncBattleSteps(battle: Battle, addedSteps: Long): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (battle.id.isBlank() || battle.status != "ACTIVE" || addedSteps <= 0L) return Result.success(Unit)
        val fieldName = if (uid == battle.attackerId) "attackerSteps" else "defenderSteps"
        val updatedCount = (if (uid == battle.attackerId) battle.attackerSteps else battle.defenderSteps) + addedSteps
        return try {
            db.collection("battles").document(battle.id).update(
                mapOf(
                    fieldName to updatedCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "battles/${battle.id}")
            Result.failure(e)
        }
    }

    suspend fun concludeBattle(
        profile: UserProfile,
        battle: Battle,
        finalAttackerSteps: Long,
        finalDefenderSteps: Long,
        achievements: List<UserAchievement>
    ): Result<Boolean> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (battle.id.isBlank() || battle.status != "ACTIVE") return Result.success(false)

        // Tie rule: existing defender retains territory
        val attackerWon = finalAttackerSteps > finalDefenderSteps
        val winnerId = if (attackerWon) battle.attackerId else battle.defenderId
        val winnerKingdom = if (attackerWon) battle.attackerKingdomName else battle.defenderKingdomName
        val userWon = winnerId == uid

        val xpGain = if (userWon) 650L else 150L
        val coinGain = if (userWon) 250L else 50L
        val newXp = profile.xp + xpGain
        val newLevel = ProgressionRules.levelForXp(newXp).toLong()
        val newWins = profile.battlesWon + if (userWon) 1L else 0L
        val newLosses = profile.battlesLost + if (userWon) 0L else 1L
        val areaDelta = if (userWon && uid == battle.attackerId) battle.contestedAreaSqM else 0.0
        val newTotalArea = profile.totalAreaSqM + areaDelta

        return try {
            val batch = db.batch()
            batch.update(
                db.collection("battles").document(battle.id),
                mapOf(
                    "status" to "COMPLETED",
                    "attackerSteps" to finalAttackerSteps,
                    "defenderSteps" to finalDefenderSteps,
                    "winnerId" to winnerId,
                    "winnerKingdomName" to winnerKingdom,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val userRef = db.collection("users").document(uid)
            batch.update(
                userRef,
                mapOf(
                    "xp" to newXp,
                    "level" to newLevel,
                    "coins" to (profile.coins + coinGain),
                    "battlesWon" to newWins,
                    "battlesLost" to newLosses,
                    "totalAreaSqM" to newTotalArea,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("kingdoms").document(uid),
                mapOf(
                    "xp" to newXp,
                    "level" to newLevel,
                    "battlesWon" to newWins,
                    "battlesLost" to newLosses,
                    "totalAreaSqM" to newTotalArea,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (userWon) {
                achievements.filter { it.badgeKey == "first_victory" || it.badgeKey == "unstoppable_warrior" }
                    .forEach { a ->
                        if (a.id.isNotBlank()) {
                            batch.update(
                                userRef.collection("achievements").document(a.id),
                                mapOf(
                                    "progress" to newWins.coerceAtMost(a.target),
                                    "unlocked" to (newWins >= a.target),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                    }
            }
            batch.set(
                userRef.collection("notifications").document(),
                mapOf(
                    "userId" to uid,
                    "type" to if (userWon) "VICTORY" else "DEFEAT",
                    "title" to if (userWon) "Battle Victory!" else "Battle Concluded",
                    "message" to if (userWon)
                        "You conquered ${ProgressionRules.formatArea(battle.contestedAreaSqM)} and earned +$xpGain XP!"
                    else
                        "$winnerKingdom held the territory. Keep marching to claim your rematch!",
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(userWon)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "battles/${battle.id}")
            Result.failure(e)
        }
    }

    // --- FRIENDS & ALLIANCES ---

    suspend fun sendFriendRequest(profile: UserProfile, targetKingdom: Kingdom): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (targetKingdom.ownerId == uid) return Result.failure(IllegalArgumentException("Cannot add yourself."))
        return try {
            val docId = listOf(uid, targetKingdom.ownerId).sorted().joinToString("_")
            db.collection("friendships").document(docId).set(
                mapOf(
                    "requesterId" to uid,
                    "requesterName" to profile.fullName.take(80),
                    "requesterKingdomName" to profile.kingdomName.take(40),
                    "recipientId" to targetKingdom.ownerId,
                    "recipientName" to targetKingdom.ownerDisplayName.take(80),
                    "recipientKingdomName" to targetKingdom.kingdomName.take(40),
                    "memberUids" to listOf(uid, targetKingdom.ownerId),
                    "status" to "PENDING",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "friendships")
            Result.failure(e)
        }
    }

    suspend fun respondToFriendRequest(friendshipId: String, accept: Boolean): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        return try {
            db.collection("friendships").document(friendshipId).update(
                mapOf(
                    "status" to if (accept) "ACCEPTED" else "DECLINED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "friendships/$friendshipId")
            Result.failure(e)
        }
    }

    suspend fun createAlliance(
        profile: UserProfile,
        name: String,
        tag: String,
        description: String,
        emblem: String
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanName = name.trim().take(50)
        val cleanTag = tag.trim().uppercase().take(8)
        if (cleanName.length < 2 || cleanTag.length < 2) {
            return Result.failure(IllegalArgumentException("Alliance name and tag require at least 2 characters."))
        }
        return try {
            val batch = db.batch()
            val allianceRef = db.collection("alliances").document()
            batch.set(
                allianceRef,
                mapOf(
                    "name" to cleanName,
                    "tag" to cleanTag,
                    "emblem" to emblem.take(40),
                    "description" to description.trim().take(240),
                    "leaderId" to uid,
                    "leaderName" to profile.fullName.take(80),
                    "memberUids" to listOf(uid),
                    "memberCount" to 1L,
                    "totalAreaSqM" to profile.totalAreaSqM,
                    "totalSteps" to profile.totalSteps,
                    "publicVisible" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf("allianceId" to allianceRef.id, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.update(
                db.collection("kingdoms").document(uid),
                mapOf("allianceId" to allianceRef.id, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "alliances")
            Result.failure(e)
        }
    }

    suspend fun joinAlliance(profile: UserProfile, alliance: Alliance): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (alliance.id.isBlank() || uid in alliance.memberUids) return Result.success(Unit)
        val updatedMembers = (alliance.memberUids + uid).distinct().take(50)
        return try {
            val batch = db.batch()
            batch.update(
                db.collection("alliances").document(alliance.id),
                mapOf(
                    "memberUids" to updatedMembers,
                    "memberCount" to updatedMembers.size.toLong(),
                    "totalAreaSqM" to (alliance.totalAreaSqM + profile.totalAreaSqM),
                    "totalSteps" to (alliance.totalSteps + profile.totalSteps),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("users").document(uid),
                mapOf("allianceId" to alliance.id, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.update(
                db.collection("kingdoms").document(uid),
                mapOf("allianceId" to alliance.id, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "alliances/${alliance.id}")
            Result.failure(e)
        }
    }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (notificationId.isBlank()) return Result.success(Unit)
        return try {
            db.collection("users").document(uid).collection("notifications").document(notificationId)
                .update(mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/notifications/$notificationId")
            Result.failure(e)
        }
    }

    suspend fun deleteAccountData(): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        return try {
            val batch = db.batch()
            batch.delete(db.collection("users").document(uid))
            batch.delete(db.collection("kingdoms").document(uid))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }
}
