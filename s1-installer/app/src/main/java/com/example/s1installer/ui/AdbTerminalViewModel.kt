package com.example.s1installer.ui

import androidx.lifecycle.ViewModel
import com.example.s1installer.adb.ScooterAdbClient
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

data class AdbLogEntry(val timestampMs: Long, val command: String, val resultText: String, val success: Boolean)

/**
 * In-memory log for the Mechanic Mode terminal. Commands run through the shared [client] (the same one the
 * rest of the app uses), whose `shell()` already base64-wraps for spaces and quotes.
 */
class AdbTerminalViewModel(private val client: ScooterAdbClient) : ViewModel() {
  private val _log = MutableStateFlow<List<AdbLogEntry>>(emptyList())
  val log: StateFlow<List<AdbLogEntry>> = _log

  suspend fun runCommand(raw: String): AdbLogEntry {
    val timestamp = System.currentTimeMillis()
    val entry =
      try {
        val (status, message) = withContext(Dispatchers.IO) { client.shell(raw, 30_000) }
        // Lenient status check, matching the rest of this app's shell-backed calls (launchPackage,
        // goHome, the scan helpers) and the S1Mods precedent they're modeled on: the daemon's
        // ExecuteADBCommand RPC uses 0 and 1 interchangeably for "command ran", so a strict ==1
        // check here would misreport a genuinely successful command as FAILED.
        AdbLogEntry(timestamp, raw, message, success = status in 0..1)
      } catch (e: IOException) {
        AdbLogEntry(timestamp, raw, "gRPC daemon unreachable: ${e.message}", success = false)
      } catch (e: IllegalStateException) {
        AdbLogEntry(timestamp, raw, "Not connected: connect to the scooter first", success = false)
      }
    _log.update { it + entry }
    return entry
  }

  fun clear() {
    _log.value = emptyList()
  }
}
