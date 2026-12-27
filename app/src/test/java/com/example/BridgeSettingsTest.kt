package com.example

import com.example.model.AsleepPolicy
import com.example.model.BridgeMode
import com.example.model.BridgeSettings
import com.example.model.RemoteOp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeSettingsTest {
  @Test
  fun `defaults are valid and safe`() {
    val s = BridgeSettings()
    assertTrue(s.errors().isEmpty())
    assertEquals(BridgeMode.DRY_RUN, s.mode)
    assertEquals(AsleepPolicy.SEND_ANYWAY, s.asleepPolicy)
    assertEquals(setOf(RemoteOp.UNLOCK, RemoteOp.BOOT), s.enabledOps)
    assertTrue(s.autoStartOnBoot)
    assertEquals(listOf("su", "-c", "sh"), s.suArgvList())
  }

  @Test
  fun `cansendPath table`() {
    val ok = listOf("cansend", "/system/bin/cansend", "can-utils/cansend", "a_b.c-d")
    val bad = listOf("", "cansend; reboot", "can send", "\$(id)", "a|b", "x".repeat(129), "`id`", "a&b")
    ok.forEach { assertFalse(it, BridgeSettings(cansendPath = it).errors().containsKey("cansendPath")) }
    bad.forEach { assertTrue(it, BridgeSettings(cansendPath = it).errors().containsKey("cansendPath")) }
  }

  @Test
  fun `canInterface table`() {
    listOf("vcan0", "can1", "slcan12").forEach { assertTrue(it, BridgeSettings(canInterface = it).errors().isEmpty()) }
    listOf("", "VCAN0", "vcan", "0vcan", "vcan0; ls", "vcan1234", "toolongname0").forEach {
      assertTrue(it, BridgeSettings(canInterface = it).errors().containsKey("canInterface"))
    }
  }

  @Test
  fun `suArgv table`() {
    listOf("su -c sh", "su 0 sh", "su", "/system/xbin/su -c sh").forEach {
      assertTrue(it, BridgeSettings(suArgv = it).errors().isEmpty())
    }
    listOf("", "su -c 'sh'", "su; id", "su -c \"sh\"", "su | sh", "x".repeat(65)).forEach {
      assertTrue(it, BridgeSettings(suArgv = it).errors().containsKey("suArgv"))
    }
  }

  @Test
  fun `validated returns null for invalid`() {
    assertNull(BridgeSettings(canInterface = "bad name").validated())
    assertNotNull(BridgeSettings().validated())
  }

  @Test
  fun `unknown stored enum falls back to default`() {
    assertEquals(BridgeMode.DRY_RUN, BridgeSettings.enumOrDefault("MOVEOS_INTENT", BridgeMode.DRY_RUN))
    assertEquals(BridgeMode.DRY_RUN, BridgeSettings.enumOrDefault<BridgeMode>(null, BridgeMode.DRY_RUN))
    assertEquals(BridgeMode.LIVE_CAN, BridgeSettings.enumOrDefault("LIVE_CAN", BridgeMode.DRY_RUN))
  }

  @Test
  fun `buildEnabledOps always includes UNLOCK and follows the lock and boot toggles`() {
    assertEquals(setOf(RemoteOp.UNLOCK), BridgeSettings.buildEnabledOps(allowLock = false, allowBoot = false))
    assertEquals(
      setOf(RemoteOp.UNLOCK, RemoteOp.LOCK),
      BridgeSettings.buildEnabledOps(allowLock = true, allowBoot = false),
    )
    assertEquals(
      setOf(RemoteOp.UNLOCK, RemoteOp.BOOT),
      BridgeSettings.buildEnabledOps(allowLock = false, allowBoot = true),
    )
    assertEquals(
      setOf(RemoteOp.UNLOCK, RemoteOp.LOCK, RemoteOp.BOOT),
      BridgeSettings.buildEnabledOps(allowLock = true, allowBoot = true),
    )
  }
}
