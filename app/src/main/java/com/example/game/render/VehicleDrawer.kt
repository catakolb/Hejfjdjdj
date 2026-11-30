package com.example.game.render

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.data.CarBodyStyle
import com.example.data.CarSpec
import com.example.data.PaintFinish
import com.example.game.sim.TrafficVehicle
import com.example.game.sim.TrafficVehicleType
import kotlin.math.PI
import kotlin.math.sin

object VehicleDrawer {

    /**
     * Draws the player vehicle centered at (screenX, screenY) rotated by headingRad.
     * Local coordinates: +X is forward (nose), +Y is right side.
     */
    fun DrawScope.drawPlayerCar(
        screenX: Float,
        screenY: Float,
        headingRad: Float,
        pxPerMeter: Float,
        car: CarSpec,
        paint: PaintFinish,
        steerWheelAngle: Float,
        headlightsOn: Boolean,
        nightFactor: Float,
        isBraking: Boolean,
        isReversing: Boolean,
        isNitroActive: Boolean
    ) {
        val len = car.lengthMeters * pxPerMeter
        val wid = car.widthMeters * pxPerMeter
        val halfL = len * 0.5f
        val halfW = wid * 0.5f
        val deg = (headingRad * 180.0 / PI).toFloat()

        withTransform({
            translate(left = screenX, top = screenY)
            rotate(degrees = deg, pivot = Offset.Zero)
        }) {
            // 1. Volumetric headlight cones
            if (headlightsOn) {
                val beamAlpha = (0.16f + nightFactor * 0.42f).coerceIn(0.14f, 0.60f)
                val beamLen = len * (2.8f + nightFactor * 2.4f)
                val beamSpread = wid * 1.45f
                for (side in listOf(-1f, 1f)) {
                    val lampY = side * halfW * 0.62f
                    val conePath = Path().apply {
                        moveTo(halfL * 0.92f, lampY - wid * 0.08f)
                        lineTo(halfL + beamLen, lampY - beamSpread * 0.55f)
                        lineTo(halfL + beamLen, lampY + beamSpread * 0.55f)
                        lineTo(halfL * 0.92f, lampY + wid * 0.08f)
                        close()
                    }
                    drawPath(
                        path = conePath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xFFE0F7FF).copy(alpha = beamAlpha),
                                Color(0xFFBAE6FD).copy(alpha = beamAlpha * 0.35f),
                                Color.Transparent
                            ),
                            startX = halfL * 0.9f,
                            endX = halfL + beamLen
                        )
                    )
                }
            }

            // 2. Soft ground contact shadow
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.46f),
                topLeft = Offset(-halfL - pxPerMeter * 0.20f, -halfW + pxPerMeter * 0.14f),
                size = Size(len + pxPerMeter * 0.32f, wid + pxPerMeter * 0.24f),
                cornerRadius = CornerRadius(wid * 0.32f, wid * 0.32f)
            )

            // 3. Four tires (front tires visibly steer!)
            val wheelLen = len * 0.20f
            val wheelWid = wid * 0.17f
            val frontX = halfL * 0.58f
            val rearX = -halfL * 0.56f
            val wheelTrackY = halfW * 0.94f
            val steerDeg = (steerWheelAngle * 180.0 / PI).toFloat()

            // Rear wheels
            drawWheel(rearX, -wheelTrackY, wheelLen, wheelWid, 0f)
            drawWheel(rearX, wheelTrackY, wheelLen, wheelWid, 0f)
            // Steerable front wheels
            drawWheel(frontX, -wheelTrackY, wheelLen, wheelWid, steerDeg)
            drawWheel(frontX, wheelTrackY, wheelLen, wheelWid, steerDeg)

            // 4. Sculpted metallic body shell
            val bodyRadius = when (car.bodyStyle) {
                CarBodyStyle.LUXURY_SUV -> wid * 0.16f
                CarBodyStyle.CYBER_EV -> wid * 0.18f
                CarBodyStyle.SUPERCAR -> wid * 0.34f
                else -> wid * 0.26f
            }

            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(paint.darkShade, paint.primaryColor, paint.highlightColor, paint.primaryColor, paint.darkShade),
                    startY = -halfW,
                    endY = halfW
                ),
                topLeft = Offset(-halfL, -halfW),
                size = Size(len, wid),
                cornerRadius = CornerRadius(bodyRadius, bodyRadius)
            )

            // Subtle metallic body edge highlight
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(-halfL + 1f, -halfW + 1f),
                size = Size(len - 2f, wid - 2f),
                cornerRadius = CornerRadius(bodyRadius, bodyRadius),
                style = Stroke(width = (pxPerMeter * 0.06f).coerceAtLeast(1f))
            )

            // 5. Hood accents / vents
            if (car.bodyStyle == CarBodyStyle.SPORT_COUPE || car.bodyStyle == CarBodyStyle.SUPERCAR) {
                drawLine(
                    color = paint.darkShade.copy(alpha = 0.65f),
                    start = Offset(halfL * 0.28f, -halfW * 0.38f),
                    end = Offset(halfL * 0.72f, -halfW * 0.26f),
                    strokeWidth = pxPerMeter * 0.08f
                )
                drawLine(
                    color = paint.darkShade.copy(alpha = 0.65f),
                    start = Offset(halfL * 0.28f, halfW * 0.38f),
                    end = Offset(halfL * 0.72f, halfW * 0.26f),
                    strokeWidth = pxPerMeter * 0.08f
                )
            }

            // 6. Windshield, cabin roof, and rear glass
            val cabinFront = when (car.bodyStyle) {
                CarBodyStyle.SUPERCAR -> halfL * 0.36f
                CarBodyStyle.LUXURY_SUV -> halfL * 0.44f
                else -> halfL * 0.32f
            }
            val cabinRear = when (car.bodyStyle) {
                CarBodyStyle.LUXURY_SUV -> -halfL * 0.80f
                CarBodyStyle.CYBER_EV -> -halfL * 0.72f
                else -> -halfL * 0.62f
            }
            val cabinHalfW = halfW * 0.76f

            // Tinted greenhouse glass
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF0B1320), Color(0xFF1E3A5F), Color(0xFF0A0F1A)),
                    start = Offset(cabinFront, -cabinHalfW),
                    end = Offset(cabinRear, cabinHalfW)
                ),
                topLeft = Offset(cabinRear, -cabinHalfW),
                size = Size(cabinFront - cabinRear, cabinHalfW * 2f),
                cornerRadius = CornerRadius(wid * 0.18f, wid * 0.18f)
            )

            // Diagonal glass reflection streak on windshield
            drawLine(
                color = Color(0xFF93C5FD).copy(alpha = 0.36f),
                start = Offset(cabinFront - len * 0.06f, -cabinHalfW * 0.72f),
                end = Offset(cabinFront - len * 0.14f, cabinHalfW * 0.45f),
                strokeWidth = pxPerMeter * 0.12f
            )

            // Roof panel
            val roofFront = cabinFront - len * 0.16f
            val roofRear = cabinRear + len * (if (car.bodyStyle == CarBodyStyle.LUXURY_SUV) 0.09f else 0.16f)
            val roofHalfW = cabinHalfW * 0.86f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(paint.primaryColor, paint.highlightColor, paint.primaryColor),
                    startY = -roofHalfW,
                    endY = roofHalfW
                ),
                topLeft = Offset(roofRear, -roofHalfW),
                size = Size((roofFront - roofRear).coerceAtLeast(2f), roofHalfW * 2f),
                cornerRadius = CornerRadius(wid * 0.12f, wid * 0.12f)
            )

            // Side mirrors
            val mirrorX = cabinFront - len * 0.10f
            drawRoundRect(
                color = paint.darkShade,
                topLeft = Offset(mirrorX - wid * 0.06f, -halfW - wid * 0.08f),
                size = Size(wid * 0.11f, wid * 0.10f),
                cornerRadius = CornerRadius(2f, 2f)
            )
            drawRoundRect(
                color = paint.darkShade,
                topLeft = Offset(mirrorX - wid * 0.06f, halfW - wid * 0.02f),
                size = Size(wid * 0.11f, wid * 0.10f),
                cornerRadius = CornerRadius(2f, 2f)
            )

            // Rear aero spoiler for sporty cars
            if (car.bodyStyle == CarBodyStyle.SPORT_COUPE || car.bodyStyle == CarBodyStyle.SUPERCAR) {
                drawRoundRect(
                    color = Color(0xFF0F172A),
                    topLeft = Offset(-halfL + len * 0.03f, -halfW * 0.94f),
                    size = Size(len * 0.08f, wid * 0.94f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }

            // 7. LED Headlights
            val headlightColor = if (headlightsOn) Color(0xFFE0F7FF) else Color(0xFF94A3B8)
            drawRoundRect(
                color = headlightColor,
                topLeft = Offset(halfL - len * 0.07f, -halfW * 0.80f),
                size = Size(len * 0.06f, wid * 0.24f),
                cornerRadius = CornerRadius(3f, 3f)
            )
            drawRoundRect(
                color = headlightColor,
                topLeft = Offset(halfL - len * 0.07f, halfW * 0.56f),
                size = Size(len * 0.06f, wid * 0.24f),
                cornerRadius = CornerRadius(3f, 3f)
            )

            // 8. LED Taillights + Brake Flare + Reverse Lights
            val tailAlpha = if (isBraking) 1f else if (headlightsOn) 0.78f else 0.45f
            val tailColor = Color(0xFFFF2442).copy(alpha = tailAlpha)
            if (car.bodyStyle == CarBodyStyle.CYBER_EV) {
                // Full-width cyber lightbar
                drawRoundRect(
                    color = tailColor,
                    topLeft = Offset(-halfL + 1f, -halfW * 0.84f),
                    size = Size(len * 0.05f, wid * 0.84f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            } else {
                drawRoundRect(
                    color = tailColor,
                    topLeft = Offset(-halfL + 1f, -halfW * 0.82f),
                    size = Size(len * 0.05f, wid * 0.26f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
                drawRoundRect(
                    color = tailColor,
                    topLeft = Offset(-halfL + 1f, halfW * 0.56f),
                    size = Size(len * 0.05f, wid * 0.26f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }

            if (isBraking) {
                // Brake glow halo
                for (side in listOf(-1f, 1f)) {
                    val ly = side * halfW * 0.68f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFFF2442).copy(alpha = 0.68f), Color.Transparent),
                            center = Offset(-halfL, ly),
                            radius = wid * 0.65f
                        ),
                        radius = wid * 0.65f,
                        center = Offset(-halfL, ly)
                    )
                }
            }

            if (isReversing) {
                drawCircle(Color.White, radius = pxPerMeter * 0.14f, center = Offset(-halfL, -halfW * 0.35f))
                drawCircle(Color.White, radius = pxPerMeter * 0.14f, center = Offset(-halfL, halfW * 0.35f))
            }

            // 9. Twin Nitro Exhaust Flames
            if (isNitroActive) {
                val flameLen = len * 0.42f
                for (side in listOf(-0.34f, 0.34f)) {
                    val ey = side * halfW
                    val flame = Path().apply {
                        moveTo(-halfL, ey - wid * 0.09f)
                        lineTo(-halfL - flameLen, ey)
                        lineTo(-halfL, ey + wid * 0.09f)
                        close()
                    }
                    drawPath(
                        path = flame,
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, Color(0xFF00E5FF), Color(0xFFFFFFFF)),
                            startX = -halfL - flameLen,
                            endX = -halfL
                        )
                    )
                }
            }
        }
    }

    fun DrawScope.drawTrafficVehicle(
        screenX: Float,
        screenY: Float,
        pxPerMeter: Float,
        v: TrafficVehicle,
        nightFactor: Float,
        simTimeSec: Float
    ) {
        val len = v.lengthMeters * pxPerMeter
        val wid = v.widthMeters * pxPerMeter
        val halfL = len * 0.5f
        val halfW = wid * 0.5f
        val deg = (v.heading * 180.0 / PI).toFloat()

        withTransform({
            translate(left = screenX, top = screenY)
            rotate(degrees = deg, pivot = Offset.Zero)
        }) {
            // Night headlights for AI traffic
            if (nightFactor > 0.25f) {
                val beamAlpha = (nightFactor * 0.34f).coerceIn(0f, 0.38f)
                val beamLen = len * 2.1f
                val cone = Path().apply {
                    moveTo(halfL, -halfW * 0.72f)
                    lineTo(halfL + beamLen, -wid * 1.1f)
                    lineTo(halfL + beamLen, wid * 1.1f)
                    lineTo(halfL, halfW * 0.72f)
                    close()
                }
                drawPath(
                    path = cone,
                    brush = Brush.horizontalGradient(
                        colors = listOf(Color(0xFFFFF7D6).copy(alpha = beamAlpha), Color.Transparent),
                        startX = halfL,
                        endX = halfL + beamLen
                    )
                )
            }

            // Ground shadow
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.38f),
                topLeft = Offset(-halfL - pxPerMeter * 0.14f, -halfW + pxPerMeter * 0.12f),
                size = Size(len + pxPerMeter * 0.22f, wid + pxPerMeter * 0.18f),
                cornerRadius = CornerRadius(wid * 0.24f, wid * 0.24f)
            )

            // Body
            drawRoundRect(
                color = v.bodyColor,
                topLeft = Offset(-halfL, -halfW),
                size = Size(len, wid),
                cornerRadius = CornerRadius(wid * 0.24f, wid * 0.24f)
            )

            // Police white doors/hood stripe
            if (v.type == TrafficVehicleType.POLICE) {
                drawRect(
                    color = Color(0xFFF1F5F9),
                    topLeft = Offset(-halfL * 0.42f, -halfW * 0.96f),
                    size = Size(len * 0.45f, wid * 0.96f)
                )
            }

            // Glass cabin
            val glassFront = if (v.type == TrafficVehicleType.VAN) halfL * 0.62f else halfL * 0.34f
            val glassRear = if (v.type == TrafficVehicleType.VAN) halfL * 0.22f else -halfL * 0.56f
            drawRoundRect(
                color = Color(0xFF0F172A),
                topLeft = Offset(glassRear, -halfW * 0.76f),
                size = Size((glassFront - glassRear).coerceAtLeast(2f), wid * 0.76f),
                cornerRadius = CornerRadius(wid * 0.14f, wid * 0.14f)
            )

            // Roof
            if (v.type != TrafficVehicleType.VAN) {
                drawRoundRect(
                    color = v.bodyColor.copy(alpha = 0.92f),
                    topLeft = Offset(-halfL * 0.34f, -halfW * 0.64f),
                    size = Size(len * 0.44f, wid * 0.64f),
                    cornerRadius = CornerRadius(wid * 0.10f, wid * 0.10f)
                )
            }

            // Taxi roof sign
            if (v.type == TrafficVehicleType.TAXI) {
                drawRoundRect(
                    color = Color(0xFFFEF08A),
                    topLeft = Offset(-len * 0.04f, -wid * 0.22f),
                    size = Size(len * 0.10f, wid * 0.44f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }

            // Police flashing red/blue lightbar
            if (v.type == TrafficVehicleType.POLICE) {
                val pulse = sin(simTimeSec * 14f) > 0f
                val leftColor = if (pulse) Color(0xFFFF2442) else Color(0xFF3B82F6)
                val rightColor = if (pulse) Color(0xFF3B82F6) else Color(0xFFFF2442)
                drawRect(leftColor, Offset(-len * 0.04f, -wid * 0.36f), Size(len * 0.08f, wid * 0.34f))
                drawRect(rightColor, Offset(-len * 0.04f, wid * 0.02f), Size(len * 0.08f, wid * 0.34f))
                if (nightFactor > 0.2f) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(leftColor.copy(alpha = 0.32f), Color.Transparent),
                            center = Offset(0f, -wid * 0.2f),
                            radius = wid * 1.4f
                        ),
                        radius = wid * 1.4f,
                        center = Offset(0f, -wid * 0.2f)
                    )
                }
            }

            // Brake lights
            val brakeAlpha = if (v.isBraking) 1f else if (nightFactor > 0.25f) 0.65f else 0.30f
            drawRect(
                color = Color(0xFFFF2442).copy(alpha = brakeAlpha),
                topLeft = Offset(-halfL, -halfW * 0.80f),
                size = Size(len * 0.05f, wid * 0.24f)
            )
            drawRect(
                color = Color(0xFFFF2442).copy(alpha = brakeAlpha),
                topLeft = Offset(-halfL, halfW * 0.56f),
                size = Size(len * 0.05f, wid * 0.24f)
            )
        }
    }

    private fun DrawScope.drawWheel(
        cx: Float,
        cy: Float,
        wLen: Float,
        wWid: Float,
        angleDeg: Float
    ) {
        withTransform({
            translate(left = cx, top = cy)
            rotate(degrees = angleDeg, pivot = Offset.Zero)
        }) {
            drawRoundRect(
                color = Color(0xFF0A0D12),
                topLeft = Offset(-wLen * 0.5f, -wWid * 0.5f),
                size = Size(wLen, wWid),
                cornerRadius = CornerRadius(wWid * 0.35f, wWid * 0.35f)
            )
        }
    }
}
