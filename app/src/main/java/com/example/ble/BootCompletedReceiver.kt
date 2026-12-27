package com.example.ble

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Starts the service after boot or app update, only if auto-start is enabled (default on). */
class BootCompletedReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
    BleRuntimeCoordinator.ensureInitialized(context)
    if (BleRuntimeCoordinator.settings.value.autoStartOnBoot) {
      BleKeyService.startService(context)
    }
  }
}
