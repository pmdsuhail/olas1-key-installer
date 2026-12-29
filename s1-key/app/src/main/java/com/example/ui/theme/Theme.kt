package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkColorScheme =
  darkColorScheme(
    primary = ElectricMint,
    onPrimary = OnElectricMint,
    primaryContainer = ElectricMintContainer,
    onPrimaryContainer = ElectricMint,
    secondary = HyperCyan,
    onSecondary = CockpitObsidian,
    secondaryContainer = HyperCyanContainer,
    onSecondaryContainer = HyperCyan,
    tertiary = SignalAmber,
    onTertiary = CockpitObsidian,
    tertiaryContainer = SignalAmberContainer,
    onTertiaryContainer = SignalAmber,
    error = FaultCoral,
    onError = CockpitObsidian,
    errorContainer = FaultCoralContainer,
    onErrorContainer = FaultCoral,
    background = CockpitObsidian,
    onBackground = TextPrimaryDark,
    surface = CockpitSlate,
    onSurface = TextPrimaryDark,
    surfaceVariant = CockpitCard,
    onSurfaceVariant = TextSecondaryDark,
    outline = CockpitBorder,
  )

private val LightColorScheme =
  lightColorScheme(
    primary = LightMint,
    onPrimary = LightSurface,
    primaryContainer = LightMintContainer,
    onPrimaryContainer = OnElectricMint,
    secondary = LightCyan,
    onSecondary = LightSurface,
    secondaryContainer = LightCyanContainer,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = SignalAmber,
    onTertiary = TextPrimaryLight,
    error = FaultCoral,
    onError = LightSurface,
    background = LightCanvas,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = CockpitBorder.copy(alpha = 0.25f),
  )

val CockpitShapes =
  Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
  )

@Composable
fun S1KeyTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  // Default false so the scooter cockpit aesthetic stays sharp and readable on all Android versions
  dynamicColor: Boolean = false,
  content: @Composable () -> Unit,
) {
  val colorScheme =
    when {
      dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      }
      darkTheme -> DarkColorScheme
      else -> LightColorScheme
    }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = AppTypography,
    shapes = CockpitShapes,
    content = content,
  )
}
