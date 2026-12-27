#include "auth.h"

#include <Preferences.h>
#include <mbedtls/md.h>
#include <mbedtls/platform_util.h>
#include <string.h>

void zeroize(void* data, size_t len) { mbedtls_platform_zeroize(data, len); }

bool isAllZero(const uint8_t* data, size_t len) {
  uint8_t acc = 0;
  for (size_t i = 0; i < len; i++) acc |= data[i];
  return acc == 0;
}

static bool hmacFull(const uint8_t key[KEY_SIZE], const uint8_t* msg, size_t msgLen, uint8_t out[32]) {
  const mbedtls_md_info_t* info = mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
  if (!info) return false;
  return mbedtls_md_hmac(info, key, KEY_SIZE, msg, msgLen, out) == 0;
}

bool hmacTag(const uint8_t key[KEY_SIZE], const uint8_t nonce[NONCE_SIZE], uint8_t op, uint8_t tag[TAG_SIZE]) {
  uint8_t msg[4 + NONCE_SIZE + 1];
  memcpy(msg, "S1L1", 4);
  memcpy(msg + 4, nonce, NONCE_SIZE);
  msg[4 + NONCE_SIZE] = op;
  uint8_t full[32];
  bool ok = hmacFull(key, msg, sizeof(msg), full);
  if (ok) memcpy(tag, full, TAG_SIZE);
  zeroize(full, sizeof(full));
  return ok;
}

bool keyHint(const uint8_t key[KEY_SIZE], uint8_t out[HINT_SIZE]) {
  static const char label[] = "S1L1-HINT";
  uint8_t full[32];
  bool ok = hmacFull(key, reinterpret_cast<const uint8_t*>(label), sizeof(label) - 1, full);
  if (ok) memcpy(out, full, HINT_SIZE);
  zeroize(full, sizeof(full));
  return ok;
}

bool loadKey(uint8_t key[KEY_SIZE]) {
  Preferences p;
  if (!p.begin("s1key", true)) return false;
  size_t n = p.getBytes("k", key, KEY_SIZE);
  p.end();
  if (n != KEY_SIZE || isAllZero(key, KEY_SIZE)) {
    zeroize(key, KEY_SIZE);
    return false;
  }
  return true;
}

bool saveKey(const uint8_t key[KEY_SIZE]) {
  if (isAllZero(key, KEY_SIZE)) return false;
  Preferences p;
  if (!p.begin("s1key", false)) return false;
  bool ok = p.putBytes("k", key, KEY_SIZE) == KEY_SIZE;
  uint8_t back[KEY_SIZE] = {0};
  if (ok) ok = p.getBytes("k", back, KEY_SIZE) == KEY_SIZE && memcmp(back, key, KEY_SIZE) == 0;
  zeroize(back, sizeof(back));
  p.end();
  return ok;
}

void wipeKey() {
  Preferences p;
  if (!p.begin("s1key", false)) return;
  p.remove("k");
  p.end();
}

#ifdef AUTH_SELFTEST
static bool hexEq(const uint8_t* data, size_t len, const char* hex) {
  for (size_t i = 0; i < len; i++) {
    char b[3];
    snprintf(b, sizeof(b), "%02x", data[i]);
    if (hex[2 * i] != b[0] || hex[2 * i + 1] != b[1]) return false;
  }
  return true;
}

void selfTest() {
  uint8_t key[KEY_SIZE], nonce[NONCE_SIZE], tag[TAG_SIZE], hint[HINT_SIZE];
  for (size_t i = 0; i < KEY_SIZE; i++) key[i] = (uint8_t)i;
  for (size_t i = 0; i < NONCE_SIZE; i++) nonce[i] = (uint8_t)(0xa0 + i);
  const char* fail = nullptr;
  if (!hmacTag(key, nonce, 0x01, tag) || !hexEq(tag, TAG_SIZE, "14d83c2e6fd222eb7bc25f220f537b01")) {
    fail = "tag01";
  } else if (!hmacTag(key, nonce, 0x70, tag) || !hexEq(tag, TAG_SIZE, "1d467fc98a66454e53f402cc8da5fab4")) {
    fail = "tag70";
  } else if (!keyHint(key, hint) || !hexEq(hint, HINT_SIZE, "61c2bd")) {
    fail = "hint";
  }
  if (fail) Serial.printf("AUTH_SELFTEST FAIL %s\n", fail);
  else Serial.println("AUTH_SELFTEST ok");
  zeroize(key, sizeof(key));
}
#endif
