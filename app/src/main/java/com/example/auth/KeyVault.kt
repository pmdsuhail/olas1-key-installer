package com.example.auth

import android.content.Context
import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import com.example.model.Protocol
import java.io.File
import java.security.KeyStore
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private const val HMAC_ALG = "HmacSHA256"

/** Holds the one shared key. Callers get a ready `Mac`, never the key bytes. */
interface KeyVault {
  fun isProvisioned(): Boolean

  /** Stores a 32-byte key. Returns false if no storage worked. The array is not retained. */
  fun provision(key32: ByteArray): Boolean

  /** A new `Mac` initialised for HmacSHA256 with the stored key. Throws if not provisioned. */
  fun mac(): Mac

  fun wipe()

  /** Short note for the UI, for example "software key storage". Empty when nothing to report. */
  val storageNote: String
    get() = ""

  /** First 6 bytes of HMAC(key, "S1KEY-FP") as 12 lowercase hex characters, or "" if not provisioned. */
  fun fingerprint(): String {
    if (!isProvisioned()) return ""
    return try {
      val m = mac()
      m.update(Protocol.FINGERPRINT_LABEL)
      Hex.encode(m.doFinal().copyOfRange(0, 6))
    } catch (_: Exception) {
      ""
    }
  }
}

class InMemoryKeyVault : KeyVault {
  private var key: ByteArray? = null

  override fun isProvisioned(): Boolean = key != null

  override fun provision(key32: ByteArray): Boolean {
    if (key32.size != 32) return false
    key = key32.copyOf()
    return true
  }

  override fun mac(): Mac {
    val k = key ?: throw IllegalStateException("not provisioned")
    return Mac.getInstance(HMAC_ALG).apply { init(SecretKeySpec(k, HMAC_ALG)) }
  }

  override fun wipe() {
    key?.fill(0)
    key = null
  }
}

/** Software fallback: `files/s1key.bin`, app-private. */
class FileKeyVault(private val file: File) : KeyVault {
  override val storageNote: String = "software key storage"

  override fun isProvisioned(): Boolean = file.isFile && file.length() == 32L

  override fun provision(key32: ByteArray): Boolean {
    if (key32.size != 32) return false
    return try {
      file.parentFile?.mkdirs()
      file.writeBytes(key32)
      true
    } catch (_: Exception) {
      false
    }
  }

  override fun mac(): Mac {
    val k = file.readBytes()
    try {
      return Mac.getInstance(HMAC_ALG).apply { init(SecretKeySpec(k, HMAC_ALG)) }
    } finally {
      k.fill(0)
    }
  }

  override fun wipe() {
    try {
      if (file.exists()) {
        file.writeBytes(ByteArray(32))
        file.delete()
      }
    } catch (_: Exception) {
    }
  }
}

/**
 * Android Keystore HMAC key. Falls back to [FileKeyVault] when the import or the first
 * `Mac.init` throws on this vendor build.
 */
class KeystoreKeyVault(context: Context) : KeyVault {
  private val fallback = FileKeyVault(File(context.applicationContext.filesDir, "s1key.bin"))

  override val storageNote: String
    get() = if (keystoreHasKey()) "" else if (fallback.isProvisioned()) fallback.storageNote else ""

  private fun keystore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

  private fun keystoreHasKey(): Boolean =
    try {
      keystore().containsAlias(ALIAS)
    } catch (_: Exception) {
      false
    }

  override fun isProvisioned(): Boolean = keystoreHasKey() || fallback.isProvisioned()

  override fun provision(key32: ByteArray): Boolean {
    if (key32.size != 32) return false
    wipe()
    try {
      val ks = keystore()
      ks.setEntry(
        ALIAS,
        KeyStore.SecretKeyEntry(SecretKeySpec(key32, KeyProperties.KEY_ALGORITHM_HMAC_SHA256)),
        KeyProtection.Builder(KeyProperties.PURPOSE_SIGN)
          .setDigests(KeyProperties.DIGEST_SHA256)
          .build(),
      )
      keystoreMac().doFinal(ByteArray(1)) // proves Mac.init works on this build
      return true
    } catch (_: Exception) {
      try {
        keystore().deleteEntry(ALIAS)
      } catch (_: Exception) {
      }
    }
    return fallback.provision(key32)
  }

  private fun keystoreMac(): Mac {
    val key = keystore().getKey(ALIAS, null)
    return Mac.getInstance(HMAC_ALG).apply { init(key) }
  }

  override fun mac(): Mac = if (keystoreHasKey()) keystoreMac() else fallback.mac()

  override fun wipe() {
    try {
      keystore().deleteEntry(ALIAS)
    } catch (_: Exception) {
    }
    fallback.wipe()
  }

  private companion object {
    const val ALIAS = "s1key_hmac_v1"
  }
}

object Hex {
  fun encode(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

  /** Strict key parse: 64 hex chars after stripping spaces, colons and a 0x prefix. Not all zeros. */
  fun parseKeyOrNull(input: String): ByteArray? {
    val clean = input.trim().replace(" ", "").replace(":", "").removePrefix("0x").removePrefix("0X")
    if (clean.length != 64 || !clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
      return null
    }
    val bytes = ByteArray(32) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    if (bytes.all { it.toInt() == 0 }) return null
    return bytes
  }
}
