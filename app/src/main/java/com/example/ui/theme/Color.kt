package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val ObsidianBackground = Color(0xFF060913)
val ObsidianCard = Color(0xFF0F172A).copy(alpha = 0.94f)
val ObsidianCardSolid = Color(0xFF0F172A)
val ObsidianCardElevated = Color(0xFF162033)

val SunsetOrange = Color(0xFF3B82F6)
val FlameOrange = Color(0xFF2563EB)
val DeepCrimson = Color(0xFF1D4ED8)
val NeonRedGlow = Color(0xFF60A5FA)
val SunsetGold = Color(0xFFFBBF24)
val BorderOrange = Color(0xFF2563EB).copy(alpha = 0.38f)

val SunsetBorderBrush = Brush.linearGradient(
    colors = listOf(
        Color(0xFF2563EB).copy(alpha = 0.42f),
        Color(0xFF60A5FA).copy(alpha = 0.16f)
    )
)

val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFFCBD5E1)
val TextMuted = Color(0xFF94A3B8)

val EmeraldActive = Color(0xFF10B981)
val CrimsonError = Color(0xFFEF4444)
val AmberWarning = Color(0xFFFBBF24)
