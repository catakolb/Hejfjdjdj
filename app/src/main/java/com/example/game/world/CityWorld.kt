package com.example.game.world

import androidx.compose.ui.graphics.Color
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class DistrictType {
    DOWNTOWN,
    HIGHWAY,
    MIDTOWN,
    PARK_WATERFRONT,
    INDUSTRIAL
}

enum class RoofStyle {
    FLAT_HVAC,
    HELIPAD,
    GLASS_SKYLIGHT,
    WAREHOUSE_RIBBED,
    NEON_CROWN
}

data class Building(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val heightMeters: Float,
    val baseColor: Color,
    val roofColor: Color,
    val windowTint: Color,
    val neonAccent: Color?,
    val roofStyle: RoofStyle,
    val windowRows: Int,
    val windowCols: Int,
    val litSeed: Int
) {
    val width: Float get() = right - left
    val depth: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

data class TreeProp(
    val x: Float,
    val y: Float,
    val radius: Float,
    val heightMeters: Float,
    val shadeVariant: Int
)

data class StreetLamp(
    val x: Float,
    val y: Float,
    val warm: Boolean
)

data class WaterPool(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val cornerRadius: Float
)

/**
 * 3D Stunt Launch Ramp placed on Grand Highways and Drift/Stunt Plazas.
 * Driving over a ramp smoothly elevates the car and launches it into mid-air!
 */
data class StuntRamp(
    val centerX: Float,
    val centerY: Float,
    val length: Float,
    val width: Float,
    val height: Float,
    val dirX: Float,      // Unit vector pointing up the ramp toward the launch lip
    val dirY: Float,
    val yawDeg: Float,
    val accentColor: Color
)

/**
 * Towering 3D Highway Gantry Arch spanning across the Grand Expressway avenues.
 */
data class HighwayArch(
    val x: Float,
    val y: Float,
    val spanWidth: Float,
    val height: Float,
    val rotYDeg: Float,
    val neonColor: Color
)

data class CityBlock(
    val bx: Int,
    val by: Int,
    val district: DistrictType,
    val isPark: Boolean,
    val isDriftPlaza: Boolean,
    val buildings: List<Building>,
    val trees: List<TreeProp>,
    val lamps: List<StreetLamp>,
    val waterPool: WaterPool?,
    val stuntRamps: List<StuntRamp>,
    val highwayArches: List<HighwayArch>
)

enum class TrafficLightPhase {
    NS_GREEN,
    NS_AMBER,
    EW_GREEN,
    EW_AMBER
}

data class CollisionResult(
    val hit: Boolean,
    val resolvedX: Float,
    val resolvedY: Float,
    val normalX: Float,
    val normalY: Float,
    val floorHeight: Float = 0f
)

data class RampSample(
    val onRamp: Boolean,
    val rampHeight: Float,
    val slopeRatio: Float, // height / length when moving up the ramp
    val dirX: Float,
    val dirY: Float
)

/**
 * Deterministic infinite procedural open-world city generator.
 * Any coordinate (x, y) in meters maps seamlessly to wide multi-lane avenues,
 * Grand Expressway Highways (Автомагистраль), 3D stunt ramps, intersections,
 * districts, parks, and 3D buildings.
 */
class CityWorld {
    companion object {
        const val BLOCK_SIZE = 136f        // Wide, open 136m x 136m city grid cell
        const val ROAD_WIDTH = 28f         // Spacious 28m multi-lane boulevard/highway width
        const val ROAD_HALF = ROAD_WIDTH * 0.5f // 14m
        const val SIDEWALK_WIDTH = 3.6f

        // Two lanes per direction on every avenue (right-hand traffic)
        const val LANE_INNER_OFFSET = 3.8f
        const val LANE_OUTER_OFFSET = 9.6f
    }

    // Thread-safe cache so both the OpenGL 3D render thread and Compose UI minimap/world-map thread can query blocks safely
    private val blockCache = ConcurrentHashMap<Long, CityBlock>()

    fun blockCoord(worldMeters: Float): Int = floor(worldMeters / BLOCK_SIZE).toInt()

    fun nearestIntersectionIndex(worldMeters: Float): Int =
        floor((worldMeters + BLOCK_SIZE * 0.5f) / BLOCK_SIZE).toInt()

    fun isHighwayAvenueX(ix: Int): Boolean = ix == 0 || abs(ix) % 4 == 0
    fun isHighwayAvenueY(iy: Int): Boolean = iy == 0 || abs(iy) % 4 == 0

    fun getBlock(bx: Int, by: Int): CityBlock {
        val key = (bx.toLong() shl 32) or (by.toLong() and 0xFFFFFFFFL)
        blockCache[key]?.let { return it }
        if (blockCache.size > 480) {
            blockCache.clear()
        }
        val created = generateBlock(bx, by)
        blockCache[key] = created
        return created
    }

    fun districtAt(worldX: Float, worldY: Float): DistrictType {
        return getBlock(blockCoord(worldX), blockCoord(worldY)).district
    }

    /**
     * Checks whether the car at (worldX, worldY) is currently on a 3D Stunt Ramp
     * in the surrounding blocks or highway avenues.
     */
    fun sampleRampAt(worldX: Float, worldY: Float): RampSample {
        val cBx = blockCoord(worldX)
        val cBy = blockCoord(worldY)
        for (by in (cBy - 1)..(cBy + 1)) {
            for (bx in (cBx - 1)..(cBx + 1)) {
                val ramps = getBlock(bx, by).stuntRamps
                for (i in ramps.indices) {
                    val r = ramps[i]
                    val dx = worldX - r.centerX
                    val dy = worldY - r.centerY
                    // Project onto ramp local forward (dirX, dirY) and lateral (-dirY, dirX)
                    val along = dx * r.dirX + dy * r.dirY
                    val lat = -dx * r.dirY + dy * r.dirX
                    val halfL = r.length * 0.5f
                    val halfW = r.width * 0.5f
                    if (along in -halfL..(halfL + 1.2f) && abs(lat) <= halfW) {
                        val progress = ((along + halfL) / r.length).coerceIn(0f, 1f)
                        // Smooth curved ramp profile for silky transition from flat asphalt to launch angle
                        val h = r.height * (progress * 0.35f + progress * progress * 0.65f)
                        val slope = (r.height / r.length) * (0.35f + 1.30f * progress)
                        return RampSample(
                            onRamp = true,
                            rampHeight = h,
                            slopeRatio = slope,
                            dirX = r.dirX,
                            dirY = r.dirY
                        )
                    }
                }
            }
        }
        return RampSample(false, 0f, 0f, 1f, 0f)
    }

    /**
     * Deterministic traffic light cycle per intersection (ix, iy) with green-wave offset.
     * Highway avenues get extended green priority phases for uninterrupted high-speed driving.
     */
    fun trafficLightPhase(ix: Int, iy: Int, simTimeSec: Float): TrafficLightPhase {
        val cycle = 22f
        val offset = ((ix * 7 + iy * 13) and 15) * 1.1f
        val t = ((simTimeSec + offset) % cycle + cycle) % cycle
        val ewHighway = isHighwayAvenueY(iy) && !isHighwayAvenueX(ix)
        val nsHighway = isHighwayAvenueX(ix) && !isHighwayAvenueY(iy)
        return when {
            ewHighway -> when {
                t < 4.5f -> TrafficLightPhase.NS_GREEN
                t < 6.5f -> TrafficLightPhase.NS_AMBER
                t < 20.0f -> TrafficLightPhase.EW_GREEN
                else -> TrafficLightPhase.EW_AMBER
            }
            nsHighway -> when {
                t < 15.5f -> TrafficLightPhase.NS_GREEN
                t < 17.5f -> TrafficLightPhase.NS_AMBER
                t < 20.5f -> TrafficLightPhase.EW_GREEN
                else -> TrafficLightPhase.EW_AMBER
            }
            else -> when {
                t < 8.5f -> TrafficLightPhase.NS_GREEN
                t < 11.0f -> TrafficLightPhase.NS_AMBER
                t < 19.5f -> TrafficLightPhase.EW_GREEN
                else -> TrafficLightPhase.EW_AMBER
            }
        }
    }

    fun isInParkGrass(worldX: Float, worldY: Float): Boolean {
        val bx = blockCoord(worldX)
        val by = blockCoord(worldY)
        val block = getBlock(bx, by)
        if (!block.isPark) return false
        val localX = worldX - bx * BLOCK_SIZE
        val localY = worldY - by * BLOCK_SIZE
        val margin = ROAD_HALF + SIDEWALK_WIDTH
        return localX > margin && localX < (BLOCK_SIZE - margin) &&
            localY > margin && localY < (BLOCK_SIZE - margin)
    }

    /**
     * Resolves circle vs 3D building AABB collisions across neighboring blocks.
     * Supports 3D flight: when flying above a building's height, the car clears it and can land on the roof!
     */
    fun resolveBuildingCollision(
        x: Float,
        y: Float,
        radius: Float,
        altitudeMeters: Float = 0f
    ): CollisionResult {
        var curX = x
        var curY = y
        var hitAny = false
        var outNx = 0f
        var outNy = 0f
        var supportFloor = 0f

        val centerBx = blockCoord(x)
        val centerBy = blockCoord(y)

        for (by in (centerBy - 1)..(centerBy + 1)) {
            for (bx in (centerBx - 1)..(centerBx + 1)) {
                val block = getBlock(bx, by)
                for (i in block.buildings.indices) {
                    val b = block.buildings[i]
                    val roofTop = b.heightMeters + 0.25f
                    if (altitudeMeters >= roofTop - 0.85f) {
                        val insideFootprint = curX >= b.left - radius * 0.45f &&
                            curX <= b.right + radius * 0.45f &&
                            curY >= b.top - radius * 0.45f &&
                            curY <= b.bottom + radius * 0.45f
                        if (insideFootprint && roofTop > supportFloor) {
                            supportFloor = roofTop
                        }
                        continue
                    }

                    val closestX = curX.coerceIn(b.left, b.right)
                    val closestY = curY.coerceIn(b.top, b.bottom)
                    val dx = curX - closestX
                    val dy = curY - closestY
                    val distSq = dx * dx + dy * dy

                    if (distSq < radius * radius) {
                        hitAny = true
                        if (distSq > 0.0001f) {
                            val dist = sqrt(distSq)
                            val nx = dx / dist
                            val ny = dy / dist
                            val overlap = radius - dist
                            curX += nx * overlap
                            curY += ny * overlap
                            outNx = nx
                            outNy = ny
                        } else {
                            val dLeft = abs(curX - b.left)
                            val dRight = abs(b.right - curX)
                            val dTop = abs(curY - b.top)
                            val dBottom = abs(b.bottom - curY)
                            val minD = min(min(dLeft, dRight), min(dTop, dBottom))
                            when (minD) {
                                dLeft -> { curX = b.left - radius; outNx = -1f; outNy = 0f }
                                dRight -> { curX = b.right + radius; outNx = 1f; outNy = 0f }
                                dTop -> { curY = b.top - radius; outNx = 0f; outNy = -1f }
                                else -> { curY = b.bottom + radius; outNx = 0f; outNy = 1f }
                            }
                        }
                    }
                }
            }
        }
        return CollisionResult(hitAny, curX, curY, outNx, outNy, supportFloor)
    }

    /**
     * Finds a safe road coordinate for a given district type so players can fast-travel anywhere.
     */
    fun findDistrictSpawn(target: DistrictType): Pair<Float, Float> {
        if (target == DistrictType.DOWNTOWN) return 0f to LANE_INNER_OFFSET
        if (target == DistrictType.HIGHWAY) return (BLOCK_SIZE * 2f) to LANE_INNER_OFFSET
        for (radius in 1..28) {
            for (dy in -radius..radius) {
                for (dx in -radius..radius) {
                    if (abs(dx) != radius && abs(dy) != radius) continue
                    if (computeDistrict(dx, dy) == target) {
                        val wx = dx * BLOCK_SIZE + BLOCK_SIZE * 0.5f
                        val wy = dy * BLOCK_SIZE + LANE_INNER_OFFSET
                        return wx to wy
                    }
                }
            }
        }
        return 0f to LANE_INNER_OFFSET
    }

    fun computeDistrict(bx: Int, by: Int): DistrictType {
        // Central Downtown core around origin
        if (abs(bx) <= 1 && abs(by) <= 1) return DistrictType.DOWNTOWN
        // Grand East-West & North-South Expressway Corridors (Автомагистраль)
        if (by == 0 || (abs(bx) % 4 == 0 && abs(bx) >= 4) || (abs(by) % 4 == 0 && abs(by) >= 4)) {
            return DistrictType.HIGHWAY
        }
        val n1 = sin(bx * 0.34f + cos(by * 0.29f) * 1.4f)
        val n2 = cos(by * 0.31f - sin(bx * 0.27f) * 1.3f)
        val combined = (n1 + n2) * 0.5f
        return when {
            combined > 0.34f -> DistrictType.DOWNTOWN
            combined > -0.10f -> DistrictType.MIDTOWN
            combined > -0.48f -> DistrictType.PARK_WATERFRONT
            else -> DistrictType.INDUSTRIAL
        }
    }

    private fun generateBlock(bx: Int, by: Int): CityBlock {
        val district = computeDistrict(bx, by)
        val roll = rand01(bx, by, 1)

        val isPark = when (district) {
            DistrictType.PARK_WATERFRONT -> roll < 0.82f
            DistrictType.MIDTOWN -> roll < 0.22f
            DistrictType.DOWNTOWN -> roll < 0.14f && (abs(bx) + abs(by) > 1)
            DistrictType.HIGHWAY -> false
            DistrictType.INDUSTRIAL -> false
        }

        val isDriftPlaza = !isPark && (
            district == DistrictType.HIGHWAY ||
                (district == DistrictType.INDUSTRIAL && roll > 0.55f) ||
                (district == DistrictType.DOWNTOWN && roll > 0.78f) ||
                (district == DistrictType.MIDTOWN && roll > 0.80f)
            )

        val blockLeft = bx * BLOCK_SIZE + ROAD_HALF
        val blockTop = by * BLOCK_SIZE + ROAD_HALF
        val blockRight = (bx + 1) * BLOCK_SIZE - ROAD_HALF
        val blockBottom = (by + 1) * BLOCK_SIZE - ROAD_HALF

        val innerLeft = blockLeft + SIDEWALK_WIDTH
        val innerTop = blockTop + SIDEWALK_WIDTH
        val innerRight = blockRight - SIDEWALK_WIDTH
        val innerBottom = blockBottom - SIDEWALK_WIDTH
        val innerW = innerRight - innerLeft
        val innerH = innerBottom - innerTop
        val centerX = (innerLeft + innerRight) * 0.5f
        val centerY = (innerTop + innerBottom) * 0.5f

        val buildings = mutableListOf<Building>()
        val trees = mutableListOf<TreeProp>()
        val stuntRamps = mutableListOf<StuntRamp>()
        val highwayArches = mutableListOf<HighwayArch>()
        var waterPool: WaterPool? = null

        val warmLamps = district != DistrictType.DOWNTOWN && district != DistrictType.HIGHWAY
        val lamps = listOf(
            StreetLamp(blockLeft + 2.4f, blockTop + 2.4f, warmLamps),
            StreetLamp(blockRight - 2.4f, blockTop + 2.4f, warmLamps),
            StreetLamp(blockLeft + 2.4f, blockBottom - 2.4f, warmLamps),
            StreetLamp(blockRight - 2.4f, blockBottom - 2.4f, warmLamps),
            StreetLamp((blockLeft + blockRight) * 0.5f, blockTop + 2.2f, warmLamps),
            StreetLamp((blockLeft + blockRight) * 0.5f, blockBottom - 2.2f, warmLamps)
        )

        // Overhead Highway Gantries & Roadside Stunt Ramps along Grand Expressway avenues
        if (isHighwayAvenueY(by)) {
            val roadX = bx * BLOCK_SIZE + BLOCK_SIZE * 0.5f
            val roadY = by * BLOCK_SIZE
            highwayArches.add(
                HighwayArch(
                    x = roadX,
                    y = roadY,
                    spanWidth = ROAD_WIDTH + 3.4f,
                    height = 9.4f,
                    rotYDeg = 90f,
                    neonColor = if (abs(bx) % 2 == 0) Color(0xFF00E5FF) else Color(0xFF10B981)
                )
            )
            // High-speed highway stunt ramp on the outer express lane every 2 blocks!
            if (abs(bx) % 2 == 1) {
                val eastbound = bx >= 0
                stuntRamps.add(
                    StuntRamp(
                        centerX = roadX,
                        centerY = roadY + (if (eastbound) LANE_OUTER_OFFSET else -LANE_OUTER_OFFSET),
                        length = 16.5f,
                        width = 5.4f,
                        height = 2.75f,
                        dirX = if (eastbound) 1f else -1f,
                        dirY = 0f,
                        yawDeg = if (eastbound) 0f else 180f,
                        accentColor = Color(0xFF00E5FF)
                    )
                )
            }
        }

        if (isHighwayAvenueX(bx) && abs(by) % 2 == 1) {
            val roadX = bx * BLOCK_SIZE
            val roadY = by * BLOCK_SIZE + BLOCK_SIZE * 0.5f
            highwayArches.add(
                HighwayArch(
                    x = roadX,
                    y = roadY,
                    spanWidth = ROAD_WIDTH + 3.4f,
                    height = 9.4f,
                    rotYDeg = 0f,
                    neonColor = Color(0xFFFF6B2B)
                )
            )
            val southbound = by >= 0
            stuntRamps.add(
                StuntRamp(
                    centerX = roadX + (if (southbound) -LANE_OUTER_OFFSET else LANE_OUTER_OFFSET),
                    centerY = roadY,
                    length = 16.5f,
                    width = 5.4f,
                    height = 2.75f,
                    dirX = 0f,
                    dirY = if (southbound) 1f else -1f,
                    yawDeg = if (southbound) -90f else 90f,
                    accentColor = Color(0xFFFF6B2B)
                )
            )
        }

        if (isPark) {
            if (district == DistrictType.PARK_WATERFRONT || rand01(bx, by, 2) > 0.35f) {
                val pMarginX = innerW * (0.18f + rand01(bx, by, 3) * 0.08f)
                val pMarginY = innerH * (0.18f + rand01(bx, by, 4) * 0.08f)
                waterPool = WaterPool(
                    left = innerLeft + pMarginX,
                    top = innerTop + pMarginY,
                    right = innerRight - pMarginX,
                    bottom = innerBottom - pMarginY,
                    cornerRadius = 12f
                )
            }
            val treeCount = 10 + (rand01(bx, by, 5) * 8).toInt()
            for (i in 0 until treeCount) {
                val tx = innerLeft + 5f + rand01(bx, by, 10 + i * 2) * (innerW - 10f)
                val ty = innerTop + 5f + rand01(bx, by, 11 + i * 2) * (innerH - 10f)
                val insideWater = waterPool?.let {
                    tx > it.left - 3.5f && tx < it.right + 3.5f && ty > it.top - 3.5f && ty < it.bottom + 3.5f
                } ?: false
                if (!insideWater) {
                    val r = 3.2f + rand01(bx, by, 50 + i) * 2.4f
                    trees.add(TreeProp(tx, ty, r, r * 2.6f, i % 3))
                }
            }
        } else if (isDriftPlaza) {
            // Wide-open stunt & drift arena with only 1 sleek corner landmark tower + 2 opposing stunt jump ramps!
            buildings.add(
                createBuilding(
                    left = innerLeft + 4f,
                    top = innerTop + 4f,
                    right = innerLeft + innerW * 0.32f,
                    bottom = innerTop + innerH * 0.30f,
                    district = district,
                    seed = hashCoords(bx, by, 99)
                )
            )
            // Dual stunt launch ramps inside the open plaza
            stuntRamps.add(
                StuntRamp(
                    centerX = centerX + 8f,
                    centerY = centerY + 18f,
                    length = 15.0f,
                    width = 6.2f,
                    height = 3.1f,
                    dirX = 1f,
                    dirY = 0f,
                    yawDeg = 0f,
                    accentColor = Color(0xFF10B981)
                )
            )
            stuntRamps.add(
                StuntRamp(
                    centerX = centerX + 18f,
                    centerY = centerY - 12f,
                    length = 15.0f,
                    width = 6.2f,
                    height = 3.1f,
                    dirX = 0f,
                    dirY = -1f,
                    yawDeg = 90f,
                    accentColor = Color(0xFF00E5FF)
                )
            )
        } else {
            // Spacious open-city architectural layout: wide central drive-through courtyard & 2-3 dramatic towers
            val alleyGap = when (district) {
                DistrictType.DOWNTOWN -> 16.0f
                DistrictType.INDUSTRIAL -> 18.0f
                else -> 15.0f
            }
            val splitX = innerLeft + innerW * (0.44f + rand01(bx, by, 7) * 0.12f)
            val splitY = innerTop + innerH * (0.44f + rand01(bx, by, 8) * 0.12f)

            val slots = listOf(
                floatArrayOf(innerLeft, innerTop, splitX - alleyGap * 0.5f, splitY - alleyGap * 0.5f),
                floatArrayOf(splitX + alleyGap * 0.5f, innerTop, innerRight, splitY - alleyGap * 0.5f),
                floatArrayOf(innerLeft, splitY + alleyGap * 0.5f, splitX - alleyGap * 0.5f, innerBottom),
                floatArrayOf(splitX + alleyGap * 0.5f, splitY + alleyGap * 0.5f, innerRight, innerBottom)
            )

            // Leave 1 or 2 quadrants open as scenic courtyards so the city feels open and breathable
            val skipSlotA = (abs(bx * 3 + by * 5) % 4)
            val skipSlotB = if (rand01(bx, by, 39) > 0.45f) ((skipSlotA + 2) % 4) else -1

            for (i in slots.indices) {
                if (i == skipSlotA || i == skipSlotB) continue
                val s = slots[i]
                val pad = 2.8f + rand01(bx, by, 20 + i) * 3.8f
                val bLeft = s[0] + pad
                val bTop = s[1] + pad
                val bRight = s[2] - pad
                val bBottom = s[3] - pad
                if (bRight - bLeft > 12f && bBottom - bTop > 12f) {
                    buildings.add(
                        createBuilding(
                            left = bLeft,
                            top = bTop,
                            right = bRight,
                            bottom = bBottom,
                            district = district,
                            seed = hashCoords(bx, by, 100 + i)
                        )
                    )
                }
            }

            // Ornamental trees along open courtyards
            for (i in 0 until 5) {
                val tx = innerLeft + 5f + rand01(bx, by, 70 + i) * (innerW - 10f)
                val ty = innerTop + 5f + rand01(bx, by, 80 + i) * (innerH - 10f)
                val overlapsBuilding = buildings.any { b ->
                    tx > b.left - 3.5f && tx < b.right + 3.5f && ty > b.top - 3.5f && ty < b.bottom + 3.5f
                }
                if (!overlapsBuilding) {
                    trees.add(TreeProp(tx, ty, 2.8f, 7.5f, i % 3))
                }
            }
        }

        return CityBlock(
            bx = bx,
            by = by,
            district = district,
            isPark = isPark,
            isDriftPlaza = isDriftPlaza,
            buildings = buildings,
            trees = trees,
            lamps = lamps,
            waterPool = waterPool,
            stuntRamps = stuntRamps,
            highwayArches = highwayArches
        )
    }

    private fun createBuilding(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        district: DistrictType,
        seed: Int
    ): Building {
        val hRand = ((seed ushr 3) and 0xFF) / 255f
        val cRand = ((seed ushr 11) and 0xFF)

        val height = when (district) {
            DistrictType.DOWNTOWN -> 36f + hRand * 48f
            DistrictType.HIGHWAY -> 26f + hRand * 32f
            DistrictType.MIDTOWN -> 18f + hRand * 20f
            DistrictType.PARK_WATERFRONT -> 15f + hRand * 18f
            DistrictType.INDUSTRIAL -> 11f + hRand * 13f
        }

        val palette = when (district) {
            DistrictType.DOWNTOWN, DistrictType.HIGHWAY -> listOf(
                Triple(Color(0xFF1E293B), Color(0xFF334155), Color(0xFF38BDF8)),
                Triple(Color(0xFF172554), Color(0xFF1E3A8A), Color(0xFF60A5FA)),
                Triple(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF2DD4BF)),
                Triple(Color(0xFF27272A), Color(0xFF3F3F46), Color(0xFFFBBF24))
            )
            DistrictType.MIDTOWN -> listOf(
                Triple(Color(0xFF44403C), Color(0xFF57534E), Color(0xFFFDE68A)),
                Triple(Color(0xFF451A03), Color(0xFF78350F), Color(0xFFFED7AA)),
                Triple(Color(0xFF334155), Color(0xFF475569), Color(0xFFBAE6FD)),
                Triple(Color(0xFF3F3F46), Color(0xFF52525B), Color(0xFFFef08A))
            )
            DistrictType.PARK_WATERFRONT -> listOf(
                Triple(Color(0xFF1E3A5F), Color(0xFF2D5380), Color(0xFF7DD3FC)),
                Triple(Color(0xFF134E4A), Color(0xFF115E59), Color(0xFF5EEAD4)),
                Triple(Color(0xFF334155), Color(0xFF64748B), Color(0xFFE0F2FE))
            )
            DistrictType.INDUSTRIAL -> listOf(
                Triple(Color(0xFF27272A), Color(0xFF3F3F46), Color(0xFFFCA5A5)),
                Triple(Color(0xFF292524), Color(0xFF44403C), Color(0xFFFDBA74)),
                Triple(Color(0xFF1E293B), Color(0xFF334155), Color(0xFF94A3B8))
            )
        }

        val (baseCol, roofCol, winTint) = palette[cRand % palette.size]
        val neonPalette = listOf(
            Color(0xFF00E5FF),
            Color(0xFFFF6B2B),
            Color(0xFF10B981),
            Color(0xFFA855F7)
        )
        val neonAccent = if ((district == DistrictType.DOWNTOWN || district == DistrictType.HIGHWAY) && height > 34f) {
            neonPalette[(seed ushr 5) % neonPalette.size]
        } else null

        val roofStyle = when {
            district == DistrictType.INDUSTRIAL -> RoofStyle.WAREHOUSE_RIBBED
            (district == DistrictType.DOWNTOWN || district == DistrictType.HIGHWAY) && height > 46f && (cRand % 2 == 0) -> RoofStyle.HELIPAD
            neonAccent != null -> RoofStyle.NEON_CROWN
            cRand % 4 == 0 -> RoofStyle.GLASS_SKYLIGHT
            else -> RoofStyle.FLAT_HVAC
        }

        val cols = ((right - left) / 4.2f).toInt().coerceIn(3, 9)
        val rows = ((bottom - top) / 4.2f).toInt().coerceIn(3, 9)

        return Building(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            heightMeters = height,
            baseColor = baseCol,
            roofColor = roofCol,
            windowTint = winTint,
            neonAccent = neonAccent,
            roofStyle = roofStyle,
            windowRows = rows,
            windowCols = cols,
            litSeed = seed
        )
    }

    private fun hashCoords(bx: Int, by: Int, salt: Int): Int {
        var h = bx * 374761393 + by * 668265263 + salt * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        return h xor (h ushr 16)
    }

    private fun rand01(bx: Int, by: Int, salt: Int): Float {
        val h = hashCoords(bx, by, salt) and 0x7FFFFFFF
        return (h % 10000) / 10000f
    }
}
