package com.example.s1keylite.auth

import android.util.Log
import java.security.MessageDigest

/** Password gate for the hidden ADB terminal. Compares the SHA-256 of the input to a baked-in digest. */
object AdminGate {
  private const val TAG = "AdminGate"
  private const val PLACEHOLDER_HASH_HEX = "4205e8fcaada4c2f29ad92da66dc2b1966ae9084100c7aa34852f6cd19fba301"

  // Placeholder digest of "s1admin". Replace before real use.
  private const val PASSWORD_HASH_HEX = PLACEHOLDER_HASH_HEX

  fun check(input: String): Boolean {
    if (PASSWORD_HASH_HEX == PLACEHOLDER_HASH_HEX) {
      Log.w(TAG, "still using the placeholder s1admin password hash; replace PASSWORD_HASH_HEX before real use")
    }
    return hex(sha256(input)) == PASSWORD_HASH_HEX
  }

  private fun sha256(s: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))

  private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
