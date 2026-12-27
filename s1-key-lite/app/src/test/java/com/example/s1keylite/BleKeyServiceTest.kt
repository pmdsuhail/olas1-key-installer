package com.example.s1keylite

import com.example.s1keylite.ble.BleKeyService
import com.example.s1keylite.ble.shouldOpenPairing
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BleKeyServiceTest {
  @Test
  fun `only ACTION_PAIR opens the pairing window`() {
    assertTrue(shouldOpenPairing(BleKeyService.ACTION_PAIR))
  }

  @Test
  fun `null stop boot and unknown actions do not`() {
    assertFalse(shouldOpenPairing(null))
    assertFalse(shouldOpenPairing(BleKeyService.ACTION_STOP))
    assertFalse(shouldOpenPairing("android.intent.action.BOOT_COMPLETED"))
    assertFalse(shouldOpenPairing(""))
  }
}
