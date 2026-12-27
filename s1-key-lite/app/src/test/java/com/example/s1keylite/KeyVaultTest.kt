package com.example.s1keylite

import com.example.s1keylite.auth.FileKeyVault
import com.example.s1keylite.auth.InMemoryKeyVault
import com.example.s1keylite.auth.KeyAuthEngine
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class KeyVaultTest {
  @get:Rule val tmp = TemporaryFolder()

  private val nonce = ByteArray(16) { it.toByte() }
  private fun keyA() = ByteArray(32) { (it + 1).toByte() }
  private fun keyB() = ByteArray(32) { (it + 101).toByte() }

  private fun tag(v: com.example.s1keylite.auth.KeyVault) =
    bytesToHex(KeyAuthEngine.computeTag(v.newMac()!!, nonce, 0x01))

  @Test
  fun `in memory vault provisions and wipes`() {
    val v = InMemoryKeyVault()
    assertFalse(v.isProvisioned())
    assertNull(v.newMac())
    assertTrue(v.provision(keyA()))
    assertTrue(v.isProvisioned())
    assertNotNull(v.newMac())
    v.wipe()
    assertFalse(v.isProvisioned())
  }

  @Test
  fun `provision rejects wrong size and all zero and keeps the old key`() {
    val v = InMemoryKeyVault()
    v.provision(keyA())
    val before = tag(v)
    assertFalse(v.provision(ByteArray(31) { 1 }))
    assertFalse(v.provision(ByteArray(33) { 1 }))
    assertFalse(v.provision(ByteArray(32)))
    assertEquals(before, tag(v))
  }

  @Test
  fun `file vault round trip and replace`() {
    val v = FileKeyVault(File(tmp.root, "s1key.bin"))
    assertFalse(v.isProvisioned())
    assertTrue(v.provision(keyA()))
    val a = tag(v)
    assertTrue(v.provision(keyB()))
    assertTrue(tag(v) != a)
    assertFalse(File(tmp.root, "s1key.bin.tmp").exists())
  }

  @Test
  fun `file vault rejects bad keys`() {
    val v = FileKeyVault(File(tmp.root, "s1key.bin"))
    assertFalse(v.provision(ByteArray(32)))
    assertFalse(v.provision(ByteArray(5) { 1 }))
    assertFalse(v.isProvisioned())
  }

  @Test
  fun `file vault rename failure keeps the old key`() {
    var failRename = false
    val f = File(tmp.root, "s1key.bin")
    val v = FileKeyVault(f, rename = { from, to -> if (failRename) false else FileKeyVault.atomicRename(from, to) })
    assertTrue(v.provision(keyA()))
    val before = tag(v)
    failRename = true
    assertFalse(v.provision(keyB()))
    assertEquals(before, tag(v))
    assertFalse(File(tmp.root, "s1key.bin.tmp").exists())
  }

  @Test
  fun `file vault wipe removes the key`() {
    val v = FileKeyVault(File(tmp.root, "s1key.bin"))
    v.provision(keyA())
    v.wipe()
    assertFalse(v.isProvisioned())
    assertNull(v.newMac())
  }
}
