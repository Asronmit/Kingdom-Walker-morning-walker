package com.example.engine

import com.example.data.model.DemoZone
import com.example.data.model.GeoPointData
import com.example.data.model.Kingdom
import com.example.data.model.Territory
import com.example.data.model.ZoneColorType
import kotlin.math.PI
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
    val status: String, // VERIFIED, FLAGGED, DEMO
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
        val overlappingDemoZone: DemoZone?,
        val antiCheat: AntiCheatAssessment
    ) : CaptureValidationResult

    data class InvalidRoute(
        val reason: String,
        val antiCheat: AntiCheatAssessment
    ) : CaptureValidationResult
}

object TerritoryCaptureEngine {
    private const val EARTH_RADIUS_M = 6_371_000.0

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
        simulated: Boolean,
        currentUserId: String,
        existingTerritories: List<Territory>,
        demoZones: List<DemoZone>,
        rules: CaptureRulesConfig = CaptureRulesConfig()
    ): CaptureValidationResult {
        val warnings = mutableListOf<String>()
        val vehicleDetected = !simulated && maxSpeedMps > rules.maxWalkingSpeedMps
        val teleportDetected = !simulated && teleportCount > 0

        if (mockDetected && !simulated) warnings.add("Mock GPS provider signal detected")
        if (vehicleDetected) warnings.add("Speed exceeded walking threshold (${String.format(java.util.Locale.US, "%.1f", maxSpeedMps * 3.6)} km/h)")
        if (teleportDetected) warnings.add("GPS coordinate jump flagged for review")

        val antiCheat = AntiCheatAssessment(
            status = when {
                simulated -> "DEMO"
                warnings.isNotEmpty() -> "FLAGGED"
                else -> "VERIFIED"
            },
            warnings = warnings,
            vehicleDetected = vehicleDetected,
            teleportDetected = teleportDetected,
            mockLocationDetected = mockDetected && !simulated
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

        val demoOverlap = if (simulated && rivalOverlap == null) {
            demoZones.firstOrNull { zone ->
                zone.type == ZoneColorType.RIVAL && polygonsOverlap(cleanPoly, zone.polygon)
            }
        } else null

        return CaptureValidationResult.ValidCapture(
            areaSqM = areaSqM,
            polygon = cleanPoly,
            overlappingRivalTerritory = rivalOverlap,
            overlappingDemoZone = demoOverlap,
            antiCheat = antiCheat
        )
    }
}

enum class DemoLoopShape(val label: String, val targetAreaLabel: String) {
    CITADEL_HEX("Citadel Loop (Unclaimed)", "~28,500 m²"),
    ROYAL_CROWN("Grand Park Loop (Unclaimed)", "~46,200 m²"),
    RIVAL_RAID("Rival Border Raid (Triggers Battle)", "~34,000 m²")
}

object DemoWorldProvider {
    // Default anchor near Golden Gate Park / San Francisco when GPS is unavailable in Demo Mode
    val DEFAULT_CENTER = GeoPointData(37.7694, -122.4862)

    fun generatePolygonAround(
        center: GeoPointData,
        radiusLatDeg: Double,
        radiusLngDeg: Double,
        sides: Int = 8,
        phaseOffset: Double = 0.0,
        irregularity: Double = 0.14
    ): List<GeoPointData> {
        return (0 until sides).map { i ->
            val angle = (2.0 * PI * i / sides) + phaseOffset
            val wobble = 1.0 + irregularity * sin(angle * 3.0 + phaseOffset)
            GeoPointData(
                lat = center.lat + radiusLatDeg * wobble * sin(angle),
                lng = center.lng + radiusLngDeg * wobble * cos(angle)
            )
        }
    }

    fun generateDemoZones(center: GeoPointData = DEFAULT_CENTER): List<DemoZone> {
        val rivalCenter1 = GeoPointData(center.lat + 0.0022, center.lng + 0.0024)
        val rivalPoly1 = generatePolygonAround(rivalCenter1, 0.0011, 0.0014, sides = 7, phaseOffset = 0.4)

        val alliedCenter = GeoPointData(center.lat - 0.0024, center.lng + 0.0020)
        val alliedPoly = generatePolygonAround(alliedCenter, 0.0010, 0.0012, sides = 6, phaseOffset = 0.8)

        val neutralCenter = GeoPointData(center.lat - 0.0018, center.lng - 0.0025)
        val neutralPoly = generatePolygonAround(neutralCenter, 0.0012, 0.0013, sides = 8, phaseOffset = 0.2)

        val bonusCenter = GeoPointData(center.lat + 0.0020, center.lng - 0.0022)
        val bonusPoly = generatePolygonAround(bonusCenter, 0.00075, 0.0009, sides = 5, phaseOffset = 0.1, irregularity = 0.06)

        return listOf(
            DemoZone(
                id = "demo_rival_ironhold",
                name = "Ironhold Bastion (Demo)",
                ownerName = "Aman Thapa",
                level = 11,
                type = ZoneColorType.RIVAL,
                areaSqM = TerritoryCaptureEngine.calculatePolygonAreaSqM(rivalPoly1),
                center = rivalCenter1,
                polygon = rivalPoly1
            ),
            DemoZone(
                id = "demo_ally_silvercrest",
                name = "Silvercrest Keep (Demo)",
                ownerName = "Kewal Chhetri",
                level = 14,
                type = ZoneColorType.ALLIED,
                areaSqM = TerritoryCaptureEngine.calculatePolygonAreaSqM(alliedPoly),
                center = alliedCenter,
                polygon = alliedPoly
            ),
            DemoZone(
                id = "demo_available_meadow",
                name = "Emerald Vale (Available)",
                ownerName = "Unclaimed",
                level = 0,
                type = ZoneColorType.AVAILABLE,
                areaSqM = TerritoryCaptureEngine.calculatePolygonAreaSqM(neutralPoly),
                center = neutralCenter,
                polygon = neutralPoly
            ),
            DemoZone(
                id = "demo_bonus_relic",
                name = "Golden Relic Shrine (2x XP)",
                ownerName = "Bonus Zone",
                level = 0,
                type = ZoneColorType.BONUS_GOLD,
                areaSqM = TerritoryCaptureEngine.calculatePolygonAreaSqM(bonusPoly),
                center = bonusCenter,
                polygon = bonusPoly
            )
        )
    }

    fun generateSimulatedRoute(center: GeoPointData, shape: DemoLoopShape): List<GeoPointData> {
        val base = when (shape) {
            DemoLoopShape.CITADEL_HEX -> generatePolygonAround(
                center = GeoPointData(center.lat + 0.0002, center.lng - 0.0002),
                radiusLatDeg = 0.00088,
                radiusLngDeg = 0.00105,
                sides = 14,
                phaseOffset = 0.2,
                irregularity = 0.08
            )
            DemoLoopShape.ROYAL_CROWN -> generatePolygonAround(
                center = GeoPointData(center.lat - 0.0004, center.lng - 0.0003),
                radiusLatDeg = 0.00112,
                radiusLngDeg = 0.00130,
                sides = 16,
                phaseOffset = 0.6,
                irregularity = 0.10
            )
            DemoLoopShape.RIVAL_RAID -> generatePolygonAround(
                // Deliberately overlaps Ironhold Bastion so users can test Multiplayer Battle triggering!
                center = GeoPointData(center.lat + 0.0016, center.lng + 0.0017),
                radiusLatDeg = 0.00098,
                radiusLngDeg = 0.00115,
                sides = 14,
                phaseOffset = 0.3,
                irregularity = 0.07
            )
        }
        // Close loop cleanly within 3 meters of start
        return base + base.first()
    }

    fun sampleDemoLeaderboardKingdoms(): List<Kingdom> = listOf(
        Kingdom(
            id = "demo_k1",
            ownerId = "demo_u1",
            ownerDisplayName = "Aman Thapa (Demo)",
            kingdomName = "Ironhold Bastion",
            avatarId = "crimson_lord",
            bannerColor = "red",
            bannerEmblem = "sword",
            level = 15L,
            xp = 18400L,
            totalSteps = 164320L,
            weeklySteps = 42800L,
            monthlySteps = 128400L,
            totalAreaSqM = 2_840_000.0,
            territoryCount = 12L,
            battlesWon = 9L,
            battlesLost = 2L,
            population = 14200L,
            strength = 7620L,
            country = "United States",
            state = "California",
            city = "San Francisco"
        ),
        Kingdom(
            id = "demo_k2",
            ownerId = "demo_u2",
            ownerDisplayName = "Kewal Chhetri (Demo)",
            kingdomName = "Silvercrest Keep",
            avatarId = "azure_warden",
            bannerColor = "blue",
            bannerEmblem = "shield",
            level = 14L,
            xp = 16120L,
            totalSteps = 142890L,
            weeklySteps = 38100L,
            monthlySteps = 112900L,
            totalAreaSqM = 2_190_000.0,
            territoryCount = 10L,
            battlesWon = 7L,
            battlesLost = 3L,
            population = 11850L,
            strength = 6740L,
            country = "United States",
            state = "California",
            city = "San Francisco"
        ),
        Kingdom(
            id = "demo_k3",
            ownerId = "demo_u3",
            ownerDisplayName = "Mukesh Rai (Demo)",
            kingdomName = "Shadowpeak Spire",
            avatarId = "emerald_ranger",
            bannerColor = "green",
            bannerEmblem = "castle",
            level = 12L,
            xp = 12950L,
            totalSteps = 128430L,
            weeklySteps = 31250L,
            monthlySteps = 98400L,
            totalAreaSqM = 1_650_000.0,
            territoryCount = 8L,
            battlesWon = 6L,
            battlesLost = 4L,
            population = 8900L,
            strength = 5480L,
            country = "United States",
            state = "California",
            city = "Oakland"
        ),
        Kingdom(
            id = "demo_k4",
            ownerId = "demo_u4",
            ownerDisplayName = "Sabita Sharma (Demo)",
            kingdomName = "Sunspire Citadel",
            avatarId = "golden_queen",
            bannerColor = "gold",
            bannerEmblem = "crown",
            level = 11L,
            xp = 11200L,
            totalSteps = 115780L,
            weeklySteps = 29400L,
            monthlySteps = 86200L,
            totalAreaSqM = 1_420_000.0,
            territoryCount = 7L,
            battlesWon = 5L,
            battlesLost = 2L,
            population = 7400L,
            strength = 4910L,
            country = "United States",
            state = "New York",
            city = "New York"
        )
    )
}
