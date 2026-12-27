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
 * Customer-facing vehicle telemetry summary.
 * Strictly honest: any BMS/CAN/VHAL/TPMS field not exposed by stock Android head-unit ADB stays null
 * so the UI renders "Awaiting BMS/CAN" / "Awaiting VHAL" / "Awaiting TPMS" instead of fabricated data.
 */
data class VehicleHealthSummary(
  val profileName: String = "Ola S1 Pro",
  val profileDetail: String = "MoveOS Head Unit",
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
  val frontPsi: Float? = null,
  val rearPsi: Float? = null,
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
  val totalSignalsCount: Int = 6,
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

    // 5. Tire pressure (when TPMS exposed)
    if (health.frontPsi != null || health.rearPsi != null) {
      signals++
      val badFront = health.frontPsi != null && (health.frontPsi < 27f || health.frontPsi > 35f)
      val badRear = health.rearPsi != null && (health.rearPsi < 30f || health.rearPsi > 39f)
      if (badFront || badRear) score -= 10
    }

    // 6. Core MoveOS daemon / gRPC / service readiness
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
      SafetyCheckItem("bms", "Battery & BMS", "Connect to read Battery HAL status", CheckStatus.AWAITING, "HAL / BMS"),
      SafetyCheckItem("cooling", "Thermal & Cooling", "Awaiting head-unit thermal zones", CheckStatus.AWAITING, "Sysfs"),
      SafetyCheckItem("motor", "Motor & MCU", "Awaiting VHAL / CAN drivetrain frames", CheckStatus.AWAITING, "BMS/CAN"),
      SafetyCheckItem("regen", "Regenerative Braking", "Awaiting VHAL regen telemetry", CheckStatus.AWAITING, "BMS/CAN"),
      SafetyCheckItem("sidestand", "Side-Stand Sensor", "Awaiting VHAL interlock state", CheckStatus.AWAITING, "VHAL"),
      SafetyCheckItem("brakes", "Brakes & CBS", "Awaiting mechanical/CBS check via CAN", CheckStatus.AWAITING, "VHAL"),
      SafetyCheckItem("lights", "Headlamp & Indicators", "Awaiting BCM lighting telemetry", CheckStatus.AWAITING, "VHAL"),
      SafetyCheckItem("tpms", "Tire Pressure (TPMS)", "Awaiting TPMS sensor frames", CheckStatus.AWAITING, "TPMS"),
      SafetyCheckItem("key", "Key & Immobilizer", "Connect to verify ADB & gRPC auth", CheckStatus.AWAITING, "gRPC/ADB"),
      SafetyCheckItem("comms", "Modem & Bluetooth", "Connect to inspect radio & BT SoC", CheckStatus.AWAITING, "Sysfs/Prop"),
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
  val motorStatus = when {
    snapshot.health.motorTempC != null -> if (snapshot.health.motorTempC < 75f) CheckStatus.PASS else CheckStatus.ATTENTION
    snapshot.services.any { it.name.contains("vehiclehal") && it.running } -> CheckStatus.AWAITING
    else -> CheckStatus.AWAITING
  }
  val tpmsStatus = when {
    snapshot.health.frontPsi != null && snapshot.health.rearPsi != null -> {
      val ok = snapshot.health.frontPsi in 27f..35f && snapshot.health.rearPsi in 30f..39f
      if (ok) CheckStatus.PASS else CheckStatus.ATTENTION
    }
    else -> CheckStatus.AWAITING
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
      "Battery & BMS",
      if (snapshot.battery.levelPct != null) "HAL: ${snapshot.battery.levelPct}% · ${snapshot.battery.health.ifBlank { "Unknown" }}" else "No HAL level reported",
      bmsStatus,
      "Battery HAL",
    ),
    SafetyCheckItem(
      "cooling",
      "Thermal & Cooling",
      if (maxTemp != null) "${snapshot.thermals.size} zones · Peak ${"%.1f".format(Locale.US, maxTemp)}°C" else "No thermal zones exposed",
      coolingStatus,
      "Sysfs Thermal",
    ),
    SafetyCheckItem(
      "motor",
      "Motor & MCU",
      if (snapshot.health.motorTempC != null) "Motor ${"%.1f".format(Locale.US, snapshot.health.motorTempC)}°C" else "Awaiting BMS/CAN frames",
      motorStatus,
      "BMS/CAN",
    ),
    SafetyCheckItem("regen", "Regenerative Braking", "Awaiting VHAL regen status", CheckStatus.AWAITING, "VHAL"),
    SafetyCheckItem("sidestand", "Side-Stand Sensor", "Awaiting VHAL interlock state", CheckStatus.AWAITING, "VHAL"),
    SafetyCheckItem("brakes", "Brakes & CBS", "Awaiting CBS sensor telemetry", CheckStatus.AWAITING, "VHAL"),
    SafetyCheckItem("lights", "Headlamp & Indicators", "Awaiting BCM light bus", CheckStatus.AWAITING, "VHAL"),
    SafetyCheckItem(
      "tpms",
      "Tire Pressure (TPMS)",
      if (snapshot.health.frontPsi != null && snapshot.health.rearPsi != null) {
        "F ${snapshot.health.frontPsi} PSI · R ${snapshot.health.rearPsi} PSI"
      } else {
        "Awaiting TPMS frames"
      },
      tpmsStatus,
      "TPMS",
    ),
    SafetyCheckItem(
      "key",
      "Key & Immobilizer",
      "gRPC 50005 ${if (snapshot.canGrpc.grpc50005Reachable) "OK" else "down"} · ADB 5555 ${if (snapshot.canGrpc.adb5555Reachable) "OK" else "closed"}",
      keyStatus,
      "gRPC/ADB",
    ),
    SafetyCheckItem(
      "comms",
      "Modem & Bluetooth",
      "BT ${if (btRunning) "running" else "stopped"} · Wi-Fi ${snapshot.networkBt.wifiIp.ifBlank { "no IP" }}",
      commsStatus,
      "HAL/Props",
    ),
  )
}

fun formatHealthReport(
  scooterIp: String?,
  snapshot: DiagnosticSnapshot?,
  checks: List<SafetyCheckItem>,
): String {
  val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
  val sb = StringBuilder()
  sb.appendLine("OLA KEY MANAGER - SCOOTER HEALTH REPORT")
  sb.appendLine("Generated: ${fmt.format(Date())}")
  sb.appendLine("Scooter IP: ${scooterIp ?: "Not connected"}")
  sb.appendLine("----------------------------------------")
  if (snapshot == null) {
    sb.appendLine("Status: No live diagnostic snapshot collected yet.")
    return sb.toString()
  }
  val score = snapshot.computeHealthScore(checks)
  sb.appendLine("Health Score: ${score.score?.toString() ?: "--"}/100 (${score.label.display}) [${score.liveSignalsCount}/${score.totalSignalsCount} live signals]")
  sb.appendLine()
  sb.appendLine("[DEVICE & MOVEOS]")
  sb.appendLine("Model: ${snapshot.device.model.ifBlank { "Unknown" }}")
  sb.appendLine("MoveOS / SW Version: ${snapshot.canGrpc.swVersion.ifBlank { snapshot.device.moveOsVersion.ifBlank { "Awaiting gRPC" } }}")
  sb.appendLine("Build ID: ${snapshot.device.buildId.ifBlank { "Unknown" }}")
  sb.appendLine("Android / API: ${snapshot.device.androidVersion.ifBlank { "?" }} (API ${snapshot.device.apiLevel.ifBlank { "?" }})")
  sb.appendLine("Scooter Mode: ${snapshot.device.scooterMode.ifBlank { "Unknown" }} | Root UID: ${snapshot.device.rootUid.ifBlank { "?" }}")
  sb.appendLine("Kernel: ${snapshot.device.kernel.ifBlank { "Unknown" }}")
  sb.appendLine("Uptime: ${snapshot.device.uptime.ifBlank { "Unknown" }}")
  sb.appendLine("SELinux: ${snapshot.device.selinux.ifBlank { "Unknown" }}")
  sb.appendLine()
  sb.appendLine("[BATTERY HAL]")
  sb.appendLine("Charge: ${snapshot.battery.levelPct?.let { "$it%" } ?: "Awaiting HAL"}")
  sb.appendLine("Voltage: ${snapshot.battery.voltageMv?.let { "${"%.2f".format(Locale.US, it / 1000f)} V ($it mV)" } ?: "Awaiting HAL"}")
  sb.appendLine("Temperature: ${snapshot.battery.tempC?.let { "${"%.1f".format(Locale.US, it)} C" } ?: "Awaiting HAL"}")
  sb.appendLine("Health: ${snapshot.battery.health.ifBlank { "Awaiting HAL" }} | Status: ${snapshot.battery.status.ifBlank { "Awaiting HAL" }}")
  sb.appendLine("BMS Cycles: ${snapshot.health.cycleCount?.toString() ?: "Awaiting BMS/CAN"}")
  sb.appendLine("BMS SoH: ${snapshot.health.sohPercent?.let { "$it%" } ?: "Awaiting BMS/CAN"}")
  sb.appendLine("Cell Delta: ${snapshot.health.cellDeltaMv?.let { "$it mV" } ?: "Awaiting BMS/CAN"}")
  sb.appendLine()
  sb.appendLine("[THERMAL ZONES (${snapshot.thermals.size})]")
  if (snapshot.thermals.isEmpty()) {
    sb.appendLine("None exposed")
  } else {
    snapshot.thermals.forEach { sb.appendLine("- ${it.type.ifBlank { it.name }} (${it.name}): ${"%.1f".format(Locale.US, it.tempC)} C") }
  }
  sb.appendLine()
  sb.appendLine("[CAN & HEAD UNIT]")
  sb.appendLine("gRPC 50005: ${if (snapshot.canGrpc.grpc50005Reachable) "Reachable" else "Unreachable"}")
  sb.appendLine("ADB 5555: ${if (snapshot.canGrpc.adb5555Reachable) "Reachable" else "Closed"}")
  sb.appendLine("vcan0: ${if (snapshot.canGrpc.vcan0Up) "UP" else "DOWN"} (${snapshot.canGrpc.vcan0Flags.ifBlank { "n/a" }})")
  sb.appendLine("cansend: ${snapshot.canGrpc.cansendPath.ifBlank { "Not found" }}")
  sb.appendLine()
  sb.appendLine("[SAFETY SELF-CHECK]")
  checks.forEach { c ->
    sb.appendLine("- [${c.status.name}] ${c.systemName}: ${c.detail} (${c.sourceLabel})")
  }
  return sb.toString()
}
