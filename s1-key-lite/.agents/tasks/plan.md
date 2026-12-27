# Implementation Plan — s1-key-lite

Scope: a new, separate, minimal Android app at `d:\Ola s1 pro key\s1-key-lite` that sends the
three proven CAN unlock/lock/boot commands over the existing gRPC-loopback mechanism, and acts
as a BLE GATT peripheral that treats any connecting central as paired (no auth). The reference
app at `d:\Ola s1 pro key\s1-key` is read-only source material; nothing in it is modified.

## Design decisions (made here, not left open)

1. **New identifiers.** Gradle root project name `S1 Key Lite`, Android `namespace =
   "com.example.s1keylite"`, `applicationId = "com.aistudio.s1keylite.lite01"` — distinct from
   s1-key's `com.aistudio.s1blekey.x7m4qp`, package tree `com.example.s1keylite.*` so classes
   copied from `com.example.*` in s1-key don't collide if both are ever on one machine/IDE.
2. **Single command-execution path (work item 3).** A new `LiteCommandCenter` (object, like
   `BleRuntimeCoordinator` in s1-key but far smaller) owns one `CommandExecutor` instance wired
   to `GrpcLoopbackCanSender`. It exposes one suspend function, `runCommand(op: RemoteOp):
   RunOutcome`. The Compose ViewModel's button handlers and the BLE GATT server's
   `onCharacteristicWriteRequest` both call `LiteCommandCenter.runCommand` — no second code path.
   This directly reuses `CommandExecutor`/`GrpcLoopbackCanSender`/`CanCommand` unchanged in logic.
3. **Pairing model (no auth).** Drop the Challenge characteristic and all HMAC/nonce/counter
   logic entirely. Keep one GATT service with two characteristics: Command (write, 1 byte opcode
   — reusing `RemoteOp.wire` values 0x01/0x02/0x05) and Status (read+notify, reuse
   `StatusFrame`/`Protocol` wire sizes but the pipeline that builds it is trivial — no reject
   codes for auth). "Paired" in the UI == `connectedDevices > 0`, read from the same
   `BluetoothGattServerCallback.onConnectionStateChange` bookkeeping `BleGattServerManager`
   already has. A `BleKeyLiteGattManager` (trimmed fork of `BleGattController.kt`'s
   `BleGattServerManager`) drops: challenge issuing, lockout/trust/rate-limit admission control
   (`admit()` simplifies to "always accept up to MAX_CONNECTIONS"), and the untrusted-idle
   disconnect timer. It keeps: advertising start/retry/backoff, the GATT server callback
   skeleton, and the connected-device count the UI reads for Paired/Not paired.
4. **Test-sequence ordering (work item 6, new logic).** New `TestSequenceRunner` class:
   `suspend fun run(execute: suspend (RemoteOp) -> RunOutcome, delayMs: Long = 1500L, delay:
   suspend (Long) -> Unit = ::delay): List<RunOutcome>`. It calls `execute(LOCK)`, awaits the
   call's own completion (the existing `CommandExecutor.run` already blocks until the frame is
   sent or the 10 s cap trips), then waits `delayMs`, then `execute(UNLOCK)`, waits `delayMs`,
   then `execute(BOOT)`. Returns the three outcomes in order so the UI can show the last one.
   Injecting the `execute` and `delay` functions keeps this unit-testable without Robolectric.
5. **UI structure.** One `MainActivity.kt` + one Composable `S1KeyLiteApp`, no navigation, no
   tabs. Reuses `ResultText.text(ResultCode)` copied as-is for the status line. Top app bar shows
   the title plus a persistent red "TEST BUILD — NOT SECURE" banner row directly under it
   (always visible, not dismissible).
6. **Settings/model surface kept minimal.** No `BridgeSettings` data class with privilege
   mode/CAN interface/su-argv fields. Instead a tiny fixed `LiteConfig` object with constants
   (`CAN_INTERFACE = "vcan0"`) so `GrpcLoopbackCanSender`'s `BridgeSettings` parameter requirement
   is satisfied by constructing one fixed, non-editable `BridgeSettings(mode = LIVE_CAN,
   privilegeMode = GRPC_LOOPBACK, canInterface = "vcan0")` value — reusing the existing data
   class (smallest change) rather than rewriting `GrpcLoopbackCanSender`'s signature, but never
   exposing it in any UI or persisting alternate values.
7. **Pairing-state persistence.** Skipped per the task's explicit "optional, skip if it
   complicates things" — pairing state is in-memory only (BLE connection state), not persisted
   across restarts.

## Files to copy from `d:\Ola s1 pro key\s1-key` (read-only source) with new destinations

| Source (s1-key) | Destination (s1-key-lite) | Adaptation |
|---|---|---|
| `app/src/main/java/com/example/model/Protocol.kt` | `app/src/main/java/com/example/s1keylite/model/Protocol.kt` | Package rename only; keep `RemoteOp`, `ResultCode`, `WakeReading`, `StatusFrame`/`StatusState`. Drop `CommandPayload` (HMAC payload, unused), `MAC_PREFIX`, `FINGERPRINT_LABEL`, `NONCE_SIZE`/`TAG_SIZE`/`NONCE_TTL_MS`, `CHAR_CHALLENGE_UUID`. `COMMAND_SIZE` becomes 1 (opcode byte only). |
| `app/src/main/java/com/example/model/Settings.kt` | `app/src/main/java/com/example/s1keylite/model/Settings.kt` | Package rename; strip `PrivilegeMode`/`AsleepPolicy` enums and `errors()`/validation down to the one fixed `BridgeSettings` instance needed by `GrpcLoopbackCanSender`. Keep `BridgeMode`, `BridgeSettings` data class shape (required by `CommandExecutor`/`GrpcLoopbackCanSender` signatures) but drop `cansendPath`, `suArgv`, `enabledOps`, `autoStartOnBoot`, and all regex validation. |
| `app/src/main/java/com/example/model/Events.kt` | `app/src/main/java/com/example/s1keylite/model/Events.kt` | Package rename; keep only `PathInUse`. Drop `KeyEventLog`, `EventOutcome`, `BleCapabilityReport` (replaced by a 3-field capability check inline), `ProbeReport`, `LastResult`/`ServiceRuntimeState` (replaced by a small `LiteUiState` written fresh, see below). |
| `app/src/main/java/com/example/bridge/CanCommand.kt` | `app/src/main/java/com/example/s1keylite/bridge/CanCommand.kt` | Package rename only; logic unchanged (allow-list, `isSendable`, `UNLOCK_CMD`/`LOCK_CMD`/`BOOT_CMD`). |
| `app/src/main/java/com/example/bridge/CanSender.kt` | `app/src/main/java/com/example/s1keylite/bridge/CanSender.kt` | Package rename only; unchanged (`FrameResult`, `CanSession`, `OpenResult`, `CanSender`, `DryRunCanSender`). |
| `app/src/main/java/com/example/bridge/grpc/GrpcWire.kt` | `app/src/main/java/com/example/s1keylite/bridge/grpc/GrpcWire.kt` | Package rename only; no logic changes (pure Kotlin, already has its own tests). |
| `app/src/main/java/com/example/bridge/GrpcLoopbackCanSender.kt` | `app/src/main/java/com/example/s1keylite/bridge/GrpcLoopbackCanSender.kt` | Package rename and updated imports only; logic unchanged. |
| `app/src/main/java/com/example/bridge/CommandExecutor.kt` | `app/src/main/java/com/example/s1keylite/bridge/CommandExecutor.kt` | Package rename; imports point at the trimmed `AsleepPolicy`/`BridgeMode`/`BridgeSettings`/`RemoteOp`/`ResultCode`/`WakeReading`. Logic unchanged. |
| `app/src/main/java/com/example/bridge/WakeState.kt` | `app/src/main/java/com/example/s1keylite/bridge/WakeState.kt` | Package rename only; keep `WakeState` interface and `PowerManagerWakeState`. |
| `app/src/main/java/com/example/bridge/VehicleCommandBridge.kt` | not copied | Superseded by the much smaller `LiteCommandCenter` (new file, see below); `VehicleCommandBridge` pulls in `PathResolver`/`EnvironmentProbe`/`ShellCanSender`/multi-path selection which the lite app does not need (gRPC loopback is the only path). `AndroidRunGuard` (CPU wake lock) is kept — copy just that one class. |
| `app/src/main/java/com/example/bridge/VehicleCommandBridge.kt` (`AndroidRunGuard` only) | `app/src/main/java/com/example/s1keylite/bridge/RunGuard.kt` | Extract just `AndroidRunGuard` + reuse `RunGuard`/`NoRunGuard` (already declared in `CommandExecutor.kt`, no separate copy needed). |
| `app/src/main/java/com/example/bridge/ResultText.kt` | `app/src/main/java/com/example/s1keylite/bridge/ResultText.kt` | Package rename only; keep as the single status-string source, used unchanged. |
| `app/src/main/java/com/example/ble/BleGattController.kt` | `app/src/main/java/com/example/s1keylite/ble/BleGattServerManager.kt` | Package rename plus trim: remove the Challenge characteristic and `onCharacteristicReadRequest`'s challenge branch (Status read stays), remove lockout/trust-based `admit()` logic (replace with a flat `devices.size < MAX_CONNECTIONS` check), remove `BleRuntimeCoordinator.issueChallenge`/`isTrusted`/`lockoutRemainingMs` calls (coordinator is replaced, see below), keep advertising start/retry/backoff and the connected-device bookkeeping used for Paired/Not paired. |
| `app/src/main/java/com/example/ble/BleKeyService.kt` | `app/src/main/java/com/example/s1keylite/ble/BleKeyService.kt` | Package rename and updated imports to `LiteRuntime`/new manager name; structure (foreground service, notification, Bluetooth-state receiver) unchanged. |
| `app/src/main/java/com/example/ble/BootCompletedReceiver.kt` | `app/src/main/java/com/example/s1keylite/ble/BootCompletedReceiver.kt` | Package rename only. |
| `app/src/main/java/com/example/ble/StatusQueue.kt` | `app/src/main/java/com/example/s1keylite/ble/StatusQueue.kt` | Package rename only; unchanged (notification pacing logic is transport-level, not auth-level). |
| `app/src/main/AndroidManifest.xml` permission/service/receiver block | `app/src/main/AndroidManifest.xml` (new project) | Copy the `<uses-permission>` list (`BLUETOOTH`, `BLUETOOTH_ADMIN`, `INTERNET`, `FOREGROUND_SERVICE`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`), the two `<uses-feature>` entries, and the `BleKeyService`/`BootCompletedReceiver` declarations, with `.ble.BleKeyService` etc. paths matching the new package. |
| `build.gradle.kts`, `app/build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `settings.gradle.kts`, `gradle/wrapper/` (incl. `gradlew`, `gradlew.bat`) | same relative paths under `s1-key-lite/` | Copy verbatim except: `settings.gradle.kts` → `rootProject.name = "S1 Key Lite"`; `app/build.gradle.kts` → `namespace = "com.example.s1keylite"`, `applicationId = "com.aistudio.s1keylite.lite01"`; everything else (AGP 9.1.1, Kotlin 2.4.21, compileSdk 37, minSdk/targetSdk 29, debug-signing fallback, Gradle 9.3.1 wrapper, the working hand-copied `gradlew.bat`) identical. |
| `local.properties` | `local.properties` (new project, gitignored, created not copied) | Same `sdk.dir` value pointed at `%LOCALAPPDATA%\Android\Sdk`, written fresh since `local.properties` is machine-specific and already gitignored in s1-key. |

Not reused (per task): `auth/KeyAuthEngine.kt`, `auth/KeyVault.kt`, `data/KeyPreferencesStore.kt`
(provisioning/log persistence), `ui/screens/BridgeTab.kt`, `KeyAuthTab.kt`, `MonitorTab.kt`,
`ui/S1KeyViewModel.kt` (tab/settings-heavy), `bridge/EnvironmentProbe.kt`, `bridge/PathResolver.kt`,
`bridge/ShellCanSender.kt` (su/direct fallback paths — gRPC loopback is confirmed and the task
says focus on APK only, keep concept lean), `ble/BleRuntimeCoordinator.kt` (replaced by
`LiteCommandCenter`), `ble/CommandPipeline.kt` (replaced by the trivial write handler below).

## New files (lite-app-only logic, not copied from anywhere)

- `app/src/main/java/com/example/s1keylite/LiteCommandCenter.kt` — the single command-execution
  object described in design decision 2. Holds the `CommandExecutor` + `GrpcLoopbackCanSender` +
  `WakeState` + `AndroidRunGuard`, a `MutableStateFlow<LiteUiState>` for connection count/last
  result, and `suspend fun runCommand(op: RemoteOp): RunOutcome`.
- `app/src/main/java/com/example/s1keylite/model/LiteUiState.kt` — small state data class:
  `paired: Boolean`, `lastResultText: String`, `busy: Boolean`.
- `app/src/main/java/com/example/s1keylite/TestSequenceRunner.kt` — design decision 4.
- `app/src/main/java/com/example/s1keylite/ui/S1KeyLiteViewModel.kt` — exposes `LiteUiState` as
  `StateFlow`, and `onPair()`, `onUnlock()`, `onLock()`, `onBoot()`, `onTest()` that all funnel
  into `LiteCommandCenter.runCommand` / `TestSequenceRunner.run`.
- `app/src/main/java/com/example/s1keylite/MainActivity.kt` — single-screen Compose UI: top bar
  with "S1 Key Lite" + "TEST BUILD — NOT SECURE" banner, Pair button + Paired/Not paired text,
  three buttons (Unlock/Lock/Boot), one Test button, one status text line.
- `app/src/main/java/com/example/s1keylite/ui/theme/*` — minimal Compose theme (`Theme.kt`,
  `Color.kt`, `Type.kt`), trimmed copies of s1-key's theme files with the same Material3 setup
  (no custom fonts needed; drop the `font/` resource copying to keep the app lighter, use default
  system font unless build fails without it — if Theme.kt hard-references `R.font.*`, copy the
  three font files too to avoid a resource-not-found build break).

## Ordered implementation steps

- [ ] 1. Create the Gradle project skeleton at `d:\Ola s1 pro key\s1-key-lite`: copy
      `build.gradle.kts`, `gradle.properties`, `settings.gradle.kts`, `gradle/libs.versions.toml`,
      `gradle/wrapper/gradle-wrapper.properties`, `gradle/wrapper/gradle-wrapper.jar`, `gradlew`,
      `gradlew.bat` verbatim from `d:\Ola s1 pro key\s1-key`; edit `settings.gradle.kts`'s
      `rootProject.name` to `"S1 Key Lite"`; create `local.properties` with
      `sdk.dir=C:\\Users\\pmdsu\\AppData\\Local\\Android\\Sdk`; create `.gitignore` matching
      s1-key's root `.gitignore`.
      Files: `s1-key-lite/build.gradle.kts`, `gradle.properties`, `settings.gradle.kts`,
      `gradle/libs.versions.toml`, `gradle/wrapper/*`, `gradlew`, `gradlew.bat`,
      `local.properties`, `.gitignore`.
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat --version` prints Gradle 9.3.1
      without error (confirms the wrapper jar/bat/properties are intact before any app module
      exists).

- [ ] 2. Create the `app` module build config and manifest: `app/build.gradle.kts` copied from
      s1-key's with `namespace = "com.example.s1keylite"` and
      `applicationId = "com.aistudio.s1keylite.lite01"` (keep compileSdk 37, minSdk/targetSdk 29,
      Compose, debug-signing-fallback release config, dependency list identical); `app/.gitignore`
      and `app/proguard-rules.pro` copied verbatim; `app/src/main/AndroidManifest.xml` built from
      s1-key's manifest with the permission/feature block copied as-is and
      `.ble.BleKeyService`/`.ble.BootCompletedReceiver`/`.MainActivity` paths (package-relative,
      so no change needed beyond the `android:name` targets existing once those classes exist in
      step 6/9); add `include(":app")` is already in `settings.gradle.kts` from step 1.
      Files: `app/build.gradle.kts`, `app/.gitignore`, `app/proguard-rules.pro`,
      `app/src/main/AndroidManifest.xml`.
      Verify: from `d:\Ola s1 pro key\s1-key-lite`, run `.\gradlew.bat help` — resolves the
      project without "module not found" errors (app module recognized even with no sources yet;
      add a placeholder empty `app/src/main/res/values/strings.xml` with just `app_name` if the
      manifest's `android:label` reference fails resolution at this step).

- [ ] 3. Copy and repackage the pure-Kotlin model files: `Protocol.kt`, `Settings.kt`,
      `Events.kt` into `app/src/main/java/com/example/s1keylite/model/`, trimmed per the table
      above (drop HMAC/challenge/log/probe types, keep `RemoteOp`, `ResultCode`, `WakeReading`,
      `StatusFrame`/`StatusState`, `BridgeMode`, `BridgeSettings` (fixed-value only, validation
      stripped), `PathInUse`).
      Files: `app/src/main/java/com/example/s1keylite/model/Protocol.kt`, `Settings.kt`,
      `Events.kt`.
      Verify: no build target yet depends on these alone; defer compiling until step 4 — this
      step's correctness is checked together with step 4's build.

- [ ] 4. Copy and repackage the CAN-sending pipeline: `CanCommand.kt`, `CanSender.kt`,
      `grpc/GrpcWire.kt`, `GrpcLoopbackCanSender.kt`, `CommandExecutor.kt`, `WakeState.kt`,
      `ResultText.kt`, and the extracted `AndroidRunGuard` (into a new `RunGuard.kt` alongside
      `CommandExecutor.kt`'s existing `RunGuard`/`NoRunGuard`) into
      `app/src/main/java/com/example/s1keylite/bridge/`, with package statements and imports
      updated to `com.example.s1keylite.*`; logic bodies unchanged except references to dropped
      `BridgeSettings` fields (`cansendPath`, `suArgv`) in `GrpcLoopbackCanSender`'s
      `buildCommand` — keep `settings.canInterface` only, since gRPC loopback always targets
      `/vendor/bin/cansend` directly (already hardcoded in `buildCommand`, not read from
      `cansendPath`), so no logic change is actually needed there beyond the import fix.
      Files: `app/src/main/java/com/example/s1keylite/bridge/CanCommand.kt`, `CanSender.kt`,
      `grpc/GrpcWire.kt`, `GrpcLoopbackCanSender.kt`, `CommandExecutor.kt`, `WakeState.kt`,
      `ResultText.kt`, `RunGuard.kt`.
      Verify: `.\gradlew.bat compileDebugKotlin` from `s1-key-lite` succeeds (no unresolved
      references).

- [ ] 5. Write `LiteCommandCenter.kt` and `model/LiteUiState.kt`: a singleton object taking an
      Android `Context` (set via `init(context)` called once from `MainActivity`/`BleKeyService`,
      mirroring `BleRuntimeCoordinator.ensureInitialized`), constructing one `CommandExecutor`
      with `source = SenderSource { GrpcLoopbackCanSender({ FIXED_SETTINGS }).open() }`,
      `wake = PowerManagerWakeState(context)`, `guard = AndroidRunGuard(context)`; exposes
      `suspend fun runCommand(op: RemoteOp): RunOutcome` (single-flight via the executor's own
      behavior — add a `Mutex` here if concurrent BLE-write + button-tap races are a concern, a
      single `kotlinx.coroutines.sync.Mutex` guarding the whole function body is the simplest
      correct choice) and a `MutableStateFlow<LiteUiState>` updated after every `runCommand` call
      with `lastResultText = ResultText.text(outcome.code)`.
      Files: `app/src/main/java/com/example/s1keylite/LiteCommandCenter.kt`,
      `app/src/main/java/com/example/s1keylite/model/LiteUiState.kt`.
      Verify: `.\gradlew.bat compileDebugKotlin` succeeds.

- [ ] 6. Write `TestSequenceRunner.kt` implementing design decision 4 (Lock → delay → Unlock →
      delay → Boot, injectable `execute`/`delay` functions, returns the three outcomes in order).
      Files: `app/src/main/java/com/example/s1keylite/TestSequenceRunner.kt`.
      Verify: write `app/src/test/java/com/example/s1keylite/TestSequenceRunnerTest.kt` using
      `kotlinx.coroutines.test.runTest` (same pattern as `CommandExecutorTest.kt`'s
      `TestScope`/`testScheduler.currentTime`) asserting: (a) `execute` is called with
      `RemoteOp.LOCK`, then `UNLOCK`, then `BOOT` in that exact order; (b) the second call does
      not start until the first call's returned outcome is available AND the configured delay has
      elapsed (assert on `testScheduler.currentTime` deltas, mirroring
      `CommandExecutorTest`'s `` `unlock sends exactly one frame at t0` `` time-assertion style);
      (c) if `execute` throws/returns a failure outcome for Lock, Unlock and Boot still run (per
      the task's "Lock -> (wait) -> Unlock -> (wait) -> Boot automatically" with no mention of
      aborting on failure — document this as the chosen behavior in a code comment). Run
      `.\gradlew.bat testDebugUnitTest --tests "*TestSequenceRunnerTest"` and confirm all pass.

- [ ] 7. Copy and trim the BLE GATT transport: `BleGattController.kt` →
      `app/src/main/java/com/example/s1keylite/ble/BleGattServerManager.kt` (trimmed per the
      table: drop Challenge characteristic/read branch, flatten `admit()` to a capacity check,
      remove trust/lockout calls), `BootCompletedReceiver.kt` and `StatusQueue.kt` copied with
      package rename only. The write handler for the Command characteristic becomes: validate
      length is 1 byte, map the byte via `RemoteOp.fromWire`, reply `GATT_SUCCESS` (or
      `GATT_INVALID_ATTRIBUTE_LENGTH`/`GATT_REQUEST_NOT_SUPPORTED` as today), then launch a
      coroutine calling `LiteCommandCenter.runCommand(op)` — the same function the UI buttons
      call, per design decision 2 — and `emit` a minimal `StatusFrame.done(outcome.code, ...)`
      back through the existing `StatusQueue` notify path.
      Files: `app/src/main/java/com/example/s1keylite/ble/BleGattServerManager.kt`,
      `BootCompletedReceiver.kt`, `StatusQueue.kt`.
      Verify: `.\gradlew.bat compileDebugKotlin` succeeds.

- [ ] 8. Write `app/src/test/java/com/example/s1keylite/LiteCommandCenterTest.kt` and
      port the relevant `CommandExecutorTest.kt`/`GrpcLoopbackCanSenderTest.kt` cases into
      `app/src/test/java/com/example/s1keylite/CommandExecutorTest.kt` and
      `GrpcLoopbackCanSenderTest.kt` (same package rename pattern, same fakes:
      `FakeSession`/`FakeWake`/`CountingGuard`, same loopback-`ServerSocket`-plus-fake-transport
      approach) to pin that unlock/lock/boot each send exactly one correct frame
      (`6A1#0100000000000000`, `6A1#0200000000000000`, `6A1#0500000000000000`) through the copied
      pipeline unchanged.
      Files: `app/src/test/java/com/example/s1keylite/CommandExecutorTest.kt`,
      `GrpcLoopbackCanSenderTest.kt`, `LiteCommandCenterTest.kt`.
      Verify: `.\gradlew.bat testDebugUnitTest --tests "*CommandExecutorTest" --tests
      "*GrpcLoopbackCanSenderTest" --tests "*LiteCommandCenterTest"` — all pass.

- [ ] 9. Write the single-screen UI: `MainActivity.kt`, `ui/S1KeyLiteViewModel.kt`, and
      `ui/theme/{Theme,Color,Type}.kt` (trimmed copies of s1-key's theme). Layout per the task's
      exact UI list: top app bar titled "S1 Key Lite" with a persistent red/warning-colored banner
      row reading "TEST BUILD — NOT SECURE" directly beneath it (always rendered, not a
      Snackbar/dismissible element); Pair button + "Paired"/"Not paired" text bound to
      `LiteUiState.paired`; three buttons Unlock/Lock/Boot each calling
      `viewModel.onUnlock()`/`onLock()`/`onBoot()` with no confirmation dialog; one Test button
      calling `viewModel.onTest()`; one status `Text` showing `LiteUiState.lastResultText`. Wire
      `BleKeyService` start (for advertising) from `MainActivity.onCreate` or the Pair button
      per design decision 3 ("Pair" starts advertising if not already advertising).
      Files: `app/src/main/java/com/example/s1keylite/MainActivity.kt`,
      `app/src/main/java/com/example/s1keylite/ui/S1KeyLiteViewModel.kt`,
      `app/src/main/java/com/example/s1keylite/ui/theme/Theme.kt`, `Color.kt`, `Type.kt`,
      `app/src/main/java/com/example/s1keylite/ble/BleKeyService.kt`,
      `app/src/main/res/values/strings.xml`, `app/src/main/res/values/colors.xml`,
      `app/src/main/res/values/themes.xml`, launcher icon resources copied from s1-key's
      `mipmap-*` and `drawable/ic_launcher_*.xml`.
      Verify: `.\gradlew.bat assembleDebug` succeeds and produces
      `app/build/outputs/apk/debug/app-debug.apk`.

- [ ] 10. Final full verification per the task's exact build/verify command.
      Files: none (verification only).
      Verify: from `d:\Ola s1 pro key\s1-key-lite`, run
      `.\gradlew.bat testDebugUnitTest assembleDebug` and confirm both tasks succeed with zero
      failing tests and a debug APK produced at
      `app/build/outputs/apk/debug/app-debug.apk`.

## Notes / assumptions

- The task names the new `applicationId` as "planner's choice"; `com.aistudio.s1keylite.lite01`
  mirrors s1-key's `com.aistudio.<name>.<suffix>` shape while being unmistakably distinct.
- `BridgeSettings`/`CommandExecutor`/`GrpcLoopbackCanSender` are reused with their existing
  shapes rather than rewritten, even though most `BridgeSettings` fields are now unused, because
  the task says "copy into the new project, do not reinvent" — trimming the enum/field surface is
  the minimal change that satisfies "no settings UI/no su-command/no CAN-interface field" without
  touching the proven executor's signature.
- The BLE central is a future ESP32 (not built here); this plan only builds the peripheral side
  the task scopes, and the Command characteristic write handling is designed so that whatever the
  ESP32 eventually sends (single opcode byte) needs no changes on this side.
- No `AGENTS.md`/`CONTRIBUTING`/steering files exist in this workspace; conventions in this plan
  are taken directly from reading `s1-key`'s source and its `README.md`.
