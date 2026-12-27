package com.example.bridge

import com.example.model.BridgeSettings
import com.example.model.ResultCode
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A running shell. stdout includes stderr. */
interface ShellProcess {
  val stdin: OutputStream
  val stdout: InputStream

  fun destroy()
}

interface ProcessLauncher {
  /** Throws [IOException] if the program cannot be started. */
  fun launch(argv: List<String>): ShellProcess
}

class SystemProcessLauncher : ProcessLauncher {
  override fun launch(argv: List<String>): ShellProcess {
    val p = ProcessBuilder(argv).redirectErrorStream(true).start()
    return object : ShellProcess {
      override val stdin: OutputStream = p.outputStream
      override val stdout: InputStream = p.inputStream

      override fun destroy() {
        p.destroyForcibly()
      }
    }
  }
}

enum class ShellPath { SU, DIRECT, GRPC }

/** Classifies shell output of a failed frame. Rules 2 to 4 of the design, first match wins. */
object CanFailureClassifier {
  private val NOT_FOUND =
    Regex(
      "^(sh:|su:|/system/bin/sh:)?\\s*(<[^>]*>\\[\\d+\\]:\\s*)?(\\S*/)?cansend: (inaccessible or )?not found$"
    )

  fun classify(lines: List<String>): FrameResult {
    val clean = lines.map { sanitize(it).lowercase().trim() }
    if (clean.any { NOT_FOUND.matches(it) || it.endsWith("cansend: no such file or directory") }) {
      return FrameResult(false, ResultCode.CAN_EXEC_FAILED, "cansend missing")
    }
    if (clean.any { "permission denied" in it || "operation not permitted" in it || "not allowed" in it }) {
      return FrameResult(false, ResultCode.NO_PRIVILEGE, tail(lines))
    }
    return FrameResult(false, ResultCode.CAN_EXEC_FAILED, tail(lines))
  }

  fun sanitize(s: String): String = s.filter { it == '\t' || it.code in 32..126 }

  fun tail(lines: List<String>): String = sanitize(lines.joinToString(" | ")).takeLast(200)
}

/**
 * One persistent shell per run. Per frame: `cansend ...; echo "S1K:$?"`, then read to the marker.
 * The sender builds shell text only from [CanCommand] and validated [BridgeSettings].
 */
class ShellCanSender(
  private val launcher: ProcessLauncher,
  private val settings: BridgeSettings,
  private val path: ShellPath,
  private val frameTimeoutMs: Long = 1_500L,
) : CanSender {

  override suspend fun open(): OpenResult {
    if (settings.errors().isNotEmpty()) {
      return OpenResult.Failed(ResultCode.CAN_EXEC_FAILED, "invalid bridge settings")
    }
    val argv = if (path == ShellPath.SU) settings.suArgvList() else listOf("sh")
    if (argv.isEmpty()) return OpenResult.Failed(ResultCode.CAN_EXEC_FAILED, "empty su argv")
    val proc =
      try {
        launcher.launch(argv)
      } catch (e: IOException) {
        val code = if (path == ShellPath.SU) ResultCode.NO_PRIVILEGE else ResultCode.CAN_EXEC_FAILED
        return OpenResult.Failed(code, "cannot start ${argv.first()}")
      } catch (e: SecurityException) {
        return OpenResult.Failed(ResultCode.NO_PRIVILEGE, "cannot start ${argv.first()}")
      }
    val session = ShellSession(proc, settings, frameTimeoutMs)
    if (path == ShellPath.SU) {
      val (status, lines) = session.exec("id")
      if (status != 0 || lines.none { it.contains("uid=0") }) {
        session.close()
        return OpenResult.Failed(ResultCode.NO_PRIVILEGE, "su did not give uid=0")
      }
    }
    return OpenResult.Opened(session)
  }
}

private class ShellSession(
  private val proc: ShellProcess,
  private val settings: BridgeSettings,
  private val timeoutMs: Long,
) : CanSession {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val lines = Channel<String>(Channel.UNLIMITED)
  private val writer = proc.stdin.bufferedWriter()
  @Volatile private var closed = false

  init {
    scope.launch {
      try {
        BufferedReader(InputStreamReader(proc.stdout)).use { r ->
          while (true) {
            val l = r.readLine() ?: break
            lines.trySend(l)
          }
        }
      } catch (_: Exception) {
      } finally {
        lines.close()
      }
    }
  }

  /** Runs one line and returns (exit status or -1 when unparseable or timed out, output lines). */
  suspend fun exec(line: String): Pair<Int, List<String>> {
    val out = ArrayList<String>()
    try {
      writer.write("$line; echo \"$MARKER\$?\"\n")
      writer.flush()
    } catch (_: IOException) {
      return -1 to out
    }
    val status =
      withTimeoutOrNull(timeoutMs) {
        var result = -1
        while (true) {
          val l = lines.receiveCatching().getOrNull() ?: break
          val t = l.trim()
          if (t.startsWith(MARKER)) {
            result = t.removePrefix(MARKER).toIntOrNull() ?: -1
            break
          }
          out.add(l)
        }
        result
      } ?: -1
    return status to out
  }

  override suspend fun send(cmd: CanCommand): FrameResult {
    if (!CanCommand.isSendable(cmd)) {
      return FrameResult(false, ResultCode.INTERNAL_ERROR, "frame not in whitelist")
    }
    if (closed) return FrameResult(false, ResultCode.CAN_EXEC_FAILED, "shell closed")
    val (status, out) = exec(cmd.shellLine(settings.canInterface, settings.cansendPath))
    if (status == 0) return FrameResult.OK
    // Timeout, EOF or unparseable output: the shell state is unknown, so destroy it.
    if (status < 0) close()
    return CanFailureClassifier.classify(out)
  }

  override fun close() {
    if (closed) return
    closed = true
    try {
      proc.destroy()
    } catch (_: Exception) {
    }
    scope.cancel()
  }

  private companion object {
    const val MARKER = "S1K:"
  }
}
