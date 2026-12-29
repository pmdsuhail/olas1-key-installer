package com.example.s1installer.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Pure neutral monochrome dual-theme token set (color reserved strictly for status indicators). */
@Immutable
data class MoveOsPalette(
  val isDark: Boolean,
  val bgCanvas: Color,
  val bgSurface: Color,
  val bgElevated: Color,
  val borderHairline: Color,
  val dividerSubtle: Color,
  val shadowColor: Color,
  val textPrimary: Color,
  val textSecondary: Color,
  val textMuted: Color,
  val accent: Color,
  val accentSoft: Color,
  val accentBorder: Color,
  val onAccent: Color,
  val connectedBg: Color,
  val connectedFg: Color,
  val connectedBorder: Color,
  val awaitingBg: Color,
  val awaitingFg: Color,
  val awaitingBorder: Color,
  val destructiveBg: Color,
  val destructiveFg: Color,
  val destructiveBorder: Color,
  val segmentTrack: Color,
  val segmentThumb: Color,
  val iconCircleBg: Color,
  val consoleBg: Color,
)

val DaylightPalette = MoveOsPalette(
  isDark = false,
  bgCanvas = Color(0xFFF4F4F5), // clean neutral light gray
  bgSurface = Color(0xFFFFFFFF), // pure white card
  bgElevated = Color(0xFFEFEFEF), // neutral soft gray
  borderHairline = Color(0xFFD4D4D8),
  dividerSubtle = Color(0xFFE4E4E7),
  shadowColor = Color(0x0A000000),
  textPrimary = Color(0xFF111111),
  textSecondary = Color(0xFF52525B),
  textMuted = Color(0xFF71717A),
  accent = Color(0xFF18181B), // neutral charcoal (no orange/blue)
  accentSoft = Color(0xFFEAEAEA),
  accentBorder = Color(0xFFC4C4C8),
  onAccent = Color(0xFFFFFFFF),
  connectedBg = Color(0xFFECFDF3), // semantic status only
  connectedFg = Color(0xFF166534),
  connectedBorder = Color(0xFFBBF7D0),
  awaitingBg = Color(0xFFFEF3C7), // semantic status only
  awaitingFg = Color(0xFF92400E),
  awaitingBorder = Color(0xFFFDE68A),
  destructiveBg = Color(0xFFFEE2E2), // semantic status only
  destructiveFg = Color(0xFFB91C1C),
  destructiveBorder = Color(0xFFFECACA),
  segmentTrack = Color(0xFFE6E6E9),
  segmentThumb = Color(0xFFFFFFFF),
  iconCircleBg = Color(0xFFF0F0F2),
  consoleBg = Color(0xFFF7F7F8),
)

val MidnightPalette = MoveOsPalette(
  isDark = true,
  bgCanvas = Color(0xFF0D0D0D), // pure charcoal black
  bgSurface = Color(0xFF161616), // matte dark gray card
  bgElevated = Color(0xFF222222), // neutral graphite
  borderHairline = Color(0x1AFFFFFF), // rgba(255, 255, 255, 0.10)
  dividerSubtle = Color(0x0FFFFFFF),
  shadowColor = Color(0x47000000),
  textPrimary = Color(0xFFF5F5F5),
  textSecondary = Color(0xFFA3A3A3),
  textMuted = Color(0xFF737373),
  accent = Color(0xFFF4F4F5), // neutral white (no orange/blue)
  accentSoft = Color(0xFF262626),
  accentBorder = Color(0xFF404040),
  onAccent = Color(0xFF111111),
  connectedBg = Color(0x2422C55E), // semantic status only
  connectedFg = Color(0xFF4ADE80),
  connectedBorder = Color(0x4722C55E),
  awaitingBg = Color(0x24F59E0B), // semantic status only
  awaitingFg = Color(0xFFFBBF24),
  awaitingBorder = Color(0x47F59E0B),
  destructiveBg = Color(0x24EF4444), // semantic status only
  destructiveFg = Color(0xFFF87171),
  destructiveBorder = Color(0x47EF4444),
  segmentTrack = Color(0xFF121212),
  segmentThumb = Color(0xFF282828),
  iconCircleBg = Color(0xFF222222),
  consoleBg = Color(0xFF0A0A0A),
)

// Shared automotive easing curve
val MotionEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
const val MotionFastMs = 160
const val MotionNormalMs = 240
const val MotionThemeMs = 260
