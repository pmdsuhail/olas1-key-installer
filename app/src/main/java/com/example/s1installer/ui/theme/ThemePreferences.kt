package com.example.s1installer.ui.theme

import android.content.Context

/** Synchronous local persistence for the user's Daylight / Midnight Dark preference. */
object ThemePreferences {
  private const val PREFS_NAME = "ola_key_manager_prefs"
  private const val KEY_DARK_MODE = "dark_mode_enabled"

  fun isDarkMode(context: Context): Boolean =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getBoolean(KEY_DARK_MODE, false)

  fun setDarkMode(context: Context, dark: Boolean) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_DARK_MODE, dark)
      .apply()
  }
}
