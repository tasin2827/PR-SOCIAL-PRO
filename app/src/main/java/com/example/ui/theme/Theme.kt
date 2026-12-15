package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val ButtonBlueLight = Color(0xFF3B82F6)
val ButtonBlueDeep = Color(0xFF1D4ED8)
val ButtonBlueNavy = Color(0xFF0F172A)
val ButtonBlueGlow = Color(0xFF60A5FA)
val ChipSlateBorder = Color(0xFF334155)
val DashboardCardColor = Color(0xFF0D1322)
val DashboardCardBorder = Color(0xFF2563EB).copy(alpha = 0.35f)

val ButtonBlueGradient = Brush.horizontalGradient(
    colors = listOf(ButtonBlueLight, ButtonBlueDeep, ButtonBlueNavy)
)

val ButtonBlueBorder = Brush.linearGradient(
    colors = listOf(
        ButtonBlueGlow.copy(alpha = 0.35f),
        ButtonBlueDeep.copy(alpha = 0.35f)
    )
)

private val ObsidianColorScheme = darkColorScheme(
    primary = SunsetOrange,
    onPrimary = TextPrimary,
    secondary = FlameOrange,
    onSecondary = TextPrimary,
    tertiary = SunsetGold,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = ObsidianCardSolid,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianCardElevated,
    onSurfaceVariant = TextSecondary,
    error = CrimsonError,
    onError = TextPrimary,
    outline = BorderOrange
)

private val ObsidianShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp)
)

@Composable
fun PRSocialProTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ObsidianColorScheme,
        typography = PRSocialTypography,
        shapes = ObsidianShapes,
        content = content
    )
}
