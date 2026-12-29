package com.example

import com.example.auth.CounterStore
import com.example.auth.Hex
import com.example.auth.InMemoryKeyVault
import com.example.auth.KeyAuthEngine
import com.example.auth.VerifyResult
import com.example.model.RemoteOp
import com.example.model.ResultCode
import java.security.SecureRandom
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeCounterStore(var value: Long = 0L, var failCommit: Boolean = false) : CounterStore {
  override fun load(): Long = value

  override fun commit(counter: Long): Boolean {
    if (failCommit) return false
    value = counter
    return true
  }
}

class KeyAuthEngineTest {
  private var now = 1_000L
  private lateinit var vault: InMemoryKeyVault
  private lateinit var counters: FakeCounterStore
  private lateinit var engine: KeyAuthEngine
  private val addr = "AA:BB:CC:DD:EE:01"
  private val other = "AA:BB:CC:DD:EE:02"

  @Before
  fun setUp() {
    now = 1_000L
    vault = InMemoryKeyVault().apply { provision(ByteArray(32) { (it + 1).toByte() }) }
    counters = FakeCounterStore()
    engine = KeyAuthEngine(vault, counters, { now })
  }

  private fun signedFor(address: String, counter: Long, op: RemoteOp = RemoteOp.UNLOCK): ByteArray {
    val nonce = engine.issueChallenge(address)
    return engine.buildSignedPayload(nonce, op, counter)
  }

  private fun badTag(address: String, counter: Long): ByteArray =
    signedFor(address, counter).also { it[10] = (it[10].toInt() xor 0x01).toByte() }

  private fun rejected(r: VerifyResult) = r as VerifyResult.Rejected

  @Test
  fun `design test vector`() {
    val key = ByteArray(32) { it.toByte() }
    val v = InMemoryKeyVault().apply { provision(key) }
    val fixed =
      object : SecureRandom() {
        override fun nextBytes(bytes: ByteArray) {
          for (i in bytes.indices) bytes[i] = (0xA0 + i).toByte()
        }
      }
    val e = KeyAuthEngine(v, FakeCounterStore(), { now }, fixed)
    val nonce = e.issueChallenge(addr)
    val payload = e.buildSignedPayload(nonce, RemoteOp.UNLOCK, 1L)
    assertEquals("01" + "00000001" + "459ed4c19629ad64f05e8321e36b3c", Hex.encode(payload))
    assertEquals("5fad4e7ade05", v.fingerprint())
    assertTrue(e.verify(addr, payload) is VerifyResult.Accepted)
  }

  @Test
  fun `valid payload is accepted`() {
    val r = engine.verify(addr, signedFor(addr, 1))
    assertEquals(VerifyResult.Accepted(RemoteOp.UNLOCK, 1L), r)
  }

  @Test
  fun `replay of same payload is rejected`() {
    val p = signedFor(addr, 1)
    assertTrue(engine.verify(addr, p) is VerifyResult.Accepted)
    assertTrue(engine.commit(1))
    assertEquals(ResultCode.REPLAY_REJECTED, rejected(engine.verify(addr, p)).code)
  }

  @Test
  fun `stale counter with fresh nonce is rejected`() {
    assertTrue(engine.verify(addr, signedFor(addr, 5)) is VerifyResult.Accepted)
    engine.commit(5)
    val r = rejected(engine.verify(addr, signedFor(addr, 5)))
    assertEquals(ResultCode.REPLAY_REJECTED, r.code)
    assertTrue(r.strike)
  }

  @Test
  fun `expired nonce is rejected at 15 seconds`() {
    val p = signedFor(addr, 1)
    now += 15_000L
    assertEquals(ResultCode.REPLAY_REJECTED, rejected(engine.verify(addr, p)).code)
  }

  @Test
  fun `nonce just under ttl is accepted`() {
    val p = signedFor(addr, 1)
    now += 14_999L
    assertTrue(engine.verify(addr, p) is VerifyResult.Accepted)
  }

  @Test
  fun `consumed nonce cannot be reused after a wrong tag`() {
    val nonce = engine.issueChallenge(addr)
    val good = engine.buildSignedPayload(nonce, RemoteOp.UNLOCK, 1)
    val bad = good.copyOf().also { it[19] = (it[19].toInt() xor 1).toByte() }
    assertEquals(ResultCode.AUTH_FAILED, rejected(engine.verify(addr, bad)).code)
    assertEquals(ResultCode.REPLAY_REJECTED, rejected(engine.verify(addr, good)).code)
  }

  @Test
  fun `wrong tag is AUTH_FAILED`() {
    assertEquals(ResultCode.AUTH_FAILED, rejected(engine.verify(addr, badTag(addr, 1))).code)
  }

  @Test
  fun `five strikes lock out for 30s then 60s`() {
    repeat(4) { assertFalse(rejected(engine.verify(addr, badTag(addr, 1))).lockoutStarted) }
    assertTrue(rejected(engine.verify(addr, badTag(addr, 1))).lockoutStarted)
    assertEquals(30_000L, engine.lockoutRemainingMs(addr))
    assertEquals(ResultCode.RATE_LIMITED, rejected(engine.verify(addr, signedFor(addr, 1))).code)
    now += 30_000L
    assertEquals(0L, engine.lockoutRemainingMs(addr))
    // strikes reset at lockout end: four more strikes do not lock out
    repeat(4) { assertFalse(rejected(engine.verify(addr, badTag(addr, 1))).lockoutStarted) }
    assertTrue(rejected(engine.verify(addr, badTag(addr, 1))).lockoutStarted)
    assertEquals(60_000L, engine.lockoutRemainingMs(addr))
  }

  @Test
  fun `lockout of one address does not affect another`() {
    repeat(5) { engine.verify(addr, badTag(addr, 1)) }
    assertTrue(engine.lockoutRemainingMs(addr) > 0)
    assertEquals(0L, engine.lockoutRemainingMs(other))
    assertTrue(engine.verify(other, signedFor(other, 1)) is VerifyResult.Accepted)
  }

  @Test
  fun `lockout duration caps at ten minutes`() {
    var expected = 30_000L
    repeat(10) {
      repeat(5) { engine.verify(addr, badTag(addr, 1)) }
      assertEquals(expected, engine.lockoutRemainingMs(addr))
      now += expected
      expected = minOf(expected * 2, 600_000L)
    }
  }

  @Test
  fun `non strike rejections do not count`() {
    repeat(10) { assertEquals(ResultCode.BAD_PAYLOAD, rejected(engine.verify(addr, ByteArray(19))).code) }
    val unknownOp = signedFor(addr, 1).also { it[0] = 0x7E }
    assertEquals(ResultCode.BAD_PAYLOAD, rejected(engine.verify(addr, unknownOp)).code)
    assertEquals(0L, engine.lockoutRemainingMs(addr))
  }

  @Test
  fun `revoked key is rejected without strike`() {
    val p = signedFor(addr, 1)
    engine.setRevoked(true)
    val r = rejected(engine.verify(addr, p))
    assertEquals(ResultCode.NOT_PROVISIONED_OR_REVOKED, r.code)
    assertFalse(r.strike)
  }

  @Test
  fun `not provisioned is rejected`() {
    val empty = KeyAuthEngine(InMemoryKeyVault(), FakeCounterStore(), { now })
    val r = rejected(empty.verify(addr, ByteArray(20).also { it[0] = 1 }))
    assertEquals(ResultCode.NOT_PROVISIONED_OR_REVOKED, r.code)
  }

  @Test
  fun `verify alone does not advance the counter`() {
    assertTrue(engine.verify(addr, signedFor(addr, 7)) is VerifyResult.Accepted)
    assertEquals(0L, engine.lastAcceptedCounter)
    assertEquals(0L, counters.value)
    assertTrue(engine.commit(7))
    assertEquals(7L, counters.value)
    assertEquals(7L, engine.lastAcceptedCounter)
  }

  @Test
  fun `counter persist failure does not advance`() {
    counters.failCommit = true
    assertTrue(engine.verify(addr, signedFor(addr, 3)) is VerifyResult.Accepted)
    assertFalse(engine.commit(3))
    assertEquals(0L, engine.lastAcceptedCounter)
  }

  @Test
  fun `per address issue cap returns zeroed nonce`() {
    repeat(10) { assertFalse(engine.issueChallenge(addr).all { it.toInt() == 0 }) }
    assertTrue(engine.issueChallenge(addr).all { it.toInt() == 0 })
    now += 60_000L
    assertFalse(engine.issueChallenge(addr).all { it.toInt() == 0 })
  }

  @Test
  fun `global cap serves only trusted addresses`() {
    assertTrue(engine.verify(addr, signedFor(addr, 1)) is VerifyResult.Accepted)
    for (i in 0 until 130) engine.issueChallenge("FF:00:00:00:%02X:%02X".format(i / 256, i % 256))
    assertTrue(engine.issueChallenge("11:11:11:11:11:11").all { it.toInt() == 0 })
    assertFalse(engine.issueChallenge(addr).all { it.toInt() == 0 })
  }

  @Test
  fun `nonce is cleared on disconnect`() {
    val p = signedFor(addr, 1)
    engine.onDisconnect(addr)
    assertEquals(ResultCode.REPLAY_REJECTED, rejected(engine.verify(addr, p)).code)
  }

  @Test
  fun `each read replaces the previous nonce`() {
    val first = engine.issueChallenge(addr)
    val second = engine.issueChallenge(addr)
    assertFalse(first.contentEquals(second))
    val oldPayload = engine.buildSignedPayload(first, RemoteOp.UNLOCK, 1)
    assertEquals(ResultCode.AUTH_FAILED, rejected(engine.verify(addr, oldPayload)).code)
  }

  @Test
  fun `fingerprint is stable and 12 hex chars`() {
    assertEquals(12, vault.fingerprint().length)
    assertArrayEquals(vault.fingerprint().toByteArray(), vault.fingerprint().toByteArray())
  }

  @Test
  fun `key parse is strict`() {
    assertTrue(Hex.parseKeyOrNull("00".repeat(32)) == null)
    assertTrue(Hex.parseKeyOrNull("ab".repeat(31)) == null)
    assertTrue(Hex.parseKeyOrNull("zz".repeat(32)) == null)
    assertTrue(Hex.parseKeyOrNull("AB:".repeat(31) + "AB") != null)
  }
}
