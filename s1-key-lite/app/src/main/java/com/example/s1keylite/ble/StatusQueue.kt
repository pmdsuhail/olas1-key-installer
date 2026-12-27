package com.example.s1keylite.ble

import com.example.s1keylite.model.StatusFrame
import com.example.s1keylite.model.StatusState

/**
 * Per-connection notification queue. Android 10 allows the next `notifyCharacteristicChanged`
 * for a device only after `onNotificationSent` for the previous one.
 *
 * - At most 2 pending frames.
 * - A new frame replaces a pending RUNNING frame that has not been sent (RUNNING or DONE).
 * - The next send happens only from [onNotificationSent], or from [tick] after a 1 s stall.
 *
 * [send] returns false if the frame could not be handed to the stack.
 */
class StatusQueue(
  private val clock: () -> Long,
  private val send: (ByteArray) -> Boolean,
) {
  private val pending = ArrayDeque<StatusFrame>()
  private var inFlight = false
  private var sentAt = 0L

  @Synchronized
  fun enqueue(frame: StatusFrame) {
    val idx = pending.indexOfFirst { it.state == StatusState.RUNNING }
    if (idx >= 0) {
      pending[idx] = frame
    } else {
      pending.addLast(frame)
      while (pending.size > MAX_PENDING) pending.removeFirst()
    }
    pump()
  }

  @Synchronized
  fun onNotificationSent() {
    inFlight = false
    pump()
  }

  /** Call periodically. Drops a stalled head after 1 s. */
  @Synchronized
  fun tick() {
    if (inFlight && clock() - sentAt >= STALL_MS) {
      inFlight = false
      pump()
    }
  }

  @Synchronized
  fun clear() {
    pending.clear()
    inFlight = false
  }

  @get:Synchronized
  val pendingCount: Int
    get() = pending.size

  private fun pump() {
    while (!inFlight && pending.isNotEmpty()) {
      val next = pending.removeFirst()
      sentAt = clock()
      if (send(next.encode())) {
        inFlight = true
      }
    }
  }

  companion object {
    const val MAX_PENDING = 2
    const val STALL_MS = 1_000L
  }
}
