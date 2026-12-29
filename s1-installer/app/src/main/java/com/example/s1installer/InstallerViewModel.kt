package com.example.s1installer

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.s1installer.adb.AdbKeyStore
import com.example.s1installer.adb.ScanResult
import com.example.s1installer.adb.ScooterAdbClient
import com.example.s1installer.discovery.ScooterDiscovery
import com.example.s1installer.model.CheckStatus
import com.example.s1installer.model.DiagnosticSnapshot
import com.example.s1installer.model.InstallState
import com.example.s1installer.model.InstalledApp
import com.example.s1installer.model.KeyPresence
import com.example.s1installer.model.OLA_KEY_ACTIVITY
import com.example.s1installer.model.OLA_KEY_PACKAGE
import com.example.s1installer.model.RideMode
import com.example.s1installer.model.SafetyCheckItem
import com.example.s1installer.model.buildDefaultSafetyChecks
import com.example.s1installer.model.formatHealthReport
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BundledApk(val file: File, val versionCode: Long, val versionName: String)

sealed class BundleState {
  data object Preparing : BundleState()
  data class Ready(val apk: BundledApk) : BundleState()
  data class Error(val message: String) : BundleState()
}

private data class ScanSnapshot(
  val apps: List<InstalledApp>,
  val keyVersion: Long?,
  val failure: String?,
)

class InstallerViewModel(app: Application) : AndroidViewModel(app) {
  val client = ScooterAdbClient(AdbKeyStore(app))

  private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
  val state: StateFlow<InstallState> = _state

  private val _bundle = MutableStateFlow<BundleState>(BundleState.Preparing)
  val bundle: StateFlow<BundleState> = _bundle

  private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 12)
  val notices: SharedFlow<String> = _notices

  private val _diagnostics = MutableStateFlow<DiagnosticSnapshot?>(null)
  val diagnostics: StateFlow<DiagnosticSnapshot?> = _diagnostics

  private val _isRefreshingDiagnostics = MutableStateFlow(false)
  val isRefreshingDiagnostics: StateFlow<Boolean> = _isRefreshingDiagnostics

  private val _lastUpdatedMs = MutableStateFlow<Long?>(null)
  val lastUpdatedMs: StateFlow<Long?> = _lastUpdatedMs

  private val _selectedRideMode = MutableStateFlow(RideMode.NORMAL)
  val selectedRideMode: StateFlow<RideMode> = _selectedRideMode

  private val _safetyChecks = MutableStateFlow<List<SafetyCheckItem>>(buildDefaultSafetyChecks(null))
  val safetyChecks: StateFlow<List<SafetyCheckItem>> = _safetyChecks

  private val _isRunningSelfCheck = MutableStateFlow(false)
  val isRunningSelfCheck: StateFlow<Boolean> = _isRunningSelfCheck

  private val _screenshotBytes = MutableStateFlow<ByteArray?>(null)
  val screenshotBytes: StateFlow<ByteArray?> = _screenshotBytes

  private val _isTakingScreenshot = MutableStateFlow(false)
  val isTakingScreenshot: StateFlow<Boolean> = _isTakingScreenshot

  var scooterIp: String? = null
    private set
  var lastScanBytes: Int = 0
    private set

  private var snapshot: ScanSnapshot? = null

  init {
    prepareBundle()
  }

  fun selectRideMode(mode: RideMode) {
    _selectedRideMode.value = mode
  }

  fun prepareBundle() {
    _bundle.value = BundleState.Preparing
    viewModelScope.launch(Dispatchers.IO) {
      _bundle.value = try {
        BundleState.Ready(ensureBundledApk(getApplication()))
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Throwable) {
        BundleState.Error("Key app file isn't included in this version yet.")
      }
      if (_state.value is InstallState.Connected) publish()
    }
  }

  fun connect() {
    if (isBusy()) return
    _state.value = InstallState.Connecting
    viewModelScope.launch {
      try {
        val ip = withContext(Dispatchers.IO) { findScooter() }
        if (ip == null) {
          _state.value = InstallState.Failed(
            "Scooter not found. Turn on your phone hotspot, connect your scooter to it, and try again.",
            false,
          )
          return@launch
        }
        try {
          client.connect(ip)
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Throwable) {
          _state.value = InstallState.Failed(
            "Couldn't reach your scooter. Check the hotspot connection and try again.",
            false,
          )
          return@launch
        }
        scooterIp = ip
        val unlocked = try {
          // Always generate/load the pairing key on Dispatchers.IO, never on the main thread.
          client.unlockAdbWithStoredKey()
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Throwable) {
          scooterIp = null
          _state.value = InstallState.Failed(
            "Couldn't finish pairing with your scooter. Please try again.",
            false,
          )
          return@launch
        }
        if (!unlocked) {
          scooterIp = null
          _state.value = InstallState.Failed(
            "Scooter didn't accept the connection. Restart your scooter screen and try again.",
            false,
          )
          return@launch
        }
        runScan()
        _lastUpdatedMs.value = System.currentTimeMillis()
        refreshDiagnostics()
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Throwable) {
        scooterIp = null
        _state.value = InstallState.Failed(
          "Something went wrong while connecting. Please try again.",
          false,
        )
      }
    }
  }

  fun retry() {
    val s = _state.value
    if (s is InstallState.Failed && s.wasConnected && scooterIp != null) rescan() else connect()
  }

  fun rescan() {
    if (scooterIp == null) return
    _state.value = InstallState.Rescanning
    viewModelScope.launch {
      runScan()
      _lastUpdatedMs.value = System.currentTimeMillis()
    }
  }

  fun refreshDiagnostics() {
    if (scooterIp == null || _isRefreshingDiagnostics.value) return
    _isRefreshingDiagnostics.value = true
    viewModelScope.launch {
      try {
        val snap = withContext(Dispatchers.IO) { client.fetchFullSnapshot() }
        _diagnostics.value = snap
        _safetyChecks.value = buildDefaultSafetyChecks(snap)
        _lastUpdatedMs.value = snap.timestampMs
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Throwable) {
        _notices.tryEmit("Couldn't refresh scooter info right now.")
      } finally {
        _isRefreshingDiagnostics.value = false
      }
    }
  }

  fun runSelfCheck() {
    if (_isRunningSelfCheck.value) return
    _isRunningSelfCheck.value = true
    viewModelScope.launch {
      val currentSnap = if (scooterIp != null) {
        try {
          withContext(Dispatchers.IO) { client.fetchFullSnapshot() }.also {
            _diagnostics.value = it
            _lastUpdatedMs.value = it.timestampMs
          }
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Throwable) {
          _diagnostics.value
        }
      } else {
        null
      }
      val targetChecks = buildDefaultSafetyChecks(currentSnap)
      val working = targetChecks.map { it.copy(status = CheckStatus.RUNNING) }.toMutableList()
      _safetyChecks.value = working.toList()
      for (i in targetChecks.indices) {
        delay(140)
        working[i] = targetChecks[i]
        _safetyChecks.value = working.toList()
      }
      _isRunningSelfCheck.value = false
      if (currentSnap != null) {
        _notices.tryEmit("Check complete (${targetChecks.count { it.status == CheckStatus.PASS }}/${targetChecks.size} good)")
      } else {
        _notices.tryEmit("Connect your scooter to run a live check")
      }
    }
  }

  fun buildHealthReportText(): String =
    formatHealthReport(scooterIp, _diagnostics.value, _safetyChecks.value)

  fun updateKey() {
    val ip = scooterIp ?: return
    val ready = _bundle.value as? BundleState.Ready ?: return
    val s = _state.value as? InstallState.Connected ?: return
    when (val p = s.keyPresence) {
      is KeyPresence.ScanFailed -> {
        rescan()
        return
      }
      is KeyPresence.NewerOnScooter -> {
        _state.value = InstallState.Failed(
          "Your scooter already has a newer Key App installed.",
          true,
        )
        return
      }
      else -> Unit
    }
    _state.value = InstallState.UpdatingKey
    viewModelScope.launch {
      try {
        withContext(Dispatchers.IO) { client.installApk(ip, ready.apk.file) }
        _notices.tryEmit("Key App installed")
        runScan()
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Throwable) {
        _state.value = InstallState.Failed("Couldn't install the Key App. Please try again.", true)
      }
    }
  }

  fun openOlaKey() {
    runAction("Opening Key App") { client.launchPackage(OLA_KEY_PACKAGE, OLA_KEY_ACTIVITY) }
  }

  fun exit() {
    runAction("Returning to scooter screen") { client.goHome() }
  }

  fun openApp(packageName: String) {
    runAction("Opening app") { client.launchPackage(packageName) }
  }

  fun forceStopApp(packageName: String) {
    runAction("Stopping app") { client.forceStopPackage(packageName) }
  }

  fun clearAppData(packageName: String) {
    runAction("Resetting app") { client.clearAppData(packageName) }
  }

  fun grantOverlayPermissions(packageName: String) {
    runAction("Display access") { client.grantOverlayPermissions(packageName) }
  }

  fun grantHeadUnitPermissions(packageName: String) {
    runAction("App permissions") { client.grantHeadUnitPermissions(packageName) }
  }

  fun applyServMode() {
    if (scooterIp == null) {
      _notices.tryEmit("Connect your scooter first")
      return
    }
    viewModelScope.launch {
      val ok = try {
        withContext(Dispatchers.IO) { client.setScooterModeServ() }
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Throwable) {
        false
      }
      _notices.tryEmit(if (ok) "Service mode applied" else "Couldn't apply service mode")
      refreshDiagnostics()
    }
  }

  fun rebootDashboard() {
    runAction("Restarting scooter screen") { client.rebootDashboard() }
  }

  fun openSettings(name: String, action: String) {
    runAction("Opening $name") { client.openSettingsAction(action) }
  }

  fun captureScreenshot() {
    if (scooterIp == null) {
      _notices.tryEmit("Connect your scooter first")
      return
    }
    if (_isTakingScreenshot.value) return
    _isTakingScreenshot.value = true
    viewModelScope.launch {
      try {
        val bytes = withContext(Dispatchers.IO) { client.takeScreenshotPng() }
        if (bytes != null && bytes.isNotEmpty()) {
          _screenshotBytes.value = bytes
        } else {
          _notices.tryEmit("Couldn't capture the scooter screen")
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Throwable) {
        _notices.tryEmit("Couldn't capture the scooter screen")
      } finally {
        _isTakingScreenshot.value = false
      }
    }
  }

  fun clearScreenshot() {
    _screenshotBytes.value = null
  }

  fun uninstallApp(packageName: String) {
    if (scooterIp == null) return
    _state.value = InstallState.Rescanning
    viewModelScope.launch {
      val ok = try {
        withContext(Dispatchers.IO) { client.uninstallPackage(packageName) }
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Throwable) {
        false
      }
      _notices.tryEmit(if (ok) "App removed from scooter" else "Couldn't remove app")
      runScan()
    }
  }

  fun isBusy(): Boolean = when (_state.value) {
    InstallState.Connecting, InstallState.UpdatingKey, InstallState.Rescanning -> true
    else -> false
  }

  private fun runAction(label: String, block: () -> Boolean) {
    if (scooterIp == null) {
      _notices.tryEmit("Connect your scooter first")
      return
    }
    viewModelScope.launch {
      val ok = try {
        withContext(Dispatchers.IO) { block() }
      } catch (ce: CancellationException) {
        throw ce
      } catch (_: Throwable) {
        false
      }
      _notices.tryEmit(if (ok) "$label: done" else "$label: couldn't complete")
    }
  }

  private suspend fun runScan() {
    val ip = scooterIp ?: return
    snapshot = try {
      withContext(Dispatchers.IO) { scan() }
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: Throwable) {
      ScanSnapshot(emptyList(), null, "Couldn't load installed apps")
    }
    publish(ip)
  }

  private fun scan(): ScanSnapshot {
    return when (val result = client.listThirdPartyPackages()) {
      is ScanResult.Failed -> ScanSnapshot(emptyList(), null, result.reason)
      is ScanResult.Ok -> {
        lastScanBytes = result.rawBytes
        val sorted = result.entries.sortedBy { it.packageName }
        val apps = sorted.mapIndexed { index, entry ->
          val resolved = if (index < LABEL_LOOKUP_CAP) client.resolveLabel(entry.packageName) else null
          InstalledApp(
            packageName = entry.packageName,
            apkPath = entry.apkPath,
            label = resolved ?: fallbackLabel(entry.packageName),
            labelResolved = resolved != null,
            isOlaKey = entry.packageName == OLA_KEY_PACKAGE,
          )
        }
        val keyVersion = if (apps.any { it.isOlaKey }) client.fetchVersionCode(OLA_KEY_PACKAGE) else null
        ScanSnapshot(apps, keyVersion, null)
      }
    }
  }

  private fun publish(ip: String? = scooterIp) {
    val snap = snapshot ?: return
    if (ip == null) return
    val bundled = (_bundle.value as? BundleState.Ready)?.apk?.versionCode
    _state.value = InstallState.Connected(ip, snap.apps, presence(snap, bundled))
  }

  private fun presence(snap: ScanSnapshot, bundled: Long?): KeyPresence {
    snap.failure?.let { return KeyPresence.ScanFailed(it) }
    if (snap.apps.none { it.isOlaKey }) return KeyPresence.Absent
    val scanned = snap.keyVersion
    if (scanned == null || bundled == null) return KeyPresence.VersionUnknown
    return when {
      scanned < bundled -> KeyPresence.Outdated(scanned, bundled)
      scanned == bundled -> KeyPresence.UpToDate
      else -> KeyPresence.NewerOnScooter(scanned, bundled)
    }
  }

  private fun fallbackLabel(pkg: String): String =
    pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }.ifEmpty { pkg }

  suspend fun findScooter(): String? {
    val prefixes = try {
      NetworkInterface.getNetworkInterfaces()
        ?.toList()
        .orEmpty()
        .filter { iface ->
          try {
            iface.isUp && !iface.isLoopback
          } catch (_: Throwable) {
            false
          }
        }
        .flatMap { iface ->
          try {
            iface.inetAddresses?.toList().orEmpty()
          } catch (_: Throwable) {
            emptyList()
          }
        }
        .filterIsInstance<Inet4Address>()
        .filter { it.isSiteLocalAddress }
        .mapNotNull { it.hostAddress?.substringBeforeLast('.') }
        .filter { it.isNotBlank() }
        .distinct()
    } catch (_: Throwable) {
      emptyList()
    }
    for (prefix in prefixes) {
      ScooterDiscovery.sweep(prefix)?.let { return it }
    }
    return null
  }

  private fun ensureBundledApk(context: Context): BundledApk {
    val target = File(context.cacheDir, "s1-key-lite.apk")
    val stamp = File(context.cacheDir, "s1-key-lite.apk.stamp")
    val installerStamp = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
    val cacheValid = target.exists() && target.length() > 0 && stamp.exists() && stamp.readText() == installerStamp
    if (!cacheValid) {
      stamp.delete()
      val tmp = File(context.cacheDir, "s1-key-lite.apk.tmp")
      context.assets.open("s1-key-lite.apk").use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
      target.delete()
      if (!tmp.renameTo(target)) throw IOException("Could not prepare the Key App file")
      stamp.writeText(installerStamp)
    }
    val info = context.packageManager.getPackageArchiveInfo(target.path, 0)
    if (info == null) {
      target.delete()
      stamp.delete()
      throw IOException("Key App file couldn't be read")
    }
    if (info.packageName != OLA_KEY_PACKAGE) {
      target.delete()
      stamp.delete()
      throw IOException("Included file is not a valid Key App")
    }
    return BundledApk(target, info.longVersionCode, info.versionName ?: "?")
  }

  private companion object {
    const val LABEL_LOOKUP_CAP = 20
  }
}
