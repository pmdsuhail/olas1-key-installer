package com.example.ble

import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.SystemClock
import com.example.auth.Hex
import com.example.auth.KeyAuthEngine
import com.example.auth.KeyVault
import com.example.auth.KeystoreKeyVault
import com.example.bridge.ResultText
import com.example.bridge.VehicleCommandBridge
import com.example.data.KeyPreferencesStore
import com.example.model.BridgeSettings
import com.example.model.EventOutcome
import com.example.model.KeyEventLog
import com.example.model.LastResult
import com.example.model.ProbeReport
import com.example.model.RemoteOp
import com.example.model.ResultCode
import com.example.model.ServiceRuntimeState
import com.example.model.StatusFrame
import com.example.model.StatusState
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ImportResult { OK, INVALID, BUSY, FAILED }

/** State flows and wiring only. Auth and bridge logic live in their own classes. */
object BleRuntimeCoordinator {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val runDispatcher =
    Executors.newSingleThreadExecutor { r -> Thread(r, "s1key-run").apply { isDaemon = true } }
      .asCoroutineDispatcher()
  private val runScope = CoroutineScope(SupervisorJob() + runDispatcher)
  private val logIdSeq = AtomicLong(System.currentTimeMillis())
  private val activeRuns = ConcurrentHashMap.newKeySet<Job>()

  @Volatile private var initialized = false
  private lateinit var appContext: Context
  private lateinit var store: KeyPreferencesStore
  private lateinit var vault: KeyVault
  private lateinit var engine: KeyAuthEngine
  private lateinit var bridge: VehicleCommandBridge
  private lateinit var pipeline: CommandPipeline

  /** Set by the GATT manager. Receives every Status frame for a connection. */
  @Volatile var statusSink: ((address: String, frame: StatusFrame, notify: Boolean) -> Unit)? = null

  /** Set by the GATT manager. Called when a lockout starts for an address. */
  @Volatile var lockoutSink: ((address: String) -> Unit)? = null

  private val _runtimeState = MutableStateFlow(ServiceRuntimeState())
  val runtimeState: StateFlow<ServiceRuntimeState> = _runtimeState.asStateFlow()

  private val _logs = MutableStateFlow<List<KeyEventLog>>(emptyList())
  val logs: StateFlow<List<KeyEventLog>> = _logs.asStateFlow()

  private val _settings = MutableStateFlow(BridgeSettings())
  val settings: StateFlow<BridgeSettings> = _settings.asStateFlow()

  private val _isKeyRevoked = MutableStateFlow(false)
  val isKeyRevoked: StateFlow<Boolean> = _isKeyRevoked.asStateFlow()

  private val persistedLogs = ArrayList<KeyEventLog>()
  @Volatile private var persistScheduled = false

  @Synchronized
  fun ensureInitialized(context: Context) {
    if (initialized) return
    val appCtx = context.applicationContext
    appContext = appCtx
    store = KeyPreferencesStore(appCtx)
    vault = KeystoreKeyVault(appCtx)
    engine = KeyAuthEngine(vault, store, { SystemClock.elapsedRealtime() })
    engine.setRevoked(store.isKeyRevoked())
    _settings.value = store.loadSettings()
    bridge =
      VehicleCommandBridge(
        context = appCtx,
        settings = { _settings.value },
        scope = scope,
        initialPath = store.loadLastWorkingPath(),
        persistPath = { store.saveLastWorkingPath(it) },
        bleAdvertiseSupported = {
          (appCtx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)
            ?.adapter
            ?.isMultipleAdvertisementSupported == true
        },
      )
    pipeline =
      CommandPipeline(
        engine = engine,
        settings = { _settings.value },
        execute = { op, onRunning -> bridge.run(op, onRunning) },
        clock = { SystemClock.elapsedRealtime() },
        emit = { address, frame, notify -> onStatus(address, frame, notify) },
        log = { event -> onPipelineEvent(event) },
        onLockoutStarted = { lockoutSink?.invoke(it) },
        onCounterCommitted = { c ->
          _runtimeState.update { it.copy(lastAcceptedCounter = c, remoteVerified = c > 0) }
        },
      )
    val loaded = store.loadRecentLogs()
    persistedLogs.addAll(loaded)
    _logs.value = loaded
    _isKeyRevoked.value = engine.isRevoked
    _runtimeState.update {
      it.copy(
        keyFingerprint = engine.fingerprint(),
        lastAcceptedCounter = engine.lastAcceptedCounter,
        remoteVerified = engine.lastAcceptedCounter > 0,
        keyStorageNote = vault.storageNote,
      )
    }
    initialized = true
  }

  // --- BLE-facing calls -------------------------------------------------------------------

  fun issueChallenge(context: Context, address: String): ByteArray {
    ensureInitialized(context)
    return engine.issueChallenge(address)
  }

  fun onClientDisconnected(address: String) {
    if (!initialized) return
    engine.onDisconnect(address)
    pipeline.onDisconnect(address)
  }

  fun isTrusted(address: String): Boolean = initialized && engine.isTrusted(address)

  fun lockoutRemainingMs(address: String): Long = if (initialized) engine.lockoutRemainingMs(address) else 0L

  /** Runs the pipeline off the Binder thread, on the single run thread. A disconnect does not cancel it. */
  fun handleCommandWrite(context: Context, address: String, payload: ByteArray) {
    ensureInitialized(context)
    launchRun { pipeline.handleWrite(address, payload) }
  }

  private fun launchRun(block: suspend () -> Unit) {
    val job =
      runScope.launch {
        try {
          block()
        } finally {
          _runtimeState.update { it.copy(busy = pipeline.isBusy) }
          refreshWake()
        }
      }
    activeRuns.add(job)
    job.invokeOnCompletion { activeRuns.remove(job) }
  }

  fun cancelRun() {
    activeRuns.toList().forEach { it.cancel() }
  }

  private fun onStatus(address: String, frame: StatusFrame, notify: Boolean) {
    if (frame.state == StatusState.RUNNING) _runtimeState.update { it.copy(busy = true) }
    statusSink?.invoke(address, frame, notify)
  }

  private fun onPipelineEvent(e: PipelineEvent) {
    val code = e.code
    if (code != null && code != ResultCode.BUSY) {
      _runtimeState.update {
        it.copy(lastResult = LastResult(code, ResultText.text(code), System.currentTimeMillis()))
      }
    }
    appendLog(
      source = "ESP32 (${e.address.takeLast(5)})",
      action = e.action,
      outcome = e.outcome,
      detail = e.detail,
      counter = e.counter,
      latencyMs = e.latencyMs,
      persist = e.persist,
    )
  }

  // --- UI-facing calls --------------------------------------------------------------------

  fun refreshWake() {
    if (!initialized) return
    val w = bridge.wake.read()
    _runtimeState.update { it.copy(wakeNow = w, pathInUse = bridge.pathInUse()) }
  }

  fun startBridge() {
    if (initialized) bridge.start()
  }

  /** Returns field errors; empty map means saved. */
  fun updateSettings(context: Context, next: BridgeSettings): Map<String, String> {
    ensureInitialized(context)
    val errors = next.errors()
    if (errors.isNotEmpty()) return errors
    val old = _settings.value
    _settings.value = next
    store.saveSettings(next)
    if (
      old.mode != next.mode ||
        old.privilegeMode != next.privilegeMode ||
        old.cansendPath != next.cansendPath ||
        old.suArgv != next.suArgv
    ) {
      bridge.onSettingsChanged()
    }
    return emptyMap()
  }

  /** Generates and stores a new key. Returns the key bytes for the one-time sheet, or null. */
  fun provisionNewKey(context: Context): ByteArray? {
    ensureInitialized(context)
    if (pipeline.isBusy) return null
    val key = KeyAuthEngine.generateKey()
    if (!vault.provision(key)) {
      key.fill(0)
      return null
    }
    afterProvision("Generated new 256-bit key")
    return key
  }

  fun importKey(context: Context, input: String): ImportResult {
    ensureInitialized(context)
    if (pipeline.isBusy) return ImportResult.BUSY
    val key = Hex.parseKeyOrNull(input) ?: return ImportResult.INVALID
    val ok = vault.provision(key)
    key.fill(0)
    if (!ok) return ImportResult.FAILED
    afterProvision("Imported 256-bit key")
    return ImportResult.OK
  }

  private fun afterProvision(what: String) {
    engine.resetForNewKey()
    store.saveKeyRevoked(false)
    _isKeyRevoked.value = false
    _runtimeState.update {
      it.copy(
        keyFingerprint = engine.fingerprint(),
        lastAcceptedCounter = 0L,
        remoteVerified = false,
        keyStorageNote = vault.storageNote,
      )
    }
    appendLog("Key Manager", "Key provisioned", EventOutcome.INFO, "$what (fingerprint ${displayFingerprint()}); counter reset to 0", persist = true)
  }

  fun toggleRevokeKey(context: Context) {
    ensureInitialized(context)
    val next = !engine.isRevoked
    engine.setRevoked(next)
    store.saveKeyRevoked(next)
    _isKeyRevoked.value = next
    if (next) cancelRun()
    appendLog(
      "Key Manager",
      if (next) "Key revoked" else "Key re-enabled",
      if (next) EventOutcome.AUTH_REJECTED else EventOutcome.INFO,
      if (next) "All remote commands are rejected" else "Remote key enabled",
      persist = true,
    )
  }

  fun wipeKey(context: Context) {
    ensureInitialized(context)
    cancelRun()
    vault.wipe()
    engine.setRevoked(false)
    _runtimeState.update { it.copy(keyFingerprint = "", keyStorageNote = "", remoteVerified = false) }
    appendLog("Key Manager", "Key wiped", EventOutcome.INFO, "Key deleted from storage", persist = true)
  }

  fun displayFingerprint(): String =
    _runtimeState.value.keyFingerprint.chunked(2).joinToString(":").uppercase()

  fun clearLogs(context: Context) {
    ensureInitialized(context)
    _logs.value = emptyList()
    persistedLogs.clear()
    store.saveRecentLogs(emptyList())
  }

  /** Self-test: signs a packet locally and drives it through the full pipeline. */
  fun runLocalSelfTest(context: Context, replay: Boolean = false, op: RemoteOp = RemoteOp.UNLOCK) {
    ensureInitialized(context)
    launchRun {
      val address = "local-self-test"
      if (!engine.isProvisioned()) {
        appendLog("Self-Test", "Self-test", EventOutcome.INFO, "No key enrolled")
        return@launchRun
      }
      val nonce = engine.issueChallenge(address)
      val counter = if (replay) engine.lastAcceptedCounter else engine.lastAcceptedCounter + 1L
      val payload = engine.buildSignedPayload(nonce, op, counter)
      pipeline.handleWrite(address, payload)
    }
  }

  suspend fun runProbe(context: Context): ProbeReport {
    ensureInitialized(context)
    val report = bridge.runProbe()
    _runtimeState.update { it.copy(lastProbe = report) }
    return report
  }

  fun updateServiceFlags(
    isServiceRunning: Boolean? = null,
    isAdvertising: Boolean? = null,
    connectedDevices: Int? = null,
    advertisingError: String? = null,
    clearAdvertisingError: Boolean = false,
  ) {
    _runtimeState.update { cur ->
      cur.copy(
        isServiceRunning = isServiceRunning ?: cur.isServiceRunning,
        isAdvertising = isAdvertising ?: cur.isAdvertising,
        connectedDevices = connectedDevices ?: cur.connectedDevices,
        advertisingError =
          when {
            clearAdvertisingError -> null
            advertisingError != null -> advertisingError
            else -> cur.advertisingError
          },
      )
    }
  }

  fun appendLog(
    source: String,
    action: String,
    outcome: EventOutcome,
    detail: String,
    counter: Long? = null,
    latencyMs: Long? = null,
    persist: Boolean = false,
  ) {
    val entry =
      KeyEventLog(
        id = logIdSeq.incrementAndGet(),
        timestampMs = System.currentTimeMillis(),
        source = source,
        action = action,
        outcome = outcome,
        detail = detail,
        counter = counter,
        latencyMs = latencyMs,
      )
    _logs.update { (listOf(entry) + it).take(MAX_MEMORY_LOGS) }
    if (persist && initialized) schedulePersist(entry)
  }

  /** Persists authenticated outcomes at most once per 5 s. */
  private fun schedulePersist(entry: KeyEventLog) {
    synchronized(persistedLogs) {
      persistedLogs.add(0, entry)
      while (persistedLogs.size > 30) persistedLogs.removeAt(persistedLogs.size - 1)
      if (persistScheduled) return
      persistScheduled = true
    }
    scope.launch {
      delay(PERSIST_DEBOUNCE_MS)
      val snapshot = synchronized(persistedLogs) { persistedLogs.toList().also { persistScheduled = false } }
      store.saveRecentLogs(snapshot)
    }
  }

  private const val MAX_MEMORY_LOGS = 100
  private const val PERSIST_DEBOUNCE_MS = 5_000L
}
