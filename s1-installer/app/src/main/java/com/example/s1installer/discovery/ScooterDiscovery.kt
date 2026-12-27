package com.example.s1installer.discovery

import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/** IPv4-only /24 sweep for the scooter's gRPC daemon (TCP 50005). */
object ScooterDiscovery {
  private const val PORT = 50005
  private const val PROBE_TIMEOUT_MS = 350

  /** [subnetPrefix] is e.g. "192.168.43" (no trailing dot). Returns the first responding IP, or null. */
  suspend fun sweep(subnetPrefix: String): String? = coroutineScope {
    (2..254)
      .map { host ->
        async(Dispatchers.IO) {
          val ip = "$subnetPrefix.$host"
          if (testPort(ip)) ip else null
        }
      }
      .awaitAll()
      .firstNotNullOfOrNull { it }
  }

  private suspend fun testPort(ip: String): Boolean = withContext(Dispatchers.IO) {
    try {
      Socket().use { it.connect(InetSocketAddress(ip, PORT), PROBE_TIMEOUT_MS) }
      true
    } catch (_: Exception) {
      false
    }
  }
}
