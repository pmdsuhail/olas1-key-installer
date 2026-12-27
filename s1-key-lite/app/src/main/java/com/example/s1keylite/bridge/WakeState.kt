package com.example.s1keylite.bridge

import android.content.Context
import android.os.PowerManager
import com.example.s1keylite.model.WakeReading

/**
 * Screen-based heuristic for "scooter awake". It reads state only. Nothing here wakes the device:
 * no wakeUp, no screen wake lock, no KEYCODE_WAKEUP.
 */
interface WakeState {
  fun read(): WakeReading
}

class PowerManagerWakeState(context: Context) : WakeState {
  private val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

  override fun read(): WakeReading =
    try {
      when (pm?.isInteractive) {
        true -> WakeReading.AWAKE
        false -> WakeReading.ASLEEP
        null -> WakeReading.UNKNOWN
      }
    } catch (_: Exception) {
      WakeReading.UNKNOWN
    }
}
