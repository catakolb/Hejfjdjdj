package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val MetroDriveDarkScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = DeepCyan,
    onPrimaryContainer = TextPrimary,
    secondary = EmberOrange,
    onSecondary = ObsidianVoid,
    secondaryContainer = SteelPanel,
    onSecondaryContainer = TextPrimary,
    tertiary = DriftEmerald,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = AsphaltDark,
    onSurface = TextPrimary,
    surfaceVariant = CarbonSurface,
    onSurfaceVariant = TextSecondary,
    outline = SlateBorder,
    error = RedlineCrimson,
    onError = TextPrimary
)

@Composable
fun MetroDriveTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MetroDriveDarkScheme,
        typography = MetroDriveTypography,
        content = content
    )
}
