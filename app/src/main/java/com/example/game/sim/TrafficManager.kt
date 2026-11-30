package com.example.game.sim

import androidx.compose.ui.graphics.Color
import com.example.game.world.CityWorld
import com.example.game.world.TrafficLightPhase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

enum class TrafficVehicleType {
    SEDAN,
    TAXI,
    SUV,
    VAN,
    POLICE
}

data class TrafficVehicle(
    var x: Float,
    var y: Float,
    var dirX: Int,        // -1, 0, 1
    var dirY: Int,        // -1, 0, 1
    var heading: Float,
    var speedMs: Float,
    val targetSpeedMs: Float,
    val laneOffset: Float,
    val lengthMeters: Float,
    val widthMeters: Float,
    val bodyColor: Color,
    val type: TrafficVehicleType,
    var isBraking: Boolean = false,
    var turnDecisionLockDist: Float = 0f
)

/**
 * Autonomous open-world traffic engine: obeys right-hand lanes, traffic lights,
 * intersection turning, spacing, and dynamic streaming around the player.
 */
class TrafficManager {
    val vehicles = ArrayList<TrafficVehicle>(36)
    private val rng = Random(4242)

    private val sedanColors = listOf(
        Color(0xFFCBD5E1),
        Color(0xFF475569),
        Color(0xFF1E3A5F),
        Color(0xFF7F1D1D),
        Color(0xFF1E293B),
        Color(0xFF3F6212),
        Color(0xFF6B7280)
    )

    fun clear() {
        vehicles.clear()
    }

    fun step(
        dt: Float,
        player: DrivingPhysics,
        world: CityWorld,
        simTimeSec: Float,
        maxVehicles: Int
    ) {
        val despawnDistSq = 250f * 250f
        var i = vehicles.size - 1
        while (i >= 0) {
            val v = vehicles[i]
            val dx = v.x - player.x
            val dy = v.y - player.y
            if (dx * dx + dy * dy > despawnDistSq || vehicles.size > maxVehicles + 4) {
                vehicles.removeAt(i)
            }
            i--
        }

        // Stream new traffic vehicles around the player at road intersections
        var attempts = 0
        while (vehicles.size < maxVehicles && attempts < 8) {
            attempts++
            trySpawnAround(player.x, player.y)
        }

        // Update each AI car
        for (idx in vehicles.indices) {
            val v = vehicles[idx]
            updateVehicle(v, idx, dt, player, world, simTimeSec)
        }
    }

    private fun trySpawnAround(px: Float, py: Float) {
        val baseIx = (px / CityWorld.BLOCK_SIZE).roundToInt()
        val baseIy = (py / CityWorld.BLOCK_SIZE).roundToInt()
        val ix = baseIx + rng.nextInt(-2, 3)
        val iy = baseIy + rng.nextInt(-2, 3)

        val dirRoll = rng.nextInt(4)
        val dirX: Int
        val dirY: Int
        when (dirRoll) {
            0 -> { dirX = 1; dirY = 0 }   // East
            1 -> { dirX = -1; dirY = 0 }  // West
            2 -> { dirX = 0; dirY = 1 }   // South
            else -> { dirX = 0; dirY = -1 } // North
        }

        val outerLane = rng.nextBoolean()
        val laneOffset = if (outerLane) CityWorld.LANE_OUTER_OFFSET else CityWorld.LANE_INNER_OFFSET
        val along = rng.nextFloat() * (CityWorld.BLOCK_SIZE - 34f) + 17f

        val sx: Float
        val sy: Float
        if (dirX != 0) {
            sx = ix * CityWorld.BLOCK_SIZE + along * dirX
            sy = iy * CityWorld.BLOCK_SIZE + laneOffset * dirX
        } else {
            sx = ix * CityWorld.BLOCK_SIZE - laneOffset * dirY
            sy = iy * CityWorld.BLOCK_SIZE + along * dirY
        }

        // Never pop in right on top of the player
        val pdx = sx - px
        val pdy = sy - py
        val pDistSq = pdx * pdx + pdy * pdy
        if (pDistSq < 58f * 58f || pDistSq > 220f * 220f) return

        // Avoid overlapping other traffic
        for (other in vehicles) {
            val ox = other.x - sx
            val oy = other.y - sy
            if (ox * ox + oy * oy < 16f * 16f) return
        }

        val typeRoll = rng.nextFloat()
        val type = when {
            typeRoll < 0.08f -> TrafficVehicleType.POLICE
            typeRoll < 0.24f -> TrafficVehicleType.TAXI
            typeRoll < 0.42f -> TrafficVehicleType.SUV
            typeRoll < 0.56f -> TrafficVehicleType.VAN
            else -> TrafficVehicleType.SEDAN
        }

        val (len, wid, color, cruiseKmh) = when (type) {
            TrafficVehicleType.TAXI -> Quad(4.55f, 1.95f, Color(0xFFFACC15), 48f + rng.nextFloat() * 14f)
            TrafficVehicleType.POLICE -> Quad(4.80f, 2.02f, Color(0xFF0F172A), 56f + rng.nextFloat() * 16f)
            TrafficVehicleType.SUV -> Quad(4.95f, 2.15f, sedanColors[rng.nextInt(sedanColors.size)], 46f + rng.nextFloat() * 12f)
            TrafficVehicleType.VAN -> Quad(5.40f, 2.18f, Color(0xFFE2E8F0), 40f + rng.nextFloat() * 10f)
            TrafficVehicleType.SEDAN -> Quad(4.50f, 1.94f, sedanColors[rng.nextInt(sedanColors.size)], 48f + rng.nextFloat() * 18f)
        }

        val heading = kotlin.math.atan2(dirY.toFloat(), dirX.toFloat())
        vehicles.add(
            TrafficVehicle(
                x = sx,
                y = sy,
                dirX = dirX,
                dirY = dirY,
                heading = heading,
                speedMs = cruiseKmh / 3.6f * 0.7f,
                targetSpeedMs = cruiseKmh / 3.6f,
                laneOffset = laneOffset,
                lengthMeters = len,
                widthMeters = wid,
                bodyColor = color,
                type = type
            )
        )
    }

    private fun updateVehicle(
        v: TrafficVehicle,
        selfIdx: Int,
        dt: Float,
        player: DrivingPhysics,
        world: CityWorld,
        simTimeSec: Float
    ) {
        if (v.turnDecisionLockDist > 0f) {
            v.turnDecisionLockDist = max(0f, v.turnDecisionLockDist - v.speedMs * dt)
        }

        var desiredSpeed = v.targetSpeedMs
        v.isBraking = false

        // 1. Check upcoming intersection traffic light
        val nextIx: Int
        val nextIy: Int
        val distToIntersection: Float
        if (v.dirX != 0) {
            val curGrid = v.x / CityWorld.BLOCK_SIZE
            nextIx = if (v.dirX > 0) floor(curGrid).toInt() + 1 else floor(curGrid).toInt()
            nextIy = (v.y / CityWorld.BLOCK_SIZE).roundToInt()
            distToIntersection = (nextIx * CityWorld.BLOCK_SIZE - v.x) * v.dirX
        } else {
            nextIx = (v.x / CityWorld.BLOCK_SIZE).roundToInt()
            val curGrid = v.y / CityWorld.BLOCK_SIZE
            nextIy = if (v.dirY > 0) floor(curGrid).toInt() + 1 else floor(curGrid).toInt()
            distToIntersection = (nextIy * CityWorld.BLOCK_SIZE - v.y) * v.dirY
        }

        val stopLineDist = distToIntersection - (CityWorld.ROAD_HALF + 3.0f)
        if (stopLineDist in 0.5f..26f) {
            val phase = world.trafficLightPhase(nextIx, nextIy, simTimeSec)
            val mustStop = if (v.dirX != 0) {
                phase != TrafficLightPhase.EW_GREEN
            } else {
                phase != TrafficLightPhase.NS_GREEN
            }
            if (mustStop) {
                desiredSpeed = min(desiredSpeed, max(0f, (stopLineDist - 1.5f) * 0.85f))
                v.isBraking = true
            }
        }

        // 2. Check vehicle ahead (other AI + player)
        val fwdX = v.dirX.toFloat()
        val fwdY = v.dirY.toFloat()
        for (j in vehicles.indices) {
            if (j == selfIdx) continue
            val other = vehicles[j]
            val dx = other.x - v.x
            val dy = other.y - v.y
            val ahead = dx * fwdX + dy * fwdY
            if (ahead in 1f..22f) {
                val side = abs(-dx * fwdY + dy * fwdX)
                if (side < 2.6f) {
                    val safe = max(0f, (ahead - 8.5f) * 1.1f)
                    if (safe < desiredSpeed) {
                        desiredSpeed = safe
                        v.isBraking = true
                    }
                }
            }
        }

        // Check player ahead
        val pdx = player.x - v.x
        val pdy = player.y - v.y
        val playerAhead = pdx * fwdX + pdy * fwdY
        if (playerAhead in 0.5f..20f) {
            val playerSide = abs(-pdx * fwdY + pdy * fwdX)
            if (playerSide < 3.0f) {
                desiredSpeed = min(desiredSpeed, max(0f, (playerAhead - 8.0f) * 0.9f))
                v.isBraking = true
            }
        }

        // Smooth acceleration / braking
        if (v.speedMs < desiredSpeed) {
            v.speedMs = min(desiredSpeed, v.speedMs + 6.5f * dt)
        } else {
            v.speedMs = max(desiredSpeed, v.speedMs - 14f * dt)
            if (v.speedMs - desiredSpeed > 0.8f) v.isBraking = true
        }

        // Move forward
        v.x += fwdX * v.speedMs * dt
        v.y += fwdY * v.speedMs * dt

        // Keep gently aligned to lane center
        if (v.dirX != 0) {
            val targetY = (v.y / CityWorld.BLOCK_SIZE).roundToInt() * CityWorld.BLOCK_SIZE + v.laneOffset * v.dirX
            v.y += (targetY - v.y) * min(1f, dt * 5f)
        } else {
            val targetX = (v.x / CityWorld.BLOCK_SIZE).roundToInt() * CityWorld.BLOCK_SIZE - v.laneOffset * v.dirY
            v.x += (targetX - v.x) * min(1f, dt * 5f)
        }

        // Smooth heading interpolation
        val targetHeading = kotlin.math.atan2(v.dirY.toFloat(), v.dirX.toFloat())
        var angleDiff = targetHeading - v.heading
        val twoPi = (2.0 * PI).toFloat()
        while (angleDiff > PI) angleDiff -= twoPi
        while (angleDiff < -PI) angleDiff += twoPi
        v.heading += angleDiff * min(1f, dt * 9f)

        // Turning decision inside intersection
        if (v.turnDecisionLockDist <= 0f) {
            val nearestIx = (v.x / CityWorld.BLOCK_SIZE).roundToInt()
            val nearestIy = (v.y / CityWorld.BLOCK_SIZE).roundToInt()
            val ixX = nearestIx * CityWorld.BLOCK_SIZE
            val ixY = nearestIy * CityWorld.BLOCK_SIZE
            if (abs(v.x - ixX) < 5.5f && abs(v.y - ixY) < 5.5f) {
                v.turnDecisionLockDist = 35f
                val turnRoll = rng.nextFloat()
                if (turnRoll < 0.22f) {
                    // Turn right (clockwise in screen coords: (dx, dy) -> (-dy, dx))
                    val ndx = -v.dirY
                    val ndy = v.dirX
                    v.dirX = ndx
                    v.dirY = ndy
                } else if (turnRoll < 0.36f) {
                    // Turn left (counter-clockwise: (dx, dy) -> (dy, -dx))
                    val ndx = v.dirY
                    val ndy = -v.dirX
                    v.dirX = ndx
                    v.dirY = ndy
                }
            }
        }

        // Player-to-Traffic collision resolution (skipped when flying above traffic!)
        if (player.altitudeMeters < 2.1f) {
            val cdx = player.x - v.x
            val cdy = player.y - v.y
            val minDist = (v.widthMeters + 2.1f) * 0.65f
            val distSq = cdx * cdx + cdy * cdy
            if (distSq < minDist * minDist && distSq > 0.0001f) {
                val dist = sqrt(distSq)
                val nx = cdx / dist
                val ny = cdy / dist
                val overlap = minDist - dist
                player.x += nx * overlap * 0.6f
                player.y += ny * overlap * 0.6f
                v.x -= nx * overlap * 0.4f
                v.y -= ny * overlap * 0.4f

                val tvx = v.dirX * v.speedMs
                val tvy = v.dirY * v.speedMs
                val relSpeed = sqrt((player.vx - tvx) * (player.vx - tvx) + (player.vy - tvy) * (player.vy - tvy))
                player.applyTrafficBump(nx, ny, relSpeed)
                v.speedMs *= 0.35f
                v.isBraking = true
            }
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
}
