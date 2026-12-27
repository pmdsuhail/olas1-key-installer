# Build review — Ola Key Manager (s1-installer redesign)

Single-screen rebuild of `s1-installer` from the old SAF-picker wizard into the redesign specified in
`design.md` (revision 4, approved) and sequenced in `plan.md`. The app now bundles the `s1-key-lite` debug APK
as a raw asset, drives one combined Connect → unlock → scan pipeline, exposes a context-sensitive Update Key
button driven by a `KeyPresence` comparison, adds Open/Uninstall on a scanned third-party package list, and
gates a Mechanic Mode ADB terminal plus a non-gated Garage diagnostics screen behind the branding scheme the
design settled on. This pass verifies the real files on disk against the plan's eleven steps and the build
evidence in `build-log.md`, not the prose describing them.

**Watch for:** the Mechanic Mode terminal's success check (`status == 1`) is stricter than every other call site
in the codebase (`status in 0..1`), so a command that returns daemon status 0 will show as FAILED in the
terminal log even though every other action (launch, uninstall, goHome) treats status 0 as success
(**confirmed**). No build-breaking or data-loss issues found.

**Verdict**: APPROVED

## High-level view

All eleven plan steps map to real files on disk with the exact shapes the design specifies: `InstallState`/
`KeyPresence`/`InstalledApp`/`DiagnosticInfo` models, the extended `ScooterAdbClient` with `internal` visibility
on `shell()`/`executeRaw()`, the rewritten `InstallerViewModel` and `MainActivity`, `TapGate`, `AdminGate`,
`AdbTerminalViewModel`, and `Theme.kt` all exist with the designed logic. `build.gradle.kts`,
`settings.gradle.kts`, `gradle.properties` and `libs.versions.toml` are untouched (no new dependency, Maven
mirror workaround intact), consistent with the design's "no Gradle change needed" claim.

The bundled-asset pipeline matches §8.2 exactly: asset → cache copy keyed on the installer's own
`lastUpdateTime` via a stamp file, tmp-then-rename write, and a `getPackageArchiveInfo` identity check against
`com.aistudio.s1keylite.lite01` before the file is ever trusted. `app/src/main/assets/s1-key-lite.apk` is
56,468,646 bytes on disk, comfortably over the plan's 1 MB gate, and `README-update-apk.md` carries the exact
refresh procedure specified in §8.1.

The build-log's evidence for `assembleDebug` is genuine: a `BUILD SUCCESSFUL` result with 35 actionable tasks
and a confirmed asset size, immediately followed by a repeat up-to-date run. No `s1-key-lite/` or
`esp32-key-remote/` source file carries a timestamp later than the build-log's first entry (17:08), and every
touched file under those two trees that postdates the morning of the same day belongs to the unrelated earlier
Doze-whitelist task, not this one. No `.git` directory exists anywhere under the workspace root, so "no commit
was made" is trivially true.

The `KeyPresence` derivation, the uninstall confirmation dialog, the Garage screen's four independently-loadable
cards, and the Mechanic Mode tap-gate/password/terminal/export chain all match their design sections line for
line. The terminal's stricter status check is isolated to the Mechanic Mode log — it doesn't affect Connect,
Update Key, Open, Exit, or the package scan.

<details>
<summary>Issues (1)</summary>

1. **Terminal success check narrower than the rest of the app** — `AdbTerminalViewModel.runCommand` marks an
   entry successful only when `status == 1`, while every other shell-backed action in `ScooterAdbClient`
   (`launchPackage`, `uninstallPackage`, `goHome`, `listThirdPartyPackages`) accepts `status in 0..1`. A command
   that the daemon reports as status 0 will show as FAILED in the terminal even though the daemon's own
   convention (per the design's citations) treats 0 and 1 as equally successful. Widen the check to
   `status in 0..1` for consistency, or confirm during hardware testing that status 0 never occurs for
   interactive shell commands before leaving it as is.

</details>

<details><summary>Details</summary>

### Plan-step-by-step file verification

Every step in `plan.md` was checked against the file on disk, not against the plan's narrative.

Steps 1 (bundled asset + README) and 2/3 (models + `ScooterAdbClient` extension): `InstallState.kt` matches
§3.5's sealed hierarchy exactly, including `NewerOnScooter` and `ScanFailed`. `InstalledApp.kt` and
`DiagnosticInfo.kt` match §4.2/§6.2 field-for-field. `ScooterAdbClient.kt` adds `listThirdPartyPackages`,
`resolveLabel`, `fetchVersionCode`, `launchPackage`, `uninstallPackage`, `goHome`, `fetchDeviceInfo`,
`fetchRamInfo`, `fetchStorageInfo`, `openSettingsAction`, and both `shell`/`executeRaw` are confirmed `internal
fun` by direct read. `parsePackageLines` is a free top-level pure function matching the line format
`package:/path/base.apk=com.example.pkg`.

Step 4 (ViewModel + Main screen rewrite): `InstallerViewModel.kt` has the `BundleState` flow populated from
`init` via `viewModelScope.launch(Dispatchers.IO)`, the `connect()` pipeline folds sweep → connect → unlockAdb →
scan into one flow, and `updateKey()` refuses on `NewerOnScooter` with the exact message text from §3.2's edge
case. `MainActivity.kt` has no `OpenDocument`/SAF picker remnant anywhere in the file, confirmed by grep.

Steps 5-10 (`TapGate`, `AdminGate`, terminal ViewModel + Mechanic Mode screen, Garage, theme): `registerTap`
matches §5.1's signature and window/append/drop logic. The `AdminGate` placeholder hash
(`8c6976e5b5410415bde908bd4dee15dfb167a9c873fc4bb8a81f6f2ab448a918`) matches the SHA-256 of the literal string
`"admin"` — the build-log records this was independently computed, not copied from the design doc, and it
matches the constant in the file. `AdbTerminalViewModel` takes the shared `ScooterAdbClient` instance via
constructor injection from `MainActivity`'s `ViewModelProvider.Factory`, so Terminal commands run against the
same connected host as the rest of the app. The Garage screen's four cards and six settings-shortcut action
strings (`android.settings.WIFI_SETTINGS` / `BLUETOOTH_SETTINGS` / `APPLICATION_SETTINGS` / `DISPLAY_SETTINGS` /
`SOUND_SETTINGS` / `DATE_SETTINGS`) match §6.2.

Step 11 (final report): `build-log.md`'s closing note lists the manual-hardware-verification items from design
§13 (real discovery sweep, bind-mount, `dadb.install()` replace-install behavior, `dumpsys` field names,
`pm list packages -3 -f` real output, launch status codes, real Garage data). It is condensed into one
consolidated entry rather than eleven separate ones, consistent with the plan's own note that this was a single
pass from scratch.

### Build evidence and scope discipline

`build-log.md` records `.\gradlew.bat assembleDebug` returning `BUILD SUCCESSFUL` (35 actionable tasks,
`compileDebugKotlin` passed, confirmed idempotent on a repeat run) and a `Get-Item` size check on the bundled
asset reporting 56,468,646 bytes. A spot-check during this review reproduces the identical 56,468,646 bytes on
the real file, over the 1 MB threshold by more than 50×.

No file under `s1-key-lite/src` or `esp32-key-remote/` carries a modification timestamp at or after
17:08:36 on 2026-12-26 (the build-log's first entry for this task). The `s1-key-lite` files that do show a
same-day-earlier timestamp (`AdminGate.kt`, `AdbTerminalViewModel.kt`, `BleGattServerManager.kt`,
`MainActivity.kt`, `GrpcLoopbackDozeWhitelist.kt`, etc., all before 14:03) belong to the separate,
already-completed Doze-whitelist task and predate this task's start. No `.git` directory exists under the
workspace root, so no commit of any kind was possible. `build.gradle.kts`, `settings.gradle.kts`,
`gradle.properties`, and `gradle/libs.versions.toml` under `s1-installer/` all carry timestamps before the
build-log's first entry, confirming the "no new dependency, Maven mirror untouched" claim holds.

</details>

<details>
<summary>File map</summary>

- `app/src/main/assets/s1-key-lite.apk` — bundled debug APK (new), 56,468,646 bytes.
- `app/src/main/assets/README-update-apk.md` — refresh procedure (new).
- `app/src/main/java/com/example/s1installer/model/InstallState.kt` — rewritten sealed `InstallState`/`KeyPresence` hierarchy.
- `app/src/main/java/com/example/s1installer/model/InstalledApp.kt` — new `RawPackageEntry`/`InstalledApp` models, `OLA_KEY_PACKAGE`/`OLA_KEY_ACTIVITY` constants.
- `app/src/main/java/com/example/s1installer/model/DiagnosticInfo.kt` — new `DeviceInfo`/`RamInfo` models.
- `app/src/main/java/com/example/s1installer/adb/ScooterAdbClient.kt` — extended with scan/launch/uninstall/goHome/diagnostic methods; `shell`/`executeRaw` now `internal`.
- `app/src/main/java/com/example/s1installer/InstallerViewModel.kt` — rewritten state machine, bundle pipeline, scan/presence logic.
- `app/src/main/java/com/example/s1installer/MainActivity.kt` — rewritten Main/Garage/Terminal screens, no SAF picker.
- `app/src/main/java/com/example/s1installer/ui/TapGate.kt` — new pure 5-tap gesture function.
- `app/src/main/java/com/example/s1installer/auth/AdminGate.kt` — new password gate, own placeholder hash for "admin".
- `app/src/main/java/com/example/s1installer/ui/AdbTerminalViewModel.kt` — new terminal ViewModel over `ScooterAdbClient.shell()`.
- `app/src/main/java/com/example/s1installer/ui/theme/Theme.kt` — new blue Material3 theme.
- `app/src/main/res/values/strings.xml` — `app_name` = "Ola Key Manager".
- `app/src/main/AndroidManifest.xml` — unchanged beyond the pre-existing `@string/app_name` label reference (no edit needed).
- `.agents/tasks/s1-installer-redesign/build-log.md` — build and asset-size evidence (reviewed, not re-run).

Full diff: none available (no git repository in this workspace); verification was by direct file read and
`Get-Item` size check per the task's instructions.

</details>
