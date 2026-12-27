# Implementation Plan

Scope: three additive features on top of the approved design (`design.md`, approved per `design-review-2.json`).
Fail-closed contract for every item below: after making the change, run a successful Gradle assemble (`assembleDebug`)
for whichever project the item touched, from that project's own directory using its own `.\gradlew.bat` wrapper
(s1-key-lite and s1-installer are independent standalone Gradle projects, not a multi-module build). Do not modify
`esp32-key-remote/` or `BleGattServerManager.kt`'s pairing/HMAC/GATT logic, or `auth/KeyAuthEngine.kt`/`auth/KeyVault.kt`
internals. Do not add automated tests beyond what is trivial and already conventional in the touched package.

This plan is also decomposed into FEAT artifacts under `.agents/tasks/s1-doze-installer-adbterm/` (`task.json`,
`context.json`, `features/FEAT-001.json`, `FEAT-002.json`, `FEAT-003.json`) for a per-feature coder/reviewer loop.
This markdown file is the fallback the original build-loop uses if that restructuring is not applied.

## Feature 1 — Doze/App Standby self-whitelist in s1-key-lite

- [ ] 1. Create `DozeWhitelist` object that fires `dumpsys deviceidle whitelist +<applicationId>` through the
      existing gRPC-loopback RPC, swallowing failures into a boolean (never throws).
      Files: `d:\Ola s1 pro key\s1-key-lite\app\src\main\java\com\example\s1keylite\bridge\GrpcLoopbackDozeWhitelist.kt` (new)
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 2. Add `LiteCommandCenter.isInitialized(): Boolean = instance != null` (one-line addition, no other changes
      to `init`/`get`).
      Files: `d:\Ola s1 pro key\s1-key-lite\app\src\main\java\com\example\s1keylite\LiteCommandCenter.kt`
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 3. In `BleKeyService.onCreate()`, immediately after `center = LiteCommandCenter.init(this)`, add
      `center.scope.launch { DozeWhitelist.ensureWhitelisted() }` (fire-and-forget on the IO-backed scope, not the
      main thread; failures stay `Log.w`-only, never write `center.updateBle(bleError = ...)`).
      Files: `d:\Ola s1 pro key\s1-key-lite\app\src\main\java\com\example\s1keylite\ble\BleKeyService.kt`
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 4. In `MainActivity.onCreate()`, add the guarded gap-closing call
      `if (!LiteCommandCenter.isInitialized()) { BleKeyService.startService(this) }` so a fresh install/process
      where `MainActivity` is the first entry point also triggers the whitelist call; this must not change behavior
      on any normal subsequent app open (guard is false once `instance` is set).
      Files: `d:\Ola s1 pro key\s1-key-lite\app\src\main\java\com\example\s1keylite\MainActivity.kt`
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 5. Add/extend a focused JVM unit test only if a trivial seam exists (mirror `GrpcWireTest.kt`/
      `BleKeyServiceTest.kt`'s per-class convention); otherwise skip and note why, per the "no new test
      infrastructure" constraint.
      Files: `d:\Ola s1 pro key\s1-key-lite\app\src\test\java\com\example\s1keylite\DozeWhitelistTest.kt` (new, optional)
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat testDebugUnitTest` — BUILD SUCCESSFUL, all tests pass.

## Feature 2 — standalone installer app, `s1-installer`

Depends on nothing from Feature 1/3; entirely new module. Order within this feature matters (scaffold before code).

- [ ] 6. Scaffold the standalone Gradle project: copy `s1-key-lite`'s Gradle wrapper (`gradle\wrapper\`, `gradlew`,
      `gradlew.bat`) verbatim; create `settings.gradle.kts` (`rootProject.name = "S1 Installer"`, `include(":app")`,
      same repositories block as `s1-key-lite`'s); create an empty top-level `build.gradle.kts`; create
      `gradle\libs.versions.toml` as `s1-key-lite`'s catalog plus `dadb = "1.2.10"` /
      `dadb = { group = "dev.mobile", name = "dadb", version.ref = "dadb" }` (confirmed version/coordinates in
      `ola-s1-mods-main\android\gradle\libs.versions.toml`).
      Files: `d:\Ola s1 pro key\s1-installer\gradle\wrapper\*`, `gradlew`, `gradlew.bat`, `settings.gradle.kts`,
      `build.gradle.kts`, `gradle\libs.versions.toml` (all new)
      Verify: `cd "d:\Ola s1 pro key\s1-installer"; .\gradlew.bat --version` runs without error (wrapper is valid).

- [ ] 7. Create `app/build.gradle.kts` modeled on `s1-key-lite`'s (same plugins/compileSdk/compileOptions/
      `buildFeatures.compose = true`) with `applicationId = "com.aistudio.s1installer.lite01"`,
      `namespace = "com.example.s1installer"`, and `implementation(libs.dadb)` added; create
      `app/src/main/AndroidManifest.xml` with only the `INTERNET` permission and a single exported `MainActivity`
      LAUNCHER activity (no BLE/foreground-service/boot-receiver entries — this app has no background service); add
      minimal `res/` (app icon, `strings.xml` with `app_name`, one Material3 theme, no S1Mods branding).
      Files: `d:\Ola s1 pro key\s1-installer\app\build.gradle.kts`,
      `d:\Ola s1 pro key\s1-installer\app\src\main\AndroidManifest.xml`,
      `d:\Ola s1 pro key\s1-installer\app\src\main\res\...` (all new)
      Verify: `cd "d:\Ola s1 pro key\s1-installer"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL once a placeholder
      `MainActivity.kt` exists (see item 10), or expect a clear "missing MainActivity" compile error otherwise.

- [ ] 8. Create `grpc/GrpcWire.kt` as a byte-for-byte copy of `s1-key-lite`'s `GrpcWire.kt` (package changed to
      `com.example.s1installer.grpc`), with this exact first line:
      `// Hand-kept copy of s1-key-lite/app/src/main/java/com/example/s1keylite/bridge/grpc/GrpcWire.kt — update both files together if the wire format changes.`
      Files: `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\grpc\GrpcWire.kt` (new)
      Verify: `cd "d:\Ola s1 pro key\s1-installer"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 9. Create `adb/AdbKeyStore.kt` (wraps `dadb`'s `AdbKeyPair.generate`/`read` in `context.filesDir/adb/`, modeled
      on `ola-s1-mods-main`'s `AdbManager.getOrCreateAdbKeyPair`) and `adb/ScooterAdbClient.kt` exposing
      `connect(ip)`, `unlockAdb(pubKeyContent): Boolean` (reproducing `S1GrpcClient.unlockAdb`'s push-chunk/chmod/
      `setprop persist.ola.security.scootermode serv`/bind-mount-script sequence, with the base64 `sh -c` wrap for
      commands containing spaces/quotes), and `installApk(ip, apkFile): String` (`Dadb.create(ip, 5555, keyPair)`
      then `dadb.install(apkFile)`).
      Files: `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\adb\AdbKeyStore.kt`,
      `ScooterAdbClient.kt` (both new)
      Verify: `cd "d:\Ola s1 pro key\s1-installer"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 10. Create `discovery/ScooterDiscovery.kt` with `suspend fun sweep(subnetPrefix: String): String?` — IPv4-only
      parallel sweep of `2..254` on port 50005 with a 350ms per-candidate timeout (modeled on `NetworkScanner`'s
      `testPort`/IPv4-sweep branch, trimmed: no IPv6/multicast/`ip neigh`, no manual IP-entry fallback).
      Files: `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\discovery\ScooterDiscovery.kt` (new)
      Verify: `cd "d:\Ola s1 pro key\s1-installer"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 11. Create `model/InstallState.kt` (sealed class: `Idle, ApkPicked, Scanning, Connected, UnlockingAdb,
      Installing, Success, Failed`) and `InstallerViewModel.kt` (AndroidViewModel owning an `InstallState`
      `StateFlow`, driving the linear flow with Retry-from-Scanning and "pick a different APK"-to-Idle branches).
      Files: `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\model\InstallState.kt`,
      `InstallerViewModel.kt` (both new)
      Verify: `cd "d:\Ola s1 pro key\s1-installer"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 12. Create `MainActivity.kt`: single Compose screen rendering each `InstallState` — `Idle` (SAF file picker via
      `ActivityResultContracts.OpenDocument()`, MIME `application/vnd.android.package-archive`, persistable read
      permission, copies the picked `content://` stream into a `context.cacheDir` temp `File`), `ApkPicked` (Scan
      button), `Scanning` (spinner), `Connected` (Install button), `UnlockingAdb`/`Installing` (progress text),
      `Success` (done message), `Failed` (message + Retry + "pick a different APK").
      Files: `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\MainActivity.kt` (new)
      Verify: `cd "d:\Ola s1 pro key\s1-installer"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL (full project
      compiles end to end).

## Feature 3 — hidden ADB terminal in s1-key-lite

Independent of Feature 2; sequenced after Feature 1 only because both touch `MainActivity.kt` (avoids re-reading the
same file mid-plan).

- [ ] 13. Create `AdminGate` object: `PASSWORD_HASH_HEX` placeholder constant (SHA-256 hex of `"s1admin"`,
      `"4205e8fcaada4c2f29ad92da66dc2b1966ae9084100c7aa34852f6cd19fba301"`), `check(input): Boolean` via
      `MessageDigest`, and a `Log.w` warning inside `check()` whenever `PASSWORD_HASH_HEX` still equals the
      placeholder's hash (per `design-review-2.json`'s one NIT finding) — does not change `check()`'s return value.
      Files: `d:\Ola s1 pro key\s1-key-lite\app\src\main\java\com\example\s1keylite\auth\AdminGate.kt` (new)
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 14. Create a terminal holder (`AdbTerminalViewModel.kt` or equivalent) with `AdbLogEntry` data class
      (timestamp, command, resultText, success), an append-only `MutableStateFlow<List<AdbLogEntry>>`, and
      `suspend fun runCommand(raw: String): AdbLogEntry` that base64/`sh -c`-wraps commands with spaces/quotes,
      calls `GrpcWire.executeAdbCommand` on `Dispatchers.IO`, and records `success = (status == 1)` (strict
      convention), catching `IOException` into a failed entry.
      Files: `d:\Ola s1 pro key\s1-key-lite\app\src\main\java\com\example\s1keylite\ui\AdbTerminalViewModel.kt` (new)
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 15. In `MainActivity.kt`, wrap the `topBar`'s title `Text("S1 Key Lite", ...)` with
      `Modifier.combinedClickable(onClick = {}, onLongClick = { ... })` to open a password `Dialog`
      (`OutlinedTextField` with `PasswordVisualTransformation()`, "Unlock" button calling `AdminGate.check`, inline
      error + field clear on a wrong password); on success, show a terminal screen (command input disabled when
      blank, scrollable log list with success/fail styling, "Clear" action, "Export log" button).
      Files: `d:\Ola s1 pro key\s1-key-lite\app\src\main\java\com\example\s1keylite\MainActivity.kt`
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 16. Wire "Export log" to `ActivityResultContracts.CreateDocument("text/plain")` with filename
      `"s1-adb-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"`; write every log entry
      (all entries, all fields, timestamp formatted `"yyyy-MM-dd HH:mm:ss"`, `SUCCESS`/`FAILED` label, command,
      result text) via `contentResolver.openOutputStream(uri)`. A null `Uri` or thrown exception shows an inline
      error/Toast and leaves the in-memory log untouched.
      Files: `d:\Ola s1 pro key\s1-key-lite\app\src\main\java\com\example\s1keylite\MainActivity.kt` (same file as
      item 15, follow-on change)
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat assembleDebug` — BUILD SUCCESSFUL.

- [ ] 17. Add `AdminGateTest.kt` (mirrors existing per-class test convention: `AdminGate.check("s1admin")` true,
      `AdminGate.check("wrong")` false) and, only if a trivial pure-function seam exists for the terminal's
      wrap/log-entry logic, a small accompanying test — otherwise skip and note why.
      Files: `d:\Ola s1 pro key\s1-key-lite\app\src\test\java\com\example\s1keylite\AdminGateTest.kt` (new)
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat testDebugUnitTest` — BUILD SUCCESSFUL, all tests
      (existing + new) pass.

## Final check

- [ ] 18. Run both projects' full build+test commands one more time after all features are in to confirm nothing
      regressed across the whole change set.
      Verify: `cd "d:\Ola s1 pro key\s1-key-lite"; .\gradlew.bat testDebugUnitTest` and
      `cd "d:\Ola s1 pro key\s1-installer"; .\gradlew.bat assembleDebug` — both BUILD SUCCESSFUL.
