package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.HudState
import com.example.game.Waypoint
import com.example.game.sim.TrafficVehicle
import com.example.game.world.CityWorld
import com.example.ui.theme.AmberGold
import com.example.ui.theme.AsphaltDark
import com.example.ui.theme.DriftEmerald
import com.example.ui.theme.EmberOrange
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RedlineCrimson
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Multi-touch safe press-and-hold automotive control pad.
 */
@Composable
fun HoldableControlPad(
    label: String?,
    icon: ImageVector?,
    contentDesc: String,
    tag: String,
    accentColor: Color,
    width: Dp,
    height: Dp,
    cornerRadius: Dp = 18.dp,
    onPressedChanged: (Boolean) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                if (pressed) accentColor.copy(alpha = 0.34f)
                else AsphaltDark.copy(alpha = 0.68f)
            )
            .border(
                width = if (pressed) 2.dp else 1.2.dp,
                color = if (pressed) accentColor else SlateBorder.copy(alpha = 0.85f),
                shape = RoundedCornerShape(cornerRadius)
            )
            .semantics { contentDescription = contentDesc }
            .testTag(tag)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val anyDown = event.changes.any { it.pressed }
                        if (anyDown != pressed) {
                            pressed = anyDown
                            onPressedChanged(anyDown)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (pressed) accentColor else TextPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
            if (label != null) {
                if (icon != null) Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (pressed) accentColor else TextPrimary
                )
            }
        }
    }
}

/**
 * Interactive rotatable touchscreen steering wheel (-1f .. +1f).
 */
@Composable
fun VirtualSteeringWheel(
    sizeDp: Dp = 136.dp,
    onSteerChanged: (Float) -> Unit
) {
    var wheelAngleDeg by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(AsphaltDark.copy(alpha = 0.62f))
            .testTag("virtual_steering_wheel")
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var active = false
                    var startTouchAngle = 0f
                    var startWheelDeg = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.pressed }
                        if (pointer != null) {
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val touchAngle = atan2(pointer.position.y - cy, pointer.position.x - cx)
                            if (!active) {
                                active = true
                                startTouchAngle = touchAngle
                                startWheelDeg = wheelAngleDeg
                            } else {
                                var delta = ((touchAngle - startTouchAngle) * 180.0 / PI).toFloat()
                                while (delta > 180f) delta -= 360f
                                while (delta < -180f) delta += 360f
                                wheelAngleDeg = (startWheelDeg + delta).coerceIn(-115f, 115f)
                                onSteerChanged((wheelAngleDeg / 100f).coerceIn(-1f, 1f))
                            }
                            pointer.consume()
                        } else if (active) {
                            active = false
                            wheelAngleDeg = 0f
                            onSteerChanged(0f)
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.42f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            rotate(degrees = wheelAngleDeg, pivot = center) {
                // Outer rim
                drawCircle(
                    color = Color(0xFF1E293B),
                    radius = r,
                    center = center,
                    style = Stroke(width = 14.dp.toPx())
                )
                drawCircle(
                    color = NeonCyan.copy(alpha = 0.55f),
                    radius = r,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
                // Top center motorsport stripe
                drawLine(
                    color = EmberOrange,
                    start = Offset(center.x, center.y - r - 6.dp.toPx()),
                    end = Offset(center.x, center.y - r + 6.dp.toPx()),
                    strokeWidth = 5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                // 3 metallic spokes
                drawLine(Color(0xFF475569), Offset(center.x - r + 6f, center.y), Offset(center.x + r - 6f, center.y), 9.dp.toPx())
                drawLine(Color(0xFF475569), center, Offset(center.x, center.y + r - 6f), 9.dp.toPx())
                // Center hub
                drawCircle(ObsidianVoid, radius = r * 0.30f, center = center)
                drawCircle(NeonCyan, radius = r * 0.30f, center = center, style = Stroke(width = 2.dp.toPx()))
            }
        }
    }
}

/**
 * 2D Analog Thumbstick for steering left/right on the ground AND performing 3D aerial stunts
 * in flight (Stick Left/Right = Barrel Roll, Stick Forward/Back = Front/Back Flip, Circular spin = 360° Helicopter Spin).
 */
@Composable
fun VirtualThumbStick(
    sizeDp: Dp = 142.dp,
    onStickChanged: (stickX: Float, stickY: Float, spinRate: Float) -> Unit
) {
    var normX by remember { mutableFloatStateOf(0f) }
    var normY by remember { mutableFloatStateOf(0f) }

    fun shapeAxis(raw: Float): Float {
        val a = kotlin.math.abs(raw)
        val deadzone = 0.07f
        if (a <= deadzone) return 0f
        val t = ((a - deadzone) / (1f - deadzone)).coerceIn(0f, 1f)
        val curved = t * 0.58f + t * t * 0.42f
        return if (raw >= 0f) curved else -curved
    }

    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(AsphaltDark.copy(alpha = 0.64f))
            .border(1.5.dp, SlateBorder.copy(alpha = 0.85f), CircleShape)
            .testTag("virtual_thumb_stick")
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    var prevAngle = Float.NaN
                    var prevTimeNanos = 0L
                    var smoothedSpin = 0f
                    var accumCircleRad = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.pressed }
                        if (pointer != null) {
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val maxR = minOf(size.width, size.height) * 0.36f
                            val dx = pointer.position.x - cx
                            val dy = pointer.position.y - cy
                            val dist = kotlin.math.hypot(dx, dy)
                            val clampedDist = dist.coerceAtMost(maxR)
                            val angle = atan2(dy, dx)

                            val rawX = if (dist > 0.001f) (cos(angle) * clampedDist) / maxR else 0f
                            // Up on screen (-dy) is +1f (Stick Forward -> Front Flip!)
                            val rawY = if (dist > 0.001f) (-sin(angle) * clampedDist) / maxR else 0f
                            normX = rawX.coerceIn(-1f, 1f)
                            normY = rawY.coerceIn(-1f, 1f)

                            val shapedX = shapeAxis(normX)
                            val shapedY = shapeAxis(normY)

                            val now = System.nanoTime()
                            if (!prevAngle.isNaN() && dist > maxR * 0.52f && prevTimeNanos > 0L) {
                                val dtSec = ((now - prevTimeNanos) / 1_000_000_000.0).toFloat().coerceIn(0.004f, 0.1f)
                                var dAng = angle - prevAngle
                                while (dAng > PI) dAng -= (2.0 * PI).toFloat()
                                while (dAng < -PI) dAng += (2.0 * PI).toFloat()

                                if (kotlin.math.abs(dAng) in 0.01f..0.55f) {
                                    // Same swirl direction builds up circular spin; reversing resets it
                                    if (accumCircleRad * dAng < 0f) {
                                        accumCircleRad *= 0.35f
                                    }
                                    accumCircleRad = (accumCircleRad + dAng).coerceIn(-6.28f, 6.28f)
                                    val rawSpin = (dAng / dtSec).coerceIn(-3.2f, 3.2f)
                                    smoothedSpin = smoothedSpin * 0.78f + rawSpin * 0.22f
                                } else {
                                    accumCircleRad *= 0.85f
                                    smoothedSpin *= 0.75f
                                }
                            } else {
                                accumCircleRad *= 0.75f
                                smoothedSpin *= 0.70f
                            }
                            prevAngle = angle
                            prevTimeNanos = now

                            // Only emit circular spin when intentionally swirling around the ring (> ~95 deg)
                            val activeSpin = if (kotlin.math.abs(accumCircleRad) > 1.65f && kotlin.math.abs(smoothedSpin) > 0.45f) {
                                smoothedSpin.coerceIn(-2.0f, 2.0f)
                            } else {
                                0f
                            }

                            onStickChanged(shapedX, shapedY, activeSpin)
                            pointer.consume()
                        } else {
                            if (normX != 0f || normY != 0f || !prevAngle.isNaN()) {
                                normX = 0f
                                normY = 0f
                                prevAngle = Float.NaN
                                prevTimeNanos = 0L
                                smoothedSpin = 0f
                                accumCircleRad = 0f
                                onStickChanged(0f, 0f, 0f)
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val center = Offset(cx, cy)
            val maxR = size.minDimension * 0.36f

            // Outer ring & crosshair guides
            drawCircle(
                color = NeonCyan.copy(alpha = 0.26f),
                radius = maxR,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
            drawLine(
                color = SlateBorder.copy(alpha = 0.55f),
                start = Offset(cx - maxR * 0.85f, cy),
                end = Offset(cx + maxR * 0.85f, cy),
                strokeWidth = 1.5.dp.toPx()
            )
            drawLine(
                color = SlateBorder.copy(alpha = 0.55f),
                start = Offset(cx, cy - maxR * 0.85f),
                end = Offset(cx, cy + maxR * 0.85f),
                strokeWidth = 1.5.dp.toPx()
            )

            // Active stick deflection vector & glowing thumb knob
            val knobCenter = Offset(cx + normX * maxR, cy - normY * maxR)
            drawLine(
                color = NeonCyan.copy(alpha = 0.7f),
                start = center,
                end = knobCenter,
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = ObsidianVoid,
                radius = 22.dp.toPx(),
                center = knobCenter
            )
            drawCircle(
                color = if (normX != 0f || normY != 0f) NeonCyan else TextSecondary,
                radius = 22.dp.toPx(),
                center = knobCenter,
                style = Stroke(width = 3.dp.toPx())
            )
            drawCircle(
                color = if (normX != 0f || normY != 0f) NeonCyan else TextPrimary.copy(alpha = 0.6f),
                radius = 6.dp.toPx(),
                center = knobCenter
            )
        }
    }
}

/**
 * Compact realistic automotive speedometer, RPM arc, gear indicator & nitro bar.
 */
@Composable
fun SpeedometerCluster(
    hud: HudState,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(ObsidianVoid.copy(alpha = 0.74f))
            .border(1.dp, SlateBorder.copy(alpha = 0.8f), RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(width = 132.dp, height = 74.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeW = 7.dp.toPx()
                val arcSize = Size(size.width - strokeW * 2, (size.width - strokeW * 2))
                val topLeft = Offset(strokeW, strokeW)

                // Background track
                drawArc(
                    color = SlateBorder.copy(alpha = 0.55f),
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )

                // Active RPM sweep
                val rpmColor = when {
                    hud.rpmFraction > 0.84f -> RedlineCrimson
                    hud.rpmFraction > 0.65f -> AmberGold
                    else -> NeonCyan
                }
                drawArc(
                    color = rpmColor,
                    startAngle = 180f,
                    sweepAngle = 180f * hud.rpmFraction.coerceIn(0.03f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = hud.speedKmh.toString(),
                        style = MaterialTheme.typography.displayMedium.copy(fontSize = 30.sp),
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .padding(bottom = 5.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (hud.gearLabel == "R") RedlineCrimson else NeonCyan.copy(alpha = 0.22f)
                            )
                            .border(
                                1.dp,
                                if (hud.gearLabel == "R") RedlineCrimson else NeonCyan,
                                RoundedCornerShape(6.dp)
                            )
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = hud.gearLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (hud.gearLabel == "R") Color.White else NeonCyan
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.hud_kmh),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        // Nitro charge bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "N2O",
                style = MaterialTheme.typography.labelSmall,
                color = NeonCyan
            )
            Box(
                modifier = Modifier
                    .width(86.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(SlateBorder.copy(alpha = 0.6f))
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        color = if (hud.nitroFraction > 0.2f) NeonCyan else EmberOrange,
                        size = Size(size.width * hud.nitroFraction.coerceIn(0f, 1f), size.height)
                    )
                }
            }
        }

        // SpaceX COPV Cold-Gas Cylinder Gauge & Auto-Recharge Status
        if (hud.hasFlightThrusters) {
            Spacer(modifier = Modifier.height(5.dp))
            val gasFrac = hud.thrusterGasFraction.coerceIn(0f, 1f)
            val barColor = when {
                hud.isFlightThrusterActive -> Color(0xFF80F5FF)
                hud.isThrusterRecharging && gasFrac < 0.25f -> EmberOrange
                hud.isThrusterRecharging -> AmberGold
                else -> DriftEmerald
            }
            val pct = (gasFrac * 100f).toInt()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.testTag("copv_gas_gauge")
            ) {
                Text(
                    text = if (hud.isThrusterRecharging) stringResource(R.string.hud_copv_recharging) else stringResource(R.string.hud_copv_gas),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = barColor
                )
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(SlateBorder.copy(alpha = 0.65f))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(
                            color = barColor,
                            size = Size(size.width * gasFrac, size.height)
                        )
                    }
                }
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = TextPrimary
                )
            }

            if (hud.altitudeMeters > 0) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.hud_altitude, hud.altitudeMeters),
                    style = MaterialTheme.typography.labelSmall,
                    color = NeonCyan,
                    modifier = Modifier.testTag("flight_altitude_text")
                )
            }
        }
    }
}

/**
 * Interactive circular open-world radar minimap showing streets, parks, water,
 * nearby traffic, and GPS waypoint. Tap to open full City Map.
 */
@Composable
fun MinimapRadar(
    world: CityWorld,
    playerX: Float,
    playerY: Float,
    playerHeading: Float,
    trafficDots: List<Pair<Float, Float>>,
    waypoint: Waypoint?,
    districtName: String,
    clockFormatted: String,
    onMapClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(ObsidianVoid.copy(alpha = 0.82f))
                .border(2.dp, NeonCyan.copy(alpha = 0.65f), CircleShape)
                .clickable(onClick = onMapClick)
                .testTag("minimap_button")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val scale = size.width / 360f // ~360m diameter radar view

                val minBx = world.blockCoord(playerX - 200f)
                val maxBx = world.blockCoord(playerX + 200f)
                val minBy = world.blockCoord(playerY - 200f)
                val maxBy = world.blockCoord(playerY + 200f)

                // Draw blocks (parks/buildings/water) on dark road background
                for (by in minBy..maxBy) {
                    for (bx in minBx..maxBx) {
                        val block = world.getBlock(bx, by)
                        val bxPx = cx + (bx * CityWorld.BLOCK_SIZE + CityWorld.ROAD_HALF - playerX) * scale
                        val byPx = cy + (by * CityWorld.BLOCK_SIZE + CityWorld.ROAD_HALF - playerY) * scale
                        val bSizePx = (CityWorld.BLOCK_SIZE - CityWorld.ROAD_WIDTH) * scale
                        val fill = when {
                            block.isPark -> Color(0xFF14532D)
                            block.isDriftPlaza -> Color(0xFF334155)
                            else -> Color(0xFF1E293B)
                        }
                        drawRect(fill, Offset(bxPx, byPx), Size(bSizePx, bSizePx))
                        block.waterPool?.let { pool ->
                            drawRect(
                                color = Color(0xFF0284C7),
                                topLeft = Offset(cx + (pool.left - playerX) * scale, cy + (pool.top - playerY) * scale),
                                size = Size((pool.right - pool.left) * scale, (pool.bottom - pool.top) * scale)
                            )
                        }
                        for (r in block.stuntRamps) {
                            val rx = cx + (r.centerX - playerX) * scale
                            val ry = cy + (r.centerY - playerY) * scale
                            if ((rx - cx) * (rx - cx) + (ry - cy) * (ry - cy) < (cx - 5f) * (cx - 5f)) {
                                drawCircle(DriftEmerald, radius = 2.8f, center = Offset(rx, ry))
                            }
                        }
                    }
                }

                // Nearby AI traffic dots
                for (i in trafficDots.indices) {
                    val (tvx, tvy) = trafficDots[i]
                    val tx = cx + (tvx - playerX) * scale
                    val ty = cy + (tvy - playerY) * scale
                    if ((tx - cx) * (tx - cx) + (ty - cy) * (ty - cy) < (cx - 4f) * (cx - 4f)) {
                        drawCircle(Color(0xFFFBBF24), radius = 2.2f, center = Offset(tx, ty))
                    }
                }

                // Waypoint GPS vector line + dot
                waypoint?.let { wp ->
                    val dx = (wp.x - playerX) * scale
                    val dy = (wp.y - playerY) * scale
                    val dist = kotlin.math.hypot(dx, dy)
                    val clampR = cx - 7f
                    val wx = if (dist > clampR) cx + dx / dist * clampR else cx + dx
                    val wy = if (dist > clampR) cy + dy / dist * clampR else cy + dy
                    drawLine(NeonCyan.copy(alpha = 0.65f), Offset(cx, cy), Offset(wx, wy), strokeWidth = 2f)
                    drawCircle(DriftEmerald, radius = 4.5f, center = Offset(wx, wy))
                }

                // Player arrow at center
                val tipX = cx + cos(playerHeading) * 8f
                val tipY = cy + sin(playerHeading) * 8f
                val leftX = cx + cos(playerHeading + 2.4f) * 6.5f
                val leftY = cy + sin(playerHeading + 2.4f) * 6.5f
                val rightX = cx + cos(playerHeading - 2.4f) * 6.5f
                val rightY = cy + sin(playerHeading - 2.4f) * 6.5f
                val arrow = Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(leftX, leftY)
                    lineTo(rightX, rightY)
                    close()
                }
                drawPath(arrow, color = NeonCyan)
            }

            // North compass dot
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 3.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(ObsidianVoid.copy(alpha = 0.85f))
                    .padding(horizontal = 4.dp)
            ) {
                Text("N", style = MaterialTheme.typography.labelSmall, color = EmberOrange)
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        // District & live city clock pill
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianVoid.copy(alpha = 0.78f))
                .border(1.dp, SlateBorder.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                .clickable(onClick = onMapClick)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = districtName,
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary,
                maxLines = 1
            )
            Text(
                text = clockFormatted,
                style = MaterialTheme.typography.labelSmall,
                color = NeonCyan
            )
        }
    }
}
