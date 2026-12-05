package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MidnightSapphireColorScheme = darkColorScheme(
    primary = RoyalBluePrimary,
    onPrimary = CrispWhite,
    primaryContainer = CobaltBlue,
    onPrimaryContainer = CrispWhite,
    secondary = WarmGold,
    onSecondary = DeepSpaceNavyBg,
    secondaryContainer = ElevatedNavySurface,
    onSecondaryContainer = IceBlueText,
    tertiary = ElectricBlue,
    onTertiary = CrispWhite,
    background = DeepSpaceNavyBg,
    onBackground = CrispWhite,
    surface = SlateNavyCard,
    onSurface = CrispWhite,
    surfaceVariant = SapphireInputBg,
    onSurfaceVariant = IceBlueText,
    outline = CardBorderSapphire,
    outlineVariant = SubtleDividerSapphire,
    error = DangerRed,
    onError = CrispWhite,
    errorContainer = DangerBg,
    onErrorContainer = CrispWhite
)

private val SfShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun SfAutoProTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MidnightSapphireColorScheme,
        typography = Typography,
        shapes = SfShapes,
        content = content
    )
}
