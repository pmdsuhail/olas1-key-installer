package com.example.s1keylite

import com.example.s1keylite.ble.StatusQueue
import com.example.s1keylite.model.RemoteOp
import com.example.s1keylite.model.ResultCode
import com.example.s1keylite.model.StatusFrame
import com.example.s1keylite.model.StatusState
import com.example.s1keylite.model.WakeReading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusQueueTest {
  private var now = 0L
  private val sent = mutableListOf<StatusFrame>()
  private var accept = true
  private val q = StatusQueue({ now }) { bytes ->
    if (accept) sent += StatusFrame.decode(bytes)!!
    accept
  }

  private val running = StatusFrame.running(RemoteOp.UNLOCK, WakeReading.AWAKE, 30)
  private val done = StatusFrame.done(ResultCode.SENT_APPEARS_AWAKE, RemoteOp.UNLOCK.wire)

  @Test
  fun `first frame is sent at once`() {
    q.enqueue(running)
    assertEquals(listOf(StatusState.RUNNING), sent.map { it.state })
  }

  @Test
  fun `next frame waits for onNotificationSent`() {
    q.enqueue(running)
    q.enqueue(done)
    assertEquals(1, sent.size)
    q.onNotificationSent()
    assertEquals(listOf(StatusState.RUNNING, StatusState.DONE), sent.map { it.state })
  }

  @Test
  fun `DONE replaces an unsent RUNNING`() {
    q.enqueue(StatusFrame.done(ResultCode.BUSY, 0)) // in flight
    q.enqueue(running) // queued
    q.enqueue(done) // replaces the queued RUNNING
    assertEquals(1, q.pendingCount)
    q.onNotificationSent()
    assertEquals(listOf(ResultCode.BUSY.wire, ResultCode.SENT_APPEARS_AWAKE.wire), sent.map { it.result })
  }

  @Test
  fun `a new RUNNING replaces an unsent RUNNING`() {
    q.enqueue(done) // in flight
    q.enqueue(running)
    q.enqueue(running.copy(framesPlanned = 1))
    assertEquals(1, q.pendingCount)
  }

  @Test
  fun `at most two pending frames`() {
    q.enqueue(done) // in flight
    repeat(5) { q.enqueue(StatusFrame.done(ResultCode.BUSY, 0)) }
    assertEquals(StatusQueue.MAX_PENDING, q.pendingCount)
  }

  @Test
  fun `stalled head is dropped after 1 s`() {
    q.enqueue(running)
    q.enqueue(done)
    now = 999L
    q.tick()
    assertEquals(1, sent.size)
    now = 1_000L
    q.tick()
    assertEquals(2, sent.size)
    assertEquals(StatusState.DONE, sent.last().state)
  }

  @Test
  fun `failed hand off does not block the queue`() {
    accept = false
    q.enqueue(running)
    accept = true
    q.enqueue(done)
    assertTrue(sent.isNotEmpty())
  }
}
