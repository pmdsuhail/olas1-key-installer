# S1 Key Lite BLE remote firmware for XIAO ESP32-C6

A deep-sleep key fob. Three buttons (D0 unlock 0x01, D1 lock 0x02, D2 boot 0x05) wake the chip through EXT1. The firmware connects to the S1 Key Lite GATT server on the scooter's phone, writes one opcode byte, disconnects and sleeps again. It auto-pairs on first boot (nothing in NVS) and re-pairs when Lock is held for 5 s. Evidence is a compile-only build that succeeded. `verification.md` says plainly that no hardware testing was done and lists the manual steps.

Watch for: (1) the worst-case failure path takes about 7.5 s, not the 2-3 s budget (confirmed, `config.h` timeouts); (2) "no resistors needed" for deep-sleep pull-ups is stated as fact but is untested on hardware (likely unverified); (3) the README has no explicit "not tested on hardware" notice.

**Verdict**: APPROVED

## High-level view

The design is a single run-once `setup()`: decode the wake button, decide between pair and send, do one BLE exchange, return to deep sleep. Pins, UUIDs, opcodes, NVS storage, scan filter and the Lock long-press logic all match the spec. The app advertises the service UUID in the primary advertising packet, so the passive scan filter works.

Because Android picks a new random address each time advertising restarts, the stored address is usually stale. Most presses will therefore go through the 1 s failed direct connect plus a rescan. The README says this itself, but the code's bounds on that path add up to more than 2-3 s when the scooter is not advertising.

Deep-sleep pull-up behavior is the one piece that cannot be settled from source. The code enables RTC pull-ups on the armed pins. The README says no external resistors are needed, and also suggests adding them if noise appears. Hardware must confirm it.

<details>
<summary>Issues (4)</summary>

1. **Failure path exceeds the time budget** — direct connect 1 s, then rescan up to 4 s (plus 0.5 s wait loop slack), then connect up to 2 s gives roughly 7.5 s when the scooter is absent. Either shorten `RESCAN_TIMEOUT_MS` or state the worst case in the README. Non-blocking.
2. **Unqualified "no resistors needed" claim** — Wiring section and `config.h` assert internal pull-ups hold across deep sleep. Reword as "expected to work, not yet verified; add 10-100 kΩ external pull-ups to 3V3 if false wakes occur". Non-blocking.
3. **No hardware-untested notice in the README** — the README presents battery numbers as an estimate but never says the firmware has not been flashed. Add one line near the top. Non-blocking.
4. **Stale-address fallback is the common case** — fast path (about 1.5 s) will rarely apply, so the battery "all fast" figure is optimistic. The README already says to expect fallback; consider leading with the fallback number. Non-blocking.

</details>

<details>
<summary>Details</summary>

## Wake pins and the Lock long-press state machine

D0, D1, D2 map to GPIO0, GPIO1, GPIO2 on XIAO ESP32-C6, and GPIO0-7 are the LP-capable pins usable for EXT1 deep-sleep wake on ESP32-C6. The `config.h` comment cites the Espressif sleep-modes page and the Seeed wiki. The pin choice is correct. The comment about GPIO3 (RF switch) and GPIO4-7 (JTAG pads) explains why no other LP pins were used.

The Lock handler measures from `millis()` at boot, which is shortly after the physical press, so a 5 s hold is reached at or slightly after 5 s of real hold. A release before that is debounced by 30 ms in a Releasing state, and a bounce returns to Held. A tap that ended before boot reads as released on the first poll and resolves to Short after 30 ms, which is the right outcome because EXT1 already proved a press (confirmed, `waitLockHold`, `wakeButton`). The Lock logic only runs when an address is stored. With nothing stored any press starts pairing, which matches the first-boot requirement.

## Protocol constants

The service, command and status UUIDs in `config.h` match the values in the spec and in `Protocol.kt` of the app. Opcodes are 0x01, 0x02, 0x05 and are written as a single byte with response, which matches the app's `PROPERTY_WRITE`-only characteristic. No crypto, bonding or auth was added. The README and source both label this a test build.

## Pairing and NVS storage

Pairing runs a passive scan filtered with `isAdvertisingService(SERVICE_UUID)`, and the app puts that UUID in the primary advertising data, so a passive scan is sufficient. The match then goes through a connect that checks service and command characteristic before `savePeer`, so only a verified scooter is stored. `savePeer` writes the address string and address type to `Preferences` (NVS), not RTC memory, so it survives power loss. On timeout `runPairing` returns false before any write, so stored state stays unchanged. A watchdog restart with a stored address returns to sleep without pairing.

First boot with no address auto-pairs on power-on and reset, but not on a timer wake, which avoids battery drain from the stuck-button recheck.

## Time budget and the stale address fallback

Fast path is a direct connect by stored address with a 1 s timeout, without scanning. Every path ends in `goToSleep()`, which deinitializes BLE, waits up to 10 s for button release, and arms only released pins. Failure paths use the same sleep call.

The budget concern is the fallback. `sendCommand` allows 1 s (direct) + 4 s scan (+0.5 s loop slack) + 2 s connect. With the app not advertising, that is about 7.5 s of active radio at roughly 70 mA, not the "about 3 s" in the README battery table. The README's success-path estimate of 3 s is plausible. A failed press is not modeled (confirmed, `config.h` constants and README battery section). Since Android rotates addresses on every advertising restart, the fallback is the typical path (README acknowledges this).

## Deep-sleep pull-ups

The firmware calls `esp_sleep_enable_ext1_wakeup_io` with ANY_LOW, then `rtc_gpio_pullup_en` and `rtc_gpio_pulldown_dis` on armed pins. After wake, `initButtons` calls `rtc_gpio_deinit` and switches back to `INPUT_PULLUP`. Whether the internal pull-up stays powered across deep sleep on the C6 with this exact sequence cannot be established from source (possible). `verification.md` lists it as a manual check and the README's troubleshooting suggests external pull-ups, but the Wiring section and `config.h` state "no external resistors needed" as fact. The README should say this is expected, not verified.

A pin held low at sleep time is excluded from the wake mask and rechecked by a 60 s timer, which avoids an immediate wake loop.

## Build configuration

`platformio.ini` pins the pioarduino platform 55.03.312-1 (Arduino-ESP32 3.3.12, IDF 5.5.5), board `seeed_xiao_esp32c6`, and NimBLE-Arduino 2.6.1. The build succeeded against those versions, and the 2.x API calls used (`NimBLEScanCallbacks::onResult(const NimBLEAdvertisedDevice*)`, `scan->start(ms, false, true)`, `client->connect(addr, true, false, false)`, `NimBLEAddress(std::string, type)`) match NimBLE-Arduino 2.x. The Windows long-path workaround is documented and correct.

## README accuracy

Wiring, flashing, pairing flow, LED table and troubleshooting match the code. The battery estimate states its assumptions (15 µA sleep, 70 mA active, 10 presses/day, 80% of 200 mAh) and the arithmetic is consistent (0.36 + 0.29 = 0.65 mAh/day, about 246 days). It is labeled as an estimate. The README never says the firmware is untested on hardware. A reader could assume the wiring and wake behavior were proven. The forum citation is third-party evidence for EXT1 on D0-D2, not this firmware.

</details>

<details>
<summary>File map</summary>

- `platformio.ini`: pinned platform, board, NimBLE-Arduino 2.6.1
- `src/config.h`: pins, UUIDs, opcodes, timing constants
- `src/main.cpp`: wake decode, Lock hold state machine, pairing, send with fallback, deep sleep
- `README.md`: wiring, build, pairing, battery estimate, troubleshooting
- `.review/verification.md`: coder's compile-only evidence and manual hardware checklist

</details>
