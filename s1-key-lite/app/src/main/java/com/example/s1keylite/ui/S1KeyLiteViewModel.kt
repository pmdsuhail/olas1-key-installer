package com.example.s1keylite.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.s1keylite.LiteCommandCenter
import com.example.s1keylite.ble.BleKeyService
import com.example.s1keylite.model.LiteUiState
import com.example.s1keylite.model.RemoteOp
import kotlinx.coroutines.flow.StateFlow

/** Every button funnels into [com.example.s1keylite.CommandCenter]; nothing sends CAN here. */
class S1KeyLiteViewModel(app: Application) : AndroidViewModel(app) {
  private val center = LiteCommandCenter.init(app)

  val state: StateFlow<LiteUiState> = center.state

  /** Pairing mode: start the BLE service so the nearest ESP32 key can find and connect. */
  fun onPair() = BleKeyService.startService(getApplication(), BleKeyService.ACTION_PAIR)

  fun onUnlock() {
    center.submit(RemoteOp.UNLOCK)
  }

  fun onLock() {
    center.submit(RemoteOp.LOCK)
  }

  fun onBoot() {
    center.submit(RemoteOp.BOOT)
  }

  /** Lock, then Unlock, then Boot. */
  fun onTest() {
    center.submitTestSequence()
  }
}
