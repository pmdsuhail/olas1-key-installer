package com.example.s1installer.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color

// Deep charcoal neutral-first palette (zero gradients, zero neon, single restrained emerald accent)
val BgCanvas = Color(0xFF0A0A0B)
val BgSurface = Color(0xFF111113)
val BgElevated = Color(0xFF18181B)
val BorderHairline = Color(0xFF27272A)
val DividerSubtle = Color(0xFF1E1E22)

val TextPrimary = Color(0xFFF4F4F5)
val TextSecondary = Color(0xFFA1A1AA)
val TextMuted = Color(0xFF71717A)

val AccentEmerald = Color(0xFF16A34A)
val AccentEmeraldBright = Color(0xFF22C55E)
val AccentEmeraldSubtle = Color(0xFF0F2417)
val AccentEmeraldBorder = Color(0xFF1F4A2E)

val StatusAmber = Color(0xFFD97706)
val StatusAmberSubtle = Color(0xFF261808)
val StatusAmberBorder = Color(0xFF4A3110)

val StatusCrimson = Color(0xFFDC2626)
val StatusCrimsonSubtle = Color(0xFF270E0E)
val StatusCrimsonBorder = Color(0xFF4F1D1D)

// Compatibility alias for any legacy references
val ConnectedGreen = AccentEmeraldBright

// Shared easing curve for crisp, restrained hardware-accelerated motion
val MotionEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
const val MotionFastMs = 150
const val MotionNormalMs = 220
