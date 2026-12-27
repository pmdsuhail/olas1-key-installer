package com.example.s1keylite.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Mint = Color(0xFF00C896)
val WarningRed = Color(0xFFC62828)
val OnWarning = Color(0xFFFFFFFF)

private val DarkColors =
  darkColorScheme(
    primary = Mint,
    onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF005139),
    onPrimaryContainer = Color(0xFF8CF6D0),
    secondaryContainer = Color(0xFF2B3B36),
    onSecondaryContainer = Color(0xFFD6E8E0),
  )
private val LightColors =
  lightColorScheme(
    primary = Color(0xFF00806A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB4F1DC),
    onPrimaryContainer = Color(0xFF00201A),
    secondaryContainer = Color(0xFFDCE8E2),
    onSecondaryContainer = Color(0xFF111E19),
  )

@Composable
fun S1KeyLiteTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
