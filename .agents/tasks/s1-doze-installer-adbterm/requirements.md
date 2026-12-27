# Requirements: Doze self-whitelist, standalone installer, hidden ADB terminal

Mode: requirements only, no code changes. Files read in full before writing this: `GrpcLoopbackCanSender.kt`,
`GrpcWire.kt`, `.agents/tasks/ble-auth/design.md`, `.agents/tasks/ble-latency/plan.md`, `esp32-key-remote/README.md`,
`BleGattServerManager.kt`, `BleKeyService.kt`, `app/build.gradle.kts`, `ola-s1-mods-main/.../grpc/S1GrpcClient.kt`,
`ola-s1-mods-main/.../grpc/ProtoUtils.kt`, `ola-s1-pro-gen1-reference/proto/wifican.proto`,
`ola-s1-mods-main/.../adb/AdbManager.kt` (grep), `ola-s1-mods-main/.../model/ScooterManager.kt` (setup flow),
`ola-s1-mods-main/.../discovery/NetworkScanner.kt` (grep), `ola-s1-mods-main/.../ui/screens/ShellScreen.kt`,
`MainActivity.kt`, `LiteCommandCenter.kt`, `settings.gradle.kts`, and the existing `com.example.s1keylite` package
listing. Not read/not in scope: `esp32-key-remote` source beyond the README, `auth/KeyAuthEngine.kt`,
`auth/KeyVault.kt` internals (only referenced, not changed).

## 1. Verified applicationId

`app/build.gradle.kts` line 10: `applicationId = "com.aistudio.s1keylite.lite01"`.

This is **not** `com.aistudio.s1blekey.x7m4qp` (the id from user memory in the task brief). The brief's id is
stale or from a different build; the real id must be read from this file at whitelist-call time, not hardcoded
from memory. `namespace = "com.example.s1keylite"` (line 7) is the Kotlin package namespace, not the
applicationId, and must not be confused with it.

## 2. The gRPC daemon's actual exposed RPCs (with citations)

Service `wifican.WifiCanRpc` on `127.0.0.1:50005`, decoded from the on-device diagnostics server's embedded
`FileDescriptorProto` (`ola-s1-pro-gen1-reference/proto/wifican.proto`, header comment lines 1-6: "Extracted
from `/vendor/bin/diagnostics_server` on a Gen 1 head unit... the authoritative definition, not a guess").
42 RPCs total; the two relevant to this task:

- `rpc ExecuteADBCommand (Command) returns (Response)` (`wifican.proto` line ~234). `Command { string cmd_msg = 1; }`,
  `Response { RespStatus status = 1; string status_msg = 2; }`, `RespStatus { RESP_NONE=0, RESP_SUCCESS=1, RESP_FAIL=2; }`.
  This **is a generic shell-exec RPC**: it is not scoped to CAN frames or any whitelist at the proto level. s1-key-lite's
  own `GrpcLoopbackCanSender.kt` (lines 1-5, class doc) already uses it to run `/vendor/bin/cansend <iface> <id>#<hex>`,
  i.e. an arbitrary shell command string, and gets back `(status, message)` via `GrpcWire.decodeStatusResponse`
  (`GrpcWire.kt` lines 61-96). `GrpcWire.kt`'s own doc comment (lines 14-18) states the wire format is exactly
  field-1-string-request / field-1-varint-status+field-2-string response for this one RPC.
  Independent confirmation that arbitrary commands work in practice: `ola-s1-mods-main`'s `S1GrpcClient.executeRaw()`
  (`S1GrpcClient.kt` lines 90-92) calls the same RPC with any string, and its `ShellScreen.kt` (lines 44-51) runs
  interactive commands including `dumpsys battery`, `pm list packages -3`, `getprop ...`, `df -h /data` through it with
  no special-casing — i.e. the real daemon on real hardware executes arbitrary shell, not just `cansend`.
  `S1GrpcClient.shell()` (lines 132-137) additionally base64-wraps the command through `sh -c` for commands containing
  spaces/quotes, because (per its own comment) the daemon's plain invocation splits on whitespace oddly; this detail
  matters for any command with arguments that contain spaces.
- `rpc GetSwVersion (google.protobuf.Empty) returns (Response)`: already used in `S1GrpcClient.getSwVersion()` and
  mirrored in the brief's reference to `GrpcLoopbackCanSender.kt`'s sibling file layout; not otherwise relevant here.

No RPC in the 42-method service is scoped to "whitelist an app" or "run privileged settings command" specifically —
there is no narrower RPC than `ExecuteADBCommand`. Everything the daemon can do for tasks 1 and 3 goes through that
one RPC as a shell command string. **Conclusion: the daemon does expose a generic exec RPC** (contrary to the
brief's caution to "not assume" one exists); it is `ExecuteADBCommand`, already wired into s1-key-lite via
`GrpcLoopbackCanSender` / `GrpcWire`, just currently restricted by `CanCommand.isSendable()` to CAN-frame use. There
is no proto-level privilege separation: whatever shell user the diagnostics server runs as (observed in S1Mods as
accepting `id -u`, `dumpsys`, `pm list packages -3`, i.e. elevated beyond a normal app UID) is what any command sent
through this RPC runs as. This is why no `su` is needed on the Android side for `dumpsys deviceidle whitelist`
either: the privilege comes from the daemon process, not from the caller.

## 3. S1Mods ADB-injection mechanism (summarized, with citations)

Source: `ola-s1-mods-main/android/app/src/main/java/com/asjohn720/s1mods/grpc/S1GrpcClient.kt`,
`ProtoUtils.kt`, `adb/AdbManager.kt`, `model/ScooterManager.kt` (`runFullSetup`, steps 1-3).

1. **Connectivity**: phone turns on its Wi-Fi hotspot, scooter joins it as a client (user-driven, `MainActivity.kt`
   onboarding steps 1-2: "turn on hotspot" / "scooter connects"). The app then finds the scooter's IP either by
   IPv6 multicast ping across hotspot interfaces or an IPv4 subnet sweep (`NetworkScanner.scanForScooter`,
   grep hits lines 313-364), or by manual IP/MAC entry.
2. **gRPC connect**: `S1GrpcClient.connect()` opens a plaintext OkHttp gRPC channel to `<scooterIp>:50005` and
   sanity-checks it with `executeRaw("id -u")` (`S1GrpcClient.kt` lines 60-70).
3. **ADB key injection** (`S1GrpcClient.unlockAdb()`, lines 190-215):
   a. Generate (or reuse) a local RSA-2048 ADB keypair with `dadb`'s `AdbKeyPair.generate/read` into the app's
      private files dir (`AdbManager.getOrCreateAdbKeyPair()`, `AdbManager.kt` lines 20-32).
   b. `push()` the public key's text content to `/data/local/tmp/adb_keys_mine` on the scooter, via
      `ExecuteADBCommand` calls that `echo`+`base64 -d` chunks of the file into place (`S1GrpcClient.push()`,
      lines 155-175), then `chmod 644` it.
   c. `setprop persist.ola.security.scootermode serv` over the same RPC (puts the vendor security stack into a
      service/debug posture).
   d. Push a small shell script to `/data/local/tmp/bind_key.sh` that, depending on which ADB key file exists on
      this ROM (`adbkeymoveos3_pub_prod` or `adb_keys`), `umount`s it if already bound and then
      `mount --bind /data/local/tmp/adb_keys_mine "$T"` — i.e. the attacker/owner-controlled key file is bind-mounted
      **in RAM only** over the real (read-only or system-owned) ADB authorized-keys file, so it never touches the
      underlying partition and does not survive a reboot. `chmod 755` then run it over `ExecuteADBCommand`; success
      is detected by the script's own `echo "bound $T"` appearing in the RPC's returned message.
4. **ADB connect + install**: once the key is bound, `AdbManager.connect(scooterIp, 5555)` opens a real ADB
   connection over TCP using the `dadb` pure-Kotlin ADB client library with the same keypair (now authorized because
   of the bind-mount), then `adbManager.isPackageInstalled(...)` / install calls proceed as normal ADB (`dadb`
   push+pm install, by convention of that library; `runFullSetup` step 3 in `ScooterManager.kt`).

Net effect: no `su` and no persistent filesystem modification; the trust is a RAM-only bind mount created through
the same unauthenticated `ExecuteADBCommand` RPC that drives everything else, reversed by any reboot. The
s1-installer app (section 6.2) replicates steps 1-4 narrowly: connect, push pubkey, bind-mount, ADB-connect,
`adb install -r`, nothing else from S1Mods (no screenshot/shell/push-pull/setup-wizard features).

## 4. Feature 1 — Doze/App Standby self-whitelist

**Requirement F1.1.** On every `s1-key-lite` process start that initializes `LiteCommandCenter` (i.e. app launch
and `BleKeyService.onCreate`, since both can be the first entry point after a reboot per `BootCompletedReceiver`),
issue `dumpsys deviceidle whitelist +com.aistudio.s1keylite.lite01` (the verified id from section 1, read from
`BuildConfig.APPLICATION_ID` at runtime, not a string literal) through `ExecuteADBCommand` using the same
socket/transport pattern as `GrpcLoopbackCanSender`/`GrpcWire` (new thin function, not a modification of
`GrpcLoopbackCanSender` itself, since that class is scoped to `CanSender`/CAN frames — see Decision D1 below).

**Requirement F1.2 (idempotent).** The command is naturally idempotent (`dumpsys deviceidle whitelist +pkg` on an
already-whitelisted package is a harmless no-op per Android's `DeviceIdleController`), so no local "already ran"
flag is required; running it on every launch is acceptable and is what makes it survive reinstall (a fresh install
has no persisted flag to consult anyway).

**Requirement F1.3 (fail-soft).** A failure (daemon unreachable, non-success `RespStatus`, timeout) must not crash
or block app startup, must not surface as a blocking UI error, and should be swallowed the same way
`GrpcLoopbackCanSender.open()` turns a connect `IOException` into a typed failure rather than throwing past itself.
Logging the failure (e.g. into the existing `bleError`/result-text channel, or silently) is sufficient; retrying on
the next app process start is the recovery path, not an in-process retry loop.

**Requirement F1.4 (zero manual steps).** No new permission prompt, settings screen, or user action is introduced;
the call fires automatically from existing startup code paths.

**Open decision D1 — where this code lives**: a new small class/function (e.g.
`bridge/GrpcLoopbackDozeWhitelist.kt` or a method added to `GrpcWire.kt`) that reuses `GrpcWire.executeOverSocket`
exactly as `GrpcLoopbackCanSender` does, rather than extending `CanSender`/`GrpcLoopbackCanSender` itself, because
`CanSender` is CAN-frame-shaped (`send(cmd: CanCommand): FrameResult`) and whitelist is a one-shot fire-and-forget
on startup, not a per-session sender. This keeps `bridge/*`'s existing abstraction (CommandExecutor → CanSender)
untouched, matching the brief's constraint to not disturb working CAN-command code.

## 5. Feature 2 — standalone installer app (`s1-installer`)

**Requirement F2.1.** New Gradle module at `d:\Ola s1 pro key\s1-installer`, sibling to `s1-key-lite`, same
Kotlin/AGP/Compose conventions (own `settings.gradle.kts` with `rootProject.name = "S1 Installer"`, own
`app/build.gradle.kts` with a distinct `applicationId`, its own Gradle wrapper — confirmed `s1-key-lite` has its own
`gradlew.bat`/wrapper per-project, not a multi-project monorepo build, so Gradle commands run from
`s1-installer/` directory with that project's own `.\gradlew.bat`).

**Requirement F2.2.** Replicate only: hotspot-join detection/IP discovery, gRPC connect to `:50005`,
`unlockAdb`-equivalent (push pubkey, `chmod`, `setprop ... serv`, bind-mount script, run it) over `ExecuteADBCommand`
via a from-scratch minimal client (new code modeled on `GrpcWire.kt`'s hand-rolled HTTP/2 framing, since pulling in
the full `io.grpc` + `okhttp` dependency used by S1Mods is a heavier dependency choice to confirm with the owner — see
D2), then a real ADB connection (a minimal ADB client, e.g. the same `dadb` library S1Mods uses, since s1-key-lite
has no on-device `adb` binary to shell out to) and `adb install -r <apk>`.

**Requirement F2.3.** No unrelated S1Mods features (no screenshot, no shell terminal, no push/pull, no setup wizard
for other mod apps, no S1Mods branding/theme/strings) are carried over.

**Open decision D2 — dependency choice for the gRPC call.** Two options, not yet decided:
  - (a) Reuse `GrpcWire.kt`'s hand-rolled HTTP/2-framing approach (zero new dependencies, matches `s1-key-lite`'s
    existing "no new Gradle dependencies" pattern noted in `design.md`'s Technology stack section) — likely copied
    or shared via a small library module.
  - (b) Pull in `io.grpc:grpc-okhttp` + the real `wifican.proto` (already recovered in
    `ola-s1-pro-gen1-reference/proto/wifican.proto`) and generate a typed stub, matching what S1Mods does.
  Recommendation leaning (a) for consistency with s1-key-lite's existing zero-dependency gRPC approach, but this is
  flagged open because it is a meaningful engineering trade-off (type safety and less hand-rolled framing code vs.
  extra ~MB of dependencies and protoc build-step complexity) that affects the new module's whole structure.

**Open decision D2b — ADB client library.** `dadb` (pure Kotlin, MIT-licensed, used by S1Mods) is the natural
choice to avoid hand-rolling the ADB protocol and key exchange; needs owner confirmation before adding it as a new
dependency to a previously dependency-free-by-convention codebase.

**Open decision D3 — how the s1-key-lite APK is sourced**, not yet decided. Three options:
  - (a) **Bundled asset**: `s1-installer` ships a copy of the latest `s1-key-lite` release APK as an asset in its
    own APK. Pro: fully offline, one-tap install. Con: `s1-installer` must be rebuilt and reinstalled on the phone
    every time `s1-key-lite` is updated, and the two Gradle modules would need a build-time copy step
    (`s1-key-lite`'s `assembleRelease` output → `s1-installer/app/src/main/assets/`) to avoid manual copying.
  - (b) **User-picked file** (`ACTION_OPEN_DOCUMENT` / storage-access-framework file picker): the user manually
    selects the `s1-key-lite` APK file on the phone each time. Pro: zero coupling between the two modules' build
    lifecycles, works with any APK version without rebuilding the installer. Con: not "zero manual steps" — the
    user must have the APK file on the phone already (e.g. copied via USB or downloaded), one extra tap per install.
  - (c) **Configurable path / URL**: a settings field in `s1-installer` pointing at a fixed file path or a
    self-hosted URL to fetch the APK from before pushing it. Pro: supports an update-server workflow later. Con:
    most implementation work, needs a hosting location that does not exist yet.
  Recommendation: (b) for the first version (simplest, least coupling, matches "minimal version of this mechanism"
  in the brief), with (a) as a fast-follow if the owner wants single-tap installs badly enough to accept the
  rebuild-on-every-update coupling. This is flagged open for the owner to confirm before implementation.

## 6. Feature 3 — hidden ADB terminal in s1-key-lite

**Requirement F3.1 (entry point).** A non-obvious entry point into a new screen, e.g. a long-press on an existing
icon/affordance in `MainActivity.kt`'s UI (the brief's suggestion: "long-press on a settings icon" — s1-key-lite
currently has no settings icon on `MainActivity`, so the concrete gesture needs a decision, flagged as D4 below).

**Requirement F3.2 (password gate).** A local/static password check, explicitly acknowledged (per the brief) as
personal-project-grade, not real auth infrastructure: e.g. a SHA-256 hash of a fixed password string compared
against user input, stored as a hash constant (not the plaintext) so it is "not trivially visible in plain UI text"
even though it is trivially recoverable by anyone reading the APK/source — this matches the stated bar exactly and
needs no new crypto dependency (`java.security.MessageDigest`, already implicitly available via the JDK, same tier
of mechanism as `auth/KeyVault.kt`'s use of Android Keystore/`SecureRandom` elsewhere in this codebase, but
deliberately simpler since this is not protecting the BLE key).

**Requirement F3.3 (command execution).** Once unlocked, let the user type a command string and run it through the
**same gRPC-loopback daemon mechanism** as `GrpcLoopbackCanSender`/`GrpcWire` — i.e. reuse `GrpcWire.executeAdbCommand`
or the per-socket `executeOverSocket`, not a new transport. Per section 2, `ExecuteADBCommand` **is** a generic
shell-exec RPC (confirmed working for arbitrary commands via S1Mods's `ShellScreen.kt` on real hardware), so
**no scope-down is required**: the terminal can run any shell command string the user types, exactly like S1Mods's
`ShellScreen` does, not a restricted command set. (The brief's contingency — "if the daemon has no generic shell-exec
RPC, scope down and document the gap" — does not apply; the gap does not exist.) Commands containing spaces/quotes
should use the same base64-wrap-through-`sh -c` trick as `S1GrpcClient.shell()` (section 3) to avoid the daemon's
whitespace-splitting quirk, noted there from that codebase's own in-code comment.

**Requirement F3.4 (logging).** Every command run is logged with: command text, timestamp, output/result text, and
success/failure (derived from the RPC's `RespStatus`/status int, i.e. `status in 0..1` success convention already
used by `S1GrpcClient`/`ProtoUtils.decodeResponse`, or stricter `status == 1` only — flagged as D5, a small semantic
decision: `ExecuteADBCommand`'s shell wrapping typically returns the shell's own exit code, where `0` is success,
not gRPC's own `RespStatus`, so "status 1" from `ProtoUtils`/`GrpcWire`'s decode is actually the shell's exit code
value, and S1Mods's own convention of accepting `0` or `1` as success is already a hint that this status byte is
ambiguous between "shell exited 0" and "some commands exit 1 for benign reasons" — document whichever convention is
picked). Log entries held in memory (e.g. a `MutableStateFlow<List<LogEntry>>` in a small ViewModel-adjacent holder,
consistent with `CommandCenter`'s existing `StateFlow` pattern) for the session.

**Requirement F3.5 (export).** A "download/export log" action that writes the full log (all entries, all fields) to
a plain text file, using Android's standard file-save path available to a sideloaded app targeting API 29 (e.g.
`MediaStore`/`Downloads` or Storage Access Framework `ACTION_CREATE_DOCUMENT`, matching this codebase's existing
minSdk/targetSdk 29 constraint from `app/build.gradle.kts`).

**Open decision D4 — exact entry gesture and exact password string/hash.** Needs owner input: which existing icon
to long-press (none of `MainActivity.kt`'s current icons are labeled "settings"; closest candidates are the
Bluetooth icon/Pair button or the app bar title), and what the actual password value should be (a placeholder like
`"s1admin"` can be used, but the real value is the owner's to set, consistent with this task's "requirements, not
code" scope — this will be confirmed at implementation time, not decided here).

**Open decision D5 — status-byte success convention for the log's success/failure field** (see F3.4 above):
`status == 1` strict vs. `status in 0..1` lenient (S1Mods's own convention). Affects only how ambiguous shell exit
codes are classified in the log, not whether commands run.

## 7. Out of scope / unchanged (explicit, per constraints)

- `esp32-key-remote/` — read for context only (README), no code changes.
- `BleGattServerManager.kt`'s pairing/HMAC logic — unchanged; F1's whitelist call is a new, separate code path
  triggered from `BleKeyService.onCreate`/`MainActivity`/wherever `LiteCommandCenter.init` first runs, not from
  inside the GATT server.
- No automated tests added beyond what's already in each project's convention (this document does not add any
  test requirements; the review/implementation step should follow the same "no tests unless trivial and already
  conventional" rule the brief states).
