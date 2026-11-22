package com.example.suboptimizer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFA6B9FF),
    onPrimary = Color(0xFF172C71),
    primaryContainer = Color(0xFF2D3F63),
    onPrimaryContainer = Color(0xFFF2F5FC),
    secondaryContainer = Color(0xFF23324D),
    onSecondaryContainer = Color(0xFFF2F5FC),
    background = Color(0xFF101828),
    onBackground = Color(0xFFF2F5FC),
    surface = Color(0xFF1B263C),
    onSurface = Color(0xFFF2F5FC),
    surfaceVariant = Color(0xFF23324D),
    onSurfaceVariant = Color(0xFFB1BDD6),
    surfaceTint = Color(0xFFA6B9FF),
    surfaceContainerLow = Color(0xFF182337),
    surfaceContainer = Color(0xFF1E2C43),
    surfaceContainerHigh = Color(0xFF23324D),
    surfaceContainerHighest = Color(0xFF2D3F63),
    outline = Color(0xFF8A9AB9),
    outlineVariant = Color(0xFF3C4B68),
    error = Color(0xFFFFA7AD),
    onError = Color(0xFF651722),
    errorContainer = Color(0xFF50222E),
    onErrorContainer = Color(0xFFFFDADF)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF3155F4),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDFE8FF),
    onPrimaryContainer = Color(0xFF172C71),
    secondaryContainer = Color(0xFFEDF1FF),
    onSecondaryContainer = Color(0xFF1C2A49),
    background = Color(0xFFF3F6FC),
    onBackground = Color(0xFF1C2A49),
    surface = Color.White,
    onSurface = Color(0xFF1C2A49),
    surfaceVariant = Color(0xFFEDF1FF),
    onSurfaceVariant = Color(0xFF526586),
    surfaceTint = Color(0xFF3155F4),
    surfaceContainerLow = Color(0xFFF7F9FE),
    surfaceContainer = Color(0xFFF0F4FE),
    surfaceContainerHigh = Color(0xFFEDF1FF),
    surfaceContainerHighest = Color(0xFFDFE8FF),
    outline = Color(0xFF7687A8),
    outlineVariant = Color(0xFFCED8ED),
    error = Color(0xFFBF2639),
    onError = Color.White,
    errorContainer = Color(0xFFFFDADF),
    onErrorContainer = Color(0xFF651722)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SubOptimizerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        shapes = AppShapes,
        typography = Typography,
        content = content
    )
}
