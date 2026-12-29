package com.example

import com.example.model.CommandPayload
import com.example.model.Protocol
import com.example.model.RemoteOp
import com.example.model.ResultCode
import com.example.model.StatusFrame
import com.example.model.StatusState
import com.example.model.WakeReading
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolTest {
  @Test
  fun `command round trip`() {
    val tag = ByteArray(15) { (it + 1).toByte() }
    val bytes = CommandPayload(RemoteOp.UNLOCK.wire, 0x01020304L, tag).encode()
    assertEquals(20, bytes.size)
    assertEquals(0x01, bytes[0].toInt())
    assertArrayEquals(byteArrayOf(1, 2, 3, 4), bytes.copyOfRange(1, 5))
    val back = CommandPayload.decode(bytes)!!
    assertEquals(0x01020304L, back.counter)
    assertArrayEquals(tag, back.tag)
  }

  @Test
  fun `counter above 2^31 stays unsigned`() {
    val bytes = CommandPayload(RemoteOp.UNLOCK.wire, 0xFFFFFFFFL, ByteArray(15)).encode()
    assertEquals(0xFFFFFFFFL, CommandPayload.decode(bytes)!!.counter)
  }

  @Test
  fun `wrong length is rejected`() {
    assertNull(CommandPayload.decode(ByteArray(19)))
    assertNull(CommandPayload.decode(ByteArray(21)))
    assertNull(CommandPayload.decode(ByteArray(37)))
  }

  @Test
  fun `unknown opcode`() {
    assertNull(RemoteOp.fromWire(0x03))
    assertEquals(RemoteOp.LOCK, RemoteOp.fromWire(0x02))
    assertNotNull(CommandPayload.decode(ByteArray(20).also { it[0] = 0x7E }))
  }

  @Test
  fun `status round trip`() {
    val f = StatusFrame.done(ResultCode.SENT_APPEARS_ASLEEP, RemoteOp.UNLOCK.wire, WakeReading.AWAKE, WakeReading.ASLEEP, 30, 30)
    val bytes = f.encode()
    assertEquals(8, bytes.size)
    assertEquals(StatusFrame.decode(bytes), f)
    assertEquals(0x01, bytes[2].toInt())
  }

  @Test
  fun `result code table values`() {
    val expected =
      mapOf(
        ResultCode.SENT_APPEARS_AWAKE to 0x00, ResultCode.SENT_APPEARS_ASLEEP to 0x01,
        ResultCode.SENT_WAKE_UNKNOWN to 0x02, ResultCode.REFUSED_ASLEEP to 0x03,
        ResultCode.AUTH_FAILED to 0x10, ResultCode.REPLAY_REJECTED to 0x11,
        ResultCode.RATE_LIMITED to 0x12, ResultCode.NOT_PROVISIONED_OR_REVOKED to 0x13,
        ResultCode.BAD_PAYLOAD to 0x14, ResultCode.OPCODE_DISABLED to 0x15, ResultCode.BUSY to 0x20,
        ResultCode.CAN_EXEC_FAILED to 0x30, ResultCode.CAN_EXEC_PARTIAL to 0x31,
        ResultCode.NO_PRIVILEGE to 0x32, ResultCode.CANCELLED to 0x33, ResultCode.TIMEOUT to 0x34,
        ResultCode.DRY_RUN_OK to 0x40, ResultCode.INTERNAL_ERROR to 0x7F,
      )
    assertEquals(ResultCode.entries.size, expected.size)
    expected.forEach { (code, v) -> assertEquals(code.name, v, code.wire.toInt()) }
  }

  @Test
  fun `idle constant and running frame`() {
    assertArrayEquals(byteArrayOf(1, 0, -1, 0, 0, 0, 0, 0), Protocol.IDLE)
    val r = StatusFrame.running(RemoteOp.UNLOCK, WakeReading.AWAKE, 30)
    assertEquals(StatusState.RUNNING, r.state)
    assertEquals(0xFF, r.encode()[2].toInt() and 0xFF)
    assertEquals(30, r.encode()[7].toInt())
  }
}
