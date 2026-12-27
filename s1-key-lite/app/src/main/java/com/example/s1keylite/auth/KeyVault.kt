package com.example.s1keylite.auth

import android.content.Context
import android.security.keystore.KeyProperties
import android.security.keystore.KeyProtection
import com.example.s1keylite.model.Protocol
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private const val HMAC_ALG = "HmacSHA256"

private fun validKey(key: ByteArray): Boolean = key.size == Protocol.KEY_SIZE && key.any { it.toInt() != 0 }

private fun macFor(key: ByteArray): Mac = Mac.getInstance(HMAC_ALG).apply { init(SecretKeySpec(key, HMAC_ALG)) }

/** Holds the one shared key. Callers get a ready `Mac`, never the key bytes. */
interface KeyVault {
  /** True only if a `Mac` can be initialised from the stored key. */
  fun isProvisioned(): Boolean

  /**
   * Atomically replaces the stored key. Rejects a key that is not 32 bytes or is all zero.
   * Returns false with the previous key left intact when nothing could be stored.
   */
  fun provision(key: ByteArray): Boolean

  /** An initialised HmacSHA256, or null when there is no key or it is unusable. */
  fun newMac(): Mac?

  fun wipe()
}

class InMemoryKeyVault : KeyVault {
  private var key: ByteArray? = null

  @Synchronized override fun isProvisioned(): Boolean = key != null

  @Synchronized
  override fun provision(key: ByteArray): Boolean {
    if (!validKey(key)) return false
    this.key = key.copyOf()
    return true
  }

  @Synchronized override fun newMac(): Mac? = key?.let { macFor(it) }

  @Synchronized
  override fun wipe() {
    key?.fill(0)
    key = null
  }
}

/** Software fallback: `files/s1key.bin`, app-private. Replace is write-temp-then-rename. */
class FileKeyVault(
  private val file: File,
  private val rename: (File, File) -> Boolean = ::atomicRename,
) : KeyVault {
  private val tmp: File = File(file.parentFile, file.name + ".tmp")

  override fun isProvisioned(): Boolean = newMac() != null

  override fun provision(key: ByteArray): Boolean {
    if (!validKey(key)) return false
    return try {
      file.parentFile?.mkdirs()
      tmp.writeBytes(key)
      if (rename(tmp, file)) {
        true
      } else {
        tmp.delete()
        false
      }
    } catch (_: Exception) {
      tmp.delete()
      false
    }
  }

  override fun newMac(): Mac? {
    if (!file.isFile || file.length() != Protocol.KEY_SIZE.toLong()) return null
    val k =
      try {
        file.readBytes()
      } catch (_: Exception) {
        return null
      }
    return try {
      if (validKey(k)) macFor(k) else null
    } catch (_: Exception) {
      null
    } finally {
      k.fill(0)
    }
  }

  override fun wipe() {
    try {
      if (file.exists()) {
        file.writeBytes(ByteArray(Protocol.KEY_SIZE))
        file.delete()
      }
      tmp.delete()
    } catch (_: Exception) {
    }
  }

  companion object {
    fun atomicRename(from: File, to: File): Boolean =
      try {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        true
      } catch (_: Exception) {
        false
      }
  }
}

/**
 * Android Keystore HMAC key, with [FileKeyVault] as fallback when the import or the first
 * `Mac.init` fails on this vendor build. Not unit-testable on the JVM.
 */
class KeystoreKeyVault(context: Context) : KeyVault {
  private val fallback = FileKeyVault(File(context.applicationContext.filesDir, "s1key.bin"))

  private fun keystore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

  private fun keystoreHasKey(): Boolean =
    try {
      keystore().containsAlias(ALIAS)
    } catch (_: Exception) {
      false
    }

  private fun keystoreMac(): Mac? =
    try {
      val key = keystore().getKey(ALIAS, null) ?: return null
      Mac.getInstance(HMAC_ALG).apply { init(key) }
    } catch (_: Exception) {
      null
    }

  override fun isProvisioned(): Boolean = newMac() != null

  override fun provision(key: ByteArray): Boolean {
    if (!validKey(key)) return false
    try {
      keystore().setEntry(
        ALIAS,
        KeyStore.SecretKeyEntry(SecretKeySpec(key, KeyProperties.KEY_ALGORITHM_HMAC_SHA256)),
        KeyProtection.Builder(KeyProperties.PURPOSE_SIGN).setDigests(KeyProperties.DIGEST_SHA256).build(),
      )
      val mac = keystoreMac()
      if (mac != null) {
        mac.doFinal(ByteArray(1)) // proves Mac.init works on this build
        fallback.wipe()
        return true
      }
    } catch (_: Exception) {
    }
    // Keystore path failed: replace the fallback file atomically, then drop the alias.
    if (!fallback.provision(key)) return false
    try {
      keystore().deleteEntry(ALIAS)
    } catch (_: Exception) {
    }
    return true
  }

  override fun newMac(): Mac? = if (keystoreHasKey()) keystoreMac() else fallback.newMac()

  override fun wipe() {
    try {
      keystore().deleteEntry(ALIAS)
    } catch (_: Exception) {
    }
    fallback.wipe()
  }

  private companion object {
    const val ALIAS = "s1key_lite_hmac_v1"
  }
}
