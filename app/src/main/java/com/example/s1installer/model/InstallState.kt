package com.example.s1installer.model

sealed class InstallState {
  data object Idle : InstallState()
  data object Connecting : InstallState()
  data class Connected(
    val ip: String,
    val installedApps: List<InstalledApp>,
    val keyPresence: KeyPresence,
  ) : InstallState()
  data object UpdatingKey : InstallState()
  data object Rescanning : InstallState()
  data class Failed(val message: String, val wasConnected: Boolean) : InstallState()
}

sealed class KeyPresence {
  data object Absent : KeyPresence()
  data class Outdated(val installedVersionCode: Long, val bundledVersionCode: Long) : KeyPresence()
  data object UpToDate : KeyPresence()
  data class NewerOnScooter(val installedVersionCode: Long, val bundledVersionCode: Long) : KeyPresence()
  data object VersionUnknown : KeyPresence()
  data class ScanFailed(val reason: String) : KeyPresence()
}
