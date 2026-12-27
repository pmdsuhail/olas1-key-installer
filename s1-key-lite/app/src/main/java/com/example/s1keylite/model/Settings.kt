package com.example.s1keylite.model

enum class BridgeMode(val label: String) {
  DRY_RUN("Dry run"),
  LIVE_CAN("Live CAN"),
}

enum class AsleepPolicy(val label: String) {
  SEND_ANYWAY("Send anyway"),
  REFUSE("Refuse when asleep"),
}

/**
 * Shape kept from s1-key because [com.example.s1keylite.bridge.CommandExecutor] and
 * [com.example.s1keylite.bridge.GrpcLoopbackCanSender] take it. The lite app never edits or
 * persists it; it always uses [LiteConfig.SETTINGS].
 */
data class BridgeSettings(
  val mode: BridgeMode = BridgeMode.DRY_RUN,
  val asleepPolicy: AsleepPolicy = AsleepPolicy.SEND_ANYWAY,
  val canInterface: String = DEFAULT_INTERFACE,
) {
  companion object {
    const val DEFAULT_INTERFACE = "vcan0"
  }
}

/** Fixed configuration. No settings UI in the lite build. */
object LiteConfig {
  const val CAN_INTERFACE = "vcan0"

  val SETTINGS =
    BridgeSettings(
      mode = BridgeMode.LIVE_CAN,
      asleepPolicy = AsleepPolicy.SEND_ANYWAY,
      canInterface = CAN_INTERFACE,
    )
}
