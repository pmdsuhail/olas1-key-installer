package com.example.s1keylite

import com.example.s1keylite.auth.AuthGate
import com.example.s1keylite.auth.InMemoryKeyVault
import com.example.s1keylite.auth.KeyAuthEngine
import com.example.s1keylite.auth.PairingRead
import com.example.s1keylite.ble.IdleConnectionPolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IdleConnectionPolicyTest {
  private val job = SupervisorJob()
  private val scope = CoroutineScope(job + Dispatchers.Unconfined)
  private val release = CompletableDeferred<Unit>()
  private val cancelled = java.util.Collections.synchronizedList(mutableListOf<String>())

  @After
  fun tearDown() {
    job.cancel()
  }

  private fun policy(isActive: (String) -> Boolean) =
    IdleConnectionPolicy(scope, { release.await() }, isActive, { cancelled += it })

  @Test
  fun `idle connection is cancelled once after the delay`() {
    val p = policy { false }
    p.onConnect("X")
    assertTrue(cancelled.isEmpty())
    release.complete(Unit)
    assertEquals(listOf("X"), cancelled)
  }

  @Test
  fun `active or bound connection is not cancelled`() {
    val p = policy { it == "X" }
    p.onConnect("X")
    release.complete(Unit)
    assertTrue(cancelled.isEmpty())
  }

  @Test
  fun `disconnect before the delay means no cancel`() {
    val p = policy { false }
    p.onConnect("X")
    p.onDisconnect("X")
    release.complete(Unit)
    assertTrue(cancelled.isEmpty())
  }

  @Test
  fun `second onConnect replaces the first job`() {
    val p = policy { false }
    p.onConnect("X")
    p.onConnect("X")
    release.complete(Unit)
    assertEquals(listOf("X"), cancelled)
  }

  @Test
  fun `bound pairing session that holds is cancelled after the bind times out`() {
    var now = 0L
    val key = ByteArray(32) { (it + 1).toByte() }
    val gate =
      AuthGate(
        InMemoryKeyVault().apply { provision(key) },
        KeyAuthEngine({ now }, SeededRandom(3)),
        { now },
        SeededRandom(4),
        {},
      )
    gate.beginPairing()
    gate.onAdvertisingConfirmed()
    val p = policy { gate.isActive(it) }
    p.onConnect("X")
    assertTrue(gate.onPairingRead("X") is PairingRead.Data)
    assertTrue(gate.isActive("X"))
    now += 10_001L
    release.complete(Unit)
    assertEquals(listOf("X"), cancelled)
  }

  @Test
  fun `four idle connections are all cancelled`() {
    val p = policy { false }
    listOf("X1", "X2", "X3", "X4").forEach { p.onConnect(it) }
    release.complete(Unit)
    assertEquals(setOf("X1", "X2", "X3", "X4"), cancelled.toSet())
    assertEquals(4, cancelled.size)
  }

  @Test
  fun `clear cancels every pending job`() {
    val p = policy { false }
    p.onConnect("X1")
    p.onConnect("X2")
    p.clear()
    release.complete(Unit)
    assertTrue(cancelled.isEmpty())
  }
}
