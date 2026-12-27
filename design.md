# Design: Ola Key Manager (s1-installer redesign)

**Revision 3.** This revises revision 2 in response to the latest `design-review.json` (CHANGES_REQUESTED, 5 findings plus 2 nits). Resolutions are listed at the end in §17. Sections changed in this round are tagged "(R3-n)". Revision 2 tags "(R2-n)" are kept, and §16 still records those responses.

## 0. Overview

`s1-installer` is being rebuilt from a four-screen SAF-picker wizard into a single-screen, polished companion
app for the `s1-key-lite` BLE-to-CAN bridge. The app keeps its existing transport stack untouched â€”
`GrpcWire.kt`'s hand-rolled HTTP/2 client against the loopback daemon at `127.0.0.1:50005`
(`wifican.WifiCanRpc/ExecuteADBCommand`), and `dadb` 1.2.10 for the real ADB connection on port 5555 used only
for `install`/`uninstall`/`shell`. Every new capability (package scan, launch, uninstall, diagnose, admin
terminal) is implemented as more calls through these same two paths; no new transport, dependency, or RPC shape
is introduced. The redesign touches exactly one module (`s1-installer`); `s1-key-lite` is read-only context
(manifest, `AdminGate.kt`, `AdbTerminalViewModel.kt`, `MainActivity.kt` are mined for the launcher-activity
name, the password-hash mechanism, and the terminal/log-export UI pattern, all reproduced rather than imported,
matching the existing anti-coupling convention between these two independent Gradle projects). The APK to
install is no longer picked by the user; it is bundled as a raw asset and copied to cache on a background thread (once per installer build, §8.2), making
every install/update action a single tap once connected.

**Branding.** The product being installed is "Ola Key" (`s1-key-lite`); this installer is its dedicated
companion, so it is named **Ola Key Manager**. App label (`strings.xml` `app_name`): "Ola Key Manager". Main
screen title: "Ola Key Manager". The four primary actions get product-flavored copy rather than generic verbs:
**Connect to Scooter**, **Update Key** (context-sensitive, see Â§3), **Open Ola Key**, **Exit to Ola**. The
diagnostics hub (mined from S1Mods, Â§6) is named **Garage** â€” it reads naturally as "things you do in a garage,
not on the road" (diagnostics, app management, raw data) and avoids reusing any S1Mods name. The hidden
power-user area (Â§5) is named **Mechanic Mode** â€” consistent with the Garage metaphor, signals "not for the
owner's daily use," and is distinct from "Diagnose/Garage" which stays available to any user. This keeps a
single coherent metaphor (Ola Key â†’ the thing being installed; Garage â†’ where you inspect it; Mechanic Mode â†’
where you take it apart) applied consistently across the manifest label, the main screen, and every button.

## 1. Navigation structure

**Decision: four flat Compose screens behind one `Screen` sealed-state in `MainActivity`, no `NavHost`.**
`s1-key-lite` itself has no navigation library (single `MainActivity` Composable with dialogs for the admin
terminal); `s1-installer` today is also a single Composable. A `NavHost`/`NavController` would be the first
navigation dependency added to the whole project family for an app with only four destinations, which is not
justified. Instead `MainActivity` holds a `var screen by remember { mutableStateOf<Screen>(Screen.Main) }`
(`Screen` = `Main | Garage | Terminal`) and renders the selected screen's Composable directly, exactly the
pattern `s1-key-lite`'s `MainActivity.kt` already uses for its password dialog / terminal dialog pair (local
`mutableStateOf<Boolean>` flags gating which Composable shows). The three screens:

- **Main** â€” the always-visible launcher screen: connection status, the three/four primary buttons, installed
  third-party app list with Open/Uninstall (Â§4), the "Garage" entry button, and the version-tap admin gate.
- **Garage** â€” the Diagnose screen (Â§6), reachable from a button on Main, not gated.
- **Terminal** (Mechanic Mode) â€” the raw ADB shell + diagnostics, reachable only after the 5-tap + password gate
  (Â§5); rendered as a full-screen Composable (reusing `s1-key-lite`'s `Dialog(usePlatformDefaultWidth = false)`
  pattern) rather than a dialog-over-Main, since it needs its own scrollable log plus an input bar and benefits
  from the full screen the same way `s1-key-lite`'s `AdbTerminalDialog` already claims full screen.

Back navigation: Garage and Terminal both render a "Close"/"Back" `TextButton` that resets `screen` to
`Screen.Main` (mirrors `AdbTerminalDialog`'s `onDismiss`); there is no system back-stack to manage since these
are not `Activity`/`Fragment` destinations, so the hardware/gesture back action on Garage or Terminal is left
to Android's default (exits the Activity) â€” acceptable because both screens already carry an explicit, visible
close affordance and this matches `s1-key-lite`'s own dialog-based screens, which do not intercept system back
either.

## 2. Project layout and files touched

All changes are inside `d:\Ola s1 pro key\s1-installer\`. No file under `s1-key-lite\` or `esp32-key-remote\` is
modified (manifest read-only).

```
s1-installer/
  app/
    src/main/
      assets/
        s1-key-lite.apk                      NEW â€” bundled APK (copy of app-debug.apk, see Â§8)
        README-update-apk.md                 NEW â€” refresh instructions (see Â§8)
      java/com/example/s1installer/
        (installer applicationId, for completeness (R3-7): com.aistudio.s1installer.lite01 - unchanged)
        MainActivity.kt                      REWRITTEN â€” Main/Garage/Terminal screens, no SAF picker
        InstallerViewModel.kt                REWRITTEN â€” new state machine, package scan, version compare
        grpc/GrpcWire.kt                     UNCHANGED (anti-drift comment preserved verbatim)
        adb/AdbKeyStore.kt                   UNCHANGED
        adb/ScooterAdbClient.kt              EXTENDED â€” add shell(), listThirdPartyPackages(), launchPackage(),
                                              uninstallPackage(), goHome(), install() reused as-is
        discovery/ScooterDiscovery.kt        UNCHANGED
        model/InstallState.kt                REWRITTEN â€” new sealed hierarchy (Â§3.3)
        model/InstalledApp.kt                NEW â€” package-scan row model (Â§4)
        model/DiagnosticInfo.kt              NEW â€” Garage screen data model (Â§6)
        auth/AdminGate.kt                    NEW â€” copy of s1-key-lite's AdminGate.kt pattern, own placeholder hash
        ui/AdbTerminalViewModel.kt            NEW â€” copy of s1-key-lite's terminal ViewModel, calling ScooterAdbClient.shell()
        ui/theme/Theme.kt                     NEW â€” Material3 theme matching s1-key-lite's scheme/typography (own palette)
      res/values/strings.xml                 REWRITTEN â€” "Ola Key Manager", button copy
      AndroidManifest.xml                    MODIFIED â€” label only ("Ola Key Manager"); no new permissions
    build.gradle.kts                          UNCHANGED (no new dependency; asset bundling needs no Gradle change)
  (settings.gradle.kts, gradle/libs.versions.toml, gradle.properties â€” UNCHANGED; the Google-hosted Maven Central
   mirror workaround in settings.gradle.kts is left exactly as-is per the task's explicit constraint)
```

No new Gradle dependency is needed anywhere in this redesign: the asset-to-cache-file copy uses
`android.content.res.AssetManager` (already available, no library), and every new scooter-side capability
(package list, launch, uninstall, home) is just a new shell string through the `shell()` helper that already
exists in `ScooterAdbClient` in spirit (today only `unlockAdb`/`push` build raw commands; Â§4 adds a general
`shell(command): Pair<Int, String>` entry point reusing the exact `sh -c echo${IFS}<b64>|base64${IFS}-d|sh` wrap
already written for `push`/`unlockAdb`, promoted from private to a small reusable private helper called by the
new public methods).

## 3. Main screen: Connect / Update Key / Open / Exit

### 3.1 Connect

Reuses the existing `InstallerViewModel` flow unchanged in substance: `findScooter()`'s subnet-sweep over
`ScooterDiscovery.sweep`, then `ScooterAdbClient.connect(ip)`'s `id -u` liveness probe, then
`unlockAdb(publicKey())`'s push-pubkey + bind-mount, then (new) an immediate package scan (Â§4) folded into the
same flow so "Connected" already carries the installed-app list and the Ola Key version without a second
round-trip. The UI shows a single status row: a spinner + "Connectingâ€¦" while sweeping/unlocking, then a
green dot + "Connected to <ip>" or a grey dot + "Not connected" with a "Connect to Scooter" button. Button is
disabled (shows spinner) while a connect attempt is in flight; a failed connect shows the failure reason inline
under the status row with the button re-enabled as "Retry" (same text, same action â€” connect() is idempotent to
call again).

Unlike the old design, the ADB-key bind-mount is now considered part of "Connect" rather than a separate step
gated behind "Install": the owner's direction ("once connected, another option Ola key installer") implies
Update Key should be immediately actionable right after Connect, so the unlock step moves earlier in the
pipeline (`connect()` now internally does: sweep â†’ `ScooterAdbClient.connect` â†’ `unlockAdb` â†’ package scan,
reporting one combined `Connecting` state and one combined `Connected`/`Failed` outcome). Previously "Install"
tap performed the unlock step on demand (`InstallState.UnlockingAdb` between `Connected` and `Installing`); this
is removed in favor of unlocking during Connect, since `Open Ola Key` and `Exit` also need the unlocked/`dadb`
channel and must not individually re-trigger an unlock.

### 3.2 Update Key (context-sensitive button, requirement 2)

**Decision: one button, label and action driven by a `KeyPresence` value derived purely from the package scan
(Â§4), no separate version-check RPC.** `KeyPresence` is computed once per successful Connect/rescan from the
scanned package list entry whose `packageName == "com.aistudio.s1keylite.lite01"` (confirmed applicationId from
`s1-key-lite/app/build.gradle.kts`), compared against the bundled asset's version (read once at ViewModel init
via `PackageManager.getPackageArchiveInfo` on the extracted asset file, Â§8):

| Scanned state | Bundled asset version vs. scanned | Button label | Tap action |
|---|---|---|---|
| Not present in scan | â€” | "Install Ola Key" | extract asset â†’ `dadb.install()` â†’ rescan |
| Present, `versionCode` < bundled | "Update Ola Key (v<scanned> â†’ v<bundled>)" | extract asset â†’ `dadb.install()` (replace-install, same as today) â†’ rescan |
| Present, `versionCode` == bundled | "Ola Key Up To Date" (still enabled) | same install call (force reinstall) â€” explicitly required, point 2 |
| Present, `versionCode` > bundled (newer on scooter than bundled asset) | "Ola Key Up To Date" (reuses the same label; "up to date" reads correctly since the scooter is not behind the bundled asset) | refused by the ViewModel pre-check with a clear message; no install call (see Edge cases below) |
| Scan itself failed (R2-5) | â€” | "Retry Scan" (label), tap re-runs the package scan only | rescan; never installs |
| Present, version unparseable | â€” | "Update Ola Key" | extract asset â†’ `dadb.install()` â†’ rescan |

**Assumption (R2-2), not verified against library internals:** `dadb.install()` is assumed to replace-install
over an existing package. The workspace contains only the compiled dadb 1.2.10 AAR, not its source, and
`ScooterAdbClient.installApk` only shows that `dadb.install(apkFile)` is called, not which `pm install` flags
it issues. The previously working installer reinstalled over an existing app, which is the only evidence. If
real hardware shows `INSTALL_FAILED_ALREADY_EXISTS`, the fix is to run the install through the shell path as
`pm install -r` after pushing the file, and this section and the downgrade edge case below must be revisited.
Every branch above calls the identical install path â€” only the label and the pre-tap decision of "should this button even be enabled" differ, and per
requirement 2 the button is never disabled solely because the version already matches (it stays tappable for a
forced reinstall). The button *is* disabled (shows a spinner, label unchanged) while an install is already
running, and disabled entirely (greyed, label "Update Key" with no version info) before the first successful
Connect, per requirement 3(b).

**Version detection method, concretely.** The scanned package list (Â§4) is produced from
`pm list packages -3 -f`, whose output lines look like `package:/data/app/~~<hash>/com.aistudio.s1keylite.lite01-<hash>/base.apk=com.aistudio.s1keylite.lite01`
â€” this gives the package name and its on-device APK path but not its version. To get `versionCode` without a
second generic RPC shape, the scan issues one additional targeted shell call only for the row matching
`com.aistudio.s1keylite.lite01` (not for every third-party package, keeping the common case cheap):
`dumpsys package com.aistudio.s1keylite.lite01 | grep versionCode` returns a line of the form
`    versionCode=1 minSdk=29 targetSdk=29`; `InstallerViewModel` parses the integer after `versionCode=` with a
regex (`Regex("versionCode=(\\d+)")`). This mirrors `ScooterManager.fetchScooterInfo()`'s existing pattern of
ä¸€ shelling targeted `getprop`/`dumpsys` calls and parsing the single line of interest â€” the same technique
already proven against this daemon. If the regex fails to match (malformed/truncated `dumpsys` output), the
scanned version is treated as "unknown," and the button falls back to "Update Ola Key" (safe default: offer to
install rather than falsely claim up-to-date) with no crash â€” a `null` `Int?` propagates through the `when`
and only the `== bundled` branch requires a non-null match, so "unknown" naturally routes to the "install/update"
label rather than "up to date."

The bundled asset's own `versionCode`/`versionName` are read once via
`packageManager.getPackageArchiveInfo(cachedApkFile.path, 0)?.let { it.longVersionCode to it.versionName }`
after the asset is first extracted to cache (Â§8) â€” no network, no manifest parsing by hand, using the Android
framework's own APK-metadata parser against the local file, which works without the APK being installed.

**Edge case â€” bundled asset older than what's on the scooter.** Stated explicitly rather than silently allowed:
if a developer ships `s1-installer` with a stale bundled APK after the scooter already has a newer
`s1-key-lite`, tapping "Ola Key Up To Date" to force-reinstall would downgrade it. Android's package installer blocks
downgrades unless a downgrade flag is passed (standard `pm install` behavior), and the design passes none.
**This depends on the unverified dadb flag assumption above (R2-2)**: if dadb internally passes `-d`, the
downgrade would silently succeed. The expected outcome is an install failure surfaced as
`InstallState.Failed("Install failed: INSTALL_FAILED_VERSION_DOWNGRADE")`. To not rely on the assumption, the
ViewModel also checks before installing: if `scannedVersionCode > bundledVersionCode`, it refuses with
`Failed("Scooter has a newer Ola Key (v<scanned>) than the bundled one (v<bundled>). Refresh the bundled APK.", true)`
and does not call dadb. The button label in that case is "Ola Key Up To Date" and the tap runs this check, so
"force reinstall" applies only to the equal-version case. This is accepted behavior (fail loud) rather than a bug to design around, consistent with the task's
"a human manually copies the new APK into s1-installer assets" convention: keeping the bundled APK current is a
process the owner already owns.

### 3.3 Open Ola Key (requirement 3c)

**Launcher activity, confirmed from the manifest (not assumed):** `s1-key-lite/app/src/main/AndroidManifest.xml`
declares exactly one `LAUNCHER`/`MAIN` activity, `android:name=".MainActivity"` under package
`com.example.s1keylite` (the Kotlin package; the manifest has no top-level `package=` attribute, so the
namespace comes from `app/build.gradle.kts`'s `namespace = "com.example.s1keylite"`), while the installed
**applicationId** (what `pm`/`am` address on the scooter) is `com.aistudio.s1keylite.lite01`. The fully-qualified
launch target is therefore `com.aistudio.s1keylite.lite01/com.example.s1keylite.MainActivity` â€” applicationId
for the package half, the manifest's declared activity class for the component half (Android resolves
`android:name=".MainActivity"` against the module's namespace, not the applicationId, which is exactly why
these two differ here and must not be assumed equal).

**Decision: `am start -n com.aistudio.s1keylite.lite01/com.example.s1keylite.MainActivity` via the shell-exec
path (`ScooterAdbClient.shell()`/`GrpcWire.executeAdbCommand`), not a `dadb` shell session.** (R2-7) In
the existing `ScooterAdbClient`, the `shell()`/`executeRaw` helpers already use the proven `GrpcWire` socket path
for every non-install call (`connect`, `unlockAdb`, `push`); `dadb` is used for `install()` alone. This design
keeps that split: all new shell commands go through `GrpcWire`, and `dadb` stays install-only. `launchPackage(packageName, activityClass)` is added to `ScooterAdbClient`:

```kotlin
/** General "launch this on the scooter" action; works whether or not this session installed the package. */
fun launchPackage(packageName: String, activityClass: String? = null): Boolean {
  val cmd = if (activityClass != null) {
    "am start -n $packageName/$activityClass"
  } else {
    "monkey -p $packageName -c android.intent.category.LAUNCHER 1"
  }
  val (status, out) = shell(cmd)
  // R3-4: status in 0..1 (0=none, 1=success, 2=fail), matching ScooterManager.openSettings/openDashboardHome,
  // which are the hardware-tested precedent. Output-text checks corroborate. ScooterManager.openApp itself checks
  // only output text ("No activities found"/"monkey aborted"), so only status 2 plus those texts mean failure here.
  return status in 0..1 && !out.contains("Error") && !out.contains("No activities found") && !out.contains("monkey aborted")
}
```
(R3-4) Evidence and its limits: `ScooterManager.openApp` (S1Mods) proves the `am`/`monkey` command strings work, and it judges success from output text only. `ScooterManager.openSettings` and `openDashboardHome` accept exit codes `0..1`. This design adopts the same `0..1` convention, so it is no stricter than the only hardware-tested code in the repo. S1Mods runs these over a dadb shell, not `ExecuteADBCommand`, so the exact status the daemon returns for a successful launch remains a manual-verification item.

"Open Ola Key" always calls `launchPackage("com.aistudio.s1keylite.lite01", "com.example.s1keylite.MainActivity")`
with the explicit activity (known and fixed, confirmed above) rather than the `monkey`-based generic launcher
fallback; the `monkey` form (confirmed working in `ScooterManager.openApp`, used for arbitrary third-party
packages whose launcher activity name is not known ahead of time) is reused only for the Garage/package-scan
"Open" action on arbitrary third-party apps (Â§4), where the activity class truly is unknown. "Open Ola Key" is
enabled once connected regardless of whether this session performed the install (requirement 3c: "works whether
or not this session installed it") â€” it is not gated on `KeyPresence` being "just installed," only on the
package being present in the latest scan result; if the scan shows Ola Key absent, "Open Ola Key" is disabled
with the same row showing "Install Ola Key first" as a hint instead of a button.

### 3.4 Exit (requirement 3d)

**Decision: `am start -n com.olaelectric.hmiclient/.MainActivity` via the same shell path, not `finish()`.**
The owner's own words are "exit option which goes back to ola screen" â€” i.e. the scooter's own home dashboard,
not closing the installer app on the phone (`finish()`/`moveTaskToBack()` would background the phone app, which
does nothing to the scooter's display and does not satisfy "goes back to ola screen"). `ScooterManager.kt`
(`openDashboardHome()`) already confirms `com.olaelectric.hmiclient/.MainActivity` plus a trailing
`input keyevent 3` (`KEYCODE_HOME`) as the exact working sequence for "return the scooter's own screen to its
home dashboard" on this device, so `ScooterAdbClient.goHome()` reproduces it verbatim:

```kotlin
fun goHome(): Boolean {
  val (status, out) = shell("am start -n com.olaelectric.hmiclient/.MainActivity")
  shell("input keyevent 3")
  // R3-4: status in 0..1 plus text check, same rule as launchPackage (and as ScooterManager.openDashboardHome).
  return status in 0..1 && !out.contains("Error") && !out.contains("does not exist")
}
```
Both calls are best-effort (the second runs regardless of the first's result, matching
`ScooterManager.openDashboardHome`'s own unconditional second call); `goHome()`'s boolean reflects only the
first command for the UI's success/failure toast, since `input keyevent 3` returns no useful status
either way on this daemon. "Exit" is enabled once connected (same gating as Open/Update Key).

### 3.5 `InstallState` replacement (model file)

```kotlin
sealed class InstallState {
  data object Idle : InstallState()                                   // never connected this session
  data object Connecting : InstallState()                             // sweep -> connect -> unlock -> scan, one spinner
  data class Connected(
    val ip: String,
    val installedApps: List<InstalledApp>,                            // full third-party scan, Â§4
    val keyPresence: KeyPresence,                                     // drives Update Key button, Â§3.2
  ) : InstallState()
  data object UpdatingKey : InstallState()                             // install in flight; returns to Connected(...) after
  data object Rescanning : InstallState()                              // package-list refresh after install/uninstall
  data class Failed(val message: String, val wasConnected: Boolean) : InstallState() // wasConnected: show Retry vs re-run Connect
}

sealed class KeyPresence {
  data object Absent : KeyPresence()
  data class Outdated(val installedVersionCode: Long, val bundledVersionCode: Long) : KeyPresence()
  data object UpToDate : KeyPresence()
  data object VersionUnknown : KeyPresence()   // dumpsys parse failed; treated like Outdated for button purposes
}
```
`Connected` carries the data the Main screen needs directly (no separate StateFlow for the app list), keeping
one `StateFlow<InstallState>` as the single source of truth, matching the existing `InstallerViewModel`
convention (and `s1-key-lite`'s own single `LiteUiState` `StateFlow` convention). `UpdatingKey`/`Rescanning` are
transient states the ViewModel always resolves back into a fresh `Connected(...)`, never leaving the UI parked
in a dead-end the way the old `Success`/`Installing` terminal states did.

## 4. Package scan with Open/Uninstall (requirement 4)

### 4.1 Listing command (exact shell command + citation)

`pm list packages -3 -f` â€” third-party-only (`-3`, excludes system packages, so the scooter's own
`com.olaelectric.*` system apps never show up as "uninstallable" in this list) with the APK path (`-f`), run via
`ScooterAdbClient.listThirdPartyPackages()`:

```kotlin
// R2-5: a failed scan is a distinct result, never an empty list.
sealed class ScanResult {
  data class Ok(val entries: List<RawPackageEntry>) : ScanResult()
  data class Failed(val reason: String) : ScanResult()
}

fun listThirdPartyPackages(): ScanResult {
  val (status, out) = try { shell("pm list packages -3 -f") } catch (e: IOException) { return ScanResult.Failed(e.message ?: "io") }
  // Read-only command: status 2 (fail) or an exception is ScanFailed; 0 or 1 is accepted, since a scooter with
  // zero third-party apps legitimately prints nothing. Looser than uninstall/launch on purpose: a false "ok"
  // here only shows a possibly-empty list, it cannot change scooter state.
  if (status !in 0..1) return ScanResult.Failed("status=$status")
  return ScanResult.Ok(parsePackageLines(out))
}

/** Pure, unit-testable. */
fun parsePackageLines(out: String): List<RawPackageEntry> =
  out.lineSequence().mapNotNull { line ->
    // "package:/data/app/.../base.apk=com.example.pkg"
    val eq = line.lastIndexOf('=')
    if (!line.startsWith("package:") || eq < 0) null
    else RawPackageEntry(packageName = line.substring(eq + 1).trim(), apkPath = line.substring(8, eq))
  }.toList()
```
**Citation for this exact flag combination working on this daemon:** `ShellScreen.kt`'s own preset-command list
includes `"pm list packages -3"` verbatim as a known-good diagnostic command against this exact scooter/daemon
(`com.asjohn720.s1mods.ui.screens.ShellScreen.kt`'s `presets` list); the `-f` flag is standard `pm list packages`
syntax (adds the APK path before `=`) and does not change the command's risk profile (read-only, same as `-3`
alone), so it is used here to additionally confirm the per-package APK path exists without a second command.

### 4.2 Human-readable labels

**Decision: per-row `dumpsys package <pkg> | grep -A1 "applicationInfo"`-free approach â€” instead use
`aapt dump badging <apkPath> 2>/dev/null | grep application-label` if `aapt`/`aapt2` exists on-device, with a
graceful fallback to the raw package name if it does not.** Neither `ola-s1-mods-main` nor `s1-key-lite` ever
calls `aapt` or resolves a human label for a third-party package (S1Mods's `ToolboxScreen`/`ShellScreen` only
ever operate on package names and its own `OnlineApp` catalog's hardcoded `displayName`), so there is no proven
citation for a label-resolution command on this daemon; rather than invent a command that might not exist on
this vendor image (no local `PackageManager` is reachable from the phone for a package installed only on the
scooter, so `getApplicationLabel` cannot be used here), the design makes the label best-effort and documents the
fallback explicitly: `ScooterAdbClient.resolveLabel(apkPath: String): String?` runs
`shell("aapt dump badging $apkPath 2>/dev/null")`, parses the `application-label:'...'` line with
`Regex("application-label:'([^']*)'")`, and returns `null` on any non-match (missing `aapt`, empty output, or
timeout). The Garage/Main app-list row falls back to the bare package name whenever `resolveLabel` returns
`null`, so a vendor image without `aapt` degrades gracefully to "shows package names instead of friendly names"
rather than failing the whole scan. This keeps the full scan correct and fast (the expensive per-package `aapt`
call only runs once per row, and a failure of one row's label never aborts the rest of the list).

### 4.3 Open and Uninstall actions

- **Open**: calls `launchPackage(packageName)` (no explicit activity â€” unknown for arbitrary third-party apps,
  so always the `monkey -p <pkg> -c android.intent.category.LAUNCHER 1` form, confirmed in Â§3.3/citation from
  `ScooterManager.openApp`'s own fallback branch for any package other than its own hardcoded special cases).
- **Uninstall**: `pm uninstall <pkg>` via the shell-exec path (not `dadb.uninstall`, since `dadb`'s public API
  used elsewhere in this project only exposes `install`; a plain `shell()` call is simpler and already proven â€”
  `AdbManager.uninstallPackage` in `ola-s1-mods-main` runs the identical `pm uninstall $packageName` over its own
  `dadb.shell()`, confirming the command string itself works on this daemon regardless of which transport carries
  it). **Confirmation dialog required before any uninstall tap resolves to the RPC call** (requirement 4,
  "destructive on a vehicle head unit"): a Material3 `AlertDialog` with the resolved label (or package name),
  "This will remove <label> from the scooter. This cannot be undone." text, and `confirmButton = TextButton("Uninstall")`
  styled with `MaterialTheme.colorScheme.error` content color / `dismissButton = TextButton("Cancel")`. On
  confirm, the ViewModel runs the uninstall then immediately re-runs the scan (`InstallState.Rescanning`) so the
  list and the `KeyPresence` value (if Ola Key itself was uninstalled) both reflect the new state without a
  manual "refresh" tap.
- **Ola Key's own row** in this same list uses the *same* Open/Uninstall actions as every other row (no special
  casing needed beyond the `KeyPresence` computation in Â§3.2, which reads from this same scan) â€” satisfying
  "and for our key as well if already installed act accordingly" directly, since Ola Key is just another
  `RawPackageEntry` match.

### 4.4 Display location

**Decision: dedicated scroll section on the Main screen below the four primary buttons, not a separate "Apps"
screen.** Four destinations (Main/Garage/Terminal, Â§1) is already the minimum needed; a fifth "Apps" screen would
add a navigation hop for a list that is core to the Main screen's own stated purpose ("scan everything we
connect to scooter â€¦ and for our key as well") per the second round of owner feedback. The list renders inside
the same `Column.verticalScroll` the Main screen already uses, as a `Card` containing a `LazyColumn`-free simple
`forEach` (bounded by realistic third-party-app counts on a single-purpose head unit, no virtualization needed)
of rows: label/package name, an "Open" `IconButton`, an "Uninstall" `IconButton` (both disabled while any
scan/install/uninstall is in flight elsewhere in the screen, to avoid two concurrent ADB operations racing on
the one `dadb`/gRPC channel).

## 5. Mechanic Mode: hidden admin area (requirement 5)

### 5.1 Entry gesture

Version label bottom-left corner of the Main screen (`Text("v1.0 (Ola Key Manager)", style = labelSmall)`,
anchored via `Box(contentAlignment = Alignment.BottomStart)` at the bottom of the screen's `Column`). Tapping it
5 times within a 3-second rolling window opens the password prompt. (R3-1) This tap-count debounce is new logic with no precedent in `s1-key-lite`. That app's admin gesture is a single `combinedClickable(onClick = {}, onLongClick = { showPasswordDialog = true })` in `MainActivity.kt`, with no timestamps, no window and no counter. Nothing there can be copied, so the logic is specified and unit-tested here on its own merits.

Specification: a pure function `fun registerTap(taps: List<Long>, now: Long, windowMs: Long = 3000, required: Int = 5): TapResult` in `ui/TapGate.kt`. It appends `now`, drops entries older than `now - windowMs`, and returns `TapResult(taps = filtered, triggered = filtered.size >= required)`. When `triggered` is true the caller opens the dialog and stores an empty list. The Composable keeps `var taps by remember { mutableStateOf(emptyList<Long>()) }` and calls `registerTap(taps, System.currentTimeMillis())` from the label's `clickable`. The function is pure so tests can cover: four taps do not trigger, five within 3 s trigger, five taps spread over more than 3 s do not trigger, and the list resets after a trigger.

### 5.2 Password gate

**Decision: reproduce `AdminGate.kt`'s exact mechanism (SHA-256 hex compare, `Log.w` placeholder reminder), in a
new `com.example.s1installer.auth.AdminGate` object, with its own placeholder hash for the literal password
`"admin"` (not `"s1admin"` â€” requirement 5 explicitly says "Password is the literal string admin").**

```kotlin
package com.example.s1installer.auth

import android.util.Log
import java.security.MessageDigest

object AdminGate {
  private const val TAG = "AdminGate"
  // SHA-256("admin") lowercase hex.
  private const val PLACEHOLDER_HASH_HEX = "8c6976e5b5410415bde908bd4dee15dfb167a9c873fc4bb8a81f6f2ab448a918"
  private const val PASSWORD_HASH_HEX = PLACEHOLDER_HASH_HEX

  fun check(input: String): Boolean {
    if (PASSWORD_HASH_HEX == PLACEHOLDER_HASH_HEX) {
      Log.w(TAG, "still using the placeholder 'admin' password hash; replace PASSWORD_HASH_HEX before real use")
    }
    return hex(sha256(input)) == PASSWORD_HASH_HEX
  }

  private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
  private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
}
```
This is a second, independent copy (not a shared import) for the same reason `GrpcWire.kt` is duplicated rather
than shared (Â§0/constraints: `s1-installer` stays fully independent of `s1-key-lite`); the two placeholder
passwords are intentionally different literal strings (`"admin"` here vs. `"s1admin"` in `s1-key-lite`) per each
app's own requirements doc, so there is no shared-secret assumption to keep in sync between them â€” same
tradeoffs as documented in the prior round's design (trivially recoverable by decompiling, no lockout, a
screen-lock-style deterrent only, not a real security boundary).

### 5.3 Mechanic Mode contents

Once unlocked, `screen = Screen.Terminal` shows, reusing `s1-key-lite`'s `AdbTerminalDialog`/`AdbTerminalViewModel`
UI pattern verbatim (command input + Run button + scrollable timestamped log + Clear + Export log), backed by a
new `com.example.s1installer.ui.AdbTerminalViewModel` whose `runCommand` calls
`ScooterAdbClient.shell(raw)`. (R3-2) The reason for this choice is code reuse and consistency with every other new method in this design (`listThirdPartyPackages`, `launchPackage`, `uninstallPackage`, `goHome`), not session reuse. `ScooterAdbClient.executeRaw` opens a new `Socket()` and connects on every call, exactly as `GrpcWire.executeAdbCommand(HOST, PORT)` would, and today both paths reach the same `127.0.0.1:50005`. There is no persistent session in either case. A side effect is that `executeRaw` throws `IllegalStateException("Not connected")` when `host` is unset, so the terminal is naturally unusable before Connect. This precondition affects only the terminal, and the ordinary Connect/Update Key/Open/Exit flow is not gated by it, which satisfies requirement 5. Wrap-if-needed logic
(space/quote detection â†’ base64 `sh -c` wrap) is reproduced identically from `AdbTerminalViewModel.kt`. Also
surfaced on this screen, "whatever fits naturally" per requirement 5: a small "Connection" card showing the
resolved scooter IP, the raw `pm list packages -3 -f` byte count (quick signal the shell channel is healthy),
and a "Re-run discovery sweep" button that re-triggers `ScooterDiscovery.sweep` and shows every IP it probed
(diagnostic visibility into the sweep itself, useful when Connect fails and the owner wants to see what was
tried) â€” kept inside Mechanic Mode specifically because it is raw/diagnostic, not because it's destructive.

### 5.4 Export log (requirement: "option to log it will download all the cmds run and result in text file")

Identical mechanism to `s1-key-lite`'s existing export: `ActivityResultContracts.CreateDocument("text/plain")`
launched with a suggested name `"ola-key-manager-adb-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"`,
writing every `AdbLogEntry` (timestamp, command, success/failure, result text) via
`contentResolver.openOutputStream(uri)`, same block format as `s1-key-lite`'s `formatLog()`:
```
2024-01-15 14:32:07  SUCCESS  id -u
  -> 0

2024-01-15 14:32:19  FAILED   pm uninstall com.example.bad
  -> Failure [DELETE_FAILED...]
```
No MediaStore/Downloads path is used, for the same scoped-storage rationale as the prior design (API 29 target,
SAF needs no storage permission, lets the owner pick exactly where the file lands for retrieval via a
USB-attached file manager on the head unit or the phone's own file app).

## 6. Garage: Diagnose screen (requirement 6)

### 6.1 Feature inventory from S1Mods, mirrored vs. skipped (with reasons)

| S1Mods feature (file) | Mirrored into Garage? | Reason |
|---|---|---|
| `ToolboxScreen.openDashboardHome()` / "Home" card | **No â€” already Exit button on Main** (Â§3.4) | Same command (`am start hmiclient` + `KEYCODE_HOME`); duplicating it in Garage under a different name would confuse "Exit" vs. a Garage button doing the identical thing. |
| `ToolboxScreen.openSettings(...)` / Wi-Fi, Bluetooth, Apps, Display, Sound, Date/Time shortcuts | **Yes** | Read-only navigation shortcuts (`am start -a android.settings.<X>_SETTINGS`), zero risk, genuinely useful for an owner debugging connectivity on a head unit with no visible settings app icon. Reproduced as a `Row` of chips in Garage calling `shell("am start -a $action")`. |
| `ToolboxScreen.fetchScooterInfo()` â†’ Model / MoveOS build / Android version / Scooter Mode / Root UID | **Yes** | Exactly the diagnostic info an owner needs to confirm the vehicle's state before troubleshooting; four cheap `getprop`/`id` calls, already proven (citation: `ScooterManager.fetchScooterInfo()` body, Â§reading above). Reproduced as `ScooterAdbClient.fetchDeviceInfo(): DeviceInfo` returning the same four fields. |
| `ToolboxScreen` screenshot capture/save (`screencap -p` + pull + decode) | **No** | Requires `screencap` + a base64 pull round-trip of a PNG (can be large, and `GrpcWire`'s hand-rolled HTTP/2 client has no flow-control beyond defaults, Â§`Http2UnaryClient` doc comment â€” a multi-megabyte pull was never validated against this minimal client and risks exceeding what the one-stream-no-window-updates implementation was proven to handle). Out of scope; owner's framing was "mine for useful diagnostic info," not every capability, and a live screenshot viewer is a convenience feature, not a diagnostic fact. |
| `fetchRamInfo()` (`/proc/meminfo` parse) | **Yes** | Cheap, read-only, genuinely diagnostic (is the head unit under memory pressure). Reproduced with the identical parsing logic (`MemTotal`/`MemAvailable` fallback to `MemFree+Buffers+Cached`). |
| `ConnectVehicleScreen`/`SetupScreen` connection-state details (not their UI) | **Yes, partial** | The useful *fact* mined is "show the resolved IP and last successful RPC round-trip time," already naturally available from the Connect flow's own state; no separate RPC needed â€” this is UI-level reuse of data `InstallerViewModel` already has, not a new command. |
| `grantBallPermissions()` / `grantAndroidAutoPermissions()` (AdbManager) | **No** | These grant permissions to *other* third-party mod apps (SmartBall, a specific Android Auto mod) that are S1Mods-specific products this project has no relationship with; out of scope per the task's own framing ("mine... for additional info-gathering RPCs," not app-granting side effects for unrelated apps). |
| `CustomApkScreen` (generic sideload-any-APK via SAF picker) | **No, explicitly decided** | The owner's constraint is "no file picker on the main flow"; Mechanic Mode (not Garage) is the only place a file-path-based install could ever fit, and even there it is **not built** in this redesign â€” the task's own requirement 1 says installs happen only via the bundled asset, and no generic installer was requested for Mechanic Mode either. Decision: omit entirely rather than add an unrequested feature; if ever wanted, it would belong in Mechanic Mode as "install any APK from a given on-device file path" (no SAF picker, to honor "no file picker, ever"), but that is a new feature beyond this task's scope and is left out. |
| `df -h /data` (`ShellScreen` preset) | **Yes** | One more cheap `getprop`-style diagnostic line (storage free space), same shell-exec cost class as the others already included. |
| `OnlineAppCatalog`/APK-download-from-URL feature (`ApkDownloader.kt`, `UpdateChecker.kt`) | **No** | Downloads arbitrary APKs from the internet onto the scooter; this is explicitly the kind of third-party dependency this whole project exists to remove, and introduces a new network-fetch + trust surface the task never asked for. |

### 6.2 Garage screen layout

Four cards, each independently loadable (own spinner, own "Load"/"Refresh" button, matching `ToolboxScreen`'s
own per-card lazy-fetch pattern rather than one big blocking fetch-everything-at-once call):
1. **Device info** â€” Model, MoveOS build, Android version, Scooter Mode, Root UID (`fetchDeviceInfo()`).
2. **Memory** â€” Total/Used/Free MB (`fetchRamInfo()` equivalent).
3. **Storage** â€” raw `df -h /data` output, shown as monospace text (no parsing needed, matches `ShellScreen`'s
   own raw-output presentation for this exact command).
4. **Quick settings shortcuts** â€” the six chips (Wi-Fi, Bluetooth, Apps, Display, Sound, Date/Time), each
   `shell("am start -a <action>")`.

`DiagnosticInfo.kt` model:
```kotlin
data class DeviceInfo(val model: String, val androidVersion: String, val buildId: String, val scooterMode: String, val rootUid: String)
data class RamInfo(val totalMb: Int, val usedMb: Int, val freeMb: Int)
```
Not gated behind Mechanic Mode (requirement 6: "NOT behind the 5-tap gate") â€” reachable directly from a "Garage"
button on Main, enabled once connected (same gating tier as Update Key/Open/Exit).

## 7. Branding and theme details

New `ui/theme/Theme.kt` in `s1-installer`, Material3 `lightColorScheme`/`darkColorScheme` built the same way
`s1-key-lite/ui/theme/Theme.kt` is structured (a `Mint`-family primary, `isSystemInDarkTheme()`-driven), but with
`s1-installer`'s own hue so it is visually distinguishable from `s1-key-lite` itself when both are open side by
side on the same phone â€” primary `Color(0xFF1565C0)` (a confident blue, evoking "tool/utility app" versus
`s1-key-lite`'s mint "key/product app"), following the exact same `darkColorScheme(primary=..., onPrimary=...,
primaryContainer=..., onPrimaryContainer=..., secondaryContainer=..., onSecondaryContainer=...)` constructor
shape so the two themes are structurally consistent (same Material3 roles populated) without sharing a palette.
`CenterAlignedTopAppBar(title = { Text("Ola Key Manager") })` matches `s1-key-lite`'s own top-bar component
choice. Buttons reuse the same large-icon-plus-label `ActionButton`-style composable pattern (press-scale
feedback via `animateFloatAsState` on `MutableInteractionSource.collectIsPressedAsState()`) lifted structurally
(not copy-pasted verbatim, since the icon/label/color sets differ) from `s1-key-lite/MainActivity.kt`'s own
`ActionButton`, for visual family resemblance between the two apps' primary actions.

## 8. Bundled-asset install flow (requirement 1)

### 8.1 Asset placement and refresh procedure

The current debug APK (`d:\Ola s1 pro key\s1-key-lite\app\build\outputs\apk\debug\app-debug.apk`, 56 468 646
bytes as read from disk) is copied verbatim to `s1-installer/app/src/main/assets/s1-key-lite.apk` as part of
this implementation. `s1-installer/app/src/main/assets/README-update-apk.md` documents the refresh procedure in
full:
```markdown
# Refreshing the bundled Ola Key (s1-key-lite) APK

1. Rebuild s1-key-lite: `cd s1-key-lite && .\gradlew.bat assembleDebug` (or assembleRelease if signing is set up).
2. Copy the new APK over this file, overwriting it exactly:
   `copy s1-key-lite\app\build\outputs\apk\debug\app-debug.apk s1-installer\app\src\main\assets\s1-key-lite.apk`
3. Rebuild s1-installer: `cd s1-installer && .\gradlew.bat assembleDebug`.

There is no build-time coupling between the two projects â€” this file must be refreshed by hand every time
s1-key-lite changes. s1-installer reads this asset's own versionCode via PackageManager.getPackageArchiveInfo
at runtime, so the "Update Key" button's version comparison picks up a new bundled version automatically once
this file is replaced and s1-installer is rebuilt; no other code change is needed for a routine APK refresh.
```
This directly satisfies requirement 1's "document in a README or code comment exactly how to refresh it."

### 8.2 Asset → cache-file → `dadb install` pipeline

(R3-3) **Dispatcher and UI.** `ensureBundledApk` runs in `InstallerViewModel.init` inside `viewModelScope.launch(Dispatchers.IO)`, never on the main thread. Its result is exposed as a second `StateFlow<BundleState>` separate from `InstallState`, so the Connect flow is not blocked by it:

```kotlin
sealed class BundleState {
  data object Preparing : BundleState()
  data class Ready(val apk: BundledApk) : BundleState()
  data class Error(val message: String) : BundleState()
}
data class BundledApk(val file: File, val versionCode: Long, val versionName: String)
```

While `Preparing`, the Main screen shows a small inline "Preparing Ola Key package..." row with an indeterminate `LinearProgressIndicator` under the buttons. Connect, Open, Exit and the app list stay usable. Update Key is disabled and its sublabel reads "Preparing..." and it becomes enabled only when `BundleState.Ready` and `Connected` are both true. The actual APK on disk is about 56 MB (56,468,646 bytes for the current debug build), so a first copy takes a noticeable moment. The skip-check below means it is paid only once per installer build.

**Skip-check (R3-3): do not recopy on every launch.** The asset can only change when the installer itself is rebuilt and reinstalled, which changes the installer's own `PackageInfo.lastUpdateTime`. The copy is therefore keyed on that value, which avoids `AssetManager.openFd()` (it fails for compressed assets) and avoids any Gradle change (`noCompress` is rejected because it would touch `build.gradle.kts` for no other benefit). A marker file `cacheDir/s1-key-lite.apk.stamp` stores the `lastUpdateTime` the cached copy was made under.

```kotlin
private fun ensureBundledApk(context: Context): BundledApk {
  val target = File(context.cacheDir, "s1-key-lite.apk")
  val stamp = File(context.cacheDir, "s1-key-lite.apk.stamp")
  val installerStamp = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
  val cacheValid = target.exists() && target.length() > 0 && stamp.exists() && stamp.readText() == installerStamp
  if (!cacheValid) {
    stamp.delete()                               // never leave a stamp that vouches for a half-written file
    val tmp = File(context.cacheDir, "s1-key-lite.apk.tmp")
    context.assets.open("s1-key-lite.apk").use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
    if (!tmp.renameTo(target)) throw IOException("Could not move prepared APK into place")
    stamp.writeText(installerStamp)
  }
  // Cheap manifest-only read; runs on every launch, also for a cached file.
  val info = context.packageManager.getPackageArchiveInfo(target.path, 0)
    ?: throw IOException("Bundled asset is not a valid APK - check assets/s1-key-lite.apk")
  if (info.packageName != OLA_KEY_PACKAGE)
    throw IOException("Bundled asset is not an Ola Key APK (found ${info.packageName}) - check assets/s1-key-lite.apk")
  return BundledApk(target, info.longVersionCode, info.versionName ?: "?")
}
```

The copy goes to a `.tmp` file and is renamed, and the stamp is written last, so a process kill mid-copy leaves no stamp and the next launch redoes the copy. Android may clear `cacheDir` under storage pressure. If so, `target` is missing, `cacheValid` is false and the copy repeats, which is correct. If `getPackageArchiveInfo` fails on a cached file, the code deletes `target` and the stamp and throws, so Retry makes a fresh copy.

`app/build.gradle.kts` is not changed. Exceptions from this function become `BundleState.Error(message)` and Update Key stays disabled, so a wrong asset can never reach `dadb.install()`. Retry on that row re-runs `ensureBundledApk`. The installer's `installApk(ip, apkFile)`/`dadb.install(apkFile)` call is unchanged. Only where the `File` comes from changes (no `content://` URI, no `copyToCache(uri)` from a picker). Because `BundleState.Ready` is produced in the background at launch, the bundled version is normally known before the first Connect finishes, so `KeyPresence` can be computed as soon as the scan result arrives. If the scan finishes first, `KeyPresence` is computed when `Ready` arrives (the ViewModel combines the two flows).
### 8.3 Validation of the asset's own version at build/package time

No build-time assertion is added that the asset's `versionCode` is "newer" than some baseline â€” Android Studio's
packaging step has no hook for inspecting raw asset bytes as an APK, and adding one (a custom Gradle task
unzipping and parsing `AndroidManifest.xml` from the asset) is more machinery than this task's "accepted" manual
refresh process calls for. The runtime version check in Â§3.2 is the only validation point, and it operates
against whatever is actually on the scooter at scan time, which is the fact that matters to the user.

## 9. Edge cases (consolidated)

- **Connect while a previous `dadb`/socket session was left open** (e.g. user leaves Terminal mid-command then
  taps Connect again): `ScooterAdbClient.connect(ip)` reassigns `host` and issues a fresh liveness probe over a
  new socket each call (today's code already opens a new `Socket()` per `executeRaw`, never reuses one), so there
  is no stale-connection state to clean up; `dadb.install()` calls already wrap their `Dadb` instance in `.use{}`
  so it is closed even on an exception mid-install.
- **Package scan returns zero third-party apps** (fresh scooter with only Ola Key, or Ola Key itself absent):
  the Main screen's app-list card shows "No other apps installed" text instead of an empty `Column`, and
  `keyPresence` still resolves correctly to `Absent` from an empty-or-Ola-Key-missing scan result.
  `grep`/`aapt`-level failures inside the scan never abort the whole `Connected` transition â€” Â§4.2's per-row
  fallback plus a top-level try/catch around the whole `listThirdPartyPackages()` call (returning `emptyList()`
  on any shell failure, already built into the function in Â§4.1) guarantee Connect always resolves to
  `Connected(...)` once the liveness probe and unlock succeed, even if the scan itself degrades.
- **Garage/Terminal opened while a package scan or install is mid-flight on Main**: both screens are read
  reachable only once `Connected`/past-`Connected` states exist; their own RPCs (`fetchDeviceInfo`, `shell()`)
  open their own fresh sockets per call exactly like every other call in this codebase, so they can interleave
  freely with an in-flight Main-screen operation on the same daemon â€” consistent with the prior round's own
  conclusion that this daemon has no shared lock to respect across independent socket connections.
- **Uninstalling Ola Key itself from the package list**: allowed (no special-case block) â€” the confirmation
  dialog already warns this is destructive and irreversible; after confirm, the rescan correctly flips
  `keyPresence` back to `Absent` and "Open Ola Key" becomes disabled, which is the correct, consistent outcome
  of removing it via the generic mechanism rather than a special "you can't remove this one" restriction the
  owner never asked for.
- **Tapping Update Key, Open, or Exit before any Connect in this session**: all three buttons render disabled
  (not hidden) on `InstallState.Idle`/`Failed(wasConnected=false)`, so there is no code path where their onClick
  handlers run with `host == null`; `ScooterAdbClient`'s existing `IllegalStateException("Not connected")` guard
  in `executeRaw` is a second, defense-in-depth layer that should never actually fire given the UI gating, but is
  left in place unchanged as a correctness backstop.

## 10. Error handling summary

| Operation | Failure condition | Recoverable? | What caller/UI gets | Logged? |
|---|---|---|---|---|
| Discovery sweep | No host answers port 50005 within the subnet | Yes â€” Retry re-runs Connect from scratch | `InstallState.Failed("Scooter not found...", wasConnected=false)` | No (expected/common case, no `Log.w`) |
| `ScooterAdbClient.connect` | `id -u` probe times out / `IOException` | Yes â€” Retry | `Failed("Connect failed: <msg>", false)` | No (surfaced in UI, sufficient) |
| `unlockAdb` bind-mount | Script output lacks `"bound"`, or push fails mid-chunk | Yes â€” Retry re-runs the whole Connect sequence (unlock is idempotent: re-pushing the same key/script is harmless) | `Failed("Could not unlock ADB on the scooter", false)` | No |
| Package scan (`listThirdPartyPackages`) | `shell()` returns non-0/1 status | Yes â€” treated as empty list, Connect still succeeds (Â§9) | Connected with `installedApps = emptyList()` | No (degraded, not fatal) |
| `aapt` label resolution | Binary missing / non-zero exit / malformed output | Yes â€” falls back to package name for that row only | That row shows package name instead of a friendly label | No (expected on many images) |
| `dumpsys ... versionCode` parse | Regex fails to match | Yes â€” `KeyPresence.VersionUnknown`, routes to "Update" label | Button shows "Update Ola Key" | No |
| Bundled asset copy (`ensureBundledApk`) | `IOException` (corrupt asset, no cache space) | Yes â€” Retry re-attempts the copy | `Failed("Could not prepare Ola Key APK: <msg>", true)` | `Log.w`, since this indicates a packaging/device problem worth a developer noticing in logcat |
| `dadb.install()` | Any `IOException`/`InstallException` incl. version downgrade | Yes â€” Retry (user can also re-check the bundled APK) | `Failed("Install failed: <msg>", true)` | No (surfaced fully in UI message) |
| `pm uninstall` | Non-0/1 status (e.g. device-admin-protected package, system app slipped through `-3`) | Yes â€” dialog closes, rescan still runs, row remains present | Toast/snackbar "Uninstall failed: <msg>"; list unchanged since the rescan reflects reality | No |
| `launchPackage` (Open Ola Key / Open third-party app) | `monkey`/`am start` output contains an error marker | Yes â€” no state change, button stays enabled | Toast "Could not open <name>" | No |
| `goHome` (Exit) | `am start` non-0/1 | Yes â€” no state change | Toast "Could not return to Ola home screen" | No |
| Mechanic Mode `shell()` (Terminal) | `IOException` from the socket layer | Yes â€” logged as a `FAILED` entry in the terminal's own visible log | `AdbLogEntry(success=false, resultText="gRPC daemon unreachable: <msg>")`, visible to the user directly (this *is* the log) | No separate `Log.w` â€” the terminal's own UI log is the log |
| Admin password check | Wrong password | Yes â€” unlimited retries, no lockout (accepted tradeoff, Â§5.2) | Inline "Wrong password" text, field cleared | `Log.w` only for the placeholder-hash reminder, not per attempt |
| Export log write | User cancels picker / `openOutputStream` fails | Yes â€” in-memory log untouched, can retry | Toast "Export cancelled"/"Export failed: <msg>" | No |

## 11. Input validation

| Input | Required/Optional | Type/limits | Behavior on invalid |
|---|---|---|---|
| Discovery subnet prefix | Derived internally from the phone's own interfaces, never user-entered | String, must match a real site-local IPv4 `/24` prefix | No subnets found â†’ sweep yields no result â†’ `Failed("Scooter not found...")`; no separate validation needed since the value is never free text |
| Mechanic Mode command input | Required (empty disables Run button) | Free-text string, no length cap enforced client-side (daemon receives whatever is typed) | Run button `enabled = commandInput.isNotBlank() && !running`, mirrors `s1-key-lite`'s identical guard |
| Admin password input | Required (empty always fails the hash compare) | Free-text string | Wrong/empty â†’ inline error, field cleared, no attempt counter (Â§5.2) |
| Uninstall confirmation | N/A (button tap, not free text) | â€” | Dialog must be explicitly confirmed; dismissing/Cancel performs no RPC |
| Bundled APK asset path | Fixed constant (`"s1-key-lite.apk"`), not user input | â€” | Missing asset (packaging error) â†’ `AssetManager.open` throws `IOException` â†’ surfaced per Â§10's "Bundled asset copy" row |

## 12. Invariants and ownership

- **"Only one destructive uninstall happens per confirmed tap"** â€” owned by the UI layer (the `AlertDialog`'s
  `onConfirm` lambda calls uninstall exactly once and immediately dismisses the dialog, disabling the trigger
  button until the rescan completes), not by `ScooterAdbClient` (which has no concept of "already confirmed" and
  would happily run `pm uninstall` again if called again) â€” this mirrors how `s1-key-lite`'s own
  `AdminPasswordDialog`/`AdbTerminalDialog` keep all dismiss/confirm-once semantics in the Composable layer, not
  in the ViewModel.
- **"`host` is set before any shell-exec call"** â€” owned by `ScooterAdbClient` itself via the existing
  `executeRaw`'s `host ?: throw IllegalStateException("Not connected")` guard (unchanged), with the UI layer
  providing a second, earlier line of defense by disabling every connected-only button until `Connected` is
  reached (Â§9) â€” redundant by design (defense in depth for a destructively-capable shell channel), not
  contradictory.
- **"Bundled APK version truth belongs to the APK file, not a cached field"** â€” `ensureBundledApk`'s version is
  re-read from the actual cached file via `PackageManager.getPackageArchiveInfo` once per process (ViewModel
  `init`, on `Dispatchers.IO`, §8.2), not hardcoded as a string constant anywhere, so a developer who replaces the asset per Â§8.1's README
  never has to also update a version constant somewhere else in the source â€” the single source of truth is the
  APK file's own manifest.
- **"Scanned package truth belongs to the scooter, not local state"** â€” `InstallerViewModel` never mutates
  `installedApps`/`keyPresence` directly in response to a local action (install/uninstall); every action that
  changes scooter-side package state is followed by a real rescan (`Rescanning` state) rather than an optimistic
  local update, so the UI can never show a package as present/absent that disagrees with what a fresh
  `pm list packages -3 -f` would report.

## 13. Testability

**Unit-testable (pure Kotlin, no `android.*` beyond what's already proven testable in this codebase):**
`AdminGate.check()` (identical shape to `s1-key-lite`'s own, already proven unit-testable); the `KeyPresence`
derivation function (pure `(scannedVersionCode: Long?, bundledVersionCode: Long) -> KeyPresence`, extracted as a
standalone function rather than inlined in the ViewModel specifically so it can be tested without mocking
`ScooterAdbClient`); `listThirdPartyPackages`'s line-parsing logic (`RawPackageEntry` extraction from
`pm list packages -3 -f` lines, extracted as a pure string-parsing function taking the raw `out: String` and
returning `List<RawPackageEntry>`, independent of the `shell()` call itself â€” mirrors how `GrpcWire`'s
`decodeStatusResponse` is tested independently of the socket layer); the `versionCode=` regex parser; the
tap-count-within-window gesture logic (`registerTap`, §5.1, new logic tested on its own merits: 4 taps, 5 taps in window, 5 taps spread past 3 s, reset after trigger); the label-cap ordering (sort by package name, then cap at 20, §4.2); and the `ensureBundledApk` cache-validity decision, extracted as a pure `(targetExists, targetLength, stampText, installerStamp) -> Boolean` function (§8.2).

**Integration/manual-only:** the real discovery sweep, the real ADB-key bind-mount injection, the real
`dadb.install()` round trip, `aapt dump badging` availability on the actual vendor image, the real `am
start`/`monkey` launch behavior, and the real `pm list packages -3 -f` output format on-device â€” all of these
depend on the actual scooter daemon/ADB environment and are called out explicitly in the Final Report's
"requires manual verification on real hardware" list, consistent with how the prior round's design already
drew this same line for the original installer's connect/unlock/install flow.

## 14. Summary of decisions

| # | Decision | One-line rationale |
|---|---|---|
| Nav | 4 flat screens via local `sealed`/`Boolean` state, no `NavHost` | Matches existing single-Activity convention in both sibling apps; 3 destinations doesn't justify a nav library |
| Branding | "Ola Key Manager" app; Garage (diagnose) + Mechanic Mode (admin) naming | One coherent metaphor (product/garage/mechanic), distinct from S1Mods |
| APK source | Bundled asset, copied to cache on a background thread once per installer build (R3-3) | Requirement 1 is explicit; removes the SAF picker entirely |
| Update Key | Single button, label+action driven by package-scan-derived `KeyPresence`, no extra version RPC beyond one targeted `dumpsys` line | Requirement 2; reuses the scan already needed for point 4 |
| Connect scope | Unlock folds into Connect (not a separate Install-time step) | Open/Exit/Update Key all need the unlocked channel immediately after Connect |
| Open Ola Key | `am start -n <appId>/com.example.s1keylite.MainActivity`, confirmed from manifest+namespace, not assumed | Requirement 3c's explicit instruction to confirm rather than assume |
| Exit | `am start -n com.olaelectric.hmiclient/.MainActivity` + `KEYCODE_HOME`, not `finish()` | "Goes back to ola screen" means the scooter's screen, not backgrounding the phone app |
| Package list | `pm list packages -3 -f`, per-row `aapt dump badging` label with graceful fallback | Citation-backed; label resolution is best-effort since no label command was previously proven |
| Uninstall | `pm uninstall <pkg>` via shell-exec, confirmation dialog mandatory | Citation-backed (AdbManager); destructive-action safeguard per requirement 4 |
| Admin password | Literal `"admin"`, SHA-256 hex placeholder, same mechanism as `s1-key-lite`'s `AdminGate` | Requirement 5's explicit password value; proven mechanism reused |
| Garage contents | Device info, RAM, storage, settings shortcuts mirrored; screenshot/APK-download/other-app-permission-granting skipped | Table in Â§6.1 states each inclusion/exclusion with a concrete reason |
| Theme | New blue-primary Material3 scheme, same structural shape as `s1-key-lite`'s theme | Visually distinct per-app, structurally consistent Material3 usage |

## 15. Out of scope

- Live screenshot capture/viewer (Â§6.1) â€” not proven safe against `GrpcWire`'s minimal HTTP/2 client at this
  payload size; a convenience feature, not a diagnostic fact.
- Generic "install any APK from a file path" in Mechanic Mode â€” not requested by the owner for this app; would
  reopen the "no file picker" question the owner already closed for the main flow.
- Granting permissions to other S1Mods-ecosystem apps (SmartBall, its Android Auto mod) â€” unrelated third-party
  products this project has no relationship with.
- Downloading APKs from the internet (`OnlineAppCatalog`/`ApkDownloader` equivalent) â€” reintroduces exactly the
  kind of third-party/network dependency this project exists to remove.
- Any change to `s1-key-lite/` or `esp32-key-remote/` source â€” read-only context per the task's constraints.
- `git init`/commits â€” explicitly forbidden by the task; all changes stay uncommitted on disk.
- A new automated test framework/CI step â€” not requested; existing JVM-unit-testable surface (Â§13) is covered
  with plain JUnit the same way the rest of this project family already does, no Robolectric/Espresso addition
  required by this design (though nothing here prevents one being added later if desired).

## 17. Responses to review findings (revision 3)

1. **HIGH, false precedent for the 5-tap debounce: addressed.** Removed every claim that the gesture mirrors `s1-key-lite` or shares a test shape with `AdvertRestartPolicy`/`IdleConnectionPolicy` (§5.1, §13). §5.1 now states plainly that the tap counter is new logic, and specifies a pure `registerTap` function with its own unit tests. Verified fact used: `s1-key-lite`'s gesture is one `combinedClickable(onLongClick = ...)`.
2. **MEDIUM, wrong rationale for `ScooterAdbClient.shell()` in the terminal: addressed.** §5.3 now says both paths open a fresh `Socket()` per call and reach `127.0.0.1:50005`. The real reason is code reuse and consistency with the other new methods. The earlier "re-resolving" claim is gone. §9 already stated the correct fact and is unchanged.
3. **MEDIUM, 56 MB copy on every launch: addressed.** §8.2 now states `Dispatchers.IO`, adds a separate `BundleState` flow (`Preparing`/`Ready`/`Error`) with an inline progress row on Main, and replaces always-recopy with a skip-check keyed on the installer's own `lastUpdateTime` plus a stamp file and tmp-then-rename copy. Rejected alternative: `noCompress` plus `openFd().length`, because it needs a Gradle change for no other benefit. §10, §13, §14 and §16 are updated to match.
4. **MEDIUM, `status == 1` inconsistent with cited precedent: addressed by loosening.** `launchPackage`, `goHome` and `uninstallPackage` accept `status in 0..1` plus output-text checks, matching `ScooterManager.openSettings`/`openDashboardHome`. §3.3 now describes accurately that `openApp` checks text only. The exact daemon status for these commands over `ExecuteADBCommand` stays on the manual-verification list.
5. **MEDIUM, undefined order for the 20-label cap: addressed.** §4.2 sorts entries by package name before capping, and states the cap is not expected to bind given the small app count assumed in §4.4.
6. **NIT, wording overstating the single-path claim: addressed** via finding 2's fix (§5.3). The §0 sentence about "same two paths" remains accurate because `ScooterAdbClient.shell()` and `GrpcWire` are the same transport.
7. **NIT, installer applicationId unstated: addressed.** §2 now notes `com.aistudio.s1installer.lite01`.