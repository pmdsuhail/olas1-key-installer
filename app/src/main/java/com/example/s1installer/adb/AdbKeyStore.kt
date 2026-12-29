package com.example.s1installer.adb

import android.content.Context
import dadb.AdbKeyPair
import java.io.File

/** Persists one RSA ADB keypair under `filesDir/adb/{adbkey,adbkey.pub}`. */
class AdbKeyStore(private val context: Context) {
  /** Returns the keypair and the public key text, generating the files safely on first use. */
  @Synchronized
  fun getOrCreate(): Pair<AdbKeyPair, String> {
    val adbDir = File(context.filesDir, "adb").apply { mkdirs() }
    val privFile = File(adbDir, "adbkey")
    val pubFile = File(adbDir, "adbkey.pub")
    if (!privFile.exists() || !pubFile.exists() || privFile.length() == 0L || pubFile.length() == 0L) {
      privFile.delete()
      pubFile.delete()
      AdbKeyPair.generate(privFile, pubFile)
    }
    return try {
      AdbKeyPair.read(privFile, pubFile) to pubFile.readText().trim()
    } catch (_: Exception) {
      // Regenerate once if stored key files were corrupted on an interrupted run.
      privFile.delete()
      pubFile.delete()
      AdbKeyPair.generate(privFile, pubFile)
      AdbKeyPair.read(privFile, pubFile) to pubFile.readText().trim()
    }
  }
}
