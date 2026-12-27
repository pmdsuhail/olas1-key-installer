package com.example

import com.example.bridge.grpc.GrpcWire
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Drives [GrpcWire.executeOverSocket] (and therefore the private `Http2UnaryClient` beneath it)
 * against a real loopback [ServerSocket] that plays the server side of the HTTP/2 exchange by
 * hand: reads the connection preface, the client's SETTINGS/HEADERS/DATA frames, then writes
 * back a scripted SETTINGS frame, a HEADERS frame, and a DATA frame carrying a valid
 * gRPC-length-prefixed protobuf status response. This is the seam the review flagged as
 * untested: [GrpcLoopbackCanSenderTest] fakes `transportFactory` and never reaches this code.
 */
class Http2UnaryClientTest {
  private val preface = "PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".toByteArray(StandardCharsets.US_ASCII)

  private fun readFully(stream: InputStream, buf: ByteArray) {
    var off = 0
    while (off < buf.size) {
      val n = stream.read(buf, off, buf.size - off)
      assertTrue("unexpected end of stream", n >= 0)
      off += n
    }
  }

  /** Reads one HTTP/2 frame header + payload from [stream]: (type, flags, streamId, payload). */
  private fun readFrame(stream: InputStream): Triple<Int, Int, ByteArray> {
    val header = ByteArray(9)
    readFully(stream, header)
    val length = ((header[0].toInt() and 0xFF) shl 16) or ((header[1].toInt() and 0xFF) shl 8) or (header[2].toInt() and 0xFF)
    val type = header[3].toInt() and 0xFF
    val flags = header[4].toInt() and 0xFF
    val payload = ByteArray(length)
    readFully(stream, payload)
    return Triple(type, flags, payload)
  }

  private fun writeFrame(out: OutputStream, type: Int, flags: Int, streamId: Int, payload: ByteArray) {
    val header = ByteArray(9)
    header[0] = ((payload.size ushr 16) and 0xFF).toByte()
    header[1] = ((payload.size ushr 8) and 0xFF).toByte()
    header[2] = (payload.size and 0xFF).toByte()
    header[3] = type.toByte()
    header[4] = flags.toByte()
    header[5] = ((streamId ushr 24) and 0x7F).toByte()
    header[6] = ((streamId ushr 16) and 0xFF).toByte()
    header[7] = ((streamId ushr 8) and 0xFF).toByte()
    header[8] = (streamId and 0xFF).toByte()
    out.write(header)
    out.write(payload)
    out.flush()
  }

  /** Builds a gRPC response body: field 1 varint status + field 2 length-delimited message. */
  private fun buildStatusResponseBody(status: Int, message: String): ByteArray {
    val msgBytes = message.toByteArray(StandardCharsets.UTF_8)
    val out = ArrayList<Byte>()
    out.add(0x08) // field 1, varint
    out.add(status.toByte())
    out.add(0x12) // field 2, length-delimited
    out.add(msgBytes.size.toByte())
    msgBytes.forEach { out.add(it) }
    return out.toByteArray()
  }

  @Test
  fun `executeOverSocket completes a full HTTP2 round trip against a scripted server`() {
    val server = ServerSocket(0)
    val pool = Executors.newSingleThreadExecutor()
    try {
      val serverTask = pool.submit<Pair<Int, String>> {
        server.accept().use { conn ->
          val input = conn.getInputStream()
          val out = conn.getOutputStream()

          // 1. Connection preface.
          val prefaceBuf = ByteArray(preface.size)
          readFully(input, prefaceBuf)
          assertTrue("preface mismatch", preface.contentEquals(prefaceBuf))

          // 2. Client's empty SETTINGS frame.
          val (settingsType, _, _) = readFrame(input)
          assertEquals(0x4, settingsType)

          // 3. Client's HEADERS frame (END_HEADERS set).
          val (headersType, headersFlags, _) = readFrame(input)
          assertEquals(0x1, headersType)
          assertEquals(0x4, headersFlags and 0x4)

          // 4. Client's DATA frame (END_STREAM set), carrying the gRPC-length-prefixed request.
          val (dataType, dataFlags, dataPayload) = readFrame(input)
          assertEquals(0x0, dataType)
          assertEquals(0x1, dataFlags and 0x1)
          val requestProto = GrpcWire.unwrapGrpcLengthPrefix(dataPayload.inputStream())!!
          val (tag, consumed) = GrpcWire.readVarint(requestProto, 0)!!
          assertEquals(0x0A, tag)
          val (len, lenConsumed) = GrpcWire.readVarint(requestProto, consumed)!!
          val sentCommand = String(requestProto, consumed + lenConsumed, len, StandardCharsets.UTF_8)

          // 5. Server replies: SETTINGS ack, HEADERS (response), DATA (END_STREAM) with the body.
          writeFrame(out, type = 0x4, flags = 0x1, streamId = 0, payload = ByteArray(0))
          writeFrame(out, type = 0x1, flags = 0x4, streamId = 1, payload = ByteArray(0))
          val body = GrpcWire.wrapGrpcLengthPrefix(buildStatusResponseBody(1, "ok"))
          writeFrame(out, type = 0x0, flags = 0x1, streamId = 1, payload = body)

          1 to sentCommand
        }
      }

      Socket("127.0.0.1", server.localPort).use { client ->
        val command = "/vendor/bin/cansend vcan0 6A1#0100000000000000"
        val (status, message) = GrpcWire.executeOverSocket(client, command)
        assertEquals(1, status)
        assertEquals("ok", message)

        val (_, sentCommand) = serverTask.get(5, TimeUnit.SECONDS)
        assertEquals(command, sentCommand)
      }
    } finally {
      pool.shutdownNow()
      server.close()
    }
  }
}
