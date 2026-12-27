package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import com.example.ble.BleRuntimeCoordinator
import com.example.ble.BootCompletedReceiver
import com.example.bridge.PowerManagerWakeState
import com.example.data.KeyPreferencesStore
import com.example.model.AsleepPolicy
import com.example.model.BridgeMode
import com.example.model.BridgeSettings
import com.example.model.EventOutcome
import com.example.model.KeyEventLog
import com.example.model.PrivilegeMode
import com.example.model.RemoteOp
import com.example.model.WakeReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class KeyPreferencesStoreTest {
  private val ctx: Context = ApplicationProvider.getApplicationContext()

  @Test
  fun `counter commit persists across instances`() {
    val store = KeyPreferencesStore(ctx)
    assertEquals(0L, store.load())
    assertTrue(store.commit(0xFFFFFFF0L))
    assertEquals(0xFFFFFFF0L, KeyPreferencesStore(ctx).load())
  }

  @Test
  fun `legacy psk_hex is removed on first launch`() {
    val prefs = ctx.getSharedPreferences("s1_key_prefs", Context.MODE_PRIVATE)
    prefs.edit().putString("psk_hex", "ab".repeat(32)).commit()
    assertTrue(prefs.contains("psk_hex"))
    KeyPreferencesStore(ctx)
    assertFalse(prefs.contains("psk_hex"))
  }

  @Test
  fun `settings round trip`() {
    val store = KeyPreferencesStore(ctx)
    val s =
      BridgeSettings(
        mode = BridgeMode.LIVE_CAN,
        privilegeMode = PrivilegeMode.SU_ONLY,
        asleepPolicy = AsleepPolicy.REFUSE,
        cansendPath = "/system/bin/cansend",
        canInterface = "can1",
        suArgv = "su 0 sh",
        enabledOps = setOf(RemoteOp.UNLOCK, RemoteOp.BOOT, RemoteOp.LOCK),
        autoStartOnBoot = false,
      )
    store.saveSettings(s)
    assertEquals(s, KeyPreferencesStore(ctx).loadSettings())
  }

  @Test
  fun `fresh install defaults to dry run, lock off, auto start on`() {
    val s = KeyPreferencesStore(ctx).loadSettings()
    assertEquals(BridgeMode.DRY_RUN, s.mode)
    assertEquals(setOf(RemoteOp.UNLOCK, RemoteOp.BOOT), s.enabledOps)
    assertTrue(s.autoStartOnBoot)
  }

  @Test
  fun `stored unknown enum names fall back to defaults`() {
    ctx.getSharedPreferences("s1_key_prefs", Context.MODE_PRIVATE)
      .edit()
      .putString("bridge_mode", "MOVEOS_INTENT")
      .putString("privilege_mode", "NOPE")
      .commit()
    val s = KeyPreferencesStore(ctx).loadSettings()
    assertEquals(BridgeMode.DRY_RUN, s.mode)
    assertEquals(PrivilegeMode.GRPC_LOOPBACK, s.privilegeMode)
  }

  @Test
  fun `tampered stored path falls back to a valid settings object`() {
    ctx.getSharedPreferences("s1_key_prefs", Context.MODE_PRIVATE)
      .edit()
      .putString("cansend_path", "cansend; reboot")
      .commit()
    val s = KeyPreferencesStore(ctx).loadSettings()
    assertTrue(s.errors().isEmpty())
    assertEquals("cansend", s.cansendPath)
  }

  @Test
  fun `revoked flag and logs round trip`() {
    val store = KeyPreferencesStore(ctx)
    store.saveKeyRevoked(true)
    assertTrue(KeyPreferencesStore(ctx).isKeyRevoked())
    store.saveRecentLogs(listOf(KeyEventLog(1, 2, "src", "act", EventOutcome.SENT, "detail\twith tab", 5L, 7L)))
    val back = KeyPreferencesStore(ctx).loadRecentLogs().single()
    assertEquals(EventOutcome.SENT, back.outcome)
    assertEquals(5L, back.counter)
    assertEquals("detail with tab", back.detail)
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class PowerManagerWakeStateTest {
  private val ctx: Context = ApplicationProvider.getApplicationContext()

  @Test
  fun `interactive maps to AWAKE and not interactive to ASLEEP`() {
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
    val wake = PowerManagerWakeState(ctx)
    shadowOf(pm).turnScreenOn(true)
    assertEquals(WakeReading.AWAKE, wake.read())
    shadowOf(pm).turnScreenOn(false)
    assertEquals(WakeReading.ASLEEP, wake.read())
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
class BootCompletedReceiverTest {
  private val app: Application = ApplicationProvider.getApplicationContext()

  @Test
  fun `starts the service on boot only when auto start is enabled`() {
    BleRuntimeCoordinator.ensureInitialized(app)
    val receiver = BootCompletedReceiver()

    BleRuntimeCoordinator.updateSettings(app, BridgeSettings(autoStartOnBoot = true))
    receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
    assertNotNull(shadowOf(app).nextStartedService)

    receiver.onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))
    assertNotNull(shadowOf(app).nextStartedService)

    BleRuntimeCoordinator.updateSettings(app, BridgeSettings(autoStartOnBoot = false))
    receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
    assertNull(shadowOf(app).nextStartedService)
  }

  @Test
  fun `ignores other broadcasts`() {
    BleRuntimeCoordinator.ensureInitialized(app)
    BleRuntimeCoordinator.updateSettings(app, BridgeSettings(autoStartOnBoot = true))
    BootCompletedReceiver().onReceive(app, Intent(Intent.ACTION_BATTERY_LOW))
    assertNull(shadowOf(app).nextStartedService)
  }
}
