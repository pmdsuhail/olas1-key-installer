package com.example.s1keylite.bridge

import com.example.s1keylite.model.ResultCode
import com.example.s1keylite.model.WakeReading

/**
 * Single string table for user-visible result wording.
 * Never says "unlocked" or "woke". "Sent" means frames were written, nothing more.
 */
object ResultText {
  const val HEURISTIC = "screen heuristic"

  fun text(code: ResultCode): String =
    when (code) {
      ResultCode.SENT_APPEARS_AWAKE -> "Frames sent, not confirmed. Head unit appeared awake ($HEURISTIC)."
      ResultCode.SENT_APPEARS_ASLEEP ->
        "Frames sent, but the head unit appeared asleep ($HEURISTIC). The scooter probably did not receive them."
      ResultCode.SENT_WAKE_UNKNOWN -> "Frames sent, not confirmed. Awake state could not be read."
      ResultCode.REFUSED_ASLEEP -> "Nothing sent. Head unit appeared asleep ($HEURISTIC) and the policy is to refuse."
      ResultCode.BAD_PAYLOAD -> "Rejected: malformed command."
      ResultCode.BUSY -> "Busy: another command is running."
      ResultCode.CAN_EXEC_FAILED -> "Failed: cansend could not run. Nothing was sent."
      ResultCode.CAN_EXEC_PARTIAL -> "Partly sent: some frames failed."
      ResultCode.NO_PRIVILEGE -> "Failed: CAN daemon unreachable."
      ResultCode.CANCELLED -> "Cancelled."
      ResultCode.TIMEOUT -> "Timed out before all frames were sent."
      ResultCode.DRY_RUN_OK -> "Dry run: nothing was sent."
      ResultCode.INTERNAL_ERROR -> "Internal error. Nothing was sent."
    }

  fun wakeLabel(w: WakeReading): String =
    when (w) {
      WakeReading.AWAKE -> "appears awake ($HEURISTIC)"
      WakeReading.ASLEEP -> "appears asleep ($HEURISTIC)"
      WakeReading.UNKNOWN -> "unknown"
    }
}
