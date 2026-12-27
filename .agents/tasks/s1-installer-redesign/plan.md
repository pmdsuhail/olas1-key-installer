# Implementation Plan — Ola Key Manager (s1-installer redesign)

Source of truth: `d:\Ola s1 pro key\.agents\tasks\s1-installer-redesign\design.md` (revision 4, APPROVED per
`design-review.json`) and `task.md`. This plan sequences the design faithfully; no architecture decisions are
re-made here. All paths are absolute. Working directory for every Gradle command is
`d:\Ola s1 pro key\s1-installer`. Shell is Windows PowerShell. No `git init`/commit. Do not modify anything
under `s1-key-lite\` or `esp32-key-remote\`. Keep the Google-hosted Maven mirror in `settings.gradle.kts`
untouched. No new Gradle dependency, no new test framework.

## Fail-closed contract (applies to every step below)

Every step that touches Kotlin/Gradle/resource files ends with a successful
`.\gradlew.bat assembleDebug` (run from `d:\Ola s1 pro key\s1-installer`) **and**, once the asset exists (step 2
onward), a verified size check of `app/src/main/assets/s1-key-lite.apk` greater than 1 MB. Record the Gradle
result and the `Get-Item` size output for every step in
`d:\Ola s1 pro key\.agents\tasks\s1-installer-redesign\build-log.md` (append, do not overwrite), so the reviewer
sees both pieces of evidence, not just the diff. Format per entry: step number, timestamp, Gradle command +
tail of output (BUILD SUCCESSFUL line), and the asset `Length` value.

---

- [ ] 1. Bundle the real s1-key-lite debug APK and its refresh-instructions file (requirement 1; design §8.1).
      Create the assets directory and copy the current debug APK verbatim; create the companion README.
      Files:
      - Create directory `d:\Ola s1 pro key\s1-installer\app\src\main\assets\`
      - Copy `d:\Ola s1 pro key\s1-key-lite\app\build\outputs\apk\debug\app-debug.apk` to
        `d:\Ola s1 pro key\s1-installer\app\src\main\assets\s1-key-lite.apk`
        (PowerShell: `Copy-Item "d:\Ola s1 pro key\s1-key-lite\app\build\outputs\apk\debug\app-debug.apk" "d:\Ola s1 pro key\s1-installer\app\src\main\assets\s1-key-lite.apk"`)
      - Create `d:\Ola s1 pro key\s1-installer\app\src\main\assets\README-update-apk.md` with the exact refresh
        procedure from design §8.1 (rebuild s1-key-lite → copy over this path → rebuild s1-installer; no
        build-time coupling between the two projects).
      Verify:
      - `Get-Item "d:\Ola s1 pro key\s1-installer\app\src\main\assets\s1-key-lite.apk" | Select-Object Length`
        reports a size > 1,000,000 bytes (source file is 56,468,646 bytes / ~54 MiB, confirmed on disk).
      - `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`) — BUILD SUCCESSFUL (adding a raw
        asset needs no Gradle change; this just confirms nothing is broken yet).
      - Append both results to `build-log.md`.

- [ ] 2. Replace `model/InstallState.kt` with the new sealed hierarchy from design §3.5, and add the two new
      model files `model/InstalledApp.kt` (§4.2) and `model/DiagnosticInfo.kt` (§6.2).
      `InstallState` becomes `Idle | Connecting | Connected(ip, installedApps, keyPresence) | UpdatingKey |
      Rescanning | Failed(message, wasConnected)`; add the sibling `KeyPresence` sealed class
      (`Absent | Outdated | UpToDate | NewerOnScooter | VersionUnknown | ScanFailed`) in the same file (design
      keeps them together). `InstalledApp.kt` adds `RawPackageEntry` and `InstalledApp` exactly as specified in
      §4.2. `DiagnosticInfo.kt` adds `DeviceInfo` and `RamInfo` exactly as specified in §6.2. This step only adds
      models; it does not yet wire them into the ViewModel or UI (those are separate steps below), so the old
      `InstallerViewModel.kt`/`MainActivity.kt` will not compile referencing the old `InstallState` shape until
      step 3 updates them — do this step and step 3 together before attempting a build, since splitting them
      would leave the tree non-buildable.
      Files:
      - Rewrite `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\model\InstallState.kt`
      - Create `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\model\InstalledApp.kt`
      - Create `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\model\DiagnosticInfo.kt`
      Verify: no standalone build yet (depends on step 3); proceed directly to step 3, then build once both are
      done. (See step 3's verify line for the actual gate.)

- [ ] 3. Extend `adb/ScooterAdbClient.kt` with every new scooter-side capability from design §2/§3.3/§3.4/§4.1,
      and change `shell()`/`executeRaw()` from `private fun` to `internal fun` (design §2 R4-3).
      Add, in this file: `data class RawPackageEntry` import from the model file; `sealed class ScanResult`
      (`Ok(entries)` / `Failed(reason)`, §4.1) — place this sealed class here or in `model/InstalledApp.kt`
      (co-locate with `ScooterAdbClient` since it's this client's own return type, matching how `InstallState`
      lives separately from the client that produces it is the existing project convention... — concretely:
      define `ScanResult` in `ScooterAdbClient.kt` itself, next to `listThirdPartyPackages()`); a pure top-level
      `fun parsePackageLines(out: String): List<RawPackageEntry>` (§4.1, unit-testable in isolation);
      `fun listThirdPartyPackages(): ScanResult` (`pm list packages -3 -f`, status `0..1` or exception →
      `Failed`, §4.1); `fun resolveLabel(pkg: String): String?` (`dumpsys package <pkg>` grep for
      `nonLocalizedLabel=`, §4.2 step 1 — returns null on any failure/absence, never throws); `fun
      fetchVersionCode(pkg: String): Long?` (`dumpsys package <pkg> | grep versionCode`, regex
      `Regex("versionCode=(\\d+)")`, §3.2 — null on parse failure); `fun launchPackage(packageName: String,
      activityClass: String? = null): Boolean` (exact body from §3.3, citing `ScooterManager.openApp`'s real
      `isError` check verified in this exploration: `status in 0..1 && !out.contains("No activities found") &&
      !out.contains("monkey aborted")`); `fun uninstallPackage(packageName: String): Boolean` (`pm uninstall
      <pkg>`, success iff `status in 0..1 && out.contains("Success") && !out.contains("Failure")`, §4.3); `fun
      goHome(): Boolean` (exact body from §3.4: `shell("am start -n com.olaelectric.hmiclient/.MainActivity")`
      then unconditionally `shell("input keyevent 3")`, return `status in 0..1` of the first call only — no text
      check, matching the real `ScooterManager.openDashboardHome()` body verified during this exploration); `fun
      fetchDeviceInfo(): DeviceInfo` (four `getprop`/`id -u` calls per §6.2, mirroring the verified
      `ScooterManager.fetchScooterInfo()` body: `id -u`, `getprop ro.build.version.release`, `getprop
      ro.build.display.id`, `getprop ro.product.model`, `getprop persist.ola.security.scootermode`); `fun
      fetchRamInfo(): RamInfo?` (`cat /proc/meminfo`, parse `MemTotal`/`MemAvailable` falling back to
      `MemFree+Buffers+Cached`, mirroring the verified `ScooterManager.fetchRamInfo()` parsing logic exactly);
      `fun fetchStorageInfo(): String` (`df -h /data`, raw text, §6.2 card 3); `fun openSettingsAction(action:
      String): Boolean` (`am start -a <action>`, status `0..1`, §6.1 settings-shortcuts row). Change `private
      fun executeRaw` and `private fun shell` to `internal fun`. Do not alter `executeRaw`'s
      `host ?: throw IllegalStateException("Not connected")` guard logic, `connect()`'s throw-on-failure
      contract, or `installApk()`/`publicKey()`/`unlockAdb()` — all unchanged per design §2.
      Files: `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\adb\ScooterAdbClient.kt`
      Verify:
      - `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`) — must fail at this point only if
        `InstallerViewModel.kt`/`MainActivity.kt` still reference the old `InstallState`/`ScooterAdbClient`
        shapes; since step 4 rewrites those next, it is acceptable for the build to be red between steps 2-3 and
        green only after step 4. State this explicitly in `build-log.md` for this step ("interim, not yet
        buildable — proceeds to step 4") rather than claiming a false pass.

- [ ] 4. Rewrite `InstallerViewModel.kt` with the new state machine (design §3.1-§3.2, §8.2) and extend
      `MainActivity.kt` with the redesigned Main screen (design §1, §3, §4.4, §5.1, §7).
      This is the step that makes the tree buildable again after steps 2-3. `InstallerViewModel`: a second
      `StateFlow<BundleState>` (`Preparing | Ready(BundledApk) | Error`) populated by `ensureBundledApk()` run
      in `viewModelScope.launch(Dispatchers.IO)` from `init` exactly as specified in §8.2 (asset → cache copy,
      stamp-file skip-check keyed on `packageManager.getPackageInfo(packageName, 0).lastUpdateTime`, tmp-file
      rename, `getPackageArchiveInfo` sanity check against `OLA_KEY_PACKAGE =
      "com.aistudio.s1keylite.lite01"`); `connect(ip)` now runs sweep → `ScooterAdbClient.connect` → `unlockAdb`
      → package scan as one pipeline reporting `Connecting` then `Connected(ip, installedApps, keyPresence)` or
      `Failed`, with the one `try/catch` around `client.connect(ip)` converting its thrown `IOException` into
      `Failed(message, wasConnected = false)` (§2 R4-3); a `scan()` helper calls
      `client.listThirdPartyPackages()`, maps `RawPackageEntry` → `InstalledApp` (sort by package name, resolve
      labels + versionCode for first 20 only per §4.2, fallback name-from-package for the rest), and computes
      `keyPresence` via the exact derivation rule in §3.2 (`Absent`/`VersionUnknown`/`Outdated`/`UpToDate`/
      `NewerOnScooter`) by comparing against `BundleState.Ready`'s `versionCode` (if not yet `Ready`, treat as
      not-yet-comparable and keep the Update Key button disabled, per §3.2's "greyed... before the first
      successful Connect" — extended here to "before `BundleState.Ready`" as the same gating idea); `updateKey()`
      refuses on `NewerOnScooter` with the exact message from §3.2's edge case, otherwise extracts/installs via
      the existing `client.installApk(ip, bundledApk.file)` then rescans; `openOlaKey()` calls
      `client.launchPackage("com.aistudio.s1keylite.lite01", "com.example.s1keylite.MainActivity")`; `exit()`
      calls `client.goHome()`; `openApp(pkg)`/`uninstallApp(pkg)` for arbitrary rows call
      `client.launchPackage(pkg)` / `client.uninstallPackage(pkg)` then rescan. `MainActivity.kt`: remove the SAF
      `ActionResultContracts.OpenDocument` picker entirely; add `var screen by remember { mutableStateOf<Screen>(Screen.Main) }`
      (`Screen = Main | Garage | Terminal`, §1); render the Main screen with the status row (Connecting
      spinner / Connected-green-dot / Failed-with-Retry per §3.1), the four primary buttons (Connect / Update
      Key context-sensitive label per the §3.2 table / Open Ola Key / Exit) each gated per §3's enabled-state
      rules, the installed-app list section below them (§4.4, plain `forEach` of rows with Open/Uninstall
      `IconButton`s, confirmation `AlertDialog` before any uninstall per §4.3), a "Garage" button, and the
      bottom-left version label wired to `ui/TapGate.kt`'s `registerTap` (added in step 5 — if step 5 has not
      landed yet, stub the tap handler as a no-op and revisit; prefer doing step 5 first or in the same pass to
      avoid this stub). Update `res/values/strings.xml` (`app_name` = "Ola Key Manager", button copy per §0) and
      `AndroidManifest.xml` (label only, no new permissions).
      Files:
      - Rewrite `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\InstallerViewModel.kt`
      - Rewrite `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\MainActivity.kt`
      - Rewrite `d:\Ola s1 pro key\s1-installer\app\src\main\res\values\strings.xml`
      - Modify `d:\Ola s1 pro key\s1-installer\app\src\main\AndroidManifest.xml` (label attribute only)
      Verify:
      - `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`) — BUILD SUCCESSFUL.
      - `Get-Item "d:\Ola s1 pro key\s1-installer\app\src\main\assets\s1-key-lite.apk" | Select-Object Length`
        still > 1 MB (confirms this step did not disturb the bundled asset).
      - Append both to `build-log.md`.

- [ ] 5. Create `ui/TapGate.kt` with the pure `registerTap` function (design §5.1) and wire it into the Main
      screen's version label from step 4, replacing any stub.
      `fun registerTap(taps: List<Long>, now: Long, windowMs: Long = 3000, required: Int = 5): TapResult` where
      `TapResult(taps: List<Long>, triggered: Boolean)`: append `now`, drop entries older than `now - windowMs`,
      `triggered = filtered.size >= required`. The Main screen keeps `var taps by remember { mutableStateOf(emptyList<Long>()) }`,
      calls `registerTap(taps, System.currentTimeMillis())` from the version `Text`'s `clickable`, updates
      `taps` to the result's list, and on `triggered` opens the password dialog and resets `taps` to empty.
      Files:
      - Create `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\ui\TapGate.kt`
      - Modify `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\MainActivity.kt`
        (wire the tap handler; remove any step-4 stub)
      Verify: `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`) — BUILD SUCCESSFUL; append to
      `build-log.md` with the asset size check repeated.

- [ ] 6. Create `auth/AdminGate.kt` (design §5.2) — the installer's own copy with the placeholder hash for the
      literal password `"admin"` (not `"s1admin"`).
      Reproduce `s1-key-lite/app/src/main/java/com/example/s1keylite/auth/AdminGate.kt`'s exact mechanism
      (SHA-256 hex compare, `Log.w` placeholder reminder) in package `com.example.s1installer.auth`, with
      `PLACEHOLDER_HASH_HEX` set to the SHA-256 hex digest of the literal string `admin` (compute it; do not
      guess a value — e.g. via PowerShell
      `[System.BitConverter]::ToString([System.Security.Cryptography.SHA256]::Create().ComputeHash([System.Text.Encoding]::UTF8.GetBytes("admin"))).Replace("-","").ToLower()`
      — the design doc's own listed constant is provided as a starting point in §5.2 but must be independently
      verified to be the real SHA-256 of "admin" before use, since a transcription error here would silently
      lock out the admin gate).
      Files: Create `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\auth\AdminGate.kt`
      Verify: `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`) — BUILD SUCCESSFUL. Also spot
      check the hash independently with the PowerShell one-liner above and confirm it matches the constant
      written into the file (paste the computed hex into `build-log.md` for this step as evidence, alongside the
      Gradle result).

- [ ] 7. Create `ui/AdbTerminalViewModel.kt` (design §5.3) — the installer's own terminal ViewModel calling
      `ScooterAdbClient.shell()` instead of a static `GrpcWire.executeAdbCommand`.
      Reproduce `s1-key-lite`'s `AdbTerminalViewModel.kt` shape (`AdbLogEntry(timestampMs, command, resultText,
      success)`, `_log: MutableStateFlow<List<AdbLogEntry>>`, `wrapIfNeeded` space/quote-detection → base64
      `sh -c` wrap, `clear()`), but `runCommand(raw)` calls the installer's own `ScooterAdbClient` instance
      (constructor-injected or passed in, since this ViewModel needs a reference to the same client the rest of
      the app uses — plain `ViewModel` constructor param is fine, matching how `InstallerViewModel` already
      constructs its own `ScooterAdbClient(AdbKeyStore(app))`; thread the same client instance through rather
      than creating a second one, so Terminal commands run against the same connected `host`). Catches
      `IOException` into a `success=false` log entry with `"gRPC daemon unreachable: <msg>"` text, matching
      s1-key-lite's pattern.
      Files: Create
      `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\ui\AdbTerminalViewModel.kt`
      Verify: `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`) — BUILD SUCCESSFUL; append to
      `build-log.md`.

- [ ] 8. Build the Mechanic Mode terminal screen and wire `Screen.Terminal` into `MainActivity.kt` (design §5.3,
      §5.4).
      Full-screen Composable (reusing the `Dialog(usePlatformDefaultWidth = false)`-equivalent full-screen
      layout pattern from s1-key-lite's `AdbTerminalDialog`, rendered here as a plain screen since there is no
      `NavHost`/dialog-over-Main needed per §1): command input + Run button (enabled only when
      `commandInput.isNotBlank() && !running`, mirroring s1-key-lite's guard) + scrollable timestamped log +
      Clear button + Export button; a small "Connection" card showing the resolved scooter IP, the raw `pm list
      packages -3 -f` byte count, and a "Re-run discovery sweep" button; a "Close" `TextButton` resetting
      `screen` to `Screen.Main`. Export uses `ActivityResultContracts.CreateDocument("text/plain")` with the
      suggested name `"ola-key-manager-adb-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"`
      and the identical block format from s1-key-lite's `formatLog()` (`timestamp  SUCCESS/FAILED  command` then
      `  -> resultText`, blank line between entries), satisfying requirement 5's "download all the cmds run and
      result in text file."
      Files: Modify `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\MainActivity.kt`
      (add the Terminal screen Composable and the password-dialog → `screen = Screen.Terminal` transition from
      step 5/6's tap gate + `AdminGate.check`)
      Verify: `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`) — BUILD SUCCESSFUL; append to
      `build-log.md` with the asset size check repeated.

- [ ] 9. Build the Garage/Diagnose screen (design §6) and wire `Screen.Garage` into `MainActivity.kt`.
      Four independently-loadable cards per §6.2: Device info (`fetchDeviceInfo()`), Memory (`fetchRamInfo()`),
      Storage (`fetchStorageInfo()`, raw monospace text), Quick settings shortcuts (six chips — Wi-Fi, Bluetooth,
      Apps, Display, Sound, Date/Time — each calling `openSettingsAction("android.settings.<X>_SETTINGS")`, per
      the action names implied by `ScooterManager.openSettings`'s own `action` parameter convention verified
      during exploration). Each card has its own spinner and its own "Load"/"Refresh" button, no blocking
      fetch-everything-at-once call. A "Close"/"Back" `TextButton` resets `screen` to `Screen.Main`. Reachable
      from a "Garage" button on Main, enabled once connected — not gated behind Mechanic Mode (requirement 6).
      Files: Modify `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\MainActivity.kt`
      (add the Garage screen Composable and its wiring to the "Garage" button from step 4)
      Verify: `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`) — BUILD SUCCESSFUL; append to
      `build-log.md` with the asset size check repeated.

- [ ] 10. Create `ui/theme/Theme.kt` (design §7) with the installer's own blue-primary Material3 scheme, and
      apply it from `MainActivity.kt` in place of the current bare `MaterialTheme { ... }` wrapper.
      Same structural shape as `s1-key-lite/ui/theme/Theme.kt` (`darkColorScheme`/`lightColorScheme` populating
      `primary`/`onPrimary`/`primaryContainer`/`onPrimaryContainer`/`secondaryContainer`/`onSecondaryContainer`,
      `isSystemInDarkTheme()`-driven), with primary `Color(0xFF1565C0)` per §7. Expose a composable entry point
      (e.g. `OlaKeyManagerTheme`) mirroring `S1KeyLiteTheme`'s signature. `CenterAlignedTopAppBar(title = {
      Text("Ola Key Manager") })` already matches the existing top bar component choice (confirmed:
      `MainActivity.kt` already uses `CenterAlignedTopAppBar`), so only the title string and the theme wrapper
      change here, not the app-bar component itself.
      Files:
      - Create `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\ui\theme\Theme.kt`
      - Modify `d:\Ola s1 pro key\s1-installer\app\src\main\java\com\example\s1installer\MainActivity.kt`
        (swap `MaterialTheme { ... }` for the new `OlaKeyManagerTheme { ... }` wrapper)
      Verify: `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`) — BUILD SUCCESSFUL; append to
      `build-log.md` with the asset size check repeated. This is the last Kotlin/resource-authoring step, so
      also do a final full-tree sanity pass: `.\gradlew.bat assembleDebug` once more from a clean invocation
      (no `--offline`, allow it to re-resolve) to confirm the Google-hosted Maven mirror in `settings.gradle.kts`
      was not touched and dependency resolution still succeeds unchanged.

- [ ] 11. Final consolidated verification and manual-verification-items note.
      Run the full build once more and re-confirm the bundled asset. Write the Final Report content (what was
      built, exact files changed/created, naming scheme and why, Gradle build result, and the manual-hardware
      verification list from design §13 — real discovery sweep, real ADB-key bind-mount injection, real
      `dadb.install()` replace-install behavior, whether `dumpsys package` exposes `nonLocalizedLabel`/
      `versionCode=` on this image, real `pm list packages -3 -f` output format, real `am start`/`monkey` launch
      status codes, Garage screen's real data) as the final entry in `build-log.md`, since the task's gate asks
      the reviewer to see this evidence directly rather than inferring it from the diff.
      Files: Append to `d:\Ola s1 pro key\.agents\tasks\s1-installer-redesign\build-log.md` (no source changes).
      Verify:
      - `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`) — BUILD SUCCESSFUL.
      - `Get-Item "d:\Ola s1 pro key\s1-installer\app\src\main\assets\s1-key-lite.apk" | Select-Object Length`
        > 1 MB.
      - Both outputs pasted verbatim into the final `build-log.md` entry.

---

## Notes and assumptions carried from the design (not re-decided here)

- `dadb.install()` is assumed to replace-install over an existing package (design §3.2, unverified against
  dadb's internals — flagged for manual hardware verification, not something this plan re-litigates).
- The exact `android.settings.<X>_SETTINGS` action strings for the six Garage shortcuts are not spelled out
  verbatim in the design excerpt read during planning; the implementer should read
  `ola-s1-mods-main/android/app/src/main/java/com/asjohn720/s1mods/ui/screens/ToolboxScreen.kt`'s own shortcut
  list (cited in design §6.1) while implementing step 9, to use the exact same action strings rather than
  guessing standard Android settings-intent action names.
- Steps 2-3 are deliberately sequenced before step 4 even though the tree is not buildable in between; this
  mirrors the design's own file-dependency order (models → client extensions → ViewModel/UI) and avoids a
  larger, harder-to-review single step. Do not stop and declare step 2 or 3 "done" on a red build — proceed
  directly into the next step before the first Gradle verification is run.
