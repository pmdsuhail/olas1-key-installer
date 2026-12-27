# Design Review: Doze self-whitelist, standalone installer, hidden ADB terminal

Reviewed: `.agents/tasks/s1-doze-installer-adbterm/design.md` against
`.agents/tasks/s1-doze-installer-adbterm/requirements.md`, with source verification against the actual files in
`s1-key-lite/`, `ola-s1-mods-main/`, and `ola-s1-pro-gen1-reference/proto/wifican.proto`.

## Findings

1. **[HIGH] `AdminGate.check()` code is broken / contradicts its own types — section 3.2.**
   The snippet is:
   ```kotlin
   private val PASSWORD_HASH = hex("...64 hex chars computed at implementation time...")
   fun check(input: String): Boolean = hex(sha256(input)) == hex(PASSWORD_HASH).let { PASSWORD_HASH }
   private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
   private fun hex(s: String): String = s
   ```
   `hex("...")` resolves to the `hex(s: String): String = s` overload (identity function), so `PASSWORD_HASH` is
   actually inferred as `String`, not the `ByteArray` the surrounding prose claims ("stored as a hash constant...
   `ByteArray`/hex string constant"). Then `check()` calls `hex(PASSWORD_HASH)` — `PASSWORD_HASH` is a `String`,
   so this does not even resolve to an overload unambiguously once both `hex` overloads exist (Kotlin would pick
   the `String` overload again, making the call a no-op), and the trailing `.let { PASSWORD_HASH }` discards its
   receiver and returns `PASSWORD_HASH` again — dead code that happens to still type-check only by accident. This
   is not implementable as written; a reviewer/implementer cannot tell whether the intended comparison is
   string-hex-vs-string-hex or whether `PASSWORD_HASH` was meant to be the raw hash bytes.
   **Fix:** pick one representation and keep it consistent, e.g.:
   ```kotlin
   object AdminGate {
     // SHA-256("s1admin") as lowercase hex. Replace with your own password's hash to change it.
     private const val PASSWORD_HASH_HEX = "..." // 64 hex chars

     fun check(input: String): Boolean = hex(sha256(input)) == PASSWORD_HASH_HEX

     private fun sha256(s: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
     private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
   }
   ```
   Also note `MessageDigest` digest-compare with `==` on the resulting hex strings is fine here (not a
   remote-timing-attack context, as the design itself argues), but the broken overload must be fixed regardless.

2. **[HIGH] Open decision D3 (APK sourcing) is resolved in the design body but the resolution is not load-bearing against a concrete constraint the requirements doc flags.**
   Requirements D3 lists three options and explicitly asks for "owner confirmation before implementation" — this
   review's instructions require each open decision to be "explicitly resolved ... with a stated rationale, not
   left ambiguous." Design §2.4 does pick option (b) with a rationale, which is good. However the design does not
   resolve a consequence of that choice that is implementation-blocking: **what the installer does if the user
   has no `s1-key-lite` APK file reachable from the phone's document picker at all** (first-run scenario — the
   installer app's entire purpose is to get `s1-key-lite` onto the scooter, so "the user already has the APK
   on their phone" cannot be silently assumed as a precondition without saying how it got there). Section 2.4 says
   getting the APK onto the phone "is already a step the owner performs today," but does not state *how* (today
   that's via S1Mods or manual sideload — this app's whole point is to remove the S1Mods dependency). This isn't
   nitpicking the chosen option; it's a gap in what "done" means for F2.1-F2.3: the design should state explicitly,
   e.g., "the owner is expected to copy the s1-key-lite APK onto the phone via USB/file transfer before running
   s1-installer; this app does not provide that transfer step" so an implementer and reviewer both know the
   boundary of the deliverable.
   **Fix:** add one sentence to §2.4 stating the explicit precondition/non-goal: "s1-installer assumes the
   `s1-key-lite` APK file is already present somewhere accessible to the Android document picker (e.g. copied via
   USB, a file-sync app, or a browser download) before this app is opened; getting the APK file onto the phone is
   not a feature this app implements."

3. **[MEDIUM] Feature 1's invocation point adds an unrequested behavior change to `MainActivity.onCreate()` beyond what F1.1 asks for, and the idempotency claim for it is unverified against actual `onStartCommand` re-entrancy.**
   Design §1.2 modifies `MainActivity.onCreate()` to unconditionally call `BleKeyService.startService(this)` on
   every activity creation (every time the user opens the app, including from the recents list / configuration
   change / returning from background), not just "first launch." This is new behavior not present today (verified:
   current `MainActivity.kt` has no such call) and not asked for by F1.1, which only requires the whitelist command
   to fire "on every process start that initializes `LiteCommandCenter`." The design's own gap analysis in §1.2
   already shows the only real gap is "fresh install, before first boot, before first command" — a one-time
   condition — yet the fix proposed is "call `startService` on every `onCreate`," which is broader than the gap
   and changes `MainActivity`'s behavior on every normal app open (e.g. forces the foreground service/notification
   to persist even if the user only opened the app to look at status, where today it may not be running). The
   claim that this is "idempotent" rests on `shouldOpenPairing(null) == false`, which is correctly verified
   against `BleKeyService.kt`'s actual `shouldOpenPairing` — but idempotent-and-harmless is not the same question
   as whether the behavior change itself (service now always running whenever app is open, including scenarios
   where it wasn't before) is in scope or was intended by the requirements.
   **Fix:** narrow the invocation to the documented gap only, e.g. call `BleKeyService.startService(this)` from
   `MainActivity.onCreate()` only when `!LiteCommandCenter.isInitialized()` (first touch this process), or state
   explicitly in the design why "always start the service when the app is opened" is an acceptable, intended
   side effect beyond Doze-whitelisting (battery/behavior impact on a scooter head unit) and get that called out
   as a deliberate scope addition rather than an implicit side effect of closing a corner case.

4. **[MEDIUM] No input validation specified for the installer's "manual IP-entry fallback text field" (§2.3).**
   The design introduces a free-text IP entry field (fallback when the subnet sweep fails) with no stated format
   validation before the value is used to open a socket / build the gRPC `:authority` header (`GrpcWire`'s HPACK
   encoder in `appendHpackString` writes raw ASCII bytes with no escaping — verified in `GrpcWire.kt`). This is a
   new user-facing text input not present in the requirements doc at all (the requirements doc only mentions
   "manual IP/MAC entry" as part of *S1Mods's* existing mechanism, not as a committed requirement for
   `s1-installer`), so it is both scope creep relative to F2.2 (which says "replicate only" the listed mechanism)
   and under-specified where it is introduced. A malformed value (empty string, hostname with embedded whitespace,
   non-numeric garbage) run through `InetSocketAddress(ip, 50005)` will throw at connect time, which is probably
   fine functionally, but the design states no validation rule and no error-handling behavior for this field
   specifically — it's absent from the `InstallState` sealed class' `Failed` cases in §2.5 as a distinct origin.
   **Fix:** either drop the manual IP field (sweep + retry is enough for "minimal version of this mechanism," and
   it's not asked for by F2.2) or, if kept, state the validation rule explicitly, e.g. "basic IPv4 dotted-quad
   regex (`^\d{1,3}(\.\d{1,3}){3}$`) checked before enabling the Connect button; a non-matching value keeps the
   button disabled with inline helper text — no socket connect is attempted on invalid input."

5. **[MEDIUM] Feature 3's "no scope-down" command execution conflicts with F2.3's own "no shell terminal carried over" constraint only being about `s1-installer`, but the design never states what, if anything, stops the ADB terminal (Feature 3) and the manual IP+shell surface together from being a bigger attack surface than before — specifically: no rate limiting or lockout is specified anywhere for the password gate itself (`AdminGate`), and D4's placeholder password is shipped verbatim into source control (committed design + implied code) with no note to change it before any real-world build.**
   Requirements F3.2 explicitly accepts "personal-project-grade" security and no lockout, so the lack of
   rate-limiting itself is fine and correctly justified in §3.2. The issue is narrower and concrete: the design's
   own `AdminGate.kt` doc comment says "the owner replaces the source password before their own build," but no
   enforcement or reminder mechanism exists (no `// TODO: CHANGE THIS BEFORE SHIPPING`-style guard, no build
   warning, no check). Given the service this gate protects (`ExecuteADBCommand` with no scope-down — any shell
   command on the scooter's diagnostics daemon), shipping with the literal placeholder password `"s1admin"` and no
   safeguard is a real foot-gun for a personal project that nonetheless controls a real vehicle's CAN bus.
   **Fix:** add a one-line build-time guard, e.g. a unit test or a `check()` in `AdminGate`'s companion init that
   fails the build/crashes immediately in debug if `PASSWORD_HASH_HEX` still equals the hash of the literal
   placeholder string, forcing the implementer to notice and change it rather than silently shipping the documented
   default.

6. **[MEDIUM] Section 1.4's failure-logging rule is self-contradictory about when debug-only logging happens, and never states what "logged" means operationally.**
   The failure table says a non-reachable daemon or non-success status is "optionally surfaced via
   `center.updateBle(bleError = ...)` only if `BuildConfig.DEBUG`." But `center.updateBle(bleError = ...)`
   (verified in `LiteCommandCenter.kt`) writes directly into the same `LiteUiState.bleError` field that
   `MainActivity.kt`'s UI renders as a visible red error row next to the Pair button (verified in `MainActivity.kt`,
   `state.bleError?.let { Text(it, color = ... error ...) }`) — i.e. the one piece of UI state this app has for BLE
   errors is shared between real BLE connectivity problems and (per this design) Doze-whitelist failures. Setting
   `bleError` from `DozeWhitelist.ensureWhitelisted()` would overwrite/compete with genuine BLE error messages the
   same field is used for elsewhere (e.g. "Bluetooth is turned off", "Pairing failed" — both verified in
   `BleKeyService.kt`), which is a real UX conflict the design does not address, even gated to debug builds: a
   debug-build user doing real BLE troubleshooting could have their actual BLE error silently overwritten by an
   unrelated whitelist failure, or vice versa.
   **Fix:** do not write whitelist failures into `bleError` at all (use `android.util.Log.w` only, matching
   "Logged? Not to a file" already stated for the release path) — remove the `BuildConfig.DEBUG` branch entirely
   so Feature 1 never touches the BLE UI state field, fully decoupling it from BLE error reporting as the design
   already intends elsewhere ("a daemon outage degrades Doze resistance only, not BLE command handling" — extend
   that same decoupling to the UI layer).

7. **[NIT] Section 1.5 describes a testability plan that is explicitly conditional and non-committal ("added only if the implementer finds `BleKeyService` already has a seam for this... not a new dependency-injection mechanism invented solely for this one call") — this is fine as stated but means no actual test is committed to for the one call site (`BleKeyService.onCreate` → `DozeWhitelist.ensureWhitelisted()`) itself; only `DozeWhitelist`'s own internals are promised a unit test.** Not blocking since the requirements doc's own §7 says no new test requirements are being added, but worth flagging so the implementer doesn't read this section as "an integration test will be written" when it's conditioned away.
   **Fix (optional):** rephrase to state plainly "no integration test is added for the `onCreate` call site; only
   `DozeWhitelist.ensureWhitelisted()`'s pure logic is unit-tested," matching the requirements doc's "no tests
   unless trivial and already conventional" framing without implying a test will materialize that may not.

8. **[NIT] Section 3.6's export filename `"s1-adb-log-${System.currentTimeMillis()}.txt"` is a raw epoch millisecond number, inconsistent with the human-readable `yyyy-MM-dd HH:mm:ss` timestamps used inside the file body (same section).** Minor readability inconsistency for a user browsing a file manager for "the log from this afternoon."
   **Fix:** use the same `SimpleDateFormat` for the suggested filename, e.g.
   `"s1-adb-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"`.

9. **[NIT] Section 2.1's file tree lists `grpc/GrpcWire.kt` as a "byte-for-byte copy," but §2.2's rationale talks about keeping the copy "in sync by hand" with a code comment — the design never specifies where that comment goes or what it says, despite citing it as the chosen anti-drift mechanism.**
   **Fix:** state the exact comment to add at the top of the copied file, e.g. `// Hand-kept copy of
   s1-key-lite/app/src/main/java/com/example/s1keylite/bridge/grpc/GrpcWire.kt — update both files together if the
   wire format changes.`

## Verified Assumptions

- `GrpcWire.kt` exists at the cited path, is pure Kotlin (no `android.*` import), and exposes
  `executeAdbCommand(command, connectTimeoutMs, socketFactory): Pair<Int, String>` and
  `executeOverSocket(socket, command): Pair<Int, String>` exactly as the design describes, including
  `decodeStatusResponse`'s field-1-varint/field-2-string decoding and its "missing fields default to (0, "")"
  behavior.
- `app/build.gradle.kts` line-level claims are correct: `applicationId = "com.aistudio.s1keylite.lite01"`,
  `namespace = "com.example.s1keylite"`, `buildFeatures { buildConfig = true }` already set (no new Gradle change
  needed for `BuildConfig.APPLICATION_ID`), `minSdk = 29` / `targetSdk = 29`, `isMinifyEnabled = true` on release.
- `BleKeyService.onCreate()` calls `center = LiteCommandCenter.init(this)` first, exactly as cited, and is a single
  call site regardless of which `onStartCommand` action triggered creation — confirmed by reading the actual
  `Service` lifecycle code.
- `BootCompletedReceiver` does unconditionally call `BleKeyService.startService(context)` on both
  `ACTION_BOOT_COMPLETED` and `ACTION_MY_PACKAGE_REPLACED`, confirming the design's "every reinstall" claim for F1.
- `shouldOpenPairing(action) = action == BleKeyService.ACTION_PAIR` is a verified top-level function in
  `BleKeyService.kt`; `shouldOpenPairing(null) == false` is correct, supporting the design's idempotency claim for
  an added `startService(this)` call with a null action.
- `S1KeyLiteViewModel` does construct `LiteCommandCenter.init(app)` in its constructor and `onPair()` does start
  `BleKeyService` with `ACTION_PAIR` — confirms the design's claim that `MainActivity`/`S1KeyLiteViewModel` alone
  (no command sent) does not start `BleKeyService` today.
- `CanSender`/`CanSession` interface shape (`open(): OpenResult`, `send(cmd): FrameResult`, `close()`) is exactly
  as described, confirming D1's rationale that it is CAN-frame-shaped and unsuited to a one-shot whitelist call
  without modification.
- `GrpcLoopbackCanSender` opens one socket per `open()` call with no shared lock at the transport layer; the only
  serialization in the app is `CommandCenter.runLock`, a `Mutex` that wraps `runCommand`/`runTestSequence`, not
  `GrpcWire` calls directly — confirms §3.3's claim that ADB terminal commands (calling `GrpcWire` directly) can
  interleave freely with CAN commands.
- `wifican.proto` (at `ola-s1-pro-gen1-reference/proto/wifican.proto`) defines
  `rpc ExecuteADBCommand (Command) returns (Response)`, `message Command { string cmd_msg = 1; }`,
  `message Response { RespStatus status = 1; string status_msg = 2; }`,
  `enum RespStatus { RESP_NONE = 0; RESP_SUCCESS = 1; RESP_FAIL = 2; }` — matches the design's and requirements
  doc's citations exactly, including field numbers.
- `S1GrpcClient.kt` (S1Mods) confirms `executeRaw`, `shell()` (base64 + `sh -c echo${IFS}...|base64${IFS}-d|sh`
  wrap for commands with spaces/quotes), `push()` (50,000-char base64 chunking, `>`/`>>` redirect), and
  `connect()`'s `id -u` sanity check, all as cited by the design/requirements.
- `dev.mobile:dadb` version `1.2.10` is confirmed present in `ola-s1-mods-main/android/gradle/libs.versions.toml`.
- `NetworkScanner.testPort`/`scanForScooter` in S1Mods confirm the cited IPv4-sweep-with-350-700-800ms-timeout
  pattern and the broader IPv6/multicast/`ip neigh` logic the design deliberately excludes from `s1-installer`.
- `ShellScreen.kt`'s `commandInput.isNotBlank()` guard before running a command is confirmed, supporting §3.7's
  "mirrors `ShellScreen.kt`'s guard" claim.
- `s1-key-lite/settings.gradle.kts` confirms `s1-key-lite` is a standalone single-module Gradle project
  (`rootProject.name = "S1 Key Lite"`, `include(":app")` only), supporting §2.1's claim that `s1-installer` must be
  its own independent Gradle project rather than an added module.
- `BleGattServerManager.kt` and `auth/AuthGate.kt`/`KeyVault.kt` are not referenced anywhere in the design's
  "Files touched" list (§5) beyond being explicitly called out as unchanged; grep confirms no design section
  proposes edits to pairing/HMAC/GATT characteristic logic — the three features' file-touch lists are consistent
  with the constraint to leave `esp32-key-remote/` and `BleGattServerManager.kt`'s pairing/HMAC logic untouched.
- `s1-installer`'s proposed `applicationId` (`com.aistudio.s1installer.lite01`) and package
  (`com.example.s1installer`) are distinct from both `s1-key-lite`'s and S1Mods's (`com.asjohn720.s1mods`) —
  no S1Mods branding, package name, or theme is reused anywhere in the design's file layout or resource plan
  (§2.1 explicitly states "no S1Mods branding/theme copied").

## Unverified / Wrong Assumptions

- **Wrong**: §3.2's `AdminGate.check()` implementation, as literally written, does not compile/does not do what the
  surrounding prose claims (see Finding 1). The design's own type annotations for `PASSWORD_HASH` (prose says
  `ByteArray`, code infers `String`) directly contradict each other within the same section.
- **Unverified**: the design asserts "`dumpsys deviceidle whitelist +pkg` on an already-whitelisted package is a
  no-op in `DeviceIdleController`" (§1.3) and explicitly flags this itself as "not unit-testable from this codebase
  and is asserted from `DeviceIdleController`'s documented behavior, not verified on-device." This review did not
  independently verify this AOSP behavior claim either (no AOSP source available in this workspace) — it is
  carried over as an assertion from the design, correctly flagged as unverified by the design itself, not newly
  discovered here.
- **Unverified**: §2.3's claim that `dadb.install()` "always does a replace-install; no separate `-r` flag needed in
  this library's API" is stated as fact but no `dadb` source/docs were read during this review (the `dadb` library
  is an external Maven dependency, not present in this workspace as source) — this review could not confirm or
  deny this claim against the library's actual API.
- **Unverified**: §1.2's claim that `S1KeyLiteViewModel` "is constructed on every `MainActivity` launch" (true, per
  `viewModel()` in Compose) combined with the claim that this "already calls `LiteCommandCenter.init(app)`" is
  verified, but the design's broader narrative conclusion — "in normal operation the service is already running...
  by the time a user opens the app days later" — is a behavioral prediction about real-world usage patterns
  (how long between boot and first app open, whether the OS ever kills `BleKeyService` before that) that cannot be
  verified by reading source code; it is a reasonable inference, not a verified fact, and the design does not
  clearly distinguish the two.

## Verdict rationale

6 findings are HIGH/MEDIUM (1, 2, 3, 4, 5, 6). Per the review's mechanical rule, any HIGH/MEDIUM finding blocks
approval. Verdict: **CHANGES_REQUESTED**.
