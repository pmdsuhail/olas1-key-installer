package com.example.s1keylite

import com.example.s1keylite.auth.InMemoryKeyVault
import com.example.s1keylite.auth.KeyAuthEngine
import com.example.s1keylite.auth.VerifyResult
import java.security.SecureRandom
import javax.crypto.Mac
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Deterministic SecureRandom so nonces are reproducible in tests. */
class SeededRandom(seed: Long = 1L) : SecureRandom() {
  private val r = java.util.Random(seed)

  override fun nextBytes(bytes: ByteArray) {
    r.nextBytes(bytes)
  }
}

class KeyAuthEngineTest {
  private var now = 1_000L
  private lateinit var vault: InMemoryKeyVault
  private lateinit var engine: KeyAuthEngine
  private val addr = "AA:BB:CC:DD:EE:01"
  private val other = "AA:BB:CC:DD:EE:02"

  @Before
  fun setUp() {
    now = 1_000L
    vault = InMemoryKeyVault().apply { provision(ByteArray(32) { (it + 1).toByte() }) }
    engine = KeyAuthEngine({ now }, SeededRandom())
  }

  private fun mac(): Mac = vault.newMac()!!

  private fun tagFor(nonce: ByteArray, op: Int = 0x01): ByteArray = KeyAuthEngine.computeTag(mac(), nonce, op)

  private fun goodVerify(address: String, op: Int = 0x01): VerifyResult {
    val n = engine.issueChallenge(address)
    return engine.verify(address, op, tagFor(n, op), mac())
  }

  private fun badVerify(address: String): VerifyResult {
    val n = engine.issueChallenge(address)
    val tag = tagFor(n).also { it[0] = (it[0].toInt() xor 1).toByte() }
    return engine.verify(address, 0x01, tag, mac())
  }

  @Test
  fun `accepts a correctly signed command`() {
    assertEquals(VerifyResult.OK, goodVerify(addr))
  }

  @Test
  fun `wrong tag is AUTH_FAILED`() {
    assertEquals(VerifyResult.AUTH_FAILED, badVerify(addr))
  }

  @Test
  fun `wrong opcode against the tag is AUTH_FAILED`() {
    val n = engine.issueChallenge(addr)
    assertEquals(VerifyResult.AUTH_FAILED, engine.verify(addr, 0x02, tagFor(n, 0x01), mac()))
  }

  @Test
  fun `short tag is AUTH_FAILED`() {
    val n = engine.issueChallenge(addr)
    assertEquals(VerifyResult.AUTH_FAILED, engine.verify(addr, 0x01, tagFor(n).copyOf(15), mac()))
  }

  @Test
  fun `reused nonce is rejected`() {
    val n = engine.issueChallenge(addr)
    val tag = tagFor(n)
    assertEquals(VerifyResult.OK, engine.verify(addr, 0x01, tag, mac()))
    assertEquals(VerifyResult.REPLAY_REJECTED, engine.verify(addr, 0x01, tag, mac()))
  }

  @Test
  fun `consumed nonce cannot be reused after a wrong tag`() {
    val n = engine.issueChallenge(addr)
    val bad = tagFor(n).also { it[15] = (it[15].toInt() xor 1).toByte() }
    assertEquals(VerifyResult.AUTH_FAILED, engine.verify(addr, 0x01, bad, mac()))
    assertEquals(VerifyResult.REPLAY_REJECTED, engine.verify(addr, 0x01, tagFor(n), mac()))
  }

  @Test
  fun `missing nonce is rejected as a strike`() {
    assertEquals(VerifyResult.REPLAY_REJECTED, engine.verify(addr, 0x01, ByteArray(16), mac()))
    assertEquals(1, engine.strikes(addr))
  }

  @Test
  fun `expired nonce is rejected at 15 seconds and valid just under`() {
    val n = engine.issueChallenge(addr)
    now += 15_000L
    assertEquals(VerifyResult.REPLAY_REJECTED, engine.verify(addr, 0x01, tagFor(n), mac()))
    val n2 = engine.issueChallenge(addr)
    now += 14_999L
    assertEquals(VerifyResult.OK, engine.verify(addr, 0x01, tagFor(n2), mac()))
  }

  @Test
  fun `each read replaces the previous nonce`() {
    val first = engine.issueChallenge(addr)
    val second = engine.issueChallenge(addr)
    assertFalse(first.contentEquals(second))
    assertEquals(VerifyResult.AUTH_FAILED, engine.verify(addr, 0x01, tagFor(first), mac()))
  }

  @Test
  fun `five strikes lock out for 30s then 60s`() {
    repeat(5) { assertEquals(VerifyResult.AUTH_FAILED, badVerify(addr)) }
    assertEquals(30_000L, engine.lockoutRemainingMs(addr))
    assertEquals(VerifyResult.RATE_LIMITED, goodVerify(addr))
    now += 30_000L
    assertEquals(0L, engine.lockoutRemainingMs(addr))
    repeat(5) { badVerify(addr) }
    assertEquals(60_000L, engine.lockoutRemainingMs(addr))
  }

  @Test
  fun `locked out address gets a zero challenge`() {
    repeat(5) { badVerify(addr) }
    assertTrue(engine.issueChallenge(addr).all { it.toInt() == 0 })
    assertFalse(engine.issueChallenge(other).all { it.toInt() == 0 })
    now += 30_000L
    assertFalse(engine.issueChallenge(addr).all { it.toInt() == 0 })
  }

  @Test
  fun `lockout duration caps at ten minutes`() {
    var expected = 30_000L
    repeat(10) {
      repeat(5) { badVerify(addr) }
      assertEquals(expected, engine.lockoutRemainingMs(addr))
      now += expected
      expected = minOf(expected * 2, 600_000L)
    }
  }

  @Test
  fun `lockout of one address does not affect another`() {
    repeat(5) { badVerify(addr) }
    assertTrue(engine.lockoutRemainingMs(addr) > 0)
    assertEquals(0L, engine.lockoutRemainingMs(other))
    assertEquals(VerifyResult.OK, goodVerify(other))
  }

  @Test
  fun `success resets strikes`() {
    repeat(4) { badVerify(addr) }
    assertEquals(4, engine.strikes(addr))
    assertEquals(VerifyResult.OK, goodVerify(addr))
    assertEquals(0, engine.strikes(addr))
  }

  @Test
  fun `lockout state resets after 24 hours of quiet`() {
    repeat(5) { badVerify(addr) }
    now += 30_000L
    now += 24L * 60 * 60 * 1000
    repeat(5) { badVerify(addr) }
    assertEquals(30_000L, engine.lockoutRemainingMs(addr))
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
    assertEquals(VerifyResult.OK, goodVerify(addr))
    for (i in 0 until 130) engine.issueChallenge("FF:00:00:00:%02X:%02X".format(i / 256, i % 256))
    assertTrue(engine.issueChallenge("11:11:11:11:11:11").all { it.toInt() == 0 })
    assertFalse(engine.issueChallenge(addr).all { it.toInt() == 0 })
  }

  @Test
  fun `tag is truncated to 16 bytes`() {
    assertEquals(16, tagFor(ByteArray(16)).size)
  }

  @Test
  fun `onDisconnect drops the nonce`() {
    val n = engine.issueChallenge(addr)
    engine.onDisconnect(addr)
    assertEquals(VerifyResult.REPLAY_REJECTED, engine.verify(addr, 0x01, tagFor(n), mac()))
  }

  @Test
  fun `reset clears nonces strikes lockouts and trust`() {
    assertEquals(VerifyResult.OK, goodVerify(addr))
    assertTrue(engine.isTrusted(addr))
    repeat(5) { badVerify(other) }
    val n = engine.issueChallenge(addr)
    engine.reset()
    assertFalse(engine.isTrusted(addr))
    assertEquals(0L, engine.lockoutRemainingMs(other))
    assertEquals(VerifyResult.REPLAY_REJECTED, engine.verify(addr, 0x01, tagFor(n), mac()))
  }

  @Test
  fun `clearAddress clears one address only and leaves the global counter`() {
    repeat(5) { badVerify(addr) }
    repeat(5) { badVerify(other) }
    val n = engine.issueChallenge("33:33:33:33:33:33")
    assertTrue(engine.lockoutRemainingMs(addr) > 0)
    engine.clearAddress(addr)
    assertEquals(0L, engine.lockoutRemainingMs(addr))
    assertEquals(0, engine.strikes(addr))
    assertTrue(engine.lockoutRemainingMs(other) > 0)
    // issue history of addr is gone: ten more issues are allowed again
    repeat(10) { assertFalse(engine.issueChallenge(addr).all { it.toInt() == 0 }) }
    // other address's nonce slot untouched
    assertEquals(VerifyResult.OK, engine.verify("33:33:33:33:33:33", 0x01, tagFor(n), mac()))
  }

  @Test
  fun `clearAddress drops the nonce of that address`() {
    val n = engine.issueChallenge(addr)
    engine.clearAddress(addr)
    assertEquals(VerifyResult.REPLAY_REJECTED, engine.verify(addr, 0x01, tagFor(n), mac()))
  }

  @Test
  fun `clearAddress keeps the global issue counter`() {
    for (i in 0 until 120) engine.issueChallenge("FF:00:00:00:%02X:%02X".format(i / 256, i % 256))
    engine.clearAddress("FF:00:00:00:00:00")
    assertTrue(engine.issueChallenge("22:22:22:22:22:22").all { it.toInt() == 0 })
  }

  @Test
  fun `known answer vectors`() {
    val key = ByteArray(32) { it.toByte() }
    val v = InMemoryKeyVault().apply { provision(key) }
    val nonce = ByteArray(16) { (0xA0 + it).toByte() }
    assertEquals("14d83c2e6fd222eb7bc25f220f537b01", bytesToHex(KeyAuthEngine.computeTag(v.newMac()!!, nonce, 0x01)))
    assertEquals("1d467fc98a66454e53f402cc8da5fab4", bytesToHex(KeyAuthEngine.computeTag(v.newMac()!!, nonce, 0x70)))
    assertEquals("61c2bd", bytesToHex(KeyAuthEngine.computeHint(v.newMac()!!)))
    assertArrayEquals(hexToBytes("61c2bd"), KeyAuthEngine.computeHint(v.newMac()!!))
  }
}
