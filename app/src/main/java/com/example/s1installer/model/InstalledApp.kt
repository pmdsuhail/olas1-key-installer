package com.example.s1installer.model

const val OLA_KEY_PACKAGE = "com.aistudio.s1keylite.lite01"
const val OLA_KEY_ACTIVITY = "com.example.s1keylite.MainActivity"

/** One parsed line of `pm list packages -3 -f`. */
data class RawPackageEntry(val packageName: String, val apkPath: String)

data class InstalledApp(
  val packageName: String,
  val apkPath: String,
  val label: String,
  val labelResolved: Boolean,
  val isOlaKey: Boolean,
)
