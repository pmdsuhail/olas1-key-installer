package com.example.model

enum class EventOutcome {
  SENT,
  DRY_RUN,
  AUTH_REJECTED,
  REPLAY_BLOCKED,
  RATE_LIMITED,
  REFUSED,
  BRIDGE_ERROR,
  INFO,
}

data class KeyEventLog(
  val id: Long,
  val timestampMs: Long,
  val source: String,
  val action: String,
  val outcome: EventOutcome,
  val detail: String,
  val counter: Long? = null,
  val latencyMs: Long? = null,
)

enum class PathInUse { NONE, SU, DIRECT, GRPC }

data class BleCapabilityReport(
  val bluetoothSupported: Boolean = false,
  val bleSupported: Boolean = false,
  val adapterEnabled: Boolean = false,
  val advertiserAvailable: Boolean = false,
  val gattServerSupported: Boolean = false,
  val missingPermissions: List<String> = emptyList(),
  val deviceSummary: String = "",
) {
  val isReadyToAdvertise: Boolean
    get() =
      bluetoothSupported &&
        bleSupported &&
        adapterEnabled &&
        advertiserAvailable &&
        missingPermissions.isEmpty()
}

data class ProbeReport(
  val vcanExists: Boolean = false,
  val vcanUp: Boolean = false,
  val directUid: String? = null,
  val directCansend: Boolean = false,
  val suWorks: Boolean = false,
  val suArgv: String? = null,
  val suUid: String? = null,
  val suCansend: Boolean = false,
  val grpcReachable: Boolean = false,
  val awake: WakeReading = WakeReading.UNKNOWN,
  val bleAdvertiseSupported: Boolean = false,
  val recommendedPath: PathInUse = PathInUse.NONE,
  val notes: List<String> = emptyList(),
  val checkedAtMs: Long = 0L,
)

data class LastResult(
  val code: ResultCode? = null,
  val text: String = "No command yet",
  val atMs: Long = 0L,
)

data class ServiceRuntimeState(
  val isServiceRunning: Boolean = false,
  val isAdvertising: Boolean = false,
  val connectedDevices: Int = 0,
  val lastResult: LastResult = LastResult(),
  val wakeNow: WakeReading = WakeReading.UNKNOWN,
  val pathInUse: PathInUse = PathInUse.NONE,
  val busy: Boolean = false,
  val keyFingerprint: String = "",
  val lastAcceptedCounter: Long = 0L,
  val advertisingError: String? = null,
  val lastProbe: ProbeReport? = null,
  val keyStorageNote: String = "",
  val remoteVerified: Boolean = false,
)
