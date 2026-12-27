package com.example.s1keylite.ble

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
import android.os.ParcelUuid
import android.os.SystemClock
import com.example.s1keylite.CommandCenter
import com.example.s1keylite.auth.AuthGate
import com.example.s1keylite.auth.GateResult
import com.example.s1keylite.auth.PairingRead
import com.example.s1keylite.auth.isValidChallengeOffset
import com.example.s1keylite.model.Protocol
import com.example.s1keylite.model.StatusFrame
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * GATT transport. All auth decisions live in [AuthGate]; this class maps them to ATT replies.
 * A command is a 17-byte write (opcode || HMAC tag over a nonce read from Challenge). The
 * reply carries the real result, and only a verified command reaches
 * [CommandCenter.runCommand], the same function the UI buttons use.
 */
class BleGattServerManager(
  private val context: Context,
  private val center: CommandCenter,
  private val gate: AuthGate,
) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
  private val adapter: BluetoothAdapter? = bluetoothManager?.adapter

  private var gattServer: BluetoothGattServer? = null
  private var advertiser: BluetoothLeAdvertiser? = null
  private var statusCharacteristic: BluetoothGattCharacteristic? = null

  private val devices = ConcurrentHashMap<String, BluetoothDevice>()
  private val subscribed = ConcurrentHashMap.newKeySet<String>()
  private val statusFrames = ConcurrentHashMap<String, ByteArray>()
  private val queues = ConcurrentHashMap<String, StatusQueue>()

  @Volatile private var running = false
  private var maintenanceJob: Job? = null
  private var advertiseRetry: Job? = null
  private var idleReadvertise: Job? = null
  private var backoffIndex = 0

  private var deadlineJob: Job? = null

  /** The callback of the latest start; stale callbacks are ignored through [tokens]. */
  @Volatile private var currentCallback: AdvertiseCallback? = null

  private val tokens =
    AdvertTokenTracker(
      onPairingAdvertConfirmed = { gate.onAdvertisingConfirmed() },
      onPairingAdvertFailed = { gate.endPairing() },
    )

  private val idlePolicy =
    IdleConnectionPolicy(
      scope = scope,
      delayFn = { delay(it) },
      isActive = { gate.isActive(it) },
      cancel = { addr -> devices[addr]?.let { cancel(it) } },
    )

  private fun buildAdvertiseCallback(token: Int, withManufacturerData: Boolean): AdvertiseCallback =
    object : AdvertiseCallback() {
      override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
        if (!tokens.onStartSuccess(token)) return
        backoffIndex = 0
        center.updateBle(advertising = true, clearBleError = true)
      }

      override fun onStartFailure(errorCode: Int) {
        val wasPairing = tokens.stateOf(token) == Protocol.ADVERT_PAIRING
        if (!tokens.onStartFailure(token)) return
        val reason =
          when (errorCode) {
            ADVERTISE_FAILED_DATA_TOO_LARGE -> "Advertise data too large"
            ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "Too many advertisers active"
            ADVERTISE_FAILED_ALREADY_STARTED -> "Already advertising"
            ADVERTISE_FAILED_INTERNAL_ERROR -> "Controller internal error"
            ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "BLE peripheral advertising unsupported"
            else -> "Advertise error code $errorCode"
          }
        if (wasPairing) {
          // endPairing() already ran in the tracker; the old key is untouched.
          center.updateBle(advertising = false, bleError = "Pairing unavailable: $reason")
          restartAdvertisingSoon()
          return
        }
        if (errorCode == ADVERTISE_FAILED_DATA_TOO_LARGE && withManufacturerData) {
          center.updateBle(advertising = false, bleError = reason)
          startAdvertising(withManufacturerData = false)
          return
        }
        center.updateBle(advertising = false, bleError = reason)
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
          if (devices.size >= MAX_CONNECTIONS) {
            cancel(device)
            return
          }
          idleReadvertise?.cancel()
          devices[address] = device
          statusFrames.remove(address)
          queues[address] =
            StatusQueue({ SystemClock.elapsedRealtime() }) { bytes -> notifyBytes(device, bytes) }
          idlePolicy.onConnect(address)
        } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
          idlePolicy.onDisconnect(address)
          gate.onDisconnect(address)
          devices.remove(address)
          subscribed.remove(address)
          statusFrames.remove(address)
          queues.remove(address)?.clear()
          // Advertising (timeout 0) keeps running across a normal disconnect. Restarting it
          // would rotate the random address and make the fob's stored address stale.
          when (restartAfterDisconnect(running, gate.isPairing(), devices.size)) {
            DisconnectRestart.SOON -> restartAdvertisingSoon()
            DisconnectRestart.IDLE_FALLBACK -> scheduleIdleReadvertise()
            DisconnectRestart.NONE -> Unit
          }
        }
        center.updateBle(connectedDevices = devices.size)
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
            Protocol.CHAR_STATUS_UUID -> statusFrames[device.address] ?: Protocol.IDLE
            Protocol.CHAR_CHALLENGE_UUID -> {
              if (!isValidChallengeOffset(offset)) {
                return respond(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
              }
              gate.onChallengeRead(device.address)
            }
            Protocol.CHAR_PAIRING_UUID ->
              when (val r = gate.onPairingRead(device.address)) {
                is PairingRead.Data -> r.bytes
                PairingRead.Denied ->
                  return respond(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, 0, null)
              }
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
        val address = device.address
        // The reply carries the real result, sent before the command runs.
        when (val result = gate.onCommandWrite(address, value)) {
          is GateResult.Rejected -> {
            reply(result.att)
            if (result.lockoutStarted) cancel(device)
          }
          is GateResult.Ok -> {
            reply(BluetoothGatt.GATT_SUCCESS)
            val op = result.run
            if (op != null) {
              center.scope.launch {
                val outcome = center.runCommand(op)
                onStatus(
                  address,
                  StatusFrame.done(outcome.code, op.wire, outcome.wakeBefore, outcome.wakeAfter, outcome.framesSent, outcome.framesPlanned),
                )
              }
            } else {
              // Pairing committed: the hint changed, so advertise the new state.
              restartAdvertisingSoon()
            }
          }
        }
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

  /** Stored per connection; notified if the client subscribed. */
  private fun onStatus(address: String, frame: StatusFrame) {
    if (!devices.containsKey(address)) return
    statusFrames[address] = frame.encode()
    if (subscribed.contains(address)) queues[address]?.enqueue(frame)
  }

  private fun scheduleIdleReadvertise() {
    idleReadvertise?.cancel()
    idleReadvertise =
      scope.launch {
        delay(IDLE_READVERTISE_MS)
        if (running && devices.isEmpty() && !gate.isPairing()) startAdvertising()
      }
  }

  private fun scheduleAdvertiseRetry() {
    if (!running) return
    idleReadvertise?.cancel()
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
    idleReadvertise?.cancel()
    advertiseRetry?.cancel()
    advertiseRetry =
      scope.launch {
        delay(300L)
        if (running) startAdvertising()
      }
  }

  /** Restarts the advert with whatever state the gate reports now. */
  fun restartAdvertising() {
    if (!running) return
    idleReadvertise?.cancel()
    advertiseRetry?.cancel()
    startAdvertising()
  }

  /** Arms the convenience coroutine that closes the window and fixes the advert at 30 s. */
  fun beginPairingWindow() {
    deadlineJob?.cancel()
    deadlineJob =
      scope.launch {
        delay(AuthGate.PAIRING_WINDOW_MS)
        gate.endPairing()
        restartAdvertising()
      }
  }

  /**
   * Reads the advert state and hint on every call. A fresh callback per start is tracked by
   * [tokens], so a late result from a superseded start cannot open or close the window.
   */
  @SuppressLint("MissingPermission")
  private fun startAdvertising(withManufacturerData: Boolean = true): Boolean {
    val bleAdvertiser = adapter?.bluetoothLeAdvertiser
    advertiser = bleAdvertiser
    val state = gate.advertState()
    if (bleAdvertiser == null) {
      if (state == Protocol.ADVERT_PAIRING) gate.endPairing()
      center.updateBle(advertising = false, bleError = "bluetoothLeAdvertiser is null")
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
    // The pairing filter on the fob needs the state byte, so pairing never drops it.
    val includeMfg = withManufacturerData || state == Protocol.ADVERT_PAIRING
    val payload = if (includeMfg) Protocol.buildAdvertPayload(state, gate.currentHint().takeIf { state == Protocol.ADVERT_NORMAL }) else null
    val data =
      AdvertiseData.Builder()
        .setIncludeDeviceName(false)
        .setIncludeTxPowerLevel(false)
        .addServiceUuid(ParcelUuid(Protocol.SERVICE_UUID))
        .apply { if (payload != null) addManufacturerData(Protocol.COMPANY_ID, payload) }
        .build()
    val scanResponse = AdvertiseData.Builder().setIncludeDeviceName(true).build()
    val token = tokens.newStart(state)
    val callback = buildAdvertiseCallback(token, includeMfg)
    val previous = currentCallback
    currentCallback = callback
    return try {
      if (previous != null) bleAdvertiser.stopAdvertising(previous)
      bleAdvertiser.startAdvertising(settings, data, scanResponse, callback)
      true
    } catch (e: Exception) {
      if (state == Protocol.ADVERT_PAIRING) gate.endPairing()
      center.updateBle(advertising = false, bleError = e.message ?: e::class.java.simpleName)
      scheduleAdvertiseRetry()
      false
    }
  }

  @SuppressLint("MissingPermission")
  fun start(): Boolean {
    if (running) return true
    val reason = notReadyReason(context)
    if (reason != null) {
      center.updateBle(advertising = false, bleError = reason)
      return false
    }
    try {
      val server = bluetoothManager?.openGattServer(context, gattCallback)
      if (server == null) {
        center.updateBle(advertising = false, bleError = "GATT server unavailable")
        return false
      }
      gattServer = server
      server.addService(buildService())
      running = true
      maintenanceJob = scope.launch { maintenanceLoop() }
      return startAdvertising()
    } catch (e: Exception) {
      center.updateBle(advertising = false, bleError = e.message ?: e::class.java.simpleName)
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
    val pairing =
      BluetoothGattCharacteristic(
        Protocol.CHAR_PAIRING_UUID,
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
    service.addCharacteristic(pairing)
    return service
  }

  /** Stall drop for notifications. */
  private suspend fun maintenanceLoop() {
    while (running) {
      delay(250L)
      queues.values.forEach { it.tick() }
    }
  }

  @SuppressLint("MissingPermission")
  fun stop() {
    running = false
    maintenanceJob?.cancel()
    advertiseRetry?.cancel()
    idleReadvertise?.cancel()
    deadlineJob?.cancel()
    idlePolicy.clear()
    gate.endPairing()
    tokens.invalidate()
    try {
      currentCallback?.let { advertiser?.stopAdvertising(it) }
    } catch (_: Exception) {
    }
    currentCallback = null
    try {
      gattServer?.close()
    } catch (_: Exception) {
    }
    devices.keys.toList().forEach { gate.onDisconnect(it) }
    devices.clear()
    subscribed.clear()
    statusFrames.clear()
    queues.values.forEach { it.clear() }
    queues.clear()
    gattServer = null
    advertiser = null
    statusCharacteristic = null
    center.updateBle(advertising = false, connectedDevices = 0, clearBleError = true)
  }

  fun release() {
    stop()
    scope.cancel()
  }

  companion object {
    const val MAX_CONNECTIONS = 4
    val BACKOFF_SECONDS = longArrayOf(1, 2, 4, 8, 16, 30)

    /** Null when ready to advertise, otherwise a short reason. */
    fun notReadyReason(context: Context): String? {
      val pm = context.packageManager
      if (!pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) return "BLE not available on this device"
      val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
      val enabled =
        try {
          adapter?.isEnabled == true
        } catch (_: SecurityException) {
          false
        }
      if (!enabled) return "Bluetooth is turned off"
      val advertiserOk =
        try {
          adapter?.bluetoothLeAdvertiser != null
        } catch (_: Exception) {
          false
        }
      if (!advertiserOk) return "BLE advertising unavailable on this ROM"
      return null
    }
  }
}
