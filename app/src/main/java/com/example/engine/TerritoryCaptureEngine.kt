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
    val DEFAULT_FALLBACK_CENTER = GeoPointData(28.6139, 77.2090)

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

    /**
     * Offsets a GeoPointData by [northMeters] and [eastMeters].
     */
    fun offsetPointMeters(origin: GeoPointData, northMeters: Double, eastMeters: Double): GeoPointData {
        val dLat = Math.toDegrees(northMeters / EARTH_RADIUS_M)
        val cosLat = cos(Math.toRadians(origin.lat)).coerceAtLeast(0.05)
        val dLng = Math.toDegrees(eastMeters / (EARTH_RADIUS_M * cosLat))
        return GeoPointData(
            lat = (origin.lat + dLat).coerceIn(-85.0, 85.0),
            lng = (origin.lng + dLng).coerceIn(-179.999, 179.999)
        )
    }

    /**
     * Generates a 6-sided hexagonal territory zone around [center] with area matching [targetAreaSqM].
     */
    fun createHexagonZone(center: GeoPointData, targetAreaSqM: Double): List<GeoPointData> {
        val safeArea = targetAreaSqM.coerceAtLeast(80.0)
        // Area of regular hexagon = (3 * sqrt(3) / 2) * R^2 ≈ 2.598 * R^2
        val radiusM = sqrt(safeArea / 2.598076).coerceIn(7.0, 450.0)
        return (0 until 6).map { idx ->
            val angleRad = Math.toRadians(idx * 60.0)
            offsetPointMeters(
                origin = center,
                northMeters = radiusM * sin(angleRad),
                eastMeters = radiusM * cos(angleRad)
            )
        }
    }

    /**
     * Builds a clean, non-self-intersecting territory polygon and covered area (m²) from any walked GPS route
     * and step count so stopping a capture session always preserves the area covered by the player.
     */
    fun buildCapturedPolygonAndArea(
        points: List<GeoPointData>,
        steps: Long,
        distanceMeters: Double,
        fallbackCenter: GeoPointData? = null
    ): Pair<List<GeoPointData>, Double> {
        val effectiveDist = maxOf(distanceMeters, steps * 0.74)
        val minCoveredArea = maxOf(effectiveDist * 4.5, steps * 1.8, 120.0)

        val validPoints = points.filter { it.lat != 0.0 || it.lng != 0.0 }
        if (validPoints.isEmpty()) {
            val center = fallbackCenter ?: DEFAULT_FALLBACK_CENTER
            val hex = createHexagonZone(center, minCoveredArea)
            return hex to maxOf(calculatePolygonAreaSqM(hex), minCoveredArea)
        }

        if (validPoints.size == 1) {
            val hex = createHexagonZone(validPoints.first(), minCoveredArea)
            return hex to maxOf(calculatePolygonAreaSqM(hex), minCoveredArea)
        }

        // If 3+ points already enclose a meaningful polygon area, order them cleanly around their centroid
        // so minor GPS jitter or crossing paths never cause self-intersection rejection.
        if (validPoints.size >= 3) {
            val rawArea = calculatePolygonAreaSqM(validPoints)
            val centerLat = validPoints.map { it.lat }.average()
            val centerLng = validPoints.map { it.lng }.average()
            val radiallySorted = validPoints
                .distinctBy { "${(it.lat * 100000).toInt()}_${(it.lng * 100000).toInt()}" }
                .sortedBy { pt -> atan2(pt.lat - centerLat, pt.lng - centerLng) }

            val sortedArea = if (radiallySorted.size >= 3) calculatePolygonAreaSqM(radiallySorted) else 0.0
            val bestPoly = if (!hasSelfIntersection(validPoints) && rawArea >= sortedArea) {
                validPoints
            } else {
                radiallySorted
            }
            val polyArea = calculatePolygonAreaSqM(bestPoly)
            if (bestPoly.size >= 3 && polyArea >= 40.0) {
                val finalPoly = if (bestPoly.size > 16) {
                    val step = (bestPoly.size / 12.0).coerceAtLeast(1.0)
                    (0 until 12).map { i -> bestPoly[(i * step).toInt().coerceIn(0, bestPoly.lastIndex)] }
                } else {
                    bestPoly
                }
                return finalPoly to maxOf(polyArea, minCoveredArea)
            }
        }

        // Open path (2+ points along a street/trail): build a buffered corridor polygon around the walked path
        val start = validPoints.first()
        val end = validPoints.last()
        val mid = validPoints[validPoints.size / 2]
        val spanMeters = haversineMeters(start, end)
        if (spanMeters < 4.0) {
            val center = GeoPointData(
                lat = validPoints.map { it.lat }.average(),
                lng = validPoints.map { it.lng }.average()
            )
            val hex = createHexagonZone(center, minCoveredArea)
            return hex to maxOf(calculatePolygonAreaSqM(hex), minCoveredArea)
        }

        val halfWidthM = (minCoveredArea / (spanMeters * 2.0).coerceAtLeast(10.0)).coerceIn(8.0, 65.0)
        val angleRad = atan2(end.lat - start.lat, end.lng - start.lng)
        val perpAngle = angleRad + Math.PI / 2.0
        val dNorth = halfWidthM * sin(perpAngle)
        val dEast = halfWidthM * cos(perpAngle)

        val corridorPoly = listOf(
            offsetPointMeters(start, -dNorth * 0.5, -dEast * 0.5),
            offsetPointMeters(start, dNorth, dEast),
            offsetPointMeters(mid, dNorth * 1.15, dEast * 1.15),
            offsetPointMeters(end, dNorth, dEast),
            offsetPointMeters(end, dNorth * 0.5, dEast * 0.5),
            offsetPointMeters(end, -dNorth, -dEast),
            offsetPointMeters(mid, -dNorth * 1.15, -dEast * 1.15),
            offsetPointMeters(start, -dNorth, -dEast)
        )
        val computedArea = maxOf(calculatePolygonAreaSqM(corridorPoly), minCoveredArea)
        return corridorPoly to computedArea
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
        fallbackCenter: GeoPointData? = null,
        rules: CaptureRulesConfig = CaptureRulesConfig()
    ): CaptureValidationResult {
        val warnings = mutableListOf<String>()
        val vehicleDetected = maxSpeedMps > rules.maxWalkingSpeedMps * 1.5
        val teleportDetected = teleportCount > 2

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

        if (vehicleDetected) {
            return CaptureValidationResult.InvalidRoute(
                "Vehicle speed detected (${String.format(java.util.Locale.US, "%.1f", maxSpeedMps * 3.6)} km/h). Territory capture requires walking on foot.",
                antiCheat
            )
        }

        if (steps <= 0L && distanceMeters < 1.0 && points.isEmpty() && fallbackCenter == null) {
            return CaptureValidationResult.InvalidRoute(
                "Take a few steps with GPS active before stopping capture.",
                antiCheat
            )
        }

        val (cleanPoly, areaSqM) = buildCapturedPolygonAndArea(
            points = points,
            steps = maxOf(steps, (distanceMeters / 0.76).toLong(), 1L),
            distanceMeters = maxOf(distanceMeters, steps * 0.74, 5.0),
            fallbackCenter = fallbackCenter
        )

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
