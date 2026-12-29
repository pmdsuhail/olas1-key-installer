// Hand-kept copy of s1-key-lite/app/src/main/java/com/example/s1keylite/bridge/grpc/GrpcWire.kt — update both files together if the wire format changes.
package com.example.s1installer.grpc

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Hand-rolled varint/length-delimited protobuf framing for unary RPCs against the vendor gRPC
 * loopback daemon on port 50005:
 *   - `/wifican.WifiCanRpc/ExecuteADBCommand`
 *   - `/wifican.WifiCanRpc/GetSwVersion`
 *
 * Pure Kotlin (no android.* import), so it is JVM-testable without Robolectric.
 */
object GrpcWire {
  const val HOST = "127.0.0.1"
  const val PORT = 50005
  private const val METHOD_PATH = "/wifican.WifiCanRpc/ExecuteADBCommand"
  const val GET_SW_VERSION_PATH = "/wifican.WifiCanRpc/GetSwVersion"
  const val CAN_DUMP_STREAM_PATH = "/wifican.WifiCanRpc/CanDumpStream"
  const val MAX_FRAME_SIZE = 4 * 1024 * 1024 // 4 MiB safety cap against malformed frames
  val BATTERY_CAN_IDS: Set<Int> = setOf(
    0x120, 0x140, 0x150, 0x160,
    0x1A4, 0x1A5, 0x1A6, 0x1A7, 0x1A8, 0x1A9, 0x1AA,
  )

  fun writeVarint(value: Int, out: MutableList<Byte>) {
    var v = value
    while (true) {
      if ((v and 0x7F.inv()) == 0) {
        out.add(v.toByte())
        return
      }
      out.add(((v and 0x7F) or 0x80).toByte())
      v = v ushr 7
    }
  }

  /** Returns (value, bytesConsumed), or null if the buffer runs out before the varint ends. */
  fun readVarint(bytes: ByteArray, offset: Int): Pair<Int, Int>? {
    var result = 0
    var shift = 0
    var pos = offset
    while (pos < bytes.size) {
      val b = bytes[pos].toInt() and 0xFF
      result = result or ((b and 0x7F) shl shift)
      pos++
      if ((b and 0x80) == 0) return result to (pos - offset)
      shift += 7
      if (shift >= 32) return null
    }
    return null
  }

  /** Encodes a single field-1 (length-delimited) string: tag 0x0A + varint length + UTF-8 bytes. */
  fun encodeField1String(s: String): ByteArray {
    val strBytes = s.toByteArray(StandardCharsets.UTF_8)
    val out = ArrayList<Byte>(strBytes.size + 6)
    out.add(0x0A)
    writeVarint(strBytes.size, out)
    strBytes.forEach { out.add(it) }
    return out.toByteArray()
  }

  /**
   * Parses field 1 (varint status) and field 2 (length-delimited message) from a protobuf
   * message buffer. Missing fields default to (0, ""). Malformed input yields (0, "").
   */
  fun decodeStatusResponse(bytes: ByteArray): Pair<Int, String> {
    var status = 0
    var message = ""
    var pos = 0
    while (pos < bytes.size) {
      val tagPair = readVarint(bytes, pos) ?: break
      val tag = tagPair.first
      pos += tagPair.second
      val fieldNum = tag ushr 3
      val wireType = tag and 0x07
      when (wireType) {
        0 -> {
          val v = readVarint(bytes, pos) ?: break
          if (fieldNum == 1) status = v.first
          pos += v.second
        }
        2 -> {
          val lenPair = readVarint(bytes, pos) ?: break
          pos += lenPair.second
          val len = lenPair.first
          if (len < 0 || len > bytes.size - pos) break
          if (fieldNum == 2) message = String(bytes, pos, len, StandardCharsets.UTF_8)
          pos += len
        }
        else -> break
      }
    }
    return status to message
  }

  /** Extracts the first UTF-8 string field (field 1 or field 2) for `GetSwVersion` responses. */
  fun decodeStringResponse(bytes: ByteArray): String {
    var field1 = ""
    var field2 = ""
    var pos = 0
    while (pos < bytes.size) {
      val tagPair = readVarint(bytes, pos) ?: break
      val tag = tagPair.first
      pos += tagPair.second
      val fieldNum = tag ushr 3
      val wireType = tag and 0x07
      when (wireType) {
        0 -> {
          val v = readVarint(bytes, pos) ?: break
          pos += v.second
        }
        2 -> {
          val lenPair = readVarint(bytes, pos) ?: break
          pos += lenPair.second
          val len = lenPair.first
          if (len < 0 || len > bytes.size - pos) break
          val text = String(bytes, pos, len, StandardCharsets.UTF_8)
          if (fieldNum == 1) field1 = text else if (fieldNum == 2) field2 = text
          pos += len
        }
        else -> break
      }
    }
    return field1.ifBlank { field2 }.trim()
  }

  /** gRPC length-prefixed message: 1 compression byte (0) + 4-byte big-endian length + payload. */
  fun wrapGrpcLengthPrefix(payload: ByteArray): ByteArray {
    val out = ByteArray(5 + payload.size)
    out[0] = 0
    out[1] = ((payload.size ushr 24) and 0xFF).toByte()
    out[2] = ((payload.size ushr 16) and 0xFF).toByte()
    out[3] = ((payload.size ushr 8) and 0xFF).toByte()
    out[4] = (payload.size and 0xFF).toByte()
    System.arraycopy(payload, 0, out, 5, payload.size)
    return out
  }

  fun unwrapGrpcLengthPrefix(stream: InputStream): ByteArray? {
    val header = ByteArray(5)
    if (!readFully(stream, header)) return null
    val len =
      ((header[1].toInt() and 0xFF) shl 24) or
        ((header[2].toInt() and 0xFF) shl 16) or
        ((header[3].toInt() and 0xFF) shl 8) or
        (header[4].toInt() and 0xFF)
    if (len < 0 || len > MAX_FRAME_SIZE) return null
    val payload = ByteArray(len)
    if (!readFully(stream, payload)) return null
    return payload
  }

  private fun readFully(stream: InputStream, buf: ByteArray): Boolean {
    var off = 0
    while (off < buf.size) {
      val n = stream.read(buf, off, buf.size - off)
      if (n < 0) return false
      off += n
    }
    return true
  }

  fun executeAdbCommand(command: String, connectTimeoutMs: Int = 2_000, socketFactory: () -> Socket = { Socket() }): Pair<Int, String> {
    val socket = socketFactory()
    try {
      socket.connect(InetSocketAddress(HOST, PORT), connectTimeoutMs)
      return executeOverSocket(socket, command)
    } finally {
      try {
        socket.close()
      } catch (_: IOException) {
      }
    }
  }

  /** Performs one unary gRPC `ExecuteADBCommand` call over an already-connected [socket]. */
  fun executeOverSocket(socket: Socket, command: String): Pair<Int, String> {
    val out = socket.getOutputStream()
    val input = socket.getInputStream()
    val body = Http2UnaryClient.call(out, input, METHOD_PATH, encodeField1String(command))
    return decodeStatusResponse(body)
  }

  /** Performs one unary gRPC `GetSwVersion` call over an already-connected [socket]. */
  fun getSwVersionOverSocket(socket: Socket): String {
    val out = socket.getOutputStream()
    val input = socket.getInputStream()
    val body = Http2UnaryClient.call(out, input, GET_SW_VERSION_PATH, ByteArray(0))
    return decodeStringResponse(body)
  }

  /** Observed stats from a bounded, read-only `CanDumpStream` probe. Never invents decoded metrics. */
  data class CanStreamSample(
    val streamResponded: Boolean,
    val messageCount: Int,
    val rawBytes: Int,
    val seenBatteryIds: List<String>,
    val durationMs: Long,
  )

  /**
   * Scans a raw `CanDumpStream` protobuf or SocketCAN payload for 16-byte Linux `can_frame`
   * blocks (4-byte big-endian ID, 1-byte DLC in 0..8, 3 zero pad bytes, 8-byte data).
   * Returns only verified matching IDs from [BATTERY_CAN_IDS] without decoding signal values.
   */
  fun extractBatteryCanIds(bytes: ByteArray): List<String> {
    if (bytes.size < 16) return emptyList()
    val seen = LinkedHashSet<Int>()
    var i = 0
    while (i + 16 <= bytes.size) {
      val b0 = bytes[i].toInt() and 0xFF
      val b1 = bytes[i + 1].toInt() and 0xFF
      val b2 = bytes[i + 2].toInt() and 0xFF
      val b3 = bytes[i + 3].toInt() and 0xFF
      val dlc = bytes[i + 4].toInt() and 0xFF
      val pad0 = bytes[i + 5].toInt() and 0xFF
      val pad1 = bytes[i + 6].toInt() and 0xFF
      val pad2 = bytes[i + 7].toInt() and 0xFF
      val canIdBe = (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
      if (dlc in 1..8 && pad0 == 0 && pad1 == 0 && pad2 == 0 && canIdBe in 0..0x7FF) {
        if (canIdBe in BATTERY_CAN_IDS) seen.add(canIdBe)
        i += 16
      } else {
        i++
      }
    }
    return seen.sorted().map { "0x%03X".format(it) }
  }

  /** Performs a short bounded server-streaming read against `/wifican.WifiCanRpc/CanDumpStream`. */
  fun probeCanDumpStreamOverSocket(
    socket: Socket,
    maxMessages: Int = 80,
    maxDurationMs: Long = 1_800L,
  ): CanStreamSample {
    val start = System.currentTimeMillis()
    val out = socket.getOutputStream()
    val input = socket.getInputStream()
    val messages = Http2UnaryClient.stream(
      out = out,
      input = input,
      path = CAN_DUMP_STREAM_PATH,
      protoPayload = ByteArray(0),
      maxMessages = maxMessages,
      maxDurationMs = maxDurationMs,
    )
    val duration = (System.currentTimeMillis() - start).coerceAtLeast(0L)
    val totalBytes = messages.sumOf { it.size }
    val seenIds = LinkedHashSet<String>()
    messages.forEach { msg -> seenIds.addAll(extractBatteryCanIds(msg)) }
    return CanStreamSample(
      streamResponded = messages.isNotEmpty(),
      messageCount = messages.size,
      rawBytes = totalBytes,
      seenBatteryIds = seenIds.toList(),
      durationMs = duration,
    )
  }
}

private object Http2UnaryClient {
  private val PREFACE = "PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".toByteArray(StandardCharsets.US_ASCII)
  private const val STREAM_ID = 1

  private const val MAX_FRAMES = 512

  fun call(out: OutputStream, input: InputStream, path: String, protoPayload: ByteArray): ByteArray {
    out.write(PREFACE)
    writeFrame(out, type = 0x4, flags = 0, streamId = 0, payload = ByteArray(0))
    val headerBlock = encodeHeaders(path)
    writeFrame(out, type = 0x1, flags = 0x4 /* END_HEADERS */, streamId = STREAM_ID, payload = headerBlock)
    val grpcBody = GrpcWire.wrapGrpcLengthPrefix(protoPayload)
    writeFrame(out, type = 0x0, flags = 0x1 /* END_STREAM */, streamId = STREAM_ID, payload = grpcBody)

    var responseBody: ByteArray? = null
    var frameCount = 0
    while (frameCount++ < MAX_FRAMES) {
      val frame = readFrame(input) ?: break
      when (frame.type) {
        0x0 -> {
          responseBody = GrpcWire.unwrapGrpcLengthPrefix(frame.payload.inputStream()) ?: responseBody
          if ((frame.flags and 0x1) != 0) break
        }
        0x1 -> {
          if ((frame.flags and 0x1) != 0) break
        }
        0x4 -> {
          if ((frame.flags and 0x1) == 0) writeFrame(out, type = 0x4, flags = 0x1, streamId = 0, payload = ByteArray(0))
        }
        0x7 -> throw IOException("GOAWAY from gRPC daemon")
        else -> {}
      }
    }
    return responseBody ?: throw IOException("No response body from gRPC daemon")
  }

  fun stream(
    out: OutputStream,
    input: InputStream,
    path: String,
    protoPayload: ByteArray,
    maxMessages: Int,
    maxDurationMs: Long,
  ): List<ByteArray> {
    out.write(PREFACE)
    writeFrame(out, type = 0x4, flags = 0, streamId = 0, payload = ByteArray(0))
    val headerBlock = encodeHeaders(path)
    writeFrame(out, type = 0x1, flags = 0x4 /* END_HEADERS */, streamId = STREAM_ID, payload = headerBlock)
    val grpcBody = GrpcWire.wrapGrpcLengthPrefix(protoPayload)
    writeFrame(out, type = 0x0, flags = 0x1 /* END_STREAM */, streamId = STREAM_ID, payload = grpcBody)

    val deadline = System.currentTimeMillis() + maxDurationMs
    val messages = ArrayList<ByteArray>()
    val pending = java.io.ByteArrayOutputStream()
    var frameCount = 0

    try {
      while (frameCount++ < MAX_FRAMES && messages.size < maxMessages && System.currentTimeMillis() < deadline) {
        val frame = readFrame(input) ?: break
        when (frame.type) {
          0x0 -> {
            if (pending.size() + frame.payload.size <= GrpcWire.MAX_FRAME_SIZE) {
              pending.write(frame.payload)
              val buf = pending.toByteArray()
              var off = 0
              while (off + 5 <= buf.size && messages.size < maxMessages) {
                val len =
                  ((buf[off + 1].toInt() and 0xFF) shl 24) or
                    ((buf[off + 2].toInt() and 0xFF) shl 16) or
                    ((buf[off + 3].toInt() and 0xFF) shl 8) or
                    (buf[off + 4].toInt() and 0xFF)
                if (len < 0 || len > GrpcWire.MAX_FRAME_SIZE) {
                  off = buf.size
                  break
                }
                if (off + 5 + len > buf.size) break
                messages.add(buf.copyOfRange(off + 5, off + 5 + len))
                off += 5 + len
              }
              pending.reset()
              if (off < buf.size) pending.write(buf, off, buf.size - off)
            }
            if ((frame.flags and 0x1) != 0) break
          }
          0x1 -> {
            if ((frame.flags and 0x1) != 0) break
          }
          0x4 -> {
            if ((frame.flags and 0x1) == 0) writeFrame(out, type = 0x4, flags = 0x1, streamId = 0, payload = ByteArray(0))
          }
          0x7 -> break
          else -> {}
        }
      }
    } catch (_: IOException) {
      // Socket timeout or clean disconnect ends the bounded capture window gracefully.
    }
    return messages
  }

  private data class Frame(val type: Int, val flags: Int, val streamId: Int, val payload: ByteArray)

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

  private fun readFrame(input: InputStream): Frame? {
    val header = ByteArray(9)
    if (!readFully(input, header)) return null
    val length = ((header[0].toInt() and 0xFF) shl 16) or ((header[1].toInt() and 0xFF) shl 8) or (header[2].toInt() and 0xFF)
    val type = header[3].toInt() and 0xFF
    val flags = header[4].toInt() and 0xFF
    val streamId = ((header[5].toInt() and 0x7F) shl 24) or ((header[6].toInt() and 0xFF) shl 16) or
      ((header[7].toInt() and 0xFF) shl 8) or (header[8].toInt() and 0xFF)
    if (length < 0 || length > GrpcWire.MAX_FRAME_SIZE) {
      throw IOException("Invalid HTTP/2 frame length: $length")
    }
    val payload = ByteArray(length)
    if (!readFully(input, payload)) return null
    return Frame(type, flags, streamId, payload)
  }

  private fun readFully(stream: InputStream, buf: ByteArray): Boolean {
    var off = 0
    while (off < buf.size) {
      val n = stream.read(buf, off, buf.size - off)
      if (n < 0) return false
      off += n
    }
    return true
  }

  private fun encodeHeaders(path: String): ByteArray {
    val out = ArrayList<Byte>()
    appendLiteralHeader(out, ":method", "POST")
    appendLiteralHeader(out, ":scheme", "http")
    appendLiteralHeader(out, ":path", path)
    appendLiteralHeader(out, ":authority", "${GrpcWire.HOST}:${GrpcWire.PORT}")
    appendLiteralHeader(out, "content-type", "application/grpc")
    appendLiteralHeader(out, "te", "trailers")
    return out.toByteArray()
  }

  private fun appendLiteralHeader(out: MutableList<Byte>, name: String, value: String) {
    out.add(0x00)
    appendHpackString(out, name)
    appendHpackString(out, value)
  }

  private fun appendHpackString(out: MutableList<Byte>, s: String) {
    val bytes = s.toByteArray(StandardCharsets.US_ASCII)
    val lenBytes = ArrayList<Byte>()
    GrpcWire.writeVarint(bytes.size, lenBytes)
    out.addAll(lenBytes)
    bytes.forEach { out.add(it) }
  }
}
