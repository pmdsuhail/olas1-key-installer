package com.example

import com.example.bridge.CanCommand
import com.example.bridge.CanFailureClassifier
import com.example.bridge.FrameResult
import com.example.bridge.OpenResult
import com.example.bridge.ProcessLauncher
import com.example.bridge.ShellCanSender
import com.example.bridge.ShellPath
import com.example.bridge.ShellProcess
import com.example.model.BridgeSettings
import com.example.model.ResultCode
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingQueue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueInputStream : InputStream() {
  private val q = LinkedBlockingQueue<Int>()

  fun push(s: String) = s.toByteArray().forEach { q.put(it.toInt() and 0xFF) }

  fun end() = q.put(-1)

  override fun read(): Int {
    val v = q.take()
    if (v == -1) q.put(-1)
    return v
  }

  override fun read(b: ByteArray, off: Int, len: Int): Int {
    if (len == 0) return 0
    val first = read()
    if (first == -1) return -1
    b[off] = first.toByte()
    var n = 1
    while (n < len) {
      val next = q.poll() ?: break
      if (next == -1) {
        q.put(-1)
        break
      }
      b[off + n++] = next.toByte()
    }
    return n
  }
}

/** A shell whose replies come from [handler], called once per stdin line. */
class ScriptedProc(private val handler: (String) -> String) : ShellProcess {
  private val out = QueueInputStream()
  private val buf = StringBuilder()
  val lines = mutableListOf<String>()
  @Volatile var destroyed = false

  override val stdout: InputStream = out
  override val stdin: OutputStream =
    object : OutputStream() {
      override fun write(b: Int) {
        if (b == '\n'.code) {
          val line = buf.toString()
          buf.setLength(0)
          lines += line
          out.push(handler(line))
        } else {
          buf.append(b.toChar())
        }
      }
    }

  override fun destroy() {
    destroyed = true
    out.end()
  }
}

class ShellCanSenderTest {
  private val live = BridgeSettings()

  private fun launcher(proc: ScriptedProc, argvSink: MutableList<List<String>> = mutableListOf()) =
    object : ProcessLauncher {
      override fun launch(argv: List<String>): ShellProcess {
        argvSink += argv
        return proc
      }
    }

  private fun frameSession(proc: ScriptedProc, path: ShellPath = ShellPath.DIRECT, timeout: Long = 2_000L) =
    runBlocking {
      val r = ShellCanSender(launcher(proc), live, path, timeout).open()
      (r as OpenResult.Opened).session
    }

  private fun sendOnce(reply: String, timeout: Long = 2_000L): FrameResult = runBlocking {
    val proc = ScriptedProc { reply }
    val s = frameSession(proc, timeout = timeout)
    try {
      s.send(CanCommand.UNLOCK_CMD)
    } finally {
      s.close()
    }
  }

  @Test
  fun `success marker and exact shell line`() {
    val proc = ScriptedProc { "S1K:0\n" }
    val s = frameSession(proc)
    val r = runBlocking { s.send(CanCommand.UNLOCK_CMD) }
    assertTrue(r.ok)
    assertEquals("cansend vcan0 6A1#0100000000000000; echo \"S1K:$?\"", proc.lines.single())
    s.close()
    assertTrue(proc.destroyed)
  }

  @Test
  fun `several frames share one shell`() {
    val proc = ScriptedProc { "S1K:0\n" }
    val s = frameSession(proc)
    runBlocking { repeat(5) { assertTrue(s.send(CanCommand.UNLOCK_CMD).ok) } }
    assertEquals(5, proc.lines.size)
    s.close()
  }

  @Test
  fun `non zero exit is CAN_EXEC_FAILED`() {
    val r = sendOnce("S1K:1\n")
    assertFalse(r.ok)
    assertEquals(ResultCode.CAN_EXEC_FAILED, r.code)
  }

  @Test
  fun `output before marker is read and classified`() {
    val r = sendOnce("sh: cansend: not found\nS1K:127\n")
    assertEquals(ResultCode.CAN_EXEC_FAILED, r.code)
    assertEquals("cansend missing", r.note)
  }

  @Test
  fun `per frame timeout destroys the shell`() {
    val proc = ScriptedProc { "" }
    val s = frameSession(proc, timeout = 150L)
    val r = runBlocking { s.send(CanCommand.UNLOCK_CMD) }
    assertEquals(ResultCode.CAN_EXEC_FAILED, r.code)
    assertTrue(proc.destroyed)
  }

  @Test
  fun `su spawn IOException is NO_PRIVILEGE`() {
    val failing =
      object : ProcessLauncher {
        override fun launch(argv: List<String>): ShellProcess = throw IOException("su: not found")
      }
    val r = runBlocking { ShellCanSender(failing, live, ShellPath.SU).open() }
    assertEquals(ResultCode.NO_PRIVILEGE, (r as OpenResult.Failed).code)
  }

  @Test
  fun `direct spawn IOException is CAN_EXEC_FAILED`() {
    val failing =
      object : ProcessLauncher {
        override fun launch(argv: List<String>): ShellProcess = throw IOException("sh")
      }
    val r = runBlocking { ShellCanSender(failing, live, ShellPath.DIRECT).open() }
    assertEquals(ResultCode.CAN_EXEC_FAILED, (r as OpenResult.Failed).code)
  }

  @Test
  fun `su without uid 0 is NO_PRIVILEGE`() {
    val proc = ScriptedProc { "uid=2000(shell) gid=2000(shell)\nS1K:0\n" }
    val r = runBlocking { ShellCanSender(launcher(proc), live, ShellPath.SU, 1_000L).open() }
    assertEquals(ResultCode.NO_PRIVILEGE, (r as OpenResult.Failed).code)
    assertTrue(proc.destroyed)
  }

  @Test
  fun `su with uid 0 opens and uses the configured argv`() {
    val proc = ScriptedProc { l -> if (l.startsWith("id;")) "uid=0(root) gid=0(root)\nS1K:0\n" else "S1K:0\n" }
    val argv = mutableListOf<List<String>>()
    val r = runBlocking { ShellCanSender(launcher(proc, argv), live.copy(suArgv = "su 0 sh"), ShellPath.SU, 1_000L).open() }
    val session = (r as OpenResult.Opened).session
    assertEquals(listOf(listOf("su", "0", "sh")), argv)
    assertTrue(runBlocking { session.send(CanCommand.LOCK_CMD).ok })
    session.close()
  }

  @Test
  fun `direct path starts plain sh`() {
    val argv = mutableListOf<List<String>>()
    val proc = ScriptedProc { "S1K:0\n" }
    runBlocking { ShellCanSender(launcher(proc, argv), live, ShellPath.DIRECT).open() }
    assertEquals(listOf(listOf("sh")), argv)
  }

  @Test
  fun `invalid settings never reach a shell`() {
    val argv = mutableListOf<List<String>>()
    val proc = ScriptedProc { "S1K:0\n" }
    val r = runBlocking { ShellCanSender(launcher(proc, argv), live.copy(cansendPath = "cansend; reboot"), ShellPath.DIRECT).open() }
    assertTrue(r is OpenResult.Failed)
    assertTrue(argv.isEmpty())
  }

  @Test
  fun `classification table`() {
    data class Case(val line: String, val code: ResultCode, val missing: Boolean)
    val cases =
      listOf(
        Case("sh: <stdin>[2]: cansend: inaccessible or not found", ResultCode.CAN_EXEC_FAILED, true),
        Case("sh: cansend: not found", ResultCode.CAN_EXEC_FAILED, true),
        Case("/system/bin/sh: cansend: inaccessible or not found", ResultCode.CAN_EXEC_FAILED, true),
        Case("/system/bin/cansend: not found", ResultCode.CAN_EXEC_FAILED, true),
        Case("cansend: No such file or directory", ResultCode.CAN_EXEC_FAILED, true),
        Case("cansend: permission denied", ResultCode.NO_PRIVILEGE, false),
        Case("sh: cansend: Operation not permitted", ResultCode.NO_PRIVILEGE, false),
        Case("usage: cansend <device> ( <can_frame> | -i <can_id> [data] )", ResultCode.CAN_EXEC_FAILED, false),
        Case("sh: <stdin>[2]: idgetprop: inaccessible or not found", ResultCode.CAN_EXEC_FAILED, false),
        Case("", ResultCode.CAN_EXEC_FAILED, false),
      )
    for (c in cases) {
      val r = CanFailureClassifier.classify(listOf(c.line))
      assertFalse(c.line, r.ok)
      assertEquals(c.line, c.code, r.code)
      assertEquals(c.line, c.missing, r.note == "cansend missing")
    }
  }

  @Test
  fun `classifier output is sanitized and bounded`() {
    val r = CanFailureClassifier.classify(listOf("x".repeat(500) + "\u0007\u001b[31m"))
    assertTrue(r.note.length <= 200)
    assertFalse(r.note.contains('\u0007'))
    assertFalse(r.note.contains('\u001b'))
  }
}
