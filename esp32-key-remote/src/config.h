// Pin, UUID and timing constants for the S1 Key Lite remote.
#pragma once

#include <Arduino.h>

// ---------------------------------------------------------------------------
// Buttons (Seeed Studio XIAO ESP32-C6)
//
// Each button connects its pin to GND. Press = LOW.
// Pull-ups: the chip's INTERNAL pull-ups are used (INPUT_PULLUP while awake,
// rtc_gpio_pullup_en() during deep sleep). No external resistors needed.
//
// Why D0/D1/D2: on ESP32-C6 only the LP GPIOs (GPIO0-GPIO7) can wake the chip
// from deep sleep via EXT1.
//   - Espressif ESP-IDF "Sleep Modes" (ESP32-C6), External Wakeup (ext1):
//     https://docs.espressif.com/projects/esp-idf/en/stable/esp32c6/api-reference/system/sleep_modes.html
//   - Arduino-ESP32 ExternalWakeUp example / Seeed wiki deep-sleep demo:
//     "ESP32-C6: 0-7" are the valid EXT1 wake GPIOs.
// Seeed XIAO ESP32-C6 pin map (https://wiki.seeedstudio.com/xiao_esp32c6_getting_started/
// and arduino-esp32 variants/XIAO_ESP32C6/pins_arduino.h):
//   D0 = GPIO0 (LP_GPIO0), D1 = GPIO1 (LP_GPIO1), D2 = GPIO2 (LP_GPIO2).
// These are the only LP GPIOs on the edge headers (GPIO3 = RF switch power,
// GPIO4-7 are back-side JTAG pads).
// ---------------------------------------------------------------------------
constexpr gpio_num_t UNLOCK_BUTTON = GPIO_NUM_0;  // D0
constexpr gpio_num_t LOCK_BUTTON   = GPIO_NUM_1;  // D1
constexpr gpio_num_t BOOT_BUTTON   = GPIO_NUM_2;  // D2

// Onboard user LED: GPIO15, active-LOW (LED_BUILTIN in the XIAO_ESP32C6 variant).
constexpr uint8_t USER_LED = 15;
constexpr bool LED_ACTIVE_LOW = true;

// ---------------------------------------------------------------------------
// BLE protocol (S1 Key Lite app, GATT server on the scooter)
// ---------------------------------------------------------------------------
constexpr const char* SERVICE_UUID     = "4F4C4131-0001-4B45-5900-533150524F00";
constexpr const char* CHALLENGE_CHAR_UUID = "4F4C4131-0002-4B45-5900-533150524F00";  // READ, 16-byte nonce
constexpr const char* COMMAND_CHAR_UUID = "4F4C4131-0003-4B45-5900-533150524F00";  // WRITE, opcode(1) || tag(16)
constexpr const char* STATUS_CHAR_UUID  = "4F4C4131-0004-4B45-5900-533150524F00";  // READ+NOTIFY (unused)
constexpr const char* PAIRING_CHAR_UUID = "4F4C4131-0005-4B45-5900-533150524F00";  // READ, version(1) || key(32)

constexpr uint8_t OP_UNLOCK       = 0x01;
constexpr uint8_t OP_LOCK         = 0x02;
constexpr uint8_t OP_BOOT         = 0x05;
constexpr uint8_t OP_PAIR_CONFIRM = 0x70;

// Sizes (bytes)
constexpr size_t NONCE_SIZE   = 16;
constexpr size_t TAG_SIZE     = 16;
constexpr size_t KEY_SIZE     = 32;
constexpr size_t HINT_SIZE    = 3;
constexpr size_t COMMAND_SIZE = 1 + TAG_SIZE;
constexpr size_t PAIRING_SIZE = 1 + KEY_SIZE;
constexpr uint8_t PAIRING_VERSION = 0x01;

// Advertisement manufacturer data: company ID 0xFFFF (little-endian FF FF),
// then a state byte, then a 3-byte hint only in state 0x10.
constexpr uint8_t ADV_STATE_NORMAL  = 0x10;  // key present, followed by hint
constexpr uint8_t ADV_STATE_PAIRING = 0x11;  // pairing window open
constexpr uint8_t ADV_STATE_NO_KEY  = 0x12;  // no key provisioned

// ---------------------------------------------------------------------------
// Timing
// ---------------------------------------------------------------------------
constexpr uint32_t DEBOUNCE_MS = 30;             // settle delay + release debounce
constexpr uint32_t PAIRING_HOLD_MS = 5000;       // hold LOCK this long => pairing mode
constexpr uint32_t PAIRING_SCAN_TIMEOUT_MS = 12000;  // pairing scan window
// Direct connect by stored address. The app advertises in LOW_LATENCY mode
// (~100 ms interval), so a valid address connects well within 1 s. Android
// picks a new random address every time advertising restarts. The app no longer
// restarts it after a normal disconnect, so the address stays valid across
// presses; it can still go stale (Android's own address timer, Bluetooth toggle,
// app restart, pairing), so a stale address must fail fast.
constexpr uint32_t DIRECT_CONNECT_TIMEOUT_MS = 1000;
constexpr uint32_t CONNECT_TIMEOUT_MS = 2000;    // connect to an address just seen in a scan
// Fallback scan when the stored address is stale. Advert interval is ~100 ms
// (LOW_LATENCY) and scan window == interval, so a match is typically seen in
// 0.2-0.5 s. 2500 ms is ~25 advert intervals of margin for worst-case (noise,
// momentary advertiser restart); it was 4000.
constexpr uint32_t RESCAN_TIMEOUT_MS = 2500;
constexpr uint32_t RELEASE_WAIT_MS = 10000;      // wait for buttons to be released before sleep
constexpr uint64_t STUCK_RECHECK_US = 60ULL * 1000000ULL;  // timer wake if a button is stuck low
constexpr uint32_t HARD_DEADLINE_MS = 45000;     // safety net: restart if anything hangs

// Fast connection parameters (units: interval 1.25 ms, supervision timeout 10 ms).
constexpr uint16_t CONN_MIN_INTERVAL = 6;    // 7.5 ms
constexpr uint16_t CONN_MAX_INTERVAL = 12;   // 15 ms
constexpr uint16_t CONN_LATENCY = 0;
constexpr uint16_t CONN_SUPERVISION_TIMEOUT = 200;  // 2 s
