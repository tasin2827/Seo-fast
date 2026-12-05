package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MidnightEmeraldColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = CrispWhite,
    primaryContainer = EmeraldDark,
    onPrimaryContainer = CrispWhite,
    secondary = OceanCyan,
    onSecondary = CrispWhite,
    secondaryContainer = EmeraldSurfaceElevated,
    onSecondaryContainer = SoftMint,
    tertiary = BrightCyan,
    onTertiary = ObsidianTealBg,
    background = ObsidianTealBg,
    onBackground = CrispWhite,
    surface = EmeraldSlateCard,
    onSurface = CrispWhite,
    surfaceVariant = EmeraldInputBg,
    onSurfaceVariant = SoftMint,
    outline = CardBorderEmerald,
    outlineVariant = SubtleDivider,
    error = DangerRed,
    onError = CrispWhite,
    errorContainer = DangerBg,
    onErrorContainer = CrispWhite
)

private val SfShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(18.dp)
)

@Composable
fun SfAutoProTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MidnightEmeraldColorScheme,
        typography = Typography,
        shapes = SfShapes,
        content = content
    )
}
