package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val PulseDarkColorScheme = darkColorScheme(
    primary = PulseCoralLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF5A1B14),
    onPrimaryContainer = Color(0xFFFFDAD5),
    secondary = PulseAmber,
    onSecondary = Color(0xFF3E1F00),
    secondaryContainer = Color(0xFF472B12),
    onSecondaryContainer = PulseAmberContainer,
    tertiary = Color(0xFF8CA6FF),
    onTertiary = Color(0xFF0A1B52),
    tertiaryContainer = Color(0xFF1F2D5C),
    onTertiaryContainer = PulseIndigoContainer,
    background = DarkPlumBg,
    onBackground = DarkIvoryText,
    surface = DarkPlumSurface,
    onSurface = DarkIvoryText,
    surfaceVariant = DarkPlumSurfaceVariant,
    onSurfaceVariant = DarkMutedText,
    outline = DarkPlumOutline,
    outlineVariant = Color(0xFF2E263B)
)

private val PulseLightColorScheme = lightColorScheme(
    primary = PulseCoral,
    onPrimary = Color.White,
    primaryContainer = PulseCoralContainer,
    onPrimaryContainer = PulseOnCoralContainer,
    secondary = PulsePlumSoft,
    onSecondary = Color.White,
    secondaryContainer = PulseAmberContainer,
    onSecondaryContainer = PulseOnAmberContainer,
    tertiary = PulseIndigo,
    onTertiary = Color.White,
    tertiaryContainer = PulseIndigoContainer,
    onTertiaryContainer = Color(0xFF10205A),
    background = WarmAlabaster,
    onBackground = PulsePlum,
    surface = WarmSurface,
    onSurface = PulsePlum,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = PulseWarmSlate,
    outline = WarmOutline,
    outlineVariant = Color(0xFFEEE6DF)
)

val PulseShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PulseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) PulseDarkColorScheme else PulseLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PulseTypography,
        shapes = PulseShapes,
        content = content
    )
}
