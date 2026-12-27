# S1 Key

An Android app that runs on the Ola S1 Pro Gen 1 head unit (MoveOS, Android 10 / API 29, arm64-v8a). A foreground service hosts a BLE GATT server. An ESP32-C6 remote reads a one-time challenge, writes an HMAC-signed command, and the app sends the matching CAN frame on `vcan0` by asking the vendor gRPC loopback daemon (127.0.0.1:50005) to run `cansend`. The only network capability the app holds is `INTERNET` for this loopback socket; it reaches nothing off-device.

**What real on-device testing proved.** A capture of the working S1Mods APK showed each command is a single 0x6A1 frame (`#01` unlock, `#02` lock, `#05` open boot), not a 30x-repeat 0x6BC passcode simulation. On this device `su` does not exist and a direct `vcan0` write is denied to an app-UID process; the vendor gRPC daemon (open while `persist.ola.security.scootermode=serv`) is the path that works.

**What it cannot do.** The app never wakes the scooter. Frames written to `vcan0` reach the bus only while the scooter is awake. When the head unit is off, nothing advertises and a button press does nothing. "Sent" never means "unlocked": there is no feedback from the scooter.

## Build and install

Needs JDK 17 and the Android SDK (platform for `compileSdk`, build-tools). Create `local.properties` with `sdk.dir=...`.

```
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease     # signs with KEYSTORE_PATH/STORE_PASSWORD/KEY_PASSWORD if set, else the debug key
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Once, in a root shell on the head unit, so idle management does not stop the service:

```
dumpsys deviceidle whitelist +com.aistudio.s1blekey.x7m4qp
```

## One-time privilege check

The primary path is the vendor gRPC loopback daemon on `127.0.0.1:50005`. It stays open while `persist.ola.security.scootermode=serv` (confirmed on-device). No `su` binary is expected to exist on this unit, and a direct `vcan0` write from the app UID is denied, so the default privilege mode is **gRPC loopback (vendor daemon)**. `su only` and `Direct only` remain selectable as fallbacks but are unproven on this device.

Run these in the S1Mods console or `adb shell` and keep the output:

```
getprop persist.ola.security.scootermode   # expect: serv
which cansend                               # expect: /vendor/bin/cansend
ls -l /sys/class/net/vcan0; cat /sys/class/net/vcan0/flags
```

The Bridge tab "Run probe" does the same checks from the app UID, plus a plain TCP connect to `127.0.0.1:50005` to confirm the daemon is reachable. It sends no CAN frame. When the daemon is reachable the probe recommends the gRPC path regardless of `su`/direct state.

## Provisioning

1. Key tab, **Provision new key**, confirm. The app generates a 256-bit key and shows it once as 64 hex characters, with a fingerprint. Screenshots are blocked while it is shown. There is no copy button.
2. Type the 64 characters into the ESP32 firmware. Check that the fingerprint the ESP32 prints matches.
3. Dismiss the sheet. The key cannot be shown again; if lost, provision a new one.
4. The first accepted command changes the Key tab to "Remote verified (counter N)".

**Import key** accepts 64 hex characters if the ESP32 generated the key. **Revoke** and **Wipe** stop all commands at once.

New installs start in **Dry run** mode: authentication and timing run, nothing is sent. Switch to **Live CAN** in the Bridge tab after the probe shows a working path.

## ESP32 contract (protocol version 1)

The ESP32 is the BLE central. It must use one fixed BLE address (public or static random) for the lifetime of a provisioning.

| Item | UUID |
|---|---|
| Service | `4F4C4131-0001-4B45-5900-533150524F00` |
| Challenge (read, 16 B nonce, single-use, 15 s TTL) | `4F4C4131-0002-4B45-5900-533150524F00` |
| Command (write with response, 20 B) | `4F4C4131-0003-4B45-5900-533150524F00` |
| Status (read + notify, 8 B) | `4F4C4131-0004-4B45-5900-533150524F00` |

Flow: connect, enable Status notifications, read Challenge, write Command, wait for a DONE status (by notify, or read Status).

**Command (20 bytes, big-endian)**

```
byte 0       opcode   0x01 UNLOCK, 0x02 LOCK, 0x05 BOOT (LOCK is disabled unless enabled in the app; UNLOCK and BOOT are enabled by default)
bytes 1..4   counter  uint32, strictly greater than the last accepted one; store it in NVS before sending
bytes 5..19  tag      first 15 bytes of HMAC-SHA256(key, "S1K1" || nonce16 || opcode || counter4)
```

**Test vector**

```
key      = 000102...1f   (32 bytes)
nonce    = a0a1...af     (16 bytes)
opcode   = 01, counter = 00000001
payload  = 01 00000001 459ed4c19629ad64f05e8321e36b3c
fingerprint = first 6 bytes of HMAC(key, "S1KEY-FP") = 5fad4e7ade05
```

**Status (8 bytes)**

| Byte | Meaning |
|---|---|
| 0 | version `0x01` |
| 1 | state: `0x00` IDLE, `0x01` RUNNING, `0x02` DONE |
| 2 | result code, `0xFF` while IDLE or RUNNING |
| 3 | opcode echo |
| 4 | awake heuristic before: 0 unknown, 1 appears awake, 2 appears asleep |
| 5 | awake heuristic after (same encoding) |
| 6 | frames sent |
| 7 | frames planned (1 for every command: unlock, lock, boot) |

The awake heuristic is the head unit's screen state (`PowerManager.isInteractive()`), not a reading from the scooter. A DONE may arrive without a RUNNING before it.

**Result codes and what the remote should show**

| Code | Name | Remote shows |
|---|---|---|
| `0x00` | SENT_APPEARS_AWAKE | "sent, not confirmed" |
| `0x01` | SENT_APPEARS_ASLEEP | "head unit screen is off, the scooter probably did not receive it" |
| `0x02` | SENT_WAKE_UNKNOWN | "sent, not confirmed" |
| `0x03` | REFUSED_ASLEEP | "head unit screen is off, nothing sent" |
| `0x10` | AUTH_FAILED | "key problem" |
| `0x11` | REPLAY_REJECTED | "key problem" (repeated with fresh nonces: counter out of sync, re-provision) |
| `0x12` | RATE_LIMITED | "key problem" |
| `0x13` | NOT_PROVISIONED_OR_REVOKED | "key problem" |
| `0x14` | BAD_PAYLOAD | "key problem" |
| `0x15` | OPCODE_DISABLED | "command disabled" |
| `0x20` | BUSY | wait for the running command, do not retry for 4 s |
| `0x30` | CAN_EXEC_FAILED | "head unit error" |
| `0x31` | CAN_EXEC_PARTIAL | "head unit error" |
| `0x32` | NO_PRIVILEGE | "head unit error" |
| `0x33` | CANCELLED | "head unit error" |
| `0x34` | TIMEOUT | "head unit error" |
| `0x40` | DRY_RUN_OK | "dry run, nothing sent" |
| `0x7F` | INTERNAL_ERROR | "head unit error" |

**No advertisement found, connect timeout or connection refused** means "scooter asleep or off, nothing sent". It is never an unlock success. The remote must not claim that a press wakes the scooter.

Timing: expect DONE within about 0.5 s (one frame per command). Use an 8 s timeout for the first command after the head unit starts and 5 s afterwards. The run continues if the remote disconnects after RUNNING.

Rate limits (per BLE address): 10 challenge reads per 60 s, 5 failed writes give a 30 s lockout (then 60 s, up to 10 min), at most 4 connections, untrusted connections cut after 20 s.

## Manual on-device checklist

These cannot be checked by unit tests.

1. **BLE**: with a phone running nRF Connect as central, find the service UUID, read Challenge, write a hand-built 20-byte payload, watch Status notifications.
2. **Keystore**: provision a key. If the Key tab shows "software key storage", the vendor Keystore rejected the HMAC import and the file fallback is in use.
3. **Probe**: run the Bridge tab probe. Note `vcan0` exists/up, the gRPC daemon reachable on 127.0.0.1:50005, su uid=0, cansend found, and the recommended path (gRPC loopback when the daemon is reachable).
4. **Live unlock**: with the scooter awake, switch to Live CAN, press "Send test unlock now", and watch `candump vcan0` in a root shell: expect exactly one frame `6A1 [8] 01 00 00 00 00 00 00 00` (lock is `02`, open boot is `05`). To check the CAN pipeline without BLE, enable "Allow remote lock", save settings, and press "Send test lock now" on the Bridge tab: expect exactly one frame `6A1 [8] 02 00 00 00 00 00 00 00`.
5. **Awake heuristic**: compare the Monitor tab awake tile with the real scooter state, screen on and off.
6. **Screen off**: check that the GATT server is still reachable with the head unit screen off.
7. **Standby**: lock the scooter, then every 30 s scan with nRF Connect and note when the advertisement disappears, and what the awake tile shows while the screen is off.
8. **Release build**: install the release APK, start the service and run one dry-run self-test. If something fails only in release, add a `-keep` rule for that class in `app/proguard-rules.pro`.
