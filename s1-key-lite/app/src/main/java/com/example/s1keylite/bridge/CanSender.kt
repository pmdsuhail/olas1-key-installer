package com.example.s1keylite.bridge

import com.example.s1keylite.model.ResultCode

/** Outcome of one frame. `code` is the failure class when `ok` is false. */
data class FrameResult(val ok: Boolean, val code: ResultCode? = null, val note: String = "") {
  companion object {
    val OK = FrameResult(true)
  }
}

/** A run-scoped handle. `close` must be safe to call more than once and from any thread. */
interface CanSession {
  suspend fun send(cmd: CanCommand): FrameResult

  fun close()
}

/** Opening can fail (no privilege, shell could not start). A failure carries its result code. */
sealed class OpenResult {
  data class Opened(val session: CanSession) : OpenResult()

  data class Failed(val code: ResultCode, val note: String = "") : OpenResult()
}

interface CanSender {
  suspend fun open(): OpenResult
}

/** Spawns nothing. Used for DRY_RUN. */
class DryRunCanSender : CanSender {
  override suspend fun open(): OpenResult =
    OpenResult.Opened(
      object : CanSession {
        override suspend fun send(cmd: CanCommand): FrameResult = FrameResult.OK

        override fun close() {}
      }
    )
}
