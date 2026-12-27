package com.example.s1keylite.bridge

import com.example.s1keylite.BuildConfig
import com.example.s1keylite.bridge.grpc.GrpcWire
import java.io.IOException

/**
 * Adds this app to the Doze / App Standby whitelist through the same gRPC-loopback ADB daemon
 * used for CAN frames (there is no su on the device). Idempotent: whitelisting an already
 * whitelisted package is a no-op at the OS level. Never throws.
 */
object DozeWhitelist {
  /** Returns true when the daemon accepted the command (status 1), false on any failure. */
  fun ensureWhitelisted(): Boolean =
    try {
      val (status, _) =
        GrpcWire.executeAdbCommand(
          "dumpsys deviceidle whitelist +${BuildConfig.APPLICATION_ID}",
          connectTimeoutMs = 2_000,
        )
      status == 1
    } catch (_: IOException) {
      false
    }
}
