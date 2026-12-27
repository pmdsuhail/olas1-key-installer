# BLE Auth for S1 Key Lite and the ESP32 Fob: Design (revision 5)

This revision resolves the fourth design review (revision 4). Responses to its findings are in section 17. Section 16 keeps the responses to the third review.

## 0. Overview

The scooter app (s1-key-lite, Kotlin, Android 10 head unit) and the ESP32-C6 fob (esp32-key-remote) get a one-time, invisible pairing ceremony and per-press HMAC-SHA256 challenge-response. The ceremony reuses the two gestures that exist today: tap **Pair** on the scooter screen, hold **Lock** for 5 s on the fob. During a short window the app hands a fresh random 32-byte key to the fob over the existing unencrypted GATT link, and the fob immediately proves it holds the key with the same signed-command path used for every later press. The app commits the key only when that proof verifies. After that, every press is: connect, read a one-time nonce, write `opcode || HMAC tag`, disconnect. No user ever sees a key, hex, or fingerprint.

The s1-key `KeyAuthEngine`/`KeyVault` behavior (nonce TTL, strikes, lockout, trust, issue limits) is ported into s1-key-lite (new package `com.example.s1keylite.auth`). The signatures differ from s1-key (6.2, 6.4): no persisted counter (6.3), a 16-byte tag instead of 15, `verify()` takes a `Mac` from the caller, and a pairing-confirm opcode. The WriteFailed bug is fixed by restructuring `sendCommand()` so each attempt is a complete "connect, read challenge, sign, write" unit, and a failed attempt triggers exactly one rescan-and-retry that starts the whole unit over with a fresh nonce (section 7).

### Answers to the six design questions

| # | Question | Decision |
|---|----------|----------|
| 1 | Key transfer with no visible key | **Option (b)**: key sent in the clear over GATT during an app-gated pairing window (30 s, single use), plus an **atomic key-confirmation** step: the fob signs a confirm opcode with the received key and the app commits only if it verifies. LE bonding (a) is rejected (section 3). ECDH hardening (c) is documented as the first follow-up, not built now. |
| 2 | Key storage | App: Android Keystore HMAC key with file fallback (s1-key `KeyVault` pattern, made atomic on replace). Fob: raw 32 bytes in NVS `Preferences`, no flash encryption. |
| 3 | ESP32 crypto primitive | HMAC-SHA256 via `mbedtls_md_hmac()` from the core's mbedTLS 3.6.5. Verified present (section 1). `platformio.ini` does not change. |
| 4 | Per-pairing uniqueness | App generates 32 bytes from `SecureRandom` on every Pair tap. Never hardcoded. Re-pairing replaces the key. |
| 5 | Replay and retry | Server-issued 16-byte single-use nonce per connection, 15 s TTL, consumed on first verify attempt. **No counter** (justified in 6.3). A retry is a full new attempt with a new connection and a new nonce. |
| 6 | Characteristic layout | Add `Challenge` (READ) and `Pairing` (READ) characteristics. Reuse `Command` (WRITE) for both normal commands and the pairing confirm, with different opcodes. The pairing window is app state, not a separate mode of an existing characteristic. |

### Technology stack (locked on approval)

- s1-key-lite: Kotlin, Android API 29 (minSdk = targetSdk = 29), `android.bluetooth` GATT server, `javax.crypto.Mac` HmacSHA256, Android Keystore, JUnit 4 + Robolectric (already in `app/build.gradle.kts`). No new Gradle dependencies.
- esp32-key-remote: C++ on Arduino-ESP32 3.3.12 (pioarduino 55.03.312-1), NimBLE-Arduino 2.6.1, mbedTLS 3.6.5 from the core, `Preferences` (NVS). No `platformio.ini` change.

## 1. What was verified in the code and packages

Verified by reading the files or packages on this machine:

- `esp32-key-remote/platformio.ini` pins pioarduino 55.03.312-1 and `h2zero/NimBLE-Arduino @ 2.6.1`. Installed library: `.pio/libdeps/xiao_esp32c6/NimBLE-Arduino/library.properties` says `version=2.6.1`; `.piopm` agrees.
- Arduino core installed is `framework-arduinoespressif32` 3.3.12 (`package.json`). Its prebuilt IDF libs (`framework-arduinoespressif32-libs/esp32c6`) contain `libmbedcrypto.a` and the header `include/mbedtls/mbedtls/include/mbedtls/md.h`, which declares `mbedtls_md_hmac()`, `mbedtls_md_hmac_starts/update`. `build_info.h` says `MBEDTLS_VERSION_STRING "3.6.5"`. The core's `sdkconfig` has `CONFIG_MBEDTLS_HARDWARE_SHA=y` and `CONFIG_MBEDTLS_HARDWARE_AES=y`. `constant_time.h` declares `mbedtls_ct_memcmp`. So HMAC-SHA256 needs only `#include <mbedtls/md.h>`.
- Same `sdkconfig` shows no `CONFIG_NVS_ENCRYPTION` and no `CONFIG_SECURE_FLASH_ENC_ENABLED`, so NVS is plaintext flash. Confirms the "no secure element" statement in the brief.
- NimBLE-Arduino 2.6.1 `nimconfig.h` defines `CONFIG_BT_NIMBLE_SM_LEGACY 1` and `CONFIG_BT_NIMBLE_SM_SC 1`; core sdkconfig has `CONFIG_BT_NIMBLE_SECURITY_ENABLE=y`. `NimBLEClient::secureConnection()`, `NimBLEDevice::setSecurityAuth/setSecurityIOCap/setSecurityPasskey/startSecurity` exist. So (a) is possible on the fob side; the blocker is the Android side (section 3).
- **The fob cannot see ATT error codes from a failed write.** In NimBLE-Arduino 2.6.1, `NimBLERemoteValueAttribute::writeValue()` keeps the ATT status in a local `rc` and returns only `bool`. `NimBLEClient::m_lastErr` is assigned only in connect, discovery, MTU-exchange and secure-connection paths (`NimBLEClient.cpp` lines 320 to 947, checked by grep), never in the read or write path. So `getLastError()` after a failed write says nothing about the write. The whole fob design therefore treats "connected, but challenge read or write returned false" as one outcome (section 7.2).
- **The fob advertises and connects with its public address.** Installed `NimBLEDevice.cpp` line 105 initialises `m_ownAddrType{BLE_OWN_ADDR_PUBLIC}`; it switches to random only when no public address can be read (line 860) or when `setOwnAddrType()` is called (lines 1115 to 1148). The design never calls `setOwnAddrType()`, so the fob presents a stable public address as long as the C6 has one. Only the on-hardware check that Android shows the same fob address each time remains (section 15 item 7).
- NimBLE-Arduino 2.6.1 API used by this design exists: `NimBLEClient::connect(addr, deleteAttributes, asyncConnect, exchangeMTU)`, `NimBLEAdvertisedDevice::haveManufacturerData()` and `getManufacturerData(index)` (returns `std::string`), `NimBLERemoteCharacteristic::readValue()/writeValue()/canRead()/canWrite()`.
- s1-key-lite today (read in full): `BleGattServerManager` accepts a 1-byte write on `Command`, replies `GATT_SUCCESS` immediately, then runs `center.runCommand(op)`. `BleKeyService.onStartCommand` starts advertising on any start, including START_STICKY restarts and `BootCompletedReceiver`. `onPair()` just calls `BleKeyService.startService()`, so "Pair" is not a mode today; the app advertises whenever the service runs. `LiteUiState.paired` is `connectedDevices > 0`. `restartAdvertisingSoon()` restarts advertising 300 ms after every disconnect (this is why the address rotates). `allowBackup="false"` and `data_extraction_rules.xml` excludes files and shared prefs.
- esp32-key-remote today: `sendCommand()` returns false on `Link::WriteFailed` (the bug), `connectAndRun()` connects with `exchangeMTU=false`, `runPairing()` takes the first advertiser with the service UUID, NVS namespace `s1key` holds `addr` and `type`.

Not verified (flagged for the review and for hardware testing):

- Android's behavior for an incoming Just Works bond on this head unit ROM. The statement in section 3 is AOSP behavior from memory, not tested on the device. Option (a) is rejected only on this claim, so the owner can reverse the decision by testing it (section 3, section 15 item 7).
- Whether Android 10 passes application ATT error codes 0x80 to 0x84 through `sendResponse()`. This no longer matters: the fob never uses them (section 7.2). The app uses the codes for its own logging and unit tests only.
- The 29-byte advertising payload (section 4.2) fits on the head unit's controller. A fallback is defined. The size itself is computed, not measured: flags 3 + 128-bit UUID 18 + manufacturer AD 8 = 29 of 31.
- External citations in section 3 are from memory; this step had no web access, and I could not check them. Section 3 is worded to claim only what I am confident of. Check the references before quoting them in owner-facing text. None of them affects the decision.

## 2. Files to change

s1-key-lite (all paths under `app/src/main/java/com/example/s1keylite/` unless noted):

- `model/Protocol.kt`: add UUIDs, opcodes, ATT error codes, advert constants. `COMMAND_SIZE` changes from 1 to 17 (line 16; used by `BleGattServerManager.onCharacteristicWriteRequest`). Add `NONCE_SIZE = 16`, `TAG_SIZE = 16`, `KEY_SIZE = 32`, `PAIRING_SIZE = 33`. The implementer greps the tests for `COMMAND_SIZE` and updates any assertion of the old value 1 (`ProtocolTest`). `RemoteOp` unchanged.
- new `auth/KeyVault.kt`: port of s1-key `KeyVault.kt` (interface, `InMemoryKeyVault`, `FileKeyVault`, `KeystoreKeyVault`), minus `fingerprint()`/`Hex`, with atomic replace (6.1).
- new `auth/KeyAuthEngine.kt`: port of s1-key engine, no counter, plus `PairConfirm` verification path, plus `clearAddress(addr)` (6.4), called only by `AuthGate.onPairingRead` when it binds.
- new `ble/IdleConnectionPolicy.kt`: pure class (no `android.bluetooth`) that cancels a connection with no verified command and no bound pairing session 10 s after connect (6.6). Takes the scope, an injectable `delayFn`, an `isActive(addr)` predicate and a `cancel(addr)` action, so it is JVM-testable.
- new `auth/PairingSession.kt`: pure Kotlin window state (pending key, deadline, bound address).
- new `ble/AdvertTokenTracker.kt`: pure class holding `currentToken` and the state each start advertised; `isCurrent(token)` and `stateOf(token)`. `BleGattServerManager` creates one `AdvertiseCallback` per start and consults it, so the "ignore stale start" rule (section 5 step 3) is JVM-testable.
- new `auth/AuthGate.kt`: one pure class that the GATT callbacks call (`onChallengeRead`, `onPairingRead`, `onCommandWrite`, `onDisconnect`, `isActive`, `snapshot`). All decisions live here so they are unit-testable without `android.bluetooth`.
- `ble/BleGattServerManager.kt`: add the two characteristics, route reads/writes through `AuthGate`, reply with the real result before running the command, build the advertisement with the manufacturer data, restart advertising when the window opens/closes or the key changes. Own an `IdleConnectionPolicy`: call `onConnect(addr)` for each accepted connection (not for the ones cancelled by the `MAX_CONNECTIONS` check) and `onDisconnect(addr)` in the disconnect callback. Use its existing `scope` field (`Dispatchers.Default`) for the deadline and idle coroutines; do not add a new scope.
- `ble/BleKeyService.kt`: add `ACTION_PAIR` and the seam `shouldOpenPairing(action)`; only that action opens the window, and `gattManager.start()` must succeed before `beginPairing()` (section 5 step 2). `buildNotification(pairingOpen: Boolean)` takes the flag; the `onState` callback (6.4a) reads `gate.snapshot()` and then calls `NotificationManager.notify(NOTIFICATION_ID, buildNotification(snapshot.pairingOpen))`; default text is the normal listening text, "Pairing mode" text only while `pairingOpen` is true.
- `ui/S1KeyLiteViewModel.kt`: `onPair()` sends `ACTION_PAIR`.
- `model/LiteUiState.kt`, `LiteCommandCenter.kt`: add `keyProvisioned`, `pairingOpen`; `paired` becomes `keyProvisioned`. `CommandCenter.updateBle()` gains the two fields.
- `MainActivity.kt`: `pairingText()` uses the new fields; remove the "TEST BUILD — NOT SECURE" banner row (it would be false). The implementer greps for the `test_build_banner` tag and `TEST_BUILD_BANNER` in tests and removes those assertions. This is the only visible UI change. No new screens.
- Do not touch `bridge/*`, `LiteCommandCenter` execute wiring, `TestSequenceRunner.kt`.

esp32-key-remote:

- `src/config.h`: UUIDs, opcodes, advert constants, sizes, timeouts.
- new `src/auth.h` / `src/auth.cpp`: `hmacTag()`, `keyHint()`, load/store key in NVS. Pure functions, no BLE.
- `src/main.cpp`: restructure `connectAndRun()` into the attempt unit, fix `sendCommand()`, rewrite `runPairing()`, change "havePeer" to "haveKey".
- `README.md`: replace the "no authentication" text and the pairing and troubleshooting sections.

## 3. Question 1: how the key moves, and why

### Option (a): LE bonding / LE Secure Connections as transport

NimBLE-Arduino 2.6.1 supports it (section 1). Android does not allow it to be headless. For an incoming pairing request that uses Just Works, AOSP raises a user-visible pairing confirmation (`BluetoothDevice.ACTION_PAIRING_REQUEST`, variant `PAIRING_VARIANT_CONSENT`), and confirming it programmatically (`setPairingConfirmation`) needs the `BLUETOOTH_PRIVILEGED` permission, which a sideloaded app cannot hold. The scooter app runs unattended in the background and cannot dismiss a dialog. Numeric Comparison needs a human on both ends, which the fob (no display) cannot provide. Which pairing mode matters. LE Legacy Just Works uses TK = 0 and is recoverable from a sniffed pairing (Mike Ryan, "Bluetooth: With Low Energy Comes Low Security", USENIX WOOT 2013; the `crackle` tool). **LE Secure Connections Just Works uses ECDH and does resist passive sniffing**, which is the main residual weakness of (b) (section 12). NimBLE-Arduino 2.6.1 has `CONFIG_BT_NIMBLE_SM_SC 1` (section 1) and Android 10 supports LE Secure Connections, so a bonded design would not lose to (b) on passive sniffing. It is also exposed to an active man-in-the-middle, because Just Works does no authentication.

(a) is rejected for one reason only: the AOSP consent dialog for an incoming Just Works bond that a headless app cannot dismiss. **This is unverified on the owner's head unit** (section 1). If that head unit auto-accepts incoming bonds, (a) would close the passive-sniffing gap and becomes the follow-up to consider, alongside ECDH (c). Section 12 and section 15 item 7 repeat this.

### Option (b): key in the clear inside a short, app-gated window (chosen)

Precedent for the same trust model:
Citation status (review finding 8): this step has no web access, so the items below could not be checked. The unspecific garage-opener bullet is dropped. The remaining items are kept only as background for the decision, each limited to the claim I am confident of, and **the implementation report must not quote them to the owner as verified**. The decision rests on the code-level facts in section 1 and on the threat model in section 12, not on these references.

- Microchip KeeLoq receivers (HCS-series) use "learn" procedures in which the receiver stores identity or seed material taken from the remote's transmission during learn mode (Microchip KeeLoq application notes). Same gate: the receiver is put in learn mode by hand.
- Zigbee Home Automation joining: the network key is delivered during the permit-join window, protected only by a well-known default trust-center link key, so it is open to anyone listening during the window (Zigbee specification and published security analyses).
- BLE itself: LE Legacy Just Works, above.

Why chosen: it works on a headless app, needs no new dependency, and uses only the existing gestures. The gate is physical presence: **the Pair button is on the scooter's own touchscreen**, so opening the window requires someone at the scooter. This is the "learn mode entered by hand" pattern.

Hardening added over the plain precedent, all cheap:

1. The window is opened only by a UI tap (`ACTION_PAIR`), never by boot, sticky restart, or a BLE write. It lasts 30 s and closes on first successful confirm.
2. The advertisement carries a "pairing window open" flag, so the fob in pairing mode only connects to a scooter that is actually in the window. This also stops the fob from pairing against a second, non-pairing scooter that is nearer.
3. The key is generated fresh at the Pair tap, held in memory only, and **committed only after the fob proves possession** (key confirmation). A failed or aborted ceremony changes nothing on either side. An existing working key is never destroyed by a failed re-pair.
4. The first connection that reads the key binds the session; reads and the confirm from other addresses are refused until it disconnects **or until 5 s pass after `boundAtMs` without a valid `0x70` from that address** (the fob needs under 1 s). `boundAtMs` is the time of the FIRST `Pairing` read that created the bind. Later reads from the bound address (a 33-byte read at default MTU 23 is two read requests) never refresh it. Creating the bind also clears that address's engine state (`clearAddress`, 6.4), so a fob that was locked out or rate limited on this app can still pair (review 4, finding 1). On the timeout the bind is released and the window stays open for the remaining time, so a bystander who reads once and holds the connection cannot block the fob (review finding 7). The check is lazy and runs under the gate lock at the start of `onPairingRead` and `onCommandWrite` (`if bound && now - boundAtMs > 5000 -> unbind, engine.onDisconnect(boundAddr)`), so it needs no extra coroutine and no clock thread. The bystander's later `0x70` from the released address gets `0x83`.

### Option (c): app-layer ephemeral ECDH (P-256) on top of (b): deferred

Android 10 JCA supports secp256r1 `KeyAgreement`, mbedTLS on the C6 supports ECDH. It would defeat a **passive** sniffer (an attacker would have to actively man-in-the-middle the window) at the cost of 65-byte uncompressed public keys in both directions, which means MTU exchange or long writes, prepared-write handling in `onCharacteristicWriteRequest` (currently rejected), a second round trip, and more untestable-on-this-machine code. The owner asked for simple and reliable, and this machine can compile but not exercise the fob. Decision: not now. It is the first item to add if the owner's threat model includes someone sniffing the pairing moment. The `Pairing` characteristic is versioned (first byte) so it can be upgraded without breaking paired fobs.

## 4. BLE layout

### 4.1 GATT service `4F4C4131-0001-4B45-5900-533150524F00` (unchanged UUID)

| Characteristic | UUID | Props | Format | Notes |
|---|---|---|---|---|
| Challenge (new) | `4F4C4131-0002-4B45-5900-533150524F00` | READ | 16 bytes, the nonce | Each read at offset 0 issues a new nonce for this connection and replaces any unused one. A read at offset != 0 returns `GATT_INVALID_OFFSET` and neither issues nor replaces a nonce (the manager checks the offset before calling `AuthGate.onChallengeRead`). Any client may read. Rate limited (6.2). Returns 16 zero bytes when limited. |
| Command (changed) | `4F4C4131-0003-4B45-5900-533150524F00` | WRITE (with response) | 17 bytes: `opcode(1) || tag(16)` | Exactly 17 bytes at offset 0. Fits the default ATT MTU of 23 (20 usable), so the normal path still skips MTU exchange. |
| Status (unchanged) | `...0004...` | READ, NOTIFY | 8 bytes | Unchanged. Not read by the fob. |
| Pairing (new) | `4F4C4131-0005-4B45-5900-533150524F00` | READ | 33 bytes: `version(1)=0x01 || key(32)` | Only served while the window is confirmed open (advert with state `0x11` started successfully), only to the bound address. Otherwise ATT error `GATT_READ_NOT_PERMITTED`. Reads support offsets (long read), same code shape as the Status read. |

Opcodes: `0x01` unlock, `0x02` lock, `0x05` boot (unchanged). `0x70` = PAIR_CONFIRM, valid only while the window is confirmed open (section 5, step 3) and only for the bound address; it is not a `RemoteOp` and cannot reach `CommandCenter`.

### 4.2 Advertisement

Connectable, LOW_LATENCY, as today. Advertise data: flags (3 bytes, added by Android for a connectable advert) + service UUID (length 1 + type 1 + 16 = 18 bytes) + manufacturer data (8 bytes, below) = **29 of 31 bytes**, a 2-byte margin. Device name stays in the scan response only. The code sets `setIncludeTxPowerLevel(false)` explicitly so Android adds no further field.

Manufacturer data, company ID `0xFFFF` (reserved for internal/testing use). The payload after the company ID is one state byte, then a 3-byte hint only in state `0x10`:

- `0x10` = normal, key present, followed by the 3-byte hint
- `0x11` = pairing window open, no hint
- `0x12` = normal, no key provisioned, no hint

Rule used everywhere (7.3, section 10): the hint is present if and only if the state byte is `0x10`.

Size of the manufacturer AD structure, worst case (state `0x10`): length(1) + type `0xFF`(1) + company ID(2) + state(1) + hint(3) = 8 bytes. Review finding 2 asked for 29 total with a 4-byte hint; the arithmetic for a 4-byte hint is 9 bytes and 30 total, so I shortened the hint to 3 bytes to reach 29. Three bytes (24 bits) separate a household's few scooters (collision chance about 1 in 16 million per pair); the hint is for disambiguation, not security. A `ProtocolTest` asserts that the built advert data including flags is at most 29 bytes, so growth fails a test and not the device.

`hint = HMAC-SHA256(key, "S1L1-HINT")[0..2]` (3 bytes). It lets a fob choose its own scooter among several in range (reliability for two-scooter households) without a connect. It is not secret; 24 bits of a keyed MAC output leak nothing useful about a 256-bit key. Cost: a stable 3-byte identifier visible in advertisements, which lets someone with a scanner recognize "the same scooter" across address rotations. Accepted: a parked scooter is visible anyway, and the service UUID already marks the device as an S1 Key Lite.

Fallback if `onStartFailure` returns `ADVERTISE_FAILED_DATA_TOO_LARGE`: restart advertising without manufacturer data. The fob rule "absent manufacturer data means accept" (7.3) keeps normal presses working, with the multi-scooter disambiguation lost. The pairing filter cannot work without the state byte, so in that fallback pairing is unavailable (section 5 step 3 handles this as a pairing start failure). This is not expected at 29 bytes.

Advertising restarts on: window opens, window closes, key committed or replaced (hint changes), and as today after each disconnect.

## 5. The pairing ceremony, step by step

Constants: `PAIRING_WINDOW_MS = 30_000` (app), fob scan window 12 s (existing `PAIRING_SCAN_TIMEOUT_MS`), fob hold 5 s (existing). Practical rule for the README: hold Lock within about 13 s after tapping Pair (5 s hold plus 12 s scan must start inside 30 s).

**Scooter app**

1. User taps Pair. `S1KeyLiteViewModel.onPair()` calls `BleKeyService.startService(ctx, ACTION_PAIR)`.
2. `BleKeyService.onStartCommand` uses the seam `fun shouldOpenPairing(action: String?): Boolean = action == ACTION_PAIR` (top-level in `BleKeyService.kt`, unit-tested directly). On true it starts the foreground service if needed, then calls `gattManager.start()` **first**. If `start()` returns false (no adapter, Bluetooth off, advertiser null), it skips `beginPairing()`, sets `bleError = "Pairing unavailable: <reason>"` and stops. Otherwise it calls `AuthGate.beginPairing()`, which returns false on failure:
   - generates `pendingKey = SecureRandom 32 bytes` (rejects an all-zero result, regenerates),
   - sets `deadline = now + 30 000` (counted from this call), clears any previous session and bound address,
   - arms the state internally (`armed = true`). It does **not** set the UI field `pairingOpen` yet. After it returns true the service calls `gattManager.restartAdvertising()`.
3. **Advertised state is derived, never passed.** `AuthGate.advertState(): Int` returns `0x11` if `armed` (from `beginPairing()` until `endPairing()`), else `0x10` if `keyProvisioned`, else `0x12`. `BleGattServerManager.startAdvertising()` reads `advertState()` and `currentHint()` on **every** call: the Pair tap, the 300 ms restart after any disconnect, the retry backoff, the deadline and the commit. So while the window is armed, every advert on the air is `0x11`, including after an unrelated client connects and disconnects or the fob's own link drops before the confirm. The fob can reconnect and retry inside the window.
   - **Per-start callback token.** Each `startAdvertising()` builds a fresh `AdvertiseCallback` object, stores it in `currentCallback`, and captures the `advertisedState` it started with. Both `onStartSuccess` and `onStartFailure` begin with `if (this !== currentCallback) return`, so a success from a superseded start (for example a normal-state advert started just before the Pair tap) is ignored and cannot open the window. `stopAdvertising` is called with the previous callback before the new start.
   - `onStartSuccess` with `advertisedState == 0x11` calls `AuthGate.onAdvertisingConfirmed()`, which sets `pairingOpen = true` through `onState`. The Pairing characteristic is not served and `0x70` is refused until this confirmation, so a window that nobody can see is never open. `onAdvertisingConfirmed()` is a no-op if `armed` is already false.
   - `onStartFailure` for a `0x11` advert (any code, including `DATA_TOO_LARGE`), or Bluetooth turning off during the window, calls `AuthGate.endPairing()` (zeroes `pendingKey`, `armed = false`, `pairingOpen = false`) and sets `bleError = "Pairing unavailable: <reason>"`. The old key is untouched. The manager then restarts advertising in the state `advertState()` now returns.
   - Notification text: `onState` runs the serialized wiring in 6.4a, which reads `gate.snapshot()` and then calls `NotificationManager.notify(NOTIFICATION_ID, buildNotification(snapshot.pairingOpen))`. The default text is the normal listening text; "Pairing mode: waiting for the ESP32 key" is shown only while `pairingOpen` is true.
4. **The deadline is enforced inside `AuthGate`, not by a timer.** `AuthGate` has a private `expireIfDue()` that every public method calls first, while holding the gate lock:
   ```kotlin
   private fun expireIfDue() {
       if (armed && clock() >= deadline) { zeroPending(); armed = false; pairingOpen = false; boundAddr = null; stateChanged = true }
   }
   ```
   When `stateChanged` is set, the method that noticed it fires `onState` after releasing the lock (6.4a). So once 30 s have passed, `onPairingRead` returns `Denied`, a `0x70` write returns `0x83` and `advertState()` returns `0x10` or `0x12`, even if no coroutine ever ran. The 5 s bind timeout uses the same lazy mechanism (section 3, hardening 4).
   The manager has a convenience coroutine only to restart the advert promptly: `BleGattServerManager.beginPairingWindow()` does `deadlineJob?.cancel(); deadlineJob = scope.launch { delay(30_000); gate.endPairing(); restartAdvertising() }`, where `scope` is the manager's existing `scope` field (`CoroutineScope(SupervisorJob() + Dispatchers.Default)`), not a new scope. `endPairing()` is thread-safe under the gate lock, so the main dispatcher is not needed. `deadlineJob` is cancelled in `stop()`. A cancelled or lost coroutine, a Bluetooth off/on cycle or `stop()` therefore cannot extend the window: the worst case is that the advert keeps saying `0x11` until the next `startAdvertising()`, while the gate already refuses the key and `0x70`. `startAdvertising()` calls `advertState()`, which runs `expireIfDue()`, so the next restart (any disconnect, 300 ms later) corrects the advert. `stop()` also calls `gate.endPairing()`. Commit calls `endPairing()` as in step 11.

**Fob**

5. User holds Lock 5 s (or first boot with no key, or any press with no key). Existing state machine in `waitLockHold()` is unchanged; the "havePeer" tests become "haveKey".
6. `runPairing()`: scan up to 12 s, LED 2 Hz (existing). Scan callback accepts only a device that advertises the service UUID **and** has manufacturer data whose company ID is `FF FF` and whose state byte is `0x11`. Takes the first match.
7. Connect to it with `exchangeMTU = true` (pairing is rare, so the extra round trip is fine) and the usual `CONNECT_TIMEOUT_MS`. Look up the service.
8. Read `Pairing` characteristic. App side (`onPairingRead`): window open and (no bound address or same address) gives the 33 bytes and binds the address; otherwise `GATT_READ_NOT_PERMITTED`. Fob validates: length 33, byte 0 equals `0x01`, key not all zero. Otherwise abort, no state changed.
9. Read `Challenge` (16 bytes). App issues a nonce for this connection.
10. Fob computes `tag = HMAC(key, "S1L1" || nonce || 0x70)[0..15]` and writes `0x70 || tag` (17 bytes) to `Command`, with response.
11. App `onCommandWrite` for opcode `0x70`: requires window open and address equals bound address, consumes the nonce, verifies with `pendingKey`. On success, in this order: (1) `vault.provision(pendingKey)` (atomic replace, 6.1), (2) reset engine state for the new key (all per-address strike/lockout/nonce state cleared), (3) `endPairing()`, `keyProvisioned = true`, (4) reply `GATT_SUCCESS`. If step (1) fails, reply `0x85 STORE_FAILED` and keep the window open for the remaining time. The commit happens **before** the reply so the failure mode is "app paired, fob not" (recovered by Pair again), never "fob paired, app not".
12. Fob gets write success: stores key (`putBytes("k", key, 32)`, must return 32), then `savePeer(addr)` (existing). LED OK. If the write fails, nothing is stored; LED fail. The old key and old address stay in NVS. Fob disconnects and sleeps.
13. App's disconnect callback restarts advertising in the state given by `advertState()`: `0x11` if the window is still armed (an unrelated disconnect or a dropped fob link before the confirm), otherwise `0x10` with the new hint after a commit.

The key bytes exist on the app only in memory (`pendingKey`, zeroed on end) until step 11, and on the fob only in RAM until step 12.

## 6. Normal operation

### 6.1 Key storage

**App.** `KeystoreKeyVault` as in s1-key: `KeyStore.setEntry(ALIAS "s1key_lite_hmac_v1", SecretKeyEntry(HmacSHA256), KeyProtection(PURPOSE_SIGN, DIGEST_SHA256))`, then a test `Mac.init` to prove it works on this vendor build, else file fallback `filesDir/s1key.bin`. Callers get a `Mac`, never the bytes. Two changes from s1-key for atomicity (s1-key's `provision()` calls `wipe()` first, which would destroy a working key if the new one then fails to store):

- Keystore path: `setEntry` with the same alias overwrites. Only after the test `Mac.init` passes, delete the fallback file.
- Fallback path: write `s1key.bin.tmp`, `renameTo(s1key.bin)` (same directory, so atomic on the filesystem), then delete the Keystore alias. If either step fails, the previous key is still in place and `provision()` returns false.

No UI reads the key. `allowBackup="false"` and the extraction rules already exclude it, which also keeps one key from being cloned onto a second head unit via backup restore (that would break "two scooters must not cross-unlock").

**Fob.** NVS namespace `s1key`: `k` = 32-byte blob (new), `addr` and `type` (existing). Plaintext flash, no flash encryption, no secure boot (verified section 1). Anyone with USB access to the fob can read the key. That is the realistic bar for a $5 board and is stated in the threat model. A firmware reflash that does not erase NVS keeps the key.

### 6.2 Challenge-response and rate limiting

Behavior ported from s1-key `KeyAuthEngine`; signature and tag size differ as in 6.3 and 6.4 (no vault or counter store in the constructor, `verify(addr, opcode, tag, mac)` instead of `verify(address, payload)`, 16-byte tag instead of 15, no counter). The behavior is: 16-byte `SecureRandom` nonce, one slot per remote address, TTL 15 s, removed on first verify attempt whatever the outcome, removed on disconnect; per-address 10 issues/60 s, global 120/60 s with a trusted-address exemption (an address that verified in the last 24 h); 5 strikes start a lockout of 30 s doubling to 10 min, reset after 24 h; strikes counted for `AUTH_FAILED` and `REPLAY_REJECTED`; `MessageDigest.isEqual` for the compare. Limits of the per-address scheme are the same as documented in s1-key `design.md` section 4.2 (an attacker who copies the fob's address can lock that address out; accepted there, accepted here). The fob uses its public BLE address (verified in section 1: NimBLE-Arduino 2.6.1 defaults to `BLE_OWN_ADDR_PUBLIC` and the code never changes it), so the app sees a stable identity for it.

`MAX_CONNECTIONS = 4` stays.

### 6.3 Tag format, and why there is no counter

`tag = HMAC-SHA256(key, "S1L1" || nonce16 || opcode1)` truncated to the first 16 bytes. 16 bytes (128 bits) is at the RFC 2104 floor of half the hash length and is far past online-guessing range under the strike limits. The `"S1L1"` prefix is the domain separator (s1 used `"S1K1"`, so a tag from the old app cannot be reused).

s1-key also signs a persisted monotonic counter. The reasons it existed there were an ESP32 that generated the counter (needs an NVS write per press, a counter-loss resync problem, section 4.6 of that design) and defense in depth. Here the server picks the nonce, consumes it on first use, and bounds it to one connection and 15 s. A captured (nonce, tag) pair is useless because the nonce is gone. A counter would add nothing against a replay and would add one flash write per press on the fob, an unrecoverable desync case, and a persisted store on the app that the retry flow would have to keep consistent. Decision: drop it. This deviates from the brief's wording ("nonce plus persisted counter") on purpose; the review should check the reasoning. If the reviewer wants it back, the cost is a 4-byte field in the payload (21 bytes, which exceeds the 20 usable bytes of the default MTU 23, so every press would need an MTU exchange), an NVS write before each attempt on the fob, and the s1-key `commit()` ordering on the app.

### 6.4 Interfaces (package `com.example.s1keylite.auth`)

All decision logic is pure Kotlin with injected clock, randomness and vault, so it runs in JVM unit tests with no `android.bluetooth`.

```kotlin
interface KeyVault {                       // ported from s1-key, fingerprint()/Hex removed
    fun isProvisioned(): Boolean           // true only if a test Mac.init succeeds
    fun provision(key: ByteArray): Boolean // size 32, not all zero; atomic replace (6.1); false = old key intact
    fun newMac(): Mac?                     // initialised HmacSHA256, or null if no key / unusable
    fun wipe()
}

enum class VerifyResult { OK, AUTH_FAILED, REPLAY_REJECTED, RATE_LIMITED }   // ATT 0x80, 0x81, 0x82, and none for OK

class KeyAuthEngine(
    private val clock: () -> Long,           // monotonic ms (SystemClock.elapsedRealtime in production)
    private val rng: SecureRandom,
) {
    fun issueChallenge(addr: String): ByteArray           // 16 bytes; 16 zero bytes when rate limited (s1-key contract, never null)
    fun verify(addr: String, opcode: Int, tag: ByteArray, mac: Mac): VerifyResult   // caller supplies the Mac
    fun onDisconnect(addr: String)                        // drops the nonce slot
    fun reset()                                           // clears nonces, strikes, lockouts, trusted map (called on key commit)
    fun clearAddress(addr: String)                        // @Synchronized. Drops strikes, lockout, issue history and the nonce slot for that one address.
                                                          // Leaves other addresses, the global issue counter and the trusted map untouched.
}
```

`verify()` removes the nonce slot before computing anything. It never touches a vault: for a normal opcode `AuthGate` passes `vault.newMac()`, for `0x70` it builds a `Mac` from `pendingKey`. The engine therefore does not need to know about `pendingKey`.

```kotlin
sealed interface GateResult {                 // maps 1:1 to the ATT reply in BleGattServerManager
    data class Ok(val run: RemoteOp?) : GateResult   // run != null: send GATT_SUCCESS, then start center.runCommand(run)
    data class Rejected(val att: Int, val strike: Boolean, val lockoutStarted: Boolean) : GateResult
    // att is one of: GATT_INVALID_ATTRIBUTE_LENGTH, GATT_INVALID_OFFSET, GATT_REQUEST_NOT_SUPPORTED, 0x80..0x83, 0x85.
    // lockoutStarted => the manager calls cancelConnection(device) after replying.
}

sealed interface PairingRead {
    data class Data(val bytes: ByteArray) : PairingRead   // 33 bytes: 0x01 || key (offset applied by the manager like the Status read)
    object Denied : PairingRead                           // GATT_READ_NOT_PERMITTED
}

class AuthGate(
    private val vault: KeyVault,
    private val engine: KeyAuthEngine,
    private val clock: () -> Long,
    private val rng: SecureRandom,
    private val onState: () -> Unit,   // "state changed" trigger only, carries no values; wiring in 6.4a
) {
    fun beginPairing(): Boolean                       // generates pendingKey, sets armed = true, arms the 30 s deadline; pairingOpen stays false
    fun onAdvertisingConfirmed()                      // from the current-token onStartSuccess of a 0x11 advert; if armed, pairingOpen = true and onState
    fun endPairing()                                  // zeroes pendingKey, armed = false, clears bound address, onState(…, false)
    fun advertState(): Int                            // 0x11 if armed, else 0x10 if key usable, else 0x12; read by startAdvertising() on every call
    fun isPairing(): Boolean                          // armed
    fun onChallengeRead(addr: String): ByteArray      // 16 bytes, zeros when limited
    fun onPairingRead(addr: String): PairingRead      // window confirmed open and (unbound or same addr) -> Data and bind.
                                                      // Creating the bind (first read only) sets boundAtMs = clock() and calls
                                                      // engine.clearAddress(addr) under the gate lock. Later reads by the bound
                                                      // address change neither boundAtMs nor engine state.
    fun isActive(addr: String): Boolean               // verified on this connection OR currently bound; runs expireIfDue() and the bind timeout first. Used by IdleConnectionPolicy
    fun snapshot(): GateSnapshot                      // locked read of (keyProvisioned, pairingOpen), runs expireIfDue() first
    fun onCommandWrite(addr: String, value: ByteArray): GateResult   // steps below
    fun onDisconnect(addr: String)                    // engine.onDisconnect; unbinds if it was the bound address; forgets the connection's "verified" mark
    fun currentHint(): ByteArray?                     // 3 bytes, or null when no key; used by the advert builder
}
```

`AuthGate` has no scope or timer. Its deadline (`deadline = clock() + 30_000` set in `beginPairing()`) and the 5 s bind timeout are checked lazily by `expireIfDue()` and the bind check at the start of each public method (section 5 step 4), so enforcement does not depend on any coroutine. `pendingKey` is a private `ByteArray?` inside `AuthGate`, zeroed with `fill(0)` in `endPairing()` and in `expireIfDue()`. `AuthGate` is created once per `BleGattServerManager`. `BleGattServerManager` is the only caller; it holds no auth logic of its own. `onState` is invoked on every change of `keyProvisioned` or `pairingOpen`. It carries no values; the service wires it as in 6.4a (a serialized `gate.snapshot()` read). The clock is `SystemClock.elapsedRealtime()` in production and a fake in tests; `rng` is `SecureRandom()` in production and a seeded subclass in tests.

### 6.4a Thread safety (review finding 2)

Callers run on several threads: Binder threads (GATT read, write, connection-state callbacks), the main thread (`beginPairing()` from `onStartCommand`), a coroutine (30 s deadline and the 5 s bind timeout), and the advertiser callback thread. Rules:

- `KeyAuthEngine` keeps `@Synchronized` on every public method, as in s1-key. It is ported with that annotation intact.
- `AuthGate` owns one `private val lock = Any()` and wraps the body of **every** public method in `synchronized(lock)`, calling `expireIfDue()` first: `beginPairing`, `onAdvertisingConfirmed`, `endPairing`, `advertState`, `isPairing`, `onChallengeRead`, `onPairingRead`, `onCommandWrite`, `onDisconnect`, `currentHint`. The manager's deadline coroutine calls `endPairing()` through the public method, so it takes the same lock; there is no bind-timeout coroutine. `pendingKey`, `armed`, `pairingOpen`, the bound address, the read timestamp and the deadline are read and written only under `lock`.
- Lock order is always `AuthGate.lock` then `KeyAuthEngine` (its own monitor). The engine never calls back into the gate, so there is no inversion.
- `onState` is invoked **after** the gate lock is released, because the callback touches `CommandCenter` and `NotificationManager`. It passes no values. Two threads can fire it concurrently, and a value passed through it could be delivered out of order (`(false,false)` after `(false,true)`), leaving the UI wrong. So the service wires it as: `val uiLock = Any(); gate = AuthGate(..., onState = { synchronized(uiLock) { val s = gate.snapshot(); center.updateBle(keyProvisioned = s.keyProvisioned, pairingOpen = s.pairingOpen); notificationManager.notify(NOTIFICATION_ID, buildNotification(s.pairingOpen)) } })`. The snapshot is read inside `uiLock`, so the last callback to run always publishes the current gate state. Lock order is `uiLock` then `AuthGate.lock` (inside `snapshot()`). The gate never calls `onState` while holding its own lock, so there is no inversion. `GateSnapshot` is `data class GateSnapshot(val keyProvisioned: Boolean, val pairingOpen: Boolean)`.
- `engine.clearAddress(addr)` is called from `onPairingRead` inside `synchronized(lock)`, so the order is gate lock then engine monitor, as above. Binding and clearing are one atomic step.
- `isActive(addr)` is called by `IdleConnectionPolicy` from a coroutine; it takes the gate lock like every other public method.
- Consequence: `endPairing()` cannot zero `pendingKey` while `onCommandWrite` is inside a 0x70 verify; whichever takes the lock first wins. If `endPairing()` wins, the 0x70 write sees `armed == false` and returns `0x83`. Two concurrent `Pairing` reads cannot both bind: the second sees the bound address and gets `Denied`.
- The Android GATT write callback must not block on the gate beyond these short critical sections. The vault `provision` (Keystore or file I/O) runs inside the lock for the 0x70 commit on purpose, so the commit and `endPairing()` are atomic with respect to other callers. It happens once per ceremony.

### 6.5 Verification order in `AuthGate.onCommandWrite(address, bytes)`

1. Length is 17 and offset 0 (the GATT callback checks offset and prepared-write before calling the gate and returns `GATT_INVALID_OFFSET`; the gate returns `GATT_INVALID_ATTRIBUTE_LENGTH`). Opcode must be 0x01, 0x02, 0x05, or 0x70 (0x70 only with window confirmed open and address equal to the bound address; otherwise `0x83 NOT_PAIRED`). No strike.
2. Normal opcodes: key provisioned, else `0x83 NOT_PAIRED`. No strike.
3. Address lockout check, else `0x82 RATE_LIMITED`. No strike. This applies to `0x70` as well, but an address that bound the pairing session through `onPairingRead` had its lockout, strikes and issue history cleared at bind time (`clearAddress`), so it passes this check. A locked-out address that has not bound (a bystander) stays locked out during the window, and its `0x70` is refused at step 1 anyway.
4. Take and remove the nonce; missing or expired gives `0x81 REPLAY_REJECTED` and a strike.
5. Compute tag with the vault key (or `pendingKey` for 0x70), constant-time compare; mismatch gives `0x80 AUTH_FAILED` and a strike.
6. Success: reset strikes, mark trusted, and mark this connection verified in the gate (a `verifiedConnections` set, removed in `onDisconnect`), which `isActive()` reads (6.6).
7. For normal opcodes: `center.runCommand(op)` is started on `center.scope` **after** the ATT reply `GATT_SUCCESS`, as today. The single-flight `Mutex.tryLock` stays in `CommandCenter`; a `BUSY` result still shows in Status and in `lastResultText` as today. (s1-key replied BUSY before consuming the nonce; here the nonce is already spent when the run lock is found taken, which only costs the fob an extra attempt and is not a strike. Not worth a pre-check across the `CommandCenter` boundary, which this task must not change.)
8. Pairing confirm: as in step 11 of section 5.

The reply is sent only after steps 1 to 6 so the fob can see the true result. Today's code replies success before anything is checked.

ATT application error codes (new in `Protocol.kt`): `0x80 AUTH_FAILED`, `0x81 REPLAY_REJECTED`, `0x82 RATE_LIMITED`, `0x83 NOT_PAIRED`, `0x85 STORE_FAILED`. (`0x84` is reserved, unused.)

### 6.6 Idle connection rule (connection-slot exhaustion, review 4 finding 2)

The existing manager cancels any connection beyond `MAX_CONNECTIONS = 4` and has no idle timeout, so an unauthenticated attacker in range could open and hold four connections and block the fob entirely. Mitigation chosen: option (a), an idle rule. Option (b), documentation only, is rejected because the fix is about 25 lines and testable.

```kotlin
class IdleConnectionPolicy(
    private val scope: CoroutineScope,                 // the manager's existing scope (Dispatchers.Default)
    private val delayFn: suspend (Long) -> Unit,       // production: ::delay; tests: a fake that suspends until released
    private val isActive: (String) -> Boolean,         // production: gate::isActive
    private val cancel: (String) -> Unit,              // production: manager's cancelConnection for that device
    private val idleMs: Long = 10_000,
) {
    fun onConnect(addr: String)      // jobs[addr]?.cancel(); jobs[addr] = scope.launch { delayFn(idleMs); if (!isActive(addr)) cancel(addr) }
    fun onDisconnect(addr: String)   // jobs.remove(addr)?.cancel()
    fun clear()                      // cancels all; called from stop()
}
```

`jobs` is a `ConcurrentHashMap<String, Job>`. The rule: 10 s after connect, a connection that has no verified command on it and is not the bound pairing session is cancelled. `cancel(addr)` ends in the existing disconnect path (`onConnectionStateChange` with `STATE_DISCONNECTED`), which calls `gate.onDisconnect`, `policy.onDisconnect` and `restartAdvertisingSoon()`, so the slot is freed. The fob needs under 1 s per attempt (pairing under about 3 s with the MTU exchange), so a legitimate client is never cut off. The bound session is exempt only while it is bound: the 5 s bind timeout (section 3) releases it lazily inside `isActive()`, so a bystander who binds and holds is cancelled at 10 s. A connection that is verified once stays open; the fob disconnects itself right after the write, and the existing disconnect path cleans up. An attacker who sends bad writes only earns strikes and is cancelled at 10 s as well. An attacker who reconnects immediately after each cancel can still occupy slots, but each connection lasts at most 10 s and the attacker must keep four connections cycling, so the block becomes intermittent instead of permanent. This is a residual availability risk, listed in section 12. No unlock results.

## 7. Retry integration and the WriteFailed fix

### 7.1 Why the bug exists

`sendCommand()` treats `Link::WriteFailed` as "might have landed, never resend". With rotating Android addresses, a stored address can belong to a different or half-dead peer, so it connects but the characteristic write fails. The owner has deprioritized the no-resend caution for this test phase.

### 7.2 New structure

`connectAndRun()` becomes `runAttempt(addr, timeoutMs)`, one complete unit: connect; find the service and the `Challenge` and `Command` characteristics; read `Challenge` (must be exactly 16 bytes and not all zero); compute the tag from the key in RAM and the opcode; write 17 bytes with response; disconnect; delete the client. The result enum shrinks to three values, because the fob cannot tell why a connected attempt failed (section 1: `writeValue()` returns only `bool` and never sets `getLastError()`):

- `NotReached`: connect failed, or the service or a characteristic is missing.
- `Failed`: connected, but the challenge read returned false or a wrong-size or all-zero value, or the write returned false. This covers a link drop, a stale address that is a different device, a replay or rate-limit or not-paired rejection by the app, and a wrong key. The fob does not try to distinguish them.
- `Ok`.

`Link::WriteFailed` in the current code is renamed `Failed`. There is no `Rejected` value and no ATT-code logic on the fob.

`sendCommand(op, stored)`:

1. Attempt 1: `runAttempt(stored, DIRECT_CONNECT_TIMEOUT_MS)`. `Ok` returns true. Anything else continues. This is the bug fix: `Failed` now falls through to the rescan exactly as `NotReached` does.
2. `scanForScooter(RESCAN_TIMEOUT_MS, filter 7.3)`. No match returns false.
3. Attempt 2: `runAttempt(found, CONNECT_TIMEOUT_MS)`, a new client, a new connection, a **new `Challenge` read**, a new tag. `Ok` updates NVS if `found != stored`. Anything else returns false.

At most two attempts per press. Each attempt reads its own nonce, so a nonce is never reused across attempts; the app drops the first connection's nonce on disconnect. No key exchange is ever needed on a retry; the key sits in RAM from NVS for the whole press. Added cost per attempt is one 16-byte read, about one connection-interval round trip (7.5 to 15 ms) beyond the previous flow. Worst-case total is about 1 s + 0.3 s + 4 s + 2 s + 0.3 s, comfortably inside `HARD_DEADLINE_MS = 45 s`.

Consequences, stated plainly:

- A fob with a wrong or stale key (including the cross-unlock case, a fob paired to scooter A pressed near scooter B) is shown to the owner as "press failed" (LED fail) after two attempts. The fob cannot report "authentication rejected" as such. Authentication still fails on the app, which is what requirement 4 asks for.
- A wrong-key press costs **2 strikes** on the app (one per attempt) against the fob's address. Lockout starts at 5 strikes, so on the third wrong-key press. While locked out the app answers `0x82` and the fob again sees only `Failed`. The lockout then clears by time (30 s, doubling to 10 min).
- The app logs the true ATT code (`0x80` to `0x85`) for its own diagnosis and for unit tests. Nothing on the fob depends on it.
- If the owner later wants "no retry on auth rejection", the only supported way is a readable result characteristic on the app. This design does not add one; it is out of scope unless the owner asks.

Double-send caveat, accepted: if the write response is lost after the app executed the command, attempt 2 runs it again. Unlock and lock are idempotent; Boot may toggle twice. The owner accepted this for the test phase.

### 7.3 Scan filter on the fob

Normal mode accepts an advertiser if it advertises the service UUID and either (a) has manufacturer data with company ID `FF FF`, state byte `0x10`, and a 3-byte hint equal to the fob's `keyHint()`, or (b) has no manufacturer data (fallback case; relies on authentication to reject a wrong scooter). It skips state `0x11` (a scooter in its pairing window), state `0x12` (a scooter with no key), a `0x10` advert whose hint does not match (another scooter), and any manufacturer data it cannot parse. Passive scan keeps working, since the data is in the main advertisement.

### 7.4 Direct connect to a stale address

If the stored (stale) address now belongs to another S1 Key Lite scooter, attempt 1 connects, reads a nonce, signs, fails verification there (one strike for the fob's address on that scooter), and `Failed` triggers the rescan and attempt 2 against the correct scooter. Cost: one strike on the other scooter. This needs the other scooter's rotated address to collide with a stale one, which is unlikely, and it is bounded by the lockout. Accepted rather than adding a pre-connect hint check, which is impossible without a scan.
## 8. Fob changes in `main.cpp` (concrete)

- `haveKey = loadKey(key32)` replaces `havePeer` for deciding to pair. Old firmware's stored address without a key forces a pairing on the next press, which is the migration path.
- `auth.cpp`: `bool hmacTag(const uint8_t key[32], const uint8_t nonce[16], uint8_t op, uint8_t tag[16])` using `mbedtls_md_hmac(mbedtls_md_info_from_type(MBEDTLS_MD_SHA256), key, 32, msg, 4+16+1, full)`, copy first 16 bytes, zero `full` after; `void keyHint(key, uint8_t out[3])` using the label `"S1L1-HINT"`; `loadKey`, `saveKey` (read-back compare), `wipeKey`. Key buffers are plain stack arrays zeroed with `mbedtls_platform_zeroize` before return.
- `runPairing()` as in section 5 steps 6 to 12, with the extra scan filter and `exchangeMTU = true`.
- `goToSleep()`, `waitLockHold()`, button handling, LED helpers: untouched.

## 9. Error handling, per operation

| Operation | Failure | Class | Caller sees | Log |
|---|---|---|---|---|
| App `beginPairing` | `SecureRandom` throws | fatal for this tap | UI stays "Not paired"/old state; `bleError = "Pairing failed"` | WARN |
| App pairing advert: advertiser null, Bluetooth off, or `onStartFailure` for the `0x11` advert (also `DATA_TOO_LARGE`) | fatal for this tap | `endPairing()`: key zeroed, `pairingOpen` never true; `bleError = "Pairing unavailable: <reason>"`; old key intact | WARN |
| App `onPairingRead` | window closed, wrong address, already bound to another | recoverable | `GATT_READ_NOT_PERMITTED` | none (no spam) |
| App `onCommandWrite` bad length/offset/unknown opcode | recoverable | ATT `INVALID_ATTRIBUTE_LENGTH` / `INVALID_OFFSET` / `REQUEST_NOT_SUPPORTED` | none |
| App verify: missing/expired nonce | recoverable | `0x81`, strike | coalesced entry per 5 s |
| App verify: tag mismatch | recoverable | `0x80`, strike | same |
| App verify: locked out | recoverable | `0x82`, plus `cancelConnection` on lockout start | INFO "lockout started" |
| App verify: no key / window closed for 0x70 | recoverable | `0x83` | none |
| App `vault.provision` returns false at confirm | fatal for this ceremony, old key intact | `0x85`; window stays open until deadline | WARN, `bleError="Key storage failed"` |
| App `Mac.init` fails on a provisioned key at verify | fatal until re-pair | `0x83` | ERROR once |
| App command execution failure (CAN) | unchanged | Status frame as today | unchanged |
| Fob read of `Pairing`: wrong length/version/all-zero | fatal for this ceremony | LED fail, nothing stored | Serial |
| Fob challenge read wrong length or all-zero (app limited us) | recoverable | `Failed` result, one rescan and retry (7.2) | Serial |
| Fob challenge read or write returns false (link drop, stale address, wrong key, app rejection; indistinguishable on the fob) | recoverable once | one hint-filtered rescan and one full second attempt, then LED fail | Serial |
| Fob NVS `putBytes` returns != 32 | fatal for this ceremony | LED fail, old key kept | Serial |
| App-side ATT status (`0x80` to `0x85`) | app logs only | the fob never sees it (section 1) | App `Log.w`, coalesced. A wrong-key press costs 2 strikes (7.2). |
| App idle connection (no verified command, not bound, 10 s) | recoverable | `cancelConnection`; the client sees a disconnect | INFO, coalesced per 5 s |
| App `clearAddress` | cannot fail (in-memory map operations) | n/a | none |
| Fob hard hang | fatal | existing 45 s `esp_restart()` | none |

Logging rules: never log the key, nonce or tag on either side. App logs go to the existing `bleError`/state channel and `Log.w`/`Log.e`; there is no persistent log in lite. Fob logs go to Serial only, which is USB-visible and already carries addresses; keys are never printed.

## 10. Input validation

| Input | Rule | On failure |
|---|---|---|
| `Command` write | exactly 17 bytes, offset 0, not prepared; opcode in {01,02,05,70} | ATT error, no state change |
| `Pairing` read offset | `0..33` | `GATT_INVALID_OFFSET` |
| `Challenge` read | offset must be 0; any client; limited per 6.2 | offset != 0: `GATT_INVALID_OFFSET`, no nonce issued or replaced; limited: zero value |
| Pairing key (fob side) | 33 bytes, byte0 = 0x01, 32 non-zero-all bytes | abort ceremony |
| Challenge (fob side) | exactly 16 bytes, not all zero | treat as failed attempt |
| Advert manufacturer data (fob side) | company ID `FFFF`, state byte `0x10`, `0x11` or `0x12`; hint 3 bytes present iff state is `0x10`; any other length or state is ignored | skip device |
| Stored key (fob NVS) | blob length exactly 32 | treat as unpaired |
| Stored key (app vault) | `provision` rejects size != 32 and all-zero | false |

## 11. Invariants and who enforces them

- A key is committed on the app only after a valid confirm tag over a nonce the app issued. Owner: `AuthGate` (single place), because only the app can decide that the fob truly holds the key.
- A nonce is used at most once. Owner: `KeyAuthEngine.verify()` removes the slot before computing the tag. Not left to the GATT layer.
- The pairing window opens only from a UI tap. Owner: `BleKeyService.onStartCommand` (checks `intent?.action == ACTION_PAIR`); `AuthGate.beginPairing()` is the only public way to open it and is called only from there. Tests assert that a null intent, a boot start and a sticky restart leave `pairingOpen = false`.
- A failed ceremony leaves both sides' stored keys unchanged. App: `provision()` atomicity (6.1). Fob: key saved only after write success.
- Two pairings never share a key. Owner: `beginPairing()` generates from `SecureRandom` every time; nothing caches keys.
- Normal opcodes never run without a verified tag. Owner: `AuthGate` is the only caller of `center.runCommand` from the BLE path; the GATT callback does not call it directly.
- The `bridge/*` CAN pipeline is untouched. Owner: review of the diff.

## 12. What this protects against, and what it does not

**Protects against**

- A stranger with nRF Connect or the old firmware who connects at any time except the pairing window: cannot run a command. The attacker needs a valid 128-bit tag. Online guessing is bounded by the global challenge-issue limit (120 per 60 s, 6.2) and is computationally infeasible at 2^-128 per try. The per-address strikes and lockout only slow an attacker who keeps one address: a BLE central can pick a new random address per connection, so they do not bind a deliberate attacker and I do not rely on them for that.
- Replaying a recorded command: the nonce is consumed on first use and expires in 15 s; each connection gets its own.
- Cross-unlock: scooter A's app and scooter B's app hold different random keys, so a fob paired to A fails authentication (`0x80`) on B. Where the hint matches in the advertisement the fob will not even connect to B. Two paired sets coexist.
- A failed or interrupted pairing leaving the owner worse off than before.
- Accidental pairing by bystanders: the window needs a tap on the scooter's screen and lasts 30 s.

**Does not protect against**

- **Passive sniffing of the pairing ceremony.** The key crosses the air unencrypted for about a second once per pairing. Someone with a BLE sniffer in range at that moment, and who captures the connection (the connection-follow works on legacy advertising, as with `crackle`-style tooling), gets the key and can unlock the scooter indefinitely until the next re-pair. This is the accepted trade of option (b), same exposure as LE Legacy Just Works. Mitigation available later: ECDH hardening (3.c). If the owner's head unit turns out to auto-accept incoming bonds (untested, section 1), LE Secure Connections bonding (3.a) would also close this gap, because LESC Just Works resists passive sniffing (it remains open to an active man-in-the-middle).
- **Denial of pairing by a bystander.** Someone in range who reads `Pairing` first binds the session. The bind is released after 5 s without a valid confirm (section 3, hardening 4), so one holder cannot block the fob for the window. An attacker who reconnects and re-reads every 5 s can still keep winning the bind and deny pairing for 30 s. Nuisance only; the owner taps Pair again. Such an attacker is also the one who gets the key (next bullet).
- **Active takeover during the window.** An attacker within range who connects first during the 30 s, reads the key, and sends a valid confirm, becomes the paired party; the owner's fob then fails to pair (visible: 5 fast blinks) and the app says "Paired" with the attacker's key. The owner notices that the real fob fails and re-pairs. Requires the attacker to be in range exactly while the owner is pairing.
- **Re-pair by someone with the scooter screen.** Anyone who can tap Pair on the unlocked head unit can enrol a new fob and the old fob stops working. Physical access to the screen already means access to the Unlock button.
- **Fob theft or USB access.** The key is plaintext in NVS flash; no flash encryption or secure boot. A stolen fob works until the owner re-pairs the app (which also invalidates the thief's copy, because re-pairing replaces the key). There is no lost-fob revocation other than re-pair.
- **Rooted or compromised head unit.** Keystore protects the key from other apps, not from root. The file fallback is plain app-private storage.
- **Relay attacks.** A device that relays between the fob and the scooter while the owner presses a button can extend range for the owner's own press. It cannot choose the opcode. Same class as car-fob relay.
- **Confidentiality of commands.** Opcodes and tags are visible in the air. An observer learns that you locked or unlocked and when. Nothing is encrypted after pairing.
- **Jamming or battery drain** from radio range, and a lockout-DoS by someone who copies the fob's stable public address and sends 5 bad writes (same limit as s1-key `design.md` 4.2). It gives the attacker no unlock.
- **Challenge-budget exhaustion by a nearby attacker.** The global issue limit exempts only addresses that verified in the last 24 h. An attacker who rotates BLE addresses and reads `Challenge` repeatedly can exhaust the 120 per 60 s budget. During the flood, a fob that has not been used for more than 24 h (a scooter parked over a long weekend) gets zero-filled challenges and its presses fail; fobs used within 24 h are exempt. No unlock results, and the budget recovers about 60 s after the flood ends. This is a nuisance-level availability attack, accepted.
- **Connection-slot exhaustion (partly mitigated).** An unauthenticated attacker in range can open all `MAX_CONNECTIONS = 4` slots to keep the real fob out. Mitigation: the idle rule (6.6) cancels any connection with no verified command and no bound pairing session 10 s after connect, so a hold is no longer permanent. An attacker who reconnects at once after each cancel can still make presses and pairing unreliable while present. No unlock results. Accepted as an availability limit, like jamming.
- **A fob locked out on the app can still re-pair.** When the fob binds the pairing session, its address's strikes, lockout and issue history are cleared (6.4). Non-bound addresses stay locked out during the window. A side effect: an attacker who wins the bind also gets a clean slate for that address, which gives no extra power because the same attacker could use a new random address.
- **A wrong-key fob burns strikes.** Because the fob retries once (7.2), each failed press costs 2 strikes, so a fob paired to another scooter locks itself out of this one on its third press. Harmless: it could not unlock anyway.
- **Tracking.** The 3-byte hint is a stable identifier on a parked scooter.
- **Address spoofing of the fob** against per-address trust and rate limit, as in s1-key.

Compared with today (any BLE central can unlock; one fixed firmware unlocks every scooter), the bar rises from "anyone, any time, any scooter" to "must sniff the one-time pairing moment, or have physical access to the scooter screen or the fob".

## 13. Testability

Unit tests (JVM, no Bluetooth), mirroring s1-key `KeyAuthEngineTest.kt`:

- `KeyAuthEngineTest`: accepts a correctly signed command; rejects wrong tag, reused nonce, expired nonce (fake clock), missing nonce; strikes and lockout at 5, lockout doubling, lockout reset; issue limits per address and global with trusted exemption; truncation to 16 bytes; constant-time compare path; `onDisconnect` drops the nonce.
- `AuthGateTest`: window closed means Pairing read denied and 0x70 refused; open window serves the key to the first address only; confirm with a valid tag commits to the vault and closes the window; confirm with wrong tag leaves the old key and the window; failing vault (stub) returns `0x85` and keeps the old key; window deadline zeroes the key; `beginPairing` twice yields different keys; re-pair keeps the old key valid until confirm; null-intent/boot start does not open the window: decided, a `BleKeyServiceTest` calls the seam `shouldOpenPairing(action)` directly (true only for `ACTION_PAIR`; false for null, `ACTION_START`-style and boot actions). No Robolectric service test.
- `AuthGateTest` additions for revision 3 (findings 1, 2, 7):
  - `advertState()` is `0x12` with no key, `0x10` with a key, `0x11` between `beginPairing()` and `endPairing()`, and returns to `0x10` after a commit or the deadline. It stays `0x11` across `onDisconnect()` of any address.
  - `onAdvertisingConfirmed()` after `endPairing()` is a no-op (window stays closed).
  - Manager-level token test (pure Kotlin, the token logic is extracted into a small `AdvertTokenTracker` class so it needs no `android.bluetooth`): start A (state `0x10`), start B (state `0x11`); a success for A arrives late and does **not** call `onAdvertisingConfirmed()`; a success for B does. A failure for a superseded start does not call `endPairing()`.
  - Race test: `endPairing()` between a nonce issue and a `0x70` write gives `0x83` and leaves the old key. A test with two threads calling `onPairingRead` for different addresses concurrently (latch-started) yields exactly one `Data` and one `Denied`.
  - Lazy deadline: `beginPairing()`, `onAdvertisingConfirmed()`, then advance the fake clock to 30 001 ms with no coroutine running. Assert `onPairingRead` returns `Denied`, a `0x70` write returns `0x83`, `advertState()` is `0x10` (key present) or `0x12` (none), and `onState(_, false)` fired once. At 29 999 ms the window is still open.
  - `Challenge` read at offset != 0 (manager-level check, tested through a small pure helper `isValidChallengeOffset(offset)`) leaves the issued nonce usable: read at offset 0, read at offset 5 (rejected), then a valid write against the first nonce is `Ok`.
  - Bind timeout: address X reads `Pairing`, 5 001 ms pass on the fake clock, address Y's `onPairingRead` returns `Data` and X's later `0x70` returns `0x83`; before 5 000 ms Y is `Denied`.
- `AuthGateTest` additions for revision 5 (review 4):
  - Re-pair after lockout: lock out address X with 5 bad writes (fresh challenge each, `lockoutStarted = true` on the fifth), `beginPairing()`, `onAdvertisingConfirmed()`, X reads `Pairing` (`Data`), X reads `Challenge` (non-zero, not the zero fill), X sends a valid `0x70`. Result `Ok`, key committed to the vault. A bystander address Z that was also locked out stays locked out: its `Challenge` read is zero-filled and its write returns `0x82` after the commit as before.
  - `clearAddress` unit test in `KeyAuthEngineTest`: strikes, lockout, issue history and nonce of the address are gone; another address's lockout and the global counter are unchanged.
  - `boundAtMs` is not refreshed: X reads `Pairing` at t, again at t + 4 000 ms, then at t + 5 001 ms Y's `onPairingRead` returns `Data` (X's bind has timed out measured from t).
  - Snapshot wiring: a pure test of the wiring lambda with two threads that fire `onState` while the gate flips state; the last value `center.updateBle` receives equals `gate.snapshot()`.
  - Idle rule (`IdleConnectionPolicyTest`, `Dispatchers.Unconfined` scope, a fake `delayFn` that suspends until the test releases it): (a) `onConnect(X)`, release the delay, `isActive(X)` false: `cancel(X)` called once. (b) `isActive(X)` true (a verified command, or X is bound): `cancel` not called. (c) `onDisconnect(X)` before the release: no `cancel`. (d) a second `onConnect(X)` replaces the first job and the first delay's release does not cancel. (e) With the real `AuthGate` and fake clock: X reads `Pairing` and holds, the clock passes 10 001 ms, `isActive(X)` is false, so the policy cancels (bind timed out at 5 s). (f) Four connections X1 to X4 all idle: after the release, `cancel` is called for each of the four.
- Cross-pair test: two `AuthGate`s with different vaults; a command signed with A's key against B returns AUTH_FAILED.
- `KeyVaultTest`: `InMemoryKeyVault`, `FileKeyVault` atomic replace (temp-then-rename; simulated rename failure leaves the old key). `KeystoreKeyVault` is not unit-testable on the JVM; Robolectric's Keystore support is incomplete, so it is covered by a hardware smoke check.
- `ProtocolTest`: UUID constants, sizes, error codes, advert payload builder/parser for states `0x10`, `0x11`, `0x12` and the hint rule (present iff `0x10`); the built advert data including the 3 flag bytes is at most 29 bytes.
- `AuthGateTest` additions for review findings: (a) `beginPairing()` alone leaves `pairingOpen = false`, `onPairingRead` is `Denied` and a `0x70` write returns `0x83`; after `onAdvertisingConfirmed()` they work. (b) Advertiser failure path: `endPairing()` after `beginPairing()` leaves `pairingOpen = false` and `pendingKey` zeroed (assert via a test accessor or by a following `0x70` returning `0x83`). (c) Two consecutive wrong-key writes with fresh challenges return `0x80` twice and the engine counts 2 strikes; the fifth strike starts the lockout and `lockoutStarted = true`. (d) A fresh `Challenge` read after a failed write yields a different nonce, so a retry never reuses one.
- Existing tests (`CommandExecutorTest`, `LiteCommandCenterTest`, etc.) stay green; remove the banner assertions with the banner.

Known-answer vectors (computed on this machine with .NET `HMACSHA256`, must be asserted on both Kotlin and C++ sides). Key = bytes `00..1f` (32 bytes); nonce = bytes `a0..af` (16 bytes); message = ASCII `S1L1` || nonce || opcode.

- opcode `0x01`: full HMAC `14d83c2e6fd222eb7bc25f220f537b0154043a29a2d87bfdfbb9ec461c5b3cca`, so tag = `14d83c2e6fd222eb7bc25f220f537b01`
- opcode `0x70`: full HMAC `1d467fc98a66454e53f402cc8da5fab44bdf06ef657809186c7bd87671e726f7`, so tag = `1d467fc98a66454e53f402cc8da5fab4`
- hint: HMAC(key, ASCII `S1L1-HINT`) = `61c2bd3f0619ba9c1b9d8cfb1b14bb9eefb68703b1bd9b2cfed6db514866e758`, so the 3-byte hint = `61c2bd` (first 4 bytes `61c2bd3f` for reference)

Fob side: `pio run` is compile-only (no hardware here). Pure functions in `auth.cpp` have no BLE dependency. Decided: no host-compiled check. `auth.cpp` contains a `selfTest()` (guarded by `#ifdef AUTH_SELFTEST`) that computes the two tags and the hint for the vectors above and prints `AUTH_SELFTEST ok` or `AUTH_SELFTEST FAIL <which>` to Serial once at boot. The flag is off by default and `platformio.ini` is not changed. To enable it, set the environment variable `PLATFORMIO_BUILD_FLAGS=-DAUTH_SELFTEST` for one build. The implementer runs `pio run` both with and without it (compile-only; the self-test output can only be seen after the owner flashes). Integration of pairing, retry and the advertisement fit on the head unit's controller can be verified only on real hardware by the owner; the implementation report must say so.

## 14. Edge cases

- Two scooters both in the pairing window within range: the fob takes the first with the flag. The owner should pair one at a time (README).
- Fob taps Pair mode when the app is already paired and the owner just wanted to test: the old key keeps working until a confirm arrives; the window closes in 30 s.
- Service restarts (reboot, sticky restart) while paired: key persists in vault, window is closed, advertising state is normal with the hint.
- Keystore key unusable after an OS update: `mac()` throws, app answers `0x83`, UI "Paired" is wrong. Mitigation: `keyProvisioned` is computed from a test `Mac.init` at service start, not only from `containsAlias`; failing it shows "Not paired" and the owner re-pairs.
- Lost ack at confirm (app committed, fob saw failure): UI says "Paired", fob blinks fail. Owner taps Pair again. Rare; accepted.
- Android address rotation: handled by the hint-filtered rescan and the retry.
- Fob powered but app not in range: unchanged behavior, 5 fast blinks.
- Bluetooth turned off or advertiser unavailable at the Pair tap, or the pairing advert fails to start: pairing never opens, `bleError = "Pairing unavailable: <reason>"`, key zeroed (section 5, step 3).
- Fob cannot tell why a connected attempt failed: it always retries once after a rescan (7.2).

## 15. Assumptions and items for the review

Every item below is a decision, not a question. The implementer does not need an owner round trip.

1. **Persisted counter dropped.** Decided. The second review confirmed the reasoning in 6.3 (server-chosen, single-use, connection-bound, 15 s nonce makes a counter redundant against replay).
2. **3-byte advertisement hint kept.** Decided and accepted by review. It exists for two-scooter reliability and requirement 4.
3. **One fob per app instance.** Pairing a second fob replaces the first.
4. **TEST BUILD banner removed.** Decided and accepted by review.
5. **Precedent citations and the Android Just Works dialog statement are unchecked.** They do not change the decision. The implementation report must not quote them to the owner as verified (section 3).
6. **Passive sniffing of the pairing moment: build option (b).** Decided. The owner's brief names (b) with an honest threat model as acceptable, and the owner asked for simplicity. The implementation report must tell the owner in plain words: the pairing exchange lasts about a second and can be captured by someone with a BLE sniffer in range at that moment; the follow-up that closes this is app-layer ECDH (3.c). No pre-implementation question to the owner.
7. **Hardware-only confirmations** (the implementation report lists them for the owner's first flash): Android shows the same address for the fob on every press (the code defaults to a public address, section 1; if the app sees rotating fob addresses, the 24 h trusted exemption and per-address limits do not stick and reliability under a challenge flood drops); `mbedtls/md.h` and `mbedtls_platform_zeroize` include cleanly (confirmed only by `pio run`); the 33-byte `Pairing` long read works (the fob requests the MTU exchange for pairing, which makes it a single read); the 29-byte advert is accepted by the head unit; whether the head unit auto-accepts an incoming Just Works bond without a dialog. This is the single unverified claim behind rejecting (a). If it does auto-accept, LESC bonding removes the passive-sniffing gap and is a follow-up alternative to ECDH (3.c); the build does not depend on the answer.

## 16. Responses to design review 3 (revision 3 to revision 4)

The earlier revision logs and the precedence rule were removed from this document (finding 6). This section is the only change record.

| # | Severity | Response |
|---|---|---|
| 1 | MEDIUM | **Addressed.** `AuthGate` enforces the 30 s deadline itself: a private `expireIfDue()` runs first in every public method under the gate lock and zeroes the key, closes the window and unbinds when `clock() >= deadline` (section 5 step 4, 6.4, 6.4a). The manager's coroutine (`scope.launch { delay(30_000); gate.endPairing(); restartAdvertising() }`, cancelled in `stop()`, replaced on each `beginPairing()`) only restarts the advert promptly; a lost coroutine cannot extend the window. Test added: fake clock at 30 001 ms with no coroutine, `onPairingRead` is `Denied`, `0x70` gives `0x83`, `advertState()` is `0x10` or `0x12` (section 13). |
| 2 | MEDIUM | **Addressed.** Section 3(a) rewritten: LE Secure Connections Just Works resists passive sniffing, Legacy does not; (a) is rejected only for the unverified Android consent dialog. The sentence "would not beat (b) on passive sniffing anyway" is removed. Section 1 "Not verified", section 12 and section 15 item 7 now state that an auto-accepting head unit would make LESC bonding (or ECDH) the follow-up. I cannot test the head unit from this machine, so the claim stays flagged as unverified. |
| 3 | NIT | **Addressed.** Section 2 lists `COMMAND_SIZE` 1 to 17, the new size constants and the test update. |
| 4 | NIT | **Addressed.** Verified in the installed `NimBLEDevice.cpp` (line 105, `m_ownAddrType{BLE_OWN_ADDR_PUBLIC}`; random only as a fallback, line 860, or via `setOwnAddrType`, which the design never calls). Moved to section 1; section 6.2 cites it; section 15 item 7 keeps only the on-hardware check. |
| 5 | NIT | **Addressed.** `Challenge` read at offset != 0 returns `GATT_INVALID_OFFSET` and issues or replaces nothing (sections 4.1, 10); test added. |
| 6 | NIT | **Addressed.** Section 0 and 6.2 now say behavior is ported and list the signature and tag-size differences. Old sections 16 and 17 and the precedence sentence are deleted. |
## 17. Responses to design review 4 (revision 4 to revision 5)

| # | Severity | Response |
|---|---|---|
| 1 | MEDIUM | **Addressed.** `KeyAuthEngine.clearAddress(addr)` drops strikes, lockout, issue history and the nonce for one address (6.4). `AuthGate.onPairingRead` calls it under the gate lock when it creates the bind, so a locked-out fob can re-pair. Lockout and rate limits stay in force for non-bound addresses (6.5 step 3, section 3 hardening 4, section 12). Test added: lock out X with 5 bad writes, `beginPairing()`, `onAdvertisingConfirmed()`, X reads `Pairing` and a non-zero `Challenge`, valid `0x70` gives `Ok` with the key committed; a locked-out bystander stays locked out (section 13). |
| 2 | MEDIUM | **Addressed, option (a).** New `IdleConnectionPolicy` (6.6, section 2): 10 s after connect, a connection with no verified command and no bound session is cancelled; cancelled on disconnect; injectable `delayFn` makes it JVM-testable. `AuthGate.isActive(addr)` supplies the predicate and a per-connection verified mark. Added to section 12 (the residual intermittent block by a reconnecting attacker is stated), the section 9 error table and the test list (cases a to f). |
| 3 | NIT | **Addressed.** The manager's existing `scope` (`Dispatchers.Default`) is reused for the deadline and idle coroutines; the `Dispatchers.Main.immediate` scope is removed from section 5 step 4 and section 2. |
| 4 | NIT | **Addressed.** `boundAtMs` is the time of the first `Pairing` read that created the bind and is never refreshed (section 3 hardening 4, 6.4). Test added. |
| 5 | NIT | **Addressed.** `onState` is now a value-free trigger. The wiring reads `gate.snapshot()` inside a `uiLock`, so the last callback publishes current state (6.4a, section 2, section 5 step 3). Test added. |
