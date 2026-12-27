package com.example.s1keylite

import com.example.s1keylite.bridge.grpc.GrpcWire
import org.junit.Assert.assertEquals
import org.junit.Test

class GrpcWireTest {
  @Test
  fun `varint round trip for small and multi byte values`() {
    for (v in listOf(0, 1, 15, 127, 128, 300, 16384, Int.MAX_VALUE / 2)) {
      val bytes = ArrayList<Byte>()
      GrpcWire.writeVarint(v, bytes)
      val (decoded, consumed) = GrpcWire.readVarint(bytes.toByteArray(), 0)!!
      assertEquals(v, decoded)
      assertEquals(bytes.size, consumed)
    }
  }

  @Test
  fun `encode then decode a command string round trips through the request field`() {
    val cmd = "/vendor/bin/cansend vcan0 6A1#0100000000000000"
    val encoded = GrpcWire.encodeField1String(cmd)
    // tag 0x0A (field 1, length-delimited), then varint length, then the UTF-8 bytes.
    assertEquals(0x0A, encoded[0].toInt() and 0xFF)
    val (len, lenBytes) = GrpcWire.readVarint(encoded, 1)!!
    assertEquals(cmd.toByteArray(Charsets.UTF_8).size, len)
    val payload = encoded.copyOfRange(1 + lenBytes, encoded.size)
    assertEquals(cmd, String(payload, Charsets.UTF_8))
  }

  @Test
  fun `decode a hand built response with status 1 and a message`() {
    // field 1 (varint, tag 0x08) = 1 ; field 2 (length-delimited, tag 0x12) = "ok"
    val message = "ok".toByteArray(Charsets.UTF_8)
    val bytes = ArrayList<Byte>()
    bytes.add(0x08)
    bytes.add(0x01)
    bytes.add(0x12)
    bytes.add(message.size.toByte())
    message.forEach { bytes.add(it) }
    val (status, msg) = GrpcWire.decodeStatusResponse(bytes.toByteArray())
    assertEquals(1, status)
    assertEquals("ok", msg)
  }

  @Test
  fun `decode a response with status 2 and an empty message`() {
    val bytes = ArrayList<Byte>()
    bytes.add(0x08)
    bytes.add(0x02)
    bytes.add(0x12)
    bytes.add(0x00)
    val (status, msg) = GrpcWire.decodeStatusResponse(bytes.toByteArray())
    assertEquals(2, status)
    assertEquals("", msg)
  }

  @Test
  fun `decode a response missing both fields defaults to status 0 and empty message`() {
    val (status, msg) = GrpcWire.decodeStatusResponse(ByteArray(0))
    assertEquals(0, status)
    assertEquals("", msg)
  }

  @Test
  fun `gRPC length prefix wraps and unwraps a payload`() {
    val payload = byteArrayOf(1, 2, 3, 4, 5)
    val wrapped = GrpcWire.wrapGrpcLengthPrefix(payload)
    assertEquals(5 + payload.size, wrapped.size)
    val unwrapped = GrpcWire.unwrapGrpcLengthPrefix(wrapped.inputStream())
    assertEquals(payload.toList(), unwrapped!!.toList())
  }
}
