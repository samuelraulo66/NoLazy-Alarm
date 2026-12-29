package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val PremiumColorScheme = darkColorScheme(
    primary = PrimaryColor,
    secondary = SecondaryColor,
    tertiary = AccentColor,
    background = BackgroundColor,
    surface = CardColor,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = SecondaryColor, // Slate-800 for intermediate layers/button backdrops
    onSurfaceVariant = Color(0xFF94A3B8), // slate-400
    outline = Color(0xFF334155), // slate-700
    error = Color(0xFFEF4444)
)

@Composable
fun NoLazyAlarmTheme(
    darkTheme: Boolean = true, // Force Dark-Mode-First
    content: @Composable () -> Unit
) {
    // Both states use the premium rich dark color palette requested by the user
    MaterialTheme(
        colorScheme = PremiumColorScheme,
        typography = Typography,
        content = content
    )
}
