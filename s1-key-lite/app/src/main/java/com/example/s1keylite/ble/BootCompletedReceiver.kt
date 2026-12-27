package com.example.s1keylite.ble

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Starts the BLE service after boot or app update so the key works without opening the app. */
class BootCompletedReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
    BleKeyService.startService(context)
  }
}
