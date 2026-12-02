package com.example.data.remote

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
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Purely device-local state backend used when signed in with Local Phone OTP Mode.
 * Never calls FirebaseFirestore. All Cloud Firestore sync stays strictly gated behind real
 * Firebase Authentication via StepKingdomRepository.
 */
class LocalStepKingdomBackend(
    private val localAccountStore: LocalAccountStore,
    private val uid: String
) {
    private val _territories = MutableStateFlow<List<Territory>>(emptyList())
    private val _battles = MutableStateFlow<List<Battle>>(emptyList())
    private val _sessions = MutableStateFlow<List<WalkingSession>>(emptyList())
    private val _challenges = MutableStateFlow(seedChallenges(uid))
    private val _achievements = MutableStateFlow(seedAchievements(uid))
    private val _notifications = MutableStateFlow(seedWelcomeNotifications(uid, "Sunrise Keep"))
    private val _friendships = MutableStateFlow<List<Friendship>>(emptyList())
    private val _alliances = MutableStateFlow(seedSampleAlliances())

    fun observeUserProfile(): Flow<UserProfile?> = localAccountStore.profileFlow
    fun observeTerritories(): Flow<List<Territory>> = _territories.asStateFlow()
    fun observeBattles(): Flow<List<Battle>> = _battles.asStateFlow()
    fun observeWalkingSessions(): Flow<List<WalkingSession>> = _sessions.asStateFlow()
    fun observeChallenges(): Flow<List<DailyChallenge>> = _challenges.asStateFlow()
    fun observeAchievements(): Flow<List<UserAchievement>> = _achievements.asStateFlow()
    fun observeNotifications(): Flow<List<GameNotification>> = _notifications.asStateFlow()
    fun observeFriendships(): Flow<List<Friendship>> = _friendships.asStateFlow()
    fun observeAlliances(): Flow<List<Alliance>> = _alliances.asStateFlow()

    fun observePublicKingdoms(): Flow<List<Kingdom>> =
        combine(localAccountStore.profileFlow, _territories) { profile, _ ->
            val list = mutableListOf<Kingdom>()
            if (profile != null) {
                list.add(
                    Kingdom(
                        id = uid,
                        ownerId = uid,
                        ownerDisplayName = profile.fullName,
                        kingdomName = profile.kingdomName,
                        avatarId = profile.avatarId,
                        bannerColor = profile.bannerColor,
                        bannerEmblem = profile.bannerEmblem,
                        level = profile.level,
                        xp = profile.xp,
                        totalSteps = profile.totalSteps,
                        weeklySteps = profile.totalSteps,
                        monthlySteps = profile.totalSteps,
                        totalAreaSqM = profile.totalAreaSqM,
                        territoryCount = profile.territoryCount,
                        battlesWon = profile.battlesWon,
                        battlesLost = profile.battlesLost,
                        population = ((profile.totalAreaSqM / 12.0) + (profile.level * 120L)).toLong(),
                        strength = (profile.level * 150L) + (profile.battlesWon * 300L),
                        country = profile.country,
                        state = profile.state,
                        city = profile.city,
                        publicVisible = true
                    )
                )
            }
            list.addAll(sampleMorningRivals())
            list
        }

    suspend fun createInitialProfileAndKingdom(
        fullName: String,
        kingdomName: String,
        phoneNumber: String?,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        country: String,
        state: String,
        city: String
    ): Result<Unit> {
        val cleanName = fullName.trim().ifBlank { "Sovereign" }.take(80)
        val cleanKingdom = kingdomName.trim().take(40)
        if (cleanKingdom.length < 2) {
            return Result.failure(IllegalArgumentException("Kingdom name must be at least 2 characters."))
        }
        val profile = UserProfile(
            id = uid,
            userId = uid,
            fullName = cleanName,
            kingdomName = cleanKingdom,
            phoneNumber = phoneNumber,
            avatarId = avatarId,
            bannerColor = bannerColor,
            bannerEmblem = bannerEmblem,
            level = 1L,
            xp = 0L,
            coins = 150L,
            shields = 1L,
            streakDays = 1L,
            country = country.ifBlank { "India" },
            state = state.ifBlank { "Morning Valley" },
            city = city.ifBlank { "Sunrise City" }
        )
        localAccountStore.saveProfile(profile)
        _notifications.value = seedWelcomeNotifications(uid, cleanKingdom)
        return Result.success(Unit)
    }

    suspend fun updateProfileAndKingdom(
        current: UserProfile,
        fullName: String,
        kingdomName: String,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        city: String,
        state: String,
        country: String
    ): Result<Unit> {
        localAccountStore.saveProfile(
            current.copy(
                fullName = fullName.trim().take(80),
                kingdomName = kingdomName.trim().take(40),
                avatarId = avatarId,
                bannerColor = bannerColor,
                bannerEmblem = bannerEmblem,
                city = city.trim(),
                state = state.trim(),
                country = country.trim()
            )
        )
        return Result.success(Unit)
    }

    suspend fun updateUserSettings(
        current: UserProfile,
        hideHomeZone: Boolean? = null,
        safetyWarningsEnabled: Boolean? = null,
        notificationsEnabled: Boolean? = null,
        darkModeEnabled: Boolean? = null,
        demoModeEnabled: Boolean? = null
    ): Result<Unit> {
        localAccountStore.saveProfile(
            current.copy(
                hideHomeZone = hideHomeZone ?: current.hideHomeZone,
                safetyWarningsEnabled = safetyWarningsEnabled ?: current.safetyWarningsEnabled,
                notificationsEnabled = notificationsEnabled ?: current.notificationsEnabled,
                darkModeEnabled = darkModeEnabled ?: current.darkModeEnabled,
                demoModeEnabled = demoModeEnabled ?: current.demoModeEnabled
            )
        )
        return Result.success(Unit)
    }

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
        simulated: Boolean
    ): Result<Pair<Territory, Long>> {
        val xpEarned = (steps / 5L) + (areaSqM / 25.0).toLong().coerceIn(50L, 2500L)
        val newXp = profile.xp + xpEarned
        val newLevel = ProgressionRules.levelForXp(newXp).toLong()
        val updated = profile.copy(
            level = newLevel,
            xp = newXp,
            coins = profile.coins + 75L,
            totalSteps = profile.totalSteps + steps,
            todaySteps = profile.todaySteps + steps,
            todayDistanceMeters = profile.todayDistanceMeters + distanceMeters,
            todayCalories = profile.todayCalories + calories,
            todayDurationSec = profile.todayDurationSec + durationSeconds,
            totalAreaSqM = profile.totalAreaSqM + areaSqM,
            territoryCount = profile.territoryCount + 1L
        )
        localAccountStore.saveProfile(updated)

        val now = Timestamp.now()
        val sessionId = UUID.randomUUID().toString()
        val session = WalkingSession(
            id = sessionId,
            userId = uid,
            steps = steps,
            distanceMeters = distanceMeters,
            durationSeconds = durationSeconds,
            calories = calories,
            avgSpeedMps = avgSpeedMps,
            maxSpeedMps = maxSpeedMps,
            capturedAreaSqM = areaSqM,
            loopClosed = true,
            antiCheatStatus = antiCheatStatus,
            simulated = simulated,
            routePoints = polygon.take(100),
            createdAt = now,
            updatedAt = now
        )
        _sessions.value = listOf(session) + _sessions.value

        val territory = Territory(
            id = UUID.randomUUID().toString(),
            ownerId = uid,
            kingdomId = uid,
            kingdomName = profile.kingdomName,
            ownerLevel = newLevel,
            areaSqM = areaSqM,
            stepsUsed = steps,
            distanceMeters = distanceMeters,
            centerLat = polygon.map { it.lat }.average(),
            centerLng = polygon.map { it.lng }.average(),
            polygonPoints = polygon.take(100),
            walkingSessionId = sessionId,
            status = "CLAIMED",
            simulated = simulated,
            createdAt = now,
            updatedAt = now
        )
        _territories.value = listOf(territory) + _territories.value

        _challenges.value = _challenges.value.map { c ->
            if (c.claimed) c else {
                val delta = when (c.category) {
                    "STEPS" -> steps
                    "CAPTURE" -> 1L
                    "DISTANCE" -> distanceMeters.toLong()
                    else -> 0L
                }
                c.copy(currentValue = (c.currentValue + delta).coerceAtMost(c.targetValue))
            }
        }
        _achievements.value = _achievements.value.map { a ->
            val newProg = when (a.badgeKey) {
                "first_kingdom", "territory_master" -> updated.territoryCount
                "steps_10k", "walking_champion" -> updated.totalSteps
                "kingdom_defender", "legendary_emperor" -> updated.level
                else -> a.progress
            }
            a.copy(progress = newProg.coerceAtMost(a.target), unlocked = a.unlocked || newProg >= a.target)
        }
        _notifications.value = listOf(
            GameNotification(
                id = UUID.randomUUID().toString(),
                userId = uid,
                type = "CAPTURE",
                title = "Morning Territory Captured!",
                message = "Claimed ${ProgressionRules.formatArea(areaSqM)} (+$xpEarned XP) for ${profile.kingdomName}.",
                read = false,
                createdAt = now
            )
        ) + _notifications.value
        return Result.success(territory to xpEarned)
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
        val xpEarned = (steps / 6L).coerceAtLeast(10L)
        val newXp = profile.xp + xpEarned
        val updated = profile.copy(
            level = ProgressionRules.levelForXp(newXp).toLong(),
            xp = newXp,
            totalSteps = profile.totalSteps + steps,
            todaySteps = profile.todaySteps + steps,
            todayDistanceMeters = profile.todayDistanceMeters + distanceMeters,
            todayCalories = profile.todayCalories + calories,
            todayDurationSec = profile.todayDurationSec + durationSeconds
        )
        localAccountStore.saveProfile(updated)
        _sessions.value = listOf(
            WalkingSession(
                id = UUID.randomUUID().toString(),
                userId = uid,
                steps = steps,
                distanceMeters = distanceMeters,
                durationSeconds = durationSeconds,
                calories = calories,
                avgSpeedMps = avgSpeedMps,
                maxSpeedMps = maxSpeedMps,
                loopClosed = false,
                antiCheatStatus = antiCheatStatus,
                simulated = simulated,
                routePoints = route.take(100),
                createdAt = Timestamp.now()
            )
        ) + _sessions.value
        return Result.success(Unit)
    }

    suspend fun claimDailyLoginReward(profile: UserProfile, dayNumber: Int, epochDay: Long): Result<Pair<Long, Long>> {
        val xp = dayNumber * 120L
        val coins = dayNumber * 50L
        val shields = if (dayNumber == 7) 2L else if (dayNumber == 3) 1L else 0L
        val newXp = profile.xp + xp
        localAccountStore.saveProfile(
            profile.copy(
                xp = newXp,
                level = ProgressionRules.levelForXp(newXp).toLong(),
                coins = profile.coins + coins,
                shields = profile.shields + shields,
                streakDays = dayNumber.toLong(),
                lastDailyRewardDay = dayNumber.toLong(),
                lastDailyRewardEpochDay = epochDay
            )
        )
        return Result.success(xp to coins)
    }

    suspend fun claimChallengeReward(profile: UserProfile, challenge: DailyChallenge): Result<Unit> {
        val newXp = profile.xp + challenge.rewardXp
        localAccountStore.saveProfile(
            profile.copy(
                xp = newXp,
                level = ProgressionRules.levelForXp(newXp).toLong(),
                coins = profile.coins + challenge.rewardCoins
            )
        )
        _challenges.value = _challenges.value.map { if (it.id == challenge.id) it.copy(claimed = true) else it }
        return Result.success(Unit)
    }

    fun initiateBattle(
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
        initialDefenderSteps: Long
    ): Result<String> {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val battle = Battle(
            id = id,
            attackerId = uid,
            attackerName = attacker.fullName,
            attackerKingdomName = attacker.kingdomName,
            attackerAvatarId = attacker.avatarId,
            attackerLevel = attacker.level,
            defenderId = defenderId,
            defenderName = defenderName,
            defenderKingdomName = defenderKingdomName,
            defenderAvatarId = defenderAvatarId,
            defenderLevel = defenderLevel,
            memberUids = listOf(uid, defenderId),
            territoryId = territoryId,
            contestedAreaSqM = contestedAreaSqM,
            attackerSteps = 0L,
            defenderSteps = initialDefenderSteps,
            status = if (startImmediately) "ACTIVE" else "PENDING",
            durationHours = 24L,
            startsAtMillis = now,
            endsAtMillis = now + TimeUnit.HOURS.toMillis(24),
            simulated = simulated,
            createdAt = Timestamp.now()
        )
        _battles.value = listOf(battle) + _battles.value
        return Result.success(id)
    }

    fun respondToBattle(battleId: String, accept: Boolean): Result<Unit> {
        _battles.value = _battles.value.map {
            if (it.id == battleId) it.copy(status = if (accept) "ACTIVE" else "DECLINED") else it
        }
        return Result.success(Unit)
    }

    fun syncBattleSteps(battle: Battle, addedSteps: Long): Result<Unit> {
        _battles.value = _battles.value.map {
            if (it.id == battle.id) {
                if (uid == it.attackerId) it.copy(attackerSteps = it.attackerSteps + addedSteps)
                else it.copy(defenderSteps = it.defenderSteps + addedSteps)
            } else it
        }
        return Result.success(Unit)
    }

    suspend fun concludeBattle(profile: UserProfile, battle: Battle): Result<Boolean> {
        val attackerWon = battle.attackerSteps > battle.defenderSteps
        val winnerId = if (attackerWon) battle.attackerId else battle.defenderId
        val winnerKingdom = if (attackerWon) battle.attackerKingdomName else battle.defenderKingdomName
        val userWon = winnerId == uid
        val xpGain = if (userWon) 650L else 150L
        val coinGain = if (userWon) 250L else 50L
        val newXp = profile.xp + xpGain
        val areaDelta = if (userWon && uid == battle.attackerId) battle.contestedAreaSqM else 0.0
        localAccountStore.saveProfile(
            profile.copy(
                xp = newXp,
                level = ProgressionRules.levelForXp(newXp).toLong(),
                coins = profile.coins + coinGain,
                battlesWon = profile.battlesWon + if (userWon) 1L else 0L,
                battlesLost = profile.battlesLost + if (userWon) 0L else 1L,
                totalAreaSqM = profile.totalAreaSqM + areaDelta
            )
        )
        _battles.value = _battles.value.map {
            if (it.id == battle.id) it.copy(status = "COMPLETED", winnerId = winnerId, winnerKingdomName = winnerKingdom) else it
        }
        return Result.success(userWon)
    }

    fun sendFriendRequest(profile: UserProfile, target: Kingdom): Result<Unit> {
        val f = Friendship(
            id = "${uid}_${target.ownerId}",
            requesterId = uid,
            requesterName = profile.fullName,
            requesterKingdomName = profile.kingdomName,
            recipientId = target.ownerId,
            recipientName = target.ownerDisplayName,
            recipientKingdomName = target.kingdomName,
            memberUids = listOf(uid, target.ownerId),
            status = "ACCEPTED"
        )
        _friendships.value = listOf(f) + _friendships.value.filterNot { it.id == f.id }
        return Result.success(Unit)
    }

    fun respondToFriendRequest(friendshipId: String, accept: Boolean): Result<Unit> {
        _friendships.value = _friendships.value.map {
            if (it.id == friendshipId) it.copy(status = if (accept) "ACCEPTED" else "DECLINED") else it
        }
        return Result.success(Unit)
    }

    fun createAlliance(profile: UserProfile, name: String, tag: String, description: String, emblem: String): Result<Unit> {
        val a = Alliance(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            tag = tag.trim().uppercase().take(5),
            description = description.trim(),
            leaderId = uid,
            leaderName = profile.fullName,
            emblem = emblem,
            memberUids = listOf(uid),
            memberCount = 1L,
            totalAreaSqM = profile.totalAreaSqM,
            publicVisible = true
        )
        _alliances.value = listOf(a) + _alliances.value
        return Result.success(Unit)
    }

    fun joinAlliance(profile: UserProfile, alliance: Alliance): Result<Unit> {
        _alliances.value = _alliances.value.map {
            if (it.id == alliance.id && uid !in it.memberUids) {
                it.copy(
                    memberUids = it.memberUids + uid,
                    memberCount = it.memberCount + 1L,
                    totalAreaSqM = it.totalAreaSqM + profile.totalAreaSqM
                )
            } else it
        }
        return Result.success(Unit)
    }

    fun markNotificationRead(id: String) {
        _notifications.value = _notifications.value.map { if (it.id == id) it.copy(read = true) else it }
    }

    suspend fun deleteAccountData(): Result<Unit> {
        localAccountStore.deleteLocalAccount()
        return Result.success(Unit)
    }

    private companion object {
        fun seedChallenges(uid: String) = listOf(
            DailyChallenge("daily_5k", uid, "Morning Kickstart: 3,000 Steps", "Start your morning with 3,000 energizing steps.", "STEPS", 3000L, 0L, 250L, 125L, false, "DAILY"),
            DailyChallenge("daily_10k", uid, "Dawn Champion: 8,000 Steps", "Keep your morning momentum going all day.", "STEPS", 8000L, 0L, 500L, 250L, false, "DAILY"),
            DailyChallenge("daily_capture", uid, "Sunrise Loop: Capture Territory", "Complete a closed walking loop to expand your realm.", "CAPTURE", 1L, 0L, 400L, 200L, false, "DAILY"),
            DailyChallenge("daily_3km", uid, "Morning Mile: Walk 3 Kilometres", "Cover 3 km on foot and claim royal gold.", "DISTANCE", 3000L, 0L, 300L, 150L, false, "DAILY"),
            DailyChallenge("weekly_streak", uid, "7-Day Morning Walk Streak", "Stay consistent all week for a massive reward.", "STREAK", 7L, 1L, 800L, 400L, false, "WEEKLY")
        )

        fun seedAchievements(uid: String) = listOf(
            UserAchievement("first_kingdom", uid, "first_kingdom", "First Kingdom", "Capture your very first morning territory loop.", false, 0L, 1L, 300L),
            UserAchievement("steps_10k", uid, "steps_10k", "10,000 Steps", "Accumulate 10,000 verified walking steps.", false, 0L, 10000L, 400L),
            UserAchievement("first_victory", uid, "first_victory", "First Battle Victory", "Triumph in a 24-hour territory battle.", false, 0L, 1L, 500L),
            UserAchievement("territory_master", uid, "territory_master", "Territory Master", "Control 5 distinct territories.", false, 0L, 5L, 750L)
        )

        fun seedWelcomeNotifications(uid: String, kingdomName: String) = listOf(
            GameNotification(
                id = "welcome_scroll",
                userId = uid,
                type = "WELCOME",
                title = "Rise & Rule Step Kingdom!",
                message = "Your realm '$kingdomName' is ready! Step out for a refreshing morning walk loop to capture your first territory.",
                read = false,
                createdAt = Timestamp.now()
            )
        )

        fun sampleMorningRivals() = listOf(
            Kingdom(
                id = "rival_1", ownerId = "rival_1", ownerDisplayName = "Aarav Sharma", kingdomName = "Dawn Citadel",
                avatarId = "crimson_lord", bannerColor = "red", bannerEmblem = "sword", level = 12L, xp = 8400L,
                totalSteps = 142500L, weeklySteps = 38400L, monthlySteps = 142500L, totalAreaSqM = 342000.0,
                territoryCount = 6L, battlesWon = 8L, battlesLost = 2L, population = 950L, strength = 2800L,
                country = "India", state = "Maharashtra", city = "Pune", publicVisible = true
            ),
            Kingdom(
                id = "rival_2", ownerId = "rival_2", ownerDisplayName = "Priya Nair", kingdomName = "Sunrise Vale",
                avatarId = "azure_warden", bannerColor = "blue", bannerEmblem = "crown", level = 10L, xp = 6200L,
                totalSteps = 118200L, weeklySteps = 31900L, monthlySteps = 118200L, totalAreaSqM = 268000.0,
                territoryCount = 5L, battlesWon = 6L, battlesLost = 1L, population = 780L, strength = 2340L,
                country = "India", state = "Karnataka", city = "Bengaluru", publicVisible = true
            ),
            Kingdom(
                id = "rival_3", ownerId = "rival_3", ownerDisplayName = "Kewal Chhetri", kingdomName = "Golden Ridge",
                avatarId = "golden_queen", bannerColor = "gold", bannerEmblem = "castle", level = 9L, xp = 5100L,
                totalSteps = 96400L, weeklySteps = 24600L, monthlySteps = 96400L, totalAreaSqM = 194000.0,
                territoryCount = 4L, battlesWon = 5L, battlesLost = 3L, population = 640L, strength = 1980L,
                country = "Nepal", state = "Bagmati", city = "Kathmandu", publicVisible = true
            )
        )

        fun seedSampleAlliances() = listOf(
            Alliance(
                id = "alliance_dawn",
                name = "Early Risers Guild",
                tag = "DAWN",
                emblem = "crown",
                description = "Morning walkers conquering parks before 8 AM.",
                leaderId = "rival_1",
                leaderName = "Aarav Sharma",
                memberUids = listOf("rival_1", "rival_2"),
                memberCount = 2L,
                totalAreaSqM = 610000.0,
                totalSteps = 260700L,
                publicVisible = true
            )
        )
    }
}
