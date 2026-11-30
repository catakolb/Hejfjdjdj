package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.game.CameraMode
import com.example.game.GameUiState
import com.example.game.SteeringMode
import com.example.game.TimePreset
import com.example.game.TrafficDensity
import com.example.game.WeatherMode
import com.example.ui.theme.AsphaltDark
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.EmberOrange
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsOverlay(
    uiState: GameUiState,
    onSteeringMode: (SteeringMode) -> Unit,
    onCameraMode: (CameraMode) -> Unit,
    onTimePreset: (TimePreset) -> Unit,
    onWeatherMode: (WeatherMode) -> Unit,
    onTrafficDensity: (TrafficDensity) -> Unit,
    onSoundToggle: () -> Unit,
    onHapticsToggle: (Boolean) -> Unit,
    onRecoverCar: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.88f))
            .safeDrawingPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(AsphaltDark)
                .border(1.dp, SlateBorder, RoundedCornerShape(22.dp))
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.btn_settings),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(CarbonSurface)
                        .border(1.dp, SlateBorder, CircleShape)
                        .testTag("settings_close_btn")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.btn_close), tint = TextPrimary)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Steering Mode
                OptionSection(title = stringResource(R.string.settings_steering)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoicePill(
                            text = stringResource(R.string.steering_stick),
                            selected = uiState.steeringMode == SteeringMode.STICK,
                            tag = "steer_mode_stick",
                            onClick = { onSteeringMode(SteeringMode.STICK) }
                        )
                        ChoicePill(
                            text = stringResource(R.string.steering_buttons),
                            selected = uiState.steeringMode == SteeringMode.BUTTONS,
                            tag = "steer_mode_buttons",
                            onClick = { onSteeringMode(SteeringMode.BUTTONS) }
                        )
                        ChoicePill(
                            text = stringResource(R.string.steering_wheel),
                            selected = uiState.steeringMode == SteeringMode.WHEEL,
                            tag = "steer_mode_wheel",
                            onClick = { onSteeringMode(SteeringMode.WHEEL) }
                        )
                        ChoicePill(
                            text = stringResource(R.string.steering_tilt),
                            selected = uiState.steeringMode == SteeringMode.TILT,
                            tag = "steer_mode_tilt",
                            onClick = { onSteeringMode(SteeringMode.TILT) }
                        )
                    }
                }

                // Time of Day ("когда хочу")
                OptionSection(title = stringResource(R.string.settings_time)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            TimePreset.AUTO to R.string.time_auto,
                            TimePreset.DAWN to R.string.time_dawn,
                            TimePreset.DAY to R.string.time_day,
                            TimePreset.SUNSET to R.string.time_sunset,
                            TimePreset.NIGHT to R.string.time_night
                        ).forEach { (preset, labelRes) ->
                            ChoicePill(
                                text = stringResource(labelRes),
                                selected = uiState.timePreset == preset,
                                tag = "time_${preset.name}",
                                onClick = { onTimePreset(preset) }
                            )
                        }
                    }
                }

                // Weather
                OptionSection(title = stringResource(R.string.settings_weather)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            WeatherMode.CLEAR to R.string.weather_clear,
                            WeatherMode.RAIN to R.string.weather_rain,
                            WeatherMode.FOG to R.string.weather_fog
                        ).forEach { (weather, labelRes) ->
                            ChoicePill(
                                text = stringResource(labelRes),
                                selected = uiState.weatherMode == weather,
                                tag = "weather_${weather.name}",
                                onClick = { onWeatherMode(weather) }
                            )
                        }
                    }
                }

                // Camera Mode
                OptionSection(title = stringResource(R.string.settings_camera)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            CameraMode.DYNAMIC to R.string.camera_dynamic,
                            CameraMode.CLOSE to R.string.camera_close,
                            CameraMode.WIDE to R.string.camera_wide
                        ).forEach { (cam, labelRes) ->
                            ChoicePill(
                                text = stringResource(labelRes),
                                selected = uiState.cameraMode == cam,
                                tag = "camera_${cam.name}",
                                onClick = { onCameraMode(cam) }
                            )
                        }
                    }
                }

                // Traffic Density
                OptionSection(title = stringResource(R.string.settings_traffic)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TrafficDensity.entries.forEach { density ->
                            ChoicePill(
                                text = density.label,
                                selected = uiState.trafficDensity == density,
                                tag = "traffic_${density.name}",
                                onClick = { onTrafficDensity(density) }
                            )
                        }
                    }
                }

                // Audio & Haptics Switches
                ToggleRow(
                    title = stringResource(R.string.settings_audio),
                    checked = uiState.soundEnabled,
                    tag = "switch_audio",
                    onCheckedChange = { onSoundToggle() }
                )
                ToggleRow(
                    title = stringResource(R.string.settings_haptics),
                    checked = uiState.hapticsEnabled,
                    tag = "switch_haptics",
                    onCheckedChange = onHapticsToggle
                )

                // Recover car to nearest clean road
                Button(
                    onClick = onRecoverCar,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("recover_car_btn"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmberOrange, contentColor = ObsidianVoid)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(stringResource(R.string.btn_reset_car), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun OptionSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextSecondary
        )
        content()
    }
}

@Composable
private fun ChoicePill(
    text: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) NeonCyan.copy(alpha = 0.22f) else CarbonSurface)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) NeonCyan else SlateBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag(tag)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) NeonCyan else TextPrimary
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CarbonSurface)
            .border(1.dp, SlateBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianVoid,
                checkedTrackColor = NeonCyan
            )
        )
    }
}
