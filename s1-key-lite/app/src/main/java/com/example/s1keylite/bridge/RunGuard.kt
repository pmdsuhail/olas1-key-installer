package com.example.s1keylite.bridge

import android.content.Context
import android.os.PowerManager

/** CPU-only wake lock for the duration of a run. Does not touch the screen. */
class AndroidRunGuard(context: Context) : RunGuard {
  private val lock =
    (context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager)
      ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "s1keylite:run")
      ?.apply { setReferenceCounted(false) }

  override fun acquire() {
    try {
      lock?.acquire(15_000L)
    } catch (_: Exception) {
    }
  }

  override fun release() {
    try {
      lock?.let { if (it.isHeld) it.release() }
    } catch (_: Exception) {
    }
  }
}
