package com.example.s1installer.adb

import android.util.Base64
import com.example.s1installer.grpc.GrpcWire
import com.example.s1installer.model.BatteryHalInfo
import com.example.s1installer.model.CanGrpcInfo
import com.example.s1installer.model.CanProbeResult
import com.example.s1installer.model.DeviceInfo
import com.example.s1installer.model.DiagnosticSnapshot
import com.example.s1installer.model.NetworkBluetoothInfo
import com.example.s1installer.model.PropertyEntry
import com.example.s1installer.model.PropertyGroup
import com.example.s1installer.model.RamInfo
import com.example.s1installer.model.RawPackageEntry
import com.example.s1installer.model.ServiceStatus
import com.example.s1installer.model.StoragePartition
import com.example.s1installer.model.ThermalZone
import com.example.s1installer.model.VehicleHealthSummary
import dadb.Dadb
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed class ScanResult {
  data class Ok(val entries: List<RawPackageEntry>, val rawBytes: Int = 0) : ScanResult()
  data class Failed(val reason: String) : ScanResult()
}

/** Pure parser for `pm list packages -3 -f` output: `package:/path/base.apk=com.example.pkg`. */
fun parsePackageLines(out: String): List<RawPackageEntry> =
  out.lineSequence().mapNotNull { raw ->
    val line = raw.trim()
    val eq = line.lastIndexOf('=')
    if (!line.startsWith("package:") || eq < 0) {
      null
    } else {
      RawPackageEntry(packageName = line.substring(eq + 1).trim(), apkPath = line.substring(8, eq))
    }
  }.toList()

private val CANDUMP_LINE_REGEX = Regex("""\b([0-9A-Fa-f]{3})\s+\[[0-8]]""")

/**
 * Pure parser for `candump` text lines such as `vcan0  120   [8]  01 02 03 04 05 06 07 08`.
 * Returns `(totalFrameCount, matchedBatteryCanIds)`.
 */
fun parseCandumpOutput(out: String): Pair<Int, List<String>> {
  var frames = 0
  val seenBatteryIds = LinkedHashSet<Int>()
  out.lineSequence().forEach { raw ->
    val match = CANDUMP_LINE_REGEX.find(raw.trim()) ?: return@forEach
    frames++
    val id = match.groupValues[1].toIntOrNull(16) ?: return@forEach
    if (id in GrpcWire.BATTERY_CAN_IDS) seenBatteryIds.add(id)
  }
  return frames to seenBatteryIds.sorted().map { "0x%03X".format(it) }
}

/**
 * Push-pubkey + bind-mount + dadb-connect + install + live diagnostics client against the scooter's
 * gRPC diagnostics daemon (port 50005) and ADB daemon (port 5555).
 */
class ScooterAdbClient(private val keyStore: AdbKeyStore) {
  private var host: String? = null

  /** Sanity-checks the daemon at [ip] with `id -u`. Throws on failure. */
  suspend fun connect(ip: String): Unit = withContext(Dispatchers.IO) {
    host = ip
    val (status, out) = executeRaw("id -u", 6_000)
    if (status !in 0..1 && out.isEmpty()) {
      throw IOException("No answer from scooter daemon at $ip")
    }
  }

  /** Pushes [pubKeyContent] and bind-mounts it over the scooter's ADB key file (RAM only). */
  suspend fun unlockAdb(pubKeyContent: String): Boolean = withContext(Dispatchers.IO) {
    val keyBytes = pubKeyContent.trim().plus("\n").toByteArray(StandardCharsets.UTF_8)
    push(keyBytes, "/data/local/tmp/adb_keys_mine")
    shell("chmod 644 /data/local/tmp/adb_keys_mine")
    shell("setprop persist.ola.security.scootermode serv")

    val bindScript = """#!/system/bin/sh
if [ -f /data/misc/adb/adbkeymoveos3_pub_prod ]; then
    T=/data/misc/adb/adbkeymoveos3_pub_prod
elif [ -f /data/misc/adb/adb_keys ]; then
    T=/data/misc/adb/adb_keys
else
    T=/adbkeymoveos3_pub_prod
fi
mount | grep -q " ${'$'}T " && umount "${'$'}T"
mount --bind /data/local/tmp/adb_keys_mine "${'$'}T" || exit 1
echo "bound ${'$'}T"
""".trimIndent()

    push(bindScript.toByteArray(StandardCharsets.UTF_8), "/data/local/tmp/bind_key.sh")
    shell("chmod 755 /data/local/tmp/bind_key.sh")
    val (status, out) = shell("sh /data/local/tmp/bind_key.sh", 20_000)
    status in 0..1 && out.contains("bound")
  }

  /** Opens an ADB connection to [ip]:5555 and runs `adb install -r` for [apkFile]. */
  suspend fun installApk(ip: String, apkFile: File): String = withContext(Dispatchers.IO) {
    val (keyPair, _) = keyStore.getOrCreate()
    Dadb.create(ip, 5555, keyPair).use { dadb ->
      dadb.install(apkFile)
    }
    "Success"
  }

  /** Creates/loads the pairing key strictly on IO and unlocks the scooter link. */
  suspend fun unlockAdbWithStoredKey(): Boolean = withContext(Dispatchers.IO) {
    unlockAdb(keyStore.getOrCreate().second)
  }

  /** Loads the public key text strictly on IO. */
  suspend fun publicKeyAsync(): String = withContext(Dispatchers.IO) {
    keyStore.getOrCreate().second
  }

  fun publicKey(): String = keyStore.getOrCreate().second

  /** Third-party package scan. A failed scan is a distinct result, never an empty list. */
  fun listThirdPartyPackages(): ScanResult {
    val (status, out) = try {
      shell("pm list packages -3 -f")
    } catch (e: IOException) {
      return ScanResult.Failed(e.message ?: "io")
    } catch (e: IllegalStateException) {
      return ScanResult.Failed(e.message ?: "not connected")
    }
    if (status !in 0..1) return ScanResult.Failed("status=$status")
    return ScanResult.Ok(parsePackageLines(out), out.length)
  }

  /** Best-effort label from `dumpsys package`; null when absent or on any failure. */
  fun resolveLabel(pkg: String): String? = try {
    val (status, out) = shell("dumpsys package $pkg | grep -m1 -E \"^\\s*nonLocalizedLabel=\"")
    if (status !in 0..1) {
      null
    } else {
      out.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("nonLocalizedLabel=") }
        ?.removePrefix("nonLocalizedLabel=")?.trim()
        ?.takeIf { it.isNotEmpty() && it != "null" }
    }
  } catch (_: Exception) {
    null
  }

  fun fetchVersionCode(pkg: String): Long? = try {
    val (status, out) = shell("dumpsys package $pkg | grep versionCode")
    if (status !in 0..1) null else Regex("versionCode=(\\d+)").find(out)?.groupValues?.get(1)?.toLongOrNull()
  } catch (_: Exception) {
    null
  }

  /** Launches [packageName] on the scooter; explicit activity when known, otherwise via `monkey`. */
  fun launchPackage(packageName: String, activityClass: String? = null): Boolean {
    val cmd = if (activityClass != null) {
      "am start -n $packageName/$activityClass"
    } else {
      "monkey -p $packageName -c android.intent.category.LAUNCHER 1"
    }
    val (status, out) = shell(cmd)
    return status in 0..1 && !out.contains("No activities found") && !out.contains("monkey aborted")
  }

  fun forceStopPackage(packageName: String): Boolean {
    val (status, _) = shell("am force-stop $packageName")
    return status in 0..1
  }

  fun clearAppData(packageName: String): Boolean {
    val (status, out) = shell("pm clear $packageName")
    return status in 0..1 && out.contains("Success", ignoreCase = true)
  }

  fun grantOverlayPermissions(packageName: String): Boolean {
    val (s1, _) = shell("appops set $packageName SYSTEM_ALERT_WINDOW allow")
    val (s2, _) = shell("appops set $packageName WRITE_SETTINGS allow")
    return s1 in 0..1 || s2 in 0..1
  }

  fun grantHeadUnitPermissions(packageName: String): Boolean {
    val perms = listOf(
      "android.permission.ACCESS_FINE_LOCATION",
      "android.permission.ACCESS_COARSE_LOCATION",
      "android.permission.RECORD_AUDIO",
      "android.permission.BLUETOOTH",
      "android.permission.BLUETOOTH_ADMIN",
    )
    var anyOk = false
    perms.forEach { perm ->
      val (s, _) = shell("pm grant $packageName $perm")
      if (s in 0..1) anyOk = true
    }
    return anyOk
  }

  fun uninstallPackage(packageName: String): Boolean {
    val (status, out) = shell("pm uninstall $packageName")
    return status in 0..1 && out.contains("Success") && !out.contains("Failure")
  }

  /** Returns the scooter's own screen to the Ola dashboard (same sequence as S1Mods' openDashboardHome). */
  fun goHome(): Boolean {
    val (status, _) = shell("am start -n com.olaelectric.hmiclient/.MainActivity")
    shell("input keyevent 3", 10_000)
    return status in 0..1
  }

  fun setScooterModeServ(): Boolean {
    val (status, _) = shell("setprop persist.ola.security.scootermode serv")
    return status in 0..1
  }

  fun rebootDashboard(): Boolean {
    return try {
      val (status, _) = shell("reboot", 6_000)
      status in 0..1
    } catch (_: IOException) {
      // Connection drops immediately as reboot triggers.
      true
    }
  }

  fun getSwVersion(): String {
    val ip = host ?: return ""
    return try {
      Socket().use { socket ->
        socket.connect(InetSocketAddress(ip, GrpcWire.PORT), 2_500)
        socket.soTimeout = 4_000
        GrpcWire.getSwVersionOverSocket(socket)
      }
    } catch (_: Exception) {
      ""
    }
  }

  fun takeScreenshotPng(): ByteArray? {
    return try {
      val (status, out) = shell("screencap -p | base64 -w 0", 25_000)
      if (status !in 0..1 || out.isBlank()) return null
      val cleaned = out.replace("\\s".toRegex(), "")
      Base64.decode(cleaned, Base64.DEFAULT)
    } catch (_: Exception) {
      null
    }
  }

  fun fetchDeviceInfo(): DeviceInfo {
    val propsOut = safeShell("getprop")
    val propsMap = parseRawProps(propsOut)
    val kernel = safeShell("uname -r")
    val uptimeRaw = safeShell("uptime -p").ifBlank { safeShell("cat /proc/uptime") }
    val selinux = safeShell("getenforce")
    val wmSize = safeShell("wm size").replace("Physical size:", "").trim()
    val rootUid = safeShell("id -u")
    val moveOs = propsMap["ro.ola.moveos.version"]
      ?: propsMap["persist.ola.moveos.version"]
      ?: propsMap["ro.ola.software.version"]
      ?: propsMap["ro.build.display.id"]
      ?: ""
    val modem = propsMap["gsm.version.baseband"]
      ?: propsMap["ro.ola.modem.version"]
      ?: propsMap["ril.sw.ver"]
      ?: ""
    val cert = propsMap["persist.ola.security.certstatus"]
      ?: propsMap["ro.ola.cert.status"]
      ?: ""
    val vacation = propsMap["persist.ola.vacation.mode"]
      ?: propsMap["persist.ola.vcm.mode"]
      ?: ""
    return DeviceInfo(
      model = propsMap["ro.product.model"].orEmpty(),
      androidVersion = propsMap["ro.build.version.release"].orEmpty(),
      apiLevel = propsMap["ro.build.version.sdk"].orEmpty(),
      buildId = propsMap["ro.build.display.id"].orEmpty(),
      moveOsVersion = moveOs,
      quectelModem = modem,
      kernel = kernel,
      uptime = formatUptime(uptimeRaw),
      selinux = selinux,
      certificateStatus = cert,
      vacationMode = vacation,
      displayResolution = wmSize,
      scooterMode = propsMap["persist.ola.security.scootermode"].orEmpty(),
      rootUid = rootUid,
    )
  }

  fun fetchRamInfo(): RamInfo? {
    val output = safeShell("cat /proc/meminfo", 8_000)
    if (output.isBlank()) return null
    var totalKb = 0L
    var availKb = 0L
    var memFreeKb = 0L
    var buffersKb = 0L
    var cachedKb = 0L
    var hasAvailable = false
    output.lines().forEach { line ->
      val parts = line.split(":")
      if (parts.size >= 2) {
        val value = parts[1].trim().split("\\s+".toRegex()).firstOrNull()?.toLongOrNull() ?: 0L
        when (parts[0].trim()) {
          "MemTotal" -> totalKb = value
          "MemAvailable" -> {
            availKb = value
            hasAvailable = true
          }
          "MemFree" -> memFreeKb = value
          "Buffers" -> buffersKb = value
          "Cached" -> cachedKb = value
        }
      }
    }
    if (!hasAvailable) availKb = memFreeKb + buffersKb + cachedKb
    if (totalKb <= 0) return null
    val totalMb = (totalKb / 1024).toInt()
    val freeMb = (availKb / 1024).toInt()
    return RamInfo(
      totalMb = totalMb,
      usedMb = (totalMb - freeMb).coerceAtLeast(0),
      freeMb = freeMb,
      cachedMb = (cachedKb / 1024).toInt(),
      buffersMb = (buffersKb / 1024).toInt(),
    )
  }

  fun fetchStorageInfo(): String = safeShell("df -h /data")

  fun fetchStoragePartitions(): List<StoragePartition> {
    val raw = safeShell("df -h /data /system /vendor /cache")
    if (raw.isBlank()) return emptyList()
    return raw.lineSequence()
      .drop(1)
      .mapNotNull { line ->
        val cols = line.trim().split("\\s+".toRegex())
        if (cols.size < 6) return@mapNotNull null
        val pct = cols[4].removeSuffix("%").toIntOrNull() ?: 0
        StoragePartition(
          filesystem = cols[0],
          size = cols[1],
          used = cols[2],
          available = cols[3],
          usePercent = pct.coerceIn(0, 100),
          mountPoint = cols[5],
        )
      }
      .distinctBy { it.mountPoint }
      .toList()
  }

  fun fetchThermalZones(): List<ThermalZone> {
    val script = """for z in /sys/class/thermal/thermal_zone*; do [ -r "${'$'}z/temp" ] || continue; echo "${'$'}(basename ${'$'}z)|$(cat ${'$'}z/type 2>/dev/null)|$(cat ${'$'}z/temp 2>/dev/null)"; done"""
    val raw = safeShell(script, 10_000)
    if (raw.isBlank()) return emptyList()
    return raw.lineSequence().mapNotNull { line ->
      val parts = line.split("|")
      if (parts.size < 3) return@mapNotNull null
      val rawTemp = parts[2].trim().toFloatOrNull() ?: return@mapNotNull null
      val tempC = when {
        rawTemp > 1000f -> rawTemp / 1000f
        rawTemp > 150f -> rawTemp / 10f
        else -> rawTemp
      }
      if (tempC < -40f || tempC > 160f) return@mapNotNull null
      ThermalZone(name = parts[0].trim(), type = parts[1].trim(), tempC = tempC)
    }.toList()
  }

  fun fetchBatteryHalInfo(): BatteryHalInfo {
    val raw = safeShell("dumpsys battery", 8_000)
    if (raw.isBlank()) return BatteryHalInfo()
    val map = HashMap<String, String>()
    raw.lineSequence().forEach { line ->
      val idx = line.indexOf(':')
      if (idx > 0) {
        map[line.substring(0, idx).trim().lowercase(Locale.US)] = line.substring(idx + 1).trim()
      }
    }
    val level = map["level"]?.toIntOrNull()
    val scale = map["scale"]?.toIntOrNull() ?: 100
    val voltage = map["voltage"]?.toIntOrNull()
    val tempRaw = map["temperature"]?.toFloatOrNull()
    val tempC = tempRaw?.let { if (it > 100f) it / 10f else it }
    val statusCode = map["status"]?.toIntOrNull()
    val status = when (statusCode) {
      2 -> "Charging"
      3 -> "Discharging"
      4 -> "Not charging"
      5 -> "Full"
      else -> map["status"].orEmpty()
    }
    val healthCode = map["health"]?.toIntOrNull()
    val health = when (healthCode) {
      2 -> "Good"
      3 -> "Overheat"
      4 -> "Dead"
      5 -> "Over voltage"
      6 -> "Unspecified failure"
      7 -> "Cold"
      else -> map["health"].orEmpty()
    }
    val plugged = buildList {
      if (map["ac powered"].equals("true", true)) add("AC")
      if (map["usb powered"].equals("true", true)) add("USB")
      if (map["wireless powered"].equals("true", true)) add("Wireless")
    }.joinToString(", ").ifBlank { "Battery" }
    return BatteryHalInfo(
      levelPct = level,
      voltageMv = voltage,
      tempC = tempC,
      status = status,
      health = health,
      plugged = plugged,
      technology = map["technology"].orEmpty(),
      scale = scale,
    )
  }

  fun fetchNetworkBluetoothInfo(): NetworkBluetoothInfo {
    val ipOut = safeShell("ip -4 addr show wlan0")
    val wifiIp = Regex("""inet\s+(\d+\.\d+\.\d+\.\d+)""").find(ipOut)?.groupValues?.get(1).orEmpty()
    val ssid = safeShell("dumpsys wifi | grep -m1 'mWifiInfo SSID:'").substringAfter("SSID:", "").substringBefore(",").trim().trim('"')
    val wifiState = if (wifiIp.isNotBlank()) "Connected" else safeShell("getprop wifi.interface").ifBlank { "Offline" }
    val btProp = safeShell("settings get global bluetooth_on").trim()
    val btEnabled = when (btProp) {
      "1" -> true
      "0" -> false
      else -> null
    }
    val btSoc = safeShell("getprop vendor.qcom.bluetooth.soc").ifBlank { safeShell("getprop ro.bluetooth.soc") }
    val btAddr = safeShell("settings get secure bluetooth_address").trim()
    val ccm = safeShell("getprop persist.ola.ccm.status").ifBlank { safeShell("getprop init.svc.ccm_service") }
    val cell = safeShell("getprop gsm.network.type")
    return NetworkBluetoothInfo(
      wifiState = wifiState,
      wifiIp = wifiIp,
      ssid = if (ssid == "<unknown ssid>") "" else ssid,
      ccmStatus = ccm,
      btEnabled = btEnabled,
      btSoc = btSoc,
      btAddress = if (btAddr == "null") "" else btAddr,
      cellularState = cell,
    )
  }

  fun fetchCanGrpcInfo(): CanGrpcInfo {
    val ip = host
    val grpcReachable = ip != null && probeTcp(ip, GrpcWire.PORT, 1500)
    val adbReachable = ip != null && probeTcp(ip, 5555, 1500)
    val swVer = if (grpcReachable) getSwVersion() else ""
    val flagsRaw = safeShell("cat /sys/class/net/vcan0/flags")
    val flagsInt = flagsRaw.removePrefix("0x").toIntOrNull(16)
    val vcanUp = flagsInt != null && (flagsInt and 0x1) != 0
    val cansend = safeShell("which cansend")
    val mode = safeShell("getprop persist.ola.security.scootermode")
    return CanGrpcInfo(
      grpc50005Reachable = grpcReachable,
      adb5555Reachable = adbReachable,
      swVersion = swVer,
      vcan0Flags = flagsRaw,
      vcan0Up = vcanUp,
      cansendPath = cansend,
      scooterMode = mode,
    )
  }

  fun fetchServices(): List<ServiceStatus> {
    val psOut = safeShell("ps -A -o PID,NAME", 8_000)
    val lines = psOut.lineSequence().drop(1).map { it.trim() }.toList()
    return TRACKED_SERVICES.map { (name, category) ->
      val match = lines.firstOrNull { it.contains(name, ignoreCase = true) }
      val pid = match?.split("\\s+".toRegex())?.firstOrNull().orEmpty()
      ServiceStatus(
        name = name,
        running = match != null,
        pid = pid,
        category = category,
      )
    }
  }

  fun fetchProperties(): List<PropertyEntry> {
    val raw = safeShell("getprop", 10_000)
    return parseRawProps(raw)
      .entries
      .sortedBy { it.key }
      .map { (k, v) -> PropertyEntry(k, v, classifyProperty(k)) }
  }

  /**
   * Attempts a short, read-only live CAN check against the scooter's loopback daemon
   * (`CanDumpStream` on port 50005), falling back to `candump vcan0` via shell if available.
   * Strictly honest: reports frame counts and observed battery CAN IDs without guessing
   * unverified cell/SoH decoding formulas.
   */
  fun probeLiveCan(canGrpc: CanGrpcInfo): CanProbeResult {
    val ip = host ?: return CanProbeResult(statusMessage = "Not connected")
    if (canGrpc.grpc50005Reachable) {
      val streamSample = try {
        Socket().use { socket ->
          socket.connect(InetSocketAddress(ip, GrpcWire.PORT), 1_500)
          socket.soTimeout = 1_800
          GrpcWire.probeCanDumpStreamOverSocket(socket, maxMessages = 60, maxDurationMs = 1_800L)
        }
      } catch (_: Exception) {
        null
      }
      if (streamSample != null && streamSample.streamResponded && streamSample.messageCount > 0) {
        val idsNote = if (streamSample.seenBatteryIds.isNotEmpty()) {
          "Battery IDs seen: ${streamSample.seenBatteryIds.joinToString(", ")}"
        } else {
          "Live frames received (detailed battery decoding not available yet)"
        }
        return CanProbeResult(
          active = true,
          source = "Live CAN stream",
          frameCount = streamSample.messageCount,
          durationMs = streamSample.durationMs,
          seenBatteryIds = streamSample.seenBatteryIds,
          statusMessage = idsNote,
        )
      }
    }

    // Read-only fallback via candump on vcan0 (if installed on head unit)
    val start = System.currentTimeMillis()
    val candumpOut = safeShell("which candump >/dev/null 2>&1 && timeout 2 candump -n 40 vcan0 2>/dev/null || true", 5_000)
    val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(0L)
    if (candumpOut.isNotBlank()) {
      val parsed = parseCandumpOutput(candumpOut)
      if (parsed.first > 0) {
        val idsNote = if (parsed.second.isNotEmpty()) {
          "Battery IDs seen: ${parsed.second.joinToString(", ")}"
        } else {
          "Live frames received (detailed battery decoding not available yet)"
        }
        return CanProbeResult(
          active = true,
          source = "vcan0 capture",
          frameCount = parsed.first,
          durationMs = elapsed,
          seenBatteryIds = parsed.second,
          statusMessage = idsNote,
        )
      }
    }

    val message = when {
      canGrpc.vcan0Up -> "CAN interface is on, but no live frames arrived during the check"
      canGrpc.grpc50005Reachable -> "Connected, but live CAN stream did not send frames"
      else -> "Live CAN check unavailable right now"
    }
    return CanProbeResult(
      active = false,
      source = if (canGrpc.vcan0Up) "vcan0" else "",
      frameCount = 0,
      durationMs = elapsed,
      seenBatteryIds = emptyList(),
      statusMessage = message,
    )
  }

  /**
   * Collects one complete live snapshot from the connected scooter.
   * Strictly honors data honesty: only maps real readings exposed by the scooter system,
   * leaving unavailable vehicle metrics as null.
   */
  fun fetchFullSnapshot(): DiagnosticSnapshot {
    val device = fetchDeviceInfo()
    val ram = fetchRamInfo()
    val storage = fetchStoragePartitions()
    val rawStorage = fetchStorageInfo()
    val thermals = fetchThermalZones()
    val networkBt = fetchNetworkBluetoothInfo()
    val canGrpc = fetchCanGrpcInfo()
    val canProbe = probeLiveCan(canGrpc)
    val services = fetchServices()
    val props = fetchProperties()
    val battery = fetchBatteryHalInfo()

    val cpuTemp = thermals.firstOrNull {
      it.type.contains("cpu", true) || it.type.contains("tsens", true) || it.type.contains("soc", true)
    }?.tempC
    val modemTemp = thermals.firstOrNull {
      it.type.contains("mdm", true) || it.type.contains("modem", true) || it.type.contains("pa_therm", true)
    }?.tempC
    val batThermal = battery.tempC ?: thermals.firstOrNull {
      it.type.contains("batt", true)
    }?.tempC
    val motorThermal = thermals.firstOrNull { it.type.contains("motor", true) }?.tempC
    val mcuThermal = thermals.firstOrNull { it.type.contains("mcu", true) || it.type.contains("inverter", true) }?.tempC

    val modelLabel = device.model.ifBlank { "Ola S1 Pro" }
    val detailParts = buildList {
      if (canGrpc.swVersion.isNotBlank()) add(canGrpc.swVersion)
      else if (device.moveOsVersion.isNotBlank()) add(device.moveOsVersion)
      if (device.androidVersion.isNotBlank()) add("Android ${device.androidVersion}")
    }

    val health = VehicleHealthSummary(
      profileName = modelLabel,
      profileDetail = detailParts.joinToString(" · ").ifBlank { "MoveOS Head Unit" },
      sohPercent = null, // BMS/CAN-only on stock Android ADB
      cycleCount = null, // BMS/CAN-only on stock Android ADB
      usableCapacityKwh = null,
      packVoltageV = battery.voltageMv?.let { it / 1000f },
      batteryTempC = batThermal,
      motorTempC = motorThermal,
      mcuTempC = mcuThermal,
      obcTempC = null,
      ambientTempC = null,
      cpuTempC = cpuTemp,
      modemTempC = modemTemp,
    )

    return DiagnosticSnapshot(
      timestampMs = System.currentTimeMillis(),
      device = device,
      ram = ram,
      storage = storage,
      rawStorageText = rawStorage,
      thermals = thermals,
      networkBt = networkBt,
      canGrpc = canGrpc,
      canProbe = canProbe,
      services = services,
      properties = props,
      battery = battery,
      health = health,
    )
  }

  fun openSettingsAction(action: String): Boolean = shell("am start -a $action").first in 0..1

  internal fun executeRaw(command: String, timeoutMs: Int): Pair<Int, String> {
    val ip = host ?: throw IllegalStateException("Not connected")
    Socket().use { socket ->
      socket.connect(InetSocketAddress(ip, GrpcWire.PORT), 3_000)
      socket.soTimeout = timeoutMs
      return GrpcWire.executeOverSocket(socket, command)
    }
  }

  /** Base64-wraps [command] so spaces and quotes survive the daemon's whitespace split. */
  internal fun shell(command: String, timeoutMs: Int = 15_000): Pair<Int, String> {
    val b64 = Base64.encodeToString(command.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
    return executeRaw("sh -c echo\${IFS}$b64|base64\${IFS}-d|sh", timeoutMs)
  }

  private fun safeShell(command: String, timeoutMs: Int = 8_000): String = try {
    val (status, out) = shell(command, timeoutMs)
    if (status in 0..1) out.trim() else ""
  } catch (_: Exception) {
    ""
  }

  private fun probeTcp(ip: String, port: Int, timeoutMs: Int): Boolean = try {
    Socket().use { it.connect(InetSocketAddress(ip, port), timeoutMs) }
    true
  } catch (_: Exception) {
    false
  }

  private fun parseRawProps(raw: String): Map<String, String> {
    val regex = Regex("""^\[([^\]]+)]:\s*\[(.*)]$""")
    val out = LinkedHashMap<String, String>()
    raw.lineSequence().forEach { line ->
      val m = regex.find(line.trim())
      if (m != null) {
        out[m.groupValues[1]] = m.groupValues[2]
      }
    }
    return out
  }

  private fun classifyProperty(key: String): PropertyGroup = when {
    key.contains("ola", ignoreCase = true) || key.contains("moveos", ignoreCase = true) -> PropertyGroup.OLA
    key.contains("bt", ignoreCase = true) || key.contains("bluetooth", ignoreCase = true) -> PropertyGroup.BLUETOOTH
    key.startsWith("ro.build.") || key.startsWith("ro.product.") -> PropertyGroup.BUILD
    key.startsWith("init.svc.") -> PropertyGroup.SERVICES
    else -> PropertyGroup.ALL
  }

  private fun formatUptime(raw: String): String {
    if (raw.startsWith("up ")) return raw.removePrefix("up ").trim()
    val secs = raw.split("\\s+".toRegex()).firstOrNull()?.toDoubleOrNull()?.toLong() ?: return raw
    val days = secs / 86400
    val hrs = (secs % 86400) / 3600
    val mins = (secs % 3600) / 60
    return buildString {
      if (days > 0) append("${days}d ")
      if (hrs > 0 || days > 0) append("${hrs}h ")
      append("${mins}m")
    }.trim()
  }

  private fun push(data: ByteArray, remotePath: String) {
    val encoded = Base64.encodeToString(data, Base64.NO_WRAP)
    val chunkSize = 50_000
    for (start in 0 until encoded.length step chunkSize) {
      val end = (start + chunkSize).coerceAtMost(encoded.length)
      val part = encoded.substring(start, end)
      val redirect = if (start == 0) ">" else ">>"
      val (status, msg) = executeRaw("sh -c echo\${IFS}$part|base64\${IFS}-d$redirect$remotePath", 60_000)
      if (status !in 0..1) throw IOException("Push failed at byte $start: $msg")
    }
  }

  companion object {
    val TRACKED_SERVICES = listOf(
      "diagnostics_server" to "CAN/Diag",
      "ola.moveos.hardware.vehiclehal@1.0-service" to "VHAL",
      "adbd" to "Debug",
      "vendor.bluetooth-1-0-qti" to "Bluetooth",
      "thermal-engine" to "Thermal",
      "vendor.thermal-hal-1-0" to "Thermal",
      "health-hal-2-0" to "Power",
      "gnss_service" to "Location",
      "wpa_supplicant" to "Wi-Fi",
      "mdnsd" to "Network",
      "keystore" to "Security",
    )
  }
}
