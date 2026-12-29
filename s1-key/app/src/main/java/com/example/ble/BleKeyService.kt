package com.example.ble

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.model.EventOutcome

class BleKeyService : Service() {
  private var gattManager: BleGattServerManager? = null
  private var stateReceiver: BroadcastReceiver? = null

  override fun onCreate() {
    super.onCreate()
    BleRuntimeCoordinator.ensureInitialized(this)
    createNotificationChannel()
    gattManager = BleGattServerManager(this)
    val receiver =
      object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
          if (intent.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
          when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
            BluetoothAdapter.STATE_ON -> gattManager?.start()
            BluetoothAdapter.STATE_TURNING_OFF,
            BluetoothAdapter.STATE_OFF -> gattManager?.stop()
          }
        }
      }
    stateReceiver = receiver
    registerReceiver(receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      stopSelf()
      return START_NOT_STICKY
    }

    val notification = buildNotification()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }

    BleRuntimeCoordinator.updateServiceFlags(isServiceRunning = true)
    // Resolve the su/direct path now, off the main thread, so the first command is not slow.
    BleRuntimeCoordinator.startBridge()
    // If Bluetooth is off, start() reports it and the state receiver starts the server on STATE_ON.
    gattManager?.start()
    return START_STICKY
  }

  override fun onDestroy() {
    BleRuntimeCoordinator.cancelRun()
    stateReceiver?.let {
      try {
        unregisterReceiver(it)
      } catch (_: Exception) {
      }
    }
    gattManager?.release()
    BleRuntimeCoordinator.updateServiceFlags(isServiceRunning = false, isAdvertising = false, connectedDevices = 0)
    BleRuntimeCoordinator.appendLog("BLE Service", "Service stopped", EventOutcome.INFO, "Foreground GATT receiver stopped")
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply { description = getString(R.string.notification_channel_desc) }
      manager.createNotificationChannel(channel)
    }
  }

  private fun buildNotification(): Notification {
    val openIntent =
      PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
    val stopIntent =
      PendingIntent.getService(
        this, 1, Intent(this, BleKeyService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(R.drawable.ic_launcher_foreground)
      .setContentTitle(getString(R.string.notification_title_listening))
      .setContentText("GATT server listening for the ESP32 remote")
      .setOngoing(true)
      .setContentIntent(openIntent)
      .addAction(0, getString(R.string.action_stop_service), stopIntent)
      .build()
  }

  companion object {
    const val CHANNEL_ID = "s1_key_ble_channel"
    const val NOTIFICATION_ID = 1041
    const val ACTION_STOP = "com.example.ble.ACTION_STOP"

    fun startService(context: Context) {
      val intent = Intent(context, BleKeyService::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun stopService(context: Context) {
      context.stopService(Intent(context, BleKeyService::class.java))
    }
  }
}
