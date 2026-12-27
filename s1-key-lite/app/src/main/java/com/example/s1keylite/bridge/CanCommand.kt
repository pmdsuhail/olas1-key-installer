package com.example.s1keylite.bridge

import com.example.s1keylite.model.RemoteOp

/**
 * The only way to produce a CAN frame. Every entry targets ID 0x6A1 with 8 data bytes,
 * confirmed by an on-device capture of the working S1Mods APK (0x6A1#01 unlock, #02 lock,
 * #05 open boot). Shell text is built from this enum, never from input.
 */
enum class CanCommand(
  val op: RemoteOp,
  val canId: Int,
  val data: ByteArray,
  val repeat: Int,
  val intervalMs: Long,
) {
  /** Unlock: command byte 0x01, one frame. */
  UNLOCK_CMD(RemoteOp.UNLOCK, 0x6A1, byteArrayOf(0x01, 0, 0, 0, 0, 0, 0, 0), 1, 0L),

  /** Lock: command byte 0x02, one frame. */
  LOCK_CMD(RemoteOp.LOCK, 0x6A1, byteArrayOf(0x02, 0, 0, 0, 0, 0, 0, 0), 1, 0L),

  /** Open boot/seat: command byte 0x05, one frame. */
  BOOT_CMD(RemoteOp.BOOT, 0x6A1, byteArrayOf(0x05, 0, 0, 0, 0, 0, 0, 0), 1, 0L);

  /** `cansend <iface> 6A1#<16 hex digits>`. [iface] must already be validated. */
  fun shellLine(iface: String, cansend: String = "cansend"): String =
    "$cansend $iface ${"%03X".format(canId)}#${dataHex()}"

  fun dataHex(): String = data.joinToString("") { "%02X".format(it) }

  companion object {
    const val ALLOWED_ID = 0x6A1

    /** Command bytes that must never be sent (mirrors scooter_cmd.py BLOCKED_COMMANDS). */
    val DENY_LIST: Set<Int> = setOf(0x0E, 0x0F, 0x10, 0x11, 0x12, 0x13, 0x48, 0x61)

    fun forOp(op: RemoteOp): CanCommand = entries.first { it.op == op }

    /** Re-asserted by the sender before every frame. */
    fun isSendable(cmd: CanCommand): Boolean =
      cmd.canId == ALLOWED_ID &&
        cmd.data.size == 8 &&
        (cmd.data[0].toInt() and 0xFF) !in DENY_LIST
  }
}
