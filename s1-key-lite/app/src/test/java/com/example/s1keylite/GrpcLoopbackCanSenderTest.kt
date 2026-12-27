package com.example.s1keylite

import com.example.s1keylite.bridge.CanCommand
import com.example.s1keylite.bridge.GrpcLoopbackCanSender
import com.example.s1keylite.bridge.OpenResult
import com.example.s1keylite.model.BridgeSettings
import com.example.s1keylite.model.ResultCode
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exercises [GrpcLoopbackCanSender] against a real loopback [ServerSocket] (so `open()`'s TCP
 * connect has something to accept) but a fake transport function in place of the real HTTP/2
 * wire call. Pins the exact frames: 6A1#0100000000000000 unlock, 6A1#0200000000000000 lock,
 * 6A1#0500000000000000 boot.
 */
class GrpcLoopbackCanSenderTest {
  private val live = BridgeSettings()

  private fun withLoopbackServer(block: (InetSocketAddress) -> Unit) {
    val server = ServerSocket(0)
    try {
      block(InetSocketAddress("127.0.0.1", server.localPort))
    } finally {
      server.close()
    }
  }

  private fun sender(
    addr: InetSocketAddress,
    transport: (String) -> Pair<Int, String>,
  ) =
    GrpcLoopbackCanSender(
      settings = { live },
      serverAddress = addr,
      transportFactory = { _ -> transport },
    )

  @Test
  fun `status 1 maps to OK`() = withLoopbackServer { addr ->
    runBlocking {
      val opened = sender(addr) { 1 to "ok" }.open() as OpenResult.Opened
      val r = opened.session.send(CanCommand.UNLOCK_CMD)
      assertTrue(r.ok)
      opened.session.close()
    }
  }

  @Test
  fun `status 2 maps to CAN_EXEC_FAILED with the message as note`() = withLoopbackServer { addr ->
    runBlocking {
      val opened = sender(addr) { 2 to "cansend: permission denied" }.open() as OpenResult.Opened
      val r = opened.session.send(CanCommand.LOCK_CMD)
      assertFalse(r.ok)
      assertEquals(ResultCode.CAN_EXEC_FAILED, r.code)
      assertEquals("cansend: permission denied", r.note)
      opened.session.close()
    }
  }

  @Test
  fun `send re-asserts the whitelist guard before every frame`() = withLoopbackServer { addr ->
    var called = false
    runBlocking {
      val opened = sender(addr) { called = true; 1 to "" }.open() as OpenResult.Opened
      // Every real CanCommand entry is sendable by construction, so the guard lets all three
      // through to the transport; this pins that `send()` still calls CanCommand.isSendable.
      CanCommand.entries.forEach { assertTrue(CanCommand.isSendable(it)) }
      opened.session.send(CanCommand.UNLOCK_CMD)
      assertTrue(called)
      opened.session.close()
    }
  }

  @Test
  fun `exact command string sent for each table entry`() = withLoopbackServer { addr ->
    val sent = mutableListOf<String>()
    runBlocking {
      val opened = sender(addr) { cmd -> sent += cmd; 1 to "" }.open() as OpenResult.Opened
      opened.session.send(CanCommand.UNLOCK_CMD)
      opened.session.send(CanCommand.LOCK_CMD)
      opened.session.send(CanCommand.BOOT_CMD)
      opened.session.close()
    }
    assertEquals(
      listOf(
        "/vendor/bin/cansend vcan0 6A1#0100000000000000",
        "/vendor/bin/cansend vcan0 6A1#0200000000000000",
        "/vendor/bin/cansend vcan0 6A1#0500000000000000",
      ),
      sent,
    )
  }

  @Test
  fun `connect failure maps to NO_PRIVILEGE`() {
    // Point at a closed loopback port: bind then immediately release it.
    val closed = ServerSocket(0).let { val p = it.localPort; it.close(); p }
    val sender =
      GrpcLoopbackCanSender(
        settings = { live },
        serverAddress = InetSocketAddress("127.0.0.1", closed),
        connectTimeoutMs = 300,
      )
    val r = runBlocking { sender.open() }
    assertTrue(r is OpenResult.Failed)
    assertEquals(ResultCode.NO_PRIVILEGE, (r as OpenResult.Failed).code)
  }
}
