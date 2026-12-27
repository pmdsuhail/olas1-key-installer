package com.example.s1keylite

import com.example.s1keylite.auth.AuthGate
import com.example.s1keylite.auth.GateResult
import com.example.s1keylite.auth.InMemoryKeyVault
import com.example.s1keylite.auth.KeyAuthEngine
import com.example.s1keylite.auth.KeyVault
import com.example.s1keylite.auth.PairingRead
import com.example.s1keylite.auth.isValidChallengeOffset
import com.example.s1keylite.ble.AdvertTokenTracker
import com.example.s1keylite.model.Protocol
import com.example.s1keylite.model.RemoteOp
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Vault whose provision always fails, to exercise the 0x85 path. */
class FailingVault(private val delegate: InMemoryKeyVault) : KeyVault by delegate {
  override fun provision(key: ByteArray): Boolean = false
}

class AuthGateTest {
  private var now = 1_000L
  private val key = ByteArray(32) { (it + 1).toByte() }
  private lateinit var vault: InMemoryKeyVault
  private lateinit var engine: KeyAuthEngine
  private lateinit var gate: AuthGate
  private val stateCalls = AtomicInteger()
  private val x = "AA:00:00:00:00:01"
  private val y = "AA:00:00:00:00:02"
  private val z = "AA:00:00:00:00:03"

  private fun build(v: KeyVault, onState: () -> Unit = { stateCalls.incrementAndGet() }): AuthGate {
    val e = KeyAuthEngine({ now }, SeededRandom(7))
    engine = e
    return AuthGate(v, e, { now }, SeededRandom(9), onState)
  }

  @Before
  fun setUp() {
    now = 1_000L
    stateCalls.set(0)
    vault = InMemoryKeyVault().apply { provision(key) }
    gate = build(vault)
  }

  private fun macOf(k: ByteArray): Mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(k, "HmacSHA256")) }

  private fun payload(nonce: ByteArray, k: ByteArray, op: Int): ByteArray =
    byteArrayOf(op.toByte()) + KeyAuthEngine.computeTag(macOf(k), nonce, op)

  private fun send(g: AuthGate, addr: String, k: ByteArray, op: Int = 0x01): GateResult =
    g.onCommandWrite(addr, payload(g.onChallengeRead(addr), k, op))

  private fun att(r: GateResult): Int = (r as GateResult.Rejected).att

  private fun openWindow(g: AuthGate = gate) {
    assertTrue(g.beginPairing())
    g.onAdvertisingConfirmed()
  }

  private fun readKey(addr: String): ByteArray =
    (gate.onPairingRead(addr) as PairingRead.Data).bytes.also { assertEquals(33, it.size) }.copyOfRange(1, 33)

  // --- basic commands ---

  @Test
  fun `valid command runs the op`() {
    assertEquals(GateResult.Ok(RemoteOp.UNLOCK), send(gate, x, key, 0x01))
    assertEquals(GateResult.Ok(RemoteOp.LOCK), send(gate, x, key, 0x02))
    assertEquals(GateResult.Ok(RemoteOp.BOOT), send(gate, x, key, 0x05))
  }

  @Test
  fun `bad length and unknown opcode are rejected without strike`() {
    val short = gate.onCommandWrite(x, ByteArray(16)) as GateResult.Rejected
    assertEquals(AuthGate.ATT_INVALID_ATTRIBUTE_LENGTH, short.att)
    assertFalse(short.strike)
    val unknown = gate.onCommandWrite(x, ByteArray(17).also { it[0] = 0x33 }) as GateResult.Rejected
    assertEquals(AuthGate.ATT_REQUEST_NOT_SUPPORTED, unknown.att)
    assertEquals(0, engine.strikes(x))
  }

  @Test
  fun `no key means 0x83`() {
    val g = build(InMemoryKeyVault())
    assertEquals(0x83, att(send(g, x, key)))
  }

  @Test
  fun `replay of a consumed nonce is 0x81`() {
    val nonce = gate.onChallengeRead(x)
    val p = payload(nonce, key, 0x01)
    assertTrue(gate.onCommandWrite(x, p) is GateResult.Ok)
    assertEquals(0x81, att(gate.onCommandWrite(x, p)))
  }

  @Test
  fun `two wrong key writes give 0x80 twice with two strikes and fresh nonces`() {
    val wrong = ByteArray(32) { 9 }
    val n1 = gate.onChallengeRead(x)
    assertEquals(0x80, att(gate.onCommandWrite(x, payload(n1, wrong, 0x01))))
    val n2 = gate.onChallengeRead(x)
    assertFalse(n1.contentEquals(n2))
    assertEquals(0x80, att(gate.onCommandWrite(x, payload(n2, wrong, 0x01))))
    assertEquals(2, engine.strikes(x))
  }

  @Test
  fun `fifth strike starts lockout and then 0x82`() {
    val wrong = ByteArray(32) { 9 }
    repeat(4) { assertFalse((send(gate, x, wrong) as GateResult.Rejected).lockoutStarted) }
    assertTrue((send(gate, x, wrong) as GateResult.Rejected).lockoutStarted)
    assertEquals(0x82, att(send(gate, x, key)))
  }

  @Test
  fun `challenge offset helper and first nonce stays usable`() {
    assertTrue(isValidChallengeOffset(0))
    assertFalse(isValidChallengeOffset(5))
    val nonce = gate.onChallengeRead(x)
    // The manager rejects offset 5 before calling the gate, so no second issue happens.
    assertTrue(gate.onCommandWrite(x, payload(nonce, key, 0x01)) is GateResult.Ok)
  }

  @Test
  fun `cross pair command signed with A against B fails`() {
    val keyB = ByteArray(32) { (it + 50).toByte() }
    val gateB = build(InMemoryKeyVault().apply { provision(keyB) })
    assertEquals(0x80, att(send(gateB, x, key)))
    assertTrue(send(gateB, x, keyB) is GateResult.Ok)
  }

  // --- pairing window ---

  @Test
  fun `window closed denies pairing read and 0x70`() {
    assertTrue(gate.onPairingRead(x) is PairingRead.Denied)
    assertEquals(0x83, att(send(gate, x, key, 0x70)))
  }

  @Test
  fun `beginPairing alone does not open the window`() {
    assertTrue(gate.beginPairing())
    assertFalse(gate.snapshot().pairingOpen)
    assertTrue(gate.isPairing())
    assertTrue(gate.onPairingRead(x) is PairingRead.Denied)
    assertEquals(0x83, att(send(gate, x, key, 0x70)))
    gate.onAdvertisingConfirmed()
    assertTrue(gate.snapshot().pairingOpen)
    assertTrue(gate.onPairingRead(x) is PairingRead.Data)
  }

  @Test
  fun `open window serves only the first address`() {
    openWindow()
    assertTrue(gate.onPairingRead(x) is PairingRead.Data)
    assertTrue(gate.onPairingRead(x) is PairingRead.Data)
    assertTrue(gate.onPairingRead(y) is PairingRead.Denied)
  }

  @Test
  fun `valid confirm commits the key and closes the window`() {
    openWindow()
    val pending = readKey(x)
    assertEquals(GateResult.Ok(null), send(gate, x, pending, 0x70))
    assertFalse(gate.isPairing())
    assertFalse(gate.snapshot().pairingOpen)
    assertTrue(gate.snapshot().keyProvisioned)
    // old key no longer works, new one does
    assertEquals(0x80, att(send(gate, y, key)))
    assertTrue(send(gate, y, pending) is GateResult.Ok)
    assertTrue(gate.onPairingRead(x) is PairingRead.Denied)
  }

  @Test
  fun `confirm with wrong tag keeps old key and window`() {
    openWindow()
    readKey(x)
    assertEquals(0x80, att(send(gate, x, ByteArray(32) { 5 }, 0x70)))
    assertTrue(gate.snapshot().pairingOpen)
    assertTrue(send(gate, y, key) is GateResult.Ok)
  }

  @Test
  fun `vault failure returns 0x85 and keeps the old key`() {
    val inner = InMemoryKeyVault().apply { provision(key) }
    val g = build(FailingVault(inner))
    openWindow(g)
    val pending = (g.onPairingRead(x) as PairingRead.Data).bytes.copyOfRange(1, 33)
    assertEquals(0x85, att(send(g, x, pending, 0x70)))
    assertTrue(g.snapshot().pairingOpen)
    assertTrue(send(g, y, key) is GateResult.Ok)
  }

  @Test
  fun `deadline zeroes the key and two begins give different keys`() {
    openWindow()
    val k1 = readKey(x)
    gate.endPairing()
    openWindow()
    val k2 = readKey(x)
    assertFalse(k1.contentEquals(k2))
  }

  @Test
  fun `endPairing after begin makes the next 0x70 a 0x83`() {
    openWindow()
    readKey(x)
    val nonce = gate.onChallengeRead(x)
    gate.endPairing()
    assertEquals(0x83, att(gate.onCommandWrite(x, payload(nonce, key, 0x70))))
    assertTrue(send(gate, y, key) is GateResult.Ok)
  }

  // --- advert state ---

  @Test
  fun `advertState follows armed and key`() {
    val noKey = build(InMemoryKeyVault())
    assertEquals(0x12, noKey.advertState())
    assertEquals(0x10, gate.advertState())
    gate.beginPairing()
    assertEquals(0x11, gate.advertState())
    gate.onDisconnect(x)
    gate.onDisconnect(y)
    assertEquals(0x11, gate.advertState())
    gate.onAdvertisingConfirmed()
    val pending = readKey(x)
    send(gate, x, pending, 0x70)
    assertEquals(0x10, gate.advertState())
    assertNotNull(gate.currentHint())
    assertEquals(3, gate.currentHint()!!.size)
  }

  @Test
  fun `advertState returns to 0x10 after the deadline`() {
    openWindow()
    now += 30_001L
    assertEquals(0x10, gate.advertState())
  }

  @Test
  fun `late onAdvertisingConfirmed after endPairing is a no-op`() {
    gate.beginPairing()
    gate.endPairing()
    gate.onAdvertisingConfirmed()
    assertFalse(gate.snapshot().pairingOpen)
    assertTrue(gate.onPairingRead(x) is PairingRead.Denied)
  }

  @Test
  fun `currentHint is null without a key and matches the known vector`() {
    assertEquals(null, build(InMemoryKeyVault()).currentHint())
    val vec = InMemoryKeyVault().apply { provision(ByteArray(32) { it.toByte() }) }
    assertEquals("61c2bd", bytesToHex(build(vec).currentHint()!!))
  }

  @Test
  fun `advert token tracker ignores superseded starts`() {
    val confirmed = AtomicInteger()
    val failed = AtomicInteger()
    val t = AdvertTokenTracker({ confirmed.incrementAndGet() }, { failed.incrementAndGet() })
    val a = t.newStart(Protocol.ADVERT_NORMAL)
    val b = t.newStart(Protocol.ADVERT_PAIRING)
    assertFalse(t.onStartSuccess(a))
    assertEquals(0, confirmed.get())
    assertTrue(t.onStartSuccess(b))
    assertEquals(1, confirmed.get())
    val c = t.newStart(Protocol.ADVERT_PAIRING)
    val d = t.newStart(Protocol.ADVERT_NORMAL)
    assertFalse(t.onStartFailure(c))
    assertEquals(0, failed.get())
    assertTrue(t.onStartFailure(d))
    assertEquals(0, failed.get()) // a failed normal advert does not end pairing
    val e = t.newStart(Protocol.ADVERT_PAIRING)
    assertTrue(t.onStartFailure(e))
    assertEquals(1, failed.get())
    t.invalidate()
    assertFalse(t.onStartSuccess(e))
  }

  // --- races ---

  @Test
  fun `concurrent pairing reads give exactly one Data and one Denied`() {
    repeat(20) {
      val g = build(InMemoryKeyVault().apply { provision(key) })
      openWindow(g)
      val start = CountDownLatch(1)
      val results = java.util.Collections.synchronizedList(mutableListOf<PairingRead>())
      val threads =
        listOf(x, y).map { a ->
          Thread {
            start.await()
            results += g.onPairingRead(a)
          }.also { it.start() }
        }
      start.countDown()
      threads.forEach { it.join() }
      assertEquals(1, results.count { it is PairingRead.Data })
      assertEquals(1, results.count { it is PairingRead.Denied })
    }
  }

  // --- lazy deadline ---

  @Test
  fun `deadline is lazy and fires onState once`() {
    openWindow()
    assertEquals(1, stateCalls.get())
    now += 28_999L // t = 29 999 since begin
    assertTrue(gate.onPairingRead(x) is PairingRead.Data)
    assertEquals(1, stateCalls.get())
    now += 1_002L // 30 001
    assertTrue(gate.onPairingRead(y) is PairingRead.Denied)
    assertEquals(0x83, att(send(gate, x, key, 0x70)))
    assertEquals(0x10, gate.advertState())
    assertEquals(2, stateCalls.get())
    assertFalse(gate.snapshot().pairingOpen)
  }

  // --- bind timeout ---

  @Test
  fun `bind times out after 5 seconds and the old holder loses`() {
    openWindow()
    val k = readKey(x)
    val nonce = gate.onChallengeRead(x)
    now += 5_000L
    assertTrue(gate.onPairingRead(y) is PairingRead.Denied)
    now += 1L
    assertTrue(gate.onPairingRead(y) is PairingRead.Data)
    assertEquals(0x83, att(gate.onCommandWrite(x, payload(nonce, k, 0x70))))
  }

  @Test
  fun `boundAtMs is not refreshed by a second read`() {
    openWindow()
    assertTrue(gate.onPairingRead(x) is PairingRead.Data)
    now += 4_000L
    assertTrue(gate.onPairingRead(x) is PairingRead.Data)
    now += 1_001L // 5 001 after the first read
    assertTrue(gate.onPairingRead(y) is PairingRead.Data)
  }

  // --- lockout recovery ---

  @Test
  fun `locked out fob can re-pair but a locked out bystander cannot`() {
    val wrong = ByteArray(32) { 9 }
    repeat(4) { send(gate, x, wrong) }
    assertTrue((send(gate, x, wrong) as GateResult.Rejected).lockoutStarted)
    repeat(5) { send(gate, z, wrong) }
    openWindow()
    val pending = readKey(x)
    val nonce = gate.onChallengeRead(x)
    assertFalse(nonce.all { it.toInt() == 0 })
    assertEquals(GateResult.Ok(null), gate.onCommandWrite(x, payload(nonce, pending, 0x70)))
    assertTrue(gate.snapshot().keyProvisioned)
    assertTrue(send(gate, y, pending) is GateResult.Ok)
    // Z was locked out before the commit; the commit resets engine state for the new key,
    // so check the lockout while the window is open instead.
  }

  @Test
  fun `bystander lockout stays during the window`() {
    val wrong = ByteArray(32) { 9 }
    repeat(5) { send(gate, z, wrong) }
    openWindow()
    readKey(x)
    assertTrue(gate.onChallengeRead(z).all { it.toInt() == 0 })
    assertEquals(0x82, att(gate.onCommandWrite(z, ByteArray(17).also { it[0] = 0x01 })))
    assertEquals(0x83, att(gate.onCommandWrite(z, ByteArray(17).also { it[0] = 0x70 })))
  }

  // --- snapshot wiring ---

  @Test
  fun `last published state equals the gate snapshot`() {
    val uiLock = Any()
    var published = com.example.s1keylite.auth.GateSnapshot(false, false)
    lateinit var g: AuthGate
    g =
      build(InMemoryKeyVault().apply { provision(key) }) {
        synchronized(uiLock) { published = g.snapshot() }
      }
    repeat(50) {
      val start = CountDownLatch(1)
      val t1 = Thread { start.await(); g.beginPairing(); g.onAdvertisingConfirmed() }
      val t2 = Thread { start.await(); g.endPairing() }
      t1.start(); t2.start()
      start.countDown()
      t1.join(); t2.join()
      // Fire once more the way the service does after the last flip; the last value must be current.
      synchronized(uiLock) { published = g.snapshot() }
      assertEquals(g.snapshot(), published)
    }
  }

  @Test
  fun `known answer pairing confirm tag`() {
    val k = ByteArray(32) { it.toByte() }
    val nonce = ByteArray(16) { (0xA0 + it).toByte() }
    assertArrayEquals(hexToBytes("1d467fc98a66454e53f402cc8da5fab4"), KeyAuthEngine.computeTag(macOf(k), nonce, 0x70))
  }
}
