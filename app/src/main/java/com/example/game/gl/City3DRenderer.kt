package com.example.game.gl

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import androidx.compose.ui.graphics.Color
import com.example.data.CarBodyStyle
import com.example.data.CarCatalog
import com.example.data.PaintFinish
import com.example.game.ActiveOverlay
import com.example.game.ActiveScreen
import com.example.game.CameraMode
import com.example.game.DrivingViewModel
import com.example.game.WeatherMode
import com.example.game.render.CityRenderer
import com.example.game.sim.ParticleKind
import com.example.game.sim.TrafficVehicle
import com.example.game.sim.TrafficVehicleType
import com.example.game.world.Building
import com.example.game.world.CityBlock
import com.example.game.world.CityWorld
import com.example.game.world.DistrictType
import com.example.game.world.HighwayArch
import com.example.game.world.RoofStyle
import com.example.game.world.StuntRamp
import com.example.game.world.TrafficLightPhase
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Hardware-accelerated OpenGL ES 2.0 3D Third-Person Open-World City Renderer.
 * Coordinates live 60fps simulation stepping, dynamic chase camera + 360° garage showroom orbit,
 * textured 3D buildings, working 3D traffic lights, detailed sculpted 3D cars with spinning wheels,
 * atmospheric sky dome, rain streaks, tire smoke, and GPS sky beacons.
 */
class City3DRenderer(
    private val viewModel: DrivingViewModel,
    private val gyroSteerProvider: () -> Float,
    private val onImpactHaptic: (Float) -> Unit,
    private val onAudioTelemetry: (rpm: Float, throttle: Float, slip: Float, nitro: Boolean, horn: Boolean, coldGas: Boolean) -> Unit
) : GLSurfaceView.Renderer {

    private lateinit var litShader: LitShaderProgram
    private lateinit var skyShader: SkyAndEffectShader
    private lateinit var textures: ProceduralTextures

    // Reusable 3D primitive & prop meshes
    private lateinit var unitQuad: GlMesh
    private lateinit var unitBox: GlMesh
    private lateinit var unitWallBox: GlMesh
    private lateinit var rampWedgeMesh: GlMesh
    private lateinit var shockRingMesh: GlMesh
    private lateinit var skyDome: GlMesh
    private lateinit var lampPostMesh: GlMesh
    private lateinit var treeTrunkMesh: GlMesh
    private lateinit var treeCrownMesh: GlMesh
    private lateinit var nitroFlameMesh: GlMesh
    private lateinit var headlightConeMesh: GlMesh
    private lateinit var wheelMeshes: DetailedWheelMeshes
    private lateinit var gpsBeamMesh: GlMesh

    private val playerCarModels = HashMap<CarBodyStyle, DetailedCarModel>()
    private val trafficCarModels = HashMap<TrafficVehicleType, DetailedCarModel>()

    // Reusable GL matrices (zero per-frame heap allocations!)
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val wheelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var viewportW = 1280
    private var viewportH = 720
    private var lastFrameNanos = 0L

    // Smooth 3D Chase Camera state
    private var camYaw = 0f
    private var camPosX = -7.5f
    private var camPosY = 2.8f
    private var camPosZ = 0f
    private var camLookX = 6f
    private var camLookY = 1.0f
    private var camLookZ = 0f
    private var currentFov = 60f
    private var garageOrbitAngle = 0.6f
    private var trafficWheelSpin = 0f
    private var cameraInitialized = false

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)
        GLES20.glClearColor(0.03f, 0.05f, 0.09f, 1f)

        litShader = LitShaderProgram()
        skyShader = SkyAndEffectShader()
        textures = ProceduralTextures()

        buildSharedMeshes()
        CarBodyStyle.entries.forEach { style ->
            playerCarModels[style] = CarMeshBuilder.buildPlayerCarModel(style)
        }
        TrafficVehicleType.entries.forEach { type ->
            trafficCarModels[type] = CarMeshBuilder.buildTrafficModel(type)
        }
        lastFrameNanos = System.nanoTime()
        cameraInitialized = false
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = (((now - lastFrameNanos) / 1_000_000_000.0).toFloat()).coerceIn(0.001f, 0.045f)
        lastFrameNanos = now

        val state = viewModel.uiState.value
        if (state.screen == ActiveScreen.DRIVING && state.overlay == ActiveOverlay.NONE) {
            // Update gyro steering if active
            viewModel.applyGyroSteerIfActive(gyroSteerProvider())
            val impact = viewModel.stepSimulation(dt, minOf(viewportW, viewportH).toFloat())
            if (impact > 0f) onImpactHaptic(impact)
            trafficWheelSpin += dt * 16f
        } else {
            // Drain any pending teleports/car resets even while overlay is open
            viewModel.drainPendingActions()
            if (state.overlay == ActiveOverlay.GARAGE) {
                garageOrbitAngle += dt * 0.42f
            }
        }

        val activeDriving = state.screen == ActiveScreen.DRIVING && state.overlay == ActiveOverlay.NONE
        onAudioTelemetry(
            if (activeDriving) viewModel.physics.rpm else 850f,
            if (activeDriving) viewModel.currentInputs.throttle else 0f,
            if (activeDriving) viewModel.physics.slipRatio else 0f,
            activeDriving && viewModel.physics.isNitroActive,
            activeDriving && viewModel.hornPressed,
            activeDriving && viewModel.physics.isFlightThrusterActive
        )

        val player = viewModel.physics
        val hour = viewModel.hourOfDay
        val nightFactor = CityRenderer.computeNightFactor(hour)
        val sunsetFactor = CityRenderer.computeSunsetFactor(hour)
        val weather = state.weatherMode
        val isRain = weather == WeatherMode.RAIN
        val isFog = weather == WeatherMode.FOG

        updateThirdPersonCamera(dt, state.cameraMode, state.overlay == ActiveOverlay.GARAGE)

        val aspect = viewportW.toFloat() / viewportH.toFloat()
        Matrix.perspectiveM(projMatrix, 0, currentFov, aspect, 0.35f, 340f)
        Matrix.setLookAtM(
            viewMatrix, 0,
            camPosX, camPosY, camPosZ,
            camLookX, camLookY, camLookZ,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        // Compute atmospheric lighting palette for current time of day & weather
        val fogR: Float; val fogG: Float; val fogB: Float
        val skyTopR: Float; val skyTopG: Float; val skyTopB: Float
        val sunR: Float; val sunG: Float; val sunB: Float
        val ambSkyR: Float; val ambSkyG: Float; val ambSkyB: Float

        when {
            isFog -> {
                fogR = lerpF(0.62f, 0.14f, nightFactor)
                fogG = lerpF(0.68f, 0.18f, nightFactor)
                fogB = lerpF(0.74f, 0.24f, nightFactor)
                skyTopR = fogR * 0.85f; skyTopG = fogG * 0.88f; skyTopB = fogB * 0.94f
                sunR = 0.45f * (1f - nightFactor) + 0.12f
                sunG = 0.48f * (1f - nightFactor) + 0.14f
                sunB = 0.52f * (1f - nightFactor) + 0.18f
                ambSkyR = 0.42f * (1f - nightFactor * 0.65f)
                ambSkyG = 0.46f * (1f - nightFactor * 0.62f)
                ambSkyB = 0.52f * (1f - nightFactor * 0.55f)
            }
            else -> {
                val dayFogR = lerpF(0.62f, 0.94f, sunsetFactor)
                val dayFogG = lerpF(0.80f, 0.48f, sunsetFactor)
                val dayFogB = lerpF(0.94f, 0.32f, sunsetFactor)
                fogR = lerpF(dayFogR, 0.055f, nightFactor) * (if (isRain) 0.72f else 1f)
                fogG = lerpF(dayFogG, 0.095f, nightFactor) * (if (isRain) 0.76f else 1f)
                fogB = lerpF(dayFogB, 0.175f, nightFactor) * (if (isRain) 0.82f else 1f)

                val dayTopR = lerpF(0.14f, 0.18f, sunsetFactor)
                val dayTopG = lerpF(0.42f, 0.16f, sunsetFactor)
                val dayTopB = lerpF(0.76f, 0.38f, sunsetFactor)
                skyTopR = lerpF(dayTopR, 0.015f, nightFactor)
                skyTopG = lerpF(dayTopG, 0.030f, nightFactor)
                skyTopB = lerpF(dayTopB, 0.075f, nightFactor)

                sunR = lerpF(lerpF(1.05f, 1.15f, sunsetFactor), 0.24f, nightFactor)
                sunG = lerpF(lerpF(0.98f, 0.62f, sunsetFactor), 0.32f, nightFactor)
                sunB = lerpF(lerpF(0.88f, 0.36f, sunsetFactor), 0.54f, nightFactor)

                ambSkyR = lerpF(lerpF(0.50f, 0.45f, sunsetFactor), 0.16f, nightFactor)
                ambSkyG = lerpF(lerpF(0.58f, 0.34f, sunsetFactor), 0.22f, nightFactor)
                ambSkyB = lerpF(lerpF(0.70f, 0.42f, sunsetFactor), 0.34f, nightFactor)
            }
        }

        val sunAngle = ((hour - 6f) / 12f * PI).toFloat()
        val sunX = cos(sunAngle) * 0.7f
        val sunY = (sin(sunAngle) * 0.75f).coerceAtLeast(0.28f)
        val sunZ = 0.45f
        val fogStart = when {
            isFog -> 26f
            isRain -> 68f
            else -> 98f
        }
        val fogEnd = when {
            isFog -> 115f
            isRain -> 215f
            else -> 285f
        }

        // PASS 1: 3D Atmospheric Sky Dome
        drawSkyDome(fogR, fogG, fogB, skyTopR, skyTopG, skyTopB)

        // Setup Lit PBR-style shader globals
        GLES20.glUseProgram(litShader.programId)
        GLES20.glUniform3f(litShader.uCameraPos, camPosX, camPosY, camPosZ)
        GLES20.glUniform3f(litShader.uSunDir, sunX, sunY, sunZ)
        GLES20.glUniform3f(litShader.uSunColor, sunR, sunG, sunB)
        GLES20.glUniform3f(litShader.uSkyAmbient, ambSkyR, ambSkyG, ambSkyB)
        GLES20.glUniform3f(litShader.uGroundAmbient, ambSkyR * 0.42f, ambSkyG * 0.42f, ambSkyB * 0.46f)
        GLES20.glUniform3f(litShader.uFogColor, fogR, fogG, fogB)
        GLES20.glUniform1f(litShader.uFogStart, fogStart)
        GLES20.glUniform1f(litShader.uFogEnd, fogEnd)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(litShader.uTexture, 0)

        // Determine visible city blocks around camera & player
        val world = viewModel.world
        val camForwardX = cos(camYaw)
        val camForwardZ = sin(camYaw)
        val radiusBlocks = 2
        val centerBx = world.blockCoord(camPosX + camForwardX * 70f)
        val centerBy = world.blockCoord(camPosZ + camForwardZ * 70f)
        val minBx = centerBx - radiusBlocks
        val maxBx = centerBx + radiusBlocks
        val minBy = centerBy - radiusBlocks
        val maxBy = centerBy + radiusBlocks

        // PASS 2: 3D Road Grid, Intersections, Sidewalks, Parks, Skyscrapers, Streetlamps, Traffic Lights & Trees
        drawRoadsAndIntersections(minBx, maxBx + 1, minBy, maxBy + 1, isRain, nightFactor, viewModel.simTimeSec)

        for (by in minBy..maxBy) {
            for (bx in minBx..maxBx) {
                val block = world.getBlock(bx, by)
                drawCityBlock3D(block, nightFactor, isRain)
            }
        }

        // PASS 3: Detailed 3D Traffic Vehicles
        val trafficHeadlights = nightFactor > 0.25f || isRain || isFog
        val trafficList = viewModel.traffic.vehicles
        for (i in trafficList.indices) {
            val tv = trafficList[i]
            val dx = tv.x - camPosX
            val dz = tv.y - camPosZ
            if (dx * dx + dz * dz < 230f * 230f) {
                drawTrafficCar3D(tv, trafficHeadlights, viewModel.simTimeSec)
            }
        }

        // PASS 4: Detailed Sculpted 3D Player Car!
        val carSpec = state.selectedCar
        val paint = CarCatalog.paintAt(state.paintIndex)
        drawPlayerCar3D(
            carStyle = carSpec.bodyStyle,
            paint = paint,
            headlightsOn = state.headlightsOn || nightFactor > 0.35f
        )

        // PASS 5: Transparent 3D Effects (Contact shadows, Skid marks, Headlight cones, Nitro flames, Smoke, Sparks, Rain, GPS Beam)
        drawTransparentEffects(
            nightFactor = nightFactor,
            headlightsOn = state.headlightsOn || nightFactor > 0.35f,
            isRain = isRain,
            waypoint = state.waypoint
        )
    }

    private fun updateThirdPersonCamera(dt: Float, mode: CameraMode, isGarage: Boolean) {
        val p = viewModel.physics
        if (!cameraInitialized) {
            camYaw = p.heading
            cameraInitialized = true
        }

        if (isGarage) {
            // Smooth 360° low-angle showroom orbit around the player's actual 3D car!
            val orbitDist = 6.2f
            val orbitHeight = 1.65f
            val angle = p.heading + garageOrbitAngle
            val targetX = p.x + cos(angle) * orbitDist
            val targetZ = p.y + sin(angle) * orbitDist
            // Offset look target slightly to right of camera so car sits cleanly on left half of landscape screen
            val rightX = -sin(angle)
            val rightZ = cos(angle)
            val lookX = p.x + rightX * 1.15f
            val lookZ = p.y + rightZ * 1.15f

            val lerp = min(1f, dt * 6f)
            camPosX += (targetX - camPosX) * lerp
            camPosY += (orbitHeight - camPosY) * lerp
            camPosZ += (targetZ - camPosZ) * lerp
            camLookX += (lookX - camLookX) * lerp
            camLookY += (0.85f - camLookY) * lerp
            camLookZ += (lookZ - camLookZ) * lerp
            currentFov += (48f - currentFov) * lerp
            return
        }

        // Smooth drift-trailing yaw: camera follows heading with spring lag so drifting looks cinematic!
        val twoPi = (2.0 * PI).toFloat()
        var yawDiff = p.heading - camYaw
        while (yawDiff > PI) yawDiff -= twoPi
        while (yawDiff < -PI) yawDiff += twoPi
        val yawSpeed = if (p.isDrifting) 3.8f else 6.8f
        camYaw += yawDiff * min(1f, dt * yawSpeed)

        val speedNorm = (p.speedKmh / 280f).coerceIn(0f, 1f)
        val (baseDist, baseHeight, lookHeight, baseFov) = when (mode) {
            CameraMode.DYNAMIC -> floatArrayOf(7.2f + speedNorm * 1.1f, 2.55f + speedNorm * 0.25f, 1.15f, 58f + speedNorm * 15f)
            CameraMode.CLOSE -> floatArrayOf(4.6f + speedNorm * 0.5f, 1.85f, 1.05f, 62f + speedNorm * 14f)
            CameraMode.WIDE -> floatArrayOf(11.6f + speedNorm * 1.4f, 5.10f, 1.10f, 55f + speedNorm * 12f)
        }
        val nitroFovBoost = when {
            p.isFlightThrusterActive -> 7.5f
            p.isNitroActive -> 6.5f
            else -> 0f
        }
        currentFov += ((baseFov + nitroFovBoost) - currentFov) * min(1f, dt * 5f)

        val shake = viewModel.camera.shakeMag
        val shakeOffX = if (shake > 0.01f) sin(viewModel.simTimeSec * 72f) * shake * 0.25f else 0f
        val shakeOffY = if (shake > 0.01f) cos(viewModel.simTimeSec * 61f) * shake * 0.18f else 0f

        val flyPullback = min(p.altitudeMeters * 0.14f, 3.2f)
        val flyLift = min(p.altitudeMeters * 0.06f, 1.4f)
        val targetCamX = p.x - cos(camYaw) * (baseDist + flyPullback) + shakeOffX
        val targetCamZ = p.y - sin(camYaw) * (baseDist + flyPullback)
        val targetCamY = baseHeight + p.altitudeMeters + flyLift + shakeOffY

        val targetLookX = p.x + cos(p.heading) * 7.5f
        val targetLookZ = p.y + sin(p.heading) * 7.5f
        val targetLookY = lookHeight + p.altitudeMeters * 0.94f

        val follow = min(1f, dt * 11f)
        camPosX += (targetCamX - camPosX) * follow
        camPosY += (targetCamY - camPosY) * follow
        camPosZ += (targetCamZ - camPosZ) * follow
        camLookX += (targetLookX - camLookX) * follow
        camLookY += (targetLookY - camLookY) * follow
        camLookZ += (targetLookZ - camLookZ) * follow
    }

    private fun drawSkyDome(
        botR: Float, botG: Float, botB: Float,
        topR: Float, topG: Float, topB: Float
    ) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthMask(false)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        GLES20.glUseProgram(skyShader.programId)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, camPosX, camPosY - 12f, camPosZ)
        Matrix.scaleM(modelMatrix, 0, 290f, 160f, 290f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(skyShader.uColorBottom, botR, botG, botB, 1f)
        GLES20.glUniform4f(skyShader.uColorTop, topR, topG, topB, 1f)
        GLES20.glUniform1f(skyShader.uUseTexture, 0f)
        skyDome.drawUnlit(skyShader)

        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glDepthMask(true)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
    }

    private fun drawRoadsAndIntersections(
        minBx: Int, maxBx: Int,
        minBy: Int, maxBy: Int,
        isRain: Boolean,
        nightFactor: Float,
        simTimeSec: Float
    ) {
        val roadSpec = if (isRain) 0.72f else 0.14f
        val roadShine = if (isRain) 42f else 12f
        val roadTint = if (isRain) 0.76f else 1.0f
        val segLen = CityWorld.BLOCK_SIZE - CityWorld.ROAD_WIDTH

        // Straight road segments
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.roadStraight)
        setMaterial(roadTint, roadTint, roadTint, 1f, 0f, 0f, 0f, roadSpec, roadShine, useTex = true, uvX = 1f, uvY = 3.5f)

        // Vertical avenues (along Z at x = ix * BLOCK_SIZE)
        for (ix in minBx..maxBx) {
            val rx = ix * CityWorld.BLOCK_SIZE
            for (iy in minBy until maxBy) {
                val rz = iy * CityWorld.BLOCK_SIZE + CityWorld.BLOCK_SIZE * 0.5f
                drawTransformedMesh(unitQuad, rx, 0f, rz, CityWorld.ROAD_WIDTH, 1f, segLen, 0f)
            }
        }

        // Horizontal avenues (along X at z = iy * BLOCK_SIZE, rotated 90 deg)
        for (iy in minBy..maxBy) {
            val rz = iy * CityWorld.BLOCK_SIZE
            for (ix in minBx until maxBx) {
                val rx = ix * CityWorld.BLOCK_SIZE + CityWorld.BLOCK_SIZE * 0.5f
                drawTransformedMesh(unitQuad, rx, 0f, rz, CityWorld.ROAD_WIDTH, 1f, segLen, 90f)
            }
        }

        // Intersections with zebra crosswalks
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.intersection)
        setMaterial(roadTint, roadTint, roadTint, 1f, 0f, 0f, 0f, roadSpec, roadShine, useTex = true, uvX = 1f, uvY = 1f)
        for (iy in minBy..maxBy) {
            val rz = iy * CityWorld.BLOCK_SIZE
            for (ix in minBx..maxBx) {
                val rx = ix * CityWorld.BLOCK_SIZE
                drawTransformedMesh(unitQuad, rx, 0.005f, rz, CityWorld.ROAD_WIDTH, 1f, CityWorld.ROAD_WIDTH, 0f)
            }
        }

        // 3D Traffic Light Poles & Live Glowing Signal Heads at nearby intersections
        val half = CityWorld.ROAD_HALF + 1.3f
        for (iy in minBy..maxBy) {
            val rz = iy * CityWorld.BLOCK_SIZE
            for (ix in minBx..maxBx) {
                val rx = ix * CityWorld.BLOCK_SIZE
                val dx = rx - camPosX
                val dz = rz - camPosZ
                if (dx * dx + dz * dz > 165f * 165f) continue

                val phase = viewModel.world.trafficLightPhase(ix, iy, simTimeSec)
                val nsCol = when (phase) {
                    TrafficLightPhase.NS_GREEN -> floatArrayOf(0.05f, 1.0f, 0.45f)
                    TrafficLightPhase.NS_AMBER -> floatArrayOf(1.0f, 0.78f, 0.05f)
                    else -> floatArrayOf(1.0f, 0.14f, 0.24f)
                }
                val ewCol = when (phase) {
                    TrafficLightPhase.EW_GREEN -> floatArrayOf(0.05f, 1.0f, 0.45f)
                    TrafficLightPhase.EW_AMBER -> floatArrayOf(1.0f, 0.78f, 0.05f)
                    else -> floatArrayOf(1.0f, 0.14f, 0.24f)
                }

                // Draw 2 diagonal gantry corners per intersection for crisp silhouette & fast batching
                drawTrafficLightPole(rx + half, rz - half, nsCol, nightFactor)
                drawTrafficLightPole(rx - half, rz + half, ewCol, nightFactor)
            }
        }
    }

    private fun drawTrafficLightPole(wx: Float, wz: Float, signalRgb: FloatArray, nightFactor: Float) {
        // Dark steel pole
        setMaterial(0.18f, 0.21f, 0.26f, 1f, 0f, 0f, 0f, 0.35f, 20f, useTex = false)
        drawTransformedMesh(unitBox, wx, 2.9f, wz, 0.24f, 5.8f, 0.24f, 0f)
        // Signal box housing
        drawTransformedMesh(unitBox, wx, 5.6f, wz, 0.56f, 1.15f, 0.56f, 0f)
        // Bright glowing 3D signal lamp
        val boost = 0.85f + nightFactor * 0.45f
        setMaterial(
            signalRgb[0], signalRgb[1], signalRgb[2], 1f,
            signalRgb[0] * boost, signalRgb[1] * boost, signalRgb[2] * boost,
            0.2f, 8f, useTex = false
        )
        drawTransformedMesh(unitBox, wx, 5.6f, wz, 0.64f, 0.46f, 0.64f, 0f)
    }

    private fun drawCityBlock3D(block: CityBlock, nightFactor: Float, isRain: Boolean) {
        val blockLeft = block.bx * CityWorld.BLOCK_SIZE + CityWorld.ROAD_HALF
        val blockTop = block.by * CityWorld.BLOCK_SIZE + CityWorld.ROAD_HALF
        val islandSize = CityWorld.BLOCK_SIZE - CityWorld.ROAD_WIDTH
        val centerX = blockLeft + islandSize * 0.5f
        val centerZ = blockTop + islandSize * 0.5f

        // 1. Raised 3D Concrete Sidewalk Island
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.sidewalk)
        setMaterial(0.86f, 0.88f, 0.92f, 1f, 0f, 0f, 0f, if (isRain) 0.38f else 0.08f, 18f, useTex = true, uvX = 12f, uvY = 12f)
        drawTransformedMesh(unitBox, centerX, 0.11f, centerZ, islandSize, 0.22f, islandSize, 0f)

        // 2. Park Grass & Reflective Waterfront Pond
        val innerSize = islandSize - CityWorld.SIDEWALK_WIDTH * 2f
        if (block.isPark) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.grass)
            setMaterial(0.95f, 1.0f, 0.95f, 1f, 0f, 0f, 0f, 0.05f, 8f, useTex = true, uvX = 8f, uvY = 8f)
            drawTransformedMesh(unitQuad, centerX, 0.23f, centerZ, innerSize, 1f, innerSize, 0f)

            block.waterPool?.let { pool ->
                val pw = pool.right - pool.left
                val pd = pool.bottom - pool.top
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.water)
                setMaterial(0.9f, 0.96f, 1.0f, 1f, 0f, 0.04f, 0.08f, 0.85f, 48f, useTex = true, uvX = 4f, uvY = 4f)
                drawTransformedMesh(unitQuad, (pool.left + pool.right) * 0.5f, 0.245f, (pool.top + pool.bottom) * 0.5f, pw, 1f, pd, 0f)
            }
        }

        // 3. Detailed 3D Skyscrapers & Urban Buildings
        val facadeTex = when (block.district) {
            DistrictType.DOWNTOWN, DistrictType.HIGHWAY -> textures.facadeGlass
            DistrictType.MIDTOWN -> textures.facadeBrick
            DistrictType.INDUSTRIAL -> textures.facadeIndustrial
            DistrictType.PARK_WATERFRONT -> textures.facadeGlass
        }
        val winGlow = (0.12f + nightFactor * 0.95f).coerceIn(0.1f, 1.05f)

        for (i in block.buildings.indices) {
            val b = block.buildings[i]
            drawBuilding3D(b, facadeTex, winGlow, nightFactor)
        }

        // 3b. 3D Stunt Launch Ramps & Overhead Grand Expressway Gantry Arches
        val bdx = centerX - camPosX
        val bdz = centerZ - camPosZ
        if (bdx * bdx + bdz * bdz < 235f * 235f) {
            for (i in block.stuntRamps.indices) {
                drawStuntRamp3D(block.stuntRamps[i], nightFactor)
            }
            for (i in block.highwayArches.indices) {
                drawHighwayArch3D(block.highwayArches[i], nightFactor)
            }
        }

        // 4. 3D Layered Trees (only within 180m for crisp performance)
        if (bdx * bdx + bdz * bdz < 195f * 195f) {
            for (i in block.trees.indices) {
                val t = block.trees[i]
                setMaterial(0.32f, 0.22f, 0.14f, 1f, 0f, 0f, 0f, 0.05f, 6f, useTex = false)
                drawTransformedMesh(treeTrunkMesh, t.x, 0.22f, t.y, t.radius * 0.24f, t.heightMeters * 0.45f, t.radius * 0.24f, 0f)

                val gShade = when (t.shadeVariant) {
                    0 -> floatArrayOf(0.12f, 0.42f, 0.20f)
                    1 -> floatArrayOf(0.10f, 0.36f, 0.17f)
                    else -> floatArrayOf(0.15f, 0.48f, 0.24f)
                }
                setMaterial(gShade[0], gShade[1], gShade[2], 1f, 0f, 0f, 0f, 0.08f, 8f, useTex = false)
                drawTransformedMesh(treeCrownMesh, t.x, 0.22f + t.heightMeters * 0.32f, t.y, t.radius * 1.15f, t.heightMeters * 0.56f, t.radius * 1.15f, 0f)
                drawTransformedMesh(treeCrownMesh, t.x, 0.22f + t.heightMeters * 0.62f, t.y, t.radius * 0.80f, t.heightMeters * 0.42f, t.radius * 0.80f, 0f)
            }

            // 5. 3D Streetlamp Posts along sidewalks
            for (i in block.lamps.indices) {
                val lamp = block.lamps[i]
                val ldx = lamp.x - camPosX
                val ldz = lamp.y - camPosZ
                if (ldx * ldx + ldz * ldz > 140f * 140f) continue

                setMaterial(0.24f, 0.28f, 0.34f, 1f, 0f, 0f, 0f, 0.4f, 24f, useTex = false)
                drawTransformedMesh(lampPostMesh, lamp.x, 0.22f, lamp.y, 1f, 1f, 1f, 0f)

                val lEm = 0.20f + nightFactor * 1.15f
                val lr = if (lamp.warm) 1.0f else 0.72f
                val lg = if (lamp.warm) 0.78f else 0.94f
                val lb = if (lamp.warm) 0.40f else 1.0f
                setMaterial(lr, lg, lb, 1f, lr * lEm, lg * lEm, lb * lEm, 0.2f, 8f, useTex = false)
                drawTransformedMesh(unitBox, lamp.x, 6.45f, lamp.y, 0.65f, 0.22f, 0.65f, 0f)
            }
        }
    }

    private fun drawStuntRamp3D(r: StuntRamp, nightFactor: Float) {
        // Metallic titanium/carbon ramp body
        setMaterial(0.20f, 0.25f, 0.32f, 1f, 0f, 0f, 0f, 0.65f, 36f, useTex = false)
        drawTransformedMesh(rampWedgeMesh, r.centerX, 0.02f, r.centerY, r.length, r.height, r.width, r.yawDeg)

        // Glowing neon side guide rails & top launch lip beacon
        val glow = 0.65f + nightFactor * 0.85f
        val cr = r.accentColor.red
        val cg = r.accentColor.green
        val cb = r.accentColor.blue
        setMaterial(cr, cg, cb, 1f, cr * glow, cg * glow, cb * glow, 0.5f, 24f, useTex = false)
        val lipX = r.centerX + r.dirX * (r.length * 0.46f)
        val lipZ = r.centerY + r.dirY * (r.length * 0.46f)
        drawTransformedMesh(unitBox, lipX, r.height - 0.08f, lipZ, 0.65f, 0.22f, r.width + 0.18f, r.yawDeg)
    }

    private fun drawHighwayArch3D(arch: HighwayArch, nightFactor: Float) {
        val halfSpan = arch.spanWidth * 0.5f
        val rad = (arch.rotYDeg * PI / 180.0).toFloat()
        val sideX = -sin(rad)
        val sideZ = cos(rad)

        // Twin steel support columns on either side of the highway
        setMaterial(0.18f, 0.22f, 0.28f, 1f, 0f, 0f, 0f, 0.55f, 32f, useTex = false)
        for (side in floatArrayOf(-1f, 1f)) {
            val px = arch.x + sideX * (halfSpan * side)
            val pz = arch.y + sideZ * (halfSpan * side)
            drawTransformedMesh(unitBox, px, arch.height * 0.5f, pz, 0.85f, arch.height, 0.85f, arch.rotYDeg)
        }
        // Overhead structural gantry cross-beam
        drawTransformedMesh(unitBox, arch.x, arch.height, arch.y, 1.15f, 1.10f, arch.spanWidth + 1.0f, arch.rotYDeg)

        // Glowing neon highway directional sign board & overhead cyber strip
        val glow = 0.65f + nightFactor * 0.95f
        val nr = arch.neonColor.red
        val ng = arch.neonColor.green
        val nb = arch.neonColor.blue
        setMaterial(nr, ng, nb, 1f, nr * glow, ng * glow, nb * glow, 0.4f, 20f, useTex = false)
        drawTransformedMesh(unitBox, arch.x, arch.height + 0.15f, arch.y, 1.32f, 0.55f, arch.spanWidth * 0.68f, arch.rotYDeg)
    }

    private fun drawBuilding3D(b: Building, facadeTex: Int, winGlow: Float, nightFactor: Float) {
        val cx = b.centerX
        val cz = b.centerY
        val w = b.width
        val d = b.depth
        val h = b.heightMeters

        // Building textured side walls with glowing windows at night
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, facadeTex)
        val uvX = (w / 14f).coerceAtLeast(1f)
        val uvY = (h / 18f).coerceAtLeast(1f)
        GLES20.glUniform1f(litShader.uNightWindowGlow, winGlow)
        setMaterial(
            0.78f + b.baseColor.red * 0.35f,
            0.78f + b.baseColor.green * 0.35f,
            0.78f + b.baseColor.blue * 0.35f,
            1f, 0f, 0f, 0f,
            spec = 0.34f, shine = 28f, useTex = true, uvX = uvX, uvY = uvY
        )
        drawTransformedMesh(unitWallBox, cx, 0.22f + h * 0.5f, cz, w, h, d, 0f)
        GLES20.glUniform1f(litShader.uNightWindowGlow, 0f)

        // Rooftop slab
        setMaterial(b.roofColor.red, b.roofColor.green, b.roofColor.blue, 1f, 0f, 0f, 0f, 0.14f, 12f, useTex = false)
        drawTransformedMesh(unitBox, cx, 0.22f + h + 0.35f, cz, w + 0.3f, 0.7f, d + 0.3f, 0f)

        if (b.roofStyle == RoofStyle.HELIPAD) {
            // Flat illuminated 3D Rooftop Helipad ('H') for landing the flying Tesla Roadster SpaceX!
            val padY = 0.22f + h + 0.74f
            val padSize = min(w, d) * 0.58f
            val hGlow = 0.55f + nightFactor * 0.85f
            setMaterial(0.98f, 0.80f, 0.08f, 1f, 0.95f * hGlow, 0.75f * hGlow, 0.05f * hGlow, 0.3f, 16f, useTex = false)
            // Left, Right & Center 'H' bars on roof
            drawTransformedMesh(unitBox, cx - padSize * 0.28f, padY, cz, 0.45f, 0.08f, padSize * 0.62f, 0f)
            drawTransformedMesh(unitBox, cx + padSize * 0.28f, padY, cz, 0.45f, 0.08f, padSize * 0.62f, 0f)
            drawTransformedMesh(unitBox, cx, padY, cz, padSize * 0.56f, 0.08f, 0.45f, 0f)
        } else if (h > 22f) {
            drawTransformedMesh(unitBox, cx, 0.22f + h + 2.0f, cz, w * 0.42f, 2.8f, d * 0.42f, 0f)
        }

        // Downtown Neon Crown Trim glowing brightly at night
        b.neonAccent?.let { neon ->
            val glow = 0.45f + nightFactor * 0.95f
            setMaterial(neon.red, neon.green, neon.blue, 1f, neon.red * glow, neon.green * glow, neon.blue * glow, 0.4f, 16f, useTex = false)
            drawTransformedMesh(unitBox, cx, 0.22f + h + 0.72f, cz, w + 0.46f, 0.34f, d + 0.46f, 0f)
        }
    }

    private fun drawPlayerCar3D(
        carStyle: CarBodyStyle,
        paint: PaintFinish,
        headlightsOn: Boolean
    ) {
        val p = viewModel.physics
        val model = playerCarModels[carStyle] ?: return
        val yawDeg = -(p.heading * 180.0 / PI).toFloat()
        val pitchDeg = (p.bodyPitchRad * 180.0 / PI).toFloat()
        val rollDeg = (p.bodyRollRad * 180.0 / PI).toFloat()

        // Base car world transform with realistic suspension pitch, cornering roll, and 3D flight altitude!
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, p.x, p.altitudeMeters + 0.02f, p.y)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, pitchDeg, 0f, 0f, 1f)
        Matrix.rotateM(modelMatrix, 0, rollDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        uploadCurrentModelMatrix()

        // 1. Metallic clearcoat body paint
        setMaterial(
            paint.primaryColor.red, paint.primaryColor.green, paint.primaryColor.blue, 1f,
            0f, 0f, 0f, spec = 0.95f, shine = 68f, useTex = false
        )
        model.bodyMesh.drawLit(litShader)

        // 2. Dark reflective smoked windshield & cabin glass
        setMaterial(0.05f, 0.09f, 0.14f, 1f, 0f, 0f, 0f, spec = 1.15f, shine = 96f, useTex = false)
        model.glassMesh.drawLit(litShader)

        // 3. Matte carbon aero splitter, grille, diffuser & GT spoiler
        setMaterial(0.09f, 0.10f, 0.12f, 1f, 0f, 0f, 0f, spec = 0.25f, shine = 18f, useTex = false)
        model.trimMesh.drawLit(litShader)

        // 4. Polished chrome exhaust tips & trim
        setMaterial(0.84f, 0.87f, 0.92f, 1f, 0.05f, 0.05f, 0.06f, spec = 1.25f, shine = 96f, useTex = false)
        model.chromeMesh.drawLit(litShader)

        // 5. Glowing LED Headlights
        val hlEm = if (headlightsOn) 1.35f else 0.15f
        setMaterial(0.92f, 0.98f, 1.0f, 1f, 0.85f * hlEm, 0.96f * hlEm, 1.0f * hlEm, 0.5f, 32f, useTex = false)
        model.headlightMesh.drawLit(litShader)

        // 6. LED Taillights + Bright Crimson Brake Flare!
        val tailEm = when {
            p.isBraking -> 1.85f
            headlightsOn -> 0.85f
            else -> 0.22f
        }
        setMaterial(0.95f, 0.08f, 0.14f, 1f, 1.0f * tailEm, 0.06f * tailEm, 0.10f * tailEm, 0.4f, 24f, useTex = false)
        model.taillightMesh.drawLit(litShader)

        // 7. Pure White Reverse Lamps
        val revEm = if (p.isReversing) 1.45f else 0.04f
        setMaterial(0.95f, 0.97f, 1.0f, 1f, revEm, revEm, revEm, 0.2f, 16f, useTex = false)
        model.reverseLightMesh.drawLit(litShader)

        // 8. Four Independently Spinning & Front-Steerable 3D Alloy Wheels (tucked slightly in flight!)
        val steerDeg = -(p.steerVisualAngle * 180.0 / PI).toFloat()
        val spinDeg = -(p.wheelSpinRad * 180.0 / PI).toFloat()
        val hoverWheelTuck = (p.altitudeMeters / 3.0f).coerceIn(0f, 1f) * 0.09f

        for (wm in model.wheels) {
            Matrix.setIdentityM(wheelMatrix, 0)
            Matrix.translateM(wheelMatrix, 0, p.x, p.altitudeMeters + hoverWheelTuck, p.y)
            Matrix.rotateM(wheelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.rotateM(wheelMatrix, 0, pitchDeg, 0f, 0f, 1f)
            Matrix.rotateM(wheelMatrix, 0, rollDeg, 1f, 0f, 0f)
            Matrix.translateM(wheelMatrix, 0, wm.x, wm.y, wm.z)
            if (wm.isFront) {
                Matrix.rotateM(wheelMatrix, 0, steerDeg, 0f, 1f, 0f)
            }
            Matrix.rotateM(wheelMatrix, 0, spinDeg, 0f, 0f, 1f)
            Matrix.scaleM(wheelMatrix, 0, wm.radius, wm.radius, wm.width)

            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, wheelMatrix, 0)
            GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, wheelMatrix, 0)
            GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)

            // Rubber tire
            setMaterial(0.08f, 0.09f, 0.10f, 1f, 0f, 0f, 0f, 0.18f, 12f, useTex = false)
            wheelMeshes.tireMesh.drawLit(litShader)
            // Metallic 5-spoke alloy rim
            setMaterial(0.76f, 0.80f, 0.86f, 1f, 0f, 0f, 0f, 1.05f, 64f, useTex = false)
            wheelMeshes.rimMesh.drawLit(litShader)
            // Center brake caliper / hub accent
            setMaterial(0.85f, 0.16f, 0.16f, 1f, 0f, 0f, 0f, 0.5f, 24f, useTex = false)
            wheelMeshes.hubMesh.drawLit(litShader)
        }
    }

    private fun drawTrafficCar3D(tv: TrafficVehicle, headlightsOn: Boolean, simTimeSec: Float) {
        val model = trafficCarModels[tv.type] ?: return
        val yawDeg = -(tv.heading * 180.0 / PI).toFloat()

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, tv.x, 0.02f, tv.y)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        uploadCurrentModelMatrix()

        setMaterial(tv.bodyColor.red, tv.bodyColor.green, tv.bodyColor.blue, 1f, 0f, 0f, 0f, 0.72f, 48f, useTex = false)
        model.bodyMesh.drawLit(litShader)

        setMaterial(0.06f, 0.10f, 0.15f, 1f, 0f, 0f, 0f, 0.95f, 64f, useTex = false)
        model.glassMesh.drawLit(litShader)

        setMaterial(0.11f, 0.12f, 0.14f, 1f, 0f, 0f, 0f, 0.2f, 12f, useTex = false)
        model.trimMesh.drawLit(litShader)

        setMaterial(0.78f, 0.82f, 0.88f, 1f, 0f, 0f, 0f, 0.9f, 54f, useTex = false)
        model.chromeMesh.drawLit(litShader)

        val hl = if (headlightsOn) 1.05f else 0.15f
        setMaterial(1.0f, 0.96f, 0.85f, 1f, hl, hl * 0.95f, hl * 0.80f, 0.3f, 16f, useTex = false)
        model.headlightMesh.drawLit(litShader)

        val tl = if (tv.isBraking) 1.65f else if (headlightsOn) 0.65f else 0.18f
        setMaterial(0.95f, 0.10f, 0.14f, 1f, tl, tl * 0.06f, tl * 0.08f, 0.3f, 16f, useTex = false)
        model.taillightMesh.drawLit(litShader)

        // Flashing 3D Police Lightbar!
        if (tv.type == TrafficVehicleType.POLICE) {
            val pulse = sin(simTimeSec * 14f) > 0f
            val leftR = if (pulse) 1.6f else 0.1f
            val leftB = if (pulse) 0.1f else 1.6f
            val rightR = if (pulse) 0.1f else 1.6f
            val rightB = if (pulse) 1.6f else 0.1f

            Matrix.setIdentityM(wheelMatrix, 0)
            Matrix.translateM(wheelMatrix, 0, tv.x, 1.50f, tv.y)
            Matrix.rotateM(wheelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.translateM(wheelMatrix, 0, 0.08f, 0f, -0.32f)
            Matrix.scaleM(wheelMatrix, 0, 0.22f, 0.14f, 0.44f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, wheelMatrix, 0)
            GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, wheelMatrix, 0)
            GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
            setMaterial(1f, 0.2f, 1f, 1f, leftR, 0.1f, leftB, 0.2f, 8f, useTex = false)
            unitBox.drawLit(litShader)

            Matrix.setIdentityM(wheelMatrix, 0)
            Matrix.translateM(wheelMatrix, 0, tv.x, 1.50f, tv.y)
            Matrix.rotateM(wheelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.translateM(wheelMatrix, 0, 0.08f, 0f, 0.32f)
            Matrix.scaleM(wheelMatrix, 0, 0.22f, 0.14f, 0.44f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, wheelMatrix, 0)
            GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, wheelMatrix, 0)
            GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
            setMaterial(1f, 0.2f, 1f, 1f, rightR, 0.1f, rightB, 0.2f, 8f, useTex = false)
            unitBox.drawLit(litShader)
        }

        // Wheels on AI traffic
        val spin = -trafficWheelSpin * (tv.speedMs / 10f)
        for (wm in model.wheels) {
            Matrix.setIdentityM(wheelMatrix, 0)
            Matrix.translateM(wheelMatrix, 0, tv.x, 0f, tv.y)
            Matrix.rotateM(wheelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.translateM(wheelMatrix, 0, wm.x, wm.y, wm.z)
            Matrix.rotateM(wheelMatrix, 0, spin, 0f, 0f, 1f)
            Matrix.scaleM(wheelMatrix, 0, wm.radius, wm.radius, wm.width)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, wheelMatrix, 0)
            GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, wheelMatrix, 0)
            GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)

            setMaterial(0.09f, 0.09f, 0.11f, 1f, 0f, 0f, 0f, 0.15f, 10f, useTex = false)
            wheelMeshes.tireMesh.drawLit(litShader)
            setMaterial(0.68f, 0.72f, 0.78f, 1f, 0f, 0f, 0f, 0.85f, 40f, useTex = false)
            wheelMeshes.rimMesh.drawLit(litShader)
        }
    }

    private fun drawTransparentEffects(
        nightFactor: Float,
        headlightsOn: Boolean,
        isRain: Boolean,
        waypoint: com.example.game.Waypoint?
    ) {
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        GLES20.glUseProgram(skyShader.programId)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(skyShader.uTexture, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures.softGlow)

        val p = viewModel.physics
        val carSpec = viewModel.uiState.value.selectedCar
        val yawDeg = -(p.heading * 180.0 / PI).toFloat()

        // 1. Soft dark contact shadow under player car (scales & softens with flight altitude)
        val shadowScale = 1f + (p.altitudeMeters * 0.045f).coerceAtMost(0.9f)
        val shadowAlpha = (0.68f * (1f - p.altitudeMeters / 24f)).coerceIn(0.10f, 0.68f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, p.x, 0.03f, p.y)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, carSpec.lengthMeters * 1.24f * shadowScale, 1f, carSpec.widthMeters * 1.38f * shadowScale)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniform4f(skyShader.uColorBottom, 0f, 0f, 0f, shadowAlpha)
        GLES20.glUniform4f(skyShader.uColorTop, 0f, 0f, 0f, shadowAlpha)
        GLES20.glUniform1f(skyShader.uUseTexture, 1f)
        unitQuad.drawUnlit(skyShader)

        // 2. Persistent 3D Tire Skid Marks on asphalt
        GLES20.glUniform1f(skyShader.uUseTexture, 0f)
        for (mark in p.skidMarks) {
            val dx = mark.x2 - mark.x1
            val dz = mark.y2 - mark.y1
            val segLen = kotlin.math.hypot(dx, dz)
            if (segLen < 0.05f) continue
            val angDeg = -(kotlin.math.atan2(dz, dx) * 180.0 / PI).toFloat()
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, (mark.x1 + mark.x2) * 0.5f, 0.025f, (mark.y1 + mark.y2) * 0.5f)
            Matrix.rotateM(modelMatrix, 0, angDeg, 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, segLen + 0.08f, 1f, 0.34f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
            val a = (mark.alpha * 0.72f).coerceIn(0f, 0.75f)
            GLES20.glUniform4f(skyShader.uColorBottom, 0.04f, 0.04f, 0.05f, a)
            GLES20.glUniform4f(skyShader.uColorTop, 0.04f, 0.04f, 0.05f, a)
            unitQuad.drawUnlit(skyShader)
        }

        // Additive glow pass for headlights, nitro flames, sparks, and GPS sky beam!
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)

        // 3. Projected 3D Headlight Beams onto asphalt
        val airBeamFade = (1f - p.altitudeMeters / 8f).coerceIn(0f, 1f)
        if (headlightsOn && airBeamFade > 0.05f) {
            val beamAlpha = (0.14f + nightFactor * 0.36f).coerceIn(0.12f, 0.48f) * airBeamFade
            val model = playerCarModels[carSpec.bodyStyle]
            val hx = model?.headlightX ?: 2.3f
            val hz = model?.headlightZ ?: 0.65f
            GLES20.glUniform1f(skyShader.uUseTexture, 0f)
            for (side in floatArrayOf(-1f, 1f)) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, p.x, 0.09f, p.y)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.translateM(modelMatrix, 0, hx, 0f, side * hz)
                Matrix.scaleM(modelMatrix, 0, 14f + nightFactor * 8f, 1f, 3.8f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(skyShader.uColorBottom, 0.82f, 0.96f, 1.0f, beamAlpha)
                GLES20.glUniform4f(skyShader.uColorTop, 0.55f, 0.82f, 1.0f, 0.0f)
                headlightConeMesh.drawUnlit(skyShader)
            }
        }

        // 4. Twin 3D Nitro Exhaust Flame Cones
        if (p.isNitroActive) {
            val model = playerCarModels[carSpec.bodyStyle]
            val ex = model?.exhaustX ?: -2.35f
            val ez = model?.exhaustZ ?: 0.50f
            val flicker = 0.85f + sin(viewModel.simTimeSec * 48f) * 0.25f
            GLES20.glUniform1f(skyShader.uUseTexture, 0f)
            for (side in floatArrayOf(-1f, 1f)) {
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, p.x, p.altitudeMeters + 0.36f, p.y)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.translateM(modelMatrix, 0, ex, 0f, side * ez)
                Matrix.scaleM(modelMatrix, 0, 1.65f * flicker, 0.24f, 0.24f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(skyShader.uColorBottom, 0.0f, 0.92f, 1.0f, 0.92f)
                GLES20.glUniform4f(skyShader.uColorTop, 1.0f, 0.42f, 0.10f, 0.0f)
                nitroFlameMesh.drawUnlit(skyShader)
            }
        }

        // 4b. SpaceX COPV Supersonic Cold-Gas Flight Thrusters (2 Rear Rocket Jets + Mach Shock Diamonds + 4 Downward Hover Plumes + Ground Shockwave)
        if (p.isFlightThrusterActive) {
            val jetFlicker = 0.92f + sin(viewModel.simTimeSec * 64f) * 0.22f
            val pitchDeg = (p.bodyPitchRad * 180.0 / PI).toFloat()
            val rollDeg = (p.bodyRollRad * 180.0 / PI).toFloat()
            GLES20.glUniform1f(skyShader.uUseTexture, 0f)

            // Twin rear cold-gas rocket plumes (inner bright core + outer plasma envelope + Mach shock-diamond rings)
            for (side in floatArrayOf(-1f, 1f)) {
                val tz = side * 0.32f
                // Inner core
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, p.x, p.altitudeMeters + 0.02f, p.y)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, pitchDeg, 0f, 0f, 1f)
                Matrix.rotateM(modelMatrix, 0, rollDeg, 1f, 0f, 0f)
                Matrix.translateM(modelMatrix, 0, -2.42f, 0.50f, tz)
                Matrix.scaleM(modelMatrix, 0, 2.85f * jetFlicker, 0.24f, 0.24f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(skyShader.uColorBottom, 0.95f, 0.99f, 1.0f, 0.98f)
                GLES20.glUniform4f(skyShader.uColorTop, 0.25f, 0.92f, 1.0f, 0.0f)
                nitroFlameMesh.drawUnlit(skyShader)

                // Outer wide plasma envelope
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, p.x, p.altitudeMeters + 0.02f, p.y)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, pitchDeg, 0f, 0f, 1f)
                Matrix.rotateM(modelMatrix, 0, rollDeg, 1f, 0f, 0f)
                Matrix.translateM(modelMatrix, 0, -2.40f, 0.50f, tz)
                Matrix.scaleM(modelMatrix, 0, 3.45f * jetFlicker, 0.44f, 0.44f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(skyShader.uColorBottom, 0.05f, 0.78f, 1.0f, 0.55f)
                GLES20.glUniform4f(skyShader.uColorTop, 0.05f, 0.45f, 1.0f, 0.0f)
                nitroFlameMesh.drawUnlit(skyShader)

                // 3 Supersonic Mach Shock-Diamond Nodes along each rocket plume!
                for (dIdx in 0..2) {
                    val distBack = -2.75f - dIdx * 0.65f * jetFlicker
                    val ringScale = (0.22f - dIdx * 0.045f) * jetFlicker
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, p.x, p.altitudeMeters + 0.02f, p.y)
                    Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, pitchDeg, 0f, 0f, 1f)
                    Matrix.rotateM(modelMatrix, 0, rollDeg, 1f, 0f, 0f)
                    Matrix.translateM(modelMatrix, 0, distBack, 0.50f, tz)
                    Matrix.rotateM(modelMatrix, 0, 90f, 0f, 0f, 1f)
                    Matrix.scaleM(modelMatrix, 0, ringScale, 0.14f, ringScale)
                    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                    GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
                    GLES20.glUniform4f(skyShader.uColorBottom, 0.85f, 0.98f, 1.0f, 0.82f - dIdx * 0.22f)
                    GLES20.glUniform4f(skyShader.uColorTop, 0.25f, 0.90f, 1.0f, 0.0f)
                    shockRingMesh.drawUnlit(skyShader)
                }
            }

            // Four downward cold-gas hover jets beneath the chassis
            for (hx in floatArrayOf(1.22f, -1.22f)) {
                for (hz in floatArrayOf(-0.76f, 0.76f)) {
                    Matrix.setIdentityM(modelMatrix, 0)
                    Matrix.translateM(modelMatrix, 0, p.x, p.altitudeMeters + 0.02f, p.y)
                    Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                    Matrix.rotateM(modelMatrix, 0, pitchDeg, 0f, 0f, 1f)
                    Matrix.rotateM(modelMatrix, 0, rollDeg, 1f, 0f, 0f)
                    Matrix.translateM(modelMatrix, 0, hx, 0.16f, hz)
                    Matrix.rotateM(modelMatrix, 0, 90f, 0f, 0f, 1f)
                    Matrix.scaleM(modelMatrix, 0, 1.95f * jetFlicker, 0.36f, 0.36f)
                    Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                    GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
                    GLES20.glUniform4f(skyShader.uColorBottom, 0.90f, 0.99f, 1.0f, 0.94f)
                    GLES20.glUniform4f(skyShader.uColorTop, 0.18f, 0.85f, 1.0f, 0.0f)
                    nitroFlameMesh.drawUnlit(skyShader)
                }
            }

            // Pulsing Ground Hover Shockwave Ring when flying close to the ground (< 11m)
            if (p.altitudeMeters < 11f) {
                val wavePhase = (viewModel.simTimeSec * 2.8f) % 1f
                val waveRadius = 2.2f + wavePhase * 4.6f
                val waveAlpha = (1f - wavePhase) * (1f - p.altitudeMeters / 11f) * 0.55f
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, p.x, 0.06f, p.y)
                Matrix.scaleM(modelMatrix, 0, waveRadius, 0.35f, waveRadius)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
                GLES20.glUniform4f(skyShader.uColorBottom, 0.45f, 0.95f, 1.0f, waveAlpha)
                GLES20.glUniform4f(skyShader.uColorTop, 0.45f, 0.95f, 1.0f, 0.0f)
                shockRingMesh.drawUnlit(skyShader)
            }
        }

        // 5. Towering 3D Glowing Cyan GPS Sky Beacon!
        if (waypoint != null) {
            GLES20.glUniform1f(skyShader.uUseTexture, 0f)
            val pulse = 1.0f + sin(viewModel.simTimeSec * 4.5f) * 0.16f
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, waypoint.x, 0f, waypoint.y)
            Matrix.scaleM(modelMatrix, 0, 2.2f * pulse, 120f, 2.2f * pulse)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
            GLES20.glUniform4f(skyShader.uColorBottom, 0.0f, 0.92f, 1.0f, 0.58f)
            GLES20.glUniform4f(skyShader.uColorTop, 0.0f, 0.92f, 1.0f, 0.0f)
            gpsBeamMesh.drawUnlit(skyShader)
        }

        // 6. 3D Billowing Tire Smoke & Collision Sparks (camera-facing quads)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUniform1f(skyShader.uUseTexture, 1f)
        val billboardYawDeg = -(camYaw * 180.0 / PI).toFloat() + 90f
        for (i in p.particles.indices) {
            val pt = p.particles[i]
            val frac = (pt.life / pt.maxLife).coerceIn(0f, 1f)
            val elev = when (pt.kind) {
                ParticleKind.TIRE_SMOKE -> pt.alt.coerceAtLeast(0.25f) + (1f - frac) * 1.45f
                ParticleKind.SPARK -> pt.alt.coerceAtLeast(0.45f) + sin(frac * PI.toFloat()) * 0.9f
                ParticleKind.NITRO_FLAME -> pt.alt.coerceAtLeast(0.38f)
                ParticleKind.COLD_GAS -> pt.alt.coerceAtLeast(0.14f)
            }
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, pt.x, elev, pt.y)
            Matrix.rotateM(modelMatrix, 0, billboardYawDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
            val sz = pt.radius * when (pt.kind) {
                ParticleKind.TIRE_SMOKE -> 2.2f
                ParticleKind.COLD_GAS -> 2.5f
                else -> 1.2f
            }
            Matrix.scaleM(modelMatrix, 0, sz, 1f, sz)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)

            when (pt.kind) {
                ParticleKind.TIRE_SMOKE -> {
                    GLES20.glUniform4f(skyShader.uColorBottom, 0.84f, 0.88f, 0.94f, frac * 0.42f)
                    GLES20.glUniform4f(skyShader.uColorTop, 0.84f, 0.88f, 0.94f, frac * 0.42f)
                }
                ParticleKind.SPARK -> {
                    GLES20.glUniform4f(skyShader.uColorBottom, 1.0f, 0.82f, 0.35f, frac)
                    GLES20.glUniform4f(skyShader.uColorTop, 1.0f, 0.55f, 0.15f, frac)
                }
                ParticleKind.NITRO_FLAME -> {
                    GLES20.glUniform4f(skyShader.uColorBottom, 0.0f, 0.90f, 1.0f, frac * 0.7f)
                    GLES20.glUniform4f(skyShader.uColorTop, 1.0f, 0.45f, 0.15f, frac * 0.7f)
                }
                ParticleKind.COLD_GAS -> {
                    GLES20.glUniform4f(skyShader.uColorBottom, 0.84f, 0.98f, 1.0f, frac * 0.70f)
                    GLES20.glUniform4f(skyShader.uColorTop, 0.52f, 0.90f, 1.0f, frac * 0.54f)
                }
            }
            unitQuad.drawUnlit(skyShader)
        }

        // 7. 3D Falling Rain Streaks around the camera
        if (isRain) {
            GLES20.glUniform1f(skyShader.uUseTexture, 0f)
            GLES20.glUniform4f(skyShader.uColorBottom, 0.72f, 0.88f, 1.0f, 0.34f)
            GLES20.glUniform4f(skyShader.uColorTop, 0.72f, 0.88f, 1.0f, 0.05f)
            val t = viewModel.simTimeSec
            for (i in 0 until 54) {
                val ox = (((i * 73) % 100) / 100f - 0.5f) * 30f
                val oz = (((i * 137) % 100) / 100f - 0.5f) * 30f
                val oy = 14f - ((t * 24f + i * 1.7f) % 14f)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, p.x + ox, oy, p.y + oz)
                Matrix.rotateM(modelMatrix, 0, billboardYawDeg, 0f, 1f, 0f)
                Matrix.rotateM(modelMatrix, 0, 90f, 1f, 0f, 0f)
                Matrix.scaleM(modelMatrix, 0, 0.05f, 1f, 1.1f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(skyShader.uMvpMatrix, 1, false, mvpMatrix, 0)
                unitQuad.drawUnlit(skyShader)
            }
        }

        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun setMaterial(
        r: Float, g: Float, b: Float, a: Float,
        er: Float, eg: Float, eb: Float,
        spec: Float, shine: Float,
        useTex: Boolean,
        uvX: Float = 1f,
        uvY: Float = 1f
    ) {
        GLES20.glUniform4f(litShader.uBaseColor, r, g, b, a)
        GLES20.glUniform3f(litShader.uEmissive, er, eg, eb)
        GLES20.glUniform1f(litShader.uSpecularStrength, spec)
        GLES20.glUniform1f(litShader.uShininess, shine)
        GLES20.glUniform1f(litShader.uUseTexture, if (useTex) 1f else 0f)
        GLES20.glUniform2f(litShader.uUvScale, uvX, uvY)
    }

    private fun drawTransformedMesh(
        mesh: GlMesh,
        tx: Float, ty: Float, tz: Float,
        sx: Float, sy: Float, sz: Float,
        rotYDeg: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, tx, ty, tz)
        if (rotYDeg != 0f) Matrix.rotateM(modelMatrix, 0, rotYDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        uploadCurrentModelMatrix()
        mesh.drawLit(litShader)
    }

    private fun uploadCurrentModelMatrix() {
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
    }

    private fun buildSharedMeshes() {
        unitQuad = MeshBuilder(64).apply { addHorizontalUnitQuad() }.build()
        unitBox = MeshBuilder(320).apply { addBox(0f, 0f, 0f, 1f, 1f, 1f) }.build()
        unitWallBox = MeshBuilder(256).apply { addBoxSideWalls(0f, 0f, 0f, 1f, 1f, 1f) }.build()

        // 3D Wedge Stunt Ramp mesh: rises from Y=0 at X=-0.5 to Y=1 at X=+0.5 across Z in [-0.5, +0.5]
        rampWedgeMesh = MeshBuilder(320).apply {
            // Sloped ramp deck
            addQuad(-0.5f, 0f, 0.5f, 0f, 0f, 0.5f, 1f, 0.5f, 1f, 0f, 0.5f, 1f, -0.5f, 1f, 1f, -0.5f, 0f, -0.5f, 0f, 1f)
            // Vertical back face at X=+0.5
            addQuad(0.5f, 0f, -0.5f, 0f, 0f, 0.5f, 1f, -0.5f, 0f, 1f, 0.5f, 1f, 0.5f, 1f, 1f, 0.5f, 0f, 0.5f, 1f, 0f)
            // Left & right triangular side walls
            addTriangle(-0.5f, 0f, 0.5f, 0f, 0f, 0.5f, 0f, 0.5f, 1f, 0f, 0.5f, 1f, 0.5f, 1f, 1f)
            addTriangle(0.5f, 0f, -0.5f, 1f, 0f, -0.5f, 0f, -0.5f, 0f, 0f, 0.5f, 1f, -0.5f, 1f, 1f)
        }.build()

        // Hollow glowing ring mesh for Mach shock diamonds and hover shockwaves
        shockRingMesh = MeshBuilder(512).apply {
            val segs = 16
            val step = (2.0 * PI / segs).toFloat()
            for (i in 0 until segs) {
                val a0 = i * step; val a1 = (i + 1) * step
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                addQuad(c0, 0f, s0, 0f, 0f, c1, 0f, s1, 1f, 0f, c1 * 0.72f, 1f, s1 * 0.72f, 1f, 1f, c0 * 0.72f, 1f, s0 * 0.72f, 0f, 1f)
            }
        }.build()

        // Smooth cylindrical sky dome with V=0 at horizon, V=1 at zenith
        skyDome = MeshBuilder(2048).apply {
            val segs = 24
            val step = (2.0 * PI / segs).toFloat()
            for (i in 0 until segs) {
                val a0 = i * step; val a1 = (i + 1) * step
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                // Horizon band -> mid sky -> zenith cap
                addQuad(c0, 0f, s0, 0f, 0f, c1, 0f, s1, 1f, 0f, c1 * 0.7f, 0.55f, s1 * 0.7f, 1f, 0.55f, c0 * 0.7f, 0.55f, s0 * 0.7f, 0f, 0.55f)
                addTriangle(c0 * 0.7f, 0.55f, s0 * 0.7f, 0f, 0.55f, c1 * 0.7f, 0.55f, s1 * 0.7f, 1f, 0.55f, 0f, 1f, 0f, 0.5f, 1f)
            }
        }.build()

        lampPostMesh = MeshBuilder(512).apply {
            addCylinderY(0f, 0f, 6.3f, 0f, 0.14f, 0.09f, segments = 6)
            addBox(0f, 6.28f, 0f, 0.45f, 0.16f, 0.45f)
        }.build()

        treeTrunkMesh = MeshBuilder(320).apply {
            addCylinderY(0f, 0f, 1f, 0f, 0.5f, 0.3f, segments = 7)
        }.build()

        treeCrownMesh = MeshBuilder(640).apply {
            val segs = 8
            val step = (2.0 * PI / segs).toFloat()
            for (i in 0 until segs) {
                val a0 = i * step; val a1 = (i + 1) * step
                addTriangle(
                    cos(a1), 0f, sin(a1), 1f, 1f,
                    cos(a0), 0f, sin(a0), 0f, 1f,
                    0f, 1f, 0f, 0.5f, 0f
                )
            }
        }.build()

        // Ground-projected headlight wedge (V=0 at lamp, V=1 at far tip)
        headlightConeMesh = MeshBuilder(128).apply {
            addQuad(
                0f, 0f, -0.10f, 0f, 0f,
                0f, 0f, 0.10f, 1f, 0f,
                1f, 0f, 0.55f, 1f, 1f,
                1f, 0f, -0.55f, 0f, 1f
            )
        }.build()

        // Tapered 3D Nitro Flame Cone along -X (V=0 at exhaust pipe, V=1 at tip)
        nitroFlameMesh = MeshBuilder(256).apply {
            addQuad(0f, -0.5f, 0f, 0f, 0f, 0f, 0.5f, 0f, 1f, 0f, -1f, 0f, 0f, 0.5f, 1f, -1f, 0f, 0f, 0.5f, 1f)
            addQuad(0f, 0f, -0.5f, 0f, 0f, 0f, 0f, 0.5f, 1f, 0f, -1f, 0f, 0f, 0.5f, 1f, -1f, 0f, 0f, 0.5f, 1f)
        }.build()

        // Vertical glowing GPS Sky Pillar (V=0 at road, V=1 high in sky)
        gpsBeamMesh = MeshBuilder(384).apply {
            val segs = 8
            val step = (2.0 * PI / segs).toFloat()
            for (i in 0 until segs) {
                val a0 = i * step; val a1 = (i + 1) * step
                addQuad(
                    cos(a0), 0f, sin(a0), 0f, 0f,
                    cos(a1), 0f, sin(a1), 1f, 0f,
                    cos(a1) * 0.5f, 1f, sin(a1) * 0.5f, 1f, 1f,
                    cos(a0) * 0.5f, 1f, sin(a0) * 0.5f, 0f, 1f
                )
            }
        }.build()

        wheelMeshes = CarMeshBuilder.buildWheelMeshes()
    }

    private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)
}
