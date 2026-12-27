package com.example.s1keylite

import com.example.s1keylite.bridge.CanCommand
import com.example.s1keylite.bridge.CanSession
import com.example.s1keylite.bridge.CommandExecutor
import com.example.s1keylite.bridge.DryRunCanSender
import com.example.s1keylite.bridge.FrameResult
import com.example.s1keylite.bridge.OpenResult
import com.example.s1keylite.bridge.RunGuard
import com.example.s1keylite.bridge.SenderSource
import com.example.s1keylite.bridge.WakeState
import com.example.s1keylite.model.AsleepPolicy
import com.example.s1keylite.model.BridgeMode
import com.example.s1keylite.model.BridgeSettings
import com.example.s1keylite.model.RemoteOp
import com.example.s1keylite.model.ResultCode
import com.example.s1keylite.model.WakeReading
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeSession(
  private val clock: () -> Long,
  private val result: (Int) -> FrameResult = { FrameResult.OK },
  private val stallMs: Map<Int, Long> = emptyMap(),
) : CanSession {
  val times = mutableListOf<Long>()
  var closed = false

  override suspend fun send(cmd: CanCommand): FrameResult {
    val i = times.size
    times += clock()
    stallMs[i]?.let { delay(it) }
    return result(i)
  }

  override fun close() {
    closed = true
  }
}

class FakeWake(private vararg val readings: WakeReading) : WakeState {
  var reads = 0

  override fun read(): WakeReading = readings[minOf(reads++, readings.size - 1)]
}

class CountingGuard : RunGuard {
  var acquired = 0
  var released = 0

  override fun acquire() {
    acquired++
  }

  override fun release() {
    released++
  }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CommandExecutorTest {
  private val live = BridgeSettings(mode = BridgeMode.LIVE_CAN)

  private fun TestScope.executor(
    session: FakeSession?,
    wake: WakeState = FakeWake(WakeReading.AWAKE),
    settings: BridgeSettings = live,
    guard: CountingGuard = CountingGuard(),
    open: OpenResult? = null,
    source: SenderSource? = null,
  ) =
    CommandExecutor(
      settings = { settings },
      source = source ?: SenderSource { open ?: OpenResult.Opened(session!!) },
      wake = wake,
      guard = guard,
      nowMs = { testScheduler.currentTime },
    )

  // The CAN table now has only single-frame (repeat=1) commands (unlock, lock, boot — see
  // bridge/CanCommand.kt). The old 30-frame/100ms unlock tests, the mid-run cancel test (which
  // needed several frames in flight to cancel between them) and the "three consecutive
  // failures" test (which needs more than one frame to exercise MAX_CONSECUTIVE_FAILURES) no
  // longer have a real command to exercise them and are removed. The re-anchor/timing logic in
  // CommandExecutor is kept for a future multi-frame command even though none exists today.

  @Test
  fun `unlock sends exactly one frame at t0`() = runTest {
    val s = FakeSession({ testScheduler.currentTime })
    val out = executor(s).run(RemoteOp.UNLOCK)
    assertEquals(listOf(0L), s.times)
    assertEquals(ResultCode.SENT_APPEARS_AWAKE, out.code)
    assertEquals(1, out.framesSent)
    assertTrue(s.closed)
  }

  @Test
  fun `lock sends exactly one frame`() = runTest {
    val s = FakeSession({ testScheduler.currentTime })
    val out = executor(s).run(RemoteOp.LOCK)
    assertEquals(listOf(0L), s.times)
    assertEquals(1, out.framesPlanned)
  }

  @Test
  fun `boot sends exactly one frame`() = runTest {
    val s = FakeSession({ testScheduler.currentTime })
    val out = executor(s).run(RemoteOp.BOOT)
    assertEquals(listOf(0L), s.times)
    assertEquals(1, out.framesPlanned)
    assertEquals(ResultCode.SENT_APPEARS_AWAKE, out.code)
  }

  @Test
  fun `cancel before the single frame sends closes the session and releases the guard`() = runTest {
    val s = FakeSession({ testScheduler.currentTime }, stallMs = mapOf(0 to 1_000L))
    val guard = CountingGuard()
    val ex = executor(s, guard = guard)
    val job = launch { ex.run(RemoteOp.UNLOCK) }
    runCurrent()
    job.cancel()
    runCurrent()
    assertTrue(s.closed)
    assertEquals(1, guard.acquired)
    assertEquals(1, guard.released)
  }

  @Test
  fun `the one frame failing aborts with CAN_EXEC_FAILED`() = runTest {
    val s = FakeSession({ testScheduler.currentTime }, { FrameResult(false, ResultCode.CAN_EXEC_FAILED, "x") })
    val out = executor(s).run(RemoteOp.UNLOCK)
    assertEquals(1, s.times.size)
    assertEquals(ResultCode.CAN_EXEC_FAILED, out.code)
    assertEquals(0, out.framesSent)
  }

  @Test
  fun `first frame no privilege passes through`() = runTest {
    val s = FakeSession({ testScheduler.currentTime }, { FrameResult(false, ResultCode.NO_PRIVILEGE) })
    assertEquals(ResultCode.NO_PRIVILEGE, executor(s).run(RemoteOp.UNLOCK).code)
  }

  @Test
  fun `wake combinations map to result codes`() = runTest {
    val table =
      listOf(
        Triple(WakeReading.AWAKE, WakeReading.AWAKE, ResultCode.SENT_APPEARS_AWAKE),
        Triple(WakeReading.AWAKE, WakeReading.ASLEEP, ResultCode.SENT_APPEARS_ASLEEP),
        Triple(WakeReading.ASLEEP, WakeReading.AWAKE, ResultCode.SENT_APPEARS_ASLEEP),
        Triple(WakeReading.ASLEEP, WakeReading.ASLEEP, ResultCode.SENT_APPEARS_ASLEEP),
        Triple(WakeReading.UNKNOWN, WakeReading.AWAKE, ResultCode.SENT_WAKE_UNKNOWN),
        Triple(WakeReading.AWAKE, WakeReading.UNKNOWN, ResultCode.SENT_WAKE_UNKNOWN),
        Triple(WakeReading.UNKNOWN, WakeReading.UNKNOWN, ResultCode.SENT_WAKE_UNKNOWN),
      )
    for ((b, a, expected) in table) {
      val s = FakeSession({ testScheduler.currentTime })
      val out = executor(s, wake = FakeWake(b, a)).run(RemoteOp.LOCK)
      assertEquals("$b/$a", expected, out.code)
      assertEquals(b, out.wakeBefore)
      assertEquals(a, out.wakeAfter)
    }
  }

  @Test
  fun `REFUSE policy sends nothing when asleep`() = runTest {
    var opened = 0
    val out =
      executor(
          session = null,
          wake = FakeWake(WakeReading.ASLEEP),
          settings = live.copy(asleepPolicy = AsleepPolicy.REFUSE),
          source = SenderSource { opened++; OpenResult.Failed(ResultCode.INTERNAL_ERROR) },
        )
        .run(RemoteOp.UNLOCK)
    assertEquals(ResultCode.REFUSED_ASLEEP, out.code)
    assertEquals(0, opened)
  }

  @Test
  fun `REFUSE policy still sends when awake`() = runTest {
    val s = FakeSession({ testScheduler.currentTime })
    val out = executor(s, settings = live.copy(asleepPolicy = AsleepPolicy.REFUSE)).run(RemoteOp.LOCK)
    assertEquals(ResultCode.SENT_APPEARS_AWAKE, out.code)
  }

  @Test
  fun `SEND_ANYWAY with asleep reports asleep, not success`() = runTest {
    val s = FakeSession({ testScheduler.currentTime })
    val out = executor(s, wake = FakeWake(WakeReading.ASLEEP, WakeReading.ASLEEP)).run(RemoteOp.UNLOCK)
    assertEquals(1, out.framesSent)
    assertEquals(ResultCode.SENT_APPEARS_ASLEEP, out.code)
  }

  @Test
  fun `dry run gives DRY_RUN_OK on the same timeline`() = runTest {
    val ex =
      CommandExecutor(
        settings = { BridgeSettings() },
        source = SenderSource { DryRunCanSender().open() },
        wake = FakeWake(WakeReading.AWAKE),
        nowMs = { testScheduler.currentTime },
      )
    val out = ex.run(RemoteOp.UNLOCK)
    assertEquals(ResultCode.DRY_RUN_OK, out.code)
    assertEquals(1, out.framesSent)
    assertEquals(0L, testScheduler.currentTime)
  }

  @Test
  fun `overall 10 s cap gives TIMEOUT and closes the session`() = runTest {
    val s = FakeSession({ testScheduler.currentTime }, stallMs = mapOf(0 to 60_000L))
    val out = executor(s).run(RemoteOp.UNLOCK)
    assertEquals(ResultCode.TIMEOUT, out.code)
    assertTrue(s.closed)
  }

  @Test
  fun `open failure is reported with its code`() = runTest {
    val out = executor(null, open = OpenResult.Failed(ResultCode.NO_PRIVILEGE, "no su")).run(RemoteOp.UNLOCK)
    assertEquals(ResultCode.NO_PRIVILEGE, out.code)
    assertEquals(0, out.framesSent)
  }

  @Test
  fun `onRunning fires once with planned count and wake lock is balanced`() = runTest {
    val s = FakeSession({ testScheduler.currentTime })
    val guard = CountingGuard()
    val calls = mutableListOf<Pair<WakeReading, Int>>()
    executor(s, guard = guard).run(RemoteOp.UNLOCK) { w, n -> calls += w to n }
    assertEquals(listOf(WakeReading.AWAKE to 1), calls)
    assertEquals(1, guard.acquired)
    assertEquals(1, guard.released)
  }
}
