package com.example.s1installer.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalMoveOsPalette = staticCompositionLocalOf { DaylightPalette }

val MoveOsThemePalette: MoveOsPalette
  @Composable
  @ReadOnlyComposable
  get() = LocalMoveOsPalette.current

val AppShapes = Shapes(
  extraSmall = RoundedCornerShape(8.dp),
  small = RoundedCornerShape(10.dp),
  medium = RoundedCornerShape(16.dp),
  large = RoundedCornerShape(20.dp),
  extraLarge = RoundedCornerShape(24.dp),
)

@Composable
private fun animatedColor(target: Color, label: String, reducedMotion: Boolean): Color {
  val anim by animateColorAsState(
    targetValue = target,
    animationSpec = tween(durationMillis = if (reducedMotion) 0 else MotionThemeMs, easing = MotionEase),
    label = label,
  )
  return anim
}

@Composable
fun OlaKeyManagerTheme(
  darkTheme: Boolean = false,
  reducedMotion: Boolean = false,
  content: @Composable () -> Unit,
) {
  val target = if (darkTheme) MidnightPalette else DaylightPalette

  val palette = MoveOsPalette(
    isDark = darkTheme,
    bgCanvas = animatedColor(target.bgCanvas, "bgCanvas", reducedMotion),
    bgSurface = animatedColor(target.bgSurface, "bgSurface", reducedMotion),
    bgElevated = animatedColor(target.bgElevated, "bgElevated", reducedMotion),
    borderHairline = animatedColor(target.borderHairline, "borderHairline", reducedMotion),
    dividerSubtle = animatedColor(target.dividerSubtle, "dividerSubtle", reducedMotion),
    shadowColor = animatedColor(target.shadowColor, "shadowColor", reducedMotion),
    textPrimary = animatedColor(target.textPrimary, "textPrimary", reducedMotion),
    textSecondary = animatedColor(target.textSecondary, "textSecondary", reducedMotion),
    textMuted = animatedColor(target.textMuted, "textMuted", reducedMotion),
    accent = animatedColor(target.accent, "accent", reducedMotion),
    accentSoft = animatedColor(target.accentSoft, "accentSoft", reducedMotion),
    accentBorder = animatedColor(target.accentBorder, "accentBorder", reducedMotion),
    onAccent = animatedColor(target.onAccent, "onAccent", reducedMotion),
    connectedBg = animatedColor(target.connectedBg, "connectedBg", reducedMotion),
    connectedFg = animatedColor(target.connectedFg, "connectedFg", reducedMotion),
    connectedBorder = animatedColor(target.connectedBorder, "connectedBorder", reducedMotion),
    awaitingBg = animatedColor(target.awaitingBg, "awaitingBg", reducedMotion),
    awaitingFg = animatedColor(target.awaitingFg, "awaitingFg", reducedMotion),
    awaitingBorder = animatedColor(target.awaitingBorder, "awaitingBorder", reducedMotion),
    destructiveBg = animatedColor(target.destructiveBg, "destructiveBg", reducedMotion),
    destructiveFg = animatedColor(target.destructiveFg, "destructiveFg", reducedMotion),
    destructiveBorder = animatedColor(target.destructiveBorder, "destructiveBorder", reducedMotion),
    segmentTrack = animatedColor(target.segmentTrack, "segmentTrack", reducedMotion),
    segmentThumb = animatedColor(target.segmentThumb, "segmentThumb", reducedMotion),
    iconCircleBg = animatedColor(target.iconCircleBg, "iconCircleBg", reducedMotion),
    consoleBg = animatedColor(target.consoleBg, "consoleBg", reducedMotion),
  )

  val colorScheme = if (darkTheme) {
    darkColorScheme(
      primary = palette.accent,
      onPrimary = palette.onAccent,
      primaryContainer = palette.accentSoft,
      onPrimaryContainer = palette.accent,
      secondary = palette.bgElevated,
      onSecondary = palette.textPrimary,
      secondaryContainer = palette.bgElevated,
      onSecondaryContainer = palette.textSecondary,
      tertiary = palette.awaitingFg,
      onTertiary = palette.bgCanvas,
      tertiaryContainer = palette.awaitingBg,
      onTertiaryContainer = palette.awaitingFg,
      error = palette.destructiveFg,
      onError = palette.onAccent,
      errorContainer = palette.destructiveBg,
      onErrorContainer = palette.destructiveFg,
      background = palette.bgCanvas,
      onBackground = palette.textPrimary,
      surface = palette.bgSurface,
      onSurface = palette.textPrimary,
      surfaceVariant = palette.bgElevated,
      onSurfaceVariant = palette.textSecondary,
      outline = palette.borderHairline,
      outlineVariant = palette.dividerSubtle,
    )
  } else {
    lightColorScheme(
      primary = palette.accent,
      onPrimary = palette.onAccent,
      primaryContainer = palette.accentSoft,
      onPrimaryContainer = palette.accent,
      secondary = palette.bgElevated,
      onSecondary = palette.textPrimary,
      secondaryContainer = palette.bgElevated,
      onSecondaryContainer = palette.textSecondary,
      tertiary = palette.awaitingFg,
      onTertiary = palette.onAccent,
      tertiaryContainer = palette.awaitingBg,
      onTertiaryContainer = palette.awaitingFg,
      error = palette.destructiveFg,
      onError = palette.onAccent,
      errorContainer = palette.destructiveBg,
      onErrorContainer = palette.destructiveFg,
      background = palette.bgCanvas,
      onBackground = palette.textPrimary,
      surface = palette.bgSurface,
      onSurface = palette.textPrimary,
      surfaceVariant = palette.bgElevated,
      onSurfaceVariant = palette.textSecondary,
      outline = palette.borderHairline,
      outlineVariant = palette.dividerSubtle,
    )
  }

  CompositionLocalProvider(LocalMoveOsPalette provides palette) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = AppTypography,
      shapes = AppShapes,
      content = content,
    )
  }
}
