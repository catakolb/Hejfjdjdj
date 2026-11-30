package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.game.CameraMode
import com.example.game.SteeringMode
import com.example.game.TrafficDensity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.driveDataStore: DataStore<Preferences> by preferencesDataStore(name = "metrodrive_prefs")

data class DrivePreferences(
    val selectedCarId: String = "apex_gtr",
    val paintIndex: Int = 6,
    val steeringMode: SteeringMode = SteeringMode.BUTTONS,
    val cameraMode: CameraMode = CameraMode.DYNAMIC,
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val trafficDensity: TrafficDensity = TrafficDensity.NORMAL,
    val totalDistanceKm: Float = 0f,
    val topSpeedKmh: Int = 0,
    val bestDriftScore: Int = 0
)

class DrivePreferencesRepository(private val context: Context) {

    private object Keys {
        val CAR_ID = stringPreferencesKey("selected_car_id")
        val PAINT_INDEX = intPreferencesKey("paint_index")
        val STEERING_MODE = stringPreferencesKey("steering_mode")
        val CAMERA_MODE = stringPreferencesKey("camera_mode")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val TRAFFIC_DENSITY = stringPreferencesKey("traffic_density")
        val TOTAL_DISTANCE_KM = floatPreferencesKey("total_distance_km")
        val TOP_SPEED_KMH = intPreferencesKey("top_speed_kmh")
        val BEST_DRIFT_SCORE = intPreferencesKey("best_drift_score")
    }

    val preferencesFlow: Flow<DrivePreferences> = context.driveDataStore.data.map { prefs ->
        DrivePreferences(
            selectedCarId = prefs[Keys.CAR_ID] ?: "apex_gtr",
            paintIndex = prefs[Keys.PAINT_INDEX] ?: 6,
            steeringMode = prefs[Keys.STEERING_MODE]?.let {
                runCatching { SteeringMode.valueOf(it) }.getOrNull()
            } ?: SteeringMode.BUTTONS,
            cameraMode = prefs[Keys.CAMERA_MODE]?.let {
                runCatching { CameraMode.valueOf(it) }.getOrNull()
            } ?: CameraMode.DYNAMIC,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            trafficDensity = prefs[Keys.TRAFFIC_DENSITY]?.let {
                runCatching { TrafficDensity.valueOf(it) }.getOrNull()
            } ?: TrafficDensity.NORMAL,
            totalDistanceKm = prefs[Keys.TOTAL_DISTANCE_KM] ?: 0f,
            topSpeedKmh = prefs[Keys.TOP_SPEED_KMH] ?: 0,
            bestDriftScore = prefs[Keys.BEST_DRIFT_SCORE] ?: 0
        )
    }

    suspend fun saveCarSelection(carId: String, paintIndex: Int) {
        context.driveDataStore.edit {
            it[Keys.CAR_ID] = carId
            it[Keys.PAINT_INDEX] = paintIndex
        }
    }

    suspend fun saveSteeringMode(mode: SteeringMode) {
        context.driveDataStore.edit { it[Keys.STEERING_MODE] = mode.name }
    }

    suspend fun saveCameraMode(mode: CameraMode) {
        context.driveDataStore.edit { it[Keys.CAMERA_MODE] = mode.name }
    }

    suspend fun saveSoundEnabled(enabled: Boolean) {
        context.driveDataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun saveHapticsEnabled(enabled: Boolean) {
        context.driveDataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun saveTrafficDensity(density: TrafficDensity) {
        context.driveDataStore.edit { it[Keys.TRAFFIC_DENSITY] = density.name }
    }

    suspend fun saveStats(totalDistanceKm: Float, topSpeedKmh: Int, bestDriftScore: Int) {
        context.driveDataStore.edit {
            it[Keys.TOTAL_DISTANCE_KM] = totalDistanceKm
            it[Keys.TOP_SPEED_KMH] = topSpeedKmh
            it[Keys.BEST_DRIFT_SCORE] = bestDriftScore
        }
    }
}
