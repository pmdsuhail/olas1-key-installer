# Verification

**Hardware testing was NOT done.** No XIAO ESP32-C6 board was available. Nothing was flashed,
and no BLE, deep-sleep, wake-pin, LED or current-draw behavior was observed. Only a compile-only
build was run.

## Result: compile-only build SUCCEEDED

```
RAM:   [=         ]   7.0% (used 22916 bytes from 327680 bytes)
Flash: [=====     ]  51.2% (used 670548 bytes from 1310720 bytes)
======================== [SUCCESS] Took 708.51 seconds ========================
EXIT=0
```

- No compiler warnings or errors from `src/main.cpp` or `src/config.h`. The only warning in the log is
  PlatformIO's "Windows Long Path Support is disabled" notice.
- Resolved packages: platform Espressif 32 (pioarduino) 55.3.312, framework-arduinoespressif32 3.3.12,
  framework-arduinoespressif32-libs 5.5.5, toolchain-riscv32-esp 14.2.0, NimBLE-Arduino 2.6.1, Preferences 3.3.12.
- Board: `seeed_xiao_esp32c6` ("ESP32C6 160MHz, 320KB RAM, 4MB Flash").
- The full log is in `.review/build3.log` (moved there from the project root by a queued shell command; if it
  is still in the project root, the move has not run yet).
- The final source edits (`DIRECT_CONNECT_TIMEOUT_MS`) were saved while the toolchain was still installing,
  before `Compiling .pio\build\xiao_esp32c6\src\main.cpp.o` ran, so this build covers the final source.

## Commands run (from `d:\Ola s1 pro key\esp32-key-remote`)

1. `python -m platformio --version` printed `PlatformIO Core, version 6.2.0`. PlatformIO was already installed.
2. `python -m platformio run` with the default core dir `C:\Users\pmdsu\.platformio` **failed during toolchain
   install**, before compiling. `FileNotFoundError` while unpacking `esp32-core-3.3.12-libs.tar.xz`: the path
   `...\.platformio\.cache\tmp\pkg-installing-*\esp32-arduino-libs\esp32c5\include\espressif__esp_matter\connectedhomeip\...\CameraAvSettingsUserLevelManagementCluster.h`
   is over the Windows 260-character limit. Log: `.review/build2-longpath-failure.log`.
3. `cmd.exe /c "set PLATFORMIO_CORE_DIR=D:\pio&& python -m platformio run > build3.log 2>&1 & echo EXIT=%ERRORLEVEL% >> build3.log"`
   **succeeded** (result above). The short core dir was set for that process only. No registry or system settings
   were changed. This created the toolchain cache folder `D:\pio`, outside the workspace.
   The README documents this workaround.

## Environment notes for the reviewer

- The shell tool in this session ran commands in a delayed queue, and most calls returned no output.
  Evidence was collected by redirecting output to log files and reading them.
- `.pio/libdeps/seeed_xiao_esp32c6/` (NimBLE-Arduino 2.3.6) and `.pycount.txt` showed up in the project folder
  during this session. This step did not create them. They don't belong to the `xiao_esp32c6` env used here
  and don't affect the build. They were left untouched.

## What the user must verify on hardware

1. Flash: `python -m platformio run -t upload`. Boot with nothing stored: the LED blinks at 2 Hz and the fob
   pairs while **Pair** is active in S1 Key Lite. Expect 2 short blinks, and the serial log shows `Stored scooter ... type 1`.
2. Short presses on D0, D1 and D2 send 0x01, 0x02 and 0x05. Check the result in the app's status line.
3. Hold D1 (Lock) for 5 s: pairing mode starts (2 Hz blink) instead of a lock command.
4. Deep-sleep wake works from each of D0, D1 and D2 with **internal pull-ups only** (no false wakes, no
   pin stuck LOW after wake). If false wakes happen, add external 10 kΩ to 100 kΩ pull-ups.
5. Stale-address fallback: after a command, the app restarts advertising with a new random address. The next
   press should still work via the rescan, taking about 2 to 3 s. Check the serial log for "Stored address unreachable, rescanning".
6. Sleep current is about 15 µA with the battery connected and USB unplugged, and active time per press
   matches the README estimate.
7. The LED on GPIO15 is active-low as assumed: it is off while asleep and while idle.
