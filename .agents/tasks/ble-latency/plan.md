# Implementation Plan: BLE reconnect latency (s1-key-lite + esp32-key-remote)

Mode: no design document was given, so the design decisions are made here (section "Decisions").
All paths are under `d:/Ola s1 pro key/`. Source read in full: `BleGattServerManager.kt`,
`BleKeyService.kt`, `AuthGate.kt`, `PairingSession.kt`, `AdvertTokenTracker.kt`, `IdleConnectionPolicy.kt`,
`esp32-key-remote/src/main.cpp`, `src/config.h`, `README.md`, and `.agents/tasks/ble-auth/design.md` (relevant lines).
Not touched: `auth/KeyAuthEngine.kt`, `auth/KeyVault.kt`, `bridge/*`, pairing crypto steps, `PAIRING_SCAN_TIMEOUT_MS`.

## Verified facts (current source matches the diagnosis)

Every advertising (re)start goes through `BleGattServerManager.startAdvertising()`, which calls
`stopAdvertising(previous)` then `startAdvertising(...)` with a new callback. That is what makes Android pick a new
random address. `restartAdvertisingSoon()` is `delay(300)` then `startAdvertising()`.

### Advertising-restart call sites (BleGattServerManager.kt)

| # | Site | Calls | Load-bearing? | Decision |
|---|------|-------|---------------|----------|
| 1 | `onConnectionStateChange`, `STATE_DISCONNECTED` branch (`if (running) restartAdvertisingSoon()`) | `restartAdvertisingSoon()` | **No for normal disconnects.** Fires after every fob press, and after idle-cancel/lockout-cancel. This is the cause of the stale address. The advert state is derived from `gate.advertState()` on each start, so an unchanged advert is already correct. | **Change** (see below) |
| 2 | `onCharacteristicWriteRequest`, `GateResult.Ok` with `op == null` (pairing committed) | `restartAdvertisingSoon()` | **Yes.** Key provisioned, so the advert changes from 0x11 to 0x10 plus a new hint. The advert payload must be rebuilt. | Keep |
| 3 | `buildAdvertiseCallback.onStartFailure`, `wasPairing` branch | `restartAdvertisingSoon()` | **Yes.** `tokens.onStartFailure` already ran `gate.endPairing()`, so the advert must go back to 0x10/0x12. | Keep |
| 4 | `onStartFailure`, `DATA_TOO_LARGE` with mfg data | `startAdvertising(false)` | Yes (fallback) | Keep |
| 5 | `onStartFailure`, other errors | `scheduleAdvertiseRetry()` (backoff 1..30 s) | Yes (recovery) | Keep |
| 6 | `startAdvertising()` null advertiser / exception | `scheduleAdvertiseRetry()` | Yes (recovery) | Keep |
| 7 | `restartAdvertising()` (public), called from `BleKeyService.onStartCommand` after `gate.beginPairing()` | `startAdvertising()` | **Yes.** Opens pairing: the advert must become 0x11 (`AdvertTokenTracker.onStartSuccess` then calls `gate.onAdvertisingConfirmed()`). | Keep |
| 8 | `beginPairingWindow()` deadline coroutine, after `gate.endPairing()` | `restartAdvertising()` | **Yes.** Closes the 0x11 advert after 30 s. | Keep |
| 9 | `start()` | `startAdvertising()` | Yes (initial) | Keep |

Other restart paths: `BleKeyService` state receiver calls `gattManager.start()` on `STATE_ON` and `stop()` on off/turning-off. Keep.
`AuthGate.endPairing()` is only called with a follow-up restart at sites 3 and 8 (and `stop()`); `closeSession()` via `expireIfDue`
leaves a stale 0x11 advert, which is why a pairing-time disconnect must keep restarting (see rule below).

### Why the post-disconnect restart is not needed (and the uncertainty)

- The app uses `BluetoothLeAdvertiser.startAdvertising(settings, data, scanResponse, callback)` with `setConnectable(true)` and `setTimeout(0)`.
  Android documents timeout 0 as "advertise until `stopAdvertising`". Nothing in the API requires the app to restart after a client disconnects.
- Target is an Android 10 head unit (`minSdk = 29`, `targetSdk = 29`, `app/build.gradle.kts`). In the Android stack a legacy connectable advert is paused
  by the controller while connected. Whether the stack resumes it on disconnect is stack/vendor behavior that cannot be proven from source in this repo.
  Zephyr's legacy API does resume (zephyr issue 31086); Nordic's does not. **Assumption: the head unit stack resumes the instance after disconnect
  (common Android behavior; the app has multi-connection `MAX_CONNECTIONS = 4` design). This MUST be confirmed on the device (acceptance check A below).**
- Known limit: Android also rotates its own resolvable private address on a timer (the stack default is about 15 minutes; unconfirmed here). Removing the
  app-triggered rotation fixes back-to-back presses and presses within that interval. A press after hours may still hit a stale address. Android has no API
  to pin the advertising address, so this cannot be fixed on the app side. Say so in the docs; do not over-promise.

## Decisions

1. **Remove the unconditional restart on disconnect; keep it only when pairing is armed.** Reason: pairing correctness. While the window is armed
   (`gate.isPairing()`), a disconnect (an unrelated client or the fob's own dropped link) may leave the stack not advertising, and the design
   (`design.md` step 13) requires the fob to be able to reconnect inside the window. Pairing is rare and the pairing scan has no stored address, so
   rotation there is harmless. Normal disconnects do nothing.
2. **Add a long-idle safety restart, 15 min after the last disconnect, only if no connection is active and pairing is not armed.** Reason: recovery if a stack
   does not resume advertising. 15 min is chosen so it does not add rotation beyond what Android's own timer likely causes. Constant
   `IDLE_READVERTISE_MS = 15 * 60 * 1000L`. Cancelled on connect, on any restart, and in `stop()`. It is a safety net, not the primary mechanism, and the
   plan reports the 15-min dead window explicitly as the residual risk if the assumption is wrong.
3. **Make the decision a pure function so it is unit-testable** (the manager is Android-bound and has no unit tests). New file
   `ble/AdvertRestartPolicy.kt`. Follows the style of `IdleConnectionPolicy.kt` (pure Kotlin, injected inputs).
4. **IdleConnectionPolicy is unchanged.** It cancels unverified connections after 10 s via `cancelConnection`, which reaches `onConnectionStateChange`
   disconnect. That path now does nothing for the advert, which is fine (the slot is freed by the disconnect itself, not by the restart).
5. **ESP32: `RESCAN_TIMEOUT_MS` 4000 -> 2500.** The advert is `ADVERTISE_MODE_LOW_LATENCY` (~100 ms interval). The scan uses window == interval == 100 ms,
   passive, duplicate filter off, so a matching advert is normally seen in a few hundred ms; 2500 ms is about 25 advert intervals of insurance and
   still halves nothing that matters in the typical case while cutting worst-case by 1.5 s. 2000 ms would also work; 2500 keeps margin for
   2.4 GHz noise and for the scooter's advertiser being momentarily restarted. `DIRECT_CONNECT_TIMEOUT_MS` (1000) and `CONNECT_TIMEOUT_MS` (2000)
   stay: the first must fail fast on a stale address, the second is only used for an address just seen in a scan. No other ESP32 code change.

## Latency derivation (from `sendCommand()` / `runAttempt()`; boot is a shared assumption)

Let B = boot + BLE init + wake debounce (30 ms) before `sendCommand()`, assumed about 0.3 to 0.5 s (README's 1.5 s fast-path figure includes the
LED blink of 2 x (80+120) ms = 0.4 s and sleep entry; these are not on the critical path to "command accepted", but are on time-to-sleep).
Let D = discover + challenge read + write at 7.5 to 15 ms connection interval, about 0.15 to 0.3 s (estimate, not measured).

- Attempt 1 (stored address): `runAttempt(stored, ..., DIRECT_CONNECT_TIMEOUT_MS = 1000)`.
  - Valid address: connect about 0.1 to 0.3 s + D. **Typical fast path: about 0.3 to 0.6 s after B.**
  - Stale address: fails at 1.0 s (timeout).
- Attempt 2 (only if attempt 1 != Ok): `scanForScooter(RESCAN_TIMEOUT_MS)` then `runAttempt(found, ..., CONNECT_TIMEOUT_MS = 2000)`.
  - Typical stale path: 1.0 + scan about 0.2 to 0.5 + connect about 0.2 + D (0.15 to 0.3) = **about 1.6 to 2.0 s after B**.
  - Worst case where the command still succeeds: 1.0 + RESCAN + 2.0 + D.
    - Before: 1.0 + 4.0 + 2.0 + 0.3 = **7.3 s** (+B).
    - After: 1.0 + 2.5 + 2.0 + 0.3 = **5.8 s** (+B).
  - Worst case to give up (LED fail): attempt 1 connected-but-failed (up to 1.0 s connect + read/write supervision up to about 2 s `CONN_SUPERVISION_TIMEOUT`) then
    no scooter found: about 1.0 + 2.5 = 3.5 s, or with a connect failure after a found scan 1.0 + 2.5 + 2.0 = 5.5 s. The 45 s `HARD_DEADLINE_MS` watchdog is unaffected.
- Observed user report was about 3 s per press: consistent with the stale path (1.0 s + scan + connect + boot). After Fix 1 the stale path should be rare for
  back-to-back presses; after Fix 2 the remaining stale path is bounded to about 5.8 s worst, about 1.6 to 2.0 s typical (numbers are estimates; no measurement possible here).

## Items

- [ ] 1. Add the pure restart-decision helper `ble/AdvertRestartPolicy.kt`.
      Define `enum class DisconnectRestart { NONE, SOON, IDLE_FALLBACK }` and
      `fun restartAfterDisconnect(running: Boolean, pairingArmed: Boolean, remainingConnections: Int): DisconnectRestart`:
      not running -> NONE; pairingArmed -> SOON; remainingConnections > 0 -> NONE; else IDLE_FALLBACK.
      Add `const val IDLE_READVERTISE_MS = 15 * 60 * 1000L` (top-level or in a companion) with a KDoc explaining the stable-address rationale.
      Files: `s1-key-lite/app/src/main/java/com/example/s1keylite/ble/AdvertRestartPolicy.kt`
      Verify: from `s1-key-lite`, `.\gradlew.bat testDebugUnitTest` compiles and passes (tests added in item 3).

- [ ] 2. Wire the policy into `BleGattServerManager.kt` (depends on item 1).
      a) In `onConnectionStateChange` disconnect branch, after `queues.remove(address)?.clear()`, replace `if (running) restartAdvertisingSoon()` with a `when` on
         `restartAfterDisconnect(running, gate.isPairing(), devices.size)`: `SOON -> restartAdvertisingSoon()`, `IDLE_FALLBACK -> scheduleIdleReadvertise()`, `NONE -> Unit`.
         Note `devices.remove(address)` already ran above, and `gate.onDisconnect(address)` already ran; `devices.size` is the remaining count.
      b) In the connect branch (after the `MAX_CONNECTIONS` check), call `idleReadvertise?.cancel()`.
      c) Add field `private var idleReadvertise: Job? = null` and `private fun scheduleIdleReadvertise()`: cancel the old job, then
         `scope.launch { delay(IDLE_READVERTISE_MS); if (running && devices.isEmpty() && !gate.isPairing()) startAdvertising() }`.
      d) Make `restartAdvertisingSoon()`, `restartAdvertising()` and `scheduleAdvertiseRetry()` also cancel `idleReadvertise` (an explicit restart supersedes the fallback).
      e) In `stop()` cancel `idleReadvertise` next to `advertiseRetry?.cancel()`.
      f) Update the class/section KDoc: advertising is deliberately left running across normal disconnects so the random address stays stable.
      Do NOT change `startAdvertising()`, `AdvertTokenTracker`, `AuthGate`, `PairingSession`, `IdleConnectionPolicy`, or the pairing commit restart (site 2).
      Files: `s1-key-lite/app/src/main/java/com/example/s1keylite/ble/BleGattServerManager.kt`
      Verify: `.\gradlew.bat testDebugUnitTest assembleDebug` succeeds (AuthGateTest, IdleConnectionPolicyTest, BleKeyServiceTest and the rest still pass).

- [ ] 3. Add unit tests `AdvertRestartPolicyTest.kt` (depends on item 1; JUnit4 + `org.junit.Assert`, same style as `IdleConnectionPolicyTest.kt`).
      Cases: normal disconnect with no other connections and pairing not armed -> IDLE_FALLBACK (not SOON); other connection still active -> NONE;
      pairing armed -> SOON even with other connections; not running -> NONE; constant `IDLE_READVERTISE_MS` is >= 60_000 so a future edit cannot silently make it a
      near-immediate restart. Do not add tests that need `android.bluetooth` (no instrumentation here).
      Files: `s1-key-lite/app/src/test/java/com/example/s1keylite/AdvertRestartPolicyTest.kt`
      Verify: `.\gradlew.bat testDebugUnitTest --tests "com.example.s1keylite.AdvertRestartPolicyTest"` passes, then the full `testDebugUnitTest` passes.

- [ ] 4. ESP32: reduce `RESCAN_TIMEOUT_MS` to 2500 and update the comments (independent of items 1-3).
      In `config.h` set `RESCAN_TIMEOUT_MS = 2500` and rewrite the comment block above `DIRECT_CONNECT_TIMEOUT_MS`: the app no longer restarts advertising after each
      disconnect (stable address; stale only after Android's own address timer or a Bluetooth/app restart), advert is LOW_LATENCY ~100 ms, scan window == interval
      so a match is typically seen within a few hundred ms, 2500 ms is insurance. Leave `PAIRING_SCAN_TIMEOUT_MS`, `DIRECT_CONNECT_TIMEOUT_MS`, `CONNECT_TIMEOUT_MS` as is.
      Also fix the stale "the app restarts it after each disconnect" wording in that comment. No change to `main.cpp`.
      Files: `esp32-key-remote/src/config.h`
      Verify: from `esp32-key-remote`, `pio run` (fall back to `python -m platformio run` if `pio` is not on PATH; compile only, never upload) reports SUCCESS.

- [ ] 5. Update docs (depends on items 2 and 4).
      `esp32-key-remote/README.md`: (a) "How it works" step 4/5: replace "S1 Key Lite restarts advertising after every disconnect. So the stored address is often stale"
      with the new behavior (app keeps the same advert across presses; address can still change on Android's own timer, a Bluetooth toggle, an app/service restart, pairing, or the 15 min idle fallback), and "scans for up to 4 s" -> "2.5 s";
      (b) Battery section: fast path still about 1.5 s; fallback path about 3 s -> stated as about 2.5 to 3.5 s including boot and LED; change "Because Android rotates its address, expect most presses to take the fallback path" to
      "expect the fast path for repeated presses, fallback after long gaps (unmeasured)"; (c) add a "Timing" subsection with the table below; (d) Troubleshooting "Presses take 2 to 3 s": update text, mention `DIRECT_CONNECT_TIMEOUT_MS` and `RESCAN_TIMEOUT_MS`;
      (e) "Checks that need real hardware": add acceptance checks A and B below.
      No s1-key-lite README exists (only `.agents/tasks/*.md` work notes); also update `.agents/tasks/ble-auth/design.md` is NOT required (historical design). Add a short comment in `BleGattServerManager.kt` instead (done in item 2f).
      Timing table (after B ~0.3-0.5 s boot): fast path (valid stored address) 0.3-0.6 s; stale path typical 1.6-2.0 s; worst case with success 5.8 s (was 7.3 s); gives up (LED fail) in 3.5-5.5 s. Mark all as estimates.
      Files: `esp32-key-remote/README.md`
      Verify: re-read the file; numbers match section "Latency derivation"; `pio run` still succeeds (docs-only, sanity).

- [ ] 6. Final full verification (depends on all items). Report any command that hangs or prints nothing explicitly (machine has intermittent shell flakiness; retry once, then report).
      From `s1-key-lite`: `.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease` -> BUILD SUCCESSFUL.
      From `esp32-key-remote`: `pio run` -> SUCCESS. Do not flash. `git diff --stat` should list only the 5 files above (plus the new test file); nothing under `auth/KeyAuthEngine.kt`, `auth/KeyVault.kt`, `bridge/`.
      Commit locally if the workflow expects it; never push.

## Hardware acceptance checks (cannot be run by the coding agent; put them in the final report and README "Checks that need real hardware")

- A. Advertising resumes after a disconnect on the real head unit: press a fob button, then with nRF Connect (phone) confirm the scooter is still advertising service
  `4F4C4131-0001-4B45-5900-533150524F00` within a few seconds, with the same address as before the press. If it is not advertising, the resume assumption is wrong:
  the 15 min fallback is then the only recovery, and the fix must be reworked (for example, a restart delayed well beyond typical repeat-press gaps cannot be used; report this to the owner instead of guessing).
- B. Two presses 10 s apart: serial log on the fob should show no "Attempt 1 failed, rescanning" on the second press.

## Risks to report

- Unverifiable here: whether the head unit's Bluetooth stack resumes the connectable advert after a disconnect (check A). If not, the app is unreachable for up to 15 min after each press, which is worse than today.
- Android's own periodic address change may still make presses after long gaps take the stale path; Fix 1 cannot remove that.
- Boot, connect and write timings are estimates, not measurements.
