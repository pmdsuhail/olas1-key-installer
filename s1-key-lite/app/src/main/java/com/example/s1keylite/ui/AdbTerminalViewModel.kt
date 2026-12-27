package com.example.s1keylite.ui

import android.util.Base64
import androidx.lifecycle.ViewModel
import com.example.s1keylite.bridge.grpc.GrpcWire
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

data class AdbLogEntry(val timestampMs: Long, val command: String, val resultText: String, val success: Boolean)

/** Holds the in-memory log of the hidden ADB terminal and runs commands through the gRPC loopback daemon. */
class AdbTerminalViewModel : ViewModel() {
  private val _log = MutableStateFlow<List<AdbLogEntry>>(emptyList())
  val log: StateFlow<List<AdbLogEntry>> = _log

  suspend fun runCommand(raw: String): AdbLogEntry {
    val wrapped = wrapIfNeeded(raw)
    val timestamp = System.currentTimeMillis()
    val entry =
      try {
        val (status, message) = withContext(Dispatchers.IO) { GrpcWire.executeAdbCommand(wrapped) }
        AdbLogEntry(timestamp, raw, message, success = status == 1)
      } catch (e: IOException) {
        AdbLogEntry(timestamp, raw, "gRPC daemon unreachable: ${e.message}", success = false)
      }
    _log.update { it + entry }
    return entry
  }

  fun clear() {
    _log.value = emptyList()
  }

  private fun wrapIfNeeded(cmd: String): String =
    if (cmd.any { it == ' ' || it == '"' || it == '\'' }) {
      val b64 = Base64.encodeToString(cmd.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
      "sh -c echo\${IFS}$b64|base64\${IFS}-d|sh"
    } else {
      cmd
    }
}
