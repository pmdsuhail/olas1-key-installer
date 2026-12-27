package com.example.s1keylite

import com.example.s1keylite.auth.AdminGate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Robolectric runner: check() calls android.util.Log.
@RunWith(RobolectricTestRunner::class)
class AdminGateTest {
  @Test
  fun placeholderPasswordAccepted() {
    assertTrue(AdminGate.check("s1admin"))
  }

  @Test
  fun wrongPasswordRejected() {
    assertFalse(AdminGate.check("wrong"))
    assertFalse(AdminGate.check(""))
  }
}
