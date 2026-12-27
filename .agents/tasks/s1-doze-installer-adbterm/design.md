# Design: Doze self-whitelist, standalone installer, hidden ADB terminal

No design-review.json exists yet; this is the from-scratch design. All three features are designed as specified
in `requirements.md`, with every flagged open decision (D1-D5) resolved below with a one-line rationale each.

## 0. Overview

All three features ride the same one fact established in requirements section 2: the vendor daemon at
`127.0.0.1:50005` exposes a single generic shell-exec RPC, `wifican.WifiCanRpc/ExecuteADBCommand`, already reachable
from s1-key-lite through `GrpcWire.kt`'s hand-rolled HTTP/2 client (zero dependencies, pure Kotlin, JVM-testable).
Feature 1 (Doze whitelist) is a two-line addition that fires one more shell command through that same path at
startup. Feature 3 (ADB terminal) is a thin UI over that same path with no new transport. Feature 2 (the
`s1-installer` app) needs more than `ExecuteADBCommand` alone — it also needs a real ADB client, because the end
goal is `adb install`, not shell-via-daemon — so it additionally pulls in `dadb`, the same pure-Kotlin ADB library
S1Mods already proved works for this exact scooter. All three features are additive: no existing GATT/auth/CAN
code path changes. The implementation order mirrors the requirements doc: Feature 1, then Feature 2, then Feature 3.

## 1. Feature 1 — Doze/App Standby self-whitelist

### 1.1 Where the code lives (resolves D1)

**Decision: new file `bridge/GrpcLoopbackDozeWhitelist.kt`, not a method on `GrpcLoopbackCanSender`.**
Rationale: `CanSender`/`GrpcLoopbackCanSender` implement a per-session `open()/send()/close()` contract shaped for
CAN frames (`CanCommand`, `FrameResult`); the whitelist call is a one-shot fire-and-forget string command with no
session and no `CanCommand`, so forcing it into that interface would require stretching the interface's meaning
for one caller. A new top-level function keeps `bridge/*`'s CAN-frame abstraction untouched, which the requirements
doc explicitly calls out as a constraint (section 4, D1).

```kotlin
package com.example.s1keylite.bridge

import com.example.s1keylite.BuildConfig
import com.example.s1keylite.bridge.grpc.GrpcWire
import java.io.IOException

/**
 * Fire-and-forget `dumpsys deviceidle whitelist +<applicationId>` through the same
 * ExecuteADBCommand RPC GrpcLoopbackCanSender uses, so the app survives Doze/App Standby
 * without a manual `adb shell dumpsys deviceidle whitelist` step. Idempotent: whitelisting an
 * already-whitelisted package is a no-op (DeviceIdleController). Never throws; failures are
 * swallowed and returned as a boolean only for logging, matching GrpcLoopbackCanSender.open()'s
 * pattern of turning a connect IOException into a typed, non-throwing result.
 */
object DozeWhitelist {
  private const val CONNECT_TIMEOUT_MS = 2_000

  /** Returns true if the daemon reported RESP_SUCCESS/RESP_NONE-equivalent status 1, else false. */
  fun ensureWhitelisted(): Boolean =
    try {
      val (status, _) = GrpcWire.executeAdbCommand(
        "dumpsys deviceidle whitelist +${BuildConfig.APPLICATION_ID}",
        connectTimeoutMs = CONNECT_TIMEOUT_MS,
      )
      status == 1
    } catch (_: IOException) {
      false
    }
}
```

`BuildConfig.APPLICATION_ID` resolves to `com.aistudio.s1keylite.lite01` at compile time from
`app/build.gradle.kts`'s `applicationId` (requirements section 1); `buildFeatures { buildConfig = true }` is
already enabled in that file, so `BuildConfig` needs no new Gradle change. This also means the call self-corrects
if `applicationId` is ever changed, with no code edit required elsewhere.

### 1.2 Invocation point

**Called from `BleKeyService.onCreate()`**, once, right after `center = LiteCommandCenter.init(this)`, on the
service's own `Dispatchers.IO`-backed scope (`center.scope.launch { DozeWhitelist.ensureWhitelisted() }`), not on
the main thread (the call does a blocking socket connect/write/read). `BleKeyService.onCreate` is the single choke
point that already covers every real startup path per requirements F1.1: normal app launch (`MainActivity` binds
the same `LiteCommandCenter` singleton but does not create the service; the service is started by
`S1KeyLiteViewModel.onPair()`/first command — see note below), `BootCompletedReceiver` (`BOOT_COMPLETED` and
`MY_PACKAGE_REPLACED`, i.e. every reinstall), and any `START_STICKY` process restart by the OS. Since `onCreate`
runs exactly once per service instance regardless of which `onStartCommand` action triggered it, this is a single
call site, not three.

One gap: `MainActivity` alone (app opened, no command sent yet, service not yet started) does not trigger
`BleKeyService.onCreate`. Checking `MainActivity.kt` and `BootCompletedReceiver.kt` confirms the service is
otherwise always started at boot (`BootCompletedReceiver` calls `BleKeyService.startService(context)`
unconditionally), so in normal operation the service is already running (and `onCreate` has already fired) by the
time a user opens the app days later; the only miss is the narrow window of "fresh install, before first boot,
user opens the app but never pairs or sends a command before Doze would matter" — covered because
`S1KeyLiteViewModel` is constructed on every `MainActivity` launch and already calls
`LiteCommandCenter.init(app)`, but that does not start `BleKeyService`. To close this gap without changing
behavior on any normal, subsequent app open, `MainActivity.onCreate()` calls `BleKeyService.startService(this)`
only when `LiteCommandCenter` has not yet been initialized in this process:

```kotlin
if (!LiteCommandCenter.isInitialized()) {
  BleKeyService.startService(this)
}
```

`LiteCommandCenter.isInitialized()` is a small addition to `LiteCommandCenter.kt` (it does not exist today),
a one-line check against the object's existing `@Volatile private var instance: CommandCenter?` field:

```kotlin
fun isInitialized(): Boolean = instance != null
```

Because `LiteCommandCenter.init(...)` is only ever called from `MainActivity`/`S1KeyLiteViewModel`,
`BleKeyService.onCreate`, and the boot receiver's path into `BleKeyService.onCreate`, `instance` is non-null on
every `MainActivity.onCreate()` *except* the one real gap this fix targets: a fresh install (or fresh process)
where `MainActivity` is the very first entry point and `BleKeyService` has never run yet. On every other
`MainActivity.onCreate()` (recents-list reopen, configuration change, returning from background, or any launch
after boot has already started the service), `instance` is already set — by the boot receiver, by a prior
`BleKeyService` start, or by a prior `MainActivity.onCreate()` in the same process — so the guard is false and
`startService` is not called again, leaving `MainActivity`'s behavior on normal app opens exactly as it is today.
This limits the behavior change to the one real gap identified above and does not introduce "service always
running whenever the app is open" as a new general behavior.

### 1.3 Idempotency (resolves F1.2)

No local "already whitelisted" flag. `dumpsys deviceidle whitelist +pkg` is idempotent at the OS level: whitelisting
an already-whitelisted package is a no-op in `DeviceIdleController`, so calling it on every `onCreate` (including
every reinstall, where no local flag would have survived anyway) is both correct and the simplest implementation.
This directly resolves requirements F1.2/F1.4 with no extra state.

### 1.4 Failure handling (resolves F1.3)

| Condition | Recoverable? | What the caller gets | Logged? |
|---|---|---|---|
| Daemon unreachable (`IOException` on connect/transport) | Yes — retried automatically on next `onCreate` (reboot, reinstall, service restart) | `ensureWhitelisted()` returns `false`; no exception propagates | `Log.w` only, in both debug and release builds |
| Daemon responds with non-success status (`status != 1`) | Yes — same retry path | `false` | Same as above |
| Malformed/garbage response (`GrpcWire.decodeStatusResponse` defaults to `(0, "")`) | Yes | `false` (falls out of the `status == 1` check) | Same as above |
| `BuildConfig.APPLICATION_ID` missing at compile time | N/A — build-time only, not a runtime failure | Compile error, caught before shipping | N/A |

No in-process retry loop, no coroutine backoff: the call is fire-and-forget exactly once per `onCreate`, and the
natural retry path is the next process start (matches F1.3's "retrying on the next app process start is the
recovery path, not an in-process retry loop" exactly as specified). A failure never throws past `ensureWhitelisted()`
and never blocks `onCreate()` — the GATT server starts regardless of whitelist outcome, so a daemon outage degrades
Doze resistance only, not BLE command handling. Feature 1 never writes to UI state: all failures are `Log.w`-only
in both debug and release, fully decoupled from BLE error reporting. In particular, `DozeWhitelist` never calls
`center.updateBle(bleError = ...)` — that field is shared with real BLE connectivity error reporting elsewhere
(`MainActivity.kt`'s rendered error row, `BleKeyService.kt`'s own writes to it) and must never be overwritten by
this unrelated subsystem, in either build type.

### 1.5 Testability

`DozeWhitelist.ensureWhitelisted()` is pure Kotlin (no `android.*` import beyond `BuildConfig`, itself a generated
Kotlin object), so it is unit-testable on the JVM with a fake `GrpcWire.executeAdbCommand` the same way
`GrpcLoopbackCanSenderTest` already fakes the socket layer — inject a `socketFactory` lambda that returns a fake
socket wired to a canned response, or (simpler, matching `GrpcWireTest`'s existing style if one exists) test
`GrpcWire`'s encode/decode functions directly and treat `DozeWhitelist` itself as a thin integration point verified
by a Robolectric test that asserts `BleKeyService.onCreate()` calls it (e.g. a test double swapped in via a
constructor seam, **added only if the implementer finds `BleKeyService` already has a seam for this** — not a new
dependency-injection mechanism invented solely for this one call, since `BleKeyService.onCreate()` today
constructs its own dependencies directly). The OS-level idempotency claim (`dumpsys deviceidle whitelist` on an
already-listed package) is not unit-testable from this codebase and is asserted from `DeviceIdleController`'s
documented behavior, not verified on-device by this design.

## 2. Feature 2 — standalone installer app (`s1-installer`)

### 2.1 Project layout

New sibling Gradle module `d:\Ola s1 pro key\s1-installer`, independent of `s1-key-lite`'s build (confirmed
`s1-key-lite` has its own `gradlew.bat`/wrapper, so this is a separate standalone Gradle project, not a module
added to an existing multi-project build):

```
s1-installer/
  gradle/wrapper/...                     (own Gradle wrapper, copied from s1-key-lite's)
  gradle/libs.versions.toml              (own catalog; superset of s1-key-lite's plus dadb)
  settings.gradle.kts                    rootProject.name = "S1 Installer"; include(":app")
  build.gradle.kts                       (empty top-level, matching s1-key-lite's convention)
  app/
    build.gradle.kts                     applicationId = "com.aistudio.s1installer.lite01"
    src/main/
      AndroidManifest.xml
      java/com/example/s1installer/
        MainActivity.kt                  single Compose screen, state machine below
        InstallerViewModel.kt            AndroidViewModel, owns the flow below
        grpc/
          GrpcWire.kt                    byte-for-byte copy of s1-key-lite's bridge/grpc/GrpcWire.kt, anti-drift comment at top (2.2)
        adb/
          AdbKeyStore.kt                 wraps dadb's AdbKeyPair.generate/read in filesDir, mirrors S1Mods's AdbManager.getOrCreateAdbKeyPair
          ScooterAdbClient.kt            connect/push/shell/unlockAdb/install, modeled on S1GrpcClient+AdbManager but trimmed to only what F2.2 needs
        discovery/
          ScooterDiscovery.kt            IPv4 subnet sweep only (see 2.3)
        model/
          InstallState.kt                sealed class for the UI state machine (2.5)
      res/... (minimal: app icon, strings, one theme — no S1Mods branding/theme copied, per F2.3)
```

`applicationId = "com.aistudio.s1installer.lite01"` is chosen to sit in the same reverse-DNS namespace as
`com.aistudio.s1keylite.lite01` (the verified real id from requirements section 1) for consistency, while being
visibly distinct so it is never confused with the app it installs.

### 2.2 Dependency choice for the gRPC call (resolves D2)

**Decision: (a) — copy `GrpcWire.kt`'s hand-rolled HTTP/2 framing verbatim into the new module, zero new gRPC
dependency.** Rationale: `s1-installer` only ever calls `ExecuteADBCommand` with plain string commands exactly like
`GrpcLoopbackCanSender` does; there is no second RPC shape and no streaming need that would justify generated
stubs, so pulling in `io.grpc:grpc-okhttp` (a multi-megabyte dependency with a protoc build step) buys type safety
for a single method signature `(String) -> (Int, String)` that is already fully expressed by `GrpcWire`'s two public
functions. This also means `s1-installer` inherits `GrpcWire`'s existing JVM-testability (pure Kotlin, no
`android.*` import) with no adaptation. The code is duplicated rather than shared via a library module because a
shared module would need its own Gradle wrapper wiring across two otherwise-independent standalone projects, which
adds coupling the "never depends on a third party app again" goal does not ask for; the copy's anti-drift mechanism
is a comment, verbatim, at the top of `s1-installer/app/src/main/java/com/example/s1installer/grpc/GrpcWire.kt`:

```kotlin
// Hand-kept copy of s1-key-lite/app/src/main/java/com/example/s1keylite/bridge/grpc/GrpcWire.kt — update both files together if the wire format changes.
```

— the same mechanism `esp32-key-remote` and `s1-key-lite` already use to keep independently-maintained,
protocol-matching constants (opcodes, sizes) in their respective `config.h`/`Protocol.kt` in sync without a shared
module.

### 2.3 ADB-injection flow (replicates S1Mods, trimmed to F2.2's scope)

**Decision: reuse `dadb` (resolves D2b)**, the same MIT-licensed pure-Kotlin ADB client S1Mods uses
(`dev.mobile:dadb`, version `1.2.10` confirmed in `ola-s1-mods-main/android/gradle/libs.versions.toml`). Rationale:
hand-rolling the ADB auth handshake (RSA-2048 challenge-response, `CNXN`/`AUTH`/`OPEN` framing) to avoid one more
dependency would be substantial, security-sensitive, untested new code for a mechanism `dadb` already implements
and that S1Mods already proved works against this exact scooter's `adbd`. This is the one new Gradle dependency in
the whole task (`implementation("dev.mobile:dadb:1.2.10")` in `s1-installer/app/build.gradle.kts`), confirmed
acceptable because `s1-installer` is a brand-new module with no "zero dependencies" convention to preserve (that
convention belongs to `s1-key-lite`, per its own `design.md`'s Technology stack table, and is not violated here:
`s1-key-lite` itself gains no new dependency).

**Decision: IPv4 subnet sweep only for discovery, with retry and no manual override**, not the full
multicast-ping/`ip neigh`/sweep cascade `NetworkScanner.scanForScooter` implements, and no manual IP-entry field.
Rationale: F2.3 says carry over only what's needed; a minimal sweep of the phone's current Wi-Fi subnet
(`testPort(ip, 50005, null, 350)` equivalent, parallel `async` probes over `2..254`) covers the one scenario this
app exists for (phone hotspot, scooter joins it, subnet is always the phone's own `/24`), without porting IPv6
multicast/`ip neigh` code that exists in S1Mods mainly for its broader "any Wi-Fi network" use case. A free-text
manual IP-entry fallback was considered but is deliberately **not** included: F2.2 says "replicate only" the
listed mechanism, a manual IP field is not part of that list, and it would introduce a new user-facing input with
its own validation rule (format checking, error states) for a minimal installer that does not need it — subnet
sweep plus retry is sufficient. A failed sweep can only be retried (re-run the sweep from the `Failed` state's
"Retry" action, section 2.5), not manually overridden with a typed IP, in this minimal version.
`ScooterDiscovery.sweep(subnetPrefix: String): String?` returns the first IP where port 50005 answers, run via
`withContext(Dispatchers.IO)` with the same 350 ms per-candidate timeout S1Mods uses (proven workable on this
network path).

**The flow, concretely** (`ScooterAdbClient`, modeled 1:1 on `S1GrpcClient.unlockAdb()` + `AdbManager`, requirements
section 3):

1. `connect(ip)`: open a plaintext socket to `ip:50005` via the copied `GrpcWire`; sanity-check with
   `executeAdbCommand("id -u")`, same as `S1GrpcClient.connect()`.
2. `getOrCreateAdbKeyPair()`: `dadb`'s `AdbKeyPair.generate/read` into `context.filesDir/adb/{adbkey,adbkey.pub}`,
   identical to `AdbManager.getOrCreateAdbKeyPair()`.
3. `unlockAdb(pubKeyContent)`, over `ExecuteADBCommand` calls, exactly reproducing `S1GrpcClient.unlockAdb()`:
   a. base64-chunk-push the public key text to `/data/local/tmp/adb_keys_mine` (chunk size 50 000 chars, `>` on
      first chunk then `>>`, exactly as `S1GrpcClient.push()`), `chmod 644`.
   b. `setprop persist.ola.security.scootermode serv`.
   c. push the same bind-mount shell script byte-for-byte (the `if -f adbkeymoveos3_pub_prod ... elif adb_keys ...
      else ...` / `mount --bind /data/local/tmp/adb_keys_mine "$T"` script from requirements section 3), `chmod 755`,
      run it, and check the returned message contains `"bound"`.
   d. All shell invocations with spaces/quotes go through the same `sh -c echo${IFS}<b64>|base64${IFS}-d|sh`
      wrap S1Mods's `shell()` uses, reproduced verbatim in `ScooterAdbClient.shell()`.
4. `Dadb.create(ip, 5555, keyPair)`: open the real ADB connection now that the key is authorized in RAM.
5. `dadb.install(apkFile)`: standard `dadb` streaming install, equivalent to `adb install -r` (dadb's `install()`
   always does a replace-install; no separate `-r` flag needed in this library's API).

No `screenshot`, `pull`, `push` (other than the two injection pushes above), permission-granting, or
setup-wizard-for-other-apps code is carried over, per F2.3.

### 2.4 Sourcing the `s1-key-lite` APK (resolves D3)

**Decision: (b) — user-picked file via Storage Access Framework (`ACTION_OPEN_DOCUMENT`, MIME type
`application/vnd.android.package-archive`).** Rationale, matching the requirements doc's own recommendation: this
is the only option with zero build-time coupling between the two independent Gradle projects, works with any
`s1-key-lite` APK version (debug or release) without rebuilding `s1-installer`, and needs no hosting
infrastructure. The cost (one extra tap, user must already have the APK on the phone) is acceptable because
getting the APK onto the phone — built locally, transferred via USB/file-share, or downloaded from wherever the
owner publishes it — is already a step the owner performs today when building the project; this app's job is only
to remove the S1Mods dependency for the *scooter-side* install mechanism, not to also solve APK distribution.
**Precondition, stated explicitly:** `s1-installer` assumes the `s1-key-lite` APK file is already present
somewhere accessible to the Android document picker (e.g. copied via USB, a file-sync app, or a browser download)
before this app is opened; getting the APK file onto the phone in the first place is not a feature this app
implements.
`MainActivity` opens the picker via
`rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument())`, takes a persistable read permission
(`contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)`) so the same picked APK
survives a process death mid-flow, and copies the content:// stream to a temp file in `context.cacheDir` because
`dadb.install()` needs a `File`, not a `Uri`/stream. Option (a) (bundled asset) is left as a documented fast-follow
in this file (section 2.6) rather than built now, because it would require a build-time copy step between two
independently-versioned projects that does not exist yet and is out of scope for "minimal version of this
mechanism" (F2.1-F2.3's own framing).

### 2.5 Minimal UI flow

Single `MainActivity` Composable, state-machine driven (`InstallState` sealed class), no multi-screen navigation
library (matches `s1-key-lite`'s own single-`MainActivity`-Composable convention):

```kotlin
sealed class InstallState {
  data object Idle : InstallState()                              // "Pick the S1 Key Lite APK" + "Turn on your phone's hotspot"
  data class ApkPicked(val apk: File) : InstallState()            // "Scooter should join your hotspot now" + Scan button
  data object Scanning : InstallState()                           // spinner, "Looking for the scooter..."
  data class Connected(val ip: String, val apk: File) : InstallState()  // "Found at <ip>" + Install button
  data object UnlockingAdb : InstallState()                       // "Authorizing ADB (in-memory)..."
  data object Installing : InstallState()                         // "Installing s1-key-lite..."
  data object Success : InstallState()                            // "Installed. You can close this app."
  data class Failed(val reason: String, val retryable: Boolean) : InstallState() // message + Retry button
}
```

Linear flow with one branch point: `Idle` → pick file → `ApkPicked` → tap "Scan for scooter" → `Scanning` →
(found) `Connected` / (not found after the sweep) `Failed("Scooter not found on this hotspot", retryable = true)`
→ tap "Install" → `UnlockingAdb` → (unlock fails) `Failed(..., retryable = true)` → `Installing` → (dadb install
throws) `Failed(..., retryable = true)` → `Success`. Every `Failed` state offers "Retry" (re-runs from `Scanning`,
since the ADB key/bind-mount is cheap to redo and the subnet sweep is the thing most likely to have been transient)
and "Pick a different APK" (back to `Idle`). No background service, no notification: this is a foreground-only,
one-shot tool the user watches to completion, unlike `s1-key-lite`'s persistent BLE server.

### 2.6 Fast-follow note (not built now)

If single-tap installs become important enough to accept the coupling cost, option (a) (bundled asset APK) can be
added later as a second entry point (`Idle` gains a "Use bundled version" button alongside "Pick a file") without
removing the SAF picker, via a Gradle task in `s1-key-lite` that copies `assembleRelease`'s output into
`s1-installer/app/src/main/assets/` before `s1-installer` builds — deferred because it requires the two previously
independent projects to agree on a build order, which is a bigger decision than this task's scope.

## 3. Feature 3 — hidden ADB terminal in s1-key-lite

### 3.1 Entry point (resolves part of D4)

**Decision: long-press on the "S1 Key Lite" title text in the `CenterAlignedTopAppBar`** (`MainActivity.kt`'s
`topBar`). Rationale: of the two candidates the requirements doc raises (Bluetooth/Pair button vs. the app bar
title), the Pair button already has a primary tap action (`viewModel.onPair()` or the Bluetooth-enable intent), and
overloading a long-press onto a button whose tap action is itself safety-relevant (opening the pairing window) risks
an accidental trigger during a real pairing attempt. The title text has no existing gesture at all, so a long-press
there cannot collide with or be mistaken for another feature, and "long-press the title" is a common enough
hidden-menu convention that it needs no visible hint. Implementation: wrap the existing `Text("S1 Key Lite", ...)`
in the `topBar`'s title lambda with
`Modifier.combinedClickable(onClick = {}, onLongClick = { showAdbTerminalPasswordPrompt = true })` (Compose
Foundation's `combinedClickable`, already transitively available via `androidx.compose.foundation` which
`s1-key-lite` already depends on through Compose Material3 — no new dependency).

### 3.2 Password gate (resolves part of D4, and F3.2)

**Decision: SHA-256 hash of a fixed password string, compared via `MessageDigest`, stored as the hash constant
only.** Placeholder value `"s1admin"` (hash computed at build time and pasted in as a `ByteArray`/hex string
constant; the owner replaces the source password before their own build if they want a different one — this is a
source-level constant by design, matching F3.2's explicitly stated bar of personal-project-grade, not real auth).

```kotlin
package com.example.s1keylite.auth

object AdminGate {
  // SHA-256("s1admin") as lowercase hex. Replace PASSWORD_HASH_HEX with your own password's hash to change it.
  private const val PASSWORD_HASH_HEX = "4205e8fcaada4c2f29ad92da66dc2b1966ae9084100c7aa34852f6cd19fba301"
  fun check(input: String): Boolean = hex(sha256(input)) == PASSWORD_HASH_HEX
  private fun sha256(s: String): ByteArray = java.security.MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
  private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
```

`PASSWORD_HASH_HEX` is a hex **string** constant (`String`, not `ByteArray`) — the whole comparison stays in the
hex-string domain: `check()` hashes the input, hex-encodes the digest, and compares that string directly against
`PASSWORD_HASH_HEX`. There is only one `hex()` overload (`ByteArray -> String`), so there is no ambiguity about
which overload resolves. (The hash above is the already-verified SHA-256 digest of the literal string `"s1admin"`,
reused verbatim from a prior round, not recomputed here.) The implementer may replace `PASSWORD_HASH_HEX` with the
SHA-256 hex digest of a different chosen password string; this design fixes the mechanism and ships a concrete
working placeholder value, consistent with the requirements doc's framing that the real password is the owner's
to set. Tradeoffs made explicit: this is
trivially recoverable by decompiling the APK (no obfuscation beyond R8's existing `isMinifyEnabled = true` default,
which does not meaningfully protect a hardcoded string), has no lockout/rate-limit (a local brute force against a
`MessageDigest.isEqual`-style constant-time-ish comparison is irrelevant on-device since there's no remote attacker
model here — this is a screen-lock-style deterrent against someone picking up the unlocked head unit, not a
security boundary against a determined attacker with APK access), and is not tied to the BLE HMAC key material at
all (no shared code with `auth/KeyVault.kt`/`KeyAuthEngine.kt`, so a compromise of one cannot affect the other).
UI: a `Dialog` with a single password `OutlinedTextField` (`visualTransformation = PasswordVisualTransformation()`)
and a "Unlock" button; wrong password shows an inline error text and clears the field, no attempt counter.

**Placeholder-password build guard.** Because this gate sits in front of an unrestricted `ExecuteADBCommand` shell,
`AdminGate` logs a one-line warning on every `check()` call — `Log.w("AdminGate", "still using the placeholder
s1admin password hash; replace PASSWORD_HASH_HEX before real use")` — whenever `PASSWORD_HASH_HEX` still equals the
hash of the literal placeholder string `"s1admin"`. A `Log.w`-every-call fallback is used rather than a hard
`check()`/init-block failure, so development is never blocked before the owner has chosen their own password. This
is a reminder mechanism only, not real security, consistent with requirements.md's accepted personal-project-grade
security tradeoff for this feature — it does not change `check()`'s return value or add any lockout.

### 3.3 Command execution path (F3.3)

Reuses `GrpcWire.executeAdbCommand` directly — **no new transport, no scope-down**. A new small
`ui/AdbTerminalViewModel.kt` (or a plain holder class constructed by `MainActivity`, consistent with how
`S1KeyLiteViewModel` already owns `LiteCommandCenter`) exposes:

```kotlin
suspend fun runCommand(raw: String): AdbLogEntry {
  val wrapped = wrapIfNeeded(raw)         // base64+sh -c wrap if raw contains a space or a quote char
  val timestamp = System.currentTimeMillis()
  return try {
    val (status, message) = withContext(Dispatchers.IO) { GrpcWire.executeAdbCommand(wrapped) }
    AdbLogEntry(timestamp, raw, message, success = status == 1)   // D5: strict convention, see 3.4
  } catch (e: IOException) {
    AdbLogEntry(timestamp, raw, "gRPC daemon unreachable: ${e.message}", success = false)
  }
}

private fun wrapIfNeeded(cmd: String): String =
  if (cmd.any { it == ' ' || it == '"' || it == '\'' }) {
    val b64 = Base64.encodeToString(cmd.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    "sh -c echo\${IFS}$b64|base64\${IFS}-d|sh"
  } else cmd
```

This is the same wrap `S1GrpcClient.shell()` uses (requirements section 3), reproduced here rather than imported
since it is four lines and importing cross-app code from `s1-installer` or `ola-s1-mods-main` into `s1-key-lite`
would create an unwanted dependency between otherwise-independent apps. Every command the user types is run exactly
as typed (wrapped only when it contains a space or quote); there is no command whitelist/blacklist, matching F3.3's
explicit "no scope-down required" conclusion. This call runs on `Dispatchers.IO` via the terminal's own
`viewModelScope`/holder scope, independent of `CommandCenter`'s `runLock` — ADB terminal commands and CAN
unlock/lock/boot commands can interleave freely since they're unrelated RPCs on (in practice) the same daemon but
different socket connections, same as `GrpcLoopbackCanSender` already opens one socket per CAN send without any
shared lock today.

### 3.4 Status convention (resolves D5)

**Decision: strict `status == 1`.** Rationale: this terminal is for diagnosing and driving the scooter directly, not
for interpreting ambiguous shell exit codes the way `S1Mods`'s own lenient `status in 0..1` convention does for its
broader command surface (`dumpsys`, `pm list`, etc. where "exit 1" can be benign). Logging the literal numeric
status alongside the success/fail flag (next section) means a user who hits a `status == 0`/`"RESP_NONE"` edge case
sees the raw number and is not misled by a lenient flag claiming success; strict is the safer default for a
terminal whose whole point is accurate command feedback, and the raw status is never hidden from the log either way.

### 3.5 Logging format and storage (F3.4)

```kotlin
data class AdbLogEntry(
  val timestampMs: Long,
  val command: String,
  val resultText: String,
  val success: Boolean,
)
```

Held in `MutableStateFlow<List<AdbLogEntry>>(emptyList())` inside the terminal's holder class, appended to (never
mutated/removed except by an explicit "Clear" action), consistent with `CommandCenter`'s existing `StateFlow`
pattern (`LiteCommandCenter.kt`). Session-only: cleared when the process dies, same lifetime as
`CommandCenter._state` itself; no persistence to disk beyond the explicit export action, so the log cannot grow
`SharedPreferences`/a database across app restarts without the user choosing to export it, keeping this feature's
footprint minimal and matching F3.4's "in memory ... for the session" requirement exactly.

### 3.6 Export mechanism (F3.5)

**Decision: `ACTION_CREATE_DOCUMENT` (Storage Access Framework), not `MediaStore`/`Downloads` direct insert.**
Rationale: `s1-key-lite` targets API 29 (`app/build.gradle.kts`), where scoped storage is already in effect for
non-legacy apps, and `ACTION_CREATE_DOCUMENT` needs no storage permission at all (unlike a direct `MediaStore.Downloads`
insert, which is simpler code but still benefits less here since SAF already lets the user pick exactly where the
file goes, useful on a head unit where "Downloads" may not be where the owner wants to retrieve it from, e.g. via a
USB-attached file manager). Flow: a "Export log" button launches
`rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain"))` with a suggested filename
`"s1-adb-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"`, matching the human-readable
in-file timestamp format below rather than a raw epoch millisecond number; on the returned `Uri`,
`contentResolver.openOutputStream(uri)`
writes the full log, one entry per block:

```
2024-01-15 14:32:07  SUCCESS  id -u
  -> 0

2024-01-15 14:32:19  FAILED   rm -rf /nonexistent
  -> rm: can't remove '/nonexistent': No such file or directory
```

(timestamp formatted with `SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)` from the stored `timestampMs`,
`SUCCESS`/`FAILED` from `success`, raw `command` and `resultText` below). All entries, all fields, every time (no
filtering), per F3.5. Write failure (e.g. user cancels the picker, returned `Uri` is null, or `openOutputStream`
throws) shows a `Toast`/inline error and leaves the in-memory log untouched — export is read-only with respect to
the log itself, so a failed export can simply be retried.

### 3.7 Edge cases

- **Long-press while the GATT server is mid pairing-window**: unrelated code paths (the title long-press gesture
  and `AuthGate`/`BleGattServerManager` share no state), so opening the terminal cannot interfere with an in-progress
  pairing ceremony. The terminal dialog is a Compose overlay on `MainActivity`; it does not stop or pause
  `BleKeyService`.
- **Terminal open, command running, user backgrounds the app**: the holder class's coroutine scope is tied to the
  `ViewModel`/Activity lifecycle like `S1KeyLiteViewModel`'s existing pattern; an in-flight command is allowed to
  finish (the socket call itself is a bounded, synchronous-style call with its own connect timeout) and its result
  is appended to the log if the ViewModel is still alive, or dropped silently if the process was killed — no
  guarantee of delivery for a backgrounded in-flight command, consistent with this being a diagnostic tool, not a
  reliability-critical path.
- **Empty command string**: the "Run" button is disabled when the input field is blank (`command.isBlank()`),
  mirroring `ShellScreen.kt`'s `commandInput.isNotBlank()` guard; no RPC is attempted.
- **Very long output**: `resultText` is stored and displayed as-is with no truncation (the daemon's own response
  size is not expected to be large for typical diagnostic commands); the log list itself has no capacity cap for
  this task's scope, since a long terminal session on a personal project is not expected to exhaust memory before
  the user clears or exports it.

### 3.8 Testability

`AdbTerminalViewModel`'s `wrapIfNeeded` and the log-entry construction logic are pure functions, unit-testable the
same way `GrpcWireTest`-style tests already verify encode/decode; `AdminGate.check()` is pure and trivially
unit-tested with the known placeholder password. The export file-writing path and the long-press gesture itself
are Compose/`android.*`-touching and are left to a Robolectric or manual on-device test, consistent with how
`MainActivity.kt`'s other UI behavior in this codebase is tested today (no Espresso/instrumented test convention
established for UI gestures in this project beyond what's already there).

## 4. Summary of decisions (D1-D5)

| # | Decision | One-line rationale |
|---|---|---|
| D1 | New file `bridge/GrpcLoopbackDozeWhitelist.kt` (object `DozeWhitelist`), not a `CanSender` method | Keeps the CAN-frame-shaped `CanSender` interface unstretched; whitelist is one-shot, not per-session |
| D2 | Copy `GrpcWire.kt`'s hand-rolled framing into `s1-installer`, no `io.grpc` dependency | Only one RPC shape is ever called; a full gRPC stack is unjustified weight for `(String) -> (Int, String)` |
| D2b | Use `dadb` 1.2.10 in `s1-installer` | Avoids hand-rolling the ADB auth handshake; already proven against this scooter by S1Mods |
| D3 | APK sourced via SAF file picker (`ACTION_OPEN_DOCUMENT`), not bundled asset | Zero build coupling between the two independently-versioned Gradle projects; works with any APK version |
| D4 (entry gesture) | Long-press the app bar title text | No existing gesture there to collide with; the Pair button's tap action is safety-relevant and shouldn't double as a gesture target |
| D4 (password) | Placeholder `"s1admin"`, SHA-256 hash stored as a source constant | Matches F3.2's explicit bar exactly; owner replaces the hash before their own build |
| D5 | Strict `status == 1` success convention in the ADB terminal's log | Terminal is for direct diagnosis; a lenient convention would mask ambiguous failures the user is specifically trying to see |

## 5. Files touched, by feature

**Feature 1**: new `s1-key-lite/app/src/main/java/com/example/s1keylite/bridge/GrpcLoopbackDozeWhitelist.kt`;
modify `BleKeyService.kt` (`onCreate`, add the call), `LiteCommandCenter.kt` (add `isInitialized()`), and
`MainActivity.kt` (`onCreate`, add the guarded `BleKeyService.startService(this)` call from section 1.2). No
changes to `GrpcWire.kt`, `GrpcLoopbackCanSender.kt`, or any `auth/*`/`ble/*` pairing code.

**Feature 2**: entirely new module `d:\Ola s1 pro key\s1-installer\` as laid out in section 2.1. No changes to
`s1-key-lite` or `ola-s1-mods-main`.

**Feature 3**: new `s1-key-lite/app/src/main/java/com/example/s1keylite/auth/AdminGate.kt`; new
`s1-key-lite/app/src/main/java/com/example/s1keylite/ui/AdbTerminalViewModel.kt` (or equivalent holder); new
Composable(s) added to `MainActivity.kt` (password dialog + terminal screen, reachable only via the long-press
gesture, not a new `Activity`/navigation destination); no changes to `GrpcWire.kt`, `GrpcLoopbackCanSender.kt`, or
`auth/KeyVault.kt`/`KeyAuthEngine.kt`.

## 6. Out of scope (carried over from requirements, unchanged)

- `esp32-key-remote/` and the BLE HMAC pairing/GATT code (`BleGattServerManager.kt`'s characteristic logic,
  `AuthGate`, `KeyAuthEngine`, `KeyVault`) are untouched by all three features.
- No automated test suite is added beyond what each project's existing convention already does (Robolectric/JUnit
  where already present); this design does not introduce a new testing framework or CI step.
- `s1-installer` does not replicate S1Mods's screenshot, shell terminal, push/pull, or other-mod-app setup wizard
  features (F2.3).

## 7. Design review responses

This section maps each of the 8 requested fixes (per the step prompt's authoritative numbered list, not
`design-review.json`'s finding ids, which number one differently) to exactly what changed in this revision.
Decisions D1, D2, D2b (core choice), D3 (core choice), D4, and D5 were not reopened; all 8 changes below are
confined to implementation detail around those already-resolved decisions.

1. **[HIGH] `AdminGate.check()` broken double-`hex()` overload — fixed.** Section 3.2's snippet is replaced with
   the single consistent version using `PASSWORD_HASH_HEX: String` (a `private const val`, not a `ByteArray`) and
   one `hex(bytes: ByteArray): String` overload. `check()` now reads `hex(sha256(input)) == PASSWORD_HASH_HEX`,
   with the prose stating plainly that `PASSWORD_HASH_HEX` is a hex string constant. The placeholder hash value is
   reused verbatim as given (SHA-256 of `"s1admin"`), not recomputed.

2. **[HIGH] APK-sourcing precondition — added.** Section 2.4 now states explicitly, verbatim, that `s1-installer`
   assumes the `s1-key-lite` APK is already present somewhere accessible to the document picker before the app is
   opened, and that getting the APK onto the phone is not a feature this app implements.

3. **[MEDIUM] `MainActivity.onCreate()` service-start scope — narrowed.** Section 1.2 no longer calls
   `BleKeyService.startService(this)` unconditionally. It is now gated on a new `LiteCommandCenter.isInitialized()`
   check (added to `LiteCommandCenter.kt`, a one-line `instance != null` query), so the start only fires on the one
   real gap (fresh install/process, before anything else has initialized `LiteCommandCenter`). The design states
   explicitly that this leaves `MainActivity`'s behavior unchanged on every normal subsequent app open, since
   `instance` is already non-null by then (set by the boot receiver, a prior `BleKeyService` start, or a prior
   `MainActivity.onCreate()` in the same process).

4. **[MEDIUM] Manual IP-entry fallback field — removed.** Section 2.3 no longer proposes a free-text manual IP
   field. The discovery decision is now "IPv4 subnet sweep only, with retry and no manual override," with prose
   stating a failed sweep can only be retried (via the existing `Failed` state's Retry action), not manually
   overridden with a typed IP, in this minimal version. No `InstallState.Failed` case was ever added specifically
   for a manual-IP path, so no sealed-class change was needed beyond the prose correction.

5. **[MEDIUM] Placeholder-password build-time guard — added.** Section 3.2 adds a one-paragraph "Placeholder-password
   build guard": `AdminGate.check()` logs a `Log.w` warning on every call while `PASSWORD_HASH_HEX` still equals the
   hash of the literal placeholder `"s1admin"`. A log-every-call fallback was chosen over a hard
   init-block/`check()` failure specifically so development is never blocked before the owner picks a real
   password, per the fix instruction's stated contingency. Stated explicitly as a reminder mechanism only, not
   real security, consistent with requirements.md's accepted personal-project-grade tradeoff.

6. **[MEDIUM] `BuildConfig.DEBUG`-gated `bleError` write — removed.** Section 1.4's failure table no longer
   mentions writing to `center.updateBle(bleError = ...)` under any build type; the "Logged?" column now reads
   "`Log.w` only, in both debug and release builds" for every failure row. Added prose states plainly that
   Feature 1 never writes to UI state and is fully decoupled from BLE error reporting in both build types, not
   just release.

7. **[NIT] Export filename — changed to a human-readable timestamp.** Section 3.6's suggested filename is now
   `"s1-adb-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"`, matching the in-file log
   entry timestamp format instead of a raw epoch millisecond number.

8. **[NIT] Anti-drift comment for the copied `GrpcWire.kt` — specified verbatim.** Sections 2.1 and 2.2 now state
   the exact comment text to place at the top of `s1-installer`'s copy:
   `// Hand-kept copy of s1-key-lite/app/src/main/java/com/example/s1keylite/bridge/grpc/GrpcWire.kt — update both files together if the wire format changes.`

No judgment calls outside the above were required; each fix was applied as specified in the step prompt, using the
exact code/text given where provided (fixes 1, 7, 8) and the smallest change consistent with existing design intent
where a implementation detail was left to be filled in (fixes 2-6).
