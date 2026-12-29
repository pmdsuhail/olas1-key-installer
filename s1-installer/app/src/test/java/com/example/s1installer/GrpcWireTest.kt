package com.example.s1installer

import com.example.s1installer.grpc.GrpcWire
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GrpcWireTest {

  @Test
  fun varintRoundTrip_singleAndMultiByte() {
    val values = listOf(0, 1, 127, 128, 300, 16384, 65535, 1_000_000)
    for (v in values) {
      val out = ArrayList<Byte>()
      GrpcWire.writeVarint(v, out)
      val decoded = GrpcWire.readVarint(out.toByteArray(), 0)
      assertNotNull("Expected decoded varint for $v", decoded)
      assertEquals(v, decoded!!.first)
      assertEquals(out.size, decoded.second)
    }
  }

  @Test
  fun readVarint_truncatedReturnsNull() {
    assertNull(GrpcWire.readVarint(byteArrayOf(0x80.toByte()), 0))
    assertNull(GrpcWire.readVarint(byteArrayOf(), 0))
  }

  @Test
  fun encodeField1String_encodesTagLengthAndUtf8() {
    val encoded = GrpcWire.encodeField1String("id -u")
    assertEquals(0x0A.toByte(), encoded[0])
    assertEquals(5.toByte(), encoded[1])
    assertEquals("id -u", String(encoded, 2, 5, StandardCharsets.UTF_8))
  }

  @Test
  fun decodeStatusResponse_parsesStatusAndMessage() {
    val msgBytes = "0\n".toByteArray(StandardCharsets.UTF_8)
    val proto = ByteArrayOutputStream().apply {
      write(0x08); write(0x01) // field 1 = 1
      write(0x12); write(msgBytes.size); write(msgBytes) // field 2 = "0\n"
    }.toByteArray()
    val (status, msg) = GrpcWire.decodeStatusResponse(proto)
    assertEquals(1, status)
    assertEquals("0\n", msg)
  }

  @Test
  fun decodeStatusResponse_missingOrMalformedDefaultsToZeroEmpty() {
    assertEquals(0 to "", GrpcWire.decodeStatusResponse(ByteArray(0)))
    assertEquals(0 to "", GrpcWire.decodeStatusResponse(byteArrayOf(0xFF.toByte(), 0xFF.toByte())))
  }

  @Test
  fun decodeStringResponse_prefersField1AndFallsBackToField2() {
    val f1 = GrpcWire.encodeField1String("MoveOS 5.1.0")
    assertEquals("MoveOS 5.1.0", GrpcWire.decodeStringResponse(f1))

    val f2Text = "SW_5.0.2".toByteArray(StandardCharsets.UTF_8)
    val f2 = ByteArrayOutputStream().apply {
      write(0x12); write(f2Text.size); write(f2Text)
    }.toByteArray()
    assertEquals("SW_5.0.2", GrpcWire.decodeStringResponse(f2))
    assertEquals("", GrpcWire.decodeStringResponse(ByteArray(0)))
  }

  @Test
  fun grpcLengthPrefix_roundTripAndTruncated() {
    val payload = "hello".toByteArray(StandardCharsets.UTF_8)
    val wrapped = GrpcWire.wrapGrpcLengthPrefix(payload)
    assertEquals(10, wrapped.size)
    assertEquals(0.toByte(), wrapped[0])
    assertArrayEquals(payload, GrpcWire.unwrapGrpcLengthPrefix(ByteArrayInputStream(wrapped)))
    assertNull(GrpcWire.unwrapGrpcLengthPrefix(ByteArrayInputStream(wrapped.copyOf(3))))
  }

  @Test
  fun executeOverSocket_and_getSwVersionOverSocket_roundTripOverHttp2() {
    val receivedPath = AtomicReference("")
    val receivedBody = AtomicReference(ByteArray(0))
    val pool = Executors.newSingleThreadExecutor()
    ServerSocket(0).use { server ->
      val future = pool.submit {
        // Handle 2 sequential unary calls
        repeat(2) { callIndex ->
          server.accept().use { client ->
            val inp = client.getInputStream()
            val out = client.getOutputStream()
            val preface = ByteArray(24)
            readFully(inp, preface)
            assertEquals("PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n", String(preface, StandardCharsets.US_ASCII))
            // Read SETTINGS, HEADERS, DATA
            while (true) {
              val header = ByteArray(9)
              if (!readFully(inp, header)) break
              val len = ((header[0].toInt() and 0xFF) shl 16) or ((header[1].toInt() and 0xFF) shl 8) or (header[2].toInt() and 0xFF)
              val type = header[3].toInt() and 0xFF
              val flags = header[4].toInt() and 0xFF
              val payload = ByteArray(len)
              readFully(inp, payload)
              if (type == 0x1) {
                val hStr = String(payload, StandardCharsets.US_ASCII)
                if (hStr.contains(GrpcWire.GET_SW_VERSION_PATH)) receivedPath.set(GrpcWire.GET_SW_VERSION_PATH)
                else if (hStr.contains("/wifican.WifiCanRpc/ExecuteADBCommand")) receivedPath.set("/wifican.WifiCanRpc/ExecuteADBCommand")
              } else if (type == 0x0) {
                receivedBody.set(payload)
                if ((flags and 0x1) != 0) break
              }
            }
            // Write response SETTINGS + DATA (END_STREAM)
            writeHttp2Frame(out, 0x4, 0x1, 0, ByteArray(0))
            val respProto = if (callIndex == 0) {
              val msg = "uid=0".toByteArray(StandardCharsets.UTF_8)
              ByteArrayOutputStream().apply {
                write(0x08); write(0x01)
                write(0x12); write(msg.size); write(msg)
              }.toByteArray()
            } else {
              GrpcWire.encodeField1String("5.1.4-ola-s1")
            }
            writeHttp2Frame(out, 0x0, 0x1, 1, GrpcWire.wrapGrpcLengthPrefix(respProto))
          }
        }
      }

      Socket().use { s ->
        s.connect(InetSocketAddress("127.0.0.1", server.localPort), 2_000)
        val (status, msg) = GrpcWire.executeOverSocket(s, "id -u")
        assertEquals(1, status)
        assertEquals("uid=0", msg)
        assertEquals("/wifican.WifiCanRpc/ExecuteADBCommand", receivedPath.get())
      }

      Socket().use { s ->
        s.connect(InetSocketAddress("127.0.0.1", server.localPort), 2_000)
        val ver = GrpcWire.getSwVersionOverSocket(s)
        assertEquals("5.1.4-ola-s1", ver)
        assertEquals(GrpcWire.GET_SW_VERSION_PATH, receivedPath.get())
      }

      future.get()
    }
    pool.shutdown()
  }

  @Test
  fun executeOverSocket_throwsOnGoAway() {
    val pool = Executors.newSingleThreadExecutor()
    ServerSocket(0).use { server ->
      pool.submit {
        server.accept().use { client ->
          val inp = client.getInputStream()
          val out = client.getOutputStream()
          drainClientRequest(inp)
          // Send GOAWAY after client finishes writing request frames
          writeHttp2Frame(out, 0x7, 0, 0, ByteArray(8))
          out.flush()
        }
      }
      Socket().use { s ->
        s.connect(InetSocketAddress("127.0.0.1", server.localPort), 2_000)
        try {
          GrpcWire.executeOverSocket(s, "id -u")
          fail("Expected IOException on GOAWAY")
        } catch (e: IOException) {
          assertTrue("Expected GOAWAY error, got: ${e.message}", e.message?.contains("GOAWAY") == true)
        }
      }
    }
    pool.shutdown()
  }

  @Test
  fun unwrapGrpcLengthPrefix_rejectsNegativeAndOversizedFrames() {
    // Negative 32-bit length (0xFFFFFFFF -> -1)
    val negHeader = byteArrayOf(0, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())
    assertNull(GrpcWire.unwrapGrpcLengthPrefix(ByteArrayInputStream(negHeader)))

    // Oversized length (MAX_FRAME_SIZE + 1)
    val huge = GrpcWire.MAX_FRAME_SIZE + 1
    val hugeHeader = byteArrayOf(
      0,
      ((huge ushr 24) and 0xFF).toByte(),
      ((huge ushr 16) and 0xFF).toByte(),
      ((huge ushr 8) and 0xFF).toByte(),
      (huge and 0xFF).toByte(),
    )
    assertNull(GrpcWire.unwrapGrpcLengthPrefix(ByteArrayInputStream(hugeHeader)))
  }

  @Test
  fun readFrame_rejectsOversizedHttp2FrameWithIoException() {
    val pool = Executors.newSingleThreadExecutor()
    ServerSocket(0).use { server ->
      pool.submit {
        server.accept().use { client ->
          val inp = client.getInputStream()
          val out = client.getOutputStream()
          drainClientRequest(inp)
          // Frame length 0x800000 (8 MiB > 4 MiB cap)
          val badHeader = byteArrayOf(0x80.toByte(), 0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01)
          out.write(badHeader)
          out.flush()
        }
      }
      Socket().use { s ->
        s.connect(InetSocketAddress("127.0.0.1", server.localPort), 2_000)
        try {
          GrpcWire.executeOverSocket(s, "id -u")
          fail("Expected IOException for oversized HTTP/2 frame")
        } catch (e: IOException) {
          assertTrue("Expected frame length error, got: ${e.message}", e.message?.contains("frame length") == true)
        }
      }
    }
    pool.shutdown()
  }

  private fun drainClientRequest(inp: java.io.InputStream) {
    val preface = ByteArray(24)
    if (!readFully(inp, preface)) return
    while (true) {
      val header = ByteArray(9)
      if (!readFully(inp, header)) return
      val len = ((header[0].toInt() and 0xFF) shl 16) or ((header[1].toInt() and 0xFF) shl 8) or (header[2].toInt() and 0xFF)
      val type = header[3].toInt() and 0xFF
      val flags = header[4].toInt() and 0xFF
      val payload = ByteArray(len)
      if (!readFully(inp, payload)) return
      if (type == 0x0 && (flags and 0x1) != 0) return
    }
  }

  @Test
  fun decodeResponses_handlesOverflowVarintWithoutCrash() {
    // Field 2 (tag 0x12) with length 0x7FFFFFFF (2 GiB)
    val crafted = byteArrayOf(0x12, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x07)
    assertEquals(0 to "", GrpcWire.decodeStatusResponse(crafted))
    assertEquals("", GrpcWire.decodeStringResponse(crafted))
  }

  @Test
  fun executeOverSocket_handlesLongCommandOver127Bytes() {
    val longCmd = "echo " + "a".repeat(200)
    val receivedCmd = AtomicReference("")
    val pool = Executors.newSingleThreadExecutor()
    ServerSocket(0).use { server ->
      val future = pool.submit {
        server.accept().use { client ->
          val inp = client.getInputStream()
          val out = client.getOutputStream()
          readFully(inp, ByteArray(24))
          while (true) {
            val h = ByteArray(9)
            if (!readFully(inp, h)) break
            val len = ((h[0].toInt() and 0xFF) shl 16) or ((h[1].toInt() and 0xFF) shl 8) or (h[2].toInt() and 0xFF)
            val type = h[3].toInt() and 0xFF
            val flags = h[4].toInt() and 0xFF
            val payload = ByteArray(len)
            readFully(inp, payload)
            if (type == 0x0) {
              receivedCmd.set(GrpcWire.decodeStringResponse(payload.copyOfRange(5, payload.size)))
              if ((flags and 0x1) != 0) break
            }
          }
          val resp = ByteArrayOutputStream().apply {
            write(0x08); write(0x00)
            write(0x12); write(2); write("ok".toByteArray(StandardCharsets.UTF_8))
          }.toByteArray()
          writeHttp2Frame(out, 0x0, 0x1, 1, GrpcWire.wrapGrpcLengthPrefix(resp))
        }
      }
      Socket().use { s ->
        s.connect(InetSocketAddress("127.0.0.1", server.localPort), 2_000)
        val (status, msg) = GrpcWire.executeOverSocket(s, longCmd)
        assertEquals(0, status)
        assertEquals("ok", msg)
      }
      future.get()
    }
    pool.shutdown()
    assertEquals(longCmd, receivedCmd.get())
  }

  private fun readFully(inp: InputStream, buf: ByteArray): Boolean {
    var off = 0
    while (off < buf.size) {
      val n = inp.read(buf, off, buf.size - off)
      if (n < 0) return false
      off += n
    }
    return true
  }

  private fun writeHttp2Frame(out: OutputStream, type: Int, flags: Int, streamId: Int, payload: ByteArray) {
    val h = ByteArray(9)
    h[0] = ((payload.size ushr 16) and 0xFF).toByte()
    h[1] = ((payload.size ushr 8) and 0xFF).toByte()
    h[2] = (payload.size and 0xFF).toByte()
    h[3] = type.toByte()
    h[4] = flags.toByte()
    h[5] = ((streamId ushr 24) and 0x7F).toByte()
    h[6] = ((streamId ushr 16) and 0xFF).toByte()
    h[7] = ((streamId ushr 8) and 0xFF).toByte()
    h[8] = (streamId and 0xFF).toByte()
    out.write(h)
    out.write(payload)
    out.flush()
  }
}
