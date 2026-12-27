# Stop advertising restart on normal disconnect, cut fob rescan to 2.5 s

The S1 Key Lite app no longer restarts BLE advertising after every disconnect, so the scooter's random address stays valid between fob presses. A pure policy function, `restartAfterDisconnect`, decides the action. Pairing keeps its quick restart, and a 15-minute idle restart is the fallback. The ESP32 fallback scan timeout drops from 4000 to 2500 ms, and the README is updated to match.

Watch for: (possible) the whole fix depends on the head unit's Bluetooth stack resuming the connectable advert after a disconnect. This is unverified, and hardware check A is the only proof. If the stack does not resume, the scooter is unreachable for up to 15 min after each press.

**Verdict**: APPROVED

## High-level view

Disconnect handling in `BleGattServerManager` now goes through `restartAfterDisconnect`. Pairing armed gives a 300 ms restart. No connections left gives a 15-minute safety restart. Otherwise nothing happens. The other restart sites stay as they were: pairing commit, start-failure recovery and backoff, the pairing open and close restarts, and the initial start. `IdleConnectionPolicy` is unchanged, and its cancel-based path now simply ends in the NONE or IDLE_FALLBACK branch.

On the fob, `RESCAN_TIMEOUT_MS` is 2500 with an explanatory comment. `PAIRING_SCAN_TIMEOUT_MS` (12000), `DIRECT_CONNECT_TIMEOUT_MS` (1000) and `CONNECT_TIMEOUT_MS` (2000) are unchanged. The README constants and arithmetic (1.0 + 2.5 + 2.0 + 0.3 = 5.8 s, previously 7.3 s; give-up 3.5 to 5.5 s) match the code.

<details>
<summary>Issues (3)</summary>

1. **Advert resume unverified (possible, non-blocking)** — run hardware checks A and B on the real head unit before relying on this. If the advert does not resume, rework the fix.
2. **Untouched-files claim not independently provable (possible, non-blocking)** — the workspace is not a git repo, so "no change to `bridge/*`, `KeyAuthEngine.kt`, `KeyVault.kt`" rests on the coder's report. My greps found no edits to them in the changed call paths.
3. **Policy test does not cover wiring (possible, non-blocking)** — tests cover only the pure function. The `BleGattServerManager` call site and job cancellation are not unit-tested, so they were checked by reading.

</details>

<details>
<summary>Details</summary>

## Disconnect restart narrowed without losing pairing or recovery

In `BleGattServerManager`, the disconnect branch calls `restartAfterDisconnect(running, gate.isPairing(), devices.size)`, evaluated after the device is removed. The remaining restart sites still exist. These are pairing commit (`restartAdvertisingSoon` after a successful write), the `wasPairing` start-failure path, `restartAdvertising()` for pairing open and close, the `DATA_TOO_LARGE` fallback, and the backoff retry. `AdvertTokenTracker` and `AuthGate` are not in the changed paths. A pairing-time disconnect still restarts, which matters because `closeSession()` can leave a stale 0x11 advert.

The idle fallback job is cancelled on a new connection, on `restartAdvertisingSoon`, `restartAdvertising` and `scheduleAdvertiseRetry`, and in `stop()`. When it fires it rechecks `running`, no devices and not pairing. A concurrent connection or pairing start therefore cannot cause a spurious restart. The fallback restart itself rotates the address, which is the intended trade-off. The 15-minute figure assumes Android's own rotation interval, which is unconfirmed, and the README says so.

## Fob timing and README accuracy

The new comment in `config.h` explains the rescan margin and lists what can still make the address stale. README text matches the constants. The fast-path figure of about 1.5 s per press includes boot and LED blink, while the timing table (0.3 to 0.6 s) is "after boot". The README states this distinction.

## Tests

`AdvertRestartPolicyTest` has five tests with descriptive names. They cover normal disconnect (IDLE_FALLBACK, not SOON), other connection active, pairing armed, not running, and the idle interval being at least 60 s. No existing tests were modified, as far as the evidence shows. The coder's verification shows `AdvertRestartPolicyTest` at 5 passed, and the build ran from up-to-date results. `testDebugUnitTest` was not re-executed in that run. I did not re-run it, per the task instructions.

</details>

<details>
<summary>File map</summary>

- `s1-key-lite/.../ble/AdvertRestartPolicy.kt`: new pure decision function and idle constant
- `s1-key-lite/.../ble/BleGattServerManager.kt`: disconnect branch uses the policy, idle job added
- `s1-key-lite/app/src/test/.../AdvertRestartPolicyTest.kt`: new tests
- `esp32-key-remote/src/config.h`: `RESCAN_TIMEOUT_MS` 2500, comments
- `esp32-key-remote/README.md`: behavior, timing table, hardware checks

</details>
