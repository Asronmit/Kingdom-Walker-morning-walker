package com.example.data.remote

import com.example.data.model.GeoPointData
import com.google.firebase.Firebase
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Typed client for calling trusted Firebase Cloud Functions (us-central1) on kingdom-walker-dc2e9.
 * Every sensitive mutation (rewards, coin conversions, payouts, walking anti-cheat, territory capture,
 * battle adjudication, subscription receipt verification) executes strictly on the server.
 */
class BackendFunctionsClient(
    private val functions: FirebaseFunctions = Firebase.functions("us-central1")
) {
    private suspend fun callMap(name: String, payload: Map<String, Any?>): Result<Map<String, Any?>> {
        return try {
            val callable = functions.getHttpsCallable(name)
            val result = callable.call(payload).await()
            @Suppress("UNCHECKED_CAST")
            val data = result.data as? Map<String, Any?> ?: emptyMap()
            Result.success(data)
        } catch (e: FirebaseFunctionsException) {
            val friendly = when (e.code) {
                FirebaseFunctionsException.Code.UNAVAILABLE,
                FirebaseFunctionsException.Code.NOT_FOUND ->
                    "Backend Cloud Functions are not deployed yet for kingdom-walker-dc2e9. Deploy /functions first."
                FirebaseFunctionsException.Code.FAILED_PRECONDITION ->
                    e.message ?: "Action is currently unavailable."
                FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                    e.message ?: "Permission denied by security policy."
                else -> e.message ?: "Backend request failed (${e.code.name})."
            }
            Result.failure(IllegalStateException(friendly, e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun bootstrapUserProfile(
        fullName: String,
        kingdomName: String,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        city: String,
        state: String,
        country: String
    ): Result<Map<String, Any?>> = callMap(
        "bootstrapUserProfile",
        mapOf(
            "fullName" to fullName,
            "kingdomName" to kingdomName,
            "avatarId" to avatarId,
            "bannerColor" to bannerColor,
            "bannerEmblem" to bannerEmblem,
            "city" to city,
            "state" to state,
            "country" to country,
            "platform" to "android"
        )
    )

    suspend fun submitWalkingSession(
        steps: Long,
        distanceMeters: Double,
        durationSeconds: Long,
        maxSpeedMps: Double,
        routePoints: List<GeoPointData>
    ): Result<Map<String, Any?>> = callMap(
        "submitWalkingSession",
        mapOf(
            "steps" to steps,
            "distanceMeters" to distanceMeters,
            "durationSeconds" to durationSeconds,
            "maxSpeedMps" to maxSpeedMps,
            "routePoints" to routePoints.take(240).map { it.toMap() },
            "platform" to "android"
        )
    )

    suspend fun claimDailyCheckIn(): Result<Map<String, Any?>> = callMap(
        "claimDailyCheckIn",
        mapOf("platform" to "android")
    )

    suspend fun claimStepMilestone(milestoneId: String): Result<Map<String, Any?>> = callMap(
        "claimStepMilestone",
        mapOf("milestoneId" to milestoneId, "platform" to "android")
    )

    suspend fun claimChallengeReward(challengeId: String): Result<Map<String, Any?>> = callMap(
        "claimChallengeReward",
        mapOf("challengeId" to challengeId, "platform" to "android")
    )

    suspend fun claimRewardedAd(): Result<Map<String, Any?>> = callMap(
        "claimRewardedAd",
        mapOf(
            "adNonce" to UUID.randomUUID().toString(),
            "platform" to "android"
        )
    )

    suspend fun convertCoinsToCash(coins: Long): Result<Map<String, Any?>> = callMap(
        "convertCoinsToCash",
        mapOf(
            "coins" to coins,
            "idempotencyKey" to UUID.randomUUID().toString(),
            "platform" to "android"
        )
    )

    suspend fun requestPayout(
        payoutMethod: String,
        payoutDestination: String,
        cashAmount: Double,
        currency: String = "INR"
    ): Result<Map<String, Any?>> = callMap(
        "requestPayout",
        mapOf(
            "payoutMethod" to payoutMethod,
            "payoutDestination" to payoutDestination,
            "cashAmount" to cashAmount,
            "currency" to currency,
            "platform" to "android"
        )
    )

    suspend fun verifyPlaySubscription(
        productId: String,
        purchaseToken: String
    ): Result<Map<String, Any?>> = callMap(
        "verifyPlaySubscription",
        mapOf(
            "productId" to productId,
            "purchaseToken" to purchaseToken
        )
    )

    suspend fun createBattle(territoryId: String): Result<Map<String, Any?>> = callMap(
        "createBattle",
        mapOf("territoryId" to territoryId)
    )

    suspend fun respondToBattle(battleId: String, accept: Boolean): Result<Map<String, Any?>> = callMap(
        "respondToBattle",
        mapOf("battleId" to battleId, "accept" to accept)
    )

    suspend fun resolveBattle(battleId: String): Result<Map<String, Any?>> = callMap(
        "resolveBattle",
        mapOf("battleId" to battleId)
    )

    suspend fun createAlliance(
        name: String,
        tag: String,
        description: String,
        emblem: String
    ): Result<Map<String, Any?>> = callMap(
        "createAlliance",
        mapOf(
            "name" to name,
            "tag" to tag,
            "description" to description,
            "emblem" to emblem
        )
    )

    suspend fun joinAlliance(allianceId: String): Result<Map<String, Any?>> = callMap(
        "joinAlliance",
        mapOf("allianceId" to allianceId)
    )
}
