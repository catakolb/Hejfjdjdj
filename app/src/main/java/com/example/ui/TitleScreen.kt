package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CarCatalog
import com.example.game.GameUiState
import com.example.ui.theme.AsphaltDark
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.DriftEmerald
import com.example.ui.theme.EmberOrange
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun TitleScreen(
    uiState: GameUiState,
    onDriveClick: () -> Unit,
    onGarageClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val paint = CarCatalog.paintAt(uiState.paintIndex)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid)
    ) {
        // Full-bleed atmospheric night city hero photography
        Image(
            painter = painterResource(id = R.drawable.img_city_hero_1796035207476),
            contentDescription = stringResource(R.string.cd_hero_banner),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Cinematic dark vignette gradient scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to ObsidianVoid.copy(alpha = 0.72f),
                        0.42f to ObsidianVoid.copy(alpha = 0.34f),
                        0.76f to ObsidianVoid.copy(alpha = 0.86f),
                        1f to ObsidianVoid.copy(alpha = 0.98f)
                    )
                )
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp)
        ) {
            val isWide = maxWidth > maxHeight

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 24.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        BrandLockup()
                        Spacer(modifier = Modifier.height(20.dp))
                        StatsRow(uiState)
                    }
                    Column(
                        modifier = Modifier.widthIn(min = 260.dp, max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SelectedCarBadge(
                            carName = uiState.selectedCar.name,
                            carSubtitle = uiState.selectedCar.subtitle,
                            paintColor = paint.primaryColor
                        )
                        ActionButtons(
                            hasStarted = uiState.hasStartedSession,
                            onDriveClick = onDriveClick,
                            onGarageClick = onGarageClick,
                            onSettingsClick = onSettingsClick
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    BrandLockup()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp)
                            .align(Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        StatsRow(uiState)
                        SelectedCarBadge(
                            carName = uiState.selectedCar.name,
                            carSubtitle = uiState.selectedCar.subtitle,
                            paintColor = paint.primaryColor
                        )
                        ActionButtons(
                            hasStarted = uiState.hasStartedSession,
                            onDriveClick = onDriveClick,
                            onGarageClick = onGarageClick,
                            onSettingsClick = onSettingsClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandLockup() {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        Brush.verticalGradient(listOf(NeonCyan, EmberOrange))
                    )
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.tagline),
                style = MaterialTheme.typography.labelMedium,
                color = NeonCyan,
                letterSpacing = 2.sp
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = TextPrimary)) { append("METRO") }
                withStyle(SpanStyle(color = NeonCyan)) { append("DRIVE") }
            },
            style = MaterialTheme.typography.displayLarge
        )
    }
}

@Composable
private fun StatsRow(uiState: GameUiState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatCard(
            label = stringResource(R.string.stat_odometer),
            value = String.format("%.1f км", uiState.hud.totalDistanceKm),
            accent = NeonCyan,
            modifier = Modifier.weight(1f)
        )
        StatCard(
            label = stringResource(R.string.stat_top_speed),
            value = "${uiState.hud.topSpeedKmh} км/ч",
            accent = EmberOrange,
            modifier = Modifier.weight(1f)
        )
        StatCard(
            label = stringResource(R.string.stat_best_drift),
            value = "${uiState.hud.bestDriftScore}",
            accent = DriftEmerald,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(AsphaltDark.copy(alpha = 0.78f))
            .border(1.dp, SlateBorder.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = accent,
            maxLines = 1
        )
    }
}

@Composable
private fun SelectedCarBadge(
    carName: String,
    carSubtitle: String,
    paintColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CarbonSurface.copy(alpha = 0.82f))
            .border(1.dp, SlateBorder.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(paintColor)
                .border(1.5.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Speed,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = carName,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Text(
                text = carSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ActionButtons(
    hasStarted: Boolean,
    onDriveClick: () -> Unit,
    onGarageClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = onDriveClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("drive_button"),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = NeonCyan,
                contentColor = ObsidianVoid
            )
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(if (hasStarted) R.string.btn_continue else R.string.btn_drive),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                letterSpacing = 1.5.sp
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onGarageClick,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("garage_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = AsphaltDark.copy(alpha = 0.78f),
                    contentColor = TextPrimary
                ),
                border = androidx.compose.foundation.BorderStroke(1.dp, SlateBorder)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DirectionsCar,
                    contentDescription = null,
                    tint = NeonCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.btn_garage),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            OutlinedButton(
                onClick = onSettingsClick,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .testTag("settings_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = AsphaltDark.copy(alpha = 0.78f),
                    contentColor = TextPrimary
                ),
                border = androidx.compose.foundation.BorderStroke(1.dp, SlateBorder)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    tint = EmberOrange,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.btn_settings),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
