package com.example.game

import com.example.data.CarCatalog
import com.example.data.CarSpec
import com.example.game.world.DistrictType

enum class ActiveScreen {
    TITLE,
    DRIVING
}

enum class ActiveOverlay {
    NONE,
    GARAGE,
    MAP,
    SETTINGS
}

enum class SteeringMode {
    STICK,
    BUTTONS,
    WHEEL,
    TILT
}

enum class CameraMode {
    DYNAMIC,
    CLOSE,
    WIDE
}

enum class TimePreset {
    AUTO,
    DAWN,
    DAY,
    SUNSET,
    NIGHT
}

enum class WeatherMode {
    CLEAR,
    RAIN,
    FOG
}

enum class TrafficDensity(val maxVehicles: Int, val label: String) {
    LOW(10, "Мало"),
    NORMAL(20, "Обычно"),
    DENSE(32, "Плотно")
}

data class Waypoint(
    val x: Float,
    val y: Float,
    val label: String
)

data class HudState(
    val speedKmh: Int = 0,
    val rpmFraction: Float = 0.1f,
    val gearLabel: String = "N",
    val nitroFraction: Float = 1f,
    val hasFlightThrusters: Boolean = false,
    val thrusterGasFraction: Float = 1f,
    val isThrusterRecharging: Boolean = false,
    val isFlightThrusterActive: Boolean = false,
    val altitudeMeters: Int = 0,
    val isDrifting: Boolean = false,
    val activeDriftPoints: Int = 0,
    val driftMultiplier: Float = 1f,
    val district: DistrictType = DistrictType.DOWNTOWN,
    val clockFormatted: String = "21:30",
    val waypointDistanceMeters: Int? = null,
    val playerX: Float = 0f,
    val playerY: Float = 0f,
    val playerHeading: Float = 0f,
    val totalDistanceKm: Float = 0f,
    val topSpeedKmh: Int = 0,
    val bestDriftScore: Int = 0,
    val trafficDots: List<Pair<Float, Float>> = emptyList()
)

data class GameUiState(
    val screen: ActiveScreen = ActiveScreen.TITLE,
    val overlay: ActiveOverlay = ActiveOverlay.NONE,
    val hasStartedSession: Boolean = false,
    val selectedCar: CarSpec = CarCatalog.cars.first(),
    val paintIndex: Int = 6,
    val steeringMode: SteeringMode = SteeringMode.STICK,
    val cameraMode: CameraMode = CameraMode.DYNAMIC,
    val timePreset: TimePreset = TimePreset.AUTO,
    val weatherMode: WeatherMode = WeatherMode.CLEAR,
    val headlightsOn: Boolean = true,
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val trafficDensity: TrafficDensity = TrafficDensity.NORMAL,
    val waypoint: Waypoint? = null,
    val hud: HudState = HudState()
)
