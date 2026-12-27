package com.example.s1keylite

import com.example.s1keylite.bridge.CanCommand
import com.example.s1keylite.bridge.CanSession
import com.example.s1keylite.bridge.CommandExecutor
import com.example.s1keylite.bridge.FrameResult
import com.example.s1keylite.bridge.OpenResult
import com.example.s1keylite.bridge.ResultText
import com.example.s1keylite.bridge.SenderSource
import com.example.s1keylite.model.LiteConfig
import com.example.s1keylite.model.RemoteOp
import com.example.s1keylite.model.ResultCode
import com.example.s1keylite.model.WakeReading
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Records the exact `6A1#...` frame text each send would put on the bus. */
class RecordingSession(private val frames: MutableList<String>) : CanSession {
  override suspend fun send(cmd: CanCommand): FrameResult {
    frames += "%03X#%s".format(cmd.canId, cmd.dataHex())
    return FrameResult.OK
  }

  override fun close() {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class LiteCommandCenterTest {
  private val frames = mutableListOf<String>()

  private fun TestScope.center(): CommandCenter {
    val executor =
      CommandExecutor(
        settings = { LiteConfig.SETTINGS },
        source = SenderSource { OpenResult.Opened(RecordingSession(frames)) },
        wake = FakeWake(WakeReading.AWAKE),
        nowMs = { testScheduler.currentTime },
      )
    return CommandCenter(execute = { op -> executor.run(op) }, scope = backgroundScope)
  }

  @Test
  fun `unlock lock boot each send exactly one correct frame`() = runTest {
    val c = center()
    c.runCommand(RemoteOp.UNLOCK)
    c.runCommand(RemoteOp.LOCK)
    c.runCommand(RemoteOp.BOOT)
    assertEquals(listOf("6A1#0100000000000000", "6A1#0200000000000000", "6A1#0500000000000000"), frames)
  }

  @Test
  fun `test sequence sends lock then unlock then boot frames`() = runTest {
    val out = center().runTestSequence()
    assertEquals(listOf("6A1#0200000000000000", "6A1#0100000000000000", "6A1#0500000000000000"), frames)
    assertEquals(3, out.size)
    assertTrue(out.all { it.code == ResultCode.SENT_APPEARS_AWAKE })
    assertEquals(2 * TestSequenceRunner.DEFAULT_DELAY_MS, testScheduler.currentTime)
  }

  @Test
  fun `submit routes through runCommand`() = runTest {
    val c = center()
    c.submit(RemoteOp.BOOT)
    runCurrent()
    assertEquals(listOf("6A1#0500000000000000"), frames)
    assertEquals("Boot: " + ResultText.text(ResultCode.SENT_APPEARS_AWAKE), c.state.value.lastResultText)
  }

  @Test
  fun `live fixed settings target vcan0`() {
    assertEquals("vcan0", LiteConfig.SETTINGS.canInterface)
    assertEquals(com.example.s1keylite.model.BridgeMode.LIVE_CAN, LiteConfig.SETTINGS.mode)
  }

  @Test
  fun `a second command while one runs is BUSY and sends nothing`() = runTest {
    val gate = CompletableDeferred<Unit>()
    val ops = mutableListOf<RemoteOp>()
    val c =
      CommandCenter(
        execute = { op ->
          ops += op
          gate.await()
          com.example.s1keylite.bridge.RunOutcome(ResultCode.SENT_APPEARS_AWAKE, 1, 1, WakeReading.AWAKE, WakeReading.AWAKE)
        },
        scope = backgroundScope,
      )
    val first = launch { c.runCommand(RemoteOp.UNLOCK) }
    runCurrent()
    assertTrue(c.state.value.busy)
    assertEquals(ResultCode.BUSY, c.runCommand(RemoteOp.LOCK).code)
    assertEquals(ResultCode.BUSY, c.runTestSequence().single().code)
    gate.complete(Unit)
    first.join()
    assertEquals(listOf(RemoteOp.UNLOCK), ops)
    assertFalse(c.state.value.busy)
  }

  @Test
  fun `paired means a key is provisioned and connections do not matter`() {
    val c = CommandCenter(execute = { error("unused") })
    assertFalse(c.state.value.paired)
    c.updateBle(connectedDevices = 1)
    assertFalse(c.state.value.paired)
    c.updateBle(keyProvisioned = true)
    assertTrue(c.state.value.paired)
    c.updateBle(connectedDevices = 0)
    assertTrue(c.state.value.paired)
    c.updateBle(pairingOpen = true)
    assertTrue(c.state.value.pairingOpen)
    c.updateBle(keyProvisioned = false, pairingOpen = false)
    assertFalse(c.state.value.paired)
    assertFalse(c.state.value.pairingOpen)
  }
}
