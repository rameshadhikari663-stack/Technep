package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val QuantDarkColorScheme = darkColorScheme(
    primary = QuantCyan,
    onPrimary = ObsidianBg,
    primaryContainer = QuantCyanMuted,
    onPrimaryContainer = TextPrimary,
    secondary = BullEmerald,
    onSecondary = ObsidianBg,
    secondaryContainer = BullEmeraldMuted,
    onSecondaryContainer = BullEmerald,
    tertiary = IndigoAccent,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = TerminalSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedPanel,
    onSurfaceVariant = TextSecondary,
    outline = GlassStroke,
    outlineVariant = ColorTokens.OutlineDim,
    error = BearCrimson,
    onError = TextPrimary,
    errorContainer = BearCrimsonMuted,
    onErrorContainer = BearCrimson
)

private object ColorTokens {
    val OutlineDim = androidx.compose.ui.graphics.Color(0xFF1A2538)
}

val QuantShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun QuantPulseTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = QuantDarkColorScheme,
        typography = QuantTypography,
        shapes = QuantShapes,
        content = content
    )
}
