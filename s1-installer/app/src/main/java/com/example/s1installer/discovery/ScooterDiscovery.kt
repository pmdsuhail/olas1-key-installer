package com.example.s1installer.discovery

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** IPv4-only /24 sweep for the scooter daemon (TCP 50005) with bounded concurrency and early exit. */
object ScooterDiscovery {
  private const val PORT = 50005
  private const val PROBE_TIMEOUT_MS = 350
  private const val MAX_CONCURRENT_PROBES = 24

  /** [subnetPrefix] is e.g. "192.168.43" (no trailing dot). Returns the first responding IP, or null. */
  suspend fun sweep(subnetPrefix: String): String? = coroutineScope {
    val semaphore = Semaphore(MAX_CONCURRENT_PROBES)
    val found = AtomicBoolean(false)
    val winner = CompletableDeferred<String?>()

    val jobs = (2..254).map { host ->
      launch(Dispatchers.IO) {
        if (found.get()) return@launch
        semaphore.withPermit {
          if (found.get()) return@withPermit
          val ip = "$subnetPrefix.$host"
          if (testPort(ip) && found.compareAndSet(false, true)) {
            winner.complete(ip)
          }
        }
      }
    }

    val watcher = launch {
      jobs.joinAll()
      if (!winner.isCompleted) winner.complete(null)
    }

    val result = winner.await()
    watcher.cancel()
    coroutineContext.cancelChildren()
    result
  }

  private suspend fun testPort(ip: String): Boolean = withContext(Dispatchers.IO) {
    try {
      Socket().use { it.connect(InetSocketAddress(ip, PORT), PROBE_TIMEOUT_MS) }
      true
    } catch (_: Throwable) {
      false
    }
  }
}
