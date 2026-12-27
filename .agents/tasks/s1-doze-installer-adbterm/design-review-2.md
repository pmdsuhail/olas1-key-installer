# Design review 2: s1-doze-installer-adbterm

Verdict: APPROVED. Scope was the 8 targeted fixes only.

## Per-item checks

1. [HIGH] AdminGate (3.2): RESOLVED. `PASSWORD_HASH_HEX` is a `private const val String`. There is one `hex(ByteArray): String` overload, and `check()` compares `hex(sha256(input)) == PASSWORD_HASH_HEX`. I computed SHA-256("s1admin") with PowerShell and got `4205e8fcaada4c2f29ad92da66dc2b1966ae9084100c7aa34852f6cd19fba301`, which matches the design.
2. [HIGH] APK precondition (2.4): RESOLVED. The text has a bold "Precondition, stated explicitly" saying the APK must already be on the phone, and that getting it there is not a feature of the app.
3. [MEDIUM] MainActivity guard (1.2): RESOLVED. `startService` runs only under `if (!LiteCommandCenter.isInitialized())`. `LiteCommandCenter.kt:117` has `@Volatile private var instance: CommandCenter? = null`, so `fun isInitialized() = instance != null` fits. `BleKeyService.startService(Context)` exists (line 167). `MainActivity.onCreate` exists (line 80) and does not initialize the center itself, so the guard is meaningful. Section 5 lists the `LiteCommandCenter.kt` and `MainActivity.kt` changes.
4. [MEDIUM] Manual IP field (2.3): RESOLVED. It is explicitly excluded. The `InstallState` sealed class (2.5) has no IP-entry case. Failed offers Retry and "Pick a different APK" only.
5. [MEDIUM] Placeholder-hash guard (3.2): RESOLVED. `AdminGate` logs a `Log.w` warning on every `check()` while the hash equals the placeholder's hash. This is a runtime warning and not a build failure. That is acceptable, because the item allows "warns or fails". The prose describes the guard but the code snippet omits it. That is a NIT.
6. [MEDIUM] Feature 1 UI state (1.4): RESOLVED. All failure rows are `Log.w` only, and the text says `DozeWhitelist` never calls `updateBle(bleError=...)`. The `DozeWhitelist` code matches `GrpcWire.executeAdbCommand(command, connectTimeoutMs = 2_000, ...)`, which returns `Pair<Int,String>` (verified in GrpcWire.kt:138).
7. [NIT] 3.6 filename uses `yyyyMMdd-HHmmss`: RESOLVED.
8. [NIT] 2.2 states the exact anti-drift comment: RESOLVED. 2.1 references it.

## New issues
No new HIGH or MEDIUM issues were introduced.

## Verified assumptions
- `GrpcWire.executeAdbCommand` signature and default timeout.
- `LiteCommandCenter.instance` field exists.
- `BleKeyService.startService` and `LiteCommandCenter.init` call at `BleKeyService.kt:40`.
- SHA-256 hash of "s1admin".

## Unverified assumptions
None that affect the verdict.

## Findings
1. NIT: the 3.2 `AdminGate` snippet omits the `Log.w` placeholder warning that the prose requires. The implementer should add a check in `check()` for `PASSWORD_HASH_HEX == <placeholder hash>` and log the warning.
