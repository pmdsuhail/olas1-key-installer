package com.example.s1keylite

import com.example.s1keylite.bridge.CanCommand
import com.example.s1keylite.model.RemoteOp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanCommandTest {
  @Test
  fun `unlock table`() {
    val c = CanCommand.UNLOCK_CMD
    assertEquals(RemoteOp.UNLOCK, c.op)
    assertEquals(0x6A1, c.canId)
    assertEquals("0100000000000000", c.dataHex())
    assertEquals(1, c.repeat)
    assertEquals(0L, c.intervalMs)
  }

  @Test
  fun `lock table`() {
    val c = CanCommand.LOCK_CMD
    assertEquals(RemoteOp.LOCK, c.op)
    assertEquals("0200000000000000", c.dataHex())
    assertEquals(1, c.repeat)
  }

  @Test
  fun `boot table`() {
    val c = CanCommand.BOOT_CMD
    assertEquals(RemoteOp.BOOT, c.op)
    assertEquals(0x6A1, c.canId)
    assertEquals("0500000000000000", c.dataHex())
    assertEquals(1, c.repeat)
  }

  @Test
  fun `every entry is 6A1, 8 bytes, not denied, sendable`() {
    CanCommand.entries.forEach {
      assertEquals(0x6A1, it.canId)
      assertEquals(8, it.data.size)
      assertFalse(it.name, (it.data[0].toInt() and 0xFF) in CanCommand.DENY_LIST)
      assertTrue(CanCommand.isSendable(it))
    }
    assertEquals(setOf(0x0E, 0x0F, 0x10, 0x11, 0x12, 0x13, 0x48, 0x61), CanCommand.DENY_LIST)
  }

  @Test
  fun `shell line text`() {
    assertEquals("cansend vcan0 6A1#0100000000000000", CanCommand.UNLOCK_CMD.shellLine("vcan0"))
    assertEquals("cansend vcan0 6A1#0200000000000000", CanCommand.LOCK_CMD.shellLine("vcan0"))
    assertEquals("cansend vcan0 6A1#0500000000000000", CanCommand.BOOT_CMD.shellLine("vcan0"))
  }

  @Test
  fun `every op maps to one command`() {
    RemoteOp.entries.forEach { assertEquals(it, CanCommand.forOp(it).op) }
  }
}
