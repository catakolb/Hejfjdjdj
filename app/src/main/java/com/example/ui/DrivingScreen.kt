package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.FlightTakeoff
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.game.ActiveOverlay
import com.example.game.DrivingViewModel
import com.example.game.GameUiState
import com.example.game.SteeringMode
import com.example.game.sim.DrivingInputs
import com.example.game.world.DistrictType
import com.example.ui.theme.AmberGold
import com.example.ui.theme.AsphaltDark
import com.example.ui.theme.DriftEmerald
import com.example.ui.theme.EmberOrange
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RedlineCrimson
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.TextPrimary

/**
 * Landscape widescreen racing HUD layered over the live hardware-accelerated 3D OpenGL viewport.
 */
@Composable
fun DrivingHudOverlay(
    viewModel: DrivingViewModel,
    uiState: GameUiState
) {
    BackHandler {
        if (uiState.overlay != ActiveOverlay.NONE) {
            viewModel.closeOverlay()
        } else {
            viewModel.returnToTitle()
        }
    }

    var leftHeld by remember { mutableStateOf(false) }
    var rightHeld by remember { mutableStateOf(false) }
    var gasHeld by remember { mutableStateOf(false) }
    var brakeHeld by remember { mutableStateOf(false) }
    var handbrakeHeld by remember { mutableStateOf(false) }
    var nitroHeld by remember { mutableStateOf(false) }
    var flyThrusterHeld by remember { mutableStateOf(false) }
    var wheelSteer by remember { mutableFloatStateOf(0f) }
    var stickX by remember { mutableFloatStateOf(0f) }
    var stickY by remember { mutableFloatStateOf(0f) }
    var stickSpin by remember { mutableFloatStateOf(0f) }

    fun pushInputs() {
        val steerVal = when (uiState.steeringMode) {
            SteeringMode.STICK -> stickX
            SteeringMode.BUTTONS -> (if (rightHeld) 1f else 0f) - (if (leftHeld) 1f else 0f)
            SteeringMode.WHEEL -> wheelSteer
            SteeringMode.TILT -> viewModel.currentInputs.steer
        }
        viewModel.currentInputs = DrivingInputs(
            throttle = if (gasHeld) 1f else 0f,
            brake = if (brakeHeld) 1f else 0f,
            steer = steerVal,
            stickY = if (uiState.steeringMode == SteeringMode.STICK) stickY else 0f,
            stickSpin = if (uiState.steeringMode == SteeringMode.STICK) stickSpin else 0f,
            handbrake = handbrakeHeld,
            nitro = nitroHeld,
            flyThruster = flyThrusterHeld && uiState.selectedCar.hasFlightThrusters
        )
    }

    val districtLabel = when (uiState.hud.district) {
        DistrictType.DOWNTOWN -> stringResource(R.string.district_downtown)
        DistrictType.HIGHWAY -> stringResource(R.string.district_highway)
        DistrictType.MIDTOWN -> stringResource(R.string.district_midtown)
        DistrictType.PARK_WATERFRONT -> stringResource(R.string.district_park)
        DistrictType.INDUSTRIAL -> stringResource(R.string.district_industrial)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("driving_hud_root")
    ) {
        // Top-Left: Circular Open-World Radar Minimap + District & Clock
        MinimapRadar(
            world = viewModel.world,
            playerX = uiState.hud.playerX,
            playerY = uiState.hud.playerY,
            playerHeading = uiState.hud.playerHeading,
            trafficDots = uiState.hud.trafficDots,
            waypoint = uiState.waypoint,
            districtName = districtLabel,
            clockFormatted = uiState.hud.clockFormatted,
            onMapClick = { viewModel.openOverlay(ActiveOverlay.MAP) },
            modifier = Modifier.align(Alignment.TopStart)
        )

        // Top-Center: Active GPS Waypoint distance & Drift combo banner
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            uiState.hud.waypointDistanceMeters?.let { distM ->
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianVoid.copy(alpha = 0.78f))
                        .border(1.dp, NeonCyan.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NearMe,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (distM >= 1000) String.format("%.1f км", distM / 1000f) else "$distM м",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                }
            }

            AnimatedVisibility(
                visible = uiState.hud.isDrifting && uiState.hud.activeDriftPoints > 15,
                enter = fadeIn() + scaleIn(initialScale = 0.85f),
                exit = fadeOut() + scaleOut(targetScale = 0.85f)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(ObsidianVoid.copy(alpha = 0.84f))
                        .border(1.5.dp, DriftEmerald, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.hud_drift),
                        style = MaterialTheme.typography.labelLarge,
                        color = DriftEmerald
                    )
                    Text(
                        text = "+${uiState.hud.activeDriftPoints}",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = String.format("x%.1f", uiState.hud.driftMultiplier),
                        style = MaterialTheme.typography.labelMedium,
                        color = EmberOrange
                    )
                }
            }
        }

        // Top-Right: Compact Landscape Action Strip
        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HudIconButton(
                icon = Icons.Rounded.Highlight,
                contentDesc = stringResource(R.string.cd_headlights),
                tag = "hud_headlights_btn",
                active = uiState.headlightsOn,
                onClick = { viewModel.toggleHeadlights() }
            )
            HudIconButton(
                icon = Icons.Rounded.Videocam,
                contentDesc = stringResource(R.string.cd_camera),
                tag = "hud_camera_btn",
                active = false,
                onClick = { viewModel.cycleCameraMode() }
            )
            HudIconButton(
                icon = if (uiState.soundEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                contentDesc = stringResource(R.string.cd_sound),
                tag = "hud_sound_btn",
                active = uiState.soundEnabled,
                onClick = { viewModel.toggleSound() }
            )
            HudIconButton(
                icon = Icons.Rounded.DirectionsCar,
                contentDesc = stringResource(R.string.cd_garage),
                tag = "hud_garage_btn",
                active = false,
                onClick = { viewModel.openOverlay(ActiveOverlay.GARAGE) }
            )
            HudIconButton(
                icon = Icons.Rounded.Settings,
                contentDesc = stringResource(R.string.cd_menu),
                tag = "hud_settings_btn",
                active = false,
                onClick = { viewModel.openOverlay(ActiveOverlay.SETTINGS) }
            )
            HudIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDesc = stringResource(R.string.btn_close),
                tag = "hud_exit_btn",
                active = false,
                onClick = { viewModel.returnToTitle() }
            )
        }

        // Bottom Widescreen Controls + Center Tachometer/Speedometer Cluster
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            // Bottom-Left: Horn + Steering (Buttons / Wheel / Gyro)
            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HoldableControlPad(
                    label = null,
                    icon = Icons.Rounded.Campaign,
                    contentDesc = stringResource(R.string.cd_horn),
                    tag = "horn_button",
                    accentColor = EmberOrange,
                    width = 54.dp,
                    height = 48.dp,
                    cornerRadius = 14.dp,
                    onPressedChanged = { viewModel.hornPressed = it }
                )

                when (uiState.steeringMode) {
                    SteeringMode.STICK -> {
                        VirtualThumbStick(
                            sizeDp = 136.dp,
                            onStickChanged = { sx, sy, spin ->
                                stickX = sx
                                stickY = sy
                                stickSpin = spin
                                pushInputs()
                            }
                        )
                    }
                    SteeringMode.BUTTONS -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            HoldableControlPad(
                                label = null,
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDesc = stringResource(R.string.cd_steer_left),
                                tag = "steer_left_btn",
                                accentColor = NeonCyan,
                                width = 86.dp,
                                height = 74.dp,
                                onPressedChanged = {
                                    leftHeld = it
                                    pushInputs()
                                }
                            )
                            HoldableControlPad(
                                label = null,
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDesc = stringResource(R.string.cd_steer_right),
                                tag = "steer_right_btn",
                                accentColor = NeonCyan,
                                width = 86.dp,
                                height = 74.dp,
                                onPressedChanged = {
                                    rightHeld = it
                                    pushInputs()
                                }
                            )
                        }
                    }
                    SteeringMode.WHEEL -> {
                        VirtualSteeringWheel(
                            sizeDp = 144.dp,
                            onSteerChanged = {
                                wheelSteer = it
                                pushInputs()
                            }
                        )
                    }
                    SteeringMode.TILT -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(AsphaltDark.copy(alpha = 0.72f))
                                .border(1.dp, NeonCyan.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "ГИРОСКОП АКТИВЕН",
                                style = MaterialTheme.typography.labelMedium,
                                color = NeonCyan
                            )
                        }
                    }
                }
            }

            // Bottom-Center: Realistic Automotive Tachometer + Digital KM/H + Gear + Nitro
            SpeedometerCluster(hud = uiState.hud)

            // Bottom-Right: Drift Handbrake, Nitro Boost, Brake/Reverse, and Gas Pedal
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (uiState.selectedCar.hasFlightThrusters) {
                        val lowPressure = uiState.hud.thrusterGasFraction < 0.18f && !uiState.hud.isFlightThrusterActive
                        HoldableControlPad(
                            label = stringResource(R.string.hud_fly),
                            icon = Icons.Rounded.FlightTakeoff,
                            contentDesc = stringResource(R.string.cd_fly_thruster),
                            tag = "fly_thruster_btn",
                            accentColor = if (lowPressure) AmberGold else NeonCyan,
                            width = 88.dp,
                            height = 54.dp,
                            cornerRadius = 14.dp,
                            onPressedChanged = {
                                flyThrusterHeld = it
                                pushInputs()
                            }
                        )
                    }
                    HoldableControlPad(
                        label = "DRIFT",
                        icon = null,
                        contentDesc = stringResource(R.string.cd_handbrake),
                        tag = "handbrake_btn",
                        accentColor = DriftEmerald,
                        width = 74.dp,
                        height = 48.dp,
                        cornerRadius = 14.dp,
                        onPressedChanged = {
                            handbrakeHeld = it
                            pushInputs()
                        }
                    )
                    HoldableControlPad(
                        label = "N2O",
                        icon = Icons.Rounded.Bolt,
                        contentDesc = stringResource(R.string.cd_nitro),
                        tag = "nitro_btn",
                        accentColor = NeonCyan,
                        width = 80.dp,
                        height = 48.dp,
                        cornerRadius = 14.dp,
                        onPressedChanged = {
                            nitroHeld = it
                            pushInputs()
                        }
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    HoldableControlPad(
                        label = "ТОРМОЗ",
                        icon = null,
                        contentDesc = stringResource(R.string.cd_brake),
                        tag = "brake_pedal_btn",
                        accentColor = RedlineCrimson,
                        width = 84.dp,
                        height = 76.dp,
                        onPressedChanged = {
                            brakeHeld = it
                            pushInputs()
                        }
                    )
                    HoldableControlPad(
                        label = "ГАЗ",
                        icon = null,
                        contentDesc = stringResource(R.string.cd_gas),
                        tag = "gas_pedal_btn",
                        accentColor = NeonCyan,
                        width = 84.dp,
                        height = 108.dp,
                        onPressedChanged = {
                            gasHeld = it
                            pushInputs()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HudIconButton(
    icon: ImageVector,
    contentDesc: String,
    tag: String,
    active: Boolean,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(
                if (active) NeonCyan.copy(alpha = 0.24f)
                else ObsidianVoid.copy(alpha = 0.72f)
            )
            .border(
                width = 1.dp,
                color = if (active) NeonCyan else SlateBorder.copy(alpha = 0.85f),
                shape = CircleShape
            )
            .testTag(tag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = if (active) NeonCyan else TextPrimary,
            modifier = Modifier.size(22.dp)
        )
    }
}
