package com.example.s1keylite.ble

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Cancels a connection that has no verified command and is not the bound pairing session
 * [idleMs] after it connected, so an unauthenticated client cannot hold a connection slot.
 * Pure Kotlin: [delayFn], [isActive] and [cancel] are injected.
 */
class IdleConnectionPolicy(
  private val scope: CoroutineScope,
  private val delayFn: suspend (Long) -> Unit,
  private val isActive: (String) -> Boolean,
  private val cancel: (String) -> Unit,
  private val idleMs: Long = 10_000L,
) {
  private val jobs = ConcurrentHashMap<String, Job>()

  fun onConnect(addr: String) {
    val job =
      scope.launch {
        delayFn(idleMs)
        if (!isActive(addr)) cancel(addr)
      }
    jobs.put(addr, job)?.cancel()
  }

  fun onDisconnect(addr: String) {
    jobs.remove(addr)?.cancel()
  }

  fun clear() {
    jobs.keys.toList().forEach { jobs.remove(it)?.cancel() }
  }
}
