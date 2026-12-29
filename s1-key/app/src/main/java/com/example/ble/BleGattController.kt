package com.example.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.os.SystemClock
import com.example.model.BleCapabilityReport
import com.example.model.EventOutcome
import com.example.model.Protocol
import com.example.model.StatusFrame
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** GATT transport only. Auth and command logic live in [CommandPipeline]. */
class BleGattServerManager(private val context: Context) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
  private val adapter: BluetoothAdapter? = bluetoothManager?.adapter

  private var gattServer: BluetoothGattServer? = null
  private var advertiser: BluetoothLeAdvertiser? = null
  private var statusCharacteristic: BluetoothGattCharacteristic? = null

  private val devices = ConcurrentHashMap<String, BluetoothDevice>()
  private val connectedAt = ConcurrentHashMap<String, Long>()
  private val subscribed = ConcurrentHashMap.newKeySet<String>()
  private val statusFrames = ConcurrentHashMap<String, ByteArray>()
  private val queues = ConcurrentHashMap<String, StatusQueue>()

  @Volatile private var running = false
  private var maintenanceJob: Job? = null
  private var advertiseRetry: Job? = null
  private var backoffIndex = 0

  private val advertiseCallback =
    object : AdvertiseCallback() {
      override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
        backoffIndex = 0
        BleRuntimeCoordinator.updateServiceFlags(isAdvertising = true, clearAdvertisingError = true)
        BleRuntimeCoordinator.appendLog(
          "BLE Advertiser", "Advertising started", EventOutcome.INFO,
          "Service UUID ${Protocol.SERVICE_UUID.toString().take(8)}... active",
        )
      }

      override fun onStartFailure(errorCode: Int) {
        val reason =
          when (errorCode) {
            ADVERTISE_FAILED_DATA_TOO_LARGE -> "Advertise data too large"
            ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "Too many advertisers active"
            ADVERTISE_FAILED_ALREADY_STARTED -> "Already advertising"
            ADVERTISE_FAILED_INTERNAL_ERROR -> "Controller internal error"
            ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "BLE peripheral advertising unsupported"
            else -> "Advertise error code $errorCode"
          }
        BleRuntimeCoordinator.updateServiceFlags(isAdvertising = false, advertisingError = reason)
        BleRuntimeCoordinator.appendLog("BLE Advertiser", "Advertising failed", EventOutcome.BRIDGE_ERROR, reason)
        if (errorCode == ADVERTISE_FAILED_FEATURE_UNSUPPORTED) return
        if (errorCode == ADVERTISE_FAILED_ALREADY_STARTED) return
        scheduleAdvertiseRetry()
      }
    }

  private val gattCallback =
    object : BluetoothGattServerCallback() {
      override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
        val address = device.address
        if (newState == BluetoothProfile.STATE_CONNECTED) {
          if (!admit(device)) return
          devices[address] = device
          connectedAt[address] = SystemClock.elapsedRealtime()
          statusFrames.remove(address)
          queues[address] =
            StatusQueue({ SystemClock.elapsedRealtime() }) { bytes -> notifyBytes(device, bytes) }
        } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
          devices.remove(address)
          connectedAt.remove(address)
          subscribed.remove(address)
          statusFrames.remove(address)
          queues.remove(address)?.clear()
          BleRuntimeCoordinator.onClientDisconnected(address)
          if (running) restartAdvertisingSoon()
        }
        BleRuntimeCoordinator.updateServiceFlags(connectedDevices = devices.size)
      }

      @SuppressLint("MissingPermission")
      override fun onCharacteristicReadRequest(
        device: BluetoothDevice,
        requestId: Int,
        offset: Int,
        characteristic: BluetoothGattCharacteristic,
      ) {
        val value: ByteArray =
          when (characteristic.uuid) {
            Protocol.CHAR_CHALLENGE_UUID -> {
              if (offset != 0) return respond(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
              BleRuntimeCoordinator.issueChallenge(context, device.address)
            }
            Protocol.CHAR_STATUS_UUID -> statusFrames[device.address] ?: Protocol.IDLE
            else -> return respond(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, 0, null)
          }
        if (offset > value.size) return respond(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
        respond(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value.copyOfRange(offset, value.size))
      }

      @SuppressLint("MissingPermission")
      override fun onCharacteristicWriteRequest(
        device: BluetoothDevice,
        requestId: Int,
        characteristic: BluetoothGattCharacteristic,
        preparedWrite: Boolean,
        responseNeeded: Boolean,
        offset: Int,
        value: ByteArray?,
      ) {
        fun reply(status: Int) {
          if (responseNeeded) respond(device, requestId, status, 0, null)
        }
        if (characteristic.uuid != Protocol.CHAR_COMMAND_UUID) return reply(BluetoothGatt.GATT_WRITE_NOT_PERMITTED)
        if (preparedWrite || offset != 0) return reply(BluetoothGatt.GATT_INVALID_OFFSET)
        if (value == null || value.size != Protocol.COMMAND_SIZE) {
          return reply(BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH)
        }
        reply(BluetoothGatt.GATT_SUCCESS)
        BleRuntimeCoordinator.handleCommandWrite(context, device.address, value.copyOf())
      }

      @SuppressLint("MissingPermission")
      override fun onDescriptorReadRequest(
        device: BluetoothDevice,
        requestId: Int,
        offset: Int,
        descriptor: BluetoothGattDescriptor,
      ) {
        if (descriptor.uuid != Protocol.CCCD_UUID) {
          return respond(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, 0, null)
        }
        val v =
          if (subscribed.contains(device.address)) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
          else BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
        if (offset > v.size) return respond(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
        respond(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, v.copyOfRange(offset, v.size))
      }

      @SuppressLint("MissingPermission")
      override fun onDescriptorWriteRequest(
        device: BluetoothDevice,
        requestId: Int,
        descriptor: BluetoothGattDescriptor,
        preparedWrite: Boolean,
        responseNeeded: Boolean,
        offset: Int,
        value: ByteArray?,
      ) {
        fun reply(status: Int) {
          if (responseNeeded) respond(device, requestId, status, 0, null)
        }
        if (descriptor.uuid != Protocol.CCCD_UUID || preparedWrite || offset != 0) {
          return reply(BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED)
        }
        when {
          value != null && value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) ->
            subscribed.add(device.address)
          value != null && value.contentEquals(BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE) ->
            subscribed.remove(device.address)
          else -> return reply(BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED)
        }
        reply(BluetoothGatt.GATT_SUCCESS)
      }

      override fun onNotificationSent(device: BluetoothDevice, status: Int) {
        queues[device.address]?.onNotificationSent()
      }
    }

  @SuppressLint("MissingPermission")
  private fun respond(device: BluetoothDevice, requestId: Int, status: Int, offset: Int, value: ByteArray?) {
    try {
      gattServer?.sendResponse(device, requestId, status, offset, value)
    } catch (_: Exception) {
    }
  }

  /** Connection limit and lockout check. Returns false if the new connection was cancelled. */
  @SuppressLint("MissingPermission")
  private fun admit(device: BluetoothDevice): Boolean {
    val address = device.address
    if (BleRuntimeCoordinator.lockoutRemainingMs(address) > 0L) {
      cancel(device)
      return false
    }
    if (devices.size >= MAX_CONNECTIONS) {
      if (!BleRuntimeCoordinator.isTrusted(address)) {
        cancel(device)
        return false
      }
      val victim =
        devices.keys
          .filter { !BleRuntimeCoordinator.isTrusted(it) }
          .minByOrNull { connectedAt[it] ?: 0L }
      if (victim == null) {
        cancel(device)
        return false
      }
      devices[victim]?.let { cancel(it) }
    }
    return true
  }

  @SuppressLint("MissingPermission")
  private fun cancel(device: BluetoothDevice) {
    try {
      gattServer?.cancelConnection(device)
    } catch (_: Exception) {
    }
  }

  @Suppress("DEPRECATION")
  @SuppressLint("MissingPermission")
  private fun notifyBytes(device: BluetoothDevice, bytes: ByteArray): Boolean {
    val ch = statusCharacteristic ?: return false
    return try {
      ch.value = bytes
      gattServer?.notifyCharacteristicChanged(device, ch, false) == true
    } catch (_: Exception) {
      false
    }
  }

  /** Called for every Status frame. Stored per connection; notified if the client subscribed. */
  private fun onStatus(address: String, frame: StatusFrame, notify: Boolean) {
    if (!devices.containsKey(address)) return
    statusFrames[address] = frame.encode()
    if (notify && subscribed.contains(address)) queues[address]?.enqueue(frame)
  }

  private fun onLockout(address: String) {
    devices[address]?.let { cancel(it) }
  }

  private fun scheduleAdvertiseRetry() {
    if (!running) return
    advertiseRetry?.cancel()
    val wait = BACKOFF_SECONDS[backoffIndex.coerceAtMost(BACKOFF_SECONDS.size - 1)]
    backoffIndex++
    advertiseRetry =
      scope.launch {
        delay(wait * 1_000L)
        if (running) startAdvertising()
      }
  }

  private fun restartAdvertisingSoon() {
    advertiseRetry?.cancel()
    advertiseRetry =
      scope.launch {
        delay(300L)
        if (running) startAdvertising()
      }
  }

  @SuppressLint("MissingPermission")
  private fun startAdvertising(): Boolean {
    val bleAdvertiser = adapter?.bluetoothLeAdvertiser
    advertiser = bleAdvertiser
    if (bleAdvertiser == null) {
      BleRuntimeCoordinator.updateServiceFlags(isAdvertising = false, advertisingError = "bluetoothLeAdvertiser is null")
      scheduleAdvertiseRetry()
      return false
    }
    val settings =
      AdvertiseSettings.Builder()
        .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
        .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
        .setConnectable(true)
        .setTimeout(0)
        .build()
    val data =
      AdvertiseData.Builder()
        .setIncludeDeviceName(false)
        .addServiceUuid(ParcelUuid(Protocol.SERVICE_UUID))
        .build()
    val scanResponse = AdvertiseData.Builder().setIncludeDeviceName(true).build()
    return try {
      bleAdvertiser.stopAdvertising(advertiseCallback)
      bleAdvertiser.startAdvertising(settings, data, scanResponse, advertiseCallback)
      true
    } catch (e: Exception) {
      BleRuntimeCoordinator.updateServiceFlags(isAdvertising = false, advertisingError = e.message ?: e::class.java.simpleName)
      scheduleAdvertiseRetry()
      false
    }
  }

  @SuppressLint("MissingPermission")
  fun start(): Boolean {
    if (running) return true
    val report = inspectCapabilities(context)
    if (!report.isReadyToAdvertise) {
      val reason =
        when {
          !report.bleSupported -> "BLE hardware feature unavailable on this device"
          !report.adapterEnabled -> "Bluetooth adapter is turned off"
          !report.advertiserAvailable -> "BluetoothLeAdvertiser unavailable on this ROM"
          else -> "Bluetooth adapter not ready"
        }
      BleRuntimeCoordinator.updateServiceFlags(isAdvertising = false, advertisingError = reason)
      BleRuntimeCoordinator.appendLog("BLE Server", "Start blocked", EventOutcome.INFO, reason)
      return false
    }
    try {
      val server = bluetoothManager?.openGattServer(context, gattCallback)
      if (server == null) {
        BleRuntimeCoordinator.updateServiceFlags(isAdvertising = false, advertisingError = "GATT server unavailable")
        BleRuntimeCoordinator.appendLog("BLE Server", "GATT server unavailable", EventOutcome.BRIDGE_ERROR, "openGattServer() returned null")
        return false
      }
      gattServer = server
      server.addService(buildService())
      running = true
      BleRuntimeCoordinator.statusSink = { a, f, n -> onStatus(a, f, n) }
      BleRuntimeCoordinator.lockoutSink = { a -> onLockout(a) }
      maintenanceJob = scope.launch { maintenanceLoop() }
      return startAdvertising()
    } catch (e: Exception) {
      BleRuntimeCoordinator.updateServiceFlags(isAdvertising = false, advertisingError = e.message ?: e::class.java.simpleName)
      return false
    }
  }

  private fun buildService(): BluetoothGattService {
    val service = BluetoothGattService(Protocol.SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
    val challenge =
      BluetoothGattCharacteristic(
        Protocol.CHAR_CHALLENGE_UUID,
        BluetoothGattCharacteristic.PROPERTY_READ,
        BluetoothGattCharacteristic.PERMISSION_READ,
      )
    val command =
      BluetoothGattCharacteristic(
        Protocol.CHAR_COMMAND_UUID,
        BluetoothGattCharacteristic.PROPERTY_WRITE,
        BluetoothGattCharacteristic.PERMISSION_WRITE,
      )
    val status =
      BluetoothGattCharacteristic(
        Protocol.CHAR_STATUS_UUID,
        BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
        BluetoothGattCharacteristic.PERMISSION_READ,
      ).apply {
        addDescriptor(
          BluetoothGattDescriptor(
            Protocol.CCCD_UUID,
            BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
          )
        )
      }
    statusCharacteristic = status
    service.addCharacteristic(challenge)
    service.addCharacteristic(command)
    service.addCharacteristic(status)
    return service
  }

  /** Stall drop for notifications, and the 20 s idle cut for untrusted connections. */
  @SuppressLint("MissingPermission")
  private suspend fun maintenanceLoop() {
    while (running) {
      delay(250L)
      queues.values.forEach { it.tick() }
      val now = SystemClock.elapsedRealtime()
      for ((address, device) in devices) {
        val since = connectedAt[address] ?: continue
        if (now - since >= UNTRUSTED_IDLE_MS && !BleRuntimeCoordinator.isTrusted(address)) {
          cancel(device)
        }
      }
    }
  }

  @SuppressLint("MissingPermission")
  fun stop() {
    running = false
    maintenanceJob?.cancel()
    advertiseRetry?.cancel()
    BleRuntimeCoordinator.statusSink = null
    BleRuntimeCoordinator.lockoutSink = null
    try {
      advertiser?.stopAdvertising(advertiseCallback)
    } catch (_: Exception) {
    }
    try {
      gattServer?.close()
    } catch (_: Exception) {
    }
    devices.clear()
    connectedAt.clear()
    subscribed.clear()
    statusFrames.clear()
    queues.values.forEach { it.clear() }
    queues.clear()
    gattServer = null
    advertiser = null
    statusCharacteristic = null
    BleRuntimeCoordinator.updateServiceFlags(isAdvertising = false, connectedDevices = 0, clearAdvertisingError = true)
  }

  fun release() {
    stop()
    scope.cancel()
  }

  companion object {
    const val MAX_CONNECTIONS = 4
    const val UNTRUSTED_IDLE_MS = 20_000L
    val BACKOFF_SECONDS = longArrayOf(1, 2, 4, 8, 16, 30)

    /** No runtime permissions on API 29: advertising needs only the install-time BLUETOOTH ones. */
    fun requiredRuntimePermissions(): List<String> = emptyList()

    fun inspectCapabilities(context: Context): BleCapabilityReport {
      val pm = context.packageManager
      val btSupported = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
      val bleSupported = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
      val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
      val adapter = bm?.adapter
      val enabled =
        try {
          adapter?.isEnabled == true
        } catch (_: SecurityException) {
          false
        }
      val advertiserOk =
        try {
          adapter?.bluetoothLeAdvertiser != null
        } catch (_: Exception) {
          false
        }
      return BleCapabilityReport(
        bluetoothSupported = btSupported,
        bleSupported = bleSupported,
        adapterEnabled = enabled,
        advertiserAvailable = advertiserOk,
        gattServerSupported = bm != null && bleSupported,
        missingPermissions = emptyList(),
        deviceSummary = "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
      )
    }
  }
}
