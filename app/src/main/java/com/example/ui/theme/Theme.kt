package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val DarkColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = CyanOnPrimary,
    primaryContainer = CyanContainer,
    onPrimaryContainer = CyanOnContainer,
    secondary = IndigoSecondary,
    onSecondary = Color(0xFF0A1733),
    secondaryContainer = IndigoContainer,
    onSecondaryContainer = Color(0xFFD6E2FF),
    tertiary = SignalHealthy,
    onTertiary = Color(0xFF002914),
    background = DeepSpaceBg,
    onBackground = Color(0xFFEAF1FF),
    surface = SlateSurface,
    onSurface = Color(0xFFEAF1FF),
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = Color(0xFF9FB2D1),
    outline = SlateOutline,
    error = SignalCritical,
    onError = Color(0xFF3B0004),
    errorContainer = SignalCriticalContainer,
    onErrorContainer = Color(0xFFFFDADA)
)

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = Color(0xFF002438),
    secondary = Color(0xFF33528A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9E4FA),
    onSecondaryContainer = Color(0xFF0B224B),
    tertiary = Color(0xFF008A46),
    onTertiary = Color.White,
    background = LightBg,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnBackground,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = Color(0xFF475B78),
    outline = LightOutline,
    error = Color(0xFFD32F2F),
    onError = Color.White,
    errorContainer = Color(0xFFFFEBEE),
    onErrorContainer = Color(0xFF5F0A0A)
)

val SinalProShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun SinalProTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SinalProTypography,
        shapes = SinalProShapes,
        content = content
    )
}
