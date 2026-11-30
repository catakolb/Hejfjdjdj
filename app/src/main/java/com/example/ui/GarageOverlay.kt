package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CarCatalog
import com.example.data.CarSpec
import com.example.ui.theme.AsphaltDark
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.DriftEmerald
import com.example.ui.theme.EmberOrange
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Landscape 3D Showroom Garage Overlay: leaves the left half crystal-clear so the
 * live OpenGL 3D camera orbits 360° around your sculpted car while you swap cars & metallic paint!
 */
@Composable
fun GarageOverlay(
    currentCar: CarSpec,
    currentPaintIndex: Int,
    onSelectCarAndPaint: (CarSpec, Int) -> Unit,
    onDriveNow: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    val paint = CarCatalog.paintAt(currentPaintIndex)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    0.0f to Color.Transparent,
                    0.46f to ObsidianVoid.copy(alpha = 0.25f),
                    0.58f to ObsidianVoid.copy(alpha = 0.88f),
                    1.0f to ObsidianVoid.copy(alpha = 0.96f)
                )
            )
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Left-side minimal live 3D vehicle nameplate
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianVoid.copy(alpha = 0.72f))
                .border(1.dp, SlateBorder.copy(alpha = 0.75f), RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            if (currentCar.hasFlightThrusters) {
                Text(
                    text = stringResource(R.string.badge_spacex_fly),
                    style = MaterialTheme.typography.labelSmall,
                    color = EmberOrange
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            Text(
                text = currentCar.name,
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
            Text(
                text = "${currentCar.maxSpeedKmh.toInt()} КМ/Ч • ${paint.name}",
                style = MaterialTheme.typography.labelMedium,
                color = NeonCyan
            )
        }

        // Right-side translucent selector panel
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .fillMaxWidth(0.45f)
                .clip(RoundedCornerShape(20.dp))
                .background(AsphaltDark.copy(alpha = 0.88f))
                .border(1.dp, SlateBorder, RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.btn_garage),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = currentCar.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(CarbonSurface)
                        .border(1.dp, SlateBorder, CircleShape)
                        .testTag("garage_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.btn_close),
                        tint = TextPrimary
                    )
                }
            }

            // Metallic Paint Swatches
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${stringResource(R.string.paint_title)}: ${paint.name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(CarCatalog.paints) { idx, finish ->
                        val selected = idx == currentPaintIndex
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(finish.primaryColor)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) NeonCyan else Color.White.copy(alpha = 0.28f),
                                    shape = CircleShape
                                )
                                .clickable { onSelectCarAndPaint(currentCar, idx) }
                                .testTag("paint_swatch_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = finish.name,
                                    tint = if (idx == 1 || idx == 7) ObsidianVoid else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Playable 3D Car List
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 4.dp)
            ) {
                items(CarCatalog.cars, key = { it.id }) { car ->
                    val isSelected = car.id == currentCar.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) CarbonSurface else ObsidianVoid.copy(alpha = 0.55f))
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) NeonCyan else SlateBorder,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectCarAndPaint(car, currentPaintIndex) }
                            .padding(10.dp)
                            .testTag("car_card_${car.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = car.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                if (car.hasFlightThrusters) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(NeonCyan.copy(alpha = 0.16f))
                                            .border(1.dp, NeonCyan.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.hud_fly),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = NeonCyan
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "${car.maxSpeedKmh.toInt()} км/ч",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) NeonCyan else TextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MiniStatBar(stringResource(R.string.stat_speed), car.statSpeed, NeonCyan, Modifier.weight(1f))
                            MiniStatBar(stringResource(R.string.stat_accel), car.statAccel, EmberOrange, Modifier.weight(1f))
                            MiniStatBar(stringResource(R.string.stat_drift), car.statDrift, DriftEmerald, Modifier.weight(1f))
                        }
                    }
                }
            }

            Button(
                onClick = onDriveNow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("garage_confirm_btn"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = ObsidianVoid)
            ) {
                Text(
                    text = stringResource(R.string.btn_drive),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun MiniStatBar(
    label: String,
    value: Float,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Spacer(modifier = Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(SlateBorder.copy(alpha = 0.6f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(value.coerceIn(0.05f, 1f))
                    .fillMaxHeight()
                    .background(color)
            )
        }
    }
}
