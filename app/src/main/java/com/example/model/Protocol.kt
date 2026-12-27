package com.example.model

import java.util.UUID

/** BLE GATT contract (protocol version 1). Pure Kotlin, no android.* imports. */
object Protocol {
  val SERVICE_UUID: UUID = UUID.fromString("4F4C4131-0001-4B45-5900-533150524F00")
  val CHAR_CHALLENGE_UUID: UUID = UUID.fromString("4F4C4131-0002-4B45-5900-533150524F00")
  val CHAR_COMMAND_UUID: UUID = UUID.fromString("4F4C4131-0003-4B45-5900-533150524F00")
  val CHAR_STATUS_UUID: UUID = UUID.fromString("4F4C4131-0004-4B45-5900-533150524F00")
  val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

  const val VERSION: Int = 1
  const val NONCE_SIZE: Int = 16
  const val TAG_SIZE: Int = 15
  const val COMMAND_SIZE: Int = 20
  const val STATUS_SIZE: Int = 8
  const val NONCE_TTL_MS: Long = 15_000L

  /** Domain separation prefix "S1K1". */
  val MAC_PREFIX: ByteArray = byteArrayOf(0x53, 0x31, 0x4B, 0x31)

  /** Fingerprint label "S1KEY-FP". */
  val FINGERPRINT_LABEL: ByteArray = "S1KEY-FP".toByteArray(Charsets.US_ASCII)

  /** Status frame returned to a connection that has issued no command. */
  val IDLE: ByteArray = byteArrayOf(0x01, 0x00, 0xFF.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00)
}

enum class RemoteOp(val wire: Byte) {
  UNLOCK(0x01),
  LOCK(0x02),
  BOOT(0x05);

  companion object {
    fun fromWire(b: Byte): RemoteOp? = entries.firstOrNull { it.wire == b }
  }
}

enum class ResultCode(val wire: Byte) {
  SENT_APPEARS_AWAKE(0x00),
  SENT_APPEARS_ASLEEP(0x01),
  SENT_WAKE_UNKNOWN(0x02),
  REFUSED_ASLEEP(0x03),
  AUTH_FAILED(0x10),
  REPLAY_REJECTED(0x11),
  RATE_LIMITED(0x12),
  NOT_PROVISIONED_OR_REVOKED(0x13),
  BAD_PAYLOAD(0x14),
  OPCODE_DISABLED(0x15),
  BUSY(0x20),
  CAN_EXEC_FAILED(0x30),
  CAN_EXEC_PARTIAL(0x31),
  NO_PRIVILEGE(0x32),
  CANCELLED(0x33),
  TIMEOUT(0x34),
  DRY_RUN_OK(0x40),
  INTERNAL_ERROR(0x7F);

  companion object {
    fun fromWire(b: Byte): ResultCode? = entries.firstOrNull { it.wire == b }
  }
}

enum class WakeReading(val wire: Byte) {
  UNKNOWN(0),
  AWAKE(1),
  ASLEEP(2),
}

/** 20-byte command: opcode, counter (uint32 BE), 15-byte tag. */
data class CommandPayload(val opcode: Byte, val counter: Long, val tag: ByteArray) {
  fun encode(): ByteArray {
    val out = ByteArray(Protocol.COMMAND_SIZE)
    out[0] = opcode
    out[1] = ((counter ushr 24) and 0xFF).toByte()
    out[2] = ((counter ushr 16) and 0xFF).toByte()
    out[3] = ((counter ushr 8) and 0xFF).toByte()
    out[4] = (counter and 0xFF).toByte()
    System.arraycopy(tag, 0, out, 5, Protocol.TAG_SIZE)
    return out
  }

  override fun equals(other: Any?): Boolean =
    other is CommandPayload &&
      opcode == other.opcode &&
      counter == other.counter &&
      tag.contentEquals(other.tag)

  override fun hashCode(): Int = (opcode.toInt() * 31 + counter.hashCode()) * 31 + tag.contentHashCode()

  companion object {
    /** Returns null unless the buffer is exactly 20 bytes. Opcode validity is checked by the caller. */
    fun decode(bytes: ByteArray): CommandPayload? {
      if (bytes.size != Protocol.COMMAND_SIZE) return null
      val counter =
        ((bytes[1].toLong() and 0xFF) shl 24) or
          ((bytes[2].toLong() and 0xFF) shl 16) or
          ((bytes[3].toLong() and 0xFF) shl 8) or
          (bytes[4].toLong() and 0xFF)
      return CommandPayload(bytes[0], counter, bytes.copyOfRange(5, Protocol.COMMAND_SIZE))
    }
  }
}

enum class StatusState(val wire: Byte) {
  IDLE(0x00),
  RUNNING(0x01),
  DONE(0x02),
}

/** 8-byte status frame. Bytes 4 and 5 are the screen-based awake heuristic, never "scooter awake". */
data class StatusFrame(
  val state: StatusState,
  val result: Byte,
  val opcode: Byte,
  val wakeBefore: WakeReading,
  val wakeAfter: WakeReading,
  val framesSent: Int,
  val framesPlanned: Int,
) {
  fun encode(): ByteArray =
    byteArrayOf(
      Protocol.VERSION.toByte(),
      state.wire,
      result,
      opcode,
      wakeBefore.wire,
      wakeAfter.wire,
      framesSent.coerceIn(0, 255).toByte(),
      framesPlanned.coerceIn(0, 255).toByte(),
    )

  companion object {
    const val NO_RESULT: Byte = 0xFF.toByte()

    fun running(op: RemoteOp, wakeBefore: WakeReading, planned: Int) =
      StatusFrame(StatusState.RUNNING, NO_RESULT, op.wire, wakeBefore, WakeReading.UNKNOWN, 0, planned)

    fun done(
      code: ResultCode,
      opcode: Byte,
      wakeBefore: WakeReading = WakeReading.UNKNOWN,
      wakeAfter: WakeReading = WakeReading.UNKNOWN,
      sent: Int = 0,
      planned: Int = 0,
    ) = StatusFrame(StatusState.DONE, code.wire, opcode, wakeBefore, wakeAfter, sent, planned)

    fun decode(bytes: ByteArray): StatusFrame? {
      if (bytes.size != Protocol.STATUS_SIZE || bytes[0].toInt() != Protocol.VERSION) return null
      val state = StatusState.entries.firstOrNull { it.wire == bytes[1] } ?: return null
      val wb = WakeReading.entries.firstOrNull { it.wire == bytes[4] } ?: return null
      val wa = WakeReading.entries.firstOrNull { it.wire == bytes[5] } ?: return null
      return StatusFrame(
        state, bytes[2], bytes[3], wb, wa, bytes[6].toInt() and 0xFF, bytes[7].toInt() and 0xFF,
      )
    }
  }
}
