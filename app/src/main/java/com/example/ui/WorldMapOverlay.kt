package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.game.Waypoint
import com.example.game.world.CityWorld
import com.example.game.world.DistrictType
import com.example.ui.theme.AsphaltDark
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.DriftEmerald
import com.example.ui.theme.EmberOrange
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WorldMapOverlay(
    world: CityWorld,
    playerX: Float,
    playerY: Float,
    playerHeading: Float,
    activeWaypoint: Waypoint?,
    onSetWaypoint: (Float, Float) -> Unit,
    onClearWaypoint: () -> Unit,
    onTeleport: (Float, Float) -> Unit,
    onTeleportDistrict: (DistrictType) -> Unit,
    onClose: () -> Unit
) {
    BackHandler { onClose() }

    var mapCenterX by remember { mutableFloatStateOf(playerX) }
    var mapCenterY by remember { mutableFloatStateOf(playerY) }
    var selectedPin by remember { mutableStateOf<Offset?>(activeWaypoint?.let { Offset(it.x, it.y) }) }
    val pxPerMeter = 0.55f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.95f))
            .safeDrawingPadding()
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.btn_map),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = stringResource(R.string.map_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                IconButton(
                    onClick = {
                        mapCenterX = playerX
                        mapCenterY = playerY
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(CarbonSurface)
                        .border(1.dp, SlateBorder, CircleShape)
                        .testTag("map_recenter_btn")
                ) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = NeonCyan)
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(CarbonSurface)
                        .border(1.dp, SlateBorder, CircleShape)
                        .testTag("map_close_btn")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.btn_close), tint = TextPrimary)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick district teleport bar
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val districts = listOf(
                    DistrictType.DOWNTOWN to R.string.district_downtown,
                    DistrictType.HIGHWAY to R.string.district_highway,
                    DistrictType.MIDTOWN to R.string.district_midtown,
                    DistrictType.PARK_WATERFRONT to R.string.district_park,
                    DistrictType.INDUSTRIAL to R.string.district_industrial
                )
                items(districts) { (type, strRes) ->
                    FilterChip(
                        selected = false,
                        onClick = { onTeleportDistrict(type) },
                        label = {
                            Text(
                                text = stringResource(strRes),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = NeonCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = CarbonSurface,
                            labelColor = TextPrimary
                        ),
                        modifier = Modifier.testTag("district_jump_${type.name}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Interactive pannable & tappable infinite city map
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0A0F1A))
                    .border(1.5.dp, SlateBorder, RoundedCornerShape(18.dp))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            mapCenterX -= dragAmount.x / pxPerMeter
                            mapCenterY -= dragAmount.y / pxPerMeter
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { tapOffset ->
                            val worldX = mapCenterX + (tapOffset.x - size.width * 0.5f) / pxPerMeter
                            val worldY = mapCenterY + (tapOffset.y - size.height * 0.5f) / pxPerMeter
                            selectedPin = Offset(worldX, worldY)
                        }
                    }
                    .testTag("interactive_world_map")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val halfW = size.width * 0.5f
                    val halfH = size.height * 0.5f
                    fun toMx(wx: Float) = (wx - mapCenterX) * pxPerMeter + halfW
                    fun toMy(wy: Float) = (wy - mapCenterY) * pxPerMeter + halfH

                    val minBx = world.blockCoord(mapCenterX - halfW / pxPerMeter - 140f)
                    val maxBx = world.blockCoord(mapCenterX + halfW / pxPerMeter + 140f)
                    val minBy = world.blockCoord(mapCenterY - halfH / pxPerMeter - 140f)
                    val maxBy = world.blockCoord(mapCenterY + halfH / pxPerMeter + 140f)

                    for (by in minBy..maxBy) {
                        for (bx in minBx..maxBx) {
                            val block = world.getBlock(bx, by)
                            val left = toMx(bx * CityWorld.BLOCK_SIZE + CityWorld.ROAD_HALF)
                            val top = toMy(by * CityWorld.BLOCK_SIZE + CityWorld.ROAD_HALF)
                            val bSz = (CityWorld.BLOCK_SIZE - CityWorld.ROAD_WIDTH) * pxPerMeter
                            val color = when {
                                block.isPark -> Color(0xFF14532D)
                                block.district == DistrictType.HIGHWAY -> Color(0xFF1E3A5F)
                                block.isDriftPlaza -> Color(0xFF334155)
                                block.district == DistrictType.DOWNTOWN -> Color(0xFF1E293B)
                                block.district == DistrictType.MIDTOWN -> Color(0xFF2B2624)
                                else -> Color(0xFF252A33)
                            }
                            drawRect(color, Offset(left, top), Size(bSz, bSz))

                            block.waterPool?.let { pool ->
                                drawRect(
                                    color = Color(0xFF0284C7),
                                    topLeft = Offset(toMx(pool.left), toMy(pool.top)),
                                    size = Size((pool.right - pool.left) * pxPerMeter, (pool.bottom - pool.top) * pxPerMeter)
                                )
                            }

                            for (r in block.stuntRamps) {
                                drawCircle(
                                    color = DriftEmerald,
                                    radius = 4f,
                                    center = Offset(toMx(r.centerX), toMy(r.centerY))
                                )
                            }
                        }
                    }

                    // Active pin & GPS route vector
                    selectedPin?.let { pin ->
                        val px = toMx(pin.x)
                        val py = toMy(pin.y)
                        val carSx = toMx(playerX)
                        val carSy = toMy(playerY)
                        drawLine(
                            color = NeonCyan.copy(alpha = 0.65f),
                            start = Offset(carSx, carSy),
                            end = Offset(px, py),
                            strokeWidth = 3f
                        )
                        drawCircle(EmberOrange.copy(alpha = 0.25f), radius = 22f, center = Offset(px, py))
                        drawCircle(EmberOrange, radius = 9f, center = Offset(px, py), style = Stroke(width = 3f))
                        drawCircle(Color.White, radius = 4f, center = Offset(px, py))
                    }

                    // Player directional marker
                    val psx = toMx(playerX)
                    val psy = toMy(playerY)
                    val tipX = psx + cos(playerHeading) * 14f
                    val tipY = psy + sin(playerHeading) * 14f
                    val leftX = psx + cos(playerHeading + 2.4f) * 10f
                    val leftY = psy + sin(playerHeading + 2.4f) * 10f
                    val rightX = psx + cos(playerHeading - 2.4f) * 10f
                    val rightY = psy + sin(playerHeading - 2.4f) * 10f
                    val arrow = Path().apply {
                        moveTo(tipX, tipY)
                        lineTo(leftX, leftY)
                        lineTo(rightX, rightY)
                        close()
                    }
                    drawCircle(NeonCyan.copy(alpha = 0.25f), radius = 20f, center = Offset(psx, psy))
                    drawPath(arrow, color = NeonCyan)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Map Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (activeWaypoint != null) {
                    OutlinedButton(
                        onClick = {
                            onClearWaypoint()
                            selectedPin = null
                        },
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("map_clear_gps_btn"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                        border = androidx.compose.foundation.BorderStroke(1.dp, SlateBorder)
                    ) {
                        Text(stringResource(R.string.btn_clear_gps), style = MaterialTheme.typography.labelLarge)
                    }
                }

                Button(
                    onClick = {
                        selectedPin?.let { pin ->
                            onSetWaypoint(pin.x, pin.y)
                            onClose()
                        }
                    },
                    enabled = selectedPin != null,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("map_set_gps_btn"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = ObsidianVoid)
                ) {
                    Icon(Icons.Rounded.NearMe, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.btn_set_gps), style = MaterialTheme.typography.labelLarge)
                }

                Button(
                    onClick = {
                        selectedPin?.let { pin ->
                            onTeleport(pin.x, pin.y)
                        }
                    },
                    enabled = selectedPin != null,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("map_teleport_btn"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DriftEmerald, contentColor = ObsidianVoid)
                ) {
                    Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.btn_teleport), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
