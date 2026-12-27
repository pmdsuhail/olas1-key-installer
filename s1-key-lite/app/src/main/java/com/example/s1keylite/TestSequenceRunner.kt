package com.example.s1keylite

import com.example.s1keylite.model.RemoteOp
import com.example.s1keylite.model.ResultCode
import com.example.s1keylite.model.WakeReading
import com.example.s1keylite.bridge.RunOutcome
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay

/**
 * The Test button: Lock, wait, Unlock, wait, Boot (trunk release).
 *
 * Each step waits for the previous command to finish (the executor returns only after the frame
 * is sent or its 10 s cap trips) and then for [delayMs]. A failed or throwing step does not abort
 * the sequence: the remaining steps still run, so one press always tries all three commands.
 * Cancellation stops the sequence.
 */
class TestSequenceRunner(
  private val delayMs: Long = DEFAULT_DELAY_MS,
  private val pause: suspend (Long) -> Unit = { delay(it) },
) {
  suspend fun run(execute: suspend (RemoteOp) -> RunOutcome): List<RunOutcome> {
    val outcomes = ArrayList<RunOutcome>(SEQUENCE.size)
    SEQUENCE.forEachIndexed { i, op ->
      if (i > 0) pause(delayMs)
      outcomes +=
        try {
          execute(op)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          RunOutcome(ResultCode.INTERNAL_ERROR, 0, 1, WakeReading.UNKNOWN, WakeReading.UNKNOWN, e.message.orEmpty())
        }
    }
    return outcomes
  }

  companion object {
    const val DEFAULT_DELAY_MS = 1_500L
    val SEQUENCE: List<RemoteOp> = listOf(RemoteOp.LOCK, RemoteOp.UNLOCK, RemoteOp.BOOT)
  }
}
