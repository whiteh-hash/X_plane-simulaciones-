package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val VertilColorScheme = darkColorScheme(
    primary = AviationOrange,
    onPrimary = DeepCockpitNavy,
    secondary = TelemetryCyan,
    onSecondary = DeepCockpitNavy,
    tertiary = AviationAmber,
    background = DeepCockpitNavy,
    onBackground = TextPrimary,
    surface = PanelNavy,
    onSurface = TextPrimary,
    surfaceVariant = CardNavy,
    onSurfaceVariant = TextSecondary,
    outline = BezelBorder,
    error = AlertRed
)

@Composable
fun VertilFlightTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VertilColorScheme,
        typography = AppTypography,
        content = content
    )
}
