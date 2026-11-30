package com.example.game.sim

import com.example.data.CarSpec
import com.example.game.world.CityWorld
import kotlin.math.PI
import kotlin.math.abs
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
 * Realistic 2D rigid-body + 3D altitude flight + tire-slip + 6-speed gearbox driving physics engine.
 */
class DrivingPhysics {
    var x: Float = 0f
    var y: Float = CityWorld.LANE_INNER_OFFSET
    var altitudeMeters: Float = 0f        // height above ground (for SpaceX Roadster flight!)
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
    val particles = ArrayList<Particle>(140)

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

        val inPark = altitudeMeters < 0.3f && world.isInParkGrass(x, y)
        val rainGripMult = if (isRainy && altitudeMeters < 0.3f) 0.78f else 1.0f
        val surfaceGripMult = (if (inPark) 0.68f else 1.0f) * rainGripMult

        // SpaceX COPV Cold-Gas Flight Thrusters & Auto-Recharging Cylinders
        if (car.hasFlightThrusters) {
            val wantsFly = inputs.flyThruster && !thrusterCooldownLocked && thrusterGas > 0.01f
            isFlightThrusterActive = wantsFly
            if (wantsFly) {
                thrusterGas = max(0f, thrusterGas - dt * 0.21f)
                isThrusterRecharging = false
                if (thrusterGas <= 0.01f) {
                    thrusterCooldownLocked = true
                }
                // Upward cold-gas rocket lift up to 28m ceiling with smooth hover cap
                val maxCeiling = 28f
                val targetClimbAccel = if (altitudeMeters < maxCeiling) 21.5f else 9.81f
                verticalVelMs = (verticalVelMs + (targetClimbAccel - 9.81f) * dt).coerceAtMost(14.5f)
                if (altitudeMeters >= maxCeiling && verticalVelMs > 0f) {
                    verticalVelMs *= 0.7f
                }
                // Rear SpaceX cold-gas nozzle forward acceleration surge!
                val jetPush = if (inputs.brake > 0.2f) 0f else 24f
                vFwd += jetPush * dt
            } else {
                // High-voltage compressor automatically refills the COPV gas cylinders
                val rechargeRate = if (altitudeMeters < 0.25f) 0.23f else 0.11f
                if (thrusterGas < 1f) {
                    thrusterGas = min(1f, thrusterGas + dt * rechargeRate)
                    isThrusterRecharging = true
                } else {
                    isThrusterRecharging = false
                }
                if (thrusterCooldownLocked && thrusterGas >= 0.18f) {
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
            nitroCharge = max(0f, nitroCharge - dt * 0.34f)
        } else {
            val driftBonus = if (isDrifting) 0.18f else 0.075f
            nitroCharge = min(1f, nitroCharge + dt * driftBonus)
        }

        // Max speed in m/s
        val thrusterTopMult = if (isFlightThrusterActive) 1.12f else 1.0f
        val nitroTopMult = if (isNitroActive) 1.16f else 1.0f
        val offroadMult = if (inPark) car.offroadRetention else 1.0f
        val maxFwdMs = (car.maxSpeedKmh / 3.6f) * nitroTopMult * thrusterTopMult * offroadMult
        val maxRevMs = 22f // ~79 km/h max reverse

        // Smooth visual front wheel turn angle
        val targetWheelAngle = inputs.steer * 0.56f
        steerVisualAngle += (targetWheelAngle - steerVisualAngle) * min(1f, dt * 14f)

        // Longitudinal acceleration / braking / reversing
        isBraking = false
        isReversing = false

        val throttleForce = inputs.throttle * car.acceleration * (if (isNitroActive) 1.55f else 1.0f)
        // High-speed torque taper for realistic acceleration feel
        val speedRatio = (abs(vFwd) / maxFwdMs).coerceIn(0f, 1.2f)
        val torqueCurve = (1.15f - speedRatio * 0.72f).coerceIn(0.18f, 1.15f)

        val isAirborne = altitudeMeters > 0.35f
        val groundDriveMult = if (isAirborne) 0.25f else 1.0f

        if (inputs.throttle > 0.02f) {
            if (vFwd < -1.5f) {
                vFwd += car.brakeDecel * groundDriveMult * dt
                isBraking = true
            } else {
                vFwd += throttleForce * torqueCurve * groundDriveMult * dt
            }
        }

        if (inputs.brake > 0.02f) {
            if (vFwd > 1.2f) {
                vFwd = max(0f, vFwd - inputs.brake * car.brakeDecel * surfaceGripMult * dt)
                isBraking = true
            } else {
                // Engage reverse
                vFwd = max(-maxRevMs, vFwd - inputs.brake * car.acceleration * 0.52f * dt)
                isReversing = true
            }
        }

        if (inputs.handbrake) {
            isBraking = true
            val hbDrag = 10.5f * surfaceGripMult * dt
            if (vFwd > 0f) vFwd = max(0f, vFwd - hbDrag)
            else if (vFwd < 0f) vFwd = min(0f, vFwd + hbDrag)
        }

        // Aerodynamic drag + rolling resistance
        val rollingDrag = if (inPark) 3.8f else 0.9f
        val aeroDrag = 0.0022f * vFwd * abs(vFwd)
        if (abs(vFwd) > 0.05f) {
            val dragDelta = (rollingDrag + abs(aeroDrag)) * dt
            vFwd = if (vFwd > 0f) max(0f, vFwd - dragDelta) else min(0f, vFwd + dragDelta)
        } else if (inputs.throttle < 0.02f && inputs.brake < 0.02f) {
            vFwd = 0f
        }

        // Clamp top speed smoothly
        if (vFwd > maxFwdMs) {
            vFwd += (maxFwdMs - vFwd) * min(1f, dt * 4f)
        }

        // Steering & angular velocity (ground tires OR SpaceX cold-gas attitude thrusters + circular stick spin mid-air!)
        val absSpeed = abs(vFwd)
        val steerEffectiveness = when {
            isAirborne && car.hasFlightThrusters -> 0.90f
            absSpeed < 0.3f -> 0f
            absSpeed < 8f -> absSpeed / 8f
            else -> (1f / (1f + (absSpeed - 8f) * 0.0115f)).coerceAtLeast(0.42f)
        }
        val reverseDir = if (vFwd >= -0.2f || isAirborne) 1f else -1f
        val driftTurnBoost = if (inputs.handbrake && absSpeed > 8f && !isAirborne) 1.38f else 1.0f
        val airCircleSpin = if (isAirborne && car.hasFlightThrusters) {
            (inputs.stickSpin * 1.15f).coerceIn(-8.5f, 8.5f)
        } else 0f
        val targetAngVel = inputs.steer * car.turnRate * steerEffectiveness * driftTurnBoost * reverseDir + airCircleSpin
        angularVel += (targetAngVel - angularVel) * min(1f, dt * 11f)
        heading = normalizeAngle(heading + angularVel * dt)

        // Recompute local components after rotation (creates natural drift slip!)
        val newCos = cos(heading)
        val newSin = sin(heading)
        val preWorldVx = vFwd * cosH - vLat * sinH
        val preWorldVy = vFwd * sinH + vLat * cosH
        vFwd = preWorldVx * newCos + preWorldVy * newSin
        vLat = -preWorldVx * newSin + preWorldVy * newCos

        // Apply lateral tire grip (much lighter aerodynamic damping when airborne!)
        val lateralGrip = if (isAirborne) {
            1.65f
        } else {
            (if (inputs.handbrake) car.driftGrip else car.gripLateral) * surfaceGripMult
        }
        val highSpeedSlide = if (abs(vLat) > 6.5f) 0.72f else 1.0f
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
        val carRadius = car.widthMeters * 0.58f
        val hit = world.resolveBuildingCollision(x, y, carRadius, altitudeMeters)
        if (hit.hit) {
            x = hit.resolvedX
            y = hit.resolvedY
            val vn = vx * hit.normalX + vy * hit.normalY
            if (vn < 0f) {
                val impactSpeed = -vn
                vx -= (1.35f * vn) * hit.normalX
                vy -= (1.35f * vn) * hit.normalY
                vx *= 0.82f
                vy *= 0.82f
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

        // Integrate 3D altitude with gravity & solid landing on asphalt or building roofs
        val floorH = hit.floorHeight
        if (altitudeMeters > floorH || verticalVelMs > 0f || isFlightThrusterActive) {
            if (!isFlightThrusterActive) {
                verticalVelMs -= 9.81f * dt
            }
            altitudeMeters += verticalVelMs * dt
            if (altitudeMeters <= floorH) {
                if (verticalVelMs < -6.0f) {
                    impactIntensity = max(impactIntensity, ((-verticalVelMs - 5f) / 16f).coerceIn(0.18f, 0.75f))
                    spawnCollisionSparks(x, y, 0f, 1f, -verticalVelMs)
                }
                altitudeMeters = floorH
                verticalVelMs = 0f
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

        // 3D wheel rolling spin & realistic suspension pitch/roll weight transfer + SpaceX 3D aerial stunts!
        if (altitudeMeters <= floorH + 0.15f) {
            wheelSpinRad = (wheelSpinRad + (forwardSpeedMs / 0.38f) * dt) % (2.0 * PI).toFloat()
        } else {
            wheelSpinRad = (wheelSpinRad + (forwardSpeedMs / 0.90f) * dt) % (2.0 * PI).toFloat()
        }

        val airborneStunt = altitudeMeters > floorH + 0.45f && car.hasFlightThrusters
        if (airborneStunt) {
            // Stick Left/Right -> 360° Barrel Roll (бочка влево/вправо)!
            if (abs(inputs.steer) > 0.18f) {
                val targetRollRate = inputs.steer * 6.8f
                airRollVel += (targetRollRate - airRollVel) * min(1f, dt * 10f)
                bodyRollRad = normalizeAngle(bodyRollRad + airRollVel * dt)
            } else {
                airRollVel *= (1f - min(1f, dt * 7f))
                bodyRollRad = normalizeAngle(bodyRollRad)
                bodyRollRad += (0f - bodyRollRad) * min(1f, dt * 5.5f)
            }

            // Stick Forward/Back -> 360° Front Flip / Backflip (сальто вперёд/назад)!
            if (abs(inputs.stickY) > 0.18f) {
                val targetPitchRate = -inputs.stickY * 6.4f
                airPitchVel += (targetPitchRate - airPitchVel) * min(1f, dt * 10f)
                bodyPitchRad = normalizeAngle(bodyPitchRad + airPitchVel * dt)
            } else {
                airPitchVel *= (1f - min(1f, dt * 7f))
                bodyPitchRad = normalizeAngle(bodyPitchRad)
                val targetClimbTilt = (verticalVelMs * 0.022f).coerceIn(-0.22f, 0.24f)
                bodyPitchRad += (targetClimbTilt - bodyPitchRad) * min(1f, dt * 5.5f)
            }
        } else {
            airPitchVel = 0f
            airRollVel = 0f
            bodyPitchRad = normalizeAngle(bodyPitchRad)
            bodyRollRad = normalizeAngle(bodyRollRad)
            val targetPitch = when {
                isBraking && forwardSpeedMs > 2f -> -0.048f
                isNitroActive -> 0.042f
                inputs.throttle > 0.2f && forwardSpeedMs > 0f -> 0.024f * inputs.throttle
                else -> 0f
            }
            val targetRoll = (-angularVel * (speedMs / 35f).coerceIn(0f, 1.3f) * 0.036f - (lateralSpeedMs * 0.0045f))
                .coerceIn(-0.11f, 0.11f)
            bodyPitchRad += (targetPitch - bodyPitchRad) * min(1f, dt * 9.5f)
            bodyRollRad += (targetRoll - bodyRollRad) * min(1f, dt * 9.5f)
        }

        updateGearboxAndRpm(car, inputs.throttle, dt)
        updateDriftAndEffects(dt, car, newCos, newSin, inPark, inputs.handbrake, altitudeMeters > floorH + 0.2f)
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
                    else -> maxKmh * 1.12f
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
            val pointsDelta = (absLat * speedMs * 0.42f) * dt
            currentDriftPoints += pointsDelta
            driftMultiplier = (1f + currentDriftPoints / 450f).coerceAtMost(5.0f)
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
            s.alpha -= dt * 0.032f
            if (s.alpha <= 0.01f) skidIter.remove()
        }

        // Emit tire smoke, nitro flame, & SpaceX cold-gas vapor plumes
        particleAccum += dt
        if (particleAccum >= 0.025f) {
            particleAccum = 0f
            if (slipRatio > 0.30f) {
                spawnParticle(rlx, rly, altitudeMeters + 0.25f, -vx * 0.12f, -vy * 0.12f, 0.8f, 0.55f + slipRatio * 0.5f, 0.55f, ParticleKind.TIRE_SMOKE)
                spawnParticle(rrx, rry, altitudeMeters + 0.25f, -vx * 0.12f, -vy * 0.12f, 0.8f, 0.55f + slipRatio * 0.5f, 0.55f, ParticleKind.TIRE_SMOKE)
            }
            if (isNitroActive) {
                val ex = x - cosH * (car.lengthMeters * 0.52f)
                val ey = y - sinH * (car.lengthMeters * 0.52f)
                spawnParticle(ex, ey, altitudeMeters + 0.38f, -cosH * 14f, -sinH * 14f, 0f, 0.55f, 0.22f, ParticleKind.NITRO_FLAME)
            }
            if (isFlightThrusterActive) {
                val ex = x - cosH * (car.lengthMeters * 0.50f)
                val ey = y - sinH * (car.lengthMeters * 0.50f)
                // Rear supersonic cold-gas mist
                spawnParticle(ex, ey, altitudeMeters + 0.42f, -cosH * 18f, -sinH * 18f, -1.2f, 0.72f, 0.38f, ParticleKind.COLD_GAS)
                // Downward hover thruster vapor cloud
                spawnParticle(x, y, max(0.15f, altitudeMeters - 0.2f), vx * 0.25f, vy * 0.25f, -9.5f, 0.85f, 0.45f, ParticleKind.COLD_GAS)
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
                    p.radius += dt * (if (p.kind == ParticleKind.COLD_GAS) 3.4f else 2.6f)
                    p.vx *= 0.93f
                    p.vy *= 0.93f
                }
            }
            i--
        }
    }

    private fun spawnCollisionSparks(cx: Float, cy: Float, nx: Float, ny: Float, speed: Float) {
        val count = min(14, (speed * 0.6f).toInt().coerceAtLeast(5))
        for (i in 0 until count) {
            val spread = (i - count * 0.5f) * 0.28f
            val baseAngle = kotlin.math.atan2(ny, nx) + spread
            val spd = 6f + (i % 4) * 4.5f
            spawnParticle(
                cx, cy, altitudeMeters + 0.45f,
                cos(baseAngle) * spd, sin(baseAngle) * spd, 2.2f,
                0.28f, 0.28f + (i % 3) * 0.08f,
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
        if (particles.size >= 130) particles.removeAt(0)
        particles.add(Particle(x, y, alt, vx, vy, vz, radius, maxLife, maxLife, kind))
    }

    private fun normalizeAngle(a: Float): Float {
        var r = a
        val twoPi = (2.0 * PI).toFloat()
        while (r > PI) r -= twoPi
        while (r < -PI) r += twoPi
        return r
    }
}
