package com.example.model

enum class BridgeMode(val label: String) {
  DRY_RUN("Dry run"),
  LIVE_CAN("Live CAN"),
}

enum class PrivilegeMode(val label: String) {
  AUTO("Auto (su, then direct)"),
  SU_ONLY("su only"),
  DIRECT_ONLY("Direct only"),
  GRPC_LOOPBACK("gRPC loopback (vendor daemon)"),
}

enum class AsleepPolicy(val label: String) {
  SEND_ANYWAY("Send anyway"),
  REFUSE("Refuse when asleep"),
}

data class BridgeSettings(
  val mode: BridgeMode = BridgeMode.DRY_RUN,
  val privilegeMode: PrivilegeMode = PrivilegeMode.GRPC_LOOPBACK,
  val asleepPolicy: AsleepPolicy = AsleepPolicy.SEND_ANYWAY,
  val cansendPath: String = DEFAULT_CANSEND,
  val canInterface: String = DEFAULT_INTERFACE,
  val suArgv: String = DEFAULT_SU,
  val enabledOps: Set<RemoteOp> = setOf(RemoteOp.UNLOCK, RemoteOp.BOOT),
  val autoStartOnBoot: Boolean = true,
) {
  /** Returns a map of field name to error text. Empty means valid. */
  fun errors(): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    if (!CANSEND_REGEX.matches(cansendPath)) out["cansendPath"] = "Use letters, digits, _ . / - (max 128)"
    if (!INTERFACE_REGEX.matches(canInterface)) out["canInterface"] = "Example: vcan0"
    if (!SU_REGEX.matches(suArgv)) out["suArgv"] = "Use letters, digits, space, _ . / - (max 64)"
    return out
  }

  /** Splits suArgv on spaces. Only meaningful for valid settings. */
  fun suArgvList(): List<String> = suArgv.trim().split(Regex(" +")).filter { it.isNotEmpty() }

  companion object {
    const val DEFAULT_CANSEND = "cansend"
    const val DEFAULT_INTERFACE = "vcan0"
    const val DEFAULT_SU = "su -c sh"
    val CANSEND_REGEX = Regex("^[A-Za-z0-9_./-]{1,128}$")
    val INTERFACE_REGEX = Regex("^[a-z]{1,8}[0-9]{1,3}$")
    val SU_REGEX = Regex("^[A-Za-z0-9 _./-]{1,64}$")

    inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
      enumValues<T>().firstOrNull { it.name == name } ?: default

    /** UNLOCK is always enabled; LOCK and BOOT follow their respective toggles. */
    fun buildEnabledOps(allowLock: Boolean, allowBoot: Boolean): Set<RemoteOp> = buildSet {
      add(RemoteOp.UNLOCK)
      if (allowLock) add(RemoteOp.LOCK)
      if (allowBoot) add(RemoteOp.BOOT)
    }
  }

  /** Returns this object if valid, null otherwise. */
  fun validated(): BridgeSettings? = if (errors().isEmpty()) this else null
}
