// HMAC-SHA256 challenge-response helpers and key storage (NVS). No BLE here.
#pragma once

#include <Arduino.h>

#include "config.h"

// tag = first 16 bytes of HMAC-SHA256(key, "S1L1" || nonce || op).
bool hmacTag(const uint8_t key[KEY_SIZE], const uint8_t nonce[NONCE_SIZE], uint8_t op, uint8_t tag[TAG_SIZE]);

// hint = first 3 bytes of HMAC-SHA256(key, "S1L1-HINT").
bool keyHint(const uint8_t key[KEY_SIZE], uint8_t out[HINT_SIZE]);

// NVS namespace "s1key", key "k", 32 raw bytes.
bool loadKey(uint8_t key[KEY_SIZE]);
bool saveKey(const uint8_t key[KEY_SIZE]);  // writes, then reads back and compares
void wipeKey();

bool isAllZero(const uint8_t* data, size_t len);
void zeroize(void* data, size_t len);

#ifdef AUTH_SELFTEST
void selfTest();  // prints "AUTH_SELFTEST ok" or "AUTH_SELFTEST FAIL <which>"
#endif
