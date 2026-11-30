package com.example.game.world

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class DistrictType {
    DOWNTOWN,
    MIDTOWN,
    PARK_WATERFRONT,
    INDUSTRIAL
}

enum class RoofStyle {
    FLAT_HVAC,
    HELIPAD,
    GLASS_SKYLIGHT,
    NEON_CROWN,
    WAREHOUSE_RIBBED
}

data class Building(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val heightMeters: Float,       // 8m..78m
    val baseColor: Color,
    val roofColor: Color,
    val windowTint: Color,
    val neonAccent: Color?,        // glowing downtown skyline trim
    val roofStyle: RoofStyle,
    val windowCols: Int,
    val windowRows: Int,
    val litSeed: Int
) {
    val width: Float get() = right - left
    val depth: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

data class ParkTree(
    val x: Float,
    val y: Float,
    val radius: Float,
    val heightMeters: Float,
    val shadeVariant: Int
)

data class WaterPool(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val cornerRadius: Float
)

data class StreetLamp(
    val x: Float,
    val y: Float,
    val warm: Boolean
)

data class CityBlock(
    val bx: Int,
    val by: Int,
    val district: DistrictType,
    val isPark: Boolean,
    val isDriftPlaza: Boolean,
    val buildings: List<Building>,
    val trees: List<ParkTree>,
    val waterPool: WaterPool?,
    val lamps: List<StreetLamp>
)

enum class TrafficLightPhase {
    NS_GREEN,
    NS_AMBER,
    EW_GREEN,
    EW_AMBER
}

/**
 * Deterministic infinite open-world procedural city generator.
 * All coordinates are in real-world meters.
 * Vertical roads run along x = k * BLOCK_SIZE; horizontal roads run along y = m * BLOCK_SIZE.
 */
class CityWorld {
    companion object {
        const val BLOCK_SIZE = 108f
        const val ROAD_WIDTH = 22f
        const val ROAD_HALF = ROAD_WIDTH * 0.5f
        const val SIDEWALK_WIDTH = 4.5f
        const val LANE_INNER_OFFSET = 3.2f
        const val LANE_OUTER_OFFSET = 7.4f
        private const val MAX_CACHED_BLOCKS = 128
    }

    private val blockCache = object : LinkedHashMap<Long, CityBlock>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, CityBlock>?): Boolean {
            return size > MAX_CACHED_BLOCKS
        }
    }

    fun blockCoord(worldMeters: Float): Int = floor(worldMeters / BLOCK_SIZE).toInt()

    fun getBlock(bx: Int, by: Int): CityBlock {
        val key = (bx.toLong() shl 32) or (by.toLong() and 0xFFFFFFFFL)
        return blockCache.getOrPut(key) { generateBlock(bx, by) }
    }

    fun districtAt(worldX: Float, worldY: Float): DistrictType {
        return computeDistrict(blockCoord(worldX), blockCoord(worldY))
    }

    fun isOnRoad(worldX: Float, worldY: Float): Boolean {
        val modX = ((worldX % BLOCK_SIZE) + BLOCK_SIZE) % BLOCK_SIZE
        val modY = ((worldY % BLOCK_SIZE) + BLOCK_SIZE) % BLOCK_SIZE
        val distRoadX = min(modX, BLOCK_SIZE - modX)
        val distRoadY = min(modY, BLOCK_SIZE - modY)
        return distRoadX <= ROAD_HALF || distRoadY <= ROAD_HALF
    }

    fun isInParkGrass(worldX: Float, worldY: Float): Boolean {
        if (isOnRoad(worldX, worldY)) return false
        val block = getBlock(blockCoord(worldX), blockCoord(worldY))
        return block.isPark
    }

    /**
     * Traffic light phase at intersection (ix, iy) given elapsed simulation seconds.
     */
    fun trafficLightPhase(ix: Int, iy: Int, simTimeSec: Float): TrafficLightPhase {
        val offset = ((ix * 7 + iy * 13) and 15) * 1.25f
        val cycle = (simTimeSec + offset) % 24f
        return when {
            cycle < 9.5f -> TrafficLightPhase.NS_GREEN
            cycle < 12.0f -> TrafficLightPhase.NS_AMBER
            cycle < 21.5f -> TrafficLightPhase.EW_GREEN
            else -> TrafficLightPhase.EW_AMBER
        }
    }

    /**
     * Fast circle vs building AABB collision resolution in surrounding blocks.
     * Returns pushed-out (x, y) and collision impact normal if hit.
     */
    data class CollisionHit(
        val resolvedX: Float,
        val resolvedY: Float,
        val normalX: Float,
        val normalY: Float,
        val hit: Boolean,
        val floorHeight: Float = 0f
    )

    fun resolveBuildingCollision(
        x: Float,
        y: Float,
        radius: Float,
        altitudeMeters: Float = 0f
    ): CollisionHit {
        val bx = blockCoord(x)
        val by = blockCoord(y)
        var rx = x
        var ry = y
        var nx = 0f
        var ny = 0f
        var anyHit = false
        var floorHeight = 0f

        for (dy in -1..1) {
            for (dx in -1..1) {
                val block = getBlock(bx + dx, by + dy)
                val buildings = block.buildings
                for (i in buildings.indices) {
                    val b = buildings[i]
                    val roofY = b.heightMeters + 0.92f
                    // If flying above the roof, no side-wall collision; roof acts as a solid landing surface!
                    if (altitudeMeters >= roofY - 0.65f) {
                        if (rx in (b.left - radius * 0.4f)..(b.right + radius * 0.4f) &&
                            ry in (b.top - radius * 0.4f)..(b.bottom + radius * 0.4f)
                        ) {
                            floorHeight = max(floorHeight, roofY)
                        }
                        continue
                    }

                    val closestX = rx.coerceIn(b.left, b.right)
                    val closestY = ry.coerceIn(b.top, b.bottom)
                    val diffX = rx - closestX
                    val diffY = ry - closestY
                    val distSq = diffX * diffX + diffY * diffY
                    if (distSq < radius * radius) {
                        anyHit = true
                        if (distSq > 0.0001f) {
                            val dist = kotlin.math.sqrt(distSq)
                            val pen = radius - dist
                            val ux = diffX / dist
                            val uy = diffY / dist
                            rx += ux * pen
                            ry += uy * pen
                            nx = ux
                            ny = uy
                        } else {
                            // Inside building footprint: push out along nearest edge
                            val dLeft = abs(rx - b.left)
                            val dRight = abs(b.right - rx)
                            val dTop = abs(ry - b.top)
                            val dBottom = abs(b.bottom - ry)
                            val m = min(min(dLeft, dRight), min(dTop, dBottom))
                            when (m) {
                                dLeft -> { rx = b.left - radius; nx = -1f; ny = 0f }
                                dRight -> { rx = b.right + radius; nx = 1f; ny = 0f }
                                dTop -> { ry = b.top - radius; nx = 0f; ny = -1f }
                                else -> { ry = b.bottom + radius; nx = 0f; ny = 1f }
                            }
                        }
                    }
                }
            }
        }
        return CollisionHit(rx, ry, nx, ny, anyHit, floorHeight)
    }

    /**
     * Find a guaranteed scenic teleport coordinate for a given district type near the origin.
     */
    fun findDistrictSpawn(target: DistrictType): Pair<Float, Float> {
        if (target == DistrictType.DOWNTOWN) return 0f to 3.2f
        for (r in 1..28) {
            for (bx in -r..r) {
                for (by in -r..r) {
                    if (abs(bx) != r && abs(by) != r) continue
                    if (computeDistrict(bx, by) == target) {
                        val wx = bx * BLOCK_SIZE + BLOCK_SIZE * 0.5f
                        val wy = by * BLOCK_SIZE + LANE_INNER_OFFSET
                        return wx to wy
                    }
                }
            }
        }
        return 0f to LANE_INNER_OFFSET
    }

    fun computeDistrict(bx: Int, by: Int): DistrictType {
        // Keep origin cluster as dramatic Downtown
        if (abs(bx) <= 1 && abs(by) <= 1) return DistrictType.DOWNTOWN
        val nx = bx * 0.24f
        val ny = by * 0.24f
        val wave1 = sin(nx * 1.15f + sin(ny * 0.85f) * 1.4f)
        val wave2 = sin(ny * 1.25f - sin(nx * 0.75f) * 1.3f)
        val combined = (wave1 + wave2) * 0.5f
        return when {
            combined > 0.34f -> DistrictType.DOWNTOWN
            combined > -0.10f -> DistrictType.MIDTOWN
            combined > -0.48f -> DistrictType.PARK_WATERFRONT
            else -> DistrictType.INDUSTRIAL
        }
    }

    private fun hash(bx: Int, by: Int, salt: Int): Int {
        var h = bx * 374761393 + by * 668265263 + salt * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        return h xor (h ushr 16)
    }

    private fun rand01(bx: Int, by: Int, salt: Int): Float {
        return ((hash(bx, by, salt) and 0x7FFFFFFF) % 10000) / 10000f
    }

    private fun generateBlock(bx: Int, by: Int): CityBlock {
        val district = computeDistrict(bx, by)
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

        val roll = rand01(bx, by, 1)
        val isPark = when (district) {
            DistrictType.PARK_WATERFRONT -> roll < 0.78f
            DistrictType.MIDTOWN -> roll < 0.18f
            DistrictType.DOWNTOWN -> roll < 0.10f && (abs(bx) + abs(by) > 1)
            DistrictType.INDUSTRIAL -> false
        }
        val isDriftPlaza = !isPark && (
            (district == DistrictType.INDUSTRIAL && roll > 0.72f) ||
                (district == DistrictType.DOWNTOWN && roll > 0.90f)
            )

        val buildings = mutableListOf<Building>()
        val trees = mutableListOf<ParkTree>()
        var waterPool: WaterPool? = null

        // Street lamps along the block sidewalk corners & midpoints
        val lamps = listOf(
            StreetLamp(blockLeft + 2.2f, blockTop + 2.2f, district != DistrictType.DOWNTOWN),
            StreetLamp(blockRight - 2.2f, blockTop + 2.2f, district != DistrictType.DOWNTOWN),
            StreetLamp(blockLeft + 2.2f, blockBottom - 2.2f, district != DistrictType.DOWNTOWN),
            StreetLamp(blockRight - 2.2f, blockBottom - 2.2f, district != DistrictType.DOWNTOWN),
            StreetLamp((blockLeft + blockRight) * 0.5f, blockTop + 2.0f, district != DistrictType.DOWNTOWN),
            StreetLamp((blockLeft + blockRight) * 0.5f, blockBottom - 2.0f, district != DistrictType.DOWNTOWN)
        )

        if (isPark) {
            if (district == DistrictType.PARK_WATERFRONT || rand01(bx, by, 2) > 0.4f) {
                val padX = innerW * (0.18f + rand01(bx, by, 3) * 0.12f)
                val padY = innerH * (0.20f + rand01(bx, by, 4) * 0.12f)
                waterPool = WaterPool(
                    left = innerLeft + padX,
                    top = innerTop + padY,
                    right = innerRight - padX,
                    bottom = innerBottom - padY,
                    cornerRadius = 10f
                )
            }
            // Trees around the park perimeter avoiding water
            val treeCount = 12 + (abs(hash(bx, by, 5)) % 9)
            for (t in 0 until treeCount) {
                val tx = innerLeft + 5f + rand01(bx, by, 100 + t * 2) * (innerW - 10f)
                val ty = innerTop + 5f + rand01(bx, by, 101 + t * 2) * (innerH - 10f)
                val inWater = waterPool != null &&
                    tx > waterPool.left - 3f && tx < waterPool.right + 3f &&
                    ty > waterPool.top - 3f && ty < waterPool.bottom + 3f
                if (!inWater) {
                    trees.add(
                        ParkTree(
                            x = tx,
                            y = ty,
                            radius = 3.2f + rand01(bx, by, 200 + t) * 2.6f,
                            heightMeters = 6f + rand01(bx, by, 250 + t) * 5f,
                            shadeVariant = abs(hash(bx, by, 300 + t)) % 3
                        )
                    )
                }
            }
        } else if (isDriftPlaza) {
            // Open tarmac drift arena with 1 small service pavilion in a corner
            buildings.add(
                createBuilding(
                    left = innerLeft + 2f,
                    top = innerTop + 2f,
                    right = innerLeft + 22f,
                    bottom = innerTop + 18f,
                    district = district,
                    bx = bx,
                    by = by,
                    slot = 0
                )
            )
        } else {
            // Subdivide block into a 2x2 grid of crisp architectural footprints with alleyways
            val alley = when (district) {
                DistrictType.DOWNTOWN -> 7.5f
                DistrictType.INDUSTRIAL -> 9.0f
                else -> 6.0f
            }
            val splitX = innerLeft + innerW * (0.44f + rand01(bx, by, 10) * 0.12f)
            val splitY = innerTop + innerH * (0.44f + rand01(bx, by, 11) * 0.12f)

            val quads = listOf(
                floatArrayOf(innerLeft, innerTop, splitX - alley * 0.5f, splitY - alley * 0.5f),
                floatArrayOf(splitX + alley * 0.5f, innerTop, innerRight, splitY - alley * 0.5f),
                floatArrayOf(innerLeft, splitY + alley * 0.5f, splitX - alley * 0.5f, innerBottom),
                floatArrayOf(splitX + alley * 0.5f, splitY + alley * 0.5f, innerRight, innerBottom)
            )

            for (i in quads.indices) {
                val q = quads[i]
                // Occasionally leave a courtyard with trees
                if (i == 3 && rand01(bx, by, 40 + i) > 0.78f && district != DistrictType.DOWNTOWN) {
                    trees.add(ParkTree((q[0] + q[2]) * 0.5f, (q[1] + q[3]) * 0.5f, 4.2f, 8f, 0))
                    continue
                }
                val inset = rand01(bx, by, 50 + i) * 3.5f
                val l = q[0] + inset
                val t = q[1] + inset
                val r = q[2] - inset
                val b = q[3] - inset
                if (r - l > 12f && b - t > 12f) {
                    buildings.add(createBuilding(l, t, r, b, district, bx, by, i + 1))
                }
            }

            // Boulevard sidewalk trees
            if (district == DistrictType.MIDTOWN || district == DistrictType.PARK_WATERFRONT) {
                trees.add(ParkTree(blockLeft + 2.4f, (blockTop + blockBottom) * 0.5f, 2.7f, 6.5f, 1))
                trees.add(ParkTree(blockRight - 2.4f, (blockTop + blockBottom) * 0.5f, 2.7f, 6.5f, 2))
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
            waterPool = waterPool,
            lamps = lamps
        )
    }

    private fun createBuilding(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        district: DistrictType,
        bx: Int,
        by: Int,
        slot: Int
    ): Building {
        val hRand = rand01(bx, by, 400 + slot * 13)
        val cRand = abs(hash(bx, by, 500 + slot * 17))
        val height = when (district) {
            DistrictType.DOWNTOWN -> 32f + hRand * 44f
            DistrictType.MIDTOWN -> 16f + hRand * 18f
            DistrictType.PARK_WATERFRONT -> 14f + hRand * 16f
            DistrictType.INDUSTRIAL -> 10f + hRand * 12f
        }

        val palette = when (district) {
            DistrictType.DOWNTOWN -> listOf(
                Triple(Color(0xFF1E293B), Color(0xFF2B3A52), Color(0xFF38BDF8)),
                Triple(Color(0xFF1B2434), Color(0xFF283548), Color(0xFF60A5FA)),
                Triple(Color(0xFF263042), Color(0xFF35435A), Color(0xFF22D3EE)),
                Triple(Color(0xFF1F2735), Color(0xFF2E384B), Color(0xFF818CF8))
            )
            DistrictType.MIDTOWN -> listOf(
                Triple(Color(0xFF473732), Color(0xFF5C4740), Color(0xFFFBBF24)),
                Triple(Color(0xFF3E3B39), Color(0xFF54504D), Color(0xFFFDE68A)),
                Triple(Color(0xFF4A3D35), Color(0xFF615147), Color(0xFFFDBA74)),
                Triple(Color(0xFF363E4A), Color(0xFF495363), Color(0xFFFCD34D))
            )
            DistrictType.PARK_WATERFRONT -> listOf(
                Triple(Color(0xFF334155), Color(0xFF475569), Color(0xFF7DD3FC)),
                Triple(Color(0xFF3D4852), Color(0xFF556370), Color(0xFFFDE68A))
            )
            DistrictType.INDUSTRIAL -> listOf(
                Triple(Color(0xFF2E333B), Color(0xFF3F4652), Color(0xFFFB923C)),
                Triple(Color(0xFF3A3532), Color(0xFF4E4742), Color(0xFFFBBF24)),
                Triple(Color(0xFF2A363B), Color(0xFF3B4B52), Color(0xFF38BDF8))
            )
        }
        val colors = palette[cRand % palette.size]

        val neonAccent = if (district == DistrictType.DOWNTOWN && height > 48f) {
            when (cRand % 4) {
                0 -> Color(0xFF00E5FF)
                1 -> Color(0xFFFF6B2B)
                2 -> Color(0xFF38BDF8)
                else -> Color(0xFFA855F7)
            }
        } else null

        val roofStyle = when {
            district == DistrictType.INDUSTRIAL -> RoofStyle.WAREHOUSE_RIBBED
            district == DistrictType.DOWNTOWN && height > 58f && (cRand % 3 == 0) -> RoofStyle.HELIPAD
            neonAccent != null -> RoofStyle.NEON_CROWN
            cRand % 3 == 0 -> RoofStyle.GLASS_SKYLIGHT
            else -> RoofStyle.FLAT_HVAC
        }

        val w = right - left
        val cols = max(3, (w / 5.5f).toInt().coerceAtMost(8))
        val rows = max(2, (height / 7.0f).toInt().coerceAtMost(10))

        return Building(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            heightMeters = height,
            baseColor = colors.first,
            roofColor = colors.second,
            windowTint = colors.third,
            neonAccent = neonAccent,
            roofStyle = roofStyle,
            windowCols = cols,
            windowRows = rows,
            litSeed = hash(bx, by, 700 + slot)
        )
    }
}
