package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorMixSurface = androidx.compose.ui.graphics.Color(0xFF232632)

private val CineBeamDarkColorScheme =
  darkColorScheme(
    primary = CinemaCrimson,
    onPrimary = TheaterSnow,
    primaryContainer = CinemaCrimsonContainer,
    onPrimaryContainer = TheaterSnow,
    secondary = ProjectorGold,
    onSecondary = ObsidianVoid,
    secondaryContainer = ProjectorGoldContainer,
    onSecondaryContainer = ProjectorGold,
    tertiary = SapphireAccent,
    onTertiary = ObsidianVoid,
    tertiaryContainer = SapphireContainer,
    onTertiaryContainer = TheaterSnow,
    background = ObsidianVoid,
    onBackground = TheaterSnow,
    surface = ObsidianSurface,
    onSurface = TheaterSnow,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TheaterSilver,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceVariant,
    surfaceContainerHigh = ObsidianCard,
    surfaceContainerHighest = ColorMixSurface,
    outline = ObsidianOutline,
    outlineVariant = GlassBorder,
    error = CinemaCrimsonBright,
    onError = TheaterSnow,
  )

// Crisp Flat Netflix-inspired radii (compact clean geometry, zero bloated pills)
private val CineBeamShapes =
  Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
  )

@Composable
fun CineBeamTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = CineBeamDarkColorScheme,
    typography = CineBeamTypography,
    shapes = CineBeamShapes,
    content = content,
  )
}
