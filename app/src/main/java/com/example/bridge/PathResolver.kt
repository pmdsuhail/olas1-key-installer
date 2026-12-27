package com.example.bridge

import com.example.bridge.grpc.GrpcWire
import com.example.model.BridgeSettings
import com.example.model.PrivilegeMode
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Runs one short script in a shell, bounded by a timeout. Never throws. Sends no CAN frames. */
object ShellCheck {
  /** Output lines, or null if the shell could not start, timed out, or failed. */
  suspend fun run(
    launcher: ProcessLauncher,
    argv: List<String>,
    script: String,
    timeoutMs: Long,
  ): List<String>? {
    val proc =
      try {
        launcher.launch(argv)
      } catch (_: Exception) {
        return null
      }
    return try {
      coroutineScope {
        val job =
          async(Dispatchers.IO) {
            try {
              proc.stdin.bufferedWriter().apply {
                write("$script\nexit\n")
                flush()
              }
              proc.stdout.bufferedReader().readLines()
            } catch (_: Exception) {
              null
            }
          }
        val r = withTimeoutOrNull(timeoutMs) { job.await() }
        if (r == null) {
          proc.destroy()
          job.cancel()
        }
        r
      }
    } catch (_: Exception) {
      null
    } finally {
      try {
        proc.destroy()
      } catch (_: Exception) {
      }
    }
  }
}

data class ResolvedPath(val path: ShellPath, val suArgv: String) {
  fun serialize(): String =
    when (path) {
      ShellPath.SU -> "SU:$suArgv"
      ShellPath.DIRECT -> "DIRECT"
      ShellPath.GRPC -> "GRPC"
    }

  companion object {
    fun parse(s: String?): ResolvedPath? =
      when {
        s == null -> null
        s == "DIRECT" -> ResolvedPath(ShellPath.DIRECT, BridgeSettings.DEFAULT_SU)
        s == "GRPC" -> ResolvedPath(ShellPath.GRPC, BridgeSettings.DEFAULT_SU)
        s.startsWith("SU:") && s.length > 3 -> ResolvedPath(ShellPath.SU, s.removePrefix("SU:"))
        else -> null
      }
  }
}

/** Plain TCP connect check, bounded by [timeoutMs]. Never throws, sends no RPC. */
object GrpcReachabilityCheck {
  suspend fun run(timeoutMs: Int = 1_500): Boolean =
    withContext(Dispatchers.IO) {
      try {
        Socket().use {
          it.connect(InetSocketAddress(GrpcWire.HOST, GrpcWire.PORT), timeoutMs)
          true
        }
      } catch (_: IOException) {
        false
      } catch (_: Exception) {
        false
      }
    }
}

/**
 * Finds a working privilege path off the main thread. AUTO: `su` forms capped at 2.5 s total,
 * then direct capped at 1.5 s. The result is cached and persisted through [persist].
 */
class PathResolver(
  private val launcher: ProcessLauncher,
  private val settings: () -> BridgeSettings,
  private val scope: CoroutineScope,
  initial: ResolvedPath? = null,
  private val persist: (ResolvedPath?) -> Unit = {},
) {
  @Volatile private var cached: ResolvedPath? = initial
  @Volatile private var inflight: Deferred<ResolvedPath?>? = null

  fun cachedPath(): ResolvedPath? = cached

  /** Starts a resolution unless one is running. */
  @Synchronized
  fun refresh(): Deferred<ResolvedPath?> {
    inflight?.takeIf { it.isActive }?.let { return it }
    val d = scope.async(Dispatchers.IO) { resolve() }
    inflight = d
    return d
  }

  /** Drops the cache (for example after settings changed or a run failed) and resolves again. */
  fun invalidateAndRefresh() {
    cached = null
    refresh()
  }

  /** Cached path, else waits up to 4 s for the in-flight resolution, else the best guess. */
  suspend fun current(): ResolvedPath {
    val s = settings()
    cached?.takeIf { compatible(it, s.privilegeMode) }?.let { return it }
    val awaited = withTimeoutOrNull(4_000L) { refresh().await() }
    return awaited ?: guess(s)
  }

  private fun compatible(p: ResolvedPath, mode: PrivilegeMode): Boolean =
    when (mode) {
      PrivilegeMode.AUTO -> true
      PrivilegeMode.SU_ONLY -> p.path == ShellPath.SU
      PrivilegeMode.DIRECT_ONLY -> p.path == ShellPath.DIRECT
      PrivilegeMode.GRPC_LOOPBACK -> p.path == ShellPath.GRPC
    }

  private fun guess(s: BridgeSettings): ResolvedPath =
    when (s.privilegeMode) {
      PrivilegeMode.DIRECT_ONLY -> ResolvedPath(ShellPath.DIRECT, s.suArgv)
      PrivilegeMode.GRPC_LOOPBACK -> ResolvedPath(ShellPath.GRPC, s.suArgv)
      else -> ResolvedPath(ShellPath.SU, s.suArgv)
    }

  private suspend fun resolve(): ResolvedPath? {
    val s = settings()
    if (s.errors().isNotEmpty()) return null
    var found: ResolvedPath? = null
    if (s.privilegeMode == PrivilegeMode.GRPC_LOOPBACK || s.privilegeMode == PrivilegeMode.AUTO) {
      if (GrpcReachabilityCheck.run()) found = ResolvedPath(ShellPath.GRPC, s.suArgv)
    }
    if (found == null && s.privilegeMode != PrivilegeMode.DIRECT_ONLY && s.privilegeMode != PrivilegeMode.GRPC_LOOPBACK) {
      found =
        withTimeoutOrNull(2_500L) {
          for (argv in suCandidates(s)) {
            val lines = ShellCheck.run(launcher, argv.trim().split(Regex(" +")), "id", 2_500L)
            if (lines != null && lines.any { it.contains("uid=0") }) {
              return@withTimeoutOrNull ResolvedPath(ShellPath.SU, argv)
            }
          }
          null
        }
    }
    if (found == null && s.privilegeMode != PrivilegeMode.SU_ONLY && s.privilegeMode != PrivilegeMode.GRPC_LOOPBACK) {
      found =
        withTimeoutOrNull(1_500L) {
          val lines =
            ShellCheck.run(launcher, listOf("sh"), "command -v ${s.cansendPath}", 1_500L)
          if (lines != null && lines.any { it.isNotBlank() }) {
            ResolvedPath(ShellPath.DIRECT, s.suArgv)
          } else null
        }
    }
    cached = found
    persist(found)
    return found
  }

  companion object {
    val SU_FORMS = listOf("su -c sh", "su 0 sh", "su")

    fun suCandidates(s: BridgeSettings): List<String> =
      if (s.suArgv != BridgeSettings.DEFAULT_SU) listOf(s.suArgv) else SU_FORMS
  }
}
