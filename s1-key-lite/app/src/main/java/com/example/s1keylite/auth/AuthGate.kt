package com.example.s1keylite.auth

import com.example.s1keylite.model.Protocol
import com.example.s1keylite.model.RemoteOp
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Maps 1:1 to the ATT reply in the GATT manager. */
sealed interface GateResult {
  /** `run != null`: reply GATT_SUCCESS, then start the command. */
  data class Ok(val run: RemoteOp?) : GateResult

  /** `lockoutStarted`: the manager cancels the connection after replying. */
  data class Rejected(val att: Int, val strike: Boolean = false, val lockoutStarted: Boolean = false) : GateResult
}

sealed interface PairingRead {
  /** 33 bytes: 0x01 || key. */
  class Data(val bytes: ByteArray) : PairingRead

  object Denied : PairingRead
}

data class GateSnapshot(val keyProvisioned: Boolean, val pairingOpen: Boolean)

/** Challenge reads are only valid at offset 0; anything else issues nothing. */
fun isValidChallengeOffset(offset: Int): Boolean = offset == 0

/**
 * All pairing and command decisions, pure Kotlin. Every public method takes [lock], runs
 * [expireIfDue] first and fires [onState] after the lock is released. [onState] carries no
 * values; the caller reads [snapshot].
 */
class AuthGate(
  private val vault: KeyVault,
  private val engine: KeyAuthEngine,
  private val clock: () -> Long,
  private val rng: SecureRandom,
  private val onState: () -> Unit,
) {
  private val lock = Any()
  private var session: PairingSession? = null
  private var keyProvisioned: Boolean = vault.isProvisioned()
  private val verified = HashSet<String>()
  private var dirty = false

  private fun <T> locked(block: () -> T): T {
    var fire = false
    val result =
      synchronized(lock) {
        expireIfDue()
        val v = block()
        fire = dirty
        dirty = false
        v
      }
    if (fire) onState()
    return result
  }

  private fun expireIfDue() {
    val s = session ?: return
    val now = clock()
    if (now >= s.deadline) {
      closeSession()
      return
    }
    val bound = s.boundAddr
    if (bound != null && now - s.boundAtMs > BIND_TIMEOUT_MS) {
      s.boundAddr = null
      engine.onDisconnect(bound)
    }
  }

  private fun closeSession() {
    val s = session ?: return
    if (s.open) dirty = true
    s.zero()
    session = null
  }

  /** Generates a fresh pending key and arms the window. `pairingOpen` stays false until confirmed. */
  fun beginPairing(): Boolean =
    locked {
      try {
        closeSession()
        val key = ByteArray(Protocol.KEY_SIZE)
        do {
          rng.nextBytes(key)
        } while (key.all { it.toInt() == 0 })
        session = PairingSession(key, clock() + PAIRING_WINDOW_MS)
        true
      } catch (_: Exception) {
        false
      }
    }

  /** From the current-token success of a 0x11 advert. No-op when the window is no longer armed. */
  fun onAdvertisingConfirmed() {
    locked {
      val s = session
      if (s != null && !s.open) {
        s.open = true
        dirty = true
      }
    }
  }

  fun endPairing() {
    locked { closeSession() }
  }

  /** 0x11 while armed, else 0x10 with a key, else 0x12. */
  fun advertState(): Int =
    locked {
      when {
        session != null -> Protocol.ADVERT_PAIRING
        keyProvisioned -> Protocol.ADVERT_NORMAL
        else -> Protocol.ADVERT_NO_KEY
      }
    }

  fun isPairing(): Boolean = locked { session != null }

  fun onChallengeRead(addr: String): ByteArray = locked { engine.issueChallenge(addr) }

  fun onPairingRead(addr: String): PairingRead =
    locked {
      val s = session
      if (s == null || !s.open) return@locked PairingRead.Denied
      val bound = s.boundAddr
      if (bound != null && bound != addr) return@locked PairingRead.Denied
      if (bound == null) {
        s.boundAddr = addr
        s.boundAtMs = clock()
        engine.clearAddress(addr)
      }
      PairingRead.Data(byteArrayOf(Protocol.PAIRING_VERSION.toByte()) + s.key)
    }

  /** Verified on this connection, or currently bound as the pairing session. */
  fun isActive(addr: String): Boolean = locked { verified.contains(addr) || session?.boundAddr == addr }

  fun snapshot(): GateSnapshot = locked { GateSnapshot(keyProvisioned, session?.open == true) }

  fun onCommandWrite(addr: String, value: ByteArray): GateResult =
    locked {
      if (value.size != Protocol.COMMAND_SIZE) return@locked Rejected(ATT_INVALID_ATTRIBUTE_LENGTH)
      val opcode = value[0].toInt() and 0xFF
      val tag = value.copyOfRange(1, value.size)
      val isConfirm = opcode == Protocol.PAIR_CONFIRM
      val op = if (isConfirm) null else RemoteOp.fromWire(value[0])
      if (!isConfirm && op == null) return@locked Rejected(ATT_REQUEST_NOT_SUPPORTED)

      val s = session
      val mac: Mac
      if (isConfirm) {
        if (s == null || !s.open || s.boundAddr != addr) return@locked Rejected(Protocol.ATT_NOT_PAIRED)
        mac = Mac.getInstance(HMAC_ALG).apply { init(SecretKeySpec(s.key, HMAC_ALG)) }
      } else {
        if (!keyProvisioned) return@locked Rejected(Protocol.ATT_NOT_PAIRED)
        mac = vault.newMac() ?: return@locked Rejected(Protocol.ATT_NOT_PAIRED)
      }
      if (engine.lockoutRemainingMs(addr) > 0L) return@locked Rejected(Protocol.ATT_RATE_LIMITED)

      when (engine.verify(addr, opcode, tag, mac)) {
        VerifyResult.RATE_LIMITED -> Rejected(Protocol.ATT_RATE_LIMITED)
        VerifyResult.REPLAY_REJECTED ->
          Rejected(Protocol.ATT_REPLAY_REJECTED, strike = true, lockoutStarted = engine.lockoutRemainingMs(addr) > 0L)
        VerifyResult.AUTH_FAILED ->
          Rejected(Protocol.ATT_AUTH_FAILED, strike = true, lockoutStarted = engine.lockoutRemainingMs(addr) > 0L)
        VerifyResult.OK -> {
          if (isConfirm && s != null) {
            // Commit before the reply: the failure mode is "app paired, fob not", never the reverse.
            if (!vault.provision(s.key)) return@locked Rejected(Protocol.ATT_STORE_FAILED)
            engine.reset()
            closeSession()
            keyProvisioned = true
            dirty = true
            verified.add(addr)
            GateResult.Ok(null)
          } else {
            verified.add(addr)
            GateResult.Ok(op)
          }
        }
      }
    }

  fun onDisconnect(addr: String) {
    locked {
      engine.onDisconnect(addr)
      val s = session
      if (s != null && s.boundAddr == addr) s.boundAddr = null
      verified.remove(addr)
    }
  }

  /** 3-byte advert hint, or null when no usable key. */
  fun currentHint(): ByteArray? =
    locked {
      if (!keyProvisioned) null else vault.newMac()?.let { KeyAuthEngine.computeHint(it) }
    }

  private fun Rejected(att: Int, strike: Boolean = false, lockoutStarted: Boolean = false): GateResult =
    GateResult.Rejected(att, strike, lockoutStarted)

  companion object {
    const val PAIRING_WINDOW_MS = 30_000L
    const val BIND_TIMEOUT_MS = 5_000L

    // ATT codes that are not application-defined (same values as BluetoothGatt.GATT_*).
    const val ATT_READ_NOT_PERMITTED = 0x02
    const val ATT_REQUEST_NOT_SUPPORTED = 0x06
    const val ATT_INVALID_OFFSET = 0x07
    const val ATT_INVALID_ATTRIBUTE_LENGTH = 0x0D

    private const val HMAC_ALG = "HmacSHA256"
  }
}
