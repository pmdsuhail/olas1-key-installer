package com.example.s1installer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val NeutralDarkColors = darkColorScheme(
  primary = AccentEmerald,
  onPrimary = TextPrimary,
  primaryContainer = AccentEmeraldSubtle,
  onPrimaryContainer = AccentEmeraldBright,
  secondary = BgElevated,
  onSecondary = TextPrimary,
  secondaryContainer = BgElevated,
  onSecondaryContainer = TextSecondary,
  tertiary = StatusAmber,
  onTertiary = BgCanvas,
  tertiaryContainer = StatusAmberSubtle,
  onTertiaryContainer = StatusAmber,
  error = StatusCrimson,
  onError = TextPrimary,
  errorContainer = StatusCrimsonSubtle,
  onErrorContainer = StatusCrimson,
  background = BgCanvas,
  onBackground = TextPrimary,
  surface = BgSurface,
  onSurface = TextPrimary,
  surfaceVariant = BgElevated,
  onSurfaceVariant = TextSecondary,
  outline = BorderHairline,
  outlineVariant = DividerSubtle,
)

val AppShapes = Shapes(
  extraSmall = RoundedCornerShape(6.dp),
  small = RoundedCornerShape(6.dp),
  medium = RoundedCornerShape(10.dp),
  large = RoundedCornerShape(12.dp),
  extraLarge = RoundedCornerShape(12.dp),
)

@Composable
fun OlaKeyManagerTheme(
  @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = true,
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = NeutralDarkColors,
    typography = AppTypography,
    shapes = AppShapes,
    content = content,
  )
}
