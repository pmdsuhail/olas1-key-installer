package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.auth.Hex
import com.example.ble.BleGattServerManager
import com.example.ble.BleKeyService
import com.example.ble.BleRuntimeCoordinator
import com.example.ble.ImportResult
import com.example.bridge.ResultText
import com.example.model.BleCapabilityReport
import com.example.model.BridgeMode
import com.example.model.BridgeSettings
import com.example.model.KeyEventLog
import com.example.model.Protocol
import com.example.model.ProbeReport
import com.example.model.RemoteOp
import com.example.model.ServiceRuntimeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DashboardTab(val label: String) {
  MONITOR("Monitor"),
  AUTH("Key & Auth"),
  BRIDGE("Bridge"),
}

/** One-time key display. Holds only text for the screen; the byte array is zeroed on dismiss. */
data class ProvisionSheet(val keyGroups: List<String>, val fingerprint: String)

class S1KeyViewModel(application: Application) : AndroidViewModel(application) {
  private val appContext: Context = application.applicationContext

  init {
    BleRuntimeCoordinator.ensureInitialized(appContext)
    viewModelScope.launch(Dispatchers.Default) {
      while (true) {
        BleRuntimeCoordinator.refreshWake()
        delay(3_000L)
      }
    }
  }

  private fun <T> StateFlow<T>.share(): StateFlow<T> =
    stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), value)

  val runtimeState: StateFlow<ServiceRuntimeState> = BleRuntimeCoordinator.runtimeState.share()
  val logs: StateFlow<List<KeyEventLog>> = BleRuntimeCoordinator.logs.share()
  val settings: StateFlow<BridgeSettings> = BleRuntimeCoordinator.settings.share()
  val isKeyRevoked: StateFlow<Boolean> = BleRuntimeCoordinator.isKeyRevoked.share()

  private val _selectedTab = MutableStateFlow(DashboardTab.MONITOR)
  val selectedTab: StateFlow<DashboardTab> = _selectedTab.asStateFlow()

  private val _capabilities = MutableStateFlow(BleGattServerManager.inspectCapabilities(appContext))
  val capabilities: StateFlow<BleCapabilityReport> = _capabilities.asStateFlow()

  private val _isProbing = MutableStateFlow(false)
  val isProbing: StateFlow<Boolean> = _isProbing.asStateFlow()

  private val _bannerMessage = MutableStateFlow<String?>(null)
  val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

  private val _settingsErrors = MutableStateFlow<Map<String, String>>(emptyMap())
  val settingsErrors: StateFlow<Map<String, String>> = _settingsErrors.asStateFlow()

  private val _sheet = MutableStateFlow<ProvisionSheet?>(null)
  val provisionSheet: StateFlow<ProvisionSheet?> = _sheet.asStateFlow()
  private var sheetKey: ByteArray? = null

  fun selectTab(tab: DashboardTab) {
    _selectedTab.value = tab
  }

  fun refreshCapabilities() {
    _capabilities.value = BleGattServerManager.inspectCapabilities(appContext)
  }

  fun toggleBleService() {
    refreshCapabilities()
    if (runtimeState.value.isServiceRunning) BleKeyService.stopService(appContext)
    else BleKeyService.startService(appContext)
  }

  fun runSelfTestUnlock() = BleRuntimeCoordinator.runLocalSelfTest(appContext, replay = false)

  fun runSelfTestLock() = BleRuntimeCoordinator.runLocalSelfTest(appContext, replay = false, op = RemoteOp.LOCK)

  fun runSelfTestReplay() = BleRuntimeCoordinator.runLocalSelfTest(appContext, replay = true)

  fun cancelRun() = BleRuntimeCoordinator.cancelRun()

  fun clearLogs() = BleRuntimeCoordinator.clearLogs(appContext)

  // --- key management ---

  fun provisionNewKey() {
    val key = BleRuntimeCoordinator.provisionNewKey(appContext)
    if (key == null) {
      _bannerMessage.value = "Could not provision a key (a command is running, or key storage failed)."
      return
    }
    sheetKey = key
    val hex = Hex.encode(key)
    _sheet.value =
      ProvisionSheet(
        keyGroups = hex.chunked(8).map { it.uppercase() },
        fingerprint = BleRuntimeCoordinator.runtimeState.value.keyFingerprint,
      )
  }

  /** Zeroes the key bytes and closes the sheet. The key cannot be shown again. */
  fun dismissProvisionSheet() {
    sheetKey?.fill(0)
    sheetKey = null
    _sheet.value = null
  }

  fun importKey(hex: String): Boolean {
    val r = BleRuntimeCoordinator.importKey(appContext, hex)
    _bannerMessage.value =
      when (r) {
        ImportResult.OK -> "Imported key."
        ImportResult.INVALID -> "Invalid key: enter exactly 64 hex characters (not all zeros)."
        ImportResult.BUSY -> "A command is running. Try again when it ends."
        ImportResult.FAILED -> "Key storage failed."
      }
    return r == ImportResult.OK
  }

  fun toggleRevokeKey() = BleRuntimeCoordinator.toggleRevokeKey(appContext)

  fun wipeKey() {
    BleRuntimeCoordinator.wipeKey(appContext)
    _bannerMessage.value = "Key wiped."
  }

  // --- settings and probe ---

  fun saveSettings(next: BridgeSettings): Boolean {
    val errors = BleRuntimeCoordinator.updateSettings(appContext, next)
    _settingsErrors.value = errors
    _bannerMessage.value = if (errors.isEmpty()) "Bridge settings saved (${next.mode.label})." else "Fix the highlighted fields."
    return errors.isEmpty()
  }

  fun runProbe() {
    if (_isProbing.value) return
    _isProbing.value = true
    viewModelScope.launch(Dispatchers.Default) {
      try {
        BleRuntimeCoordinator.runProbe(appContext)
      } finally {
        _isProbing.value = false
      }
    }
  }

  fun copyDiagnosticsReport() {
    val cap = capabilities.value
    val rt = runtimeState.value
    val probe: ProbeReport? = rt.lastProbe
    val report = buildString {
      appendLine("=== S1 KEY DIAGNOSTICS ===")
      appendLine("Device: ${cap.deviceSummary}")
      appendLine("BT=${cap.bluetoothSupported} BLE=${cap.bleSupported} Enabled=${cap.adapterEnabled} Adv=${cap.advertiserAvailable}")
      appendLine("ServiceRunning=${rt.isServiceRunning} Advertising=${rt.isAdvertising} Error=${rt.advertisingError ?: "none"}")
      appendLine("GATT Service: ${Protocol.SERVICE_UUID}")
      appendLine("Key: fingerprint=${rt.keyFingerprint.ifEmpty { "none" }} revoked=${isKeyRevoked.value} counter=${rt.lastAcceptedCounter} ${rt.keyStorageNote}")
      appendLine("Bridge: mode=${settings.value.mode.name} privilege=${settings.value.privilegeMode.name} asleepPolicy=${settings.value.asleepPolicy.name} lock=${settings.value.enabledOps.size > 1}")
      appendLine("Awake heuristic: ${ResultText.wakeLabel(rt.wakeNow)}")
      appendLine("Last result: ${rt.lastResult.text}")
      if (probe != null) {
        appendLine("Probe: vcanExists=${probe.vcanExists} vcanUp=${probe.vcanUp} directCansend=${probe.directCansend} suWorks=${probe.suWorks} suCansend=${probe.suCansend} recommended=${probe.recommendedPath}")
        probe.notes.forEach { appendLine("  note: $it") }
      }
      appendLine("--- Recent Logs (${logs.value.size}) ---")
      logs.value.take(10).forEach { appendLine("[${it.outcome}] ${it.source}: ${it.action} - ${it.detail}") }
    }
    val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("S1 Key Diagnostics", report))
    _bannerMessage.value = "Diagnostics copied (no key, nonce or tag included)."
  }

  fun dismissBanner() {
    _bannerMessage.value = null
  }

  override fun onCleared() {
    dismissProvisionSheet()
    super.onCleared()
  }

  fun liveModeSelected(): Boolean = settings.value.mode == BridgeMode.LIVE_CAN
}
