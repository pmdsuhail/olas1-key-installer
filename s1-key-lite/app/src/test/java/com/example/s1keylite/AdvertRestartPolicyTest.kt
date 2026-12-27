package com.example.s1keylite

import com.example.s1keylite.ble.DisconnectRestart
import com.example.s1keylite.ble.IDLE_READVERTISE_MS
import com.example.s1keylite.ble.restartAfterDisconnect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvertRestartPolicyTest {
  @Test
  fun normalDisconnectAfterCommandDoesNotRestartAdvertising_soTheRandomAddressStaysStable() {
    val d = restartAfterDisconnect(running = true, pairingArmed = false, remainingConnections = 0)
    assertEquals(DisconnectRestart.IDLE_FALLBACK, d)
    assertTrue(d != DisconnectRestart.SOON)
  }

  @Test
  fun disconnectWithOtherConnectionActiveDoesNothing() {
    assertEquals(
      DisconnectRestart.NONE,
      restartAfterDisconnect(running = true, pairingArmed = false, remainingConnections = 1),
    )
  }

  @Test
  fun disconnectWhilePairingArmedStillRestartsSoon() {
    assertEquals(
      DisconnectRestart.SOON,
      restartAfterDisconnect(running = true, pairingArmed = true, remainingConnections = 2),
    )
    assertEquals(
      DisconnectRestart.SOON,
      restartAfterDisconnect(running = true, pairingArmed = true, remainingConnections = 0),
    )
  }

  @Test
  fun disconnectWhenNotRunningDoesNothing() {
    assertEquals(
      DisconnectRestart.NONE,
      restartAfterDisconnect(running = false, pairingArmed = true, remainingConnections = 0),
    )
  }

  @Test
  fun idleReadvertiseIsNeverNearImmediate() {
    assertTrue(IDLE_READVERTISE_MS >= 60_000L)
  }
}
