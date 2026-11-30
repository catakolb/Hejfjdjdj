package com.example.game.sim

import com.example.data.CarSpec
import com.example.game.world.CityWorld
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class DrivingInputs(
    val throttle: Float = 0f,       // 0..1
    val brake: Float = 0f,          // 0..1
    val steer: Float = 0f,          // -1 (left) .. +1 (right)
    val stickY: Float = 0f,         // -1 (backward/down) .. +1 (forward/up)
    val stickSpin: Float = 0f,      // circular stick rotation velocity (rad/s)
    val handbrake: Boolean = false,
    val nitro: Boolean = false,
    val flyThruster: Boolean = false
)

data class SkidMark(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    var alpha: Float
)

data class Particle(
    var x: Float,
    var y: Float,
    var alt: Float,
    var vx: Float,
    var vy: Float,
    var vz: Float,
    var radius: Float,
    var life: Float,
    var maxLife: Float,
    val kind: ParticleKind
)

enum class ParticleKind {
    TIRE_SMOKE,
    NITRO_FLAME,
    SPARK,
    COLD_GAS
}

/**
 * Realistic 2D rigid-body + 3D altitude flight + stunt ramp launch + tire-slip + 6-speed gearbox driving physics engine.
 */
class DrivingPhysics {
    var x: Float = 0f
    var y: Float = CityWorld.LANE_INNER_OFFSET
    var altitudeMeters: Float = 0f        // height above ground (for SpaceX Roadster flight & stunt ramps!)
    var verticalVelMs: Float = 0f
    var heading: Float = 0f               // radians, 0 = East (+X)
    var vx: Float = 0f
    var vy: Float = 0f
    var angularVel: Float = 0f
    var steerVisualAngle: Float = 0f      // front wheel angle for renderer
    var wheelSpinRad: Float = 0f          // cumulative 3D wheel rotation
    var bodyPitchRad: Float = 0f          // nose squat on accel / dive on brake / climb tilt / front flip
    var bodyRollRad: Float = 0f           // body lean during cornering & drift / barrel roll
    private var airPitchVel: Float = 0f
    private var airRollVel: Float = 0f

    var speedMs: Float = 0f
    var forwardSpeedMs: Float = 0f
    var lateralSpeedMs: Float = 0f
    var speedKmh: Float = 0f
    var rpm: Float = 900f
    var rpmFraction: Float = 0.08f
    var gear: Int = 1                     // -1 = R, 0 = N, 1..6
    var nitroCharge: Float = 1f           // 0..1
    var isNitroActive: Boolean = false
    var isBraking: Boolean = false
    var isReversing: Boolean = false

    // SpaceX COPV Cold-Gas Thrusters (Tesla Roadster SpaceX)
    var thrusterGas: Float = 1f           // 0..1 pressure remaining in COPV cylinders
    var isFlightThrusterActive: Boolean = false
    var isThrusterRecharging: Boolean = false
    private var thrusterCooldownLocked: Boolean = false

    // Drift telemetry
    var slipRatio: Float = 0f             // 0..1 tire screech / smoke intensity
    var isDrifting: Boolean = false
    var currentDriftPoints: Float = 0f
    var driftMultiplier: Float = 1f
    private var driftEndGraceSec: Float = 0f
    var completedDriftScore: Int = 0      // consumed once when a drift finishes

    // Camera shake & collision feedback
    var impactIntensity: Float = 0f
    var distanceTraveledMeters: Float = 0f

    // Visual effects pools (bounded circular-ish lists)
    val skidMarks = ArrayDeque<SkidMark>(260)
    val particles = ArrayList<Particle>(160)

    private var prevRearLeftX = Float.NaN
    private var prevRearLeftY = Float.NaN
    private var prevRearRightX = Float.NaN
    private var prevRearRightY = Float.NaN
    private var particleAccum = 0f

    fun resetAt(nx: Float, ny: Float, newHeading: Float = 0f) {
        x = nx
        y = ny
        altitudeMeters = 0f
        verticalVelMs = 0f
        heading = newHeading
        vx = 0f
        vy = 0f
        angularVel = 0f
        speedMs = 0f
        forwardSpeedMs = 0f
        lateralSpeedMs = 0f
        speedKmh = 0f
        rpm = 900f
        gear = 0
        bodyPitchRad = 0f
        bodyRollRad = 0f
        airPitchVel = 0f
        airRollVel = 0f
        thrusterGas = 1f
        isFlightThrusterActive = false
        isThrusterRecharging = false
        thrusterCooldownLocked = false
        currentDriftPoints = 0f
        driftMultiplier = 1f
        isDrifting = false
        prevRearLeftX = Float.NaN
        skidMarks.clear()
        particles.clear()
    }

    fun step(
        dt: Float,
        inputs: DrivingInputs,
        car: CarSpec,
        world: CityWorld,
        isRainy: Boolean
    ) {
        impactIntensity = 0f
        completedDriftScore = 0

        val cosH = cos(heading)
        val sinH = sin(heading)

        // Decompose world velocity into car local frame
        var vFwd = vx * cosH + vy * sinH
        var vLat = -vx * sinH + vy * cosH

        val inPark = altitudeMeters < 0.35f && world.isInParkGrass(x, y)
        val rainGripMult = if (isRainy && altitudeMeters < 0.35f) 0.80f else 1.0f
        val surfaceGripMult = (if (inPark) 0.72f else 1.0f) * rainGripMult

        // SpaceX COPV Cold-Gas Flight Thrusters & Auto-Recharging Cylinders
        if (car.hasFlightThrusters) {
            val wantsFly = inputs.flyThruster && !thrusterCooldownLocked && thrusterGas > 0.01f
            isFlightThrusterActive = wantsFly
            if (wantsFly) {
                // Generous COPV tank duration (~7.8 seconds continuous burn)
                thrusterGas = max(0f, thrusterGas - dt * 0.128f)
                isThrusterRecharging = false
                if (thrusterGas <= 0.01f) {
                    thrusterCooldownLocked = true
                }
                // Upward cold-gas rocket lift up to 46m ceiling with smooth hover cap
                val maxCeiling = 46f
                val targetClimbAccel = if (altitudeMeters < maxCeiling) 21.0f else 9.81f
                verticalVelMs = (verticalVelMs + (targetClimbAccel - 9.81f) * dt).coerceIn(-8.0f, 13.5f)
                if (altitudeMeters >= maxCeiling && verticalVelMs > 0f) {
                    verticalVelMs *= 0.72f
                }
                // Rear SpaceX cold-gas nozzle forward acceleration surge!
                val jetPush = if (inputs.brake > 0.2f) 0f else 23.5f
                vFwd += jetPush * dt
            } else {
                // High-voltage electric compressor automatically refills the COPV gas cylinders
                val rechargeRate = if (altitudeMeters < 0.30f) 0.30f else 0.16f
                if (thrusterGas < 1f) {
                    thrusterGas = min(1f, thrusterGas + dt * rechargeRate)
                    isThrusterRecharging = true
                } else {
                    isThrusterRecharging = false
                }
                if (thrusterCooldownLocked && thrusterGas >= 0.14f) {
                    thrusterCooldownLocked = false
                }
            }
        } else {
            isFlightThrusterActive = false
            isThrusterRecharging = false
            thrusterGas = 1f
            thrusterCooldownLocked = false
        }

        // Nitro boost logic
        isNitroActive = inputs.nitro && nitroCharge > 0.04f && (inputs.throttle > 0.1f || vFwd > 5f)
        if (isNitroActive) {
            nitroCharge = max(0f, nitroCharge - dt * 0.32f)
        } else {
            val driftBonus = if (isDrifting) 0.20f else 0.085f
            nitroCharge = min(1f, nitroCharge + dt * driftBonus)
        }

        // Max speed in m/s
        val thrusterTopMult = if (isFlightThrusterActive) 1.14f else 1.0f
        val nitroTopMult = if (isNitroActive) 1.16f else 1.0f
        val offroadMult = if (inPark) car.offroadRetention else 1.0f
        val maxFwdMs = (car.maxSpeedKmh / 3.6f) * nitroTopMult * thrusterTopMult * offroadMult
        val maxRevMs = 24f // ~86 km/h max reverse

        // Smooth visual front wheel turn angle
        val targetWheelAngle = inputs.steer * 0.56f
        steerVisualAngle += (targetWheelAngle - steerVisualAngle) * min(1f, dt * 15f)

        // Longitudinal acceleration / braking / reversing
        isBraking = false
        isReversing = false

        val throttleForce = inputs.throttle * car.acceleration * (if (isNitroActive) 1.55f else 1.0f)
        val speedRatio = (abs(vFwd) / maxFwdMs).coerceIn(0f, 1.2f)
        val torqueCurve = (1.18f - speedRatio * 0.70f).coerceIn(0.22f, 1.18f)

        val isAirborne = altitudeMeters > 0.42f
        val groundDriveMult = if (isAirborne) 0.42f else 1.0f

        if (inputs.throttle > 0.02f) {
            if (vFwd < -1.5f) {
                vFwd += car.brakeDecel * groundDriveMult * dt
                isBraking = true
            } else {
                vFwd += throttleForce * torqueCurve * groundDriveMult * dt
            }
        }

        // In flight, tilting the stick forward/backward gently vectors horizontal speed too
        if (isAirborne && car.hasFlightThrusters && abs(inputs.stickY) > 0.12f) {
            vFwd += inputs.stickY * 9.5f * dt
        }

        if (inputs.brake > 0.02f) {
            if (vFwd > 1.2f) {
                val airBrakeMult = if (isAirborne && car.hasFlightThrusters) 0.65f else surfaceGripMult
                vFwd = max(0f, vFwd - inputs.brake * car.brakeDecel * airBrakeMult * dt)
                isBraking = true
            } else if (!isAirborne) {
                // Engage reverse on ground
                vFwd = max(-maxRevMs, vFwd - inputs.brake * car.acceleration * 0.55f * dt)
                isReversing = true
            }
        }

        if (inputs.handbrake && !isAirborne) {
            isBraking = true
            val hbDrag = 10.5f * surfaceGripMult * dt
            if (vFwd > 0f) vFwd = max(0f, vFwd - hbDrag)
            else if (vFwd < 0f) vFwd = min(0f, vFwd + hbDrag)
        }

        // Aerodynamic drag + rolling resistance
        val rollingDrag = if (isAirborne) 0.45f else if (inPark) 3.4f else 0.85f
        val aeroDrag = 0.0020f * vFwd * abs(vFwd)
        if (abs(vFwd) > 0.05f) {
            val dragDelta = (rollingDrag + abs(aeroDrag)) * dt
            vFwd = if (vFwd > 0f) max(0f, vFwd - dragDelta) else min(0f, vFwd + dragDelta)
        } else if (inputs.throttle < 0.02f && inputs.brake < 0.02f) {
            vFwd = 0f
        }

        // Clamp top speed smoothly
        if (vFwd > maxFwdMs) {
            vFwd += (maxFwdMs - vFwd) * min(1f, dt * 4.5f)
        }

        // Steering & angular velocity:
        // - Smooth speed-sensitive ground steering so high-speed driving (400+ km/h) is super stable
        // - Gentle, controlled mid-air yaw turning + intentional circular stick swirl
        val absSpeed = abs(vFwd)
        val targetAngVel = if (isAirborne) {
            val airSteerTurn = inputs.steer * 1.15f
            val airCircleSpin = (inputs.stickSpin * 0.85f).coerceIn(-2.0f, 2.0f)
            airSteerTurn + airCircleSpin
        } else {
            val steerEffectiveness = when {
                absSpeed < 0.3f -> 0f
                absSpeed < 7.5f -> absSpeed / 7.5f
                else -> (1f / (1f + (absSpeed - 7.5f) * 0.0145f)).coerceAtLeast(0.34f)
            }
            val reverseDir = if (vFwd >= -0.2f) 1f else -1f
            val driftTurnBoost = if (inputs.handbrake && absSpeed > 8f) 1.32f else 1.0f
            inputs.steer * car.turnRate * steerEffectiveness * driftTurnBoost * reverseDir
        }
        val angSmooth = if (isAirborne) 6.5f else 10.5f
        angularVel += (targetAngVel - angularVel) * min(1f, dt * angSmooth)
        heading = normalizeAngle(heading + angularVel * dt)

        // Recompute local components after rotation (creates natural drift slip!)
        val newCos = cos(heading)
        val newSin = sin(heading)
        val preWorldVx = vFwd * cosH - vLat * sinH
        val preWorldVy = vFwd * sinH + vLat * cosH
        vFwd = preWorldVx * newCos + preWorldVy * newSin
        vLat = -preWorldVx * newSin + preWorldVy * newCos

        // Apply lateral tire grip (smooth aerodynamic glide when airborne)
        val lateralGrip = if (isAirborne) {
            2.35f
        } else {
            (if (inputs.handbrake) car.driftGrip else car.gripLateral) * surfaceGripMult
        }
        val highSpeedSlide = if (!isAirborne && abs(vLat) > 6.8f) 0.74f else 1.0f
        val damping = (lateralGrip * highSpeedSlide * dt).coerceIn(0f, 0.96f)
        vLat *= (1f - damping)
        if (abs(vLat) < 0.04f) vLat = 0f

        // Reconstruct world velocity
        vx = vFwd * newCos - vLat * newSin
        vy = vFwd * newSin + vLat * newCos

        // Integrate horizontal position
        val prevX = x
        val prevY = y
        x += vx * dt
        y += vy * dt

        // Resolve 3D building collisions & rooftop floor height
        val carRadius = car.widthMeters * 0.56f
        val hit = world.resolveBuildingCollision(x, y, carRadius, altitudeMeters)
        if (hit.hit) {
            x = hit.resolvedX
            y = hit.resolvedY
            val vn = vx * hit.normalX + vy * hit.normalY
            if (vn < 0f) {
                val impactSpeed = -vn
                vx -= (1.32f * vn) * hit.normalX
                vy -= (1.32f * vn) * hit.normalY
                vx *= 0.84f
                vy *= 0.84f
                if (impactSpeed > 4.5f) {
                    impactIntensity = (impactSpeed / 30f).coerceIn(0.2f, 1f)
                    spawnCollisionSparks(x - hit.normalX * carRadius, y - hit.normalY * carRadius, hit.normalX, hit.normalY, impactSpeed)
                    if (impactSpeed > 12f) {
                        currentDriftPoints = 0f
                        driftMultiplier = 1f
                        isDrifting = false
                    }
                }
            }
        }

        // Check 3D Stunt Launch Ramps!
        val ramp = world.sampleRampAt(x, y)
        var floorH = hit.floorHeight
        if (ramp.onRamp && ramp.rampHeight > floorH && altitudeMeters <= ramp.rampHeight + 0.9f) {
            floorH = ramp.rampHeight
            val rampFwdSpeed = vx * ramp.dirX + vy * ramp.dirY
            if (rampFwdSpeed > 3.5f) {
                val launchVy = (rampFwdSpeed * ramp.slopeRatio * 1.15f).coerceAtMost(22f)
                if (launchVy > verticalVelMs) {
                    verticalVelMs = launchVy
                }
            }
        }

        // Integrate 3D altitude with gravity & solid landing on asphalt, stunt ramps, or building roofs
        if (altitudeMeters > floorH || verticalVelMs > 0f || isFlightThrusterActive) {
            if (!isFlightThrusterActive) {
                // Slightly cushioned gravity for Tesla Roadster SpaceX aerodynamic body
                val grav = if (car.hasFlightThrusters) 8.4f else 9.81f
                verticalVelMs -= grav * dt
            }
            altitudeMeters += verticalVelMs * dt
            if (altitudeMeters <= floorH) {
                if (verticalVelMs < -6.5f) {
                    impactIntensity = max(impactIntensity, ((-verticalVelMs - 5.5f) / 18f).coerceIn(0.16f, 0.72f))
                    spawnCollisionSparks(x, y, 0f, 1f, -verticalVelMs)
                }
                altitudeMeters = floorH
                if (verticalVelMs < 0f) verticalVelMs = 0f
            }
        } else {
            altitudeMeters = floorH
            verticalVelMs = 0f
        }

        // Odometer
        val stepDist = sqrt((x - prevX) * (x - prevX) + (y - prevY) * (y - prevY))
        distanceTraveledMeters += stepDist

        // Telemetry
        forwardSpeedMs = vx * newCos + vy * newSin
        lateralSpeedMs = -vx * newSin + vy * newCos
        speedMs = sqrt(vx * vx + vy * vy)
        speedKmh = speedMs * 3.6f

        // 3D wheel rolling spin
        if (altitudeMeters <= floorH + 0.15f) {
            wheelSpinRad = (wheelSpinRad + (forwardSpeedMs / 0.38f) * dt) % (2.0 * PI).toFloat()
        } else {
            wheelSpinRad = (wheelSpinRad + (forwardSpeedMs / 0.85f) * dt) % (2.0 * PI).toFloat()
        }

        // Smooth, controlled 3D Mid-Air Stunt Physics (Barrel Rolls & Front/Back Flips)
        // + shortest-angle auto-stabilization (NO whip-back / snap bug!)
        val airborneStunt = altitudeMeters > floorH + 0.45f
        if (airborneStunt) {
            // Stick Left/Right -> Smooth 360° Barrel Roll (бочка влево/вправо)!
            if (abs(inputs.steer) > 0.10f) {
                // ~2.55 rad/s max (~0.4 revolutions/sec) so barrel rolls are smooth, controllable & majestic
                val targetRollRate = inputs.steer * 2.55f
                airRollVel += (targetRollRate - airRollVel) * min(1f, dt * 5.2f)
                bodyRollRad = normalizeAngle(bodyRollRad + airRollVel * dt)
            } else {
                airRollVel *= (1f - min(1f, dt * 6.0f))
                bodyRollRad = normalizeAngle(bodyRollRad + airRollVel * dt)
                if (abs(airRollVel) < 0.75f) {
                    val deltaRoll = shortestAngleDelta(bodyRollRad, 0f)
                    bodyRollRad = normalizeAngle(bodyRollRad + deltaRoll * min(1f, dt * 3.8f))
                }
            }

            // Stick Forward/Back -> Smooth 360° Front Flip / Backflip (сальто вперёд/назад)!
            if (abs(inputs.stickY) > 0.10f) {
                // ~2.35 rad/s max so front/back flips are smooth and easy to time
                val targetPitchRate = -inputs.stickY * 2.35f
                airPitchVel += (targetPitchRate - airPitchVel) * min(1f, dt * 5.2f)
                bodyPitchRad = normalizeAngle(bodyPitchRad + airPitchVel * dt)
            } else {
                airPitchVel *= (1f - min(1f, dt * 6.0f))
                bodyPitchRad = normalizeAngle(bodyPitchRad + airPitchVel * dt)
                if (abs(airPitchVel) < 0.75f) {
                    val targetClimbTilt = (verticalVelMs * 0.018f).coerceIn(-0.18f, 0.20f)
                    val deltaPitch = shortestAngleDelta(bodyPitchRad, targetClimbTilt)
                    bodyPitchRad = normalizeAngle(bodyPitchRad + deltaPitch * min(1f, dt * 3.8f))
                }
            }
        } else {
            airPitchVel = 0f
            airRollVel = 0f
            val rampPitch = if (ramp.onRamp) {
                val align = newCos * ramp.dirX + newSin * ramp.dirY
                atan2(ramp.slopeRatio * align, 1f).coerceIn(-0.32f, 0.35f)
            } else 0f

            val targetPitch = rampPitch + when {
                isBraking && forwardSpeedMs > 2f -> -0.045f
                isNitroActive || isFlightThrusterActive -> 0.042f
                inputs.throttle > 0.2f && forwardSpeedMs > 0f -> 0.022f * inputs.throttle
                else -> 0f
            }
            val targetRoll = (-angularVel * (speedMs / 36f).coerceIn(0f, 1.25f) * 0.034f - (lateralSpeedMs * 0.0042f))
                .coerceIn(-0.10f, 0.10f)

            bodyPitchRad = normalizeAngle(bodyPitchRad + shortestAngleDelta(bodyPitchRad, targetPitch) * min(1f, dt * 9.0f))
            bodyRollRad = normalizeAngle(bodyRollRad + shortestAngleDelta(bodyRollRad, targetRoll) * min(1f, dt * 9.0f))
        }

        updateGearboxAndRpm(car, inputs.throttle, dt)
        updateDriftAndEffects(dt, car, newCos, newSin, inPark, inputs.handbrake, altitudeMeters > floorH + 0.25f)
    }

    fun applyTrafficBump(nx: Float, ny: Float, relSpeed: Float) {
        vx += nx * relSpeed * 0.45f
        vy += ny * relSpeed * 0.45f
        if (relSpeed > 4f) {
            impactIntensity = max(impactIntensity, (relSpeed / 26f).coerceIn(0.18f, 0.9f))
            spawnCollisionSparks(x - nx * 1.1f, y - ny * 1.1f, nx, ny, relSpeed)
        }
    }

    private fun updateGearboxAndRpm(car: CarSpec, throttle: Float, dt: Float) {
        val kmh = speedKmh
        val maxKmh = car.maxSpeedKmh
        val targetGear = when {
            forwardSpeedMs < -0.6f -> -1
            kmh < 1.5f && throttle < 0.05f -> 0
            kmh < maxKmh * 0.20f -> 1
            kmh < maxKmh * 0.37f -> 2
            kmh < maxKmh * 0.55f -> 3
            kmh < maxKmh * 0.72f -> 4
            kmh < maxKmh * 0.88f -> 5
            else -> 6
        }
        gear = targetGear

        val targetRpm = when (gear) {
            0 -> 900f + throttle * 3600f
            -1 -> 1200f + (kmh / 70f).coerceIn(0f, 1f) * 5200f
            else -> {
                val bandMin = when (gear) {
                    1 -> 0f
                    2 -> maxKmh * 0.16f
                    3 -> maxKmh * 0.33f
                    4 -> maxKmh * 0.51f
                    5 -> maxKmh * 0.68f
                    else -> maxKmh * 0.84f
                }
                val bandMax = when (gear) {
                    1 -> maxKmh * 0.22f
                    2 -> maxKmh * 0.39f
                    3 -> maxKmh * 0.57f
                    4 -> maxKmh * 0.74f
                    5 -> maxKmh * 0.90f
                    else -> maxKmh * 1.14f
                }
                val frac = ((kmh - bandMin) / (bandMax - bandMin)).coerceIn(0f, 1f)
                1400f + frac * 6800f + throttle * 550f
            }
        }.coerceIn(850f, 8600f)

        rpm += (targetRpm - rpm) * min(1f, dt * 11f)
        rpmFraction = ((rpm - 850f) / (8600f - 850f)).coerceIn(0f, 1f)
    }

    private fun updateDriftAndEffects(
        dt: Float,
        car: CarSpec,
        cosH: Float,
        sinH: Float,
        inPark: Boolean,
        handbrake: Boolean,
        airborne: Boolean
    ) {
        val absLat = abs(lateralSpeedMs)
        val activeSlide = !airborne && speedKmh > 26f && (absLat > 4.2f || (handbrake && absLat > 2.2f))
        slipRatio = when {
            airborne -> 0f
            activeSlide -> ((absLat - 2.0f) / 14f).coerceIn(0.25f, 1f)
            isBraking && speedKmh > 45f && handbrake -> 0.65f
            else -> 0f
        }

        if (activeSlide) {
            isDrifting = true
            driftEndGraceSec = 0.75f
            val pointsDelta = (absLat * speedMs * 0.44f) * dt
            currentDriftPoints += pointsDelta
            driftMultiplier = (1f + currentDriftPoints / 420f).coerceAtMost(5.0f)
        } else if (isDrifting) {
            driftEndGraceSec -= dt
            if (driftEndGraceSec <= 0f) {
                val total = (currentDriftPoints * driftMultiplier).toInt()
                if (total >= 60) {
                    completedDriftScore = total
                }
                currentDriftPoints = 0f
                driftMultiplier = 1f
                isDrifting = false
            }
        }

        // Rear wheel positions in world space
        val rearOffset = -car.lengthMeters * 0.34f
        val trackHalf = car.widthMeters * 0.40f
        val rlx = x + cosH * rearOffset - sinH * trackHalf
        val rly = y + sinH * rearOffset + cosH * trackHalf
        val rrx = x + cosH * rearOffset + sinH * trackHalf
        val rry = y + sinH * rearOffset - cosH * trackHalf

        if (slipRatio > 0.22f && !inPark && !airborne) {
            if (!prevRearLeftX.isNaN()) {
                val segDistSq = (rlx - prevRearLeftX) * (rlx - prevRearLeftX) + (rly - prevRearLeftY) * (rly - prevRearLeftY)
                if (segDistSq in 0.08f..36f) {
                    addSkid(SkidMark(prevRearLeftX, prevRearLeftY, rlx, rly, (0.35f + slipRatio * 0.45f).coerceAtMost(0.78f)))
                    addSkid(SkidMark(prevRearRightX, prevRearRightY, rrx, rry, (0.35f + slipRatio * 0.45f).coerceAtMost(0.78f)))
                }
            }
            prevRearLeftX = rlx
            prevRearLeftY = rly
            prevRearRightX = rrx
            prevRearRightY = rry
        } else {
            prevRearLeftX = Float.NaN
        }

        // Fade skid marks gently
        val skidIter = skidMarks.iterator()
        while (skidIter.hasNext()) {
            val s = skidIter.next()
            s.alpha -= dt * 0.030f
            if (s.alpha <= 0.01f) skidIter.remove()
        }

        // Emit tire smoke, nitro flame, & SpaceX cold-gas vapor plumes
        particleAccum += dt
        if (particleAccum >= 0.022f) {
            particleAccum = 0f
            if (slipRatio > 0.28f) {
                spawnParticle(rlx, rly, altitudeMeters + 0.25f, -vx * 0.12f, -vy * 0.12f, 0.8f, 0.58f + slipRatio * 0.52f, 0.58f, ParticleKind.TIRE_SMOKE)
                spawnParticle(rrx, rry, altitudeMeters + 0.25f, -vx * 0.12f, -vy * 0.12f, 0.8f, 0.58f + slipRatio * 0.52f, 0.58f, ParticleKind.TIRE_SMOKE)
            }
            if (isNitroActive) {
                val ex = x - cosH * (car.lengthMeters * 0.52f)
                val ey = y - sinH * (car.lengthMeters * 0.52f)
                spawnParticle(ex, ey, altitudeMeters + 0.38f, -cosH * 15f, -sinH * 15f, 0f, 0.58f, 0.24f, ParticleKind.NITRO_FLAME)
            }
            if (isFlightThrusterActive) {
                val ex = x - cosH * (car.lengthMeters * 0.50f)
                val ey = y - sinH * (car.lengthMeters * 0.50f)
                // Twin rear supersonic cold-gas mist plumes
                spawnParticle(ex - sinH * 0.34f, ey + cosH * 0.34f, altitudeMeters + 0.42f, -cosH * 20f, -sinH * 20f, -1.0f, 0.76f, 0.42f, ParticleKind.COLD_GAS)
                spawnParticle(ex + sinH * 0.34f, ey - cosH * 0.34f, altitudeMeters + 0.42f, -cosH * 20f, -sinH * 20f, -1.0f, 0.76f, 0.42f, ParticleKind.COLD_GAS)
                // Downward hover thruster vapor cloud
                spawnParticle(x, y, max(0.15f, altitudeMeters - 0.2f), vx * 0.22f, vy * 0.22f, -10.5f, 0.92f, 0.48f, ParticleKind.COLD_GAS)
            }
        }

        // Step existing particles
        var i = particles.size - 1
        while (i >= 0) {
            val p = particles[i]
            p.life -= dt
            if (p.life <= 0f) {
                particles.removeAt(i)
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.alt = max(0.10f, p.alt + p.vz * dt)
                if (p.kind == ParticleKind.TIRE_SMOKE || p.kind == ParticleKind.COLD_GAS) {
                    p.radius += dt * (if (p.kind == ParticleKind.COLD_GAS) 3.8f else 2.8f)
                    p.vx *= 0.93f
                    p.vy *= 0.93f
                }
            }
            i--
        }
    }

    private fun spawnCollisionSparks(cx: Float, cy: Float, nx: Float, ny: Float, speed: Float) {
        val count = min(16, (speed * 0.65f).toInt().coerceAtLeast(6))
        for (i in 0 until count) {
            val spread = (i - count * 0.5f) * 0.28f
            val baseAngle = atan2(ny, nx) + spread
            val spd = 6.5f + (i % 4) * 4.8f
            spawnParticle(
                cx, cy, altitudeMeters + 0.45f,
                cos(baseAngle) * spd, sin(baseAngle) * spd, 2.4f,
                0.30f, 0.30f + (i % 3) * 0.08f,
                ParticleKind.SPARK
            )
        }
    }

    private fun addSkid(mark: SkidMark) {
        if (skidMarks.size >= 250) skidMarks.removeFirst()
        skidMarks.addLast(mark)
    }

    private fun spawnParticle(
        x: Float, y: Float, alt: Float, vx: Float, vy: Float, vz: Float,
        radius: Float, maxLife: Float, kind: ParticleKind
    ) {
        if (particles.size >= 150) particles.removeAt(0)
        particles.add(Particle(x, y, alt, vx, vy, vz, radius, maxLife, maxLife, kind))
    }

    private fun shortestAngleDelta(from: Float, to: Float): Float = normalizeAngle(to - from)

    private fun normalizeAngle(a: Float): Float {
        var r = a
        val twoPi = (2.0 * PI).toFloat()
        while (r > PI) r -= twoPi
        while (r < -PI) r += twoPi
        return r
    }
}
