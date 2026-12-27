package com.example

import com.example.auth.InMemoryKeyVault
import com.example.auth.KeyAuthEngine
import com.example.ble.CommandPipeline
import com.example.ble.PipelineEvent
import com.example.ble.RunFunction
import com.example.bridge.CanCommand
import com.example.bridge.RunOutcome
import com.example.model.BridgeSettings
import com.example.model.RemoteOp
import com.example.model.ResultCode
import com.example.model.StatusFrame
import com.example.model.StatusState
import com.example.ui.screens.isLockTestEnabled
import com.example.model.WakeReading
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CommandPipelineTest {
  private var now = 1_000L
  private val vault = InMemoryKeyVault().apply { provision(ByteArray(32) { (it + 7).toByte() }) }
  private val counters = FakeCounterStore()
  private val engine = KeyAuthEngine(vault, counters, { now })
  private val a = "AA:00:00:00:00:01"
  private val b = "AA:00:00:00:00:02"

  private data class Emitted(val address: String, val frame: StatusFrame, val notify: Boolean)

  private val emitted = mutableListOf<Emitted>()
  private val events = mutableListOf<PipelineEvent>()
  private val lockouts = mutableListOf<String>()
  private var executed = 0
  private var settings = BridgeSettings()

  private val okRun: RunFunction = { op, onRunning ->
    executed++
    onRunning(WakeReading.AWAKE, 30)
    RunOutcome(ResultCode.SENT_APPEARS_AWAKE, 30, 30, WakeReading.AWAKE, WakeReading.AWAKE)
  }

  private fun pipeline(run: RunFunction = okRun, eng: KeyAuthEngine = engine) =
    CommandPipeline(
      engine = eng,
      settings = { settings },
      execute = run,
      clock = { now },
      emit = { addr, f, n -> emitted += Emitted(addr, f, n) },
      log = { events += it },
      onLockoutStarted = { lockouts += it },
    )

  private fun signed(address: String, counter: Long, op: RemoteOp = RemoteOp.UNLOCK): ByteArray =
    engine.buildSignedPayload(engine.issueChallenge(address), op, counter)

  private fun lastDone(address: String) = emitted.last { it.address == address && it.frame.state == StatusState.DONE }.frame

  @Test
  fun `accepted unlock runs, reports RUNNING then DONE and releases the lock`() = runTest {
    val p = pipeline()
    val code = p.handleWrite(a, signed(a, 1))
    assertEquals(ResultCode.SENT_APPEARS_AWAKE, code)
    assertEquals(listOf(StatusState.RUNNING, StatusState.DONE), emitted.map { it.frame.state })
    assertEquals(ResultCode.SENT_APPEARS_AWAKE.wire, lastDone(a).result)
    assertEquals(30, lastDone(a).framesSent)
    assertFalse(p.isBusy)
    assertEquals(1L, counters.value)
    val e = events.last()
    assertTrue(e.persist)
    assertEquals(1L, e.counter)
    assertFalse(e.detail.lowercase().contains("unlocked"))
  }

  @Test
  fun `BUSY leaves nonce, counter and strikes untouched`() = runTest {
    val gate = CompletableDeferred<Unit>()
    val p = pipeline({ _, onRunning ->
      onRunning(WakeReading.AWAKE, 30)
      gate.await()
      RunOutcome(ResultCode.SENT_APPEARS_AWAKE, 30, 30, WakeReading.AWAKE, WakeReading.AWAKE)
    })
    val pa = signed(a, 1)
    val pb = signed(b, 2)
    val first = launch { p.handleWrite(a, pa) }
    runCurrent()
    assertTrue(p.isBusy)
    assertEquals(ResultCode.BUSY, p.handleWrite(b, pb))
    assertEquals(ResultCode.BUSY.wire, lastDone(b).result)
    assertEquals(1L, engine.lastAcceptedCounter)
    gate.complete(Unit)
    first.join()
    assertEquals(0L, engine.lockoutRemainingMs(b))
    // b's nonce and counter were not burned by the BUSY rejection
    assertEquals(ResultCode.SENT_APPEARS_AWAKE, p.handleWrite(b, pb))
    assertEquals(2L, engine.lastAcceptedCounter)
  }

  @Test
  fun `every rejection maps to its status byte`() = runTest {
    val p = pipeline()
    val badTag = signed("c3", 1).also { it[12] = (it[12].toInt() xor 1).toByte() }
    val noNonce = ByteArray(20).also { it[0] = 1 } // opcode valid, no nonce issued for this address
    val cases =
      listOf(
        Triple("c1", ByteArray(19), ResultCode.BAD_PAYLOAD),
        Triple("c2", noNonce, ResultCode.REPLAY_REJECTED),
        Triple("c3", badTag, ResultCode.AUTH_FAILED),
      )
    for ((addr, payload, expected) in cases) {
      assertEquals(expected, p.handleWrite(addr, payload))
      assertEquals(expected.wire, lastDone(addr).result)
    }
  }

  @Test
  fun `not provisioned and revoked`() = runTest {
    val empty = KeyAuthEngine(InMemoryKeyVault(), FakeCounterStore(), { now })
    val p = pipeline(eng = empty)
    assertEquals(ResultCode.NOT_PROVISIONED_OR_REVOKED, p.handleWrite(a, ByteArray(20).also { it[0] = 1 }))
    val p2 = pipeline()
    val payload = signed(b, 1)
    engine.setRevoked(true)
    assertEquals(ResultCode.NOT_PROVISIONED_OR_REVOKED, p2.handleWrite(b, payload))
  }

  @Test
  fun `LOCK disabled gives OPCODE_DISABLED after auth, counter consumed, nothing executed`() = runTest {
    val p = pipeline()
    assertEquals(ResultCode.OPCODE_DISABLED, p.handleWrite(a, signed(a, 4, RemoteOp.LOCK)))
    assertEquals(0, executed)
    assertEquals(4L, engine.lastAcceptedCounter)
    assertEquals(ResultCode.OPCODE_DISABLED.wire, lastDone(a).result)
    assertFalse(p.isBusy)
    assertTrue(events.last().persist)
  }

  @Test
  fun `LOCK enabled executes`() = runTest {
    settings = BridgeSettings(enabledOps = setOf(RemoteOp.UNLOCK, RemoteOp.LOCK))
    val p = pipeline()
    assertEquals(ResultCode.SENT_APPEARS_AWAKE, p.handleWrite(a, signed(a, 1, RemoteOp.LOCK)))
    assertEquals(1, executed)
  }

  @Test
  fun `lock self-test targets LOCK and yields frame 6A1 02 through the pipeline`() = runTest {
    settings = BridgeSettings(enabledOps = setOf(RemoteOp.UNLOCK, RemoteOp.LOCK))
    val ops = mutableListOf<RemoteOp>()
    val p = pipeline({ op, onRunning ->
      ops += op
      onRunning(WakeReading.AWAKE, 1)
      RunOutcome(ResultCode.SENT_APPEARS_AWAKE, 1, 1, WakeReading.AWAKE, WakeReading.AWAKE)
    })
    assertEquals(ResultCode.SENT_APPEARS_AWAKE, p.handleWrite(a, signed(a, 1, RemoteOp.LOCK)))
    assertEquals(listOf(RemoteOp.LOCK), ops)
    assertEquals("6A1#0200000000000000", CanCommand.forOp(ops.single()).let { "%X#%s".format(it.canId, it.dataHex()) })
  }

  @Test
  fun `lock test button is enabled only when LOCK is in the saved enabledOps`() {
    assertFalse(isLockTestEnabled(BridgeSettings()))
    assertFalse(isLockTestEnabled(BridgeSettings(enabledOps = setOf(RemoteOp.UNLOCK, RemoteOp.BOOT))))
    assertTrue(isLockTestEnabled(BridgeSettings(enabledOps = setOf(RemoteOp.UNLOCK, RemoteOp.LOCK))))
  }

  @Test
  fun `counter persist failure gives INTERNAL_ERROR and executes nothing`() = runTest {
    counters.failCommit = true
    val p = pipeline()
    assertEquals(ResultCode.INTERNAL_ERROR, p.handleWrite(a, signed(a, 1)))
    assertEquals(0, executed)
    assertEquals(0L, engine.lastAcceptedCounter)
    assertEquals(ResultCode.INTERNAL_ERROR.wire, lastDone(a).result)
    assertFalse(p.isBusy)
  }

  @Test
  fun `non strike rejections never lock out`() = runTest {
    val p = pipeline()
    repeat(20) { p.handleWrite(a, ByteArray(19)) }
    settings = BridgeSettings()
    repeat(3) { p.handleWrite(a, signed(a, (it + 1).toLong(), RemoteOp.LOCK)) } // OPCODE_DISABLED
    assertEquals(0L, engine.lockoutRemainingMs(a))
    assertTrue(lockouts.isEmpty())
  }

  @Test
  fun `five bad tags start a lockout once and cancel the connection`() = runTest {
    val p = pipeline()
    repeat(5) {
      val bad = signed(a, 1).also { it[10] = (it[10].toInt() xor 1).toByte() }
      p.handleWrite(a, bad)
    }
    assertEquals(listOf(a), lockouts)
    assertTrue(events.any { it.detail.contains("lockout started") && it.persist })
    val code = p.handleWrite(a, signed(a, 1))
    assertEquals(ResultCode.RATE_LIMITED, code)
    assertEquals(ResultCode.SENT_APPEARS_AWAKE, p.handleWrite(b, signed(b, 1)))
  }

  @Test
  fun `repeated rejections are coalesced to one notify and one log per 5 s`() = runTest {
    val p = pipeline()
    repeat(3) { p.handleWrite(a, ByteArray(19)) }
    assertEquals(listOf(true, false, false), emitted.map { it.notify })
    assertEquals(1, events.size)
    assertEquals(ResultCode.BAD_PAYLOAD.wire, lastDone(a).result) // Status read stays current
    now += 5_000L
    p.handleWrite(a, ByteArray(19))
    assertEquals(2, events.size)
    assertTrue(events.last().detail.contains("+2 more"))
    assertTrue(events.none { it.persist })
  }

  @Test
  fun `coalescing is per address`() = runTest {
    val p = pipeline()
    p.handleWrite(a, ByteArray(19))
    p.handleWrite(b, ByteArray(19))
    assertEquals(listOf(true, true), emitted.map { it.notify })
  }

  @Test
  fun `cancelled run reports CANCELLED and releases the lock`() = runTest {
    val p = pipeline({ _, onRunning ->
      onRunning(WakeReading.AWAKE, 30)
      awaitCancellation()
    })
    val payload = signed(a, 1)
    val job = launch { p.handleWrite(a, payload) }
    runCurrent()
    assertTrue(p.isBusy)
    job.cancel()
    runCurrent()
    assertFalse(p.isBusy)
    assertEquals(ResultCode.CANCELLED.wire, lastDone(a).result)
  }

  @Test
  fun `executor exception gives INTERNAL_ERROR and releases the lock`() = runTest {
    val p = pipeline({ _, _ -> throw IllegalStateException("boom") })
    assertEquals(ResultCode.INTERNAL_ERROR, p.handleWrite(a, signed(a, 1)))
    assertFalse(p.isBusy)
  }

  @Test
  fun `asleep result is reported, never plain success`() = runTest {
    val p = pipeline({ _, onRunning ->
      onRunning(WakeReading.ASLEEP, 30)
      RunOutcome(ResultCode.SENT_APPEARS_ASLEEP, 30, 30, WakeReading.ASLEEP, WakeReading.ASLEEP)
    })
    assertEquals(ResultCode.SENT_APPEARS_ASLEEP, p.handleWrite(a, signed(a, 1)))
    assertEquals(WakeReading.ASLEEP.wire, lastDone(a).wakeBefore.wire)
    assertTrue(events.last().detail.contains("asleep"))
  }
}
