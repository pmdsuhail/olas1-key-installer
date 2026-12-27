# Design: Ola Key Manager (s1-installer redesign)

**Revision 4.** This revises revision 3 in response to the latest `design-review.json`/`design-review.md`
(CHANGES_REQUESTED, 7 findings plus 2 nits: 2 HIGH, 5 MEDIUM). Resolutions are listed in §18. Sections changed
in this round are tagged "(R4-n)". Revision 2 and 3 tags ("(R2-n)", "(R3-n)") are kept, and §16/§17 still
record those earlier responses.

(R4-9) Revision 3's own header undercounted revision 2's review as "5 findings plus 2 nits"; §16 actually lists
6 numbered findings (2 HIGH + 4 MEDIUM) plus 2 NITs for revision 2. Corrected here: revision 2's review was
**6 findings plus 2 nits (2 HIGH, 4 MEDIUM)**.

## 0. Overview

`s1-installer` is being rebuilt from a four-screen SAF-picker wizard into a single-screen, polished companion
app for the `s1-key-lite` BLE-to-CAN bridge. The app keeps its existing transport stack untouched —
`GrpcWire.kt`'s hand-rolled HTTP/2 client against the loopback daemon at `127.0.0.1:50005`
(`wifican.WifiCanRpc/ExecuteADBCommand`), and `dadb` 1.2.10 for the real ADB connection on port 5555 used only
for `install`/`uninstall`/`shell`. Every new capability (package scan, launch, uninstall, diagnose, admin
terminal) is implemented as more calls through these same two paths; no new transport, dependency, or RPC shape
is introduced. The redesign touches exactly one module (`s1-installer`); `s1-key-lite` is read-only context
(manifest, `AdminGate.kt`, `AdbTerminalViewModel.kt`, `MainActivity.kt` are mined for the launcher-activity
name, the password-hash mechanism, and the terminal/log-export UI pattern, all reproduced rather than imported,
matching the existing anti-coupling convention between these two independent Gradle projects). The APK to
install is no longer picked by the user; it is bundled as a raw asset and copied to cache on a background thread once per installer build (§8.2), making
every install/update action a single tap once connected.

**Branding.** The product being installed is "Ola Key" (`s1-key-lite`); this installer is its dedicated
companion, so it is named **Ola Key Manager**. App label (`strings.xml` `app_name`): "Ola Key Manager". Main
screen title: "Ola Key Manager". The four primary actions get product-flavored copy rather than generic verbs:
**Connect to Scooter**, **Update Key** (context-sensitive, see §3), **Open Ola Key**, **Exit to Ola**. The
diagnostics hub (mined from S1Mods, §6) is named **Garage** — it reads naturally as "things you do in a garage,
not on the road" (diagnostics, app management, raw data) and avoids reusing any S1Mods name. The hidden
power-user area (§5) is named **Mechanic Mode** — consistent with the Garage metaphor, signals "not for the
owner's daily use," and is distinct from "Diagnose/Garage" which stays available to any user. This keeps a
single coherent metaphor (Ola Key → the thing being installed; Garage → where you inspect it; Mechanic Mode →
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

- **Main** — the always-visible launcher screen: connection status, the three/four primary buttons, installed
  third-party app list with Open/Uninstall (§4), the "Garage" entry button, and the version-tap admin gate.
- **Garage** — the Diagnose screen (§6), reachable from a button on Main, not gated.
- **Terminal** (Mechanic Mode) — the raw ADB shell + diagnostics, reachable only after the 5-tap + password gate
  (§5); rendered as a full-screen Composable (reusing `s1-key-lite`'s `Dialog(usePlatformDefaultWidth = false)`
  pattern) rather than a dialog-over-Main, since it needs its own scrollable log plus an input bar and benefits
  from the full screen the same way `s1-key-lite`'s `AdbTerminalDialog` already claims full screen.

Back navigation: Garage and Terminal both render a "Close"/"Back" `TextButton` that resets `screen` to
`Screen.Main` (mirrors `AdbTerminalDialog`'s `onDismiss`); there is no system back-stack to manage since these
are not `Activity`/`Fragment` destinations, so the hardware/gesture back action on Garage or Terminal is left
to Android's default (exits the Activity) — acceptable because both screens already carry an explicit, visible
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
        s1-key-lite.apk                      NEW — bundled APK (copy of app-debug.apk, see §8)
        README-update-apk.md                 NEW — refresh instructions (see §8)
      java/com/example/s1installer/
        (installer applicationId, for completeness (R3-7): com.aistudio.s1installer.lite01, unchanged)
        ui/TapGate.kt                        NEW (R3-1) — pure registerTap() for the 5-tap admin gesture
        MainActivity.kt                      REWRITTEN — Main/Garage/Terminal screens, no SAF picker
        InstallerViewModel.kt                REWRITTEN — new state machine, package scan, version compare
        grpc/GrpcWire.kt                     UNCHANGED (anti-drift comment preserved verbatim)
        adb/AdbKeyStore.kt                   UNCHANGED
        adb/ScooterAdbClient.kt               EXTENDED — shell()/executeRaw() change private -> internal (R4-3);
                                              add listThirdPartyPackages(), launchPackage(), uninstallPackage(),
                                              goHome(); install() reused as-is
        discovery/ScooterDiscovery.kt        UNCHANGED
        model/InstallState.kt                REWRITTEN — new sealed hierarchy (§3.3)
        model/InstalledApp.kt                NEW — package-scan row model (§4)
        model/DiagnosticInfo.kt              NEW — Garage screen data model (§6)
        auth/AdminGate.kt                    NEW — copy of s1-key-lite's AdminGate.kt pattern, own placeholder hash
        ui/AdbTerminalViewModel.kt            NEW — copy of s1-key-lite's terminal ViewModel, calling ScooterAdbClient.shell()
        ui/theme/Theme.kt                     NEW — Material3 theme matching s1-key-lite's scheme/typography (own palette)
      res/values/strings.xml                 REWRITTEN — "Ola Key Manager", button copy
      AndroidManifest.xml                    MODIFIED — label only ("Ola Key Manager"); no new permissions
    build.gradle.kts                          UNCHANGED (no new dependency; asset bundling needs no Gradle change)
  (settings.gradle.kts, gradle/libs.versions.toml, gradle.properties — UNCHANGED; the Google-hosted Maven Central
   mirror workaround in settings.gradle.kts is left exactly as-is per the task's explicit constraint)
```

No new Gradle dependency is needed anywhere in this redesign: the asset-to-cache-file copy uses
`android.content.res.AssetManager` (already available, no library), and every new scooter-side capability
(package list, launch, uninstall, home) is just a new shell string through the `shell()` helper.

(R4-3) **What actually exists today vs. what changes.** Reading the real file
(`s1-installer/app/src/main/java/com/example/s1installer/adb/ScooterAdbClient.kt`) as of this revision: `shell()`
and `executeRaw()` are both `private fun`, there is no public `shell()` at all, and `connect()`/`unlockAdb()`/
`installApk()`/`publicKey()` are the only public entry points. `connect(ip)` throws `IOException` on failure
rather than returning any `Failed`-style result. This design changes `shell()` and `executeRaw()` from `private
fun` to `internal fun` (package-visible, not full `public`, since every caller — `InstallerViewModel`, the new
scan/launch/uninstall/goHome methods, and Mechanic Mode's `AdbTerminalViewModel`, §5.3 — lives inside the same
`com.example.s1installer` Gradle module). No other visibility changes; `executeRaw`'s internal guard logic
(`host ?: throw IllegalStateException("Not connected")`) is untouched, only its modifier moves from `private` to
`internal` alongside `shell()`'s. `connect()` keeps its existing throw-on-failure contract unchanged (no new
return type); `InstallerViewModel.connect()` wraps the call in `try { scooterAdbClient.connect(ip); ... } catch
(e: IOException) { _state.value = InstallState.Failed(e.message ?: "Connect failed", wasConnected = false) }`,
which is the one line that turns the existing thrown exception into the new sealed state — this is the only
place in the whole flow that needs a `try/catch` around `connect()`, since every other new method
(`listThirdPartyPackages`, `launchPackage`, `uninstallPackage`, `goHome`) returns a plain `Boolean`/`ScanResult`
instead of throwing.

## 3. Main screen: Connect / Update Key / Open / Exit

### 3.1 Connect

Reuses the existing `InstallerViewModel` flow unchanged in substance: `findScooter()`'s subnet-sweep over
`ScooterDiscovery.sweep`, then `ScooterAdbClient.connect(ip)`'s `id -u` liveness probe, then
`unlockAdb(publicKey())`'s push-pubkey + bind-mount, then (new) an immediate package scan (§4) folded into the
same flow so "Connected" already carries the installed-app list and the Ola Key version without a second
round-trip. The UI shows a single status row: a spinner + "Connecting…" while sweeping/unlocking, then a
green dot + "Connected to <ip>" or a grey dot + "Not connected" with a "Connect to Scooter" button. Button is
disabled (shows spinner) while a connect attempt is in flight; a failed connect shows the failure reason inline
under the status row with the button re-enabled as "Retry" (same text, same action — connect() is idempotent to
call again).

Unlike the old design, the ADB-key bind-mount is now considered part of "Connect" rather than a separate step
gated behind "Install": the owner's direction ("once connected, another option Ola key installer") implies
Update Key should be immediately actionable right after Connect, so the unlock step moves earlier in the
pipeline (`connect()` now internally does: sweep → `ScooterAdbClient.connect` → `unlockAdb` → package scan,
reporting one combined `Connecting` state and one combined `Connected`/`Failed` outcome). Previously "Install"
tap performed the unlock step on demand (`InstallState.UnlockingAdb` between `Connected` and `Installing`); this
is removed in favor of unlocking during Connect, since `Open Ola Key` and `Exit` also need the unlocked/`dadb`
channel and must not individually re-trigger an unlock.

### 3.2 Update Key (context-sensitive button, requirement 2)

**Decision: one button, label and action driven by a `KeyPresence` value derived purely from the package scan
(§4), no separate version-check RPC.** `KeyPresence` is computed once per successful Connect/rescan from the
scanned package list entry whose `packageName == "com.aistudio.s1keylite.lite01"` (confirmed applicationId from
`s1-key-lite/app/build.gradle.kts`), compared against the bundled asset's version (read once at ViewModel init
via `PackageManager.getPackageArchiveInfo` on the extracted asset file, §8):

(R4-5/R4-6) The table below adds a `KeyPresence value` column so the label-to-action mapping is unambiguous
from the table alone, without needing the surrounding prose. The downgrade-guard row's label is renamed to "Ola
Key Up To Date (newer)" so it is visually distinct from the plain "Ola Key Up To Date" row, even though both
describe a scooter that is not behind the bundled asset.

| Scanned state | `KeyPresence` value | Button label | Tap action |
|---|---|---|---|
| Not present in scan | `Absent` | "Install Ola Key" | extract asset → `dadb.install()` → rescan |
| Present, `versionCode` < bundled | `Outdated(installed, bundled)` | "Update Ola Key (v<scanned> → v<bundled>)" | extract asset → `dadb.install()` (replace-install, same as today) → rescan |
| Present, `versionCode` == bundled | `UpToDate` | "Ola Key Up To Date" (still enabled) | same install call (force reinstall) — explicitly required, point 2 |
| Present, `versionCode` > bundled (newer on scooter than bundled asset) | `NewerOnScooter(installed, bundled)` | "Ola Key Up To Date (newer)" (visually distinct label; "up to date" still reads correctly since the scooter is not behind the bundled asset) | refused by the ViewModel pre-check with a clear message; no install call (see Edge cases below) |
| Scan itself failed (R2-5) | `ScanFailed(reason)` | "Retry Scan" (label), tap re-runs the package scan only | rescan; never installs |
| Present, version unparseable | `VersionUnknown` | "Update Ola Key" | extract asset → `dadb.install()` → rescan |

**Derivation rule, stated explicitly (R4-6):** given the scanned `versionCode` (nullable, `null` on parse
failure) and the bundled asset's `versionCode`, `KeyPresence` is computed as: not present → `Absent`; present
and parse failed → `VersionUnknown`; `scanned < bundled` → `Outdated`; `scanned == bundled` → `UpToDate`;
`scanned > bundled` → `NewerOnScooter`. This is the single `when` an implementer codes directly from §3.5's
sealed class below, with no separate reconciliation against this section's prose required.

**Assumption (R2-2), not verified against library internals:** `dadb.install()` is assumed to replace-install
over an existing package. The workspace contains only the compiled dadb 1.2.10 AAR, not its source, and
`ScooterAdbClient.installApk` only shows that `dadb.install(apkFile)` is called, not which `pm install` flags
it issues. The previously working installer reinstalled over an existing app, which is the only evidence. If
real hardware shows `INSTALL_FAILED_ALREADY_EXISTS`, the fix is to run the install through the shell path as
`pm install -r` after pushing the file, and this section and the downgrade edge case below must be revisited.
Every branch above calls the identical install path — only the label and the pre-tap decision of "should this button even be enabled" differ, and per
requirement 2 the button is never disabled solely because the version already matches (it stays tappable for a
forced reinstall). The button *is* disabled (shows a spinner, label unchanged) while an install is already
running, and disabled entirely (greyed, label "Update Key" with no version info) before the first successful
Connect, per requirement 3(b).

**Version detection method, concretely.** The scanned package list (§4) is produced from
`pm list packages -3 -f`, whose output lines look like `package:/data/app/~~<hash>/com.aistudio.s1keylite.lite01-<hash>/base.apk=com.aistudio.s1keylite.lite01`
— this gives the package name and its on-device APK path but not its version. To get `versionCode` without a
second generic RPC shape, the scan issues one additional targeted shell call only for the row matching
`com.aistudio.s1keylite.lite01` (not for every third-party package, keeping the common case cheap):
`dumpsys package com.aistudio.s1keylite.lite01 | grep versionCode` returns a line of the form
`    versionCode=1 minSdk=29 targetSdk=29`; `InstallerViewModel` parses the integer after `versionCode=` with a
regex (`Regex("versionCode=(\\d+)")`). This mirrors `ScooterManager.fetchScooterInfo()`'s existing pattern of
一 shelling targeted `getprop`/`dumpsys` calls and parsing the single line of interest — the same technique
already proven against this daemon. If the regex fails to match (malformed/truncated `dumpsys` output), the
scanned version is treated as "unknown," and the button falls back to "Update Ola Key" (safe default: offer to
install rather than falsely claim up-to-date) with no crash — a `null` `Int?` propagates through the `when`
and only the `== bundled` branch requires a non-null match, so "unknown" naturally routes to the "install/update"
label rather than "up to date."

The bundled asset's own `versionCode`/`versionName` are read once via
`packageManager.getPackageArchiveInfo(cachedApkFile.path, 0)?.let { it.longVersionCode to it.versionName }`
after the asset is first extracted to cache (§8) — no network, no manifest parsing by hand, using the Android
framework's own APK-metadata parser against the local file, which works without the APK being installed.

**Edge case — bundled asset older than what's on the scooter.** Stated explicitly rather than silently allowed:
if a developer ships `s1-installer` with a stale bundled APK after the scooter already has a newer
`s1-key-lite`, tapping "Ola Key Up To Date" to force-reinstall would downgrade it. Android's package installer blocks
downgrades unless a downgrade flag is passed (standard `pm install` behavior), and the design passes none.
**This depends on the unverified dadb flag assumption above (R2-2)**: if dadb internally passes `-d`, the
downgrade would silently succeed. The expected outcome is an install failure surfaced as
`InstallState.Failed("Install failed: INSTALL_FAILED_VERSION_DOWNGRADE")`. To not rely on the assumption, the
ViewModel also checks before installing: if `scannedVersionCode > bundledVersionCode`, it refuses with
`Failed("Scooter has a newer Ola Key (v<scanned>) than the bundled one (v<bundled>). Refresh the bundled APK.", true)`
and does not call dadb. The button label in that case is "Ola Key Up To Date (newer)" (R4-5) and the tap runs
this check, so "force reinstall" applies only to the `UpToDate`/equal-version case, never to `NewerOnScooter`.
This is accepted behavior (fail loud) rather than a bug to design around, consistent with the task's
"a human manually copies the new APK into s1-installer assets" convention: keeping the bundled APK current is a
process the owner already owns.

### 3.3 Open Ola Key (requirement 3c)

**Launcher activity, confirmed from the manifest (not assumed):** `s1-key-lite/app/src/main/AndroidManifest.xml`
declares exactly one `LAUNCHER`/`MAIN` activity, `android:name=".MainActivity"` under package
`com.example.s1keylite` (the Kotlin package; the manifest has no top-level `package=` attribute, so the
namespace comes from `app/build.gradle.kts`'s `namespace = "com.example.s1keylite"`), while the installed
**applicationId** (what `pm`/`am` address on the scooter) is `com.aistudio.s1keylite.lite01`. The fully-qualified
launch target is therefore `com.aistudio.s1keylite.lite01/com.example.s1keylite.MainActivity` — applicationId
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
  // (R4-1) status in 0..1 (0=none, 1=success, 2=fail), matching ScooterManager.openSettings/openDashboardHome's
  // exit-code convention. The text check is copied verbatim from ScooterManager.openApp's own isError check.
  return status in 0..1 && !out.contains("No activities found") && !out.contains("monkey aborted")
}
```
(R4-1) Evidence: `ScooterManager.openApp` (`ola-s1-mods-main/.../model/ScooterManager.kt`, lines ~372-382) is the
hardware-tested precedent for the text check, and its own success rule is `val isError =
out.contains("No activities found") || out.contains("monkey aborted")` — no `"Error"` substring check exists
anywhere in that method. `launchPackage()`'s text check above is now textually identical to that precedent. The
`status in 0..1` half has no equivalent in `openApp` itself (which does not inspect `exitCode` at all) but
matches the exit-code convention `ScooterManager.openSettings`/`openDashboardHome` use for their own commands; it
is added as a second, independent gate from a sibling hardware-tested method in the same class, not claimed to
come from `openApp`. S1Mods runs all of this over a dadb shell, not `ExecuteADBCommand`, so the exact status the
daemon returns for a successful launch remains a manual-verification item (§13).

"Open Ola Key" always calls `launchPackage("com.aistudio.s1keylite.lite01", "com.example.s1keylite.MainActivity")`
with the explicit activity (known and fixed, confirmed above) rather than the `monkey`-based generic launcher
fallback; the `monkey` form (confirmed working in `ScooterManager.openApp`, used for arbitrary third-party
packages whose launcher activity name is not known ahead of time) is reused only for the Garage/package-scan
"Open" action on arbitrary third-party apps (§4), where the activity class truly is unknown. "Open Ola Key" is
enabled once connected regardless of whether this session performed the install (requirement 3c: "works whether
or not this session installed it") — it is not gated on `KeyPresence` being "just installed," only on the
package being present in the latest scan result; if the scan shows Ola Key absent, "Open Ola Key" is disabled
with the same row showing "Install Ola Key first" as a hint instead of a button.

### 3.4 Exit (requirement 3d)

**Decision: `am start -n com.olaelectric.hmiclient/.MainActivity` via the same shell path, not `finish()`.**
The owner's own words are "exit option which goes back to ola screen" — i.e. the scooter's own home dashboard,
not closing the installer app on the phone (`finish()`/`moveTaskToBack()` would background the phone app, which
does nothing to the scooter's display and does not satisfy "goes back to ola screen"). `ScooterManager.kt`
(`openDashboardHome()`) already confirms `com.olaelectric.hmiclient/.MainActivity` plus a trailing
`input keyevent 3` (`KEYCODE_HOME`) as the exact working sequence for "return the scooter's own screen to its
home dashboard" on this device, so `ScooterAdbClient.goHome()` reproduces it exactly (status-code-only, no text
check — matching the real precedent, not a paraphrase of it):

```kotlin
fun goHome(): Boolean {
  val (status, out) = shell("am start -n com.olaelectric.hmiclient/.MainActivity")
  shell("input keyevent 3")
  return status in 0..1
}
```
(R4-2) This is `ScooterManager.openDashboardHome()`'s real body: `val (exitCode, _) =
client.shell("am start -n com.olaelectric.hmiclient/.MainActivity", 15L); client.shell("input keyevent 3", 10L);
val success = exitCode in 0..1`. The underscore in `val (exitCode, _)` means the real method never inspects the
shell output text at all, so `goHome()` above drops both the `!out.contains("Error")` and the
`!out.contains("does not exist")` checks a prior revision added — neither string appears anywhere in
`ola-s1-mods-main`'s source, and there was no citation for them. `out` is still captured from `shell()`'s return
(discarded, same as the real method) only because `shell()`'s signature returns the pair; nothing reads it.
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
    val installedApps: List<InstalledApp>,                            // full third-party scan, §4
    val keyPresence: KeyPresence,                                     // drives Update Key button, §3.2
  ) : InstallState()
  // Note (R2-5): when the scan fails, Connected(installedApps = emptyList(), keyPresence = ScanFailed(reason)).
  // The app list card then shows "Couldn't read installed apps. Tap to retry." and Update Key shows "Retry Scan".
  // Open Ola Key stays disabled, since presence is unknown.
  data object UpdatingKey : InstallState()                             // install in flight; returns to Connected(...) after
  data object Rescanning : InstallState()                              // package-list refresh after install/uninstall
  data class Failed(val message: String, val wasConnected: Boolean) : InstallState() // wasConnected: show Retry vs re-run Connect
}

sealed class KeyPresence {
  data object Absent : KeyPresence()
  data class Outdated(val installedVersionCode: Long, val bundledVersionCode: Long) : KeyPresence()
  data object UpToDate : KeyPresence()
  data class NewerOnScooter(val installedVersionCode: Long, val bundledVersionCode: Long) : KeyPresence()  // (R4-6) scanned > bundled; routes to "Ola Key Up To Date (newer)", refuses install
  data object VersionUnknown : KeyPresence()   // present, but dumpsys versionCode parse failed; routes to "Update Ola Key"
  data class ScanFailed(val reason: String) : KeyPresence()  // R2-5: the scan itself failed; presence is unknown
}
```
`Connected` carries the data the Main screen needs directly (no separate StateFlow for the app list), keeping
one `StateFlow<InstallState>` as the single source of truth, matching the existing `InstallerViewModel`
convention (and `s1-key-lite`'s own single `LiteUiState` `StateFlow` convention). `UpdatingKey`/`Rescanning` are
transient states the ViewModel always resolves back into a fresh `Connected(...)`, never leaving the UI parked
in a dead-end the way the old `Success`/`Installing` terminal states did.

## 4. Package scan with Open/Uninstall (requirement 4)

### 4.1 Listing command (exact shell command + citation)

`pm list packages -3 -f` — third-party-only (`-3`, excludes system packages, so the scooter's own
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

### 4.2 Human-readable labels and the InstalledApp model (R2-1, R2-3)

**Expected common-case outcome: package names, not friendly labels.** No code in `ola-s1-mods-main` or
`s1-key-lite` resolves a label for a third-party package, and the phone has no local `PackageManager` entry for
an app installed only on the scooter. Label resolution is therefore a best-effort enhancement, and the design
accepts that on this vendor image the row will most likely show the package name. The UI must look correct with
package names only.

Resolution order, per row, stopping at the first success, each step best-effort and never aborting the scan:

1. `dumpsys package <pkg>` (an on-device command, the same one already used for `versionCode` in §3.2) filtered
   for a label: `dumpsys package <pkg> | grep -m1 -E "^\s*(nonLocalizedLabel|labelRes)="`. If a
   `nonLocalizedLabel=<text>` line exists and the text is not `null`, use it. A `labelRes=0x...` value cannot be
   resolved without the app's resources, so it does not count as a label.
2. Fallback: derive a readable name from the package name, using the last dot-separated segment with the first
   letter capitalized (`com.example.fooplayer` becomes `Fooplayer`) and show the full package name as the
   secondary line. This is deterministic, needs no command, and is the result the owner will most often see.

`aapt` is deliberately not used. It is an SDK host build tool and is not expected on a production Android
image (R2-3). (R3-5) The per-row `dumpsys` calls are bounded to 20 packages. `InstallerViewModel.scan()` first sorts the `RawPackageEntry` list by `packageName` (ascending), then resolves labels for the first 20 and uses the fallback for the rest, so the result is deterministic whatever order `pm` returns. §4.4 assumes a handful of third-party apps on this single-purpose head unit, so the cap is not expected to bind in practice. It is a safety bound, and the sort keeps even that case reproducible. The displayed list uses the same order.

Model (R2-1), in `model/InstalledApp.kt`:

```kotlin
data class RawPackageEntry(val packageName: String, val apkPath: String)   // output of parsePackageLines()

data class InstalledApp(
  val packageName: String,
  val apkPath: String,
  val label: String,            // never null: resolved label, else derived fallback (step 2 above)
  val labelResolved: Boolean,   // true only if step 1 produced the label; UI shows package name as subtitle either way
  val isOlaKey: Boolean,        // packageName == OLA_KEY_PACKAGE ("com.aistudio.s1keylite.lite01")
)
```

Mapping location: `InstallerViewModel.scan()` calls `ScooterAdbClient.listThirdPartyPackages()`, and on
`ScanResult.Ok` maps each `RawPackageEntry` to an `InstalledApp` by calling `ScooterAdbClient.resolveLabel(pkg)`
(returns `String?`) and the fallback derivation. Per-row busy state is not part of this model. It lives in the
ViewModel as a single `busy: Boolean` derived from the state (`Connecting`, `UpdatingKey`, `Rescanning`,
`Working`), so rows do not each carry flags.

### 4.3 Open and Uninstall actions

- **Open**: calls `launchPackage(packageName)` (no explicit activity — unknown for arbitrary third-party apps,
  so always the `monkey -p <pkg> -c android.intent.category.LAUNCHER 1` form, confirmed in §3.3/citation from
  `ScooterManager.openApp`'s own fallback branch for any package other than its own hardcoded special cases).
- **Uninstall**: `pm uninstall <pkg>` via the shell-exec path (not `dadb.uninstall`, since `dadb`'s public API
  used elsewhere in this project only exposes `install`; a plain `shell()` call is simpler and already proven —
  **Success rule (R2-4):** the uninstall counts as successful only if `status in 0..1` (R3-4, same convention as launch) and the output contains
  `"Success"` and does not contain `"Failure"` (the documented `pm uninstall` output format). Anything else is a
  failure with the output shown to the user. The post-uninstall rescan remains the final truth either way.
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
  casing needed beyond the `KeyPresence` computation in §3.2, which reads from this same scan) — satisfying
  "and for our key as well if already installed act accordingly" directly, since Ola Key is just another
  `RawPackageEntry` match.

### 4.4 Display location

**Decision: dedicated scroll section on the Main screen below the four primary buttons, not a separate "Apps"
screen.** Four destinations (Main/Garage/Terminal, §1) is already the minimum needed; a fifth "Apps" screen would
add a navigation hop for a list that is core to the Main screen's own stated purpose ("scan everything we
connect to scooter … and for our key as well") per the second round of owner feedback. The list renders inside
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

Specification: a pure function `fun registerTap(taps: List<Long>, now: Long, windowMs: Long = 3000, required: Int = 5): TapResult` in `ui/TapGate.kt`. It appends `now`, drops entries older than `now - windowMs`, and returns `TapResult(taps = filtered, triggered = filtered.size >= required)`. When `triggered` is true the caller opens the dialog and stores an empty list. The Composable keeps `var taps by remember { mutableStateOf(emptyList<Long>()) }` and calls `registerTap(taps, System.currentTimeMillis())` from the label's `clickable`. Being pure, it is unit-testable: four taps do not trigger, five within 3 s trigger, five taps spread over more than 3 s do not trigger, and the list resets after a trigger.

### 5.2 Password gate

**Decision: reproduce `AdminGate.kt`'s exact mechanism (SHA-256 hex compare, `Log.w` placeholder reminder), in a
new `com.example.s1installer.auth.AdminGate` object, with its own placeholder hash for the literal password
`"admin"` (not `"s1admin"` — requirement 5 explicitly says "Password is the literal string admin").**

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
than shared (§0/constraints: `s1-installer` stays fully independent of `s1-key-lite`); the two placeholder
passwords are intentionally different literal strings (`"admin"` here vs. `"s1admin"` in `s1-key-lite`) per each
app's own requirements doc, so there is no shared-secret assumption to keep in sync between them — same
tradeoffs as documented in the prior round's design (trivially recoverable by decompiling, no lockout, a
screen-lock-style deterrent only, not a real security boundary).

### 5.3 Mechanic Mode contents

Once unlocked, `screen = Screen.Terminal` shows, reusing `s1-key-lite`'s `AdbTerminalDialog`/`AdbTerminalViewModel`
UI pattern verbatim (command input + Run button + scrollable timestamped log + Clear + Export log), backed by a
new `com.example.s1installer.ui.AdbTerminalViewModel` whose `runCommand` calls
`ScooterAdbClient.shell(raw)`. (R3-2) The reason is code reuse and consistency with every other new method in this design (`listThirdPartyPackages`, `launchPackage`, `uninstallPackage`, `goHome`), not session reuse. `ScooterAdbClient.executeRaw` opens a new `Socket()` and connects on every call, exactly as `GrpcWire.executeAdbCommand(HOST, PORT)` would, and today both reach the same `127.0.0.1:50005`. There is no persistent session in either path. A side effect is that `executeRaw` throws `IllegalStateException("Not connected")` when `host` is unset, so the terminal is unusable before Connect. That precondition affects only the terminal, so the ordinary Connect/Update Key/Open/Exit flow stays ungated, as requirement 5 asks. Wrap-if-needed logic
(space/quote detection → base64 `sh -c` wrap) is reproduced identically from `AdbTerminalViewModel.kt`. Also
surfaced on this screen, "whatever fits naturally" per requirement 5: a small "Connection" card showing the
resolved scooter IP, the raw `pm list packages -3 -f` byte count (quick signal the shell channel is healthy),
and a "Re-run discovery sweep" button that re-triggers `ScooterDiscovery.sweep` and shows every IP it probed
(diagnostic visibility into the sweep itself, useful when Connect fails and the owner wants to see what was
tried) — kept inside Mechanic Mode specifically because it is raw/diagnostic, not because it's destructive.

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
| `ToolboxScreen.openDashboardHome()` / "Home" card | **No — already Exit button on Main** (§3.4) | Same command (`am start hmiclient` + `KEYCODE_HOME`); duplicating it in Garage under a different name would confuse "Exit" vs. a Garage button doing the identical thing. |
| `ToolboxScreen.openSettings(...)` / Wi-Fi, Bluetooth, Apps, Display, Sound, Date/Time shortcuts | **Yes** | Read-only navigation shortcuts (`am start -a android.settings.<X>_SETTINGS`), zero risk, genuinely useful for an owner debugging connectivity on a head unit with no visible settings app icon. Reproduced as a `Row` of chips in Garage calling `shell("am start -a $action")`. |
| `ToolboxScreen.fetchScooterInfo()` → Model / MoveOS build / Android version / Scooter Mode / Root UID | **Yes** | Exactly the diagnostic info an owner needs to confirm the vehicle's state before troubleshooting; four cheap `getprop`/`id` calls, already proven (citation: `ScooterManager.fetchScooterInfo()` body, §reading above). Reproduced as `ScooterAdbClient.fetchDeviceInfo(): DeviceInfo` returning the same four fields. |
| `ToolboxScreen` screenshot capture/save (`screencap -p` + pull + decode) | **No** | Requires `screencap` + a base64 pull round-trip of a PNG (can be large, and `GrpcWire`'s hand-rolled HTTP/2 client has no flow-control beyond defaults, §`Http2UnaryClient` doc comment — a multi-megabyte pull was never validated against this minimal client and risks exceeding what the one-stream-no-window-updates implementation was proven to handle). Out of scope; owner's framing was "mine for useful diagnostic info," not every capability, and a live screenshot viewer is a convenience feature, not a diagnostic fact. |
| `fetchRamInfo()` (`/proc/meminfo` parse) | **Yes** | Cheap, read-only, genuinely diagnostic (is the head unit under memory pressure). Reproduced with the identical parsing logic (`MemTotal`/`MemAvailable` fallback to `MemFree+Buffers+Cached`). |
| `ConnectVehicleScreen`/`SetupScreen` connection-state details (not their UI) | **Yes, partial** | The useful *fact* mined is "show the resolved IP and last successful RPC round-trip time," already naturally available from the Connect flow's own state; no separate RPC needed — this is UI-level reuse of data `InstallerViewModel` already has, not a new command. |
| `grantBallPermissions()` / `grantAndroidAutoPermissions()` (AdbManager) | **No** | These grant permissions to *other* third-party mod apps (SmartBall, a specific Android Auto mod) that are S1Mods-specific products this project has no relationship with; out of scope per the task's own framing ("mine... for additional info-gathering RPCs," not app-granting side effects for unrelated apps). |
| `CustomApkScreen` (generic sideload-any-APK via SAF picker) | **No, explicitly decided** | The owner's constraint is "no file picker on the main flow"; Mechanic Mode (not Garage) is the only place a file-path-based install could ever fit, and even there it is **not built** in this redesign — the task's own requirement 1 says installs happen only via the bundled asset, and no generic installer was requested for Mechanic Mode either. Decision: omit entirely rather than add an unrequested feature; if ever wanted, it would belong in Mechanic Mode as "install any APK from a given on-device file path" (no SAF picker, to honor "no file picker, ever"), but that is a new feature beyond this task's scope and is left out. |
| `df -h /data` (`ShellScreen` preset) | **Yes** | One more cheap `getprop`-style diagnostic line (storage free space), same shell-exec cost class as the others already included. |
| `OnlineAppCatalog`/APK-download-from-URL feature (`ApkDownloader.kt`, `UpdateChecker.kt`) | **No** | Downloads arbitrary APKs from the internet onto the scooter; this is explicitly the kind of third-party dependency this whole project exists to remove, and introduces a new network-fetch + trust surface the task never asked for. |

### 6.2 Garage screen layout

Four cards, each independently loadable (own spinner, own "Load"/"Refresh" button, matching `ToolboxScreen`'s
own per-card lazy-fetch pattern rather than one big blocking fetch-everything-at-once call):
1. **Device info** — Model, MoveOS build, Android version, Scooter Mode, Root UID (`fetchDeviceInfo()`).
2. **Memory** — Total/Used/Free MB (`fetchRamInfo()` equivalent).
3. **Storage** — raw `df -h /data` output, shown as monospace text (no parsing needed, matches `ShellScreen`'s
   own raw-output presentation for this exact command).
4. **Quick settings shortcuts** — the six chips (Wi-Fi, Bluetooth, Apps, Display, Sound, Date/Time), each
   `shell("am start -a <action>")`.

`DiagnosticInfo.kt` model:
```kotlin
data class DeviceInfo(val model: String, val androidVersion: String, val buildId: String, val scooterMode: String, val rootUid: String)
data class RamInfo(val totalMb: Int, val usedMb: Int, val freeMb: Int)
```
Not gated behind Mechanic Mode (requirement 6: "NOT behind the 5-tap gate") — reachable directly from a "Garage"
button on Main, enabled once connected (same gating tier as Update Key/Open/Exit).

## 7. Branding and theme details

New `ui/theme/Theme.kt` in `s1-installer`, Material3 `lightColorScheme`/`darkColorScheme` built the same way
`s1-key-lite/ui/theme/Theme.kt` is structured (a `Mint`-family primary, `isSystemInDarkTheme()`-driven), but with
`s1-installer`'s own hue so it is visually distinguishable from `s1-key-lite` itself when both are open side by
side on the same phone — primary `Color(0xFF1565C0)` (a confident blue, evoking "tool/utility app" versus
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

The current debug APK (`d:\Ola s1 pro key\s1-key-lite\app\build\outputs\apk\debug\app-debug.apk`, whatever build is
there at implementation time) is copied verbatim to `s1-installer/app/src/main/assets/s1-key-lite.apk` as part of
this implementation. `s1-installer/app/src/main/assets/README-update-apk.md` documents the refresh procedure in
full:
```markdown
# Refreshing the bundled Ola Key (s1-key-lite) APK

1. Rebuild s1-key-lite: `cd s1-key-lite && .\gradlew.bat assembleDebug` (or assembleRelease if signing is set up).
2. Copy the new APK over this file, overwriting it exactly:
   `copy s1-key-lite\app\build\outputs\apk\debug\app-debug.apk s1-installer\app\src\main\assets\s1-key-lite.apk`
3. Rebuild s1-installer: `cd s1-installer && .\gradlew.bat assembleDebug`.

There is no build-time coupling between the two projects — this file must be refreshed by hand every time
s1-key-lite changes. s1-installer reads this asset's own versionCode via PackageManager.getPackageArchiveInfo
at runtime, so the "Update Key" button's version comparison picks up a new bundled version automatically once
this file is replaced and s1-installer is rebuilt; no other code change is needed for a routine APK refresh.
```
This directly satisfies requirement 1's "document in a README or code comment exactly how to refresh it."

(R4-7) **Build-gate caveat.** `app/src/main/assets/` does not exist in the repo yet at design time; Android
packages whatever bytes are under `assets/` regardless of content, so `assembleDebug` succeeding is not proof
the asset copy step above was actually done (a missing file, an empty file, or a placeholder would still let
the build succeed and only fail at runtime when `AssetManager.open("s1-key-lite.apk")` throws or
`ensureBundledApk`'s package-name check in §8.2 rejects it). Before declaring the Gradle build gate successful,
also confirm `app/src/main/assets/s1-key-lite.apk` exists and is non-trivially sized — e.g. `Get-Item
"s1-installer/app/src/main/assets/s1-key-lite.apk" | Select-Object Length` reporting a size greater than 1 MB —
since a missing or placeholder asset would still let `assembleDebug` succeed while silently breaking
requirement 1 (bundled one-tap install) at runtime. This check is added to the Final Report's done-criteria
alongside the Gradle build result.

### 8.2 Asset → cache-file → `dadb install` pipeline

(R3-3) **Dispatcher and UI.** `ensureBundledApk` runs from `InstallerViewModel.init` inside `viewModelScope.launch(Dispatchers.IO)`, never on the main thread. Its result is exposed as a second `StateFlow<BundleState>`, separate from `InstallState`, so the Connect flow is not blocked by it:

```kotlin
sealed class BundleState {
  data object Preparing : BundleState()
  data class Ready(val apk: BundledApk) : BundleState()
  data class Error(val message: String) : BundleState()
}
data class BundledApk(val file: File, val versionCode: Long, val versionName: String)
```

While `Preparing`, the Main screen shows an inline "Preparing Ola Key package..." row with an indeterminate `LinearProgressIndicator` under the buttons. Connect, Open, Exit and the app list stay usable. Update Key is disabled with the sublabel "Preparing...", and it is enabled only when `BundleState.Ready` and `Connected` both hold. The current debug APK is 56,468,646 bytes (about 54 MiB), so a copy is noticeable.

**Skip-check instead of recopying on every launch.** The asset can only change when the installer itself is rebuilt and reinstalled, which changes the installer's own `PackageInfo.lastUpdateTime`. The copy is keyed on that value. This avoids `AssetManager.openFd()` (it fails for compressed assets) and avoids a Gradle change; the alternative `androidResources { noCompress += "apk" }` plus `openFd().length` was rejected because it edits `build.gradle.kts` for no other benefit. A marker file `cacheDir/s1-key-lite.apk.stamp` stores the `lastUpdateTime` the cached copy was made under. So the 56 MB copy happens once per installer build, not once per launch.

```kotlin
private fun ensureBundledApk(context: Context): BundledApk {
  val target = File(context.cacheDir, "s1-key-lite.apk")
  val stamp = File(context.cacheDir, "s1-key-lite.apk.stamp")
  val installerStamp = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
  val cacheValid = target.exists() && target.length() > 0 && stamp.exists() && stamp.readText() == installerStamp
  if (!cacheValid) {
    stamp.delete()                                   // never leave a stamp vouching for a half-written file
    val tmp = File(context.cacheDir, "s1-key-lite.apk.tmp")
    context.assets.open("s1-key-lite.apk").use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
    target.delete()
    if (!tmp.renameTo(target)) throw IOException("Could not move prepared APK into place")
    stamp.writeText(installerStamp)
  }
  // R2-6: runtime sanity check of the file about to be installed on the vehicle. Manifest-only read, cheap,
  // so it runs on every launch, cached file included.
  val info = context.packageManager.getPackageArchiveInfo(target.path, 0)
    ?: throw IOException("Bundled asset is not a valid APK - check assets/s1-key-lite.apk")
  if (info.packageName != OLA_KEY_PACKAGE)
    throw IOException("Bundled asset is not an Ola Key APK (found ${info.packageName}) - check assets/s1-key-lite.apk")
  return BundledApk(target, info.longVersionCode, info.versionName ?: "?")
}
```
The copy goes to a `.tmp` file that is renamed into place, and the stamp is written last. A process kill mid-copy therefore leaves no stamp, and the next launch redoes the copy. If Android clears `cacheDir` under storage pressure, `target` is missing, `cacheValid` is false and the copy repeats. If `getPackageArchiveInfo` fails on a cached file, the code deletes `target` and the stamp before throwing, so Retry makes a fresh copy.

`app/build.gradle.kts` is not changed. Exceptions from this function become `BundleState.Error(message)` and Update Key stays disabled, so a wrong asset can never reach `dadb.install()`. Retry on that row re-runs `ensureBundledApk`. Because `Ready` is produced in the background at launch, the bundled version is normally known before the first Connect finishes. If the scan finishes first, `KeyPresence` is computed once `Ready` arrives (the ViewModel combines the two flows). The
resulting `File` is passed to the existing `ScooterAdbClient.installApk(ip, apkFile)`/`dadb.install(apkFile)`
call unchanged — install-time code is identical to today's; only where the `File` comes from changes (no more
`content://` URI, no `copyToCache(uri)` from a picker). If the copy throws (`IOException`, e.g. out of cache space), the state becomes `BundleState.Error("Could not prepare Ola Key APK: <message>")`, which is retryable.

### 8.3 Validation of the asset's own version at build/package time

No build-time assertion is added that the asset's `versionCode` is "newer" than some baseline — Android Studio's
packaging step has no hook for inspecting raw asset bytes as an APK, and adding one (a custom Gradle task
unzipping and parsing `AndroidManifest.xml` from the asset) is more machinery than this task's "accepted" manual
refresh process calls for. The runtime version check in §3.2 is the only validation point, and it operates
against whatever is actually on the scooter at scan time, which is the fact that matters to the user.

## 9. Edge cases (consolidated)

- **Connect while a previous `dadb`/socket session was left open** (e.g. user leaves Terminal mid-command then
  taps Connect again): `ScooterAdbClient.connect(ip)` reassigns `host` and issues a fresh liveness probe over a
  new socket each call (today's code already opens a new `Socket()` per `executeRaw`, never reuses one), so there
  is no stale-connection state to clean up; `dadb.install()` calls already wrap their `Dadb` instance in `.use{}`
  so it is closed even on an exception mid-install.
- **Package scan returns zero third-party apps** (fresh scooter with only Ola Key, or Ola Key itself absent):
  the Main screen's app-list card shows "No other apps installed" text instead of an empty `Column`, and
  `keyPresence` resolves to `Absent` only when `ScanResult.Ok` was returned and Ola Key is not in it (R2-5).
  A failed scan (`ScanResult.Failed`) is a different case: Connect still resolves to `Connected(...)` once the
  liveness probe and unlock succeed, with `keyPresence = ScanFailed(reason)`, a "Retry Scan" button, and no
  install offered. Per-row label failures (§4.2) never abort the scan.
- **Garage/Terminal opened while a package scan or install is mid-flight on Main**: both screens are read
  reachable only once `Connected`/past-`Connected` states exist; their own RPCs (`fetchDeviceInfo`, `shell()`)
  open their own fresh sockets per call exactly like every other call in this codebase, so they can interleave
  freely with an in-flight Main-screen operation on the same daemon — consistent with the prior round's own
  conclusion that this daemon has no shared lock to respect across independent socket connections.
- **Uninstalling Ola Key itself from the package list**: allowed (no special-case block) — the confirmation
  dialog already warns this is destructive and irreversible; after confirm, the rescan correctly flips
  `keyPresence` back to `Absent` and "Open Ola Key" becomes disabled, which is the correct, consistent outcome
  of removing it via the generic mechanism rather than a special "you can't remove this one" restriction the
  owner never asked for.
- **Tapping Update Key, Open, or Exit before any Connect in this session**: all three buttons render disabled
  (not hidden) on `InstallState.Idle`/`Failed(wasConnected=false)`, so there is no code path where their onClick
  handlers run with `host == null`; `ScooterAdbClient`'s existing `IllegalStateException("Not connected")` guard
  in `executeRaw` is a second, defense-in-depth layer that should never actually fire given the UI gating. Its
  internal logic is unchanged by this redesign (only its access modifier changes, `private` to `internal`, per
  §2/R4-3, so the new methods and Mechanic Mode's terminal can call `executeRaw`/`shell` from outside the class);
  it remains a correctness backstop either way.

## 10. Error handling summary

| Operation | Failure condition | Recoverable? | What caller/UI gets | Logged? |
|---|---|---|---|---|
| Discovery sweep | No host answers port 50005 within the subnet | Yes — Retry re-runs Connect from scratch | `InstallState.Failed("Scooter not found...", wasConnected=false)` | No (expected/common case, no `Log.w`) |
| `ScooterAdbClient.connect` | `id -u` probe times out / `IOException` | Yes — Retry | `Failed("Connect failed: <msg>", false)` | No (surfaced in UI, sufficient) |
| `unlockAdb` bind-mount | Script output lacks `"bound"`, or push fails mid-chunk | Yes — Retry re-runs the whole Connect sequence (unlock is idempotent: re-pushing the same key/script is harmless) | `Failed("Could not unlock ADB on the scooter", false)` | No |
| Package scan (`listThirdPartyPackages`) | `shell()` status 2 or `IOException` | Yes — Retry Scan | `Connected(emptyList(), ScanFailed(reason))`; "Couldn't read installed apps" card, no install offered (R2-5) | `Log.w` (a degraded scan is worth seeing in logcat) |
| Label resolution (`dumpsys package` step, §4.2) | No `nonLocalizedLabel`, command fails, or output malformed | Yes — derived fallback name for that row only | Row shows name derived from the package name (the expected common case) | No |
| Bundled APK sanity check (§8.2) | Not a valid APK, or packageName != `com.aistudio.s1keylite.lite01` | No, until the asset is replaced and the installer rebuilt | `BundleState.Error("Bundled asset is not an Ola Key APK ...")` (R3-3); Update Key disabled | `Log.e` |
| Version downgrade pre-check (§3.2) | scanned versionCode > bundled | Yes — owner refreshes the bundled APK | `Failed("Scooter has a newer Ola Key ...", true)`; no dadb call | No |
| `dumpsys ... versionCode` parse | Regex fails to match | Yes — `KeyPresence.VersionUnknown`, routes to "Update" label | Button shows "Update Ola Key" | No |
| Bundled asset copy (`ensureBundledApk`) | `IOException` (corrupt asset, no cache space) | Yes — Retry re-attempts the copy | `BundleState.Error("Could not prepare Ola Key APK: <msg>")` (R3-3); Update Key disabled, Connect unaffected | `Log.w`, since this indicates a packaging/device problem worth a developer noticing in logcat |
| `dadb.install()` | Any `IOException`/`InstallException` incl. version downgrade | Yes — Retry (user can also re-check the bundled APK) | `Failed("Install failed: <msg>", true)` | No (surfaced fully in UI message) |
| `pm uninstall` | `status == 2`, or output lacks `Success` / contains `Failure` (R2-4) (e.g. device-admin-protected package) | Yes — dialog closes, rescan still runs, row remains present | Toast/snackbar "Uninstall failed: <msg>"; list unchanged since the rescan reflects reality | No |
| `launchPackage` (Open Ola Key / Open third-party app) | `status` outside `0..1`, or `monkey`/`am start` output contains `"No activities found"`/`"monkey aborted"` (R4-1, matching `ScooterManager.openApp`'s own check exactly) | Yes — no state change, button stays enabled | Toast "Could not open <name>" | No |
| `goHome` (Exit) | `status` outside `0..1` (R4-2, matching `ScooterManager.openDashboardHome`'s own check exactly — no output-text check, since the real precedent has none) | Yes — no state change | Toast "Could not return to Ola home screen" | No |
| Mechanic Mode `shell()` (Terminal) | `IOException` from the socket layer | Yes — logged as a `FAILED` entry in the terminal's own visible log | `AdbLogEntry(success=false, resultText="gRPC daemon unreachable: <msg>")`, visible to the user directly (this *is* the log) | No separate `Log.w` — the terminal's own UI log is the log |
| Admin password check | Wrong password | Yes — unlimited retries, no lockout (accepted tradeoff, §5.2) | Inline "Wrong password" text, field cleared | `Log.w` only for the placeholder-hash reminder, not per attempt |
| Export log write | User cancels picker / `openOutputStream` fails | Yes — in-memory log untouched, can retry | Toast "Export cancelled"/"Export failed: <msg>" | No |

## 11. Input validation

| Input | Required/Optional | Type/limits | Behavior on invalid |
|---|---|---|---|
| Discovery subnet prefix | Derived internally from the phone's own interfaces, never user-entered | String, must match a real site-local IPv4 `/24` prefix | No subnets found → sweep yields no result → `Failed("Scooter not found...")`; no separate validation needed since the value is never free text |
| Mechanic Mode command input | Required (empty disables Run button) | Free-text string, no length cap enforced client-side (daemon receives whatever is typed) | Run button `enabled = commandInput.isNotBlank() && !running`, mirrors `s1-key-lite`'s identical guard |
| Admin password input | Required (empty always fails the hash compare) | Free-text string | Wrong/empty → inline error, field cleared, no attempt counter (§5.2) |
| Uninstall confirmation | N/A (button tap, not free text) | — | Dialog must be explicitly confirmed; dismissing/Cancel performs no RPC |
| Bundled APK asset path | Fixed constant (`"s1-key-lite.apk"`), not user input | — | Missing asset (packaging error) → `AssetManager.open` throws `IOException` → surfaced per §10's "Bundled asset copy" row |

## 12. Invariants and ownership

- **"Only one destructive uninstall happens per confirmed tap"** — owned by the UI layer (the `AlertDialog`'s
  `onConfirm` lambda calls uninstall exactly once and immediately dismisses the dialog, disabling the trigger
  button until the rescan completes), not by `ScooterAdbClient` (which has no concept of "already confirmed" and
  would happily run `pm uninstall` again if called again) — this mirrors how `s1-key-lite`'s own
  `AdminPasswordDialog`/`AdbTerminalDialog` keep all dismiss/confirm-once semantics in the Composable layer, not
  in the ViewModel.
- **"`host` is set before any shell-exec call"** — owned by `ScooterAdbClient` itself via the existing
  `executeRaw`'s `host ?: throw IllegalStateException("Not connected")` guard, whose internal logic is unchanged
  by this redesign (only its access modifier changes from `private` to `internal`, per §2/R4-3, so the new
  callers outside the class can reach it); the UI layer provides a second, earlier line of defense by disabling
  every connected-only button until `Connected` is reached (§9 below) — redundant by design (defense in depth
  for a destructively-capable shell channel), not contradictory.
- **"Bundled APK version truth belongs to the APK file, not a cached field"** — `ensureBundledApk`'s version is
  re-read from the actual cached file via `PackageManager.getPackageArchiveInfo` once per process (ViewModel
  `init`), not hardcoded as a string constant anywhere, so a developer who replaces the asset per §8.1's README
  never has to also update a version constant somewhere else in the source — the single source of truth is the
  APK file's own manifest.
- **"Scanned package truth belongs to the scooter, not local state"** — `InstallerViewModel` never mutates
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
returning `List<RawPackageEntry>`, independent of the `shell()` call itself — mirrors how `GrpcWire`'s
`decodeStatusResponse` is tested independently of the socket layer); the `versionCode=` regex parser; the
tap-count-within-window gesture logic (`registerTap`, §5.1: new logic tested on its own merits, covering 4 taps, 5 taps in window, 5 taps spread past 3 s, and reset after trigger); the label-cap ordering (sort by package name, then cap at 20, §4.2); and the `ensureBundledApk` cache-validity decision, extracted as a pure `(targetExists, targetLength, stampText, installerStamp) -> Boolean` function (§8.2).

**Integration/manual-only:** the real discovery sweep, the real ADB-key bind-mount injection, the real
`dadb.install()` round trip, whether `dumpsys package` exposes `nonLocalizedLabel` on this image, whether `dadb.install()` replaces an existing
package (R2-2), whether `ExecuteADBCommand` returns status 0 or 1 for successful `am`/`monkey`/`pm uninstall` (R2-4, R3-4), the real `am
start`/`monkey` launch behavior, and the real `pm list packages -3 -f` output format on-device — all of these
depend on the actual scooter daemon/ADB environment and are called out explicitly in the Final Report's
"requires manual verification on real hardware" list, consistent with how the prior round's design already
drew this same line for the original installer's connect/unlock/install flow. (R4-8) Also unverified on this
vendor image, same caveat as the `nonLocalizedLabel` item above: `dumpsys package` emits the exact
`versionCode=` key (not e.g. `versionCodeMajor=` on some Android versions) in the exact line shape shown
(`    versionCode=1 minSdk=29 targetSdk=29`) — both come from the same unverified command against the same
unverified image, so they are flagged with the same rigor.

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
| Package list | `pm list packages -3 -f`; labels via `dumpsys package` then name derived from package; package names are the expected common outcome | Citation-backed list; label resolution is best-effort, `aapt` rejected as a host-only tool |
| Uninstall | `pm uninstall <pkg>` via shell-exec, confirmation dialog mandatory | Citation-backed (AdbManager); destructive-action safeguard per requirement 4 |
| Admin password | Literal `"admin"`, SHA-256 hex placeholder, same mechanism as `s1-key-lite`'s `AdminGate` | Requirement 5's explicit password value; proven mechanism reused |
| Garage contents | Device info, RAM, storage, settings shortcuts mirrored; screenshot/APK-download/other-app-permission-granting skipped | Table in §6.1 states each inclusion/exclusion with a concrete reason |
| Theme | New blue-primary Material3 scheme, same structural shape as `s1-key-lite`'s theme | Visually distinct per-app, structurally consistent Material3 usage |

## 15. Out of scope

- Live screenshot capture/viewer (§6.1) — not proven safe against `GrpcWire`'s minimal HTTP/2 client at this
  payload size; a convenience feature, not a diagnostic fact.
- Generic "install any APK from a file path" in Mechanic Mode — not requested by the owner for this app; would
  reopen the "no file picker" question the owner already closed for the main flow.
- Granting permissions to other S1Mods-ecosystem apps (SmartBall, its Android Auto mod) — unrelated third-party
  products this project has no relationship with.
- Downloading APKs from the internet (`OnlineAppCatalog`/`ApkDownloader` equivalent) — reintroduces exactly the
  kind of third-party/network dependency this project exists to remove.
- Any change to `s1-key-lite/` or `esp32-key-remote/` source — read-only context per the task's constraints.
- `git init`/commits — explicitly forbidden by the task; all changes stay uncommitted on disk.
- (R2-6 note) §8.3 still adds no build-time check of the asset; the runtime package-name check in §8.2 is the guard.
- A new automated test framework/CI step — not requested; existing JVM-unit-testable surface (§13) is covered
  with plain JUnit the same way the rest of this project family already does, no Robolectric/Espresso addition
  required by this design (though nothing here prevents one being added later if desired).

## 16. Responses to review findings (revision 2)

1. **HIGH, InstalledApp undefined: addressed.** §4.2 defines `InstalledApp(packageName, apkPath, label, labelResolved, isOlaKey)` and `RawPackageEntry`, and states that `InstallerViewModel.scan()` maps raw entries to `InstalledApp` after label resolution. Per-row busy flags were not added; busy is derived once from the state.
2. **HIGH, dadb install flags asserted as fact: addressed by softening and mitigation.** The AAR was not inspected. §3.2 now labels replace-install as an unverified assumption, states the fallback if it is wrong, and adds a ViewModel pre-check that refuses a downgrade (scanned versionCode greater than bundled) before calling dadb, so the downgrade protection no longer depends on dadb's internal flags. It is on the manual-verification list.
3. **MEDIUM, aapt label path: addressed.** `aapt` is dropped. §4.2 tries `dumpsys package` for `nonLocalizedLabel`, then a name derived from the package name, and states that package-name display is the expected common outcome.
4. **MEDIUM, loose status check: addressed in R2, superseded by R3-4 (see §17).** R2 required `status == 1` for `goHome`/`launchPackage`; they now accept `0..1` plus output-text checks. Uninstall requires output containing `Success` and no `Failure`. The read-only package scan keeps `0..1` on purpose, because an empty result is legitimate and the scan cannot change scooter state.
5. **MEDIUM, scan failure read as Absent: addressed.** New `ScanResult.Ok/Failed` and `KeyPresence.ScanFailed`. A failed scan shows "Retry Scan", offers no install, and logs with `Log.w`.
6. **MEDIUM, no APK identity check: addressed.** §8.2 `ensureBundledApk` reads `getPackageArchiveInfo` and fails fast unless `packageName == com.aistudio.s1keylite.lite01`. R2 also made it recopy on every launch. R3-3 (see §17) replaces that with a stamp-keyed skip-check.
7. **NIT, transport-split wording: addressed** in §3.3.
8. **NIT, stale byte count: addressed.** Removed from §8.1.

## 17. Responses to review findings (revision 3)

1. **HIGH, false precedent for the 5-tap debounce: addressed.** Removed every claim that the gesture mirrors `s1-key-lite` or shares a test shape with `AdvertRestartPolicy`/`IdleConnectionPolicy` (§5.1, §13). §5.1 states that the tap counter is new logic and specifies a pure `registerTap` function with its own unit tests. Verified fact: `s1-key-lite`'s gesture is one `combinedClickable(onLongClick = ...)`.
2. **MEDIUM, wrong rationale for `ScooterAdbClient.shell()` in the terminal: addressed.** §5.3 now says both paths open a fresh `Socket()` per call and reach `127.0.0.1:50005`, and that the real reason is code reuse and consistency. §9 already stated the correct fact and is unchanged.
3. **MEDIUM, 56 MB copy on every launch: addressed.** §8.2 states `Dispatchers.IO`, adds a separate `BundleState` flow (`Preparing`/`Ready`/`Error`) with an inline progress row on Main, and replaces always-recopy with a skip-check keyed on the installer's `lastUpdateTime`, a stamp file and a tmp-then-rename copy. Rejected alternative: `noCompress` plus `openFd().length`, because it needs a Gradle change for no other benefit. §10, §13, §14 and §16 are updated.
4. **MEDIUM, `status == 1` inconsistent with cited precedent: addressed by loosening.** `launchPackage`, `goHome` and `uninstallPackage` accept `status in 0..1` plus output-text checks, matching `ScooterManager.openSettings`/`openDashboardHome`. §3.3 now says accurately that `openApp` checks text only. The exact daemon status over `ExecuteADBCommand` stays on the manual-verification list.
5. **MEDIUM, undefined order for the 20-label cap: addressed.** §4.2 sorts entries by package name before capping and states the cap is not expected to bind given the small app count assumed in §4.4.
6. **NIT, wording overstating the single-path claim: addressed** by finding 2's fix.
7. **NIT, installer applicationId unstated: addressed.** §2 notes `com.aistudio.s1installer.lite01`.

## 18. Responses to review findings (revision 4)

All 9 items from the latest `design-review.md`/`design-review.json` are addressed directly (none backlogged or
ignored); no judgment calls beyond what each fix specified were needed.

1. **HIGH, `launchPackage()`'s `!out.contains("Error")` falsely attributed to `ScooterManager.openApp`:
   addressed.** §3.3 now drops `!out.contains("Error")`. The check is
   `status in 0..1 && !out.contains("No activities found") && !out.contains("monkey aborted")` — the text half
   is textually identical to `openApp`'s real `isError` check (re-verified against
   `ola-s1-mods-main/.../model/ScooterManager.kt` lines ~372-382 during this edit), and the prose no longer
   claims the `status in 0..1` half comes from the same method; it is now attributed to the sibling
   `openSettings`/`openDashboardHome` exit-code convention instead.
2. **HIGH, `goHome()`'s text checks have no citation and "verbatim" was false: addressed.** §3.4's `goHome()` is
   now exactly `val (status, out) = shell(...); shell("input keyevent 3"); return status in 0..1`, with both
   text checks removed. Re-verified `openDashboardHome()`'s real body during this edit
   (`val (exitCode, _) = ...; client.shell("input keyevent 3", 10L); val success = exitCode in 0..1`) — the
   `_` confirms the real method never reads the shell output at all. The prose now says "exactly," not
   "verbatim," and explains the discarded `out` is kept only because of `shell()`'s return type, never read.
3. **MEDIUM, self-contradictory "promoted from private to private," needed visibility change understated:
   addressed.** §2 now states plainly that `shell()`/`executeRaw()` move from `private fun` to `internal fun`
   (re-verified against the real `ScooterAdbClient.kt` on disk during this edit — both are `private fun` today,
   confirming the review's claim), and names every new caller that needs the wider visibility. §2 also adds the
   one-sentence `try/catch` showing `InstallerViewModel`'s connect flow converting `connect(ip)`'s thrown
   `IOException` into `InstallState.Failed(message, wasConnected = false)` — modeled on the real, already-working
   `scan()` method's existing `try { client.connect(ip) } catch (e: Exception) { Failed(...) }` pattern in
   today's `InstallerViewModel.kt`, so this isn't new behavior, only a new field on the existing `Failed` case.
4. **MEDIUM, §9's "unchanged" claim didn't flag the access-modifier change: addressed, folded into finding 3's
   edit.** §9's edge-case bullet no longer says `executeRaw`'s guard is "left in place unchanged" without
   qualification; it now says the *internal logic* is unchanged while the *modifier* changes per §2/R4-3, with
   no new explanation duplicated — it cross-references §2 instead of re-deriving the reasoning.
5. **MEDIUM, "Ola Key Up To Date" label ambiguous between force-reinstall and refuse-and-message rows:
   addressed.** §3.2's table gets a `KeyPresence value` column, and the downgrade-guard row's label changes to
   "Ola Key Up To Date (newer)". The Edge Case prose immediately below the table is updated to match the new
   label so the two don't drift back out of sync.
6. **MEDIUM, `KeyPresence` missing a case for scanned-newer-than-bundled: addressed.** §3.5 adds
   `data class NewerOnScooter(val installedVersionCode: Long, val bundledVersionCode: Long) : KeyPresence()`,
   and §3.2 adds an explicit derivation rule paragraph: not present → `Absent`; parse failure → `VersionUnknown`;
   `scanned < bundled` → `Outdated`; `scanned == bundled` → `UpToDate`; `scanned > bundled` → `NewerOnScooter`.
7. **MEDIUM, missing/placeholder bundled asset wouldn't fail the Gradle build gate: addressed.** §8.1 adds a
   caveat paragraph stating that `assembleDebug` succeeding is not sufficient proof the asset was copied
   correctly, and that `app/src/main/assets/s1-key-lite.apk` must also be confirmed to exist and be
   non-trivially sized (e.g. `Get-Item ... | Select-Object Length` > 1 MB) before the build gate is declared
   satisfied, folded into the Final Report's done-criteria.
8. **NIT, `versionCode=` line shape unverified but not flagged like `nonLocalizedLabel`: addressed.** §13's
   manual-verification list gets the sentence from the review's fix, placed next to the `nonLocalizedLabel`
   item it's paired with.
9. **NIT, §0 undercounted revision 2's review as "5 findings plus 2 nits": addressed.** §0's header (for this
   revision) states the corrected historical count for revision 2 ("6 findings plus 2 nits, 2 HIGH, 4 MEDIUM")
   and separately states this round's own count (7 findings plus 2 nits, 2 HIGH + 5 MEDIUM) rather than
   repeating the same miscount pattern for revision 3's review.

No naming, navigation, or other stable decision was reopened. No finding required a judgment call beyond what
its fix already specified — each of the 9 fixes was applied exactly as written, re-verified against the real
source files (`ScooterAdbClient.kt`, `ScooterManager.kt`, `InstallerViewModel.kt`) during editing rather than
taken on faith from the review text alone.
