# Final report: Ola Key Manager (s1-installer redesign)

## What was built

`s1-installer` was rebuilt from a four-screen wizard with a file picker into a single-screen companion app named **Ola Key Manager**. It installs and manages `s1-key-lite` (applicationId `com.aistudio.s1keylite.lite01`) on the scooter.

- **No APK picker.** The `s1-key-lite` debug APK is bundled as an asset. It is copied to cache once per installer build, and its package identity is checked before use.
- **Connect to Scooter.** One tap runs the whole pipeline: subnet sweep, connect, ADB-key unlock (bind-mount), then a package scan. The status row shows Connecting, Connected or Failed.
- **Update Key.** The button label depends on the scanned Ola Key state:
  - Absent: "Install Ola Key".
  - Outdated: "Update Ola Key (vX → vY)".
  - Same version: "Ola Key Up To Date", still tappable for a forced reinstall.
  - Scooter has a newer version: "Ola Key Up To Date (newer)". The install is refused.
  - Scan failed: "Retry Scan".
  - Version unreadable: "Update Ola Key".
- **Open Ola Key.** Launches `com.aistudio.s1keylite.lite01/com.example.s1keylite.MainActivity`.
- **Exit to Ola.** Returns the scooter's screen to the Ola dashboard (`com.olaelectric.hmiclient/.MainActivity`, then `input keyevent 3`).
- **Installed third-party apps list.** Each row has Open and Uninstall. Uninstall asks for confirmation first.
- **Garage (diagnostics).** Not gated. It has four cards that load independently: Device info, Memory, Storage, and six quick-settings shortcuts.
- **Mechanic Mode.** Tap the bottom-left version label 5 times within 3 seconds, then enter the password `admin`. This opens an ADB terminal with a timestamped log, Clear, and Export to a text file. It also has a Connection card with a "re-run discovery sweep" button.
- **Theme.** Blue-primary Material3, light and dark.

## Files changed or created

All paths are under `d:\Ola s1 pro key\s1-installer\app\src\main\`.

New:
- `assets/s1-key-lite.apk` (56,468,646 bytes)
- `assets/README-update-apk.md`
- `java/com/example/s1installer/model/InstalledApp.kt`
- `java/com/example/s1installer/model/DiagnosticInfo.kt`
- `java/com/example/s1installer/ui/TapGate.kt`
- `java/com/example/s1installer/ui/AdbTerminalViewModel.kt`
- `java/com/example/s1installer/ui/theme/Theme.kt`
- `java/com/example/s1installer/auth/AdminGate.kt`

Rewritten:
- `java/com/example/s1installer/model/InstallState.kt` (now also holds `KeyPresence`)
- `java/com/example/s1installer/InstallerViewModel.kt`
- `java/com/example/s1installer/MainActivity.kt` (Main, Garage and Terminal screens)
- `res/values/strings.xml` (`app_name` = "Ola Key Manager")

Extended:
- `java/com/example/s1installer/adb/ScooterAdbClient.kt`
  - `shell()` and `executeRaw()` changed from `private` to `internal`.
  - Added `listThirdPartyPackages`, `parsePackageLines`, `resolveLabel`, `fetchVersionCode`, `launchPackage`, `uninstallPackage`, `goHome`, `fetchDeviceInfo`, `fetchRamInfo`, `fetchStorageInfo` and `openSettingsAction`.

Unchanged:
- `AndroidManifest.xml`. The label already references `@string/app_name`.
- `GrpcWire.kt`, `AdbKeyStore.kt`, `ScooterDiscovery.kt`.
- `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `libs.versions.toml`. No new dependency was added, and the Maven mirror workaround is intact.
- Nothing under `s1-key-lite\` or `esp32-key-remote\`.

Nothing was committed. There is no `.git` directory in the workspace.

## Naming scheme

The scheme uses a garage metaphor:
- **Ola Key Manager**: app name and main screen title.
- **Connect to Scooter**, **Update Key** (context-sensitive), **Open Ola Key**, **Exit to Ola**: the four primary buttons.
- **Garage**: the diagnostics hub. It is open to any user.
- **Mechanic Mode**: the hidden admin terminal.

## Validation

Source: `build-log.md`, entry 2026-12-26T17:08:36.

- **Gradle command:** `.\gradlew.bat assembleDebug` (cwd `d:\Ola s1 pro key\s1-installer`).
- **Outcome:** BUILD SUCCESSFUL. 35 actionable tasks, `compileDebugKotlin` passed, and a repeat run was up to date. The built installer APK is 39,758,358 bytes, because assets are compressed.
- **Asset-size check:** `Get-Item '...\assets\s1-key-lite.apk' | Select-Object Length` returned 56,468,646 bytes. That is above the 1 MB gate. `build-review.md` reproduced the same figure.
- **AdminGate hash:** the SHA-256 of `admin` is `8c6976e5b5410415bde908bd4dee15dfb167a9c873fc4bb8a81f6f2ab448a918`, computed independently and matching the constant in the file.
- **Build-review verdict:** APPROVED. It found no build-breaking or data-loss issues. It also confirmed there is no SAF picker left and that `s1-key-lite\` and `esp32-key-remote\` were not modified.
- **Open review item (not fixed):** `AdbTerminalViewModel.runCommand` treats only `status == 1` as success. Every other shell call accepts `status in 0..1`. A command that returns status 0 would show as FAILED in the terminal log. The review recommends widening the check or confirming on hardware that status 0 never occurs.
- No unit tests were added, and none were run beyond the build. There is no on-device run.

## Still requires manual verification on real hardware

These items depend on the vendor head unit's real behavior. The code was written from the design and from S1Mods precedents, and none of it has run against the scooter.

1. **Package scan output format.**
   - The parser assumes `pm list packages -3 -f` prints lines like `package:/data/app/.../base.apk=com.pkg`. The real output on this image is unconfirmed.
   - The same applies to whether `dumpsys package` exposes `nonLocalizedLabel=` and `versionCode=`. If it doesn't, rows fall back to names derived from the package name, and the Ola Key version shows as unknown ("Update Ola Key").
   - The daemon's status codes for these calls also need checking. A scan with a bad status is reported as `ScanFailed`, not as an empty list.
2. **Launch, uninstall and goHome shell commands.**
   - `am start -n`, `monkey -p ... LAUNCHER 1`, `pm uninstall` and the Exit sequence were modeled on S1Mods' `ScooterManager`. S1Mods runs them over a dadb shell, but here they go through the gRPC `ExecuteADBCommand` path.
   - The status codes and output text that the daemon returns for a successful or failed launch, uninstall and home action are unverified.
   - Open Ola Key needs a check that it really brings the app to the foreground over the locked Ola home screen.
3. **Garage and Diagnose real data.**
   - Check that the device info (`id -u`, `getprop` values), `/proc/meminfo` parsing and `df -h /data` return meaningful output on this head unit.
   - Check that the six `android.settings.*` shortcut actions open real screens on this Android build. A vendor-trimmed image may lack some of them.
4. **Bundled-APK install flow against the physical scooter.**
   - The end-to-end path is untested: Connect, discovery sweep, ADB-key bind-mount injection, then install of the bundled APK.
   - It is assumed that `dadb.install()` replaces an existing package. If real hardware reports `INSTALL_FAILED_ALREADY_EXISTS`, the fix is to push the file and run `pm install -r` through the shell path.
   - The downgrade guard (`NewerOnScooter`) and the forced-reinstall path both need a real run.
   - The bundled APK is a snapshot. Refresh it by following `assets/README-update-apk.md` whenever `s1-key-lite` changes.
5. **Mechanic Mode terminal.** Check the 5-tap gate, the `admin` password, command execution, and the Export file on the phone. Also resolve the status-check item under Validation.
