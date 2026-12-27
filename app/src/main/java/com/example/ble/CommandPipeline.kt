package com.example.ble

import com.example.auth.KeyAuthEngine
import com.example.auth.VerifyResult
import com.example.bridge.ResultText
import com.example.bridge.RunOutcome
import com.example.model.BridgeSettings
import com.example.model.EventOutcome
import com.example.model.RemoteOp
import com.example.model.ResultCode
import com.example.model.StatusFrame
import com.example.model.WakeReading
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** One line for the Monitor log. `persist` is true only for authenticated outcomes and lockout starts. */
data class PipelineEvent(
  val address: String,
  val action: String,
  val outcome: EventOutcome,
  val detail: String,
  val code: ResultCode? = null,
  val persist: Boolean = false,
  val counter: Long? = null,
  val latencyMs: Long? = null,
)

typealias RunFunction =
  suspend (op: RemoteOp, onRunning: (WakeReading, Int) -> Unit) -> RunOutcome

/**
 * Implements verification order 4.3 steps 1 to 11. Pure Kotlin.
 *
 * @param emit stores the per-connection Status frame; `notify` is false for coalesced rejections.
 */
class CommandPipeline(
  private val engine: KeyAuthEngine,
  private val settings: () -> BridgeSettings,
  private val execute: RunFunction,
  private val clock: () -> Long,
  private val emit: (address: String, frame: StatusFrame, notify: Boolean) -> Unit,
  private val log: (PipelineEvent) -> Unit,
  private val onLockoutStarted: (address: String) -> Unit = {},
  private val onCounterCommitted: (Long) -> Unit = {},
) {
  private val runLock = Mutex()
  private val lastRejectAt = HashMap<String, Long>()
  private val suppressed = HashMap<String, Int>()
  private val lastLockoutLogAt = HashMap<String, Long>()

  val isBusy: Boolean
    get() = runLock.isLocked

  /** Handles one validated-length Command write. Returns the final result code. */
  suspend fun handleWrite(address: String, payload: ByteArray): ResultCode {
    val opByte: Byte = payload.firstOrNull()?.takeIf { RemoteOp.fromWire(it) != null } ?: 0

    // Steps 1 to 3: payload shape, provisioned and not revoked, lockout.
    engine.precheck(address, payload)?.let { return reject(address, it.code, opByte, it.reason) }

    // Step 4: single flight. Nothing is consumed if this fails.
    if (!runLock.tryLock()) return reject(address, ResultCode.BUSY, opByte, "Another command is running")

    var held = true
    try {
      // Steps 5 to 8: nonce, counter, HMAC, strikes and trust.
      val v = engine.verify(address, payload)
      if (v is VerifyResult.Rejected) {
        if (v.lockoutStarted) lockoutStarted(address)
        return reject(address, v.code, opByte, v.reason)
      }
      v as VerifyResult.Accepted
      val started = clock()

      // Step 9: persist the counter before doing anything.
      if (!engine.commit(v.counter)) {
        return authenticated(address, ResultCode.INTERNAL_ERROR, v.op, "Could not persist counter", v.counter, started)
      }
      onCounterCommitted(v.counter)

      // Step 10: opcode enabled in settings.
      if (v.op !in settings().enabledOps) {
        return authenticated(address, ResultCode.OPCODE_DISABLED, v.op, "Disabled in settings", v.counter, started)
      }

      // Step 11: execute.
      val outcome =
        try {
          execute(v.op) { wakeBefore, planned ->
            emit(address, StatusFrame.running(v.op, wakeBefore, planned), true)
          }
        } catch (e: CancellationException) {
          withContext(NonCancellable) {
            authenticated(address, ResultCode.CANCELLED, v.op, "Run cancelled", v.counter, started)
          }
          throw e
        } catch (e: Exception) {
          return authenticated(address, ResultCode.INTERNAL_ERROR, v.op, "Unexpected failure", v.counter, started)
        }
      val frame =
        StatusFrame.done(
          outcome.code, v.op.wire, outcome.wakeBefore, outcome.wakeAfter, outcome.framesSent, outcome.framesPlanned,
        )
      emit(address, frame, true)
      log(
        PipelineEvent(
          address = address,
          action = if (v.op == RemoteOp.UNLOCK) "Unlock command" else "Lock command",
          outcome = outcomeFor(outcome.code),
          detail =
            buildString {
              append(ResultText.text(outcome.code))
              append(" Frames ${outcome.framesSent}/${outcome.framesPlanned}.")
              append(" Before: ${ResultText.wakeLabel(outcome.wakeBefore)}.")
              append(" After: ${ResultText.wakeLabel(outcome.wakeAfter)}.")
              if (outcome.note.isNotBlank()) append(" ${outcome.note}")
            },
          code = outcome.code,
          persist = true,
          counter = v.counter,
          latencyMs = clock() - started,
        )
      )
      return outcome.code
    } finally {
      if (held) {
        held = false
        withContext(NonCancellable) { runLock.unlock() }
      }
    }
  }

  private fun authenticated(
    address: String,
    code: ResultCode,
    op: RemoteOp,
    detail: String,
    counter: Long,
    startedAt: Long,
  ): ResultCode {
    emit(address, StatusFrame.done(code, op.wire), true)
    log(
      PipelineEvent(
        address, "Authenticated command", outcomeFor(code), "${ResultText.text(code)} $detail",
        code, persist = true, counter = counter, latencyMs = clock() - startedAt,
      )
    )
    return code
  }

  /** Unauthenticated or pre-run rejection: one notification and one log line per address per 5 s. */
  private fun reject(address: String, code: ResultCode, opByte: Byte, detail: String): ResultCode {
    val now = clock()
    val last = lastRejectAt[address]
    val frame = StatusFrame.done(code, opByte)
    if (last != null && now - last < COALESCE_MS) {
      suppressed[address] = (suppressed[address] ?: 0) + 1
      emit(address, frame, false)
      return code
    }
    val extra = suppressed.remove(address) ?: 0
    lastRejectAt[address] = now
    emit(address, frame, true)
    log(
      PipelineEvent(
        address = address,
        action = "Write rejected",
        outcome = outcomeFor(code),
        detail = ResultText.text(code) + (if (extra > 0) " (+$extra more)" else "") + " [$detail]",
        code = code,
      )
    )
    return code
  }

  private fun lockoutStarted(address: String) {
    onLockoutStarted(address)
    val now = clock()
    val last = lastLockoutLogAt[address]
    if (last != null && now - last < COALESCE_MS) return
    lastLockoutLogAt[address] = now
    log(
      PipelineEvent(
        address, "Lockout", EventOutcome.RATE_LIMITED, "lockout started for $address",
        ResultCode.RATE_LIMITED, persist = true,
      )
    )
  }

  /** Drops per-address bookkeeping when a connection ends. */
  fun onDisconnect(address: String) {
    lastRejectAt.remove(address)
    suppressed.remove(address)
  }

  companion object {
    const val COALESCE_MS = 5_000L

    fun outcomeFor(code: ResultCode): EventOutcome =
      when (code) {
        ResultCode.SENT_APPEARS_AWAKE,
        ResultCode.SENT_APPEARS_ASLEEP,
        ResultCode.SENT_WAKE_UNKNOWN -> EventOutcome.SENT
        ResultCode.DRY_RUN_OK -> EventOutcome.DRY_RUN
        ResultCode.AUTH_FAILED,
        ResultCode.NOT_PROVISIONED_OR_REVOKED,
        ResultCode.BAD_PAYLOAD -> EventOutcome.AUTH_REJECTED
        ResultCode.REPLAY_REJECTED -> EventOutcome.REPLAY_BLOCKED
        ResultCode.RATE_LIMITED -> EventOutcome.RATE_LIMITED
        ResultCode.REFUSED_ASLEEP,
        ResultCode.OPCODE_DISABLED -> EventOutcome.REFUSED
        ResultCode.BUSY,
        ResultCode.CANCELLED -> EventOutcome.INFO
        else -> EventOutcome.BRIDGE_ERROR
      }
  }
}
