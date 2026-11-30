package com.example.game

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CarCatalog
import com.example.data.CarSpec
import com.example.data.DrivePreferencesRepository
import com.example.game.render.CameraState
import com.example.game.sim.DrivingInputs
import com.example.game.sim.DrivingPhysics
import com.example.game.sim.TrafficManager
import com.example.game.world.CityWorld
import com.example.game.world.DistrictType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.hypot
import kotlin.math.roundToInt

class DrivingViewModel(application: Application) : AndroidViewModel(application) {
    private val prefsRepo = DrivePreferencesRepository(application.applicationContext)

    val world = CityWorld()
    val physics = DrivingPhysics()
    val traffic = TrafficManager()
    val camera = CameraState()
    private val pendingGlActions = ConcurrentLinkedQueue<() -> Unit>()

    private val _uiState = MutableStateFlow(GameUiState())
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    // Live simulation clock & input state (read at 60fps without Compose StateFlow churn)
    @Volatile var simTimeSec: Float = 0f
        private set
    @Volatile var hourOfDay: Float = 21.5f   // Start on atmospheric neon evening boulevard!
        private set
    @Volatile var hornPressed: Boolean = false
    @Volatile var currentInputs: DrivingInputs = DrivingInputs()

    private var savedOdometerKm: Float = 0f
    private var savedTopSpeedKmh: Int = 0
    private var savedBestDrift: Int = 0
    private var hudSyncAccum: Float = 0f
    private var statsPersistAccum: Float = 0f
    private var lastImpactCallbackTime: Float = 0f

    init {
        viewModelScope.launch {
            val prefs = prefsRepo.preferencesFlow.first()
            savedOdometerKm = prefs.totalDistanceKm
            savedTopSpeedKmh = prefs.topSpeedKmh
            savedBestDrift = prefs.bestDriftScore
            val car = CarCatalog.byId(prefs.selectedCarId)
            _uiState.update {
                it.copy(
                    selectedCar = car,
                    paintIndex = prefs.paintIndex,
                    steeringMode = prefs.steeringMode,
                    cameraMode = prefs.cameraMode,
                    soundEnabled = prefs.soundEnabled,
                    hapticsEnabled = prefs.hapticsEnabled,
                    trafficDensity = prefs.trafficDensity,
                    hud = it.hud.copy(
                        hasFlightThrusters = car.hasFlightThrusters,
                        thrusterGasFraction = 1f,
                        isThrusterRecharging = false,
                        isFlightThrusterActive = false,
                        altitudeMeters = 0,
                        totalDistanceKm = savedOdometerKm,
                        topSpeedKmh = savedTopSpeedKmh,
                        bestDriftScore = savedBestDrift
                    )
                )
            }
        }
        camera.snapTo(physics.x, physics.y)
    }

    fun startDriving() {
        _uiState.update {
            it.copy(
                screen = ActiveScreen.DRIVING,
                overlay = ActiveOverlay.NONE,
                hasStartedSession = true
            )
        }
    }

    fun returnToTitle() {
        persistStatsNow()
        _uiState.update { it.copy(screen = ActiveScreen.TITLE, overlay = ActiveOverlay.NONE) }
    }

    fun openOverlay(overlay: ActiveOverlay) {
        _uiState.update { it.copy(overlay = overlay) }
    }

    fun closeOverlay() {
        _uiState.update { it.copy(overlay = ActiveOverlay.NONE) }
    }

    fun selectCar(car: CarSpec, paintIndex: Int = _uiState.value.paintIndex) {
        pendingGlActions.add {
            physics.altitudeMeters = 0f
            physics.verticalVelMs = 0f
            physics.thrusterGas = 1f
            physics.isFlightThrusterActive = false
            physics.isThrusterRecharging = false
        }
        _uiState.update {
            it.copy(
                selectedCar = car,
                paintIndex = paintIndex,
                hud = it.hud.copy(
                    hasFlightThrusters = car.hasFlightThrusters,
                    thrusterGasFraction = 1f,
                    isThrusterRecharging = false,
                    isFlightThrusterActive = false,
                    altitudeMeters = 0
                )
            )
        }
        viewModelScope.launch { prefsRepo.saveCarSelection(car.id, paintIndex) }
    }

    fun selectPaint(paintIndex: Int) {
        val carId = _uiState.value.selectedCar.id
        _uiState.update { it.copy(paintIndex = paintIndex) }
        viewModelScope.launch { prefsRepo.saveCarSelection(carId, paintIndex) }
    }

    fun setSteeringMode(mode: SteeringMode) {
        _uiState.update { it.copy(steeringMode = mode) }
        viewModelScope.launch { prefsRepo.saveSteeringMode(mode) }
    }

    fun cycleCameraMode() {
        val modes = CameraMode.entries
        val next = modes[(_uiState.value.cameraMode.ordinal + 1) % modes.size]
        setCameraMode(next)
    }

    fun setCameraMode(mode: CameraMode) {
        _uiState.update { it.copy(cameraMode = mode) }
        viewModelScope.launch { prefsRepo.saveCameraMode(mode) }
    }

    fun setTimePreset(preset: TimePreset) {
        hourOfDay = when (preset) {
            TimePreset.AUTO -> hourOfDay
            TimePreset.DAWN -> 6.2f
            TimePreset.DAY -> 13.0f
            TimePreset.SUNSET -> 19.0f
            TimePreset.NIGHT -> 22.5f
        }
        _uiState.update { it.copy(timePreset = preset) }
    }

    fun setWeatherMode(weather: WeatherMode) {
        _uiState.update { it.copy(weatherMode = weather) }
    }

    fun toggleHeadlights() {
        _uiState.update { it.copy(headlightsOn = !it.headlightsOn) }
    }

    fun toggleSound() {
        val next = !_uiState.value.soundEnabled
        _uiState.update { it.copy(soundEnabled = next) }
        viewModelScope.launch { prefsRepo.saveSoundEnabled(next) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        _uiState.update { it.copy(hapticsEnabled = enabled) }
        viewModelScope.launch { prefsRepo.saveHapticsEnabled(enabled) }
    }

    fun setTrafficDensity(density: TrafficDensity) {
        _uiState.update { it.copy(trafficDensity = density) }
        viewModelScope.launch { prefsRepo.saveTrafficDensity(density) }
    }

    fun setWaypoint(x: Float, y: Float, label: String = "Точка на карте") {
        _uiState.update { it.copy(waypoint = Waypoint(x, y, label)) }
    }

    fun clearWaypoint() {
        _uiState.update { it.copy(waypoint = null) }
    }

    fun teleportTo(x: Float, y: Float) {
        val nearestRoadX = (x / CityWorld.BLOCK_SIZE).roundToInt() * CityWorld.BLOCK_SIZE
        val nearestRoadY = (y / CityWorld.BLOCK_SIZE).roundToInt() * CityWorld.BLOCK_SIZE
        val dx = kotlin.math.abs(x - nearestRoadX)
        val dy = kotlin.math.abs(y - nearestRoadY)
        val spawnX: Float
        val spawnY: Float
        val heading: Float
        if (dx < dy) {
            spawnX = nearestRoadX + CityWorld.LANE_INNER_OFFSET
            spawnY = y
            heading = (-Math.PI * 0.5).toFloat()
        } else {
            spawnX = x
            spawnY = nearestRoadY + CityWorld.LANE_INNER_OFFSET
            heading = 0f
        }
        pendingGlActions.add {
            physics.resetAt(spawnX, spawnY, heading)
            camera.snapTo(spawnX, spawnY)
            traffic.clear()
        }
        _uiState.update { it.copy(overlay = ActiveOverlay.NONE) }
    }

    fun teleportToDistrict(district: DistrictType) {
        val (sx, sy) = world.findDistrictSpawn(district)
        pendingGlActions.add {
            physics.resetAt(sx, sy, 0f)
            camera.snapTo(sx, sy)
            traffic.clear()
        }
        _uiState.update { it.copy(overlay = ActiveOverlay.NONE) }
    }

    fun recoverCarToRoad() {
        teleportTo(physics.x, physics.y)
    }

    fun drainPendingActions() {
        while (true) {
            val action = pendingGlActions.poll() ?: break
            action()
        }
    }

    fun applyGyroSteerIfActive(gyroValue: Float) {
        if (_uiState.value.steeringMode == SteeringMode.TILT) {
            currentInputs = currentInputs.copy(steer = gyroValue.coerceIn(-1f, 1f))
        }
    }

    /**
     * Advance physics, AI traffic, camera, and telemetry for one frame (called on GL thread).
     * Returns impact intensity (> 0f) if haptic vibration should fire.
     */
    fun stepSimulation(dtRaw: Float, viewportMinDimPx: Float): Float {
        drainPendingActions()
        val state = _uiState.value
        if (state.screen != ActiveScreen.DRIVING || state.overlay != ActiveOverlay.NONE) {
            return 0f
        }

        val dt = dtRaw.coerceIn(0.001f, 0.045f)
        simTimeSec += dt

        // Advance day/night cycle smoothly (full 24h in ~6 minutes of driving)
        if (state.timePreset == TimePreset.AUTO) {
            hourOfDay = (hourOfDay + dt * 0.065f) % 24f
        }

        val isRain = state.weatherMode == WeatherMode.RAIN
        physics.step(dt, currentInputs, state.selectedCar, world, isRain)
        traffic.step(dt, physics, world, simTimeSec, state.trafficDensity.maxVehicles)
        camera.update(dt, physics, state.cameraMode, viewportMinDimPx)

        // Check waypoint arrival
        val wp = state.waypoint
        var wpDistMeters: Int? = null
        if (wp != null) {
            val d = hypot(wp.x - physics.x, wp.y - physics.y)
            if (d < 16f) {
                _uiState.update { it.copy(waypoint = null) }
            } else {
                wpDistMeters = d.roundToInt()
            }
        }

        // Track personal records
        val curKmh = physics.speedKmh.roundToInt()
        if (curKmh > savedTopSpeedKmh) savedTopSpeedKmh = curKmh
        if (physics.completedDriftScore > savedBestDrift) {
            savedBestDrift = physics.completedDriftScore
        }

        val totalKm = savedOdometerKm + physics.distanceTraveledMeters / 1000f

        // Sync HUD text/state at ~20 Hz so Compose stays ultra-fast while 3D OpenGL runs at 60fps
        hudSyncAccum += dt
        if (hudSyncAccum >= 0.05f) {
            hudSyncAccum = 0f
            val hInt = hourOfDay.toInt() % 24
            val mInt = ((hourOfDay - hourOfDay.toInt()) * 60f).toInt().coerceIn(0, 59)
            val gearStr = when (physics.gear) {
                -1 -> "R"
                0 -> "N"
                else -> physics.gear.toString()
            }
            val dotsSnapshot = traffic.vehicles.map { it.x to it.y }
            _uiState.update {
                it.copy(
                    hud = HudState(
                        speedKmh = curKmh,
                        rpmFraction = physics.rpmFraction,
                        gearLabel = gearStr,
                        nitroFraction = physics.nitroCharge,
                        hasFlightThrusters = state.selectedCar.hasFlightThrusters,
                        thrusterGasFraction = physics.thrusterGas,
                        isThrusterRecharging = physics.isThrusterRecharging,
                        isFlightThrusterActive = physics.isFlightThrusterActive,
                        altitudeMeters = physics.altitudeMeters.roundToInt(),
                        isDrifting = physics.isDrifting,
                        activeDriftPoints = (physics.currentDriftPoints * physics.driftMultiplier).roundToInt(),
                        driftMultiplier = physics.driftMultiplier,
                        district = world.districtAt(physics.x, physics.y),
                        clockFormatted = String.format("%02d:%02d", hInt, mInt),
                        waypointDistanceMeters = wpDistMeters,
                        playerX = physics.x,
                        playerY = physics.y,
                        playerHeading = physics.heading,
                        totalDistanceKm = totalKm,
                        topSpeedKmh = savedTopSpeedKmh,
                        bestDriftScore = savedBestDrift,
                        trafficDots = dotsSnapshot
                    )
                )
            }
        }

        // Persist odometer/records periodically
        statsPersistAccum += dt
        if (statsPersistAccum >= 12f) {
            statsPersistAccum = 0f
            persistStatsNow()
        }

        // Haptic impact throttling
        val impact = if (state.hapticsEnabled && physics.impactIntensity > 0.22f && simTimeSec - lastImpactCallbackTime > 0.18f) {
            lastImpactCallbackTime = simTimeSec
            physics.impactIntensity
        } else 0f

        return impact
    }

    fun persistStatsNow() {
        val totalKm = savedOdometerKm + physics.distanceTraveledMeters / 1000f
        savedOdometerKm = totalKm
        physics.distanceTraveledMeters = 0f
        viewModelScope.launch {
            prefsRepo.saveStats(savedOdometerKm, savedTopSpeedKmh, savedBestDrift)
        }
    }

    override fun onCleared() {
        persistStatsNow()
        super.onCleared()
    }
}
