package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlin.math.max
import kotlin.math.roundToInt

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class GeoPointData(
    val lat: Double = 0.0,
    val lng: Double = 0.0
) {
    fun toMap(): Map<String, Double> = mapOf("lat" to lat, "lng" to lng)
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val kingdomName: String = "",
    val email: String? = null,
    val phoneNumber: String? = null,
    val avatarId: String = "royal_knight",
    val bannerColor: String = "purple",
    val bannerEmblem: String = "crown",
    val level: Long = 1L,
    val xp: Long = 0L,
    val coins: Long = 100L,
    val shields: Long = 1L,
    val totalSteps: Long = 0L,
    val todaySteps: Long = 0L,
    val todayDistanceMeters: Double = 0.0,
    val todayCalories: Long = 0L,
    val todayDurationSec: Long = 0L,
    val totalAreaSqM: Double = 0.0,
    val territoryCount: Long = 0L,
    val battlesWon: Long = 0L,
    val battlesLost: Long = 0L,
    val streakDays: Long = 1L,
    val lastDailyRewardDay: Long = 0L,
    val lastDailyRewardEpochDay: Long = 0L,
    val hideHomeZone: Boolean = true,
    val safetyWarningsEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val darkModeEnabled: Boolean = true,
    val demoModeEnabled: Boolean = false,
    val allianceId: String? = null,
    val country: String = "United States",
    val state: String = "California",
    val city: String = "San Francisco",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val rankTitle: String get() = ProgressionRules.rankForLevel(level.toInt())
    val nextLevelXp: Long get() = ProgressionRules.xpRequiredForNextLevel(level.toInt())
    val currentLevelProgress: Float get() = ProgressionRules.levelProgressFraction(xp, level.toInt())
    val winRatePercent: Int
        get() {
            val total = battlesWon + battlesLost
            return if (total == 0L) 0 else ((battlesWon * 100.0) / total).roundToInt()
        }
    val population: Long get() = ((totalAreaSqM / 12.0) + (level * 120L) + (territoryCount * 250L)).toLong()
    val kingdomStrength: Long get() = (level * 150L) + (battlesWon * 300L) + (territoryCount * 220L) + (totalSteps / 100L)
}

@Keep
@IgnoreExtraProperties
data class Kingdom(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerDisplayName: String = "",
    val kingdomName: String = "",
    val avatarId: String = "royal_knight",
    val bannerColor: String = "purple",
    val bannerEmblem: String = "crown",
    val level: Long = 1L,
    val xp: Long = 0L,
    val totalSteps: Long = 0L,
    val weeklySteps: Long = 0L,
    val monthlySteps: Long = 0L,
    val totalAreaSqM: Double = 0.0,
    val territoryCount: Long = 0L,
    val battlesWon: Long = 0L,
    val battlesLost: Long = 0L,
    val population: Long = 0L,
    val strength: Long = 150L,
    val country: String = "United States",
    val state: String = "California",
    val city: String = "San Francisco",
    val allianceId: String? = null,
    val publicVisible: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val rankTitle: String get() = ProgressionRules.rankForLevel(level.toInt())
}

@Keep
@IgnoreExtraProperties
data class Territory(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val kingdomId: String = "",
    val kingdomName: String = "",
    val ownerLevel: Long = 1L,
    val areaSqM: Double = 0.0,
    val stepsUsed: Long = 0L,
    val distanceMeters: Double = 0.0,
    val centerLat: Double = 0.0,
    val centerLng: Double = 0.0,
    val polygonPoints: List<GeoPointData> = emptyList(),
    val walkingSessionId: String = "",
    val status: String = "CLAIMED",
    val lastBattleId: String? = null,
    val simulated: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WalkingSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val steps: Long = 0L,
    val distanceMeters: Double = 0.0,
    val durationSeconds: Long = 0L,
    val calories: Long = 0L,
    val avgSpeedMps: Double = 0.0,
    val maxSpeedMps: Double = 0.0,
    val capturedAreaSqM: Double = 0.0,
    val loopClosed: Boolean = false,
    val antiCheatStatus: String = "VERIFIED",
    val simulated: Boolean = false,
    val routePoints: List<GeoPointData> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Battle(
    @DocumentId val id: String = "",
    val attackerId: String = "",
    val attackerName: String = "",
    val attackerKingdomName: String = "",
    val attackerAvatarId: String = "royal_knight",
    val attackerLevel: Long = 1L,
    val defenderId: String = "",
    val defenderName: String = "",
    val defenderKingdomName: String = "",
    val defenderAvatarId: String = "crimson_lord",
    val defenderLevel: Long = 1L,
    val memberUids: List<String> = emptyList(),
    val territoryId: String = "",
    val contestedAreaSqM: Double = 0.0,
    val attackerSteps: Long = 0L,
    val defenderSteps: Long = 0L,
    val status: String = "PENDING",
    val winnerId: String? = null,
    val winnerKingdomName: String? = null,
    val durationHours: Long = 24L,
    val startsAtMillis: Long = 0L,
    val endsAtMillis: Long = 0L,
    val simulated: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DailyChallenge(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "STEPS",
    val targetValue: Long = 5000L,
    val currentValue: Long = 0L,
    val rewardXp: Long = 250L,
    val rewardCoins: Long = 100L,
    val claimed: Boolean = false,
    val periodType: String = "DAILY",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val progressFraction: Float get() = if (targetValue <= 0L) 0f else (currentValue.toFloat() / targetValue).coerceIn(0f, 1f)
    val readyToClaim: Boolean get() = !claimed && currentValue >= targetValue
}

@Keep
@IgnoreExtraProperties
data class UserAchievement(
    @DocumentId val id: String = "",
    val userId: String = "",
    val badgeKey: String = "",
    val title: String = "",
    val description: String = "",
    val unlocked: Boolean = false,
    val progress: Long = 0L,
    val target: Long = 1L,
    val rewardXp: Long = 300L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val progressFraction: Float get() = if (target <= 0L) 0f else (progress.toFloat() / target).coerceIn(0f, 1f)
}

@Keep
@IgnoreExtraProperties
data class GameNotification(
    @DocumentId val id: String = "",
    val userId: String = "",
    val type: String = "SYSTEM",
    val title: String = "",
    val message: String = "",
    val read: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Friendship(
    @DocumentId val id: String = "",
    val requesterId: String = "",
    val requesterName: String = "",
    val requesterKingdomName: String = "",
    val recipientId: String = "",
    val recipientName: String = "",
    val recipientKingdomName: String = "",
    val memberUids: List<String> = emptyList(),
    val status: String = "PENDING",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Alliance(
    @DocumentId val id: String = "",
    val name: String = "",
    val tag: String = "",
    val emblem: String = "shield",
    val description: String = "",
    val leaderId: String = "",
    val leaderName: String = "",
    val memberUids: List<String> = emptyList(),
    val memberCount: Long = 1L,
    val totalAreaSqM: Double = 0.0,
    val totalSteps: Long = 0L,
    val publicVisible: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

object ProgressionRules {
    fun rankForLevel(level: Int): String = when {
        level <= 5 -> "Explorer"
        level <= 10 -> "Warrior"
        level <= 20 -> "Knight"
        level <= 30 -> "Commander"
        level <= 50 -> "King"
        else -> "Emperor"
    }

    fun xpForLevelStart(level: Int): Long {
        if (level <= 1) return 0L
        val n = (level - 1).toLong()
        return n * 600L + (n * (n - 1L) / 2L) * 180L
    }

    fun xpRequiredForNextLevel(level: Int): Long = xpForLevelStart(level + 1)

    fun levelForXp(xp: Long): Int {
        var lvl = 1
        while (lvl < 500 && xp >= xpForLevelStart(lvl + 1)) {
            lvl++
        }
        return lvl
    }

    fun levelProgressFraction(xp: Long, level: Int): Float {
        val start = xpForLevelStart(level)
        val end = xpForLevelStart(level + 1)
        val span = max(1L, end - start)
        return ((xp - start).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    }

    fun formatArea(areaSqM: Double): String {
        return if (areaSqM >= 100_000.0) {
            String.format(java.util.Locale.US, "%.2f km²", areaSqM / 1_000_000.0)
        } else if (areaSqM >= 10_000.0) {
            String.format(java.util.Locale.US, "%.3f km²", areaSqM / 1_000_000.0)
        } else {
            String.format(java.util.Locale.US, "%,d m²", areaSqM.roundToInt())
        }
    }

    fun formatDistance(meters: Double): String {
        return if (meters >= 1000.0) {
            String.format(java.util.Locale.US, "%.2f km", meters / 1000.0)
        } else {
            String.format(java.util.Locale.US, "%d m", meters.roundToInt())
        }
    }

    fun formatDuration(seconds: Long): String {
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return String.format(java.util.Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    }
}

data class DemoZone(
    val id: String,
    val name: String,
    val ownerName: String,
    val level: Int,
    val type: ZoneColorType,
    val areaSqM: Double,
    val center: GeoPointData,
    val polygon: List<GeoPointData>
)

enum class ZoneColorType {
    OWN, RIVAL, ALLIED, AVAILABLE, BONUS_GOLD
}
