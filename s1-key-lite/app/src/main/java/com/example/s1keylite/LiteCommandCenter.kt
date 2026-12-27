package com.example.s1keylite

import android.content.Context
import com.example.s1keylite.bridge.AndroidRunGuard
import com.example.s1keylite.bridge.CommandExecutor
import com.example.s1keylite.bridge.GrpcLoopbackCanSender
import com.example.s1keylite.bridge.PowerManagerWakeState
import com.example.s1keylite.bridge.ResultText
import com.example.s1keylite.bridge.RunOutcome
import com.example.s1keylite.bridge.SenderSource
import com.example.s1keylite.model.LiteConfig
import com.example.s1keylite.model.LiteUiState
import com.example.s1keylite.model.RemoteOp
import com.example.s1keylite.model.ResultCode
import com.example.s1keylite.model.WakeReading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/**
 * The one place commands are executed. UI buttons, the Test sequence and BLE writes all end up
 * in [execute] via [runCommand] / [runTestSequence]. One command (or one whole Test sequence)
 * runs at a time; anything arriving meanwhile gets [ResultCode.BUSY] without sending.
 */
class CommandCenter(
  private val execute: suspend (RemoteOp) -> RunOutcome,
  private val testRunner: TestSequenceRunner = TestSequenceRunner(),
  val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
  private val _state = MutableStateFlow(LiteUiState())
  val state: StateFlow<LiteUiState> = _state.asStateFlow()

  private val runLock = Mutex()

  /** Runs one command. Returns BUSY without sending if another run is in progress. */
  suspend fun runCommand(op: RemoteOp): RunOutcome {
    if (!runLock.tryLock()) return busy()
    return try {
      setBusy(true)
      executeAndPublish(op)
    } finally {
      setBusy(false)
      runLock.unlock()
    }
  }

  /** Lock -> wait -> Unlock -> wait -> Boot, holding the run lock for the whole sequence. */
  suspend fun runTestSequence(): List<RunOutcome> {
    if (!runLock.tryLock()) return listOf(busy())
    return try {
      setBusy(true)
      testRunner.run { op -> executeAndPublish(op) }
    } finally {
      setBusy(false)
      runLock.unlock()
    }
  }

  fun submit(op: RemoteOp): Job = scope.launch { runCommand(op) }

  fun submitTestSequence(): Job = scope.launch { runTestSequence() }

  fun updateBle(
    serviceRunning: Boolean? = null,
    advertising: Boolean? = null,
    connectedDevices: Int? = null,
    bleError: String? = null,
    clearBleError: Boolean = false,
    keyProvisioned: Boolean? = null,
    pairingOpen: Boolean? = null,
  ) {
    _state.update {
      it.copy(
        serviceRunning = serviceRunning ?: it.serviceRunning,
        advertising = advertising ?: it.advertising,
        connectedDevices = connectedDevices ?: it.connectedDevices,
        bleError = if (clearBleError) null else bleError ?: it.bleError,
        keyProvisioned = keyProvisioned ?: it.keyProvisioned,
        pairingOpen = pairingOpen ?: it.pairingOpen,
      )
    }
  }

  private suspend fun executeAndPublish(op: RemoteOp): RunOutcome {
    val outcome = execute(op)
    _state.update { it.copy(lastResultText = "${label(op)}: ${ResultText.text(outcome.code)}") }
    return outcome
  }

  private fun setBusy(b: Boolean) = _state.update { it.copy(busy = b) }

  private fun busy(): RunOutcome {
    val o = RunOutcome(ResultCode.BUSY, 0, 0, WakeReading.UNKNOWN, WakeReading.UNKNOWN)
    _state.update { it.copy(lastResultText = ResultText.text(ResultCode.BUSY)) }
    return o
  }

  companion object {
    fun label(op: RemoteOp): String =
      when (op) {
        RemoteOp.UNLOCK -> "Unlock"
        RemoteOp.LOCK -> "Lock"
        RemoteOp.BOOT -> "Boot"
      }
  }
}

/** Process-wide holder, initialised from MainActivity, BleKeyService or the boot receiver. */
object LiteCommandCenter {
  @Volatile private var instance: CommandCenter? = null

  fun isInitialized(): Boolean = instance != null

  fun init(context: Context): CommandCenter =
    instance
      ?: synchronized(this) {
        instance
          ?: run {
            val app = context.applicationContext
            val executor =
              CommandExecutor(
                settings = { LiteConfig.SETTINGS },
                source = SenderSource { s -> GrpcLoopbackCanSender({ s }).open() },
                wake = PowerManagerWakeState(app),
                guard = AndroidRunGuard(app),
              )
            CommandCenter(execute = { op -> executor.run(op) }).also { instance = it }
          }
      }

  fun get(): CommandCenter = checkNotNull(instance) { "LiteCommandCenter.init not called" }
}
