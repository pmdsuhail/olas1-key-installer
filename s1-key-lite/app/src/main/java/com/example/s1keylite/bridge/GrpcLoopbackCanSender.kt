package com.example.s1keylite.bridge

import com.example.s1keylite.bridge.grpc.GrpcWire
import com.example.s1keylite.model.BridgeSettings
import com.example.s1keylite.model.ResultCode
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Sends CAN frames through the vendor gRPC loopback daemon on 127.0.0.1:50005
 * (`ExecuteADBCommand`), confirmed reachable on-device where neither `su` nor a direct
 * `vcan0` write worked for an app-UID process. One TCP socket per run, opened in [open]
 * and closed in [CanSession.close].
 */
class GrpcLoopbackCanSender(
  private val settings: () -> BridgeSettings,
  private val connectTimeoutMs: Int = 2_000,
  private val socketFactory: () -> Socket = { Socket() },
  private val serverAddress: InetSocketAddress = InetSocketAddress(GrpcWire.HOST, GrpcWire.PORT),
  /**
   * Builds the per-frame transport function from the already-connected socket. Overridden in
   * tests to fake the wire call without a real socket, mirroring how [ShellCanSenderTest]
   * injects a [ProcessLauncher] fake instead of spawning a real process.
   */
  private val transportFactory: (Socket) -> (String) -> Pair<Int, String> =
    { socket -> { cmd -> GrpcWire.executeOverSocket(socket, cmd) } },
) : CanSender {

  override suspend fun open(): OpenResult {
    val socket = socketFactory()
    return try {
      socket.connect(serverAddress, connectTimeoutMs)
      OpenResult.Opened(GrpcSession(settings(), socket, transportFactory(socket)))
    } catch (e: IOException) {
      try {
        socket.close()
      } catch (_: IOException) {
      }
      OpenResult.Failed(ResultCode.NO_PRIVILEGE, "gRPC daemon unreachable")
    }
  }
}

/**
 * [transport] sends one ADB shell command string over the already-open [socket] and returns
 * (status, message) decoded from the gRPC response.
 */
private class GrpcSession(
  private val settings: BridgeSettings,
  private val socket: Socket?,
  private val transport: (String) -> Pair<Int, String>,
) : CanSession {
  @Volatile private var closed = false

  override suspend fun send(cmd: CanCommand): FrameResult {
    if (!CanCommand.isSendable(cmd)) {
      return FrameResult(false, ResultCode.INTERNAL_ERROR, "frame not in whitelist")
    }
    if (closed) return FrameResult(false, ResultCode.CAN_EXEC_FAILED, "sender closed")
    return try {
      val (status, message) = transport(buildCommand(cmd))
      if (status == 1) FrameResult.OK else FrameResult(false, ResultCode.CAN_EXEC_FAILED, message)
    } catch (e: IOException) {
      FrameResult(false, ResultCode.NO_PRIVILEGE, "gRPC daemon unreachable")
    }
  }

  private fun buildCommand(cmd: CanCommand): String =
    "/vendor/bin/cansend ${settings.canInterface} ${"%03X".format(cmd.canId)}#${cmd.dataHex()}"

  override fun close() {
    if (closed) return
    closed = true
    try {
      socket?.close()
    } catch (_: IOException) {
    }
  }
}
