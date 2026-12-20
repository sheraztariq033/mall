package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val BootlegDarkScheme = darkColorScheme(
    primary = AccentMint,
    onPrimary = OnAccentDark,
    primaryContainer = AccentMintTint,
    onPrimaryContainer = AccentMint,
    secondary = AccentBlue,
    onSecondary = OnAccentDark,
    secondaryContainer = AccentBlueTint,
    onSecondaryContainer = AccentBlue,
    tertiary = AccentAmber,
    onTertiary = OnAccentDark,
    background = BgObsidian,
    onBackground = TextPrimary,
    surface = GlassSurface,
    onSurface = TextPrimary,
    surfaceVariant = GlassSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    error = AccentRed,
    onError = TextPrimary,
    outline = GlassBorder
)

val BootlegShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun BootlegMallTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = BootlegDarkScheme,
        typography = BootlegTypography,
        shapes = BootlegShapes,
        content = content
    )
}
