package com.example.s1keylite.bridge

import com.example.s1keylite.model.AsleepPolicy
import com.example.s1keylite.model.BridgeMode
import com.example.s1keylite.model.BridgeSettings
import com.example.s1keylite.model.RemoteOp
import com.example.s1keylite.model.ResultCode
import com.example.s1keylite.model.WakeReading
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout

/** Chooses and opens the sender for the current settings (dry run, su, direct). */
fun interface SenderSource {
  suspend fun open(settings: BridgeSettings): OpenResult
}

/** Holds the CPU awake for the run (PARTIAL_WAKE_LOCK in production). Never touches the screen. */
interface RunGuard {
  fun acquire()

  fun release()
}

object NoRunGuard : RunGuard {
  override fun acquire() {}

  override fun release() {}
}

data class RunOutcome(
  val code: ResultCode,
  val framesSent: Int,
  val framesPlanned: Int,
  val wakeBefore: WakeReading,
  val wakeAfter: WakeReading,
  val note: String = "",
)

/**
 * Runs one command: wake check, frames on a fixed schedule, wake check, result mapping.
 * The caller owns single-flight (the pipeline's run lock) and picks the dispatcher.
 * Cancellation propagates after the session and run guard are released.
 */
class CommandExecutor(
  private val settings: () -> BridgeSettings,
  private val source: SenderSource,
  private val wake: WakeState,
  private val guard: RunGuard = NoRunGuard,
  private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
  private val runCapMs: Long = RUN_CAP_MS,
) {
  /**
   * @param onRunning called once, after the asleep-policy check and before the first frame.
   */
  suspend fun run(
    op: RemoteOp,
    onRunning: (wakeBefore: WakeReading, planned: Int) -> Unit = { _, _ -> },
  ): RunOutcome {
    val s = settings()
    val cmd = CanCommand.forOp(op)
    guard.acquire()
    try {
      val before = safeRead()
      if (before == WakeReading.ASLEEP && s.asleepPolicy == AsleepPolicy.REFUSE) {
        return RunOutcome(ResultCode.REFUSED_ASLEEP, 0, 0, before, before)
      }
      onRunning(before, cmd.repeat)

      var sent = 0
      var failures = 0
      var firstFailure: FrameResult? = null
      var aborted = false
      var timedOut = false
      var openFailure: OpenResult.Failed? = null

      try {
        withTimeout(runCapMs) {
          val opened = source.open(s)
          if (opened is OpenResult.Failed) {
            openFailure = opened
            return@withTimeout
          }
          if (opened is OpenResult.Opened) {
            run {
              val session = opened.session
              try {
                val t0 = nowMs()
                var lastEnd = t0
                var consecutive = 0
                for (i in 0 until cmd.repeat) {
                  val scheduled = t0 + i * cmd.intervalMs
                  val target = if (i == 0) scheduled else maxOf(scheduled, lastEnd + cmd.intervalMs)
                  val wait = target - nowMs()
                  if (wait > 0) delay(wait)
                  val r = session.send(cmd)
                  lastEnd = nowMs()
                  if (r.ok) {
                    sent++
                    consecutive = 0
                  } else {
                    failures++
                    consecutive++
                    if (firstFailure == null) firstFailure = r
                    if (i == 0 || consecutive >= MAX_CONSECUTIVE_FAILURES) {
                      aborted = true
                      break
                    }
                  }
                }
              } finally {
                session.close()
              }
            }
          }
        }
      } catch (_: TimeoutCancellationException) {
        timedOut = true
      }

      val after = safeRead()
      val planned = cmd.repeat
      openFailure?.let {
        return RunOutcome(it.code, 0, planned, before, after, it.note)
      }
      val note = firstFailure?.note.orEmpty()
      val code =
        when {
          timedOut -> ResultCode.TIMEOUT
          failures > 0 && sent == 0 -> firstFailure?.code ?: ResultCode.CAN_EXEC_FAILED
          failures > 0 || aborted -> ResultCode.CAN_EXEC_PARTIAL
          s.mode == BridgeMode.DRY_RUN -> ResultCode.DRY_RUN_OK
          else -> mapWake(before, after)
        }
      return RunOutcome(code, sent, planned, before, after, note)
    } finally {
      guard.release()
    }
  }

  private fun safeRead(): WakeReading =
    try {
      wake.read()
    } catch (_: Exception) {
      WakeReading.UNKNOWN
    }

  companion object {
    const val RUN_CAP_MS = 10_000L
    const val MAX_CONSECUTIVE_FAILURES = 3

    /** "Sent" results only. Asleep wins over awake; unknown without asleep is SENT_WAKE_UNKNOWN. */
    fun mapWake(before: WakeReading, after: WakeReading): ResultCode =
      when {
        before == WakeReading.ASLEEP || after == WakeReading.ASLEEP -> ResultCode.SENT_APPEARS_ASLEEP
        before == WakeReading.AWAKE && after == WakeReading.AWAKE -> ResultCode.SENT_APPEARS_AWAKE
        else -> ResultCode.SENT_WAKE_UNKNOWN
      }
  }
}
