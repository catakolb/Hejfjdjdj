package com.example.game.render

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.example.data.CarSpec
import com.example.data.PaintFinish
import com.example.game.CameraMode
import com.example.game.Waypoint
import com.example.game.WeatherMode
import com.example.game.render.VehicleDrawer.drawPlayerCar
import com.example.game.render.VehicleDrawer.drawTrafficVehicle
import com.example.game.sim.DrivingPhysics
import com.example.game.sim.ParticleKind
import com.example.game.sim.TrafficManager
import com.example.game.world.Building
import com.example.game.world.CityBlock
import com.example.game.world.CityWorld
import com.example.game.world.DistrictType
import com.example.game.world.RoofStyle
import com.example.game.world.TrafficLightPhase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

class CameraState {
    var x: Float = 0f
    var y: Float = CityWorld.LANE_INNER_OFFSET
    var zoomPxPerMeter: Float = 13.5f
    var shakeMag: Float = 0f

    fun snapTo(px: Float, py: Float) {
        x = px
        y = py
        shakeMag = 0f
    }

    fun update(
        dt: Float,
        player: DrivingPhysics,
        cameraMode: CameraMode,
        viewportMinDimPx: Float
    ) {
        // Velocity look-ahead so high-speed driving has generous forward visibility
        val lookAheadSec = when (cameraMode) {
            CameraMode.CLOSE -> 0.28f
            CameraMode.DYNAMIC -> 0.42f
            CameraMode.WIDE -> 0.35f
        }
        val targetX = player.x + (player.vx * lookAheadSec).coerceIn(-34f, 34f)
        val targetY = player.y + (player.vy * lookAheadSec).coerceIn(-34f, 34f)
        val followLerp = min(1f, dt * 6.5f)
        x += (targetX - x) * followLerp
        y += (targetY - y) * followLerp

        // Adaptive pixel density based on screen size + speed zoom-out
        val baseScale = (viewportMinDimPx / 58f).coerceIn(7.5f, 19f)
        val speedNorm = (player.speedKmh / 260f).coerceIn(0f, 1f)
        val targetZoom = when (cameraMode) {
            CameraMode.CLOSE -> baseScale * (1.24f - speedNorm * 0.24f)
            CameraMode.DYNAMIC -> baseScale * (1.02f - speedNorm * 0.34f)
            CameraMode.WIDE -> baseScale * (0.68f - speedNorm * 0.14f)
        }
        zoomPxPerMeter += (targetZoom - zoomPxPerMeter) * min(1f, dt * 4.0f)

        // Impact & nitro vibration
        if (player.impactIntensity > shakeMag) {
            shakeMag = player.impactIntensity
        }
        if (player.isNitroActive) {
            shakeMag = maxOf(shakeMag, 0.10f)
        }
        shakeMag = (shakeMag - dt * 2.8f).coerceAtLeast(0f)
    }
}

/**
 * Hardware-accelerated 2.5D perspective open-world city renderer.
 * Draws multi-lane roads, working traffic lights, parks/water, vehicles,
 * parallax-extruded 3D buildings with lit window grids, particles, and weather.
 */
object CityRenderer {
    private val reusableBuildings = ArrayList<Building>(96)

    fun DrawScope.renderWorld(
        world: CityWorld,
        player: DrivingPhysics,
        traffic: TrafficManager,
        camera: CameraState,
        car: CarSpec,
        paint: PaintFinish,
        headlightsOn: Boolean,
        hourOfDay: Float,
        weather: WeatherMode,
        simTimeSec: Float,
        waypoint: Waypoint?
    ) {
        val w = size.width
        val h = size.height
        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val ppm = camera.zoomPxPerMeter

        val shakeX = if (camera.shakeMag > 0.01f) sin(simTimeSec * 67f) * camera.shakeMag * 9f else 0f
        val shakeY = if (camera.shakeMag > 0.01f) cos(simTimeSec * 53f) * camera.shakeMag * 9f else 0f
        val camX = camera.x + shakeX / ppm
        val camY = camera.y + shakeY / ppm

        fun toSx(wx: Float): Float = (wx - camX) * ppm + halfW
        fun toSy(wy: Float): Float = (wy - camY) * ppm + halfH

        // Compute dynamic lighting factors from 24-hour clock
        val nightFactor = computeNightFactor(hourOfDay)
        val sunsetFactor = computeSunsetFactor(hourOfDay)
        val isRain = weather == WeatherMode.RAIN

        // Base asphalt road backdrop (covers entire world road grid seamlessly!)
        val asphaltBase = lerp(
            if (isRain) Color(0xFF1F2733) else Color(0xFF282F3A),
            if (isRain) Color(0xFF0E131C) else Color(0xFF141A24),
            nightFactor
        )
        drawRect(color = asphaltBase)

        // Visible world bounds with padding for tall extruded roofs
        val padMeters = 62f
        val minWx = camX - halfW / ppm - padMeters
        val maxWx = camX + halfW / ppm + padMeters
        val minWy = camY - halfH / ppm - padMeters
        val maxWy = camY + halfH / ppm + padMeters

        val minBx = world.blockCoord(minWx)
        val maxBx = world.blockCoord(maxWx)
        val minBy = world.blockCoord(minWy)
        val maxBy = world.blockCoord(maxWy)

        // Collect visible blocks once
        val visibleBlocks = ArrayList<CityBlock>((maxBx - minBx + 1) * (maxBy - minBy + 1))
        for (by in minBy..maxBy) {
            for (bx in minBx..maxBx) {
                visibleBlocks.add(world.getBlock(bx, by))
            }
        }

        // PASS 1: Road markings, crosswalks, lane dividers, and traffic light glow pools
        drawRoadMarkings(
            minBx = minBx, maxBx = maxBx + 1,
            minBy = minBy, maxBy = maxBy + 1,
            toSx = ::toSx, toSy = ::toSy, ppm = ppm,
            world = world, simTimeSec = simTimeSec,
            nightFactor = nightFactor, isRain = isRain
        )

        // PASS 2: City block islands (sidewalks, park grass, shimmering lakes, drift plazas)
        for (i in visibleBlocks.indices) {
            drawBlockGround(visibleBlocks[i], ::toSx, ::toSy, ppm, nightFactor, simTimeSec, isRain)
        }

        // PASS 3: Persistent tire skid marks on asphalt
        val skidWidth = (0.34f * ppm).coerceAtLeast(1.5f)
        for (mark in player.skidMarks) {
            drawLine(
                color = Color(0xFF05070A).copy(alpha = mark.alpha),
                start = Offset(toSx(mark.x1), toSy(mark.y1)),
                end = Offset(toSx(mark.x2), toSy(mark.y2)),
                strokeWidth = skidWidth,
                cap = StrokeCap.Round
            )
        }

        // PASS 4: Dynamic sun/moon directional ground shadows for buildings
        val sunAngle = ((hourOfDay - 6f) / 12f * PI).toFloat()
        val shadowLenFactor = (0.18f + (1f - nightFactor) * 0.24f + sunsetFactor * 0.22f)
        val shadowDirX = cos(sunAngle) * shadowLenFactor
        val shadowDirY = (0.35f + sin(sunAngle) * 0.25f) * shadowLenFactor

        reusableBuildings.clear()
        for (i in visibleBlocks.indices) {
            val bList = visibleBlocks[i].buildings
            for (j in bList.indices) {
                val b = bList[j]
                reusableBuildings.add(b)
                val sx = b.heightMeters * shadowDirX
                val sy = b.heightMeters * shadowDirY
                drawRect(
                    color = Color.Black.copy(alpha = 0.26f * (1f - nightFactor * 0.4f)),
                    topLeft = Offset(toSx(b.left + sx), toSy(b.top + sy)),
                    size = Size(b.width * ppm, b.depth * ppm)
                )
            }
        }

        // PASS 5: Streetlamp ground light pools (glow warmly at sunset/night)
        if (nightFactor > 0.15f || sunsetFactor > 0.25f) {
            val lampIntensity = maxOf(nightFactor, sunsetFactor * 0.65f)
            val lampRadius = 15.5f * ppm
            for (i in visibleBlocks.indices) {
                val lamps = visibleBlocks[i].lamps
                for (j in lamps.indices) {
                    val lamp = lamps[j]
                    val lx = toSx(lamp.x)
                    val ly = toSy(lamp.y)
                    if (lx < -lampRadius || lx > w + lampRadius || ly < -lampRadius || ly > h + lampRadius) continue
                    val lampColor = if (lamp.warm) Color(0xFFFFB74D) else Color(0xFF7DD3FC)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                lampColor.copy(alpha = 0.26f * lampIntensity),
                                lampColor.copy(alpha = 0.06f * lampIntensity),
                                Color.Transparent
                            ),
                            center = Offset(lx, ly),
                            radius = lampRadius
                        ),
                        radius = lampRadius,
                        center = Offset(lx, ly)
                    )
                    // Lamp head dot
                    drawCircle(
                        color = lampColor.copy(alpha = 0.9f),
                        radius = (0.36f * ppm).coerceAtLeast(1.8f),
                        center = Offset(lx, ly)
                    )
                }
            }
        }

        // PASS 6: AI Traffic vehicles
        for (i in traffic.vehicles.indices) {
            val tv = traffic.vehicles[i]
            val sx = toSx(tv.x)
            val sy = toSy(tv.y)
            if (sx > -90f && sx < w + 90f && sy > -90f && sy < h + 90f) {
                drawTrafficVehicle(sx, sy, ppm, tv, nightFactor, simTimeSec)
            }
        }

        // PASS 7: Player Vehicle
        drawPlayerCar(
            screenX = toSx(player.x),
            screenY = toSy(player.y),
            headingRad = player.heading,
            pxPerMeter = ppm,
            car = car,
            paint = paint,
            steerWheelAngle = player.steerVisualAngle,
            headlightsOn = headlightsOn || nightFactor > 0.45f,
            nightFactor = nightFactor,
            isBraking = player.isBraking,
            isReversing = player.isReversing,
            isNitroActive = player.isNitroActive
        )

        // PASS 8: Smoke, nitro flames, and spark particles
        for (i in player.particles.indices) {
            val p = player.particles[i]
            val frac = (p.life / p.maxLife).coerceIn(0f, 1f)
            val px = toSx(p.x)
            val py = toSy(p.y)
            when (p.kind) {
                ParticleKind.TIRE_SMOKE -> drawCircle(
                    color = Color(0xFFCBD5E1).copy(alpha = frac * 0.34f),
                    radius = p.radius * ppm,
                    center = Offset(px, py)
                )
                ParticleKind.NITRO_FLAME -> drawCircle(
                    color = lerp(Color(0xFFFF6B2B), Color(0xFF00E5FF), frac).copy(alpha = frac * 0.85f),
                    radius = p.radius * ppm * frac,
                    center = Offset(px, py)
                )
                ParticleKind.SPARK -> drawCircle(
                    color = Color(0xFFFFE082).copy(alpha = frac),
                    radius = (p.radius * ppm).coerceAtLeast(2f),
                    center = Offset(px, py)
                )
                ParticleKind.COLD_GAS -> drawCircle(
                    color = Color(0xFFE0F7FA).copy(alpha = frac * 0.72f),
                    radius = p.radius * ppm * (1.25f - frac * 0.4f),
                    center = Offset(px, py)
                )
            }
        }

        // PASS 9: 3D Parallax Trees
        val perspScale = 0.0082f
        for (i in visibleBlocks.indices) {
            val trees = visibleBlocks[i].trees
            for (j in trees.indices) {
                val t = trees[j]
                val bx = toSx(t.x)
                val by = toSy(t.y)
                if (bx < -80f || bx > w + 80f || by < -80f || by > h + 80f) continue
                val shiftX = (t.x - camX) * (t.heightMeters * perspScale) * ppm
                val shiftY = (t.y - camY) * (t.heightMeters * perspScale) * ppm
                val r = t.radius * ppm

                val baseGreen = when (t.shadeVariant) {
                    0 -> Color(0xFF15803D)
                    1 -> Color(0xFF166534)
                    else -> Color(0xFF14532D)
                }
                val litGreen = lerp(baseGreen, Color(0xFF0B251B), nightFactor * 0.65f)
                val topGreen = lerp(Color(0xFF22C55E), Color(0xFF134E3A), nightFactor * 0.65f)

                // Ground shadow
                drawCircle(Color.Black.copy(alpha = 0.28f), r * 0.95f, Offset(bx + r * 0.25f, by + r * 0.25f))
                // Lower canopy
                drawCircle(litGreen, r, Offset(bx + shiftX * 0.45f, by + shiftY * 0.45f))
                // Upper parallax canopy
                drawCircle(topGreen, r * 0.68f, Offset(bx + shiftX, by + shiftY))
            }
        }

        // PASS 10: True 2.5D Extruded Perspective Buildings (sorted back-to-front from camera)
        reusableBuildings.sortByDescending { b ->
            val dx = b.centerX - camX
            val dy = b.centerY - camY
            dx * dx + dy * dy
        }
        for (i in reusableBuildings.indices) {
            drawExtrudedBuilding(
                b = reusableBuildings[i],
                camX = camX,
                camY = camY,
                toSx = ::toSx,
                toSy = ::toSy,
                ppm = ppm,
                perspScale = perspScale,
                nightFactor = nightFactor,
                sunsetFactor = sunsetFactor
            )
        }

        // PASS 11: Atmospheric Day/Sunset/Night grading & Weather (Rain / Fog)
        if (sunsetFactor > 0.05f) {
            drawRect(color = Color(0xFFFF6B2B).copy(alpha = sunsetFactor * 0.14f))
        }
        if (nightFactor > 0.05f) {
            drawRect(color = Color(0xFF060B18).copy(alpha = nightFactor * 0.34f))
        }
        if (weather == WeatherMode.RAIN) {
            drawRainOverlay(w, h, simTimeSec, player.vx, player.vy)
        } else if (weather == WeatherMode.FOG) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFCBD5E1).copy(alpha = 0.05f),
                        Color(0xFF94A3B8).copy(alpha = 0.38f),
                        Color(0xFF64748B).copy(alpha = 0.62f)
                    ),
                    center = Offset(halfW, halfH),
                    radius = maxOf(w, h) * 0.58f
                )
            )
        }

        // PASS 12: GPS Waypoint Marker & Edge Arrow
        if (waypoint != null) {
            drawWaypointOverlay(
                wx = waypoint.x,
                wy = waypoint.y,
                toSx = ::toSx,
                toSy = ::toSy,
                w = w,
                h = h,
                simTimeSec = simTimeSec
            )
        }
    }

    private fun DrawScope.drawRoadMarkings(
        minBx: Int, maxBx: Int,
        minBy: Int, maxBy: Int,
        toSx: (Float) -> Float,
        toSy: (Float) -> Float,
        ppm: Float,
        world: CityWorld,
        simTimeSec: Float,
        nightFactor: Float,
        isRain: Boolean
    ) {
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(5.5f * ppm, 5.5f * ppm), 0f)
        val laneAlpha = if (isRain) 0.50f else 0.62f
        val whiteLine = Color(0xFFE2E8F0).copy(alpha = laneAlpha)
        val yellowLine = Color(0xFFFACC15).copy(alpha = laneAlpha + 0.12f)
        val thinW = (0.24f * ppm).coerceAtLeast(1.1f)
        val centerOffset = 0.36f * ppm

        val startY = toSy(minBy * CityWorld.BLOCK_SIZE)
        val endY = toSy(maxBy * CityWorld.BLOCK_SIZE)
        val startX = toSx(minBx * CityWorld.BLOCK_SIZE)
        val endX = toSx(maxBx * CityWorld.BLOCK_SIZE)

        // Vertical avenues
        for (ix in minBx..maxBx) {
            val rx = toSx(ix * CityWorld.BLOCK_SIZE)
            // Double yellow center line
            drawLine(yellowLine, Offset(rx - centerOffset, startY), Offset(rx - centerOffset, endY), thinW)
            drawLine(yellowLine, Offset(rx + centerOffset, startY), Offset(rx + centerOffset, endY), thinW)
            // Dashed lane dividers
            val laneSep = 5.3f * ppm
            drawLine(whiteLine, Offset(rx - laneSep, startY), Offset(rx - laneSep, endY), thinW, pathEffect = dashEffect)
            drawLine(whiteLine, Offset(rx + laneSep, startY), Offset(rx + laneSep, endY), thinW, pathEffect = dashEffect)
        }

        // Horizontal avenues
        for (iy in minBy..maxBy) {
            val ry = toSy(iy * CityWorld.BLOCK_SIZE)
            drawLine(yellowLine, Offset(startX, ry - centerOffset), Offset(endX, ry - centerOffset), thinW)
            drawLine(yellowLine, Offset(startX, ry + centerOffset), Offset(endX, ry + centerOffset), thinW)
            val laneSep = 5.3f * ppm
            drawLine(whiteLine, Offset(startX, ry - laneSep), Offset(endX, ry - laneSep), thinW, pathEffect = dashEffect)
            drawLine(whiteLine, Offset(startX, ry + laneSep), Offset(endX, ry + laneSep), thinW, pathEffect = dashEffect)
        }

        // Intersections: clean tarmac box + zebra crosswalks + working traffic lights
        val boxHalf = CityWorld.ROAD_HALF * ppm
        val roadBoxColor = lerp(
            if (isRain) Color(0xFF1D2531) else Color(0xFF262D38),
            if (isRain) Color(0xFF0D121A) else Color(0xFF121822),
            nightFactor
        )

        for (iy in minBy..maxBy) {
            val cy = toSy(iy * CityWorld.BLOCK_SIZE)
            if (cy < -boxHalf * 2f || cy > size.height + boxHalf * 2f) continue
            for (ix in minBx..maxBx) {
                val cx = toSx(ix * CityWorld.BLOCK_SIZE)
                if (cx < -boxHalf * 2f || cx > size.width + boxHalf * 2f) continue

                // Clear center of intersection
                drawRect(
                    color = roadBoxColor,
                    topLeft = Offset(cx - boxHalf, cy - boxHalf),
                    size = Size(boxHalf * 2f, boxHalf * 2f)
                )

                // Zebra crosswalks on all 4 sides
                val stripeCount = 6
                val zebraDepth = 2.6f * ppm
                val stripeThick = 1.25f * ppm
                val zebraColor = Color(0xFFE2E8F0).copy(alpha = 0.52f)
                for (s in 0 until stripeCount) {
                    val t = -0.78f + s * (1.56f / (stripeCount - 1))
                    val off = t * boxHalf
                    // North & South crosswalks
                    drawRect(zebraColor, Offset(cx + off - stripeThick * 0.5f, cy - boxHalf - zebraDepth), Size(stripeThick, zebraDepth))
                    drawRect(zebraColor, Offset(cx + off - stripeThick * 0.5f, cy + boxHalf), Size(stripeThick, zebraDepth))
                    // West & East crosswalks
                    drawRect(zebraColor, Offset(cx - boxHalf - zebraDepth, cy + off - stripeThick * 0.5f), Size(zebraDepth, stripeThick))
                    drawRect(zebraColor, Offset(cx + boxHalf, cy + off - stripeThick * 0.5f), Size(zebraDepth, stripeThick))
                }

                // Working Traffic Light signals & colored light pools
                val phase = world.trafficLightPhase(ix, iy, simTimeSec)
                val nsColor = when (phase) {
                    TrafficLightPhase.NS_GREEN -> Color(0xFF00E676)
                    TrafficLightPhase.NS_AMBER -> Color(0xFFFFC107)
                    else -> Color(0xFFFF2442)
                }
                val ewColor = when (phase) {
                    TrafficLightPhase.EW_GREEN -> Color(0xFF00E676)
                    TrafficLightPhase.EW_AMBER -> Color(0xFFFFC107)
                    else -> Color(0xFFFF2442)
                }

                val sigR = (0.85f * ppm).coerceAtLeast(3f)
                val glowR = (5.0f * ppm) * (0.45f + nightFactor * 0.85f + if (isRain) 0.3f else 0f)
                val poolAlpha = (0.20f + nightFactor * 0.25f + if (isRain) 0.12f else 0f)

                // North-South signal corners
                drawTrafficSignal(cx + boxHalf + 1.2f * ppm, cy - boxHalf - 1.2f * ppm, nsColor, sigR, glowR, poolAlpha)
                drawTrafficSignal(cx - boxHalf - 1.2f * ppm, cy + boxHalf + 1.2f * ppm, nsColor, sigR, glowR, poolAlpha)
                // East-West signal corners
                drawTrafficSignal(cx - boxHalf - 1.2f * ppm, cy - boxHalf - 1.2f * ppm, ewColor, sigR, glowR, poolAlpha)
                drawTrafficSignal(cx + boxHalf + 1.2f * ppm, cy + boxHalf + 1.2f * ppm, ewColor, sigR, glowR, poolAlpha)
            }
        }
    }

    private fun DrawScope.drawTrafficSignal(
        sx: Float,
        sy: Float,
        color: Color,
        dotR: Float,
        glowR: Float,
        poolAlpha: Float
    ) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = poolAlpha), Color.Transparent),
                center = Offset(sx, sy),
                radius = glowR
            ),
            radius = glowR,
            center = Offset(sx, sy)
        )
        drawCircle(color = Color(0xFF0B0F17), radius = dotR * 1.25f, center = Offset(sx, sy))
        drawCircle(color = color, radius = dotR * 0.85f, center = Offset(sx, sy))
    }

    private fun DrawScope.drawBlockGround(
        block: CityBlock,
        toSx: (Float) -> Float,
        toSy: (Float) -> Float,
        ppm: Float,
        nightFactor: Float,
        simTimeSec: Float,
        isRain: Boolean
    ) {
        val left = toSx(block.bx * CityWorld.BLOCK_SIZE + CityWorld.ROAD_HALF)
        val top = toSy(block.by * CityWorld.BLOCK_SIZE + CityWorld.ROAD_HALF)
        val sizePx = (CityWorld.BLOCK_SIZE - CityWorld.ROAD_WIDTH) * ppm

        val sidewalkColor = lerp(
            when (block.district) {
                DistrictType.DOWNTOWN -> Color(0xFF475569)
                DistrictType.HIGHWAY -> Color(0xFF3B4C63)
                DistrictType.MIDTOWN -> Color(0xFF57534E)
                DistrictType.PARK_WATERFRONT -> Color(0xFF52606D)
                DistrictType.INDUSTRIAL -> Color(0xFF3F464E)
            },
            Color(0xFF1A2230),
            nightFactor * 0.72f
        )

        // Outer raised sidewalk with crisp curb outline
        drawRoundRect(
            color = sidewalkColor,
            topLeft = Offset(left, top),
            size = Size(sizePx, sizePx),
            cornerRadius = CornerRadius(3.5f * ppm, 3.5f * ppm)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = if (isRain) 0.16f else 0.10f),
            topLeft = Offset(left, top),
            size = Size(sizePx, sizePx),
            cornerRadius = CornerRadius(3.5f * ppm, 3.5f * ppm),
            style = Stroke(width = (0.35f * ppm).coerceAtLeast(1f))
        )

        val inset = CityWorld.SIDEWALK_WIDTH * ppm
        val innerSize = sizePx - inset * 2f

        if (block.isPark) {
            val grassColor = lerp(Color(0xFF1E5631), Color(0xFF0B2317), nightFactor * 0.75f)
            drawRoundRect(
                color = grassColor,
                topLeft = Offset(left + inset, top + inset),
                size = Size(innerSize, innerSize),
                cornerRadius = CornerRadius(4f * ppm, 4f * ppm)
            )
            // Park walking paths cross
            val pathColor = lerp(Color(0xFF64748B), Color(0xFF243040), nightFactor * 0.75f)
            val pathW = 2.6f * ppm
            drawRect(pathColor, Offset(left + sizePx * 0.5f - pathW * 0.5f, top + inset), Size(pathW, innerSize))
            drawRect(pathColor, Offset(left + inset, top + sizePx * 0.5f - pathW * 0.5f), Size(innerSize, pathW))

            // Shimmering waterfront pond
            block.waterPool?.let { pool ->
                val pl = toSx(pool.left)
                val pt = toSy(pool.top)
                val pw = (pool.right - pool.left) * ppm
                val ph = (pool.bottom - pool.top) * ppm
                val cr = pool.cornerRadius * ppm
                val waterDeep = lerp(Color(0xFF0369A1), Color(0xFF08203E), nightFactor * 0.75f)
                val waterLight = lerp(Color(0xFF0EA5E9), Color(0xFF0F3460), nightFactor * 0.75f)
                drawRoundRect(
                    brush = Brush.linearGradient(listOf(waterDeep, waterLight, waterDeep), Offset(pl, pt), Offset(pl + pw, pt + ph)),
                    topLeft = Offset(pl, pt),
                    size = Size(pw, ph),
                    cornerRadius = CornerRadius(cr, cr)
                )
                // Animated shimmer line
                val shimmer = (sin(simTimeSec * 2.2f + block.bx) * 0.5f + 0.5f) * 0.25f
                drawRoundRect(
                    color = Color(0xFF7DD3FC).copy(alpha = 0.22f + shimmer),
                    topLeft = Offset(pl + pw * 0.14f, pt + ph * 0.25f),
                    size = Size(pw * 0.72f, ph * 0.10f),
                    cornerRadius = CornerRadius(cr, cr)
                )
            }
        } else if (block.isDriftPlaza) {
            val plazaColor = lerp(Color(0xFF2C3440), Color(0xFF151C27), nightFactor * 0.7f)
            drawRoundRect(
                color = plazaColor,
                topLeft = Offset(left + inset, top + inset),
                size = Size(innerSize, innerSize),
                cornerRadius = CornerRadius(2f * ppm, 2f * ppm)
            )
            // Drift target concentric rings painted on tarmac!
            val cx = left + sizePx * 0.56f
            val cy = top + sizePx * 0.56f
            drawCircle(
                color = Color(0xFFFF6B2B).copy(alpha = 0.40f),
                radius = innerSize * 0.30f,
                center = Offset(cx, cy),
                style = Stroke(width = (0.45f * ppm).coerceAtLeast(1.5f))
            )
            drawCircle(
                color = Color(0xFF00E5FF).copy(alpha = 0.38f),
                radius = innerSize * 0.16f,
                center = Offset(cx, cy),
                style = Stroke(width = (0.35f * ppm).coerceAtLeast(1.2f))
            )
        } else {
            // Courtyard / paved concrete interior
            val courtColor = lerp(Color(0xFF333C4A), Color(0xFF131924), nightFactor * 0.72f)
            drawRect(courtColor, Offset(left + inset, top + inset), Size(innerSize, innerSize))
        }
    }

    private fun DrawScope.drawExtrudedBuilding(
        b: Building,
        camX: Float,
        camY: Float,
        toSx: (Float) -> Float,
        toSy: (Float) -> Float,
        ppm: Float,
        perspScale: Float,
        nightFactor: Float,
        sunsetFactor: Float
    ) {
        val bl = toSx(b.left)
        val bt = toSy(b.top)
        val br = toSx(b.right)
        val bb = toSy(b.bottom)

        // Perspective projection of roof corners outward from camera
        val factor = (b.heightMeters * perspScale).coerceAtMost(0.62f)
        val rl = toSx(b.left + (b.left - camX) * factor)
        val rt = toSy(b.top + (b.top - camY) * factor)
        val rr = toSx(b.right + (b.right - camX) * factor)
        val rb = toSy(b.bottom + (b.bottom - camY) * factor)

        // Cull completely off-screen buildings
        if (maxOf(br, rr) < -40f || minOf(bl, rl) > size.width + 40f ||
            maxOf(bb, rb) < -40f || minOf(bt, rt) > size.height + 40f
        ) return

        val wallDark = lerp(b.baseColor, Color(0xFF0B101A), nightFactor * 0.58f)
        val wallLit = lerp(
            lerp(b.roofColor, Color(0xFFFFB07C), sunsetFactor * 0.25f),
            Color(0xFF141E2E),
            nightFactor * 0.52f
        )

        // Draw visible side walls facing camera
        if (camX < b.left) {
            drawFacadeQuad(
                bl, bt, bl, bb, rl, rb, rl, rt,
                wallColor = wallLit, b = b, nightFactor = nightFactor, faceSeed = 1
            )
        } else if (camX > b.right) {
            drawFacadeQuad(
                br, bt, br, bb, rr, rb, rr, rt,
                wallColor = wallDark, b = b, nightFactor = nightFactor, faceSeed = 2
            )
        }

        if (camY < b.top) {
            drawFacadeQuad(
                bl, bt, br, bt, rr, rt, rl, rt,
                wallColor = wallLit, b = b, nightFactor = nightFactor, faceSeed = 3
            )
        } else if (camY > b.bottom) {
            drawFacadeQuad(
                bl, bb, br, bb, rr, rb, rl, rb,
                wallColor = wallDark, b = b, nightFactor = nightFactor, faceSeed = 4
            )
        }

        // Draw roof surface
        val roofFill = lerp(
            lerp(b.roofColor, Color(0xFF7C4A32), sunsetFactor * 0.18f),
            Color(0xFF111826),
            nightFactor * 0.55f
        )
        val rw = rr - rl
        val rh = rb - rt
        drawRect(color = roofFill, topLeft = Offset(rl, rt), size = Size(rw, rh))

        // Raised parapet border
        val parapetPad = minOf(rw, rh) * 0.08f
        drawRect(
            color = Color.Black.copy(alpha = 0.26f),
            topLeft = Offset(rl + parapetPad, rt + parapetPad),
            size = Size((rw - parapetPad * 2f).coerceAtLeast(1f), (rh - parapetPad * 2f).coerceAtLeast(1f))
        )

        // Architectural roof details
        when (b.roofStyle) {
            RoofStyle.HELIPAD -> {
                val rcx = rl + rw * 0.5f
                val rcy = rt + rh * 0.5f
                val hr = minOf(rw, rh) * 0.28f
                drawCircle(
                    color = Color(0xFFFACC15).copy(alpha = 0.72f),
                    radius = hr,
                    center = Offset(rcx, rcy),
                    style = Stroke(width = (hr * 0.14f).coerceAtLeast(1.5f))
                )
                // Crisp 'H' bars
                val hHalf = hr * 0.48f
                val hStroke = (hr * 0.18f).coerceAtLeast(1.5f)
                drawLine(Color(0xFFFACC15).copy(alpha = 0.78f), Offset(rcx - hHalf, rcy - hHalf), Offset(rcx - hHalf, rcy + hHalf), hStroke)
                drawLine(Color(0xFFFACC15).copy(alpha = 0.78f), Offset(rcx + hHalf, rcy - hHalf), Offset(rcx + hHalf, rcy + hHalf), hStroke)
                drawLine(Color(0xFFFACC15).copy(alpha = 0.78f), Offset(rcx - hHalf, rcy), Offset(rcx + hHalf, rcy), hStroke)
            }
            RoofStyle.GLASS_SKYLIGHT -> {
                val skyColor = lerp(Color(0xFF38BDF8).copy(alpha = 0.42f), Color(0xFF1E3A5F).copy(alpha = 0.65f), nightFactor)
                drawRect(
                    color = skyColor,
                    topLeft = Offset(rl + rw * 0.22f, rt + rh * 0.22f),
                    size = Size(rw * 0.56f, rh * 0.56f)
                )
            }
            RoofStyle.WAREHOUSE_RIBBED -> {
                val ribColor = Color.White.copy(alpha = 0.08f)
                for (r in 1..4) {
                    val ry = rt + rh * (r / 5f)
                    drawLine(ribColor, Offset(rl + parapetPad, ry), Offset(rr - parapetPad, ry), strokeWidth = 1.5f)
                }
            }
            RoofStyle.FLAT_HVAC, RoofStyle.NEON_CROWN -> {
                // Rooftop HVAC mechanical units
                val boxColor = lerp(Color(0xFF475569), Color(0xFF1E293B), nightFactor)
                drawRect(boxColor, Offset(rl + rw * 0.20f, rt + rh * 0.22f), Size(rw * 0.22f, rh * 0.18f))
                drawRect(boxColor, Offset(rl + rw * 0.56f, rt + rh * 0.52f), Size(rw * 0.20f, rh * 0.24f))
            }
        }

        // Downtown skyline neon rooftop crown
        b.neonAccent?.let { neon ->
            val glowAlpha = 0.35f + nightFactor * 0.65f
            drawRect(
                color = neon.copy(alpha = glowAlpha),
                topLeft = Offset(rl + 1.5f, rt + 1.5f),
                size = Size((rw - 3f).coerceAtLeast(1f), (rh - 3f).coerceAtLeast(1f)),
                style = Stroke(width = (0.28f * ppm).coerceIn(1.5f, 3.5f))
            )
        }
    }

    private fun DrawScope.drawFacadeQuad(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        x3: Float, y3: Float,
        x4: Float, y4: Float,
        wallColor: Color,
        b: Building,
        nightFactor: Float,
        faceSeed: Int
    ) {
        val quadPath = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
            lineTo(x3, y3)
            lineTo(x4, y4)
            close()
        }
        drawPath(path = quadPath, color = wallColor)

        // Draw crisp perspective-interpolated architectural windows on the facade!
        val rows = b.windowRows.coerceIn(2, 7)
        val cols = b.windowCols.coerceIn(2, 6)
        val dayGlass = b.windowTint.copy(alpha = 0.26f * (1f - nightFactor) + 0.10f)
        val nightLitWarm = Color(0xFFFFD580).copy(alpha = 0.72f * nightFactor)
        val nightLitCool = b.windowTint.copy(alpha = 0.68f * nightFactor)

        for (r in 0 until rows) {
            val v0 = (r + 0.18f) / rows
            val v1 = (r + 0.78f) / rows
            // Floor horizontal edge interpolated between base (1->2) and roof (4->3)
            val lx0 = x1 + (x4 - x1) * v0
            val ly0 = y1 + (y4 - y1) * v0
            val rx0 = x2 + (x3 - x2) * v0
            val ry0 = y2 + (y3 - y2) * v0

            val lx1 = x1 + (x4 - x1) * v1
            val ly1 = y1 + (y4 - y1) * v1
            val rx1 = x2 + (x3 - x2) * v1
            val ry1 = y2 + (y3 - y2) * v1

            for (c in 0 until cols) {
                val u0 = (c + 0.16f) / cols
                val u1 = (c + 0.84f) / cols

                val cellHash = (b.litSeed xor (faceSeed * 31) xor (r * 97 + c * 53)) and 7
                val winColor = if (nightFactor > 0.22f && cellHash < 4) {
                    if (cellHash == 0) nightLitCool else nightLitWarm
                } else {
                    dayGlass
                }

                val p1x = lx0 + (rx0 - lx0) * u0
                val p1y = ly0 + (ry0 - ly0) * u0
                val p2x = lx0 + (rx0 - lx0) * u1
                val p2y = ly0 + (ry0 - ly0) * u1
                val p3x = lx1 + (rx1 - lx1) * u1
                val p3y = ly1 + (ry1 - ly1) * u1
                val p4x = lx1 + (rx1 - lx1) * u0
                val p4y = ly1 + (ry1 - ly1) * u0

                val wPath = Path().apply {
                    moveTo(p1x, p1y)
                    lineTo(p2x, p2y)
                    lineTo(p3x, p3y)
                    lineTo(p4x, p4y)
                    close()
                }
                drawPath(path = wPath, color = winColor)
            }
        }

        // Crisp architectural edge seam
        drawPath(path = quadPath, color = Color.Black.copy(alpha = 0.28f), style = Stroke(width = 1.1f))
    }

    private fun DrawScope.drawRainOverlay(
        w: Float,
        h: Float,
        simTimeSec: Float,
        vx: Float,
        vy: Float
    ) {
        val dropCount = 72
        val streakDx = (-vx * 0.45f - 8f).coerceIn(-38f, 38f)
        val streakDy = (-vy * 0.45f + 24f).coerceIn(12f, 52f)
        val color = Color(0xFFBAE6FD).copy(alpha = 0.32f)

        for (i in 0 until dropCount) {
            val seedX = ((i * 197 + 41) % 997) / 997f
            val seedY = ((i * 353 + 17) % 991) / 991f
            val fall = (seedY + simTimeSec * (1.35f + (i % 3) * 0.25f)) % 1f
            val drift = (seedX - simTimeSec * 0.18f) % 1f
            val sx = ((drift + 1f) % 1f) * w
            val sy = fall * h
            drawLine(
                color = color,
                start = Offset(sx, sy),
                end = Offset(sx + streakDx, sy + streakDy),
                strokeWidth = 1.4f,
                cap = StrokeCap.Round
            )
        }
    }

    private fun DrawScope.drawWaypointOverlay(
        wx: Float,
        wy: Float,
        toSx: (Float) -> Float,
        toSy: (Float) -> Float,
        w: Float,
        h: Float,
        simTimeSec: Float
    ) {
        val sx = toSx(wx)
        val sy = toSy(wy)
        val pulse = (sin(simTimeSec * 4.5f) * 0.5f + 0.5f)
        val cyan = Color(0xFF00E5FF)

        if (sx in 24f..(w - 24f) && sy in 24f..(h - 24f)) {
            // Pulsing destination beacon on road
            drawCircle(
                color = cyan.copy(alpha = 0.18f + pulse * 0.20f),
                radius = 22f + pulse * 14f,
                center = Offset(sx, sy)
            )
            drawCircle(
                color = cyan,
                radius = 12f,
                center = Offset(sx, sy),
                style = Stroke(width = 3f)
            )
            drawCircle(color = Color.White, radius = 4.5f, center = Offset(sx, sy))
        } else {
            // Directional pointer chevron clamped near viewport margin
            val cx = w * 0.5f
            val cy = h * 0.5f
            val dx = sx - cx
            val dy = sy - cy
            val angle = atan2(dy, dx)
            val margin = 76f
            val maxRx = (w * 0.5f - margin).coerceAtLeast(40f)
            val maxRy = (h * 0.5f - margin).coerceAtLeast(40f)
            val scale = minOf(
                if (abs(cos(angle)) > 0.001f) maxRx / abs(cos(angle)) else Float.MAX_VALUE,
                if (abs(sin(angle)) > 0.001f) maxRy / abs(sin(angle)) else Float.MAX_VALUE
            )
            val px = cx + cos(angle) * scale
            val py = cy + sin(angle) * scale

            val tipX = px + cos(angle) * 16f
            val tipY = py + sin(angle) * 16f
            val leftX = px + cos(angle + 2.45f) * 14f
            val leftY = py + sin(angle + 2.45f) * 14f
            val rightX = px + cos(angle - 2.45f) * 14f
            val rightY = py + sin(angle - 2.45f) * 14f

            val arrow = Path().apply {
                moveTo(tipX, tipY)
                lineTo(leftX, leftY)
                lineTo(rightX, rightY)
                close()
            }
            drawCircle(cyan.copy(alpha = 0.24f), radius = 22f, center = Offset(px, py))
            drawPath(arrow, color = cyan)
        }
    }

    fun computeNightFactor(hour: Float): Float {
        val h = ((hour % 24f) + 24f) % 24f
        return when {
            h < 5.5f -> 1f
            h < 7.5f -> 1f - (h - 5.5f) / 2.0f
            h < 18.0f -> 0f
            h < 20.5f -> (h - 18.0f) / 2.5f
            else -> 1f
        }
    }

    fun computeSunsetFactor(hour: Float): Float {
        val h = ((hour % 24f) + 24f) % 24f
        val dawn = (1f - abs(h - 6.3f) / 1.4f).coerceIn(0f, 1f)
        val dusk = (1f - abs(h - 19.0f) / 1.6f).coerceIn(0f, 1f)
        return maxOf(dawn, dusk)
    }
}
