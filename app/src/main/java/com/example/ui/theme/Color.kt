package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Premium NoLazy Alarm Colors
val PrimaryColor = Color(0xFF2563EB)
val BackgroundColor = Color(0xFF0F172A)
val SecondaryColor = Color(0xFF1E293B)
val AccentColor = Color(0xFFF59E0B)
val SuccessColor = Color(0xFF22C55E)
val CardColor = Color(0xFF111827)

// Legacy alias compatibility
val PrimaryDeepBlue = PrimaryColor
val SecondaryOrange = AccentColor // Using electric accent warm color
val AccentGreen = SuccessColor

// Dark Palette
val DarkBackground = BackgroundColor
val DarkSurface = CardColor
val DarkOnBackground = Color(0xFFF8FAFC)
val DarkOnSurface = Color(0xFFF8FAFC)

// Light Palette (kept dark-first for immersive premium look)
val LightBackground = BackgroundColor
val LightSurface = CardColor
val LightOnBackground = Color(0xFFF8FAFC)
val LightOnSurface = Color(0xFFF8FAFC)
