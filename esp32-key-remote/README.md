# S1 Key Lite BLE remote (Seeed Studio XIAO ESP32-C6)

A three-button, battery-powered key fob for the **S1 Key Lite** Android app running on the
Ola S1 Pro Gen 1. The fob sleeps in deep sleep, wakes on a button press, sends one signed
command to the app over BLE, and goes back to sleep.

Each fob is paired to one scooter. Pairing gives the fob a random 32-byte key that only that
scooter knows. Every press reads a one-time challenge from the scooter and answers with
`opcode || HMAC-SHA256 tag`. A fob paired to scooter A does not unlock scooter B, and a copy of
this firmware without the key unlocks nothing.

Files:

| File | Purpose |
|------|---------|
| `platformio.ini` | Board, pinned platform and library versions |
| `src/config.h` | Pins, UUIDs, timing constants |
| `src/auth.h`, `src/auth.cpp` | HMAC tag, key hint, key storage in NVS |
| `src/main.cpp` | Buttons, BLE, pairing and sleep logic |

## Wiring

Each button goes between its pin and **GND**. Press = LOW. The firmware uses the chip's
**internal pull-ups** (`INPUT_PULLUP` while awake, `rtc_gpio_pullup_en()` during deep sleep),
so no resistors are needed.

| Button | XIAO pin | ESP32-C6 GPIO | Opcode |
|--------|----------|---------------|--------|
| `UNLOCK_BUTTON` | D0 | GPIO0 (LP_GPIO0) | `0x01` unlock |
| `LOCK_BUTTON` | D1 | GPIO1 (LP_GPIO1) | `0x02` lock (hold 5 s = pairing) |
| `BOOT_BUTTON` | D2 | GPIO2 (LP_GPIO2) | `0x05` boot/trunk |
| (other leg of all three) | GND | | |

Why these pins:

- On ESP32-C6 only the LP GPIOs, **GPIO0 to GPIO7**, can wake the chip from deep sleep via EXT1.
  Sources: [ESP-IDF Sleep Modes, ESP32-C6, External Wakeup (ext1)](https://docs.espressif.com/projects/esp-idf/en/stable/esp32c6/api-reference/system/sleep_modes.html)
  and the deep-sleep demo on the [Seeed XIAO ESP32C6 wiki](https://wiki.seeedstudio.com/xiao_esp32c6_getting_started/),
  which lists "ESP32-C6: 0-7" as the valid EXT1 GPIOs.
- The [Seeed pin map](https://wiki.seeedstudio.com/xiao_esp32c6_getting_started/) and the Arduino
  core's `variants/XIAO_ESP32C6/pins_arduino.h` give D0 = GPIO0, D1 = GPIO1, D2 = GPIO2, each marked LP_GPIO.
  D3 to D10 are GPIO16 to GPIO23 and cannot wake from deep sleep.
- The remaining LP GPIOs are not good choices: GPIO3 powers the RF antenna switch, and GPIO4 to GPIO7
  are JTAG pads on the back of the board.
- A Seeed forum user confirmed EXT1 wake on D0, D1 and D2 on a real board
  ([thread](https://forum.seeedstudio.com/t/internal-pulldown-resistors-on-esp32-c6/287993)).

Battery: solder the 200 mAh LiPo to the BAT+/BAT- pads on the back (negative near D8, positive near D5,
per the Seeed wiki). USB-C charges it.

LED: the onboard user LED on GPIO15 is active-low (`LED_BUILTIN = 15` in the core's variant file;
the Seeed pin map calls it "User Light"). It does not conflict with the buttons.

| LED pattern | Meaning |
|-------------|---------|
| 2 short blinks | command accepted / pairing stored |
| steady 2 Hz blinking | pairing scan running |
| 5 fast blinks | command or pairing failed (includes "wrong key": fob paired to another scooter) |

## Build and flash

1. Install Python 3, then PlatformIO Core:
   ```
   python -m pip install platformio
   ```
   (Or install the PlatformIO extension in VS Code.)
2. Build:
   ```
   cd esp32-key-remote
   python -m platformio run
   ```
   The first build downloads the pinned platform and NimBLE-Arduino automatically from `platformio.ini`.
   No manual library install is needed.

   **Windows: if the first build fails with `FileNotFoundError` while unpacking `esp32-core-*-libs`**,
   a file path went over the 260-character Windows limit (see the
   [PlatformIO troubleshooting FAQ](https://docs.platformio.org/en/stable/faq/troubleshooting.html)).
   Either enable Win32 long paths (admin, then reboot), or point PlatformIO at a short folder:
   ```
   set PLATFORMIO_CORE_DIR=D:\pio
   python -m platformio run
   ```
3. Connect the XIAO by USB-C and flash:
   ```
   python -m platformio run -t upload
   python -m platformio device monitor
   ```
   If no serial port appears: hold BOOT, plug in USB, release BOOT, then upload again.

Board and versions (pinned in `platformio.ini`):

- Board: `seeed_xiao_esp32c6`.
- Platform: [pioarduino](https://github.com/pioarduino/platform-espressif32) release `55.03.312-1`
  = Arduino-ESP32 **3.3.12** on ESP-IDF 5.5.5. The official `platformio/espressif32` platform
  stays on Arduino-ESP32 2.x, which has no ESP32-C6 support.
- Library: [NimBLE-Arduino](https://github.com/h2zero/NimBLE-Arduino) **2.6.1**. Its 2.5.1 release
  fixed building and running on Arduino 3.3.11 for C5/C6, and 2.6.x builds on both Arduino 3.x and 4.x.

Why NimBLE-Arduino instead of the core's `BLEDevice` (Bluedroid): a much smaller flash and RAM
footprint, a faster init (useful because the stack starts on every wake), and active maintenance
with ESP32-C6 support. The client API (connect by address, write with response, service-UUID scan
filter) covers everything this fob needs.

## How it works

1. Deep sleep with EXT1 wake on D0, D1, D2 (any pin LOW).
2. On wake, `esp_sleep_get_ext1_wakeup_status()` says which pin woke the chip. The firmware waits
   30 ms and re-reads the pins (debounce).
3. **LOCK** runs a small state machine: held for `PAIRING_HOLD_MS` (5000 ms) means pairing mode.
   A release that stays released for 30 ms means a normal lock command.
4. Normal press (one "attempt"): connect directly to the stored address (no scan), with a 1 s connect
   timeout (`DIRECT_CONNECT_TIMEOUT_MS`) and a 7.5 to 15 ms connection interval. Read the 16-byte
   `Challenge` (a one-time nonce), compute `tag = HMAC-SHA256(key, "S1L1" || nonce || opcode)`
   truncated to 16 bytes, write the 17 bytes `opcode || tag` with response, and disconnect.
5. **Retry.** Android advertises from a random private address and picks a new one every time
   advertising starts ([example report](https://stackoverflow.com/questions/37395178/android-peripheral-identifier-never-same)),
   and every advertising restart changes it. S1 Key Lite no longer restarts advertising after a normal
   disconnect, so the same address stays valid from press to press. It can still change on Android's own
   address timer, a Bluetooth toggle, an app or service restart, pairing, or the app's 15 min idle
   re-advertise, so the stored address can still go stale.
   If attempt 1 fails for any reason (no connection, or connected but the challenge read or the write
   failed), the fob scans for up to 2.5 s (`RESCAN_TIMEOUT_MS`) and runs one more full attempt with a new
   connection and a new challenge. At most two attempts per press. The scan accepts only a scooter
   whose advertisement says "normal, key present" with a 3-byte hint that matches this fob's key, or
   one with no manufacturer data at all. It skips scooters in pairing mode, scooters with no key, and
   scooters paired to a different fob key. On success the stored address is updated.
   If the write reply is lost after the app ran the command, attempt 2 sends it again. Lock and
   unlock are harmless to repeat; Boot may toggle twice.
6. Back to deep sleep. The fob waits up to 10 s for all buttons to be released first. A button stuck
   down is left out of the wake mask and rechecked by a 60 s timer.
7. A 45 s watchdog restarts the chip if BLE ever hangs. After that restart it goes straight back to sleep.

The status characteristic (`...0004...`) is not read. The app replies to the write before it runs
the CAN command, and the command finishes after the fob has disconnected (the app keeps running it).
So "2 short blinks" means **the app accepted the command**, not that the scooter finished it.

## Pairing

The key (32 bytes, NVS key `k`) and the scooter address (`addr`, `type`) are stored in NVS
(`Preferences`, namespace `s1key`). They survive power loss and reflashing the app partition.
A full flash erase clears them. Nobody ever sees or types the key.

**How to pair:**

1. Tap **Pair** in S1 Key Lite on the scooter. The scooter opens a 30 s pairing window.
2. Within about 13 s, hold **Lock** on the fob for 5 seconds, until the LED blinks at 2 Hz.
   You can then release it. (A fob with no key starts pairing on power-up or on any press.)
3. The fob scans up to 12 s for a scooter that is in its pairing window, reads a fresh key,
   and proves it holds the key with a signed confirm. The scooter saves the key only if the proof
   checks out, and the fob saves it only after the scooter accepted.
4. 2 short blinks = paired. 5 fast blinks = failed; nothing changed on the fob, and the old key
   (if any) still works. Tap Pair again and retry.

Rules:

- Pair **one scooter at a time**. The fob takes the first scooter it hears in pairing mode.
- Re-pairing replaces the key on both sides. Use it for a new scooter, a reinstalled app, or a
  fob that keeps showing 5 fast blinks.
- Only the person at the scooter screen can open the window. Boot, app restarts and BLE writes
  never open it.

**Security limit, in plain words:** the key travels over Bluetooth unencrypted during those few
seconds of pairing. Someone who is recording Bluetooth traffic near the scooter at that exact
moment could copy the key. Pair somewhere private. Outside the pairing moment, a recording of
presses is useless: every press uses a new challenge.

### Self-test (optional)

`src/auth.cpp` contains a known-answer check of the HMAC code. Build it in for one flash with:

```
$env:PLATFORMIO_BUILD_FLAGS="-DAUTH_SELFTEST"; python -m platformio run -t upload; Remove-Item Env:PLATFORMIO_BUILD_FLAGS
```

On every boot the serial monitor then prints `AUTH_SELFTEST ok` or `AUTH_SELFTEST FAIL <which>`.
Rebuild without the variable afterwards.

## Battery life (estimate, not measured)

Assumptions:

- Deep sleep: 15 µA (Seeed's figure for XIAO ESP32-C6 deep sleep at 3.8 V).
- Active current while awake with BLE: about 70 mA on average, including boot. This is an assumption based on a
  [Seeed forum measurement](https://forum.seeedstudio.com/t/esp32c6-grove-base-power-consumption/295550/7)
  where 1 s of BLE advertising per 60 s averaged 1270 µA, which implies roughly 75 mA while awake.
  It has not been measured with this firmware.
- Fast path (stored address still valid): about 1.5 s awake per press, including boot, BLE init,
  connect, write, and the LED blink.
- Fallback path (address went stale): about 2.5 to 3.5 s awake per press (1 s failed direct connect,
  about 0.5 to 1 s scan and connect, plus boot and LED blink).
- 10 presses per day. Usable capacity: 80 % of 200 mAh = 160 mAh.

| Item | Per day |
|------|---------|
| Sleep: 15 µA x 24 h | 0.36 mAh |
| 10 fast presses: 10 x 1.5 s x 70 mA | 0.29 mAh |
| 10 fallback presses: 10 x 3 s x 70 mA | 0.58 mAh |

- All presses fast: 0.65 mAh/day, about **8 months** (246 days).
- All presses fall back: 0.94 mAh/day, about **5.5 months** (170 days).

Expect the fast path for repeated presses and the fallback path after long gaps (unmeasured). LiPo self-discharge
(a few percent per month) will shorten this in practice; plan to recharge every few months. Pairing scans
(12 s) cost about 0.23 mAh each.

## Timing (estimates, not measured)

Numbers come from the call sequence in `sendCommand()`: attempt 1 direct connect
(`DIRECT_CONNECT_TIMEOUT_MS` = 1 s), then on failure a scan (`RESCAN_TIMEOUT_MS` = 2.5 s) and a connect
to the found address (`CONNECT_TIMEOUT_MS` = 2 s). "After boot" excludes about 0.3 to 0.5 s of boot, BLE
init and debounce. Challenge read plus write at a 7.5 to 15 ms interval is assumed to take about 0.15 to 0.3 s.

| Case | Sequence | After boot |
|------|----------|------------|
| Fast path (stored address valid) | connect 0.1 to 0.3 s + read/write | 0.3 to 0.6 s |
| Stale address, typical | 1.0 s failed connect + scan 0.2 to 0.5 s + connect 0.2 s + read/write | 1.6 to 2.0 s |
| Stale address, worst case that still succeeds | 1.0 + 2.5 + 2.0 + 0.3 | 5.8 s (was 7.3 s with a 4 s scan) |
| Gives up (5 fast blinks) | 1.0 + 2.5 (scooter not found) up to 1.0 + 2.5 + 2.0 (connect fails) | 3.5 to 5.5 s |

Why the fast path is hit more often: Android picks a new random advertising address each time
advertising restarts. S1 Key Lite used to restart advertising 300 ms after every disconnect, so almost
every press found a stale address. It now leaves advertising running after a normal disconnect, so the
address from the previous press is still valid. Android may still rotate its own address on a timer
(roughly 15 min is typical, unconfirmed), so a press after a long gap can take the stale path.

## Troubleshooting

**Pairing can't find the scooter (5 fast blinks after about 12 s)**
- Tap **Pair** in S1 Key Lite first, then start the 5 s hold within about 13 s. The window lasts 30 s.
- Bluetooth must be on, on the scooter. If the app shows "Pairing unavailable", the scooter could not
  advertise the pairing state; toggle Bluetooth and tap Pair again.
- Keep the fob within a few metres of the scooter.
- Check with nRF Connect on a phone: scan for service `4F4C4131-0001-4B45-5900-533150524F00`.
  In pairing mode its manufacturer data (company `0xFFFF`) starts with `11`.

**Command accepted (2 blinks) but nothing happens**
- Open S1 Key Lite and check the last result text. The app accepted the command, so the problem is on
  the scooter side (for example, the scooter is asleep or the CAN command failed).

**Every press shows 5 fast blinks**
- The scooter is out of range, Bluetooth is off, or the app isn't running/advertising.
- Wrong key: the fob is paired to another scooter, or the app was reinstalled or re-paired with another
  fob. Re-pair. Note that 3 wrong-key presses in a row lock this fob out on that scooter for 30 s
  (doubling up to 10 min); re-pairing still works during a lockout.
- Fob flashed with old firmware data (address but no key): the next press starts pairing automatically.

**Presses take 2 to 3 s instead of under 1 s**
- That's the stale-address fallback: the 1 s direct connect fails, then the fob rescans. It should be
  occasional (after long gaps, a Bluetooth toggle or an app restart; see "How it works"). If it happens on
  every press, check A and B under "Checks that need real hardware". You can tune
  `DIRECT_CONNECT_TIMEOUT_MS` and `RESCAN_TIMEOUT_MS` in `src/config.h`.

**The fob keeps waking up / battery drains quickly**
- Check for a shorted or stuck button. A stuck button is excluded from wake and rechecked every 60 s.
- Long wires on D0 to D2 can pick up noise. Add an external 10 kΩ to 100 kΩ pull-up to 3V3 on each pin.

**No serial output**
- The USB CDC port disappears in deep sleep. Press a button and open the monitor right away, or use
  the BOOT-button flash procedure above.

## Checks that need real hardware

The build compiles on a PC, but these can only be confirmed on the scooter and the fob:

- The app sees the same fob address on every press (the fob uses its public address). If it rotates,
  per-fob limits and trust on the app do not stick.
- `AUTH_SELFTEST` prints `ok` (confirms the mbedTLS HMAC on the C6 matches the app).
- Pairing completes: the 33-byte pairing read works (the fob asks for a larger MTU during pairing).
- The head unit accepts the 29-byte advertisement with manufacturer data. If not, normal presses
  still work but pairing reports "Pairing unavailable".
- A press after the stored address went stale succeeds on the second attempt.
- Check A: advertising resumes after a disconnect on the real head unit. Press a fob button, then with
  nRF Connect on a phone confirm the scooter still advertises service
  `4F4C4131-0001-4B45-5900-533150524F00` within a few seconds, with the same address as before the press.
  If it does not, the app is unreachable until its 15 min idle re-advertise, and this fix must be reworked.
- Check B: two presses 10 s apart. The fob serial log should show no "Attempt 1 failed, rescanning"
  on the second press.
- Whether the head unit accepts an incoming Bluetooth bond without a dialog (only relevant for a
  future switch to encrypted bonding).
