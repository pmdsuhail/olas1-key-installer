package com.example.s1installer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.s1installer.adb.AdbKeyStore
import com.example.s1installer.adb.ScanResult
import com.example.s1installer.adb.ScooterAdbClient
import com.example.s1installer.adb.parseCandumpOutput
import com.example.s1installer.adb.parsePackageLines
import com.example.s1installer.auth.AdminGate
import com.example.s1installer.grpc.GrpcWire
import com.example.s1installer.model.BatteryHalInfo
import com.example.s1installer.model.CanGrpcInfo
import com.example.s1installer.model.CanProbeResult
import com.example.s1installer.model.CheckStatus
import com.example.s1installer.model.DeviceInfo
import com.example.s1installer.model.DiagnosticSnapshot
import com.example.s1installer.model.HealthLabel
import com.example.s1installer.model.NetworkBluetoothInfo
import com.example.s1installer.model.RideMode
import com.example.s1installer.model.ServiceStatus
import com.example.s1installer.model.ThermalZone
import com.example.s1installer.model.VehicleHealthSummary
import com.example.s1installer.model.buildDefaultSafetyChecks
import com.example.s1installer.model.formatHealthReport
import com.example.s1installer.ui.AdbTerminalViewModel
import com.example.s1installer.ui.registerTap
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ScooterAdbAndHealthTest {

  @Test
  fun parsePackageLines_handlesValidAndMalformedLines() {
    val raw = """
      package:/data/app/com.aistudio.s1keylite.lite01-1/base.apk=com.aistudio.s1keylite.lite01
      package:/data/app/foo=bar/base.apk=com.example.foo
      garbage line
      package:no_equals_sign
    """.trimIndent()
    val entries = parsePackageLines(raw)
    assertEquals(2, entries.size)
    assertEquals("com.aistudio.s1keylite.lite01", entries[0].packageName)
    assertEquals("/data/app/com.aistudio.s1keylite.lite01-1/base.apk", entries[0].apkPath)
    assertEquals("com.example.foo", entries[1].packageName)
    assertEquals("/data/app/foo=bar/base.apk", entries[1].apkPath)
  }

  @Test
  fun adminGate_acceptsAdminOnly() {
    assertTrue(AdminGate.check("admin"))
    assertFalse(AdminGate.check("ADMIN"))
    assertFalse(AdminGate.check("wrong"))
    assertFalse(AdminGate.check(""))
  }

  @Test
  fun tapGate_requiresFiveTapsWithinWindow() {
    var taps = emptyList<Long>()
    for (i in 1..4) {
      val r = registerTap(taps, now = 1000L + i * 200L)
      assertFalse("Should not trigger on tap $i", r.triggered)
      taps = r.taps
    }
    val fifth = registerTap(taps, now = 2000L)
    assertTrue(fifth.triggered)

    // Expired window resets count
    val late = registerTap(taps, now = 10_000L)
    assertFalse(late.triggered)
    assertEquals(1, late.taps.size)
  }

  @Test
  fun vehicleHealthSummary_estimatedRangePerRideMode_andHonestyNulls() {
    val empty = VehicleHealthSummary()
    RideMode.entries.forEach { assertNull(empty.estimatedRangeKm(it)) }

    val withRange = VehicleHealthSummary(baseRangeNormalKm = 100)
    assertEquals(124, withRange.estimatedRangeKm(RideMode.ECO))
    assertEquals(100, withRange.estimatedRangeKm(RideMode.NORMAL))
    assertEquals(84, withRange.estimatedRangeKm(RideMode.SPORT))
    assertEquals(72, withRange.estimatedRangeKm(RideMode.HYPER))
  }

  @Test
  fun healthScore_offlineAndHealthyAndDegradedStates() {
    val offline = DiagnosticSnapshot()
    val offlineRes = offline.computeHealthScore()
    assertNull(offlineRes.score)
    assertEquals(HealthLabel.OFFLINE, offlineRes.label)
    assertEquals(0, offlineRes.liveSignalsCount)

    val healthy = DiagnosticSnapshot(
      battery = BatteryHalInfo(levelPct = 82, voltageMv = 54200, tempC = 32f, health = "Good"),
      thermals = listOf(ThermalZone("thermal_zone0", "cpu", 40f)),
      canGrpc = CanGrpcInfo(grpc50005Reachable = true, adb5555Reachable = true),
      services = listOf(ServiceStatus("diagnostics_server", true, "123")),
      health = VehicleHealthSummary(sohPercent = 96f, cellDeltaMv = 15, activeFaultCount = 0),
    )
    val healthyRes = healthy.computeHealthScore()
    assertEquals(100, healthyRes.score)
    assertEquals(HealthLabel.EXCELLENT, healthyRes.label)
    assertEquals(5, healthyRes.liveSignalsCount)
    assertEquals(5, healthyRes.totalSignalsCount)

    val degraded = healthy.copy(
      battery = BatteryHalInfo(levelPct = 15, voltageMv = 48000, tempC = 68f, health = "Overheat"),
      canGrpc = CanGrpcInfo(grpc50005Reachable = false),
      services = listOf(ServiceStatus("diagnostics_server", false)),
      health = VehicleHealthSummary(sohPercent = 72f, cellDeltaMv = 95, activeFaultCount = 2),
    )
    val degradedRes = degraded.computeHealthScore()
    assertNotNull(degradedRes.score)
    assertTrue(degradedRes.score!! in 0..54)
    assertEquals(HealthLabel.ATTENTION, degradedRes.label)
  }

  @Test
  fun safetyChecks_and_healthReport_excludeTpmsAndStayHonest() {
    val offlineChecks = buildDefaultSafetyChecks(null)
    assertEquals(6, offlineChecks.size)
    assertTrue(offlineChecks.none { it.id == "tpms" })
    assertTrue(offlineChecks.none { it.id == "motor" || it.id == "regen" || it.id == "sidestand" || it.id == "brakes" || it.id == "lights" })
    assertTrue(offlineChecks.all { it.status == CheckStatus.AWAITING })

    val offlineReport = formatHealthReport(null, null, offlineChecks)
    assertTrue(offlineReport.contains("Not connected"))
    assertTrue(offlineReport.contains("No live scooter report yet"))

    val live = DiagnosticSnapshot(
      device = DeviceInfo(model = "S1 Pro", androidVersion = "10", apiLevel = "29", buildId = "MOVEOS5", scooterMode = "serv", rootUid = "0", uptime = "2h 15m"),
      battery = BatteryHalInfo(levelPct = 77, voltageMv = 53800, tempC = 33.5f, status = "Discharging", health = "Good"),
      thermals = listOf(ThermalZone("thermal_zone0", "tsens_tz_sensor0", 41.2f)),
      networkBt = NetworkBluetoothInfo(wifiIp = "192.168.43.88"),
      canGrpc = CanGrpcInfo(grpc50005Reachable = true, adb5555Reachable = true, swVersion = "5.1.4", vcan0Up = true, vcan0Flags = "0xc1", cansendPath = "/vendor/bin/cansend"),
      canProbe = CanProbeResult(active = true, source = "Live CAN stream", frameCount = 24, seenBatteryIds = listOf("0x120", "0x1A5"), statusMessage = "Battery IDs seen: 0x120, 0x1A5"),
      services = listOf(ServiceStatus("vendor.bluetooth-1-0-qti", true, "500")),
    )
    val liveChecks = buildDefaultSafetyChecks(live)
    assertEquals(6, liveChecks.size)
    assertTrue(liveChecks.none { it.id == "tpms" })
    assertEquals(CheckStatus.PASS, liveChecks.first { it.id == "bms" }.status)
    assertEquals(CheckStatus.PASS, liveChecks.first { it.id == "cooling" }.status)
    assertEquals(CheckStatus.PASS, liveChecks.first { it.id == "can" }.status)
    assertEquals(CheckStatus.PASS, liveChecks.first { it.id == "key" }.status)
    assertEquals(CheckStatus.PASS, liveChecks.first { it.id == "comms" }.status)

    val report = formatHealthReport("192.168.43.88", live, liveChecks)
    assertTrue(report.contains("5.1.4"))
    assertTrue(report.contains("77%"))
    assertTrue(report.contains("24 frames received"))
    assertTrue(report.contains("0x120, 0x1A5"))
    assertTrue(report.contains("NOT AVAILABLE FROM SCOOTER YET"))
    assertFalse(report.contains("TPMS"))
    assertFalse(report.contains("gRPC 50005"))
    assertFalse(report.contains("ADB 5555"))
  }

  @Test
  fun parseCandumpOutput_and_extractBatteryCanIds_matchKnownIdsOnly() {
    val candump = """
      vcan0  120   [8]  01 02 03 04 05 06 07 08
      vcan0  3FF   [8]  AA BB CC DD EE FF 00 11
      vcan0  1a5   [8]  0F 10 0F 12 0F 0E 0F 11
      garbage line
    """.trimIndent()
    val (count, ids) = parseCandumpOutput(candump)
    assertEquals(3, count)
    assertEquals(listOf("0x120", "0x1A5"), ids)

    val rawFrame = ByteArray(16)
    rawFrame[2] = 0x01; rawFrame[3] = 0xA4.toByte() // 0x1A4 big-endian
    rawFrame[4] = 8 // DLC
    val otherFrame = ByteArray(16)
    otherFrame[2] = 0x03; otherFrame[3] = 0x21 // non-battery ID
    otherFrame[4] = 8
    val extracted = GrpcWire.extractBatteryCanIds(rawFrame + otherFrame)
    assertEquals(listOf("0x1A4"), extracted)
  }

  @Test
  fun adbKeyStore_recoversFromEmptyOrCorruptFiles() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val adbDir = java.io.File(context.filesDir, "adb").apply { mkdirs() }
    val priv = java.io.File(adbDir, "adbkey").apply { writeText("corrupt-data") }
    val pub = java.io.File(adbDir, "adbkey.pub").apply { writeText("") }
    assertTrue(priv.exists() && pub.exists())

    val store = AdbKeyStore(context)
    val (_, pubText) = store.getOrCreate()
    assertTrue(pubText.isNotBlank())
    assertTrue(priv.length() > 0L)
    assertTrue(pub.length() > 0L)
  }

  @Test
  fun adbTerminalViewModel_handlesNotConnectedErrorAndClear() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val client = ScooterAdbClient(AdbKeyStore(context))
    val vm = AdbTerminalViewModel(client)

    val entry = vm.runCommand("id -u")
    assertFalse(entry.success)
    assertTrue(entry.resultText.contains("Not connected"))
    assertEquals(1, vm.log.value.size)

    vm.clear()
    assertTrue(vm.log.value.isEmpty())
  }

  @Test
  fun scooterAdbClient_endToEndAgainstLocalMockGrpcDaemon() = runBlocking {
    val running = AtomicBoolean(true)
    val server = try {
      ServerSocket(GrpcWire.PORT)
    } catch (_: Exception) {
      // Skip only if port 50005 is occupied on the host
      return@runBlocking
    }
    server.soTimeout = 500
    val pool = Executors.newSingleThreadExecutor()
    val serverTask = pool.submit {
      while (running.get()) {
        val sock = try {
          server.accept()
        } catch (_: Exception) {
          continue
        }
        sock.use { client ->
          val inp = client.getInputStream()
          val out = client.getOutputStream()
          val preface = ByteArray(24)
          if (!readFully(inp, preface)) return@use
          var path = ""
          var body = ByteArray(0)
          while (true) {
            val h = ByteArray(9)
            if (!readFully(inp, h)) break
            val len = ((h[0].toInt() and 0xFF) shl 16) or ((h[1].toInt() and 0xFF) shl 8) or (h[2].toInt() and 0xFF)
            val type = h[3].toInt() and 0xFF
            val flags = h[4].toInt() and 0xFF
            val payload = ByteArray(len)
            readFully(inp, payload)
            if (type == 0x1) {
              val s = String(payload, StandardCharsets.US_ASCII)
              path = when {
                s.contains("GetSwVersion") -> "GetSwVersion"
                s.contains("CanDumpStream") -> "CanDumpStream"
                else -> "ExecuteADBCommand"
              }
            } else if (type == 0x0) {
              body = payload
              if ((flags and 0x1) != 0) break
            }
          }
          writeHttp2Frame(out, 0x4, 0x1, 0, ByteArray(0))
          val replyProto = when (path) {
            "GetSwVersion" -> GrpcWire.encodeField1String("MoveOS-5.2.0")
            "CanDumpStream" -> ByteArray(16).apply {
              this[2] = 0x01; this[3] = 0x20 // CAN ID 0x120
              this[4] = 8 // DLC
            }
            else -> {
              val cmdProto = if (body.size > 5) body.copyOfRange(5, body.size) else ByteArray(0)
              val rawCmd = GrpcWire.decodeStringResponse(cmdProto)
              val decodedCmd = extractDecodedShell(rawCmd)
              val responseText = mockShellResponse(decodedCmd)
              val msgBytes = responseText.toByteArray(StandardCharsets.UTF_8)
              ByteArrayOutputStream().apply {
                write(0x08); write(0x00) // status 0
                write(0x12); GrpcWire.writeVarint(msgBytes.size, ArrayList<Byte>().also {}).let {
                  val vl = ArrayList<Byte>()
                  GrpcWire.writeVarint(msgBytes.size, vl)
                  write(vl.toByteArray())
                }
                write(msgBytes)
              }.toByteArray()
            }
          }
          writeHttp2Frame(out, 0x0, 0x1, 1, GrpcWire.wrapGrpcLengthPrefix(replyProto))
        }
      }
    }

    try {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val client = ScooterAdbClient(AdbKeyStore(context))
      client.connect("127.0.0.1")

      assertEquals("MoveOS-5.2.0", client.getSwVersion())
      assertTrue(client.forceStopPackage("com.example.demo"))
      assertTrue(client.clearAppData("com.example.demo"))
      assertTrue(client.grantOverlayPermissions("com.example.demo"))
      assertTrue(client.grantHeadUnitPermissions("com.example.demo"))
      assertTrue(client.launchPackage("com.example.demo"))
      assertTrue(client.uninstallPackage("com.example.demo"))
      assertTrue(client.goHome())
      assertTrue(client.setScooterModeServ())
      assertEquals("My Demo App", client.resolveLabel("com.example.demo"))
      assertEquals(42L, client.fetchVersionCode("com.example.demo"))

      val scan = client.listThirdPartyPackages()
      assertTrue(scan is ScanResult.Ok)
      assertEquals(1, (scan as ScanResult.Ok).entries.size)

      val snap = client.fetchFullSnapshot()
      assertEquals("S1 Pro", snap.device.model)
      assertEquals("10", snap.device.androidVersion)
      assertEquals("serv", snap.device.scooterMode)
      assertEquals("MoveOS-5.2.0", snap.canGrpc.swVersion)
      assertTrue(snap.canGrpc.grpc50005Reachable)
      assertTrue(snap.canGrpc.vcan0Up)
      assertTrue(snap.canProbe.active)
      assertEquals(1, snap.canProbe.frameCount)
      assertEquals(listOf("0x120"), snap.canProbe.seenBatteryIds)
      assertEquals("/vendor/bin/cansend", snap.canGrpc.cansendPath)
      assertEquals(2048, snap.ram?.totalMb)
      assertEquals(1024, snap.ram?.freeMb)
      assertEquals(1, snap.storage.size)
      assertEquals(78, snap.battery.levelPct)
      assertEquals(54100, snap.battery.voltageMv)
      assertEquals(33.2f, snap.battery.tempC)
      assertEquals("Good", snap.battery.health)
      assertEquals("192.168.43.101", snap.networkBt.wifiIp)
      assertEquals(true, snap.networkBt.btEnabled)
      assertEquals(1, snap.thermals.size)
      assertEquals(42.5f, snap.thermals[0].tempC)
      assertTrue(snap.services.any { it.name == "diagnostics_server" && it.running })
      assertNull(snap.health.cycleCount) // strictly honest
      assertTrue(client.publicKeyAsync().isNotBlank())

      // Also verify AdbTerminalViewModel works live
      val terminalVm = AdbTerminalViewModel(client)
      val termRes = terminalVm.runCommand("id -u")
      assertTrue(termRes.success)
      assertEquals("0", termRes.resultText.trim())
    } finally {
      running.set(false)
      server.close()
      serverTask.cancel(true)
      pool.shutdownNow()
    }
  }

  private fun extractDecodedShell(rawCmd: String): String {
    val prefix = "sh -c echo\${IFS}"
    val suffix = "|base64\${IFS}-d|sh"
    return if (rawCmd.startsWith(prefix) && rawCmd.endsWith(suffix)) {
      val b64 = rawCmd.removePrefix(prefix).removeSuffix(suffix)
      String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8)
    } else {
      rawCmd
    }
  }

  private fun mockShellResponse(cmd: String): String = when {
    cmd == "id -u" -> "0"
    cmd.startsWith("pm list packages") -> "package:/data/app/demo/base.apk=com.example.demo"
    cmd.contains("nonLocalizedLabel") -> "    nonLocalizedLabel=My Demo App"
    cmd.contains("versionCode") -> "    versionCode=42 minSdk=29"
    cmd.startsWith("pm clear") -> "Success"
    cmd.startsWith("pm uninstall") -> "Success"
    cmd.startsWith("getprop persist.ola.security.scootermode") -> "serv"
    cmd == "getprop" -> """
      [ro.product.model]: [S1 Pro]
      [ro.build.version.release]: [10]
      [ro.build.version.sdk]: [29]
      [ro.build.display.id]: [MOVEOS5]
      [persist.ola.security.scootermode]: [serv]
      [vendor.qcom.bluetooth.soc]: [cherokee]
    """.trimIndent()
    cmd == "uname -r" -> "4.14.190"
    cmd.startsWith("uptime") -> "up 2 hours, 15 minutes"
    cmd == "getenforce" -> "Permissive"
    cmd == "wm size" -> "Physical size: 1280x720"
    cmd.startsWith("cat /proc/meminfo") -> """
      MemTotal:        2097152 kB
      MemAvailable:    1048576 kB
      Buffers:           65536 kB
      Cached:           262144 kB
    """.trimIndent()
    cmd.startsWith("df -h") -> """
      Filesystem            Size  Used Avail Use% Mounted on
      /dev/block/dm-0        16G  6.4G  9.6G  40% /data
    """.trimIndent()
    cmd.contains("/sys/class/thermal/thermal_zone") -> "thermal_zone0|tsens_tz_sensor0|42500"
    cmd == "dumpsys battery" -> """
      level: 78
      scale: 100
      voltage: 54100
      temperature: 332
      status: 3
      health: 2
    """.trimIndent()
    cmd.startsWith("ip -4 addr show wlan0") -> "    inet 192.168.43.101/24 brd 192.168.43.255 scope global wlan0"
    cmd.contains("bluetooth_on") -> "1"
    cmd.contains("vcan0/flags") -> "0xc1"
    cmd == "which cansend" -> "/vendor/bin/cansend"
    cmd.startsWith("ps -A") -> """
      PID NAME
      412 diagnostics_server
      588 ola.moveos.hardware.vehiclehal@1.0-service
    """.trimIndent()
    else -> "ok"
  }

  private fun readFully(inp: InputStream, buf: ByteArray): Boolean {
    var off = 0
    while (off < buf.size) {
      val n = inp.read(buf, off, buf.size - off)
      if (n < 0) return false
      off += n
    }
    return true
  }

  private fun writeHttp2Frame(out: OutputStream, type: Int, flags: Int, streamId: Int, payload: ByteArray) {
    val h = ByteArray(9)
    h[0] = ((payload.size ushr 16) and 0xFF).toByte()
    h[1] = ((payload.size ushr 8) and 0xFF).toByte()
    h[2] = (payload.size and 0xFF).toByte()
    h[3] = type.toByte()
    h[4] = flags.toByte()
    h[5] = ((streamId ushr 24) and 0x7F).toByte()
    h[6] = ((streamId ushr 16) and 0xFF).toByte()
    h[7] = ((streamId ushr 8) and 0xFF).toByte()
    h[8] = (streamId and 0xFF).toByte()
    out.write(h)
    out.write(payload)
    out.flush()
  }
}
