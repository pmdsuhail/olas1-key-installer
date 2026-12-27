package com.example.s1keylite.ble

/**
 * Safety net: re-advertise this long after the last disconnect if nothing else restarted the advert.
 *
 * Every advertising restart makes Android pick a new random address, which makes the fob's stored
 * peer address stale. The advert is therefore left running across normal disconnects and only
 * refreshed after a long idle gap.
 */
const val IDLE_READVERTISE_MS = 15 * 60 * 1000L

enum class DisconnectRestart {
  /** Leave the running advert alone (keeps the address stable). */
  NONE,

  /** Restart the advert shortly (pairing window is armed). */
  SOON,

  /** Do nothing now; schedule the long idle safety restart. */
  IDLE_FALLBACK,
}

/** Pure decision for what to do with advertising after a central disconnects. */
fun restartAfterDisconnect(
  running: Boolean,
  pairingArmed: Boolean,
  remainingConnections: Int,
): DisconnectRestart =
  when {
    !running -> DisconnectRestart.NONE
    pairingArmed -> DisconnectRestart.SOON
    remainingConnections > 0 -> DisconnectRestart.NONE
    else -> DisconnectRestart.IDLE_FALLBACK
  }
