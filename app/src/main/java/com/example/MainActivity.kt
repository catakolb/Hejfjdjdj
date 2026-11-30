package com.example

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.game.ActiveOverlay
import com.example.game.ActiveScreen
import com.example.game.DrivingViewModel
import com.example.game.gl.City3DRenderer
import com.example.game.sim.EngineAudioSynth
import com.example.ui.DrivingHudOverlay
import com.example.ui.GarageOverlay
import com.example.ui.SettingsOverlay
import com.example.ui.TitleScreen
import com.example.ui.WorldMapOverlay
import com.example.ui.theme.MetroDriveTheme
import kotlin.math.abs

class MainActivity : ComponentActivity(), SensorEventListener {

    private val viewModel: DrivingViewModel by viewModels()
    private val audioSynth = EngineAudioSynth()
    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var glSurfaceView: GLSurfaceView? = null

    @Volatile private var gyroSteer: Float = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        configureImmersiveLandscapeBars()

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        setContent {
            MetroDriveTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val context = LocalContext.current

                // Sync real-time engine synthesizer with active 3D driving state
                audioSynth.setEnabled(
                    uiState.soundEnabled &&
                        uiState.screen == ActiveScreen.DRIVING &&
                        uiState.overlay == ActiveOverlay.NONE
                )

                val show3DViewport = uiState.screen == ActiveScreen.DRIVING || uiState.overlay == ActiveOverlay.GARAGE

                Box(modifier = Modifier.fillMaxSize()) {
                    // Persistent hardware-accelerated OpenGL ES 3D Third-Person City & Garage Showroom Viewport
                    if (show3DViewport) {
                        val renderer = remember {
                            City3DRenderer(
                                viewModel = viewModel,
                                gyroSteerProvider = { gyroSteer },
                                onImpactHaptic = { intensity -> triggerImpactHaptic(intensity) },
                                onAudioTelemetry = { rpm, throttle, slip, nitro, horn, coldGas ->
                                    audioSynth.updateTelemetry(
                                        rpm = rpm,
                                        throttleInput = throttle,
                                        slip = slip,
                                        nitro = nitro,
                                        horn = horn,
                                        soundProfile = viewModel.uiState.value.selectedCar.soundProfile,
                                        coldGas = coldGas
                                    )
                                }
                            )
                        }

                        val createdGlView = remember(context) {
                            GLSurfaceView(context).apply {
                                setEGLContextClientVersion(2)
                                setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                                setRenderer(renderer)
                                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                                preserveEGLContextOnPause = true
                            }.also { glSurfaceView = it }
                        }

                        DisposableEffect(createdGlView) {
                            createdGlView.onResume()
                            onDispose {
                                createdGlView.onPause()
                                if (glSurfaceView === createdGlView) {
                                    glSurfaceView = null
                                }
                            }
                        }

                        AndroidView(
                            factory = { createdGlView },
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("open_world_3d_view")
                        )
                    }

                    // Active Screen UI
                    when (uiState.screen) {
                        ActiveScreen.TITLE -> {
                            if (uiState.overlay != ActiveOverlay.GARAGE) {
                                TitleScreen(
                                    uiState = uiState,
                                    onDriveClick = { viewModel.startDriving() },
                                    onGarageClick = { viewModel.openOverlay(ActiveOverlay.GARAGE) },
                                    onSettingsClick = { viewModel.openOverlay(ActiveOverlay.SETTINGS) }
                                )
                            }
                        }
                        ActiveScreen.DRIVING -> {
                            if (uiState.overlay == ActiveOverlay.NONE) {
                                DrivingHudOverlay(
                                    viewModel = viewModel,
                                    uiState = uiState
                                )
                            }
                        }
                    }

                    // Overlays (3D Showroom Garage, Infinite Map, Settings)
                    when (uiState.overlay) {
                        ActiveOverlay.NONE -> Unit
                        ActiveOverlay.GARAGE -> {
                            GarageOverlay(
                                currentCar = uiState.selectedCar,
                                currentPaintIndex = uiState.paintIndex,
                                onSelectCarAndPaint = { car, paintIdx ->
                                    viewModel.selectCar(car, paintIdx)
                                },
                                onDriveNow = { viewModel.startDriving() },
                                onClose = { viewModel.closeOverlay() }
                            )
                        }
                        ActiveOverlay.MAP -> {
                            WorldMapOverlay(
                                world = viewModel.world,
                                playerX = uiState.hud.playerX,
                                playerY = uiState.hud.playerY,
                                playerHeading = uiState.hud.playerHeading,
                                activeWaypoint = uiState.waypoint,
                                onSetWaypoint = { x, y -> viewModel.setWaypoint(x, y) },
                                onClearWaypoint = { viewModel.clearWaypoint() },
                                onTeleport = { x, y -> viewModel.teleportTo(x, y) },
                                onTeleportDistrict = { d -> viewModel.teleportToDistrict(d) },
                                onClose = { viewModel.closeOverlay() }
                            )
                        }
                        ActiveOverlay.SETTINGS -> {
                            SettingsOverlay(
                                uiState = uiState,
                                onSteeringMode = { viewModel.setSteeringMode(it) },
                                onCameraMode = { viewModel.setCameraMode(it) },
                                onTimePreset = { viewModel.setTimePreset(it) },
                                onWeatherMode = { viewModel.setWeatherMode(it) },
                                onTrafficDensity = { viewModel.setTrafficDensity(it) },
                                onSoundToggle = { viewModel.toggleSound() },
                                onHapticsToggle = { viewModel.setHapticsEnabled(it) },
                                onRecoverCar = { viewModel.recoverCarToRoad() },
                                onClose = { viewModel.closeOverlay() }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun configureImmersiveLandscapeBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) configureImmersiveLandscapeBars()
    }

    override fun onResume() {
        super.onResume()
        glSurfaceView?.onResume()
        audioSynth.start()
        accelerometer?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        super.onPause()
        glSurfaceView?.onPause()
        viewModel.persistStatsNow()
        audioSynth.stop()
        sensorManager?.unregisterListener(this)
    }

    override fun onDestroy() {
        audioSynth.stop()
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val rotation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display?.rotation ?: Surface.ROTATION_90
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.rotation
        }
        val rawTilt = when (rotation) {
            Surface.ROTATION_90 -> event.values[1]
            Surface.ROTATION_270 -> -event.values[1]
            else -> -event.values[0]
        }
        val normalized = (rawTilt / 4.2f).coerceIn(-1f, 1f)
        gyroSteer = if (abs(normalized) < 0.08f) 0f else normalized
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun triggerImpactHaptic(intensity: Float) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return
            val ms = (25 + intensity * 45).toLong().coerceIn(20L, 75L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val amp = (80 + intensity * 170).toInt().coerceIn(50, 255)
                vibrator.vibrate(VibrationEffect.createOneShot(ms, amp))
            } else {
                vibrator.vibrate(ms)
            }
        }
    }
}
