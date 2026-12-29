package com.example.s1installer.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class RideMode(val label: String, val rangeFactor: Float, val maxSpeedLabel: String) {
  ECO("Eco", 1.24f, "45 km/h"),
  NORMAL("Normal", 1.0f, "90 km/h"),
  SPORT("Sport", 0.84f, "105 km/h"),
  HYPER("Hyper", 0.72f, "120 km/h"),
}

enum class CheckStatus { PASS, ATTENTION, ALERT, AWAITING, RUNNING }

enum class HealthLabel(val display: String) {
  EXCELLENT("Excellent"),
  GOOD("Good"),
  CHECK_SOON("Check soon"),
  ATTENTION("Attention needed"),
  OFFLINE("Offline"),
}

data class DeviceInfo(
  val model: String = "",
  val androidVersion: String = "",
  val apiLevel: String = "",
  val buildId: String = "",
  val moveOsVersion: String = "",
  val quectelModem: String = "",
  val kernel: String = "",
  val uptime: String = "",
  val selinux: String = "",
  val certificateStatus: String = "",
  val vacationMode: String = "",
  val displayResolution: String = "",
  val scooterMode: String = "",
  val rootUid: String = "",
)

data class RamInfo(
  val totalMb: Int,
  val usedMb: Int,
  val freeMb: Int,
  val cachedMb: Int = 0,
  val buffersMb: Int = 0,
)

data class StoragePartition(
  val filesystem: String,
  val size: String,
  val used: String,
  val available: String,
  val usePercent: Int,
  val mountPoint: String,
)

data class ThermalZone(
  val name: String,
  val type: String,
  val tempC: Float,
)

data class NetworkBluetoothInfo(
  val wifiState: String = "",
  val wifiIp: String = "",
  val ssid: String = "",
  val ccmStatus: String = "",
  val btEnabled: Boolean? = null,
  val btSoc: String = "",
  val btAddress: String = "",
  val cellularState: String = "",
)

data class CanGrpcInfo(
  val grpc50005Reachable: Boolean = false,
  val adb5555Reachable: Boolean = false,
  val swVersion: String = "",
  val vcan0Flags: String = "",
  val vcan0Up: Boolean = false,
  val cansendPath: String = "",
  val scooterMode: String = "",
)

data class CanProbeResult(
  val active: Boolean = false,
  val source: String = "",
  val frameCount: Int = 0,
  val durationMs: Long = 0L,
  val seenBatteryIds: List<String> = emptyList(),
  val statusMessage: String = "Not checked yet",
)

data class ServiceStatus(
  val name: String,
  val running: Boolean,
  val pid: String = "",
  val category: String = "System",
)

enum class PropertyGroup(val label: String) {
  ALL("All"),
  OLA("Ola"),
  BLUETOOTH("Bluetooth"),
  BUILD("Build"),
  SERVICES("Services"),
}

data class PropertyEntry(
  val key: String,
  val value: String,
  val group: PropertyGroup,
)

data class BatteryHalInfo(
  val levelPct: Int? = null,
  val voltageMv: Int? = null,
  val tempC: Float? = null,
  val status: String = "",
  val health: String = "",
  val plugged: String = "",
  val technology: String = "",
  val scale: Int = 100,
)

data class CellGroupVoltage(val index: Int, val voltageMv: Int)

data class SohHistoryPoint(val monthLabel: String, val sohPct: Float, val cycles: Int?)

data class RideModeMix(
  val ecoPct: Float,
  val normalPct: Float,
  val sportPct: Float,
  val hyperPct: Float,
)

data class LastChargeSession(
  val startPct: Int,
  val endPct: Int,
  val energyAddedKwh: Float,
  val durationMin: Int,
  val chargerLabel: String,
  val dateLabel: String,
)

data class SafetyCheckItem(
  val id: String,
  val systemName: String,
  val detail: String,
  val status: CheckStatus,
  val sourceLabel: String,
)

/**
 * Rider-facing scooter health summary.
 * Only displays real readings available from the connected scooter;
 * unavailable values remain null so the UI never shows made-up numbers.
 */
data class VehicleHealthSummary(
  val profileName: String = "Ola S1 Pro",
  val profileDetail: String = "Scooter Display",
  val sohPercent: Float? = null,
  val cycleCount: Int? = null,
  val ratedCycles: Int = 1000,
  val usableCapacityKwh: Float? = null,
  val packVoltageV: Float? = null,
  val batteryTempC: Float? = null,
  val motorTempC: Float? = null,
  val mcuTempC: Float? = null,
  val obcTempC: Float? = null,
  val ambientTempC: Float? = null,
  val cpuTempC: Float? = null,
  val modemTempC: Float? = null,
  val cellVoltagesMv: List<CellGroupVoltage> = emptyList(),
  val cellDeltaMv: Int? = null,
  val odometerKm: Int? = null,
  val tripAKm: Float? = null,
  val baseRangeNormalKm: Int? = null,
  val nextServiceKm: Int? = null,
  val serviceIntervalKm: Int = 10000,
  val activeFaultCount: Int? = null,
  val frontTreadPct: Int? = null,
  val rearTreadPct: Int? = null,
  val brakePadPct: Int? = null,
  val peakPowerKw: Float? = null,
  val torqueNm: Int? = null,
  val regenAvgPct: Float? = null,
  val fuelSavedInr: Int? = null,
  val co2AvoidedKg: Float? = null,
  val regenRecoveredKwh: Float? = null,
  val avgEfficiencyWhKm: Float? = null,
  val topSpeedKmh: Int? = null,
  val rideModeMix: RideModeMix? = null,
  val sohHistory: List<SohHistoryPoint> = emptyList(),
  val lastChargeSession: LastChargeSession? = null,
  val warrantyStatus: String? = null,
) {
  fun estimatedRangeKm(mode: RideMode): Int? =
    baseRangeNormalKm?.let { (it * mode.rangeFactor).toInt() }
}

data class HealthScoreResult(
  val score: Int?,
  val label: HealthLabel,
  val liveSignalsCount: Int,
  val totalSignalsCount: Int = 5,
)

data class DiagnosticSnapshot(
  val timestampMs: Long = System.currentTimeMillis(),
  val device: DeviceInfo = DeviceInfo(),
  val ram: RamInfo? = null,
  val storage: List<StoragePartition> = emptyList(),
  val rawStorageText: String = "",
  val thermals: List<ThermalZone> = emptyList(),
  val networkBt: NetworkBluetoothInfo = NetworkBluetoothInfo(),
  val canGrpc: CanGrpcInfo = CanGrpcInfo(),
  val canProbe: CanProbeResult = CanProbeResult(),
  val services: List<ServiceStatus> = emptyList(),
  val properties: List<PropertyEntry> = emptyList(),
  val battery: BatteryHalInfo = BatteryHalInfo(),
  val health: VehicleHealthSummary = VehicleHealthSummary(),
) {
  fun computeHealthScore(checks: List<SafetyCheckItem> = emptyList()): HealthScoreResult {
    var score = 100
    var signals = 0

    // 1. Live Battery HAL health
    val bHealth = battery.health.lowercase(Locale.US)
    if (bHealth.isNotBlank()) {
      signals++
      when {
        bHealth.contains("good") -> Unit
        bHealth.contains("warm") || bHealth.contains("overheat") -> score -= 18
        bHealth.contains("over voltage") || bHealth.contains("cold") -> score -= 12
        bHealth.contains("dead") || bHealth.contains("fail") -> score -= 35
      }
    }

    // 2. BMS SoH (when exposed)
    health.sohPercent?.let { soh ->
      signals++
      when {
        soh < 75f -> score -= 28
        soh < 85f -> score -= 14
        soh < 92f -> score -= 6
      }
    }

    // 3. Cell balance delta (when exposed)
    health.cellDeltaMv?.let { delta ->
      signals++
      when {
        delta > 80 -> score -= 20
        delta > 40 -> score -= 8
      }
    }

    // 4. Thermal zones (board / battery / motor / MCU)
    val highestTemp = listOfNotNull(
      health.motorTempC,
      health.mcuTempC,
      health.batteryTempC ?: battery.tempC,
      health.cpuTempC,
      thermals.maxOfOrNull { it.tempC },
    ).maxOrNull()
    if (highestTemp != null) {
      signals++
      when {
        highestTemp >= 85f -> score -= 22
        highestTemp >= 65f -> score -= 10
        highestTemp >= 52f -> score -= 4
      }
    }

    // 5. Core scooter connection & system readiness
    if (canGrpc.grpc50005Reachable || services.isNotEmpty()) {
      signals++
      if (!canGrpc.grpc50005Reachable) score -= 15
      val criticalDown = services.count {
        !it.running && (it.name.contains("diagnostics_server") || it.name.contains("vehiclehal") || it.name.contains("health-hal"))
      }
      score -= (criticalDown * 8)
    }

    // Deduct active faults & failed checks
    health.activeFaultCount?.let { if (it > 0) score -= (it * 8).coerceAtMost(24) }
    val alertChecks = checks.count { it.status == CheckStatus.ALERT }
    val attentionChecks = checks.count { it.status == CheckStatus.ATTENTION }
    score -= (alertChecks * 10 + attentionChecks * 4)

    if (signals == 0) {
      return HealthScoreResult(null, HealthLabel.OFFLINE, 0)
    }
    val clamped = score.coerceIn(0, 100)
    val label = when {
      clamped >= 90 -> HealthLabel.EXCELLENT
      clamped >= 75 -> HealthLabel.GOOD
      clamped >= 55 -> HealthLabel.CHECK_SOON
      else -> HealthLabel.ATTENTION
    }
    return HealthScoreResult(clamped, label, signals)
  }
}

fun buildDefaultSafetyChecks(snapshot: DiagnosticSnapshot?): List<SafetyCheckItem> {
  if (snapshot == null) {
    return listOf(
      SafetyCheckItem("bms", "Battery Status", "Connect scooter to check charge & health", CheckStatus.AWAITING, "Battery"),
      SafetyCheckItem("cooling", "Temperatures", "Connect scooter to check sensors", CheckStatus.AWAITING, "Thermal"),
      SafetyCheckItem("storage", "Memory & Storage", "Connect scooter to check free space", CheckStatus.AWAITING, "System"),
      SafetyCheckItem("can", "Live CAN Check", "Connect scooter to check live activity", CheckStatus.AWAITING, "CAN"),
      SafetyCheckItem("key", "Scooter Connection", "Connect scooter to verify link", CheckStatus.AWAITING, "Link"),
      SafetyCheckItem("comms", "Bluetooth & Wi-Fi", "Connect scooter to check wireless", CheckStatus.AWAITING, "Wireless"),
    )
  }

  val bmsStatus = when {
    snapshot.battery.health.equals("Good", ignoreCase = true) -> CheckStatus.PASS
    snapshot.battery.levelPct != null -> CheckStatus.ATTENTION
    else -> CheckStatus.AWAITING
  }
  val maxTemp = snapshot.thermals.maxOfOrNull { it.tempC } ?: snapshot.battery.tempC
  val coolingStatus = when {
    maxTemp == null -> CheckStatus.AWAITING
    maxTemp < 55f -> CheckStatus.PASS
    maxTemp < 75f -> CheckStatus.ATTENTION
    else -> CheckStatus.ALERT
  }
  val dataPartition = snapshot.storage.firstOrNull { it.mountPoint == "/data" } ?: snapshot.storage.firstOrNull()
  val ram = snapshot.ram
  val storageStatus = when {
    ram == null && dataPartition == null -> CheckStatus.AWAITING
    (dataPartition != null && dataPartition.usePercent >= 90) || (ram != null && ram.totalMb > 0 && ram.freeMb * 100 / ram.totalMb < 8) -> CheckStatus.ATTENTION
    else -> CheckStatus.PASS
  }
  val storageDetail = buildList {
    if (ram != null && ram.totalMb > 0) add("RAM ${ram.freeMb} MB free of ${ram.totalMb} MB")
    if (dataPartition != null) add("Storage ${dataPartition.available} free (${dataPartition.usePercent}% used)")
  }.joinToString(" · ").ifBlank { "Not available yet" }

  val canStatus = when {
    snapshot.canProbe.active -> CheckStatus.PASS
    snapshot.canGrpc.vcan0Up || snapshot.canGrpc.grpc50005Reachable -> CheckStatus.ATTENTION
    else -> CheckStatus.AWAITING
  }
  val canDetail = when {
    snapshot.canProbe.active && snapshot.canProbe.seenBatteryIds.isNotEmpty() ->
      "${snapshot.canProbe.frameCount} frames seen (${snapshot.canProbe.seenBatteryIds.size} battery IDs)"
    snapshot.canProbe.active ->
      "${snapshot.canProbe.frameCount} frames seen (no battery IDs matched)"
    snapshot.canProbe.statusMessage.isNotBlank() -> snapshot.canProbe.statusMessage
    else -> "No live frames received"
  }

  val keyStatus = when {
    snapshot.canGrpc.grpc50005Reachable && snapshot.canGrpc.adb5555Reachable -> CheckStatus.PASS
    snapshot.canGrpc.grpc50005Reachable -> CheckStatus.ATTENTION
    else -> CheckStatus.ALERT
  }
  val btRunning = snapshot.services.any { it.name.contains("bluetooth") && it.running }
  val commsStatus = when {
    btRunning && snapshot.networkBt.wifiIp.isNotBlank() -> CheckStatus.PASS
    btRunning || snapshot.networkBt.wifiIp.isNotBlank() -> CheckStatus.ATTENTION
    else -> CheckStatus.AWAITING
  }

  return listOf(
    SafetyCheckItem(
      "bms",
      "Battery Status",
      if (snapshot.battery.levelPct != null) {
        val h = snapshot.battery.health.ifBlank { "Status unknown" }
        val v = snapshot.battery.voltageMv?.let { " · ${"%.2f".format(Locale.US, it / 1000f)} V" }.orEmpty()
        "${snapshot.battery.levelPct}% · $h$v"
      } else {
        "Not available yet"
      },
      bmsStatus,
      "Battery",
    ),
    SafetyCheckItem(
      "cooling",
      "Temperatures",
      if (maxTemp != null) "${snapshot.thermals.size} sensors · Highest ${"%.1f".format(Locale.US, maxTemp)}°C" else "Not available yet",
      coolingStatus,
      "Thermal",
    ),
    SafetyCheckItem(
      "storage",
      "Memory & Storage",
      storageDetail,
      storageStatus,
      "System",
    ),
    SafetyCheckItem(
      "can",
      "Live CAN Check",
      canDetail,
      canStatus,
      "CAN",
    ),
    SafetyCheckItem(
      "key",
      "Scooter Connection",
      when {
        snapshot.canGrpc.grpc50005Reachable && snapshot.canGrpc.adb5555Reachable -> "Connected and ready"
        snapshot.canGrpc.grpc50005Reachable -> "Connected (limited access)"
        else -> "Scooter connection lost"
      },
      keyStatus,
      "Link",
    ),
    SafetyCheckItem(
      "comms",
      "Bluetooth & Wi-Fi",
      "Bluetooth ${if (btRunning) "on" else "off"} · Wi-Fi ${if (snapshot.networkBt.wifiIp.isNotBlank()) "connected" else "off"}",
      commsStatus,
      "Wireless",
    ),
  )
}

fun formatHealthReport(
  scooterIp: String?,
  snapshot: DiagnosticSnapshot?,
  checks: List<SafetyCheckItem>,
): String {
  val fmt = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US)
  val sb = StringBuilder()
  sb.appendLine("OLA SCOOTER HEALTH REPORT")
  sb.appendLine("Generated: ${fmt.format(Date())}")
  sb.appendLine("Status: ${if (scooterIp != null) "Connected" else "Not connected"}")
  sb.appendLine("========================================")
  if (snapshot == null) {
    sb.appendLine()
    sb.appendLine("No live scooter report yet.")
    sb.appendLine("Connect your scooter over your phone hotspot and tap Refresh in Health.")
    return sb.toString()
  }
  val score = snapshot.computeHealthScore(checks)
  val passCount = checks.count { it.status == CheckStatus.PASS }
  sb.appendLine("Overall Health: ${score.label.display}${score.score?.let { " ($it/100)" } ?: ""}")
  sb.appendLine("Checks Passing: $passCount of ${checks.size}")
  sb.appendLine()
  sb.appendLine("SCOOTER INFO")
  sb.appendLine("• Model: ${snapshot.device.model.ifBlank { "Ola S1" }}")
  sb.appendLine("• Software: ${snapshot.canGrpc.swVersion.ifBlank { snapshot.device.moveOsVersion.ifBlank { "Not reported" } }}")
  sb.appendLine("• Android: ${snapshot.device.androidVersion.ifBlank { "Unknown" }}")
  sb.appendLine("• Uptime: ${snapshot.device.uptime.ifBlank { "Unknown" }}")
  sb.appendLine()
  sb.appendLine("BATTERY")
  sb.appendLine("• Charge: ${snapshot.battery.levelPct?.let { "$it%" } ?: "Not reported"}")
  sb.appendLine("• Health: ${snapshot.battery.health.ifBlank { "Not reported" }}")
  sb.appendLine("• Voltage: ${snapshot.battery.voltageMv?.let { "${"%.2f".format(Locale.US, it / 1000f)} V" } ?: "Not reported"}")
  sb.appendLine("• Temperature: ${snapshot.battery.tempC?.let { "${"%.1f".format(Locale.US, it)}°C" } ?: "Not reported"}")
  sb.appendLine("• Charging State: ${snapshot.battery.status.ifBlank { "Not reported" }}")
  sb.appendLine()
  sb.appendLine("LIVE CAN CHECK")
  if (snapshot.canProbe.active) {
    sb.appendLine("• Activity: Active (${snapshot.canProbe.frameCount} frames received)")
    if (snapshot.canProbe.seenBatteryIds.isNotEmpty()) {
      sb.appendLine("• Battery IDs Seen: ${snapshot.canProbe.seenBatteryIds.joinToString(", ")}")
    }
    sb.appendLine("• Note: Detailed cell-by-cell battery decoding is not available yet.")
  } else {
    sb.appendLine("• Activity: ${snapshot.canProbe.statusMessage.ifBlank { "No live frames received" }}")
  }
  sb.appendLine()
  sb.appendLine("TEMPERATURES (${snapshot.thermals.size} sensors)")
  if (snapshot.thermals.isEmpty()) {
    sb.appendLine("• No extra temperature sensors reported.")
  } else {
    snapshot.thermals.take(8).forEach {
      sb.appendLine("• ${it.type.ifBlank { it.name }}: ${"%.1f".format(Locale.US, it.tempC)}°C")
    }
  }
  sb.appendLine()
  sb.appendLine("MEMORY & STORAGE")
  sb.appendLine("• Memory: ${snapshot.ram?.let { "${it.freeMb} MB free / ${it.totalMb} MB total" } ?: "Not reported"}")
  val mainStorage = snapshot.storage.firstOrNull { it.mountPoint == "/data" } ?: snapshot.storage.firstOrNull()
  sb.appendLine("• Storage: ${mainStorage?.let { "${it.available} free of ${it.size} (${it.usePercent}% used)" } ?: "Not reported"}")
  sb.appendLine()
  sb.appendLine("WIRELESS & CHECKS")
  sb.appendLine("• Wi-Fi: ${if (snapshot.networkBt.wifiIp.isNotBlank()) "Connected" else "Not connected"}")
  sb.appendLine("• Bluetooth: ${when (snapshot.networkBt.btEnabled) { true -> "On"; false -> "Off"; null -> "Unknown" }}")
  checks.forEach { c ->
    val tag = when (c.status) {
      CheckStatus.PASS -> "Good"
      CheckStatus.ATTENTION -> "Check"
      CheckStatus.ALERT -> "Issue"
      else -> "Pending"
    }
    sb.appendLine("• [$tag] ${c.systemName}: ${c.detail}")
  }
  sb.appendLine()
  sb.appendLine("NOT AVAILABLE FROM SCOOTER YET")
  sb.appendLine("Cell-by-cell voltages, charge cycle count, pack health %, motor temp, brakes, side stand, and lights are not currently shared by this scooter.")
  return sb.toString().trimEnd()
}
