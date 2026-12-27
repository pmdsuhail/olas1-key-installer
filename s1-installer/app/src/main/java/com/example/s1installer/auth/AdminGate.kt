package com.example.s1installer.auth

import android.util.Log
import java.security.MessageDigest

/** Password gate for Mechanic Mode. Compares the SHA-256 of the input to a baked-in digest. */
object AdminGate {
  private const val TAG = "AdminGate"
  // SHA-256("admin"), lowercase hex.
  private const val PLACEHOLDER_HASH_HEX = "8c6976e5b5410415bde908bd4dee15dfb167a9c873fc4bb8a81f6f2ab448a918"
  private const val PASSWORD_HASH_HEX = PLACEHOLDER_HASH_HEX

  fun check(input: String): Boolean {
    if (PASSWORD_HASH_HEX == PLACEHOLDER_HASH_HEX) {
      Log.w(TAG, "still using the placeholder 'admin' password hash; replace PASSWORD_HASH_HEX before real use")
    }
    return hex(sha256(input)) == PASSWORD_HASH_HEX
  }

  private fun sha256(s: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))

  private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
