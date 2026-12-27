package com.example.bridge

import android.content.Context
import android.os.PowerManager
import com.example.model.BridgeMode
import com.example.model.BridgeSettings
import com.example.model.PathInUse
import com.example.model.ProbeReport
import com.example.model.RemoteOp
import kotlinx.coroutines.CoroutineScope

/** CPU-only wake lock for the duration of a run. Does not touch the screen. */
class AndroidRunGuard(context: Context) : RunGuard {
  private val lock =
    (context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager)
      ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "s1key:run")
      ?.apply { setReferenceCounted(false) }

  override fun acquire() {
    try {
      lock?.acquire(15_000L)
    } catch (_: Exception) {
    }
  }

  override fun release() {
    try {
      lock?.let { if (it.isHeld) it.release() }
    } catch (_: Exception) {
    }
  }
}

/** Facade used by the pipeline: wires settings, sender choice, wake heuristic and path cache. */
class VehicleCommandBridge(
  context: Context,
  private val settings: () -> BridgeSettings,
  scope: CoroutineScope,
  initialPath: ResolvedPath?,
  persistPath: (ResolvedPath?) -> Unit,
  bleAdvertiseSupported: () -> Boolean,
  launcher: ProcessLauncher = SystemProcessLauncher(),
) {
  val wake: WakeState = PowerManagerWakeState(context)
  val resolver = PathResolver(launcher, settings, scope, initialPath, persistPath)
  private val probe = EnvironmentProbe(launcher, settings, wake, bleAdvertiseSupported)

  val executor =
    CommandExecutor(
      settings = settings,
      source =
        SenderSource { s ->
          if (s.mode == BridgeMode.DRY_RUN) {
            DryRunCanSender().open()
          } else {
            val p = resolver.current()
            val result =
              if (p.path == ShellPath.GRPC) {
                GrpcLoopbackCanSender({ s.copy(suArgv = p.suArgv) }).open()
              } else {
                ShellCanSender(launcher, s.copy(suArgv = p.suArgv), p.path).open()
              }
            if (result is OpenResult.Failed) resolver.invalidateAndRefresh()
            result
          }
        },
      wake = wake,
      guard = AndroidRunGuard(context),
    )

  fun start() {
    if (settings().mode == BridgeMode.LIVE_CAN) resolver.refresh()
  }

  fun onSettingsChanged() {
    resolver.invalidateAndRefresh()
  }

  fun pathInUse(): PathInUse =
    when (resolver.cachedPath()?.path) {
      ShellPath.SU -> PathInUse.SU
      ShellPath.DIRECT -> PathInUse.DIRECT
      ShellPath.GRPC -> PathInUse.GRPC
      null -> PathInUse.NONE
    }

  suspend fun runProbe(): ProbeReport = probe.run()

  suspend fun run(op: RemoteOp, onRunning: (com.example.model.WakeReading, Int) -> Unit) =
    executor.run(op, onRunning)
}
