package com.example.s1installer.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.s1installer.R

val SansFamily = FontFamily(
  Font(R.font.plus_jakarta_sans, FontWeight.Normal),
  Font(R.font.plus_jakarta_sans, FontWeight.Medium),
  Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
  Font(R.font.plus_jakarta_sans, FontWeight.Bold),
)

val MonoFamily = FontFamily(
  Font(R.font.jetbrains_mono, FontWeight.Normal),
  Font(R.font.jetbrains_mono, FontWeight.Medium),
  Font(R.font.jetbrains_mono, FontWeight.SemiBold),
  Font(R.font.jetbrains_mono, FontWeight.Bold),
)

/** Monospace style with tabular lining numerals for version numbers, voltages, temps, cycles, and IDs. */
fun monoStyle(
  sizeSp: Float = 13f,
  weight: FontWeight = FontWeight.Medium,
  lineHeightSp: Float = sizeSp * 1.38f,
): TextStyle = TextStyle(
  fontFamily = MonoFamily,
  fontWeight = weight,
  fontSize = sizeSp.sp,
  lineHeight = lineHeightSp.sp,
  fontFeatureSettings = "tnum",
  letterSpacing = (-0.015).sp,
)

/** Sans-serif tabular-nums helper for clean automotive numeric KPIs. */
fun numericSansStyle(
  sizeSp: Float = 16f,
  weight: FontWeight = FontWeight.SemiBold,
  lineHeightSp: Float = sizeSp * 1.25f,
): TextStyle = TextStyle(
  fontFamily = SansFamily,
  fontWeight = weight,
  fontSize = sizeSp.sp,
  lineHeight = lineHeightSp.sp,
  fontFeatureSettings = "tnum",
  letterSpacing = (-0.025 * sizeSp).sp,
)

val AppTypography = Typography(
  displaySmall = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 28.sp,
    lineHeight = 34.sp,
    letterSpacing = (-0.7).sp, // -0.025em
  ),
  headlineSmall = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 22.sp,
    lineHeight = 28.sp,
    letterSpacing = (-0.55).sp, // -0.025em
  ),
  titleLarge = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 18.sp,
    lineHeight = 24.sp,
    letterSpacing = (-0.45).sp, // -0.025em
  ),
  titleMedium = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 15.sp,
    lineHeight = 20.sp,
    letterSpacing = (-0.375).sp, // -0.025em
  ),
  titleSmall = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 13.5.sp,
    lineHeight = 18.sp,
    letterSpacing = (-0.34).sp, // -0.025em
  ),
  bodyLarge = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 14.sp,
    lineHeight = 21.sp,
  ),
  bodyMedium = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 13.sp,
    lineHeight = 19.sp,
  ),
  bodySmall = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.Normal,
    fontSize = 12.sp,
    lineHeight = 17.sp,
  ),
  labelLarge = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    letterSpacing = (-0.15).sp,
  ),
  labelMedium = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.Medium,
    fontSize = 12.sp,
    lineHeight = 16.sp,
  ),
  labelSmall = TextStyle(
    fontFamily = SansFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = 11.sp,
    lineHeight = 14.sp,
    letterSpacing = 0.1.sp,
  ),
)
