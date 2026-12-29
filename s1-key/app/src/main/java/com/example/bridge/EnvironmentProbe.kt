package com.example.bridge

import com.example.model.BridgeSettings
import com.example.model.PathInUse
import com.example.model.ProbeReport
import java.io.File
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Read-only environment check. Each check is capped at 3 s, the whole probe at 12 s.
 * Never throws and never sends a CAN frame. No network, no package lookups.
 */
class EnvironmentProbe(
  private val launcher: ProcessLauncher,
  private val settings: () -> BridgeSettings,
  private val wake: WakeState,
  private val bleAdvertiseSupported: () -> Boolean,
  private val netDir: File = File("/sys/class/net"),
  private val clock: () -> Long = { System.currentTimeMillis() },
) {
  suspend fun run(): ProbeReport {
    val partial = ProbeHolder()
    withTimeoutOrNull(TOTAL_MS) { collect(partial) }
    if (!partial.completed) partial.notes.add("Probe stopped at the 12 s limit; some checks are missing")
    return partial.toReport(wake, bleAdvertiseSupported, clock())
  }

  private class ProbeHolder {
    var completed = false
    var vcanExists = false
    var vcanUp = false
    var directUid: String? = null
    var directCansend = false
    var suWorks = false
    var suArgv: String? = null
    var suUid: String? = null
    var suCansend = false
    var grpcReachable = false
    val notes = ArrayList<String>()

    fun toReport(wake: WakeState, ble: () -> Boolean, now: Long): ProbeReport {
      val rec =
        when {
          grpcReachable -> PathInUse.GRPC
          suWorks && suCansend -> PathInUse.SU
          directCansend -> PathInUse.DIRECT
          else -> PathInUse.NONE
        }
      if (rec == PathInUse.NONE) notes.add("No working path: neither gRPC loopback, su+cansend, nor direct cansend was found")
      return ProbeReport(
        vcanExists = vcanExists,
        vcanUp = vcanUp,
        directUid = directUid,
        directCansend = directCansend,
        suWorks = suWorks,
        suArgv = suArgv,
        suUid = suUid,
        suCansend = suCansend,
        grpcReachable = grpcReachable,
        awake = safeWake(wake),
        bleAdvertiseSupported = try { ble() } catch (_: Exception) { false },
        recommendedPath = rec,
        notes = notes.toList(),
        checkedAtMs = now,
      )
    }

    private fun safeWake(w: WakeState) =
      try {
        w.read()
      } catch (_: Exception) {
        com.example.model.WakeReading.UNKNOWN
      }
  }

  private suspend fun collect(h: ProbeHolder) {
    val s = settings()
    val errs = s.errors()
    if (errs.isNotEmpty()) {
      h.notes.add("Bridge settings are invalid (${errs.keys.joinToString()}); shell checks skipped")
      h.completed = true
      return
    }
    val iface = s.canInterface
    val dir = File(netDir, iface)
    h.vcanExists = try { dir.exists() } catch (_: Exception) { false }
    if (h.vcanExists) {
      h.vcanUp =
        try {
          val flags = File(dir, "flags").readText().trim().removePrefix("0x").toInt(16)
          (flags and 1) != 0
        } catch (_: Exception) {
          false
        }
    } else {
      h.notes.add("$iface not found under /sys/class/net")
    }

    h.grpcReachable = GrpcReachabilityCheck.run(CHECK_MS.toInt())
    if (!h.grpcReachable) h.notes.add("gRPC loopback daemon unreachable on 127.0.0.1:50005")

    val uid = ShellCheck.run(launcher, listOf("sh"), "id", CHECK_MS)
    h.directUid = uid?.firstOrNull { it.contains("uid=") }?.let { shortUid(it) }
    val dc = ShellCheck.run(launcher, listOf("sh"), "command -v ${s.cansendPath}", CHECK_MS)
    h.directCansend = dc?.any { it.isNotBlank() } == true

    for (argv in PathResolver.suCandidates(s)) {
      val lines = ShellCheck.run(launcher, argv.trim().split(Regex(" +")), "id", CHECK_MS)
      val idLine = lines?.firstOrNull { it.contains("uid=0") }
      if (idLine != null) {
        h.suWorks = true
        h.suArgv = argv
        h.suUid = shortUid(idLine)
        val c = ShellCheck.run(launcher, argv.trim().split(Regex(" +")), "command -v ${s.cansendPath}", CHECK_MS)
        h.suCansend = c?.any { it.isNotBlank() } == true
        break
      }
    }
    if (!h.suWorks) h.notes.add("No su form gave uid=0; direct mode will be used if cansend is reachable")
    if (!h.directCansend && !h.suCansend) h.notes.add("cansend not found")
    h.completed = true
  }

  private fun shortUid(line: String): String = line.trim().take(40)

  private companion object {
    const val CHECK_MS = 3_000L
    const val TOTAL_MS = 12_000L
  }
}
