package com.example.s1keylite.auth

/**
 * Pairing window state. Pure data holder; every access happens under the [AuthGate] lock.
 * [key] is the pending key, zeroed by [zero].
 */
class PairingSession(val key: ByteArray, val deadline: Long) {
  /** True once the 0x11 advert is confirmed on the air. Only then is the key served. */
  var open: Boolean = false

  var boundAddr: String? = null

  /** Time of the first Pairing read that created the bind. Never refreshed. */
  var boundAtMs: Long = 0L

  fun zero() {
    key.fill(0)
    open = false
    boundAddr = null
  }
}
