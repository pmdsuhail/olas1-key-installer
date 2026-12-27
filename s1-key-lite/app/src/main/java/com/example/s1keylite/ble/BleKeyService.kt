package com.example.s1keylite.ble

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
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.s1keylite.CommandCenter
import com.example.s1keylite.LiteCommandCenter
import com.example.s1keylite.MainActivity
import com.example.s1keylite.R
import com.example.s1keylite.auth.AuthGate
import com.example.s1keylite.auth.KeyAuthEngine
import com.example.s1keylite.auth.KeyVault
import com.example.s1keylite.auth.KeystoreKeyVault
import com.example.s1keylite.bridge.DozeWhitelist
import java.security.SecureRandom
import kotlinx.coroutines.launch

/** Only the Pair tap opens the pairing window. Null, boot and sticky restarts never do. */
fun shouldOpenPairing(action: String?): Boolean = action == BleKeyService.ACTION_PAIR

class BleKeyService : Service() {
  private var gattManager: BleGattServerManager? = null
  private var stateReceiver: BroadcastReceiver? = null
  private lateinit var center: CommandCenter
  private lateinit var gate: AuthGate
  private val uiLock = Any()

  override fun onCreate() {
    super.onCreate()
    center = LiteCommandCenter.init(this)
    center.scope.launch {
      if (!DozeWhitelist.ensureWhitelisted()) Log.w("BleKeyService", "Doze whitelist request failed")
    }
    createNotificationChannel()
    val vault: KeyVault = KeystoreKeyVault(this)
    gate =
      AuthGate(
        vault = vault,
        engine = KeyAuthEngine({ SystemClock.elapsedRealtime() }),
        clock = { SystemClock.elapsedRealtime() },
        rng = SecureRandom(),
        onState = { publishState() },
      )
    center.updateBle(keyProvisioned = gate.snapshot().keyProvisioned)
    gattManager = BleGattServerManager(this, center, gate)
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

    val notification = buildNotification(gate.snapshot().pairingOpen)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }

    center.updateBle(serviceRunning = true)
    // If Bluetooth is off, start() reports it and the state receiver starts the server on STATE_ON.
    val started = gattManager?.start() == true
    if (shouldOpenPairing(intent?.action)) {
      // The window opens only after the server is up, and only from the Pair tap.
      if (started && gate.beginPairing()) {
        gattManager?.beginPairingWindow()
        gattManager?.restartAdvertising()
      } else if (!started) {
        center.updateBle(bleError = "Pairing unavailable: " + (center.state.value.bleError ?: "Bluetooth not ready"))
      } else {
        center.updateBle(bleError = "Pairing failed")
      }
    }
    return START_STICKY
  }

  /** Serialized so the last callback to run always publishes the current gate state. */
  private fun publishState() {
    synchronized(uiLock) {
      val s = gate.snapshot()
      center.updateBle(keyProvisioned = s.keyProvisioned, pairingOpen = s.pairingOpen)
      try {
        getSystemService(NotificationManager::class.java)
          .notify(NOTIFICATION_ID, buildNotification(s.pairingOpen))
      } catch (_: Exception) {
      }
    }
  }

  override fun onDestroy() {
    stateReceiver?.let {
      try {
        unregisterReceiver(it)
      } catch (_: Exception) {
      }
    }
    gattManager?.release()
    center.updateBle(serviceRunning = false, advertising = false, connectedDevices = 0)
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

  private fun buildNotification(pairingOpen: Boolean): Notification {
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
      .setContentText(
        getString(if (pairingOpen) R.string.notification_text_pairing else R.string.notification_text_listening)
      )
      .setOngoing(true)
      .setContentIntent(openIntent)
      .addAction(0, getString(R.string.action_stop_service), stopIntent)
      .build()
  }

  companion object {
    const val CHANNEL_ID = "s1_key_lite_ble_channel"
    const val NOTIFICATION_ID = 1042
    const val ACTION_STOP = "com.example.s1keylite.ble.ACTION_STOP"
    const val ACTION_PAIR = "com.example.s1keylite.ble.ACTION_PAIR"

    fun startService(context: Context) = startService(context, null)

    fun startService(context: Context, action: String?) {
      val intent = Intent(context, BleKeyService::class.java).apply { this.action = action }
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
