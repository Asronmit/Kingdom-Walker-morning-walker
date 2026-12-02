package com.example.engine

import com.example.data.model.GeoPointData
import com.example.data.model.Territory
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class CaptureRulesConfig(
    val minVerifiedSteps: Long = 200L,
    val minDistanceMeters: Double = 100.0,
    val loopClosureRadiusMeters: Double = 20.0,
    val minAreaSqM: Double = 500.0,
    val maxWalkingSpeedMps: Double = 4.2,
    val maxGpsAccuracyMeters: Float = 35f,
    val maxTeleportJumpMeters: Double = 85.0
)

data class AntiCheatAssessment(
    val status: String, // VERIFIED, FLAGGED
    val warnings: List<String>,
    val vehicleDetected: Boolean = false,
    val teleportDetected: Boolean = false,
    val mockLocationDetected: Boolean = false
)

sealed interface CaptureValidationResult {
    data class ValidCapture(
        val areaSqM: Double,
        val polygon: List<GeoPointData>,
        val overlappingRivalTerritory: Territory?,
        val antiCheat: AntiCheatAssessment
    ) : CaptureValidationResult

    data class InvalidRoute(
        val reason: String,
        val antiCheat: AntiCheatAssessment
    ) : CaptureValidationResult
}

object TerritoryCaptureEngine {
    private const val EARTH_RADIUS_M = 6_371_000.0
    val DEFAULT_FALLBACK_CENTER = GeoPointData(20.5937, 78.9629)

    fun haversineMeters(a: GeoPointData, b: GeoPointData): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val sinLat = sin(dLat / 2.0)
        val sinLng = sin(dLng / 2.0)
        val h = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLng * sinLng
        return 2.0 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt((1.0 - h).coerceAtLeast(0.0)))
    }

    fun totalPathDistanceMeters(points: List<GeoPointData>): Double {
        if (points.size < 2) return 0.0
        var sum = 0.0
        for (i in 1 until points.size) {
            sum += haversineMeters(points[i - 1], points[i])
        }
        return sum
    }

    fun distanceToStartMeters(points: List<GeoPointData>): Double {
        if (points.size < 2) return Double.MAX_VALUE
        return haversineMeters(points.first(), points.last())
    }

    /**
     * Calculates enclosed geographical area in square meters using local equirectangular
     * tangent-plane projection + Shoelace formula (accurate to <0.1% for city/kingdom scales).
     */
    fun calculatePolygonAreaSqM(points: List<GeoPointData>): Double {
        if (points.size < 3) return 0.0
        val refLat = points.map { it.lat }.average()
        val refLng = points.map { it.lng }.average()
        val cosRefLat = cos(Math.toRadians(refLat))

        val projected = points.map { p ->
            val x = Math.toRadians(p.lng - refLng) * EARTH_RADIUS_M * cosRefLat
            val y = Math.toRadians(p.lat - refLat) * EARTH_RADIUS_M
            x to y
        }

        var sum = 0.0
        for (i in projected.indices) {
            val (x1, y1) = projected[i]
            val (x2, y2) = projected[(i + 1) % projected.size]
            sum += (x1 * y2) - (x2 * y1)
        }
        return abs(sum) * 0.5
    }

    fun hasSelfIntersection(points: List<GeoPointData>): Boolean {
        if (points.size < 4) return false
        val n = points.size
        for (i in 0 until n) {
            val a1 = points[i]
            val a2 = points[(i + 1) % n]
            for (j in i + 2 until n) {
                if (i == 0 && j == n - 1) continue
                val b1 = points[j]
                val b2 = points[(j + 1) % n]
                if (segmentsIntersect(a1, a2, b1, b2)) return true
            }
        }
        return false
    }

    private fun segmentsIntersect(
        a1: GeoPointData,
        a2: GeoPointData,
        b1: GeoPointData,
        b2: GeoPointData
    ): Boolean {
        fun orient(p: GeoPointData, q: GeoPointData, r: GeoPointData): Double {
            return (q.lng - p.lng) * (r.lat - p.lat) - (q.lat - p.lat) * (r.lng - p.lng)
        }
        val o1 = orient(a1, a2, b1)
        val o2 = orient(a1, a2, b2)
        val o3 = orient(b1, b2, a1)
        val o4 = orient(b1, b2, a2)
        return (o1 * o2 < 0.0) && (o3 * o4 < 0.0)
    }

    fun isPointInPolygon(point: GeoPointData, polygon: List<GeoPointData>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val xi = polygon[i].lng
            val yi = polygon[i].lat
            val xj = polygon[j].lng
            val yj = polygon[j].lat
            val intersect = ((yi > point.lat) != (yj > point.lat)) &&
                (point.lng < (xj - xi) * (point.lat - yi) / ((yj - yi).takeIf { it != 0.0 } ?: 1e-12) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    fun polygonsOverlap(polyA: List<GeoPointData>, polyB: List<GeoPointData>): Boolean {
        if (polyA.size < 3 || polyB.size < 3) return false
        // Fast bounding-box rejection
        val minLatA = polyA.minOf { it.lat }
        val maxLatA = polyA.maxOf { it.lat }
        val minLngA = polyA.minOf { it.lng }
        val maxLngA = polyA.maxOf { it.lng }
        val minLatB = polyB.minOf { it.lat }
        val maxLatB = polyB.maxOf { it.lat }
        val minLngB = polyB.minOf { it.lng }
        val maxLngB = polyB.maxOf { it.lng }
        if (maxLatA < minLatB || maxLatB < minLatA || maxLngA < minLngB || maxLngB < minLngA) {
            return false
        }
        if (polyA.any { isPointInPolygon(it, polyB) } || polyB.any { isPointInPolygon(it, polyA) }) {
            return true
        }
        for (i in polyA.indices) {
            val a1 = polyA[i]
            val a2 = polyA[(i + 1) % polyA.size]
            for (j in polyB.indices) {
                val b1 = polyB[j]
                val b2 = polyB[(j + 1) % polyB.size]
                if (segmentsIntersect(a1, a2, b1, b2)) return true
            }
        }
        return false
    }

    fun validateCapture(
        points: List<GeoPointData>,
        steps: Long,
        distanceMeters: Double,
        maxSpeedMps: Double,
        mockDetected: Boolean,
        teleportCount: Int,
        currentUserId: String,
        existingTerritories: List<Territory>,
        rules: CaptureRulesConfig = CaptureRulesConfig()
    ): CaptureValidationResult {
        val warnings = mutableListOf<String>()
        val vehicleDetected = maxSpeedMps > rules.maxWalkingSpeedMps
        val teleportDetected = teleportCount > 0

        if (mockDetected) warnings.add("Mock GPS provider signal detected")
        if (vehicleDetected) warnings.add("Speed exceeded walking threshold (${String.format(java.util.Locale.US, "%.1f", maxSpeedMps * 3.6)} km/h)")
        if (teleportDetected) warnings.add("GPS coordinate jump flagged for review")

        val antiCheat = AntiCheatAssessment(
            status = if (warnings.isNotEmpty()) "FLAGGED" else "VERIFIED",
            warnings = warnings,
            vehicleDetected = vehicleDetected,
            teleportDetected = teleportDetected,
            mockLocationDetected = mockDetected
        )

        if (points.size < 4) {
            return CaptureValidationResult.InvalidRoute(
                "Walk further to record enough GPS waypoints before closing a loop.",
                antiCheat
            )
        }
        if (steps < rules.minVerifiedSteps) {
            return CaptureValidationResult.InvalidRoute(
                "Need at least ${rules.minVerifiedSteps} verified steps (recorded $steps).",
                antiCheat
            )
        }
        if (distanceMeters < rules.minDistanceMeters) {
            return CaptureValidationResult.InvalidRoute(
                "Minimum loop distance is ${rules.minDistanceMeters.toInt()}m (recorded ${distanceMeters.toInt()}m).",
                antiCheat
            )
        }

        val closureDist = distanceToStartMeters(points)
        if (closureDist > rules.loopClosureRadiusMeters) {
            return CaptureValidationResult.InvalidRoute(
                "Return within ${rules.loopClosureRadiusMeters.toInt()}m of your starting flag to close the loop (currently ${closureDist.toInt()}m away).",
                antiCheat
            )
        }

        val cleanPoly = if (haversineMeters(points.first(), points.last()) < 5.0) {
            points.dropLast(1)
        } else points

        if (hasSelfIntersection(cleanPoly)) {
            return CaptureValidationResult.InvalidRoute(
                "Self-intersecting route detected. Walk a clean outer boundary without crossing your own path.",
                antiCheat
            )
        }

        val areaSqM = calculatePolygonAreaSqM(cleanPoly)
        if (areaSqM < rules.minAreaSqM) {
            return CaptureValidationResult.InvalidRoute(
                "Enclosed area (${areaSqM.toInt()} m²) is below the ${rules.minAreaSqM.toInt()} m² kingdom minimum.",
                antiCheat
            )
        }

        if (vehicleDetected) {
            return CaptureValidationResult.InvalidRoute(
                "Vehicle speed detected (${String.format(java.util.Locale.US, "%.1f", maxSpeedMps * 3.6)} km/h). Territory capture requires walking on foot.",
                antiCheat
            )
        }

        val rivalOverlap = existingTerritories.firstOrNull { territory ->
            territory.ownerId != currentUserId && polygonsOverlap(cleanPoly, territory.polygonPoints)
        }

        return CaptureValidationResult.ValidCapture(
            areaSqM = areaSqM,
            polygon = cleanPoly,
            overlappingRivalTerritory = rivalOverlap,
            antiCheat = antiCheat
        )
    }
}
