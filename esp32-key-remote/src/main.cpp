// S1 Key Lite BLE remote for Seeed Studio XIAO ESP32-C6.
//
// Lives in deep sleep. A button press wakes the chip (EXT1, any pin LOW), the
// firmware reads a one-time nonce from the S1 Key Lite app, writes opcode ||
// HMAC-SHA256 tag over BLE, then goes back to sleep. Everything runs once in
// setup(); loop() is never reached. Pairing (hold Lock 5 s while the app is in
// its pairing window) transfers a random key that is confirmed before storing.

#include <Arduino.h>
#include <NimBLEDevice.h>
#include <Preferences.h>
#include <driver/rtc_io.h>
#include <esp_sleep.h>
#include <esp_timer.h>

#include "auth.h"
#include "config.h"

static const gpio_num_t BUTTONS[] = {UNLOCK_BUTTON, LOCK_BUTTON, BOOT_BUTTON};

// ---------------------------------------------------------------------------
// LED (optional feedback)
// ---------------------------------------------------------------------------
static void ledSet(bool on) { digitalWrite(USER_LED, (on != LED_ACTIVE_LOW) ? HIGH : LOW); }

static void ledBlink(int count, uint32_t onMs, uint32_t offMs) {
  for (int i = 0; i < count; i++) {
    ledSet(true);
    delay(onMs);
    ledSet(false);
    delay(offMs);
  }
}

static void ledOk() { ledBlink(2, 80, 120); }     // command / pairing succeeded
static void ledFail() { ledBlink(5, 40, 60); }    // command / pairing failed

// ---------------------------------------------------------------------------
// Buttons
// ---------------------------------------------------------------------------
static bool isPressed(gpio_num_t pin) { return digitalRead(pin) == LOW; }

static void initButtons() {
  for (gpio_num_t pin : BUTTONS) {
    rtc_gpio_deinit(pin);  // EXT1 left the pad in RTC/LP mode; hand it back to the digital GPIO matrix
    pinMode(pin, INPUT_PULLUP);
  }
}

// Which button woke us. The EXT1 status mask is authoritative (EXT1 is
// level-triggered, so the pin really was LOW at wake). After a settle delay we
// re-read the pins; that resolves the multi-bit case. A tap released before
// boot finished still counts, because EXT1 already proved it was pressed.
static int wakeButton(uint64_t ext1Mask) {
  delay(DEBOUNCE_MS);
  int first = -1;
  for (gpio_num_t pin : BUTTONS) {
    if (!(ext1Mask & (1ULL << pin))) continue;
    if (first < 0) first = pin;
    if (isPressed(pin)) return pin;
  }
  if (first >= 0) return first;
  for (gpio_num_t pin : BUTTONS) {
    if (isPressed(pin)) return pin;
  }
  return -1;
}

// LOCK long-press state machine. HELD -> (release seen) RELEASING -> (stays
// released for DEBOUNCE_MS) SHORT; RELEASING -> (bounce, pressed again) HELD;
// HELD for PAIRING_HOLD_MS since boot -> LONG.
enum class Hold { Short, Long };

static Hold waitLockHold() {
  enum class S { Held, Releasing } state = S::Held;
  uint32_t releaseStart = 0;
  for (;;) {
    uint32_t now = millis();  // millis() starts at boot, i.e. right after the wake press
    bool pressed = isPressed(LOCK_BUTTON);
    switch (state) {
      case S::Held:
        if (now >= PAIRING_HOLD_MS) return Hold::Long;
        if (!pressed) {
          state = S::Releasing;
          releaseStart = now;
        }
        break;
      case S::Releasing:
        if (pressed) {
          state = S::Held;
        } else if (now - releaseStart >= DEBOUNCE_MS) {
          return Hold::Short;
        }
        break;
    }
    delay(5);
  }
}

static uint8_t opcodeFor(int pin) {
  if (pin == UNLOCK_BUTTON) return OP_UNLOCK;
  if (pin == BOOT_BUTTON) return OP_BOOT;
  return OP_LOCK;
}

// ---------------------------------------------------------------------------
// Stored scooter address (NVS, survives power loss)
// ---------------------------------------------------------------------------
static Preferences prefs;

static bool loadPeer(NimBLEAddress& out) {
  prefs.begin("s1key", true);
  String addr = prefs.getString("addr", "");
  uint8_t type = prefs.getUChar("type", BLE_ADDR_RANDOM);
  prefs.end();
  if (addr.length() != 17) return false;
  out = NimBLEAddress(std::string(addr.c_str()), type);
  return !out.isNull();
}

static void savePeer(const NimBLEAddress& addr) {
  prefs.begin("s1key", false);
  prefs.putString("addr", addr.toString().c_str());
  prefs.putUChar("type", addr.getType());  // Android advertises with a random address (type 1)
  prefs.end();
  Serial.printf("Stored scooter %s type %u\n", addr.toString().c_str(), addr.getType());
}

// ---------------------------------------------------------------------------
// BLE
// ---------------------------------------------------------------------------
static void bleInit() {
  if (!NimBLEDevice::isInitialized()) NimBLEDevice::init("");
}

enum class ScanMode { Normal, Pairing };

static volatile bool scanFound = false;
static NimBLEAddress scanAddr;
static ScanMode scanMode = ScanMode::Normal;
static uint8_t scanHint[HINT_SIZE];

// Scan filter (design 7.3). Normal: state 0x10 with our hint, or no manufacturer
// data at all. Pairing: only state 0x11. Everything else is skipped.
static bool advertAccepted(const NimBLEAdvertisedDevice* dev) {
  if (!dev->haveManufacturerData()) return scanMode == ScanMode::Normal;
  std::string md = dev->getManufacturerData(0);
  if (md.size() < 3 || (uint8_t)md[0] != 0xFF || (uint8_t)md[1] != 0xFF) return false;
  uint8_t state = (uint8_t)md[2];
  if (scanMode == ScanMode::Pairing) return state == ADV_STATE_PAIRING && md.size() == 3;
  if (state != ADV_STATE_NORMAL || md.size() != 3 + HINT_SIZE) return false;
  return memcmp(md.data() + 3, scanHint, HINT_SIZE) == 0;
}

class ScanCallbacks : public NimBLEScanCallbacks {
  void onResult(const NimBLEAdvertisedDevice* dev) override {
    if (scanFound) return;
    if (!dev->isAdvertisingService(NimBLEUUID(SERVICE_UUID))) return;
    if (!advertAccepted(dev)) return;
    scanAddr = dev->getAddress();
    scanFound = true;  // main task stops the scan
  }
};
static ScanCallbacks scanCallbacks;

// Passive scan for the S1 Key Lite service UUID. Returns the first match.
static bool scanForScooter(uint32_t timeoutMs, bool blink, NimBLEAddress& out) {
  bleInit();
  NimBLEScan* scan = NimBLEDevice::getScan();
  scan->setScanCallbacks(&scanCallbacks, false);
  scan->setActiveScan(false);  // service UUID and manufacturer data are in the advertising packet itself
  scan->setDuplicateFilter(0); // a rejected advert must not hide a later accepted one
  scan->setInterval(100);
  scan->setWindow(100);        // window == interval: listen continuously
  scanFound = false;
  if (!scan->start(timeoutMs, false, true)) return false;

  uint32_t start = millis();
  uint32_t lastToggle = start;
  bool ledOn = false;
  while (!scanFound && scan->isScanning() && millis() - start < timeoutMs + 500) {
    if (blink && millis() - lastToggle >= 250) {  // 2 Hz blink = pairing mode active
      ledOn = !ledOn;
      ledSet(ledOn);
      lastToggle = millis();
    }
    delay(20);
  }
  if (scan->isScanning()) scan->stop();
  scan->clearResults();
  ledSet(false);
  if (!scanFound) return false;
  out = scanAddr;
  Serial.printf("Found scooter %s\n", out.toString().c_str());
  return true;
}

// NotReached: connect failed or service/characteristic missing.
// Failed: connected, but challenge read or write failed (reason unknowable here).
enum class Link { NotReached, Failed, Ok };

static NimBLEClient* newClient(uint32_t connectTimeoutMs) {
  bleInit();
  NimBLEClient* client = NimBLEDevice::createClient();
  if (!client) return nullptr;
  client->setConnectionParams(CONN_MIN_INTERVAL, CONN_MAX_INTERVAL, CONN_LATENCY, CONN_SUPERVISION_TIMEOUT);
  client->setConnectTimeout(connectTimeoutMs);
  return client;
}

// Read a fresh 16-byte nonce. False if the read failed, is the wrong size or is all zero.
static bool readChallenge(NimBLERemoteCharacteristic* ch, uint8_t nonce[NONCE_SIZE]) {
  NimBLEAttValue v = ch->readValue();
  if (v.length() != NONCE_SIZE) return false;
  memcpy(nonce, v.data(), NONCE_SIZE);
  if (isAllZero(nonce, NONCE_SIZE)) return false;
  return true;
}

// One complete attempt: connect, read Challenge, sign, write 17 bytes with response,
// disconnect, delete the client.
static Link runAttempt(const NimBLEAddress& addr, uint8_t op, const uint8_t key[KEY_SIZE], uint32_t connectTimeoutMs) {
  NimBLEClient* client = newClient(connectTimeoutMs);
  if (!client) return Link::NotReached;

  Link result = Link::NotReached;
  // exchangeMTU=false: the 17-byte write fits the default MTU, skip the round trip.
  if (client->connect(addr, true, false, false)) {
    NimBLERemoteService* svc = client->getService(SERVICE_UUID);
    NimBLERemoteCharacteristic* chal = svc ? svc->getCharacteristic(CHALLENGE_CHAR_UUID) : nullptr;
    NimBLERemoteCharacteristic* cmd = svc ? svc->getCharacteristic(COMMAND_CHAR_UUID) : nullptr;
    if (chal && cmd && chal->canRead() && cmd->canWrite()) {
      result = Link::Failed;
      uint8_t nonce[NONCE_SIZE];
      uint8_t frame[COMMAND_SIZE];
      if (readChallenge(chal, nonce)) {
        frame[0] = op;
        if (hmacTag(key, nonce, op, frame + 1) && cmd->writeValue(frame, sizeof(frame), true)) result = Link::Ok;
      }
      zeroize(nonce, sizeof(nonce));
      zeroize(frame, sizeof(frame));
    }
    client->disconnect();
  }
  NimBLEDevice::deleteClient(client);
  return result;
}

// Attempt 1 goes straight to the stored address. Anything but Ok (including
// Failed, which used to abort) rescans and runs one more full attempt with a
// new connection and a new Challenge read. At most two attempts.
static bool sendCommand(uint8_t op, const NimBLEAddress& stored, const uint8_t key[KEY_SIZE]) {
  if (runAttempt(stored, op, key, DIRECT_CONNECT_TIMEOUT_MS) == Link::Ok) return true;

  Serial.println("Attempt 1 failed, rescanning");
  scanMode = ScanMode::Normal;
  if (!keyHint(key, scanHint)) return false;
  NimBLEAddress found;
  if (!scanForScooter(RESCAN_TIMEOUT_MS, false, found)) return false;
  if (runAttempt(found, op, key, CONNECT_TIMEOUT_MS) != Link::Ok) return false;
  if (found != stored) savePeer(found);
  return true;
}

// Pairing: scan for a scooter in its pairing window (state 0x11), read the key,
// prove possession with a signed 0x70, and only then store key and address.
// On any failure nothing stored changes.
static bool runPairing() {
  Serial.println("Pairing mode: tap Pair in S1 Key Lite on the scooter");
  scanMode = ScanMode::Pairing;
  NimBLEAddress found;
  if (!scanForScooter(PAIRING_SCAN_TIMEOUT_MS, true, found)) return false;

  NimBLEClient* client = newClient(CONNECT_TIMEOUT_MS);
  if (!client) return false;

  bool ok = false;
  uint8_t key[KEY_SIZE] = {0};
  uint8_t nonce[NONCE_SIZE] = {0};
  uint8_t frame[COMMAND_SIZE] = {0};
  if (client->connect(found, true, false, true)) {  // exchangeMTU=true: 33-byte read in one go
    NimBLERemoteService* svc = client->getService(SERVICE_UUID);
    NimBLERemoteCharacteristic* pair = svc ? svc->getCharacteristic(PAIRING_CHAR_UUID) : nullptr;
    NimBLERemoteCharacteristic* chal = svc ? svc->getCharacteristic(CHALLENGE_CHAR_UUID) : nullptr;
    NimBLERemoteCharacteristic* cmd = svc ? svc->getCharacteristic(COMMAND_CHAR_UUID) : nullptr;
    if (pair && chal && cmd && pair->canRead() && chal->canRead() && cmd->canWrite()) {
      NimBLEAttValue pv = pair->readValue();
      if (pv.length() == PAIRING_SIZE && pv.data()[0] == PAIRING_VERSION && !isAllZero(pv.data() + 1, KEY_SIZE)) {
        memcpy(key, pv.data() + 1, KEY_SIZE);
        if (readChallenge(chal, nonce)) {
          frame[0] = OP_PAIR_CONFIRM;
          if (hmacTag(key, nonce, OP_PAIR_CONFIRM, frame + 1) && cmd->writeValue(frame, sizeof(frame), true)) {
            // The app committed before replying, so storing now is safe.
            ok = saveKey(key);
            if (ok) savePeer(found);
          }
        }
      }
    }
    client->disconnect();
  }
  NimBLEDevice::deleteClient(client);
  zeroize(key, sizeof(key));
  zeroize(nonce, sizeof(nonce));
  zeroize(frame, sizeof(frame));
  return ok;
}
// ---------------------------------------------------------------------------
// Sleep
// ---------------------------------------------------------------------------
static void goToSleep() {
  if (NimBLEDevice::isInitialized()) NimBLEDevice::deinit(true);

  // EXT1 ANY_LOW would wake us instantly if a button is still held.
  uint32_t start = millis();
  for (;;) {
    bool any = false;
    for (gpio_num_t pin : BUTTONS) any |= isPressed(pin);
    if (!any || millis() - start >= RELEASE_WAIT_MS) break;
    delay(10);
  }
  delay(DEBOUNCE_MS);

  // Arm only released buttons; a stuck one is rechecked by timer instead.
  uint64_t mask = 0;
  for (gpio_num_t pin : BUTTONS) {
    if (!isPressed(pin)) mask |= 1ULL << pin;
  }
  if (mask) {
    esp_sleep_enable_ext1_wakeup_io(mask, ESP_EXT1_WAKEUP_ANY_LOW);
    for (gpio_num_t pin : BUTTONS) {
      if (!(mask & (1ULL << pin))) continue;
      // Internal pull-up kept through deep sleep (IDF holds the pad state).
      rtc_gpio_pullup_en(pin);
      rtc_gpio_pulldown_dis(pin);
    }
  }
  if (mask != ((1ULL << UNLOCK_BUTTON) | (1ULL << LOCK_BUTTON) | (1ULL << BOOT_BUTTON))) {
    esp_sleep_enable_timer_wakeup(STUCK_RECHECK_US);
  }

  ledSet(false);
  Serial.println("Sleeping");
  Serial.flush();
  esp_deep_sleep_start();
}

// Safety net: if BLE ever blocks past HARD_DEADLINE_MS, restart. After a
// restart (not a button wake) with a stored address we just go back to sleep.
static void onDeadline(void*) { esp_restart(); }

static void armDeadline() {
  esp_timer_create_args_t args = {};
  args.callback = &onDeadline;
  args.name = "deadline";
  esp_timer_handle_t timer;
  if (esp_timer_create(&args, &timer) == ESP_OK) {
    esp_timer_start_once(timer, (uint64_t)HARD_DEADLINE_MS * 1000ULL);
  }
}

// ---------------------------------------------------------------------------
// Main flow
// ---------------------------------------------------------------------------
void setup() {
  armDeadline();
  Serial.begin(115200);
  pinMode(USER_LED, OUTPUT);
  ledSet(false);
  initButtons();

  esp_sleep_wakeup_cause_t cause = esp_sleep_get_wakeup_cause();
  int button = -1;
  if (cause == ESP_SLEEP_WAKEUP_EXT1) button = wakeButton(esp_sleep_get_ext1_wakeup_status());

#ifdef AUTH_SELFTEST
  selfTest();
#endif

  uint8_t key[KEY_SIZE] = {0};
  bool haveKey = loadKey(key);
  NimBLEAddress peer;
  bool havePeer = loadPeer(peer);
  Serial.printf("Wake cause %d, button %d, key %s, stored %s\n", (int)cause, button,
                haveKey ? "yes" : "none", havePeer ? peer.toString().c_str() : "none");
  // Without a key and a stored address there is nothing to send to.
  bool paired = haveKey && havePeer;

  enum class Action { None, Pair, Send } action = Action::None;
  uint8_t op = 0;

  if (button < 0) {
    // Power-on / reset / flash: first boot with no key stored auto-pairs.
    // Timer wake (stuck-button recheck) never pairs, to avoid draining the battery.
    if (!paired && cause != ESP_SLEEP_WAKEUP_TIMER) action = Action::Pair;
  } else if (!paired) {
    action = Action::Pair;  // any press with no key (or old firmware address only) => pair
  } else if (button == LOCK_BUTTON) {
    if (waitLockHold() == Hold::Long) {
      action = Action::Pair;
    } else {
      action = Action::Send;
      op = OP_LOCK;
    }
  } else {
    action = Action::Send;
    op = opcodeFor(button);
  }

  if (action == Action::Pair) {
    bool ok = runPairing();
    Serial.println(ok ? "Paired" : "Pairing failed");
    ok ? ledOk() : ledFail();
  } else if (action == Action::Send) {
    bool ok = sendCommand(op, peer, key);
    Serial.printf("Command 0x%02X %s\n", op, ok ? "sent" : "failed");
    ok ? ledOk() : ledFail();
  }

  zeroize(key, sizeof(key));
  goToSleep();
}

void loop() {}
