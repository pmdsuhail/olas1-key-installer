package com.example.s1keylite

import com.example.s1keylite.model.Protocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

fun hexToBytes(s: String): ByteArray = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

fun bytesToHex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

class ProtocolTest {
  @Test
  fun `uuids`() {
    assertEquals("4f4c4131-0001-4b45-5900-533150524f00", Protocol.SERVICE_UUID.toString())
    assertEquals("4f4c4131-0002-4b45-5900-533150524f00", Protocol.CHAR_CHALLENGE_UUID.toString())
    assertEquals("4f4c4131-0003-4b45-5900-533150524f00", Protocol.CHAR_COMMAND_UUID.toString())
    assertEquals("4f4c4131-0004-4b45-5900-533150524f00", Protocol.CHAR_STATUS_UUID.toString())
    assertEquals("4f4c4131-0005-4b45-5900-533150524f00", Protocol.CHAR_PAIRING_UUID.toString())
  }

  @Test
  fun `sizes and codes`() {
    assertEquals(17, Protocol.COMMAND_SIZE)
    assertEquals(16, Protocol.NONCE_SIZE)
    assertEquals(16, Protocol.TAG_SIZE)
    assertEquals(32, Protocol.KEY_SIZE)
    assertEquals(33, Protocol.PAIRING_SIZE)
    assertEquals(3, Protocol.HINT_SIZE)
    assertEquals(0x70, Protocol.PAIR_CONFIRM)
    assertEquals(0x80, Protocol.ATT_AUTH_FAILED)
    assertEquals(0x81, Protocol.ATT_REPLAY_REJECTED)
    assertEquals(0x82, Protocol.ATT_RATE_LIMITED)
    assertEquals(0x83, Protocol.ATT_NOT_PAIRED)
    assertEquals(0x85, Protocol.ATT_STORE_FAILED)
    assertEquals(0xFFFF, Protocol.COMPANY_ID)
    assertEquals(0x10, Protocol.ADVERT_NORMAL)
    assertEquals(0x11, Protocol.ADVERT_PAIRING)
    assertEquals(0x12, Protocol.ADVERT_NO_KEY)
  }

  @Test
  fun `advert builder and parser for all three states`() {
    val hint = byteArrayOf(0x61, 0xC2.toByte(), 0xBD.toByte())
    val normal = Protocol.buildAdvertPayload(Protocol.ADVERT_NORMAL, hint)!!
    assertEquals("1061c2bd", bytesToHex(normal))
    val n = Protocol.parseAdvertPayload(normal)!!
    assertEquals(0x10, n.state)
    assertArrayEquals(hint, n.hint)

    val pairing = Protocol.buildAdvertPayload(Protocol.ADVERT_PAIRING, null)!!
    assertEquals("11", bytesToHex(pairing))
    val p = Protocol.parseAdvertPayload(pairing)!!
    assertEquals(0x11, p.state)
    assertNull(p.hint)

    val noKey = Protocol.buildAdvertPayload(Protocol.ADVERT_NO_KEY, null)!!
    assertEquals("12", bytesToHex(noKey))
    assertNull(Protocol.parseAdvertPayload(noKey)!!.hint)
  }

  @Test
  fun `hint is present if and only if state is 0x10`() {
    val hint = ByteArray(3) { 1 }
    assertNull(Protocol.buildAdvertPayload(Protocol.ADVERT_NORMAL, null))
    assertNull(Protocol.buildAdvertPayload(Protocol.ADVERT_NORMAL, ByteArray(2)))
    assertNull(Protocol.buildAdvertPayload(Protocol.ADVERT_PAIRING, hint))
    assertNull(Protocol.buildAdvertPayload(Protocol.ADVERT_NO_KEY, hint))
    assertNull(Protocol.buildAdvertPayload(0x13, null))
    assertNull(Protocol.parseAdvertPayload(byteArrayOf()))
    assertNull(Protocol.parseAdvertPayload(byteArrayOf(0x10)))
    assertNull(Protocol.parseAdvertPayload(byteArrayOf(0x10, 1, 2, 3, 4)))
    assertNull(Protocol.parseAdvertPayload(byteArrayOf(0x11, 1, 2, 3)))
    assertNull(Protocol.parseAdvertPayload(byteArrayOf(0x12, 1)))
    assertNull(Protocol.parseAdvertPayload(byteArrayOf(0x13)))
  }

  @Test
  fun `advert data including flags fits in 29 bytes`() {
    for (state in listOf(Protocol.ADVERT_NORMAL, Protocol.ADVERT_PAIRING, Protocol.ADVERT_NO_KEY)) {
      val payload = Protocol.buildAdvertPayload(state, if (state == 0x10) ByteArray(3) else null)
      assertNotNull(payload)
      assertTrue(Protocol.advertDataSize(payload) <= Protocol.MAX_ADVERT_DATA_SIZE)
    }
    assertEquals(29, Protocol.advertDataSize(ByteArray(4)))
  }
}
