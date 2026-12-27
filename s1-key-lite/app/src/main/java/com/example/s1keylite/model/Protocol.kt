package com.example.s1keylite.model

import java.util.UUID

/**
 * BLE GATT contract for the lite build. Pure Kotlin, no android.* imports.
 * The Command characteristic takes 17 bytes: opcode(1) || HMAC tag(16) over a nonce read from Challenge.
 */
object Protocol {
  val SERVICE_UUID: UUID = UUID.fromString("4F4C4131-0001-4B45-5900-533150524F00")
  val CHAR_CHALLENGE_UUID: UUID = UUID.fromString("4F4C4131-0002-4B45-5900-533150524F00")
  val CHAR_COMMAND_UUID: UUID = UUID.fromString("4F4C4131-0003-4B45-5900-533150524F00")
  val CHAR_STATUS_UUID: UUID = UUID.fromString("4F4C4131-0004-4B45-5900-533150524F00")
  val CHAR_PAIRING_UUID: UUID = UUID.fromString("4F4C4131-0005-4B45-5900-533150524F00")
  val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

  const val VERSION: Int = 1
  const val NONCE_SIZE: Int = 16
  const val TAG_SIZE: Int = 16
  const val KEY_SIZE: Int = 32
  const val PAIRING_SIZE: Int = 33
  const val PAIRING_VERSION: Int = 0x01
  const val HINT_SIZE: Int = 3

  /** Command write: opcode(1) || tag(16). */
  const val COMMAND_SIZE: Int = 17
  const val STATUS_SIZE: Int = 8

  /** Opcode that confirms pairing. Not a [RemoteOp]; never reaches the command center. */
  const val PAIR_CONFIRM: Int = 0x70

  /** Application ATT error codes. 0x84 is reserved. */
  const val ATT_AUTH_FAILED: Int = 0x80
  const val ATT_REPLAY_REJECTED: Int = 0x81
  const val ATT_RATE_LIMITED: Int = 0x82
  const val ATT_NOT_PAIRED: Int = 0x83
  const val ATT_STORE_FAILED: Int = 0x85

  /** Manufacturer data company ID (reserved for internal use) and advert state bytes. */
  const val COMPANY_ID: Int = 0xFFFF
  const val ADVERT_NORMAL: Int = 0x10
  const val ADVERT_PAIRING: Int = 0x11
  const val ADVERT_NO_KEY: Int = 0x12

  /** Domain separator for the command tag and the advert hint label. */
  val MAC_PREFIX: ByteArray = "S1L1".toByteArray(Charsets.US_ASCII)
  val HINT_LABEL: ByteArray = "S1L1-HINT".toByteArray(Charsets.US_ASCII)

  /**
   * Manufacturer data payload after the company ID: the state byte, then the 3-byte hint only
   * in state 0x10. Returns null for an unknown state or a wrong hint.
   */
  fun buildAdvertPayload(state: Int, hint: ByteArray?): ByteArray? =
    when (state) {
      ADVERT_NORMAL ->
        if (hint != null && hint.size == HINT_SIZE) byteArrayOf(state.toByte()) + hint else null
      ADVERT_PAIRING,
      ADVERT_NO_KEY -> if (hint == null) byteArrayOf(state.toByte()) else null
      else -> null
    }

  /** Inverse of [buildAdvertPayload]. Null when the payload is not a valid advert state. */
  fun parseAdvertPayload(payload: ByteArray): AdvertInfo? {
    if (payload.isEmpty()) return null
    val state = payload[0].toInt() and 0xFF
    return when (state) {
      ADVERT_NORMAL ->
        if (payload.size == 1 + HINT_SIZE) AdvertInfo(state, payload.copyOfRange(1, payload.size)) else null
      ADVERT_PAIRING,
      ADVERT_NO_KEY -> if (payload.size == 1) AdvertInfo(state, null) else null
      else -> null
    }
  }

  /** Bytes the advertisement occupies: flags(3) + 128-bit service UUID(18) + manufacturer AD(4 + payload). */
  fun advertDataSize(payload: ByteArray?): Int = 3 + 18 + (if (payload != null) 4 + payload.size else 0)

  /** Largest advert data size this design allows (31 minus a 2-byte margin). */
  const val MAX_ADVERT_DATA_SIZE: Int = 29

  /** Status frame returned to a connection that has issued no command. */
  val IDLE: ByteArray = byteArrayOf(0x01, 0x00, 0xFF.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00)
}

class AdvertInfo(val state: Int, val hint: ByteArray?)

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
  BAD_PAYLOAD(0x14),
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
