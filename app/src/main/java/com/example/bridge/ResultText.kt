package com.example.bridge

import com.example.model.ResultCode
import com.example.model.WakeReading

/**
 * Single string table for user-visible result wording.
 * Never says "unlocked" or "woke". "Sent" means frames were written to the shell, nothing more.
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
      ResultCode.AUTH_FAILED -> "Rejected: authentication tag did not match."
      ResultCode.REPLAY_REJECTED -> "Rejected: nonce missing, expired, already used, or counter not newer."
      ResultCode.RATE_LIMITED -> "Rejected: this client is locked out for a while."
      ResultCode.NOT_PROVISIONED_OR_REVOKED -> "Rejected: no key enrolled, or the key is revoked."
      ResultCode.BAD_PAYLOAD -> "Rejected: malformed command."
      ResultCode.OPCODE_DISABLED -> "Rejected: this command is disabled in settings."
      ResultCode.BUSY -> "Busy: another command is running."
      ResultCode.CAN_EXEC_FAILED -> "Failed: cansend could not run. Nothing was sent."
      ResultCode.CAN_EXEC_PARTIAL -> "Partly sent: some frames failed."
      ResultCode.NO_PRIVILEGE -> "Failed: no privilege to run cansend (su denied or missing)."
      ResultCode.CANCELLED -> "Cancelled."
      ResultCode.TIMEOUT -> "Timed out before all frames were sent."
      ResultCode.DRY_RUN_OK -> "Dry run: authentication passed, nothing was sent."
      ResultCode.INTERNAL_ERROR -> "Internal error. Nothing was sent."
    }

  fun wakeLabel(w: WakeReading): String =
    when (w) {
      WakeReading.AWAKE -> "appears awake ($HEURISTIC)"
      WakeReading.ASLEEP -> "appears asleep ($HEURISTIC)"
      WakeReading.UNKNOWN -> "unknown"
    }

  /** Every user-visible string, for the forbidden-phrase test. */
  fun allTexts(): List<String> =
    ResultCode.entries.map { text(it) } + WakeReading.entries.map { wakeLabel(it) }
}
