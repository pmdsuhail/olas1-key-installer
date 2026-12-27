package com.example.s1keylite.bridge.grpc

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Hand-rolled varint/length-delimited protobuf framing for exactly one unary RPC
 * (`ExecuteADBCommand`) against the vendor gRPC loopback daemon on 127.0.0.1:50005.
 * Pure Kotlin (no android.* import), so it is JVM-testable without Robolectric.
 *
 * Wire format (task brief):
 *   request  = tag 0x0A (field 1, length-delimited) + varint length + UTF-8 command string
 *   response = field 1 varint status (0=none, 1=success, 2=fail)
 *            + field 2 length-delimited UTF-8 message
 */
object GrpcWire {
  const val HOST = "127.0.0.1"
  const val PORT = 50005
  private const val METHOD_PATH = "/wifican.WifiCanRpc/ExecuteADBCommand"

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
          if (pos + len > bytes.size) break
          if (fieldNum == 2) message = String(bytes, pos, len, StandardCharsets.UTF_8)
          pos += len
        }
        else -> break
      }
    }
    return status to message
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

  /**
   * Opens a new TCP connection to [HOST]:[PORT], performs one minimal HTTP/2 unary gRPC call
   * to [METHOD_PATH] carrying [command], and returns (status, message). Throws [IOException]
   * on any connect/transport failure. Closes the socket itself; use [executeOverSocket] to
   * reuse an already-open connection across multiple calls.
   */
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

  /**
   * Performs one unary gRPC call over an already-connected [socket] and returns
   * (status, message). Throws [IOException] on a transport failure. Does not close [socket].
   */
  fun executeOverSocket(socket: Socket, command: String): Pair<Int, String> {
    val out = socket.getOutputStream()
    val input = socket.getInputStream()
    val body = Http2UnaryClient.call(out, input, METHOD_PATH, encodeField1String(command))
    return decodeStatusResponse(body)
  }
}

/**
 * Minimal HTTP/2 framing scoped to exactly one unary gRPC call: connection preface, one
 * HEADERS frame (`:method POST`, `:path`, `content-type application/grpc`, `te trailers`),
 * one DATA frame carrying the gRPC-length-prefixed protobuf payload, then read back the
 * response HEADERS/DATA/trailing-HEADERS frames and return the gRPC message body.
 *
 * This is not a general HTTP/2 client: no multiplexing, no flow-control window updates
 * beyond the connection/stream defaults, one stream per connection.
 */
private object Http2UnaryClient {
  private val PREFACE = "PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".toByteArray(StandardCharsets.US_ASCII)
  private const val STREAM_ID = 1

  fun call(out: OutputStream, input: InputStream, path: String, protoPayload: ByteArray): ByteArray {
    out.write(PREFACE)
    // Empty SETTINGS frame (type 0x4) to complete the preface handshake.
    writeFrame(out, type = 0x4, flags = 0, streamId = 0, payload = ByteArray(0))
    val headerBlock = encodeHeaders(path)
    writeFrame(out, type = 0x1, flags = 0x4 /* END_HEADERS */, streamId = STREAM_ID, payload = headerBlock)
    val grpcBody = GrpcWire.wrapGrpcLengthPrefix(protoPayload)
    writeFrame(out, type = 0x0, flags = 0x1 /* END_STREAM */, streamId = STREAM_ID, payload = grpcBody)

    var responseBody: ByteArray? = null
    // Read frames until END_STREAM on our DATA (or trailing HEADERS) frame.
    while (true) {
      val frame = readFrame(input) ?: break
      when (frame.type) {
        0x0 -> { // DATA
          responseBody = GrpcWire.unwrapGrpcLengthPrefix(frame.payload.inputStream()) ?: responseBody
          if ((frame.flags and 0x1) != 0) break
        }
        0x1 -> { // HEADERS (trailers carry grpc-status, ignored here: status comes from the body)
          if ((frame.flags and 0x1) != 0) break
        }
        0x4 -> { // SETTINGS: ack if not already an ack
          if ((frame.flags and 0x1) == 0) writeFrame(out, type = 0x4, flags = 0x1, streamId = 0, payload = ByteArray(0))
        }
        0x7 -> throw IOException("GOAWAY from gRPC daemon") // GOAWAY
        else -> {}
      }
    }
    return responseBody ?: throw IOException("No response body from gRPC daemon")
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

  /** Literal-header-field-without-indexing HPACK encoding (no Huffman) for the few fixed headers needed. */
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
    // 0x00 prefix: literal header field without indexing, new name (HPACK 6.2.2).
    out.add(0x00)
    appendHpackString(out, name)
    appendHpackString(out, value)
  }

  private fun appendHpackString(out: MutableList<Byte>, s: String) {
    val bytes = s.toByteArray(StandardCharsets.US_ASCII)
    // Length prefix with the Huffman bit (H) clear: raw string, no Huffman coding.
    val lenBytes = ArrayList<Byte>()
    GrpcWire.writeVarint(bytes.size, lenBytes)
    out.add(lenBytes[0]) // H=0 and length fit the 7-bit prefix for all headers used here
    bytes.forEach { out.add(it) }
  }
}
