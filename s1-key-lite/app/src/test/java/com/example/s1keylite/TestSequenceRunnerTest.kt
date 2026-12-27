package com.example.s1keylite

import com.example.s1keylite.bridge.RunOutcome
import com.example.s1keylite.model.RemoteOp
import com.example.s1keylite.model.ResultCode
import com.example.s1keylite.model.WakeReading
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TestSequenceRunnerTest {
  private fun ok(op: RemoteOp) =
    RunOutcome(ResultCode.SENT_APPEARS_AWAKE, 1, 1, WakeReading.AWAKE, WakeReading.AWAKE, op.name)

  @Test
  fun `runs lock then unlock then boot in that order`() = runTest {
    val calls = mutableListOf<RemoteOp>()
    val out = TestSequenceRunner().run { op -> calls += op; ok(op) }
    assertEquals(listOf(RemoteOp.LOCK, RemoteOp.UNLOCK, RemoteOp.BOOT), calls)
    assertEquals(listOf("LOCK", "UNLOCK", "BOOT"), out.map { it.note })
  }

  @Test
  fun `sequence constant is lock unlock boot`() {
    assertEquals(listOf(RemoteOp.LOCK, RemoteOp.UNLOCK, RemoteOp.BOOT), TestSequenceRunner.SEQUENCE)
  }

  @Test
  fun `each step starts only after the previous one finished plus the delay`() = runTest {
    val starts = mutableListOf<Pair<RemoteOp, Long>>()
    val runner = TestSequenceRunner(delayMs = 1_500L)
    runner.run { op ->
      starts += op to testScheduler.currentTime
      delay(200L) // the command itself takes 200 ms
      ok(op)
    }
    assertEquals(
      listOf(RemoteOp.LOCK to 0L, RemoteOp.UNLOCK to 1_700L, RemoteOp.BOOT to 3_400L),
      starts,
    )
  }

  @Test
  fun `unlock does not start before the delay elapses`() = runTest {
    val calls = mutableListOf<RemoteOp>()
    val job = launch { TestSequenceRunner(delayMs = 1_000L).run { op -> calls += op; ok(op) } }
    runCurrent()
    assertEquals(listOf(RemoteOp.LOCK), calls)
    advanceTimeBy(999L)
    assertEquals(listOf(RemoteOp.LOCK), calls)
    advanceTimeBy(2L)
    assertEquals(listOf(RemoteOp.LOCK, RemoteOp.UNLOCK), calls)
    job.join()
    assertEquals(listOf(RemoteOp.LOCK, RemoteOp.UNLOCK, RemoteOp.BOOT), calls)
  }

  @Test
  fun `injected pause gets the configured delay twice`() = runTest {
    val pauses = mutableListOf<Long>()
    TestSequenceRunner(delayMs = 42L, pause = { pauses += it }).run { ok(it) }
    assertEquals(listOf(42L, 42L), pauses)
  }

  @Test
  fun `a failed lock does not stop unlock and boot`() = runTest {
    val calls = mutableListOf<RemoteOp>()
    val out =
      TestSequenceRunner().run { op ->
        calls += op
        if (op == RemoteOp.LOCK) RunOutcome(ResultCode.NO_PRIVILEGE, 0, 1, WakeReading.AWAKE, WakeReading.AWAKE)
        else ok(op)
      }
    assertEquals(listOf(RemoteOp.LOCK, RemoteOp.UNLOCK, RemoteOp.BOOT), calls)
    assertEquals(
      listOf(ResultCode.NO_PRIVILEGE, ResultCode.SENT_APPEARS_AWAKE, ResultCode.SENT_APPEARS_AWAKE),
      out.map { it.code },
    )
  }

  @Test
  fun `a throwing step is recorded as INTERNAL_ERROR and the rest still run`() = runTest {
    val calls = mutableListOf<RemoteOp>()
    val out =
      TestSequenceRunner().run { op ->
        calls += op
        if (op == RemoteOp.UNLOCK) throw IllegalStateException("boom")
        ok(op)
      }
    assertEquals(listOf(RemoteOp.LOCK, RemoteOp.UNLOCK, RemoteOp.BOOT), calls)
    assertEquals(ResultCode.INTERNAL_ERROR, out[1].code)
  }
}
