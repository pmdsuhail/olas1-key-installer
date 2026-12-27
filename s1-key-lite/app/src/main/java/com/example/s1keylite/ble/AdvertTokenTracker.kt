package com.example.s1keylite.ble

import com.example.s1keylite.model.Protocol

/**
 * Tracks which advertising start is current. Each start gets a token and remembers the state it
 * advertised. Results for a superseded start are ignored, so a late success from an old normal
 * advert can never open the pairing window. Pure Kotlin, no android.bluetooth.
 */
class AdvertTokenTracker(
  private val onPairingAdvertConfirmed: () -> Unit,
  private val onPairingAdvertFailed: () -> Unit,
) {
  private var current = 0
  private val states = HashMap<Int, Int>()

  /** Registers a new start with the state it advertises. Supersedes every earlier token. */
  @Synchronized
  fun newStart(state: Int): Int {
    current += 1
    states.clear()
    states[current] = state
    return current
  }

  @Synchronized fun isCurrent(token: Int): Boolean = token == current && states.containsKey(token)

  @Synchronized fun stateOf(token: Int): Int? = states[token]

  /** Invalidates every token, for example on stop. */
  @Synchronized
  fun invalidate() {
    current += 1
    states.clear()
  }

  /** Returns true when the token was current. */
  fun onStartSuccess(token: Int): Boolean {
    val state = synchronized(this) { if (isCurrent(token)) stateOf(token) else null } ?: return false
    if (state == Protocol.ADVERT_PAIRING) onPairingAdvertConfirmed()
    return true
  }

  /** Returns true when the token was current. A failed 0x11 start ends pairing. */
  fun onStartFailure(token: Int): Boolean {
    val state = synchronized(this) { if (isCurrent(token)) stateOf(token) else null } ?: return false
    if (state == Protocol.ADVERT_PAIRING) onPairingAdvertFailed()
    return true
  }
}
