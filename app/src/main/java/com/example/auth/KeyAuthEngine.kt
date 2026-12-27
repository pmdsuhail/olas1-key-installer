package com.example.auth

import com.example.model.CommandPayload
import com.example.model.Protocol
import com.example.model.RemoteOp
import com.example.model.ResultCode
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac

/** Persists the last accepted counter. `commit` is synchronous and returns false on failure. */
interface CounterStore {
  fun load(): Long

  fun commit(counter: Long): Boolean
}

sealed class VerifyResult {
  data class Accepted(val op: RemoteOp, val counter: Long) : VerifyResult()

  /**
   * @property strike true when this rejection counted as a strike.
   * @property lockoutStarted true when this strike started a lockout for the address.
   */
  data class Rejected(
    val code: ResultCode,
    val reason: String,
    val strike: Boolean = false,
    val lockoutStarted: Boolean = false,
  ) : VerifyResult()
}

/**
 * Challenge-response verification. `clock` must be monotonic milliseconds
 * (`SystemClock.elapsedRealtime()` in production).
 *
 * `verify` consumes the nonce and decides the MAC. It does not persist the counter. The caller
 * calls `commit(counter)` after taking the single-flight lock, so a BUSY rejection never burns a
 * counter.
 */
class KeyAuthEngine(
  private val vault: KeyVault,
  private val counterStore: CounterStore,
  private val clock: () -> Long,
  private val random: SecureRandom = SecureRandom(),
) {
  private class Slot(val nonce: ByteArray, val expiresAt: Long)

  private class AddrState {
    var strikes = 0
    var lockoutUntil = 0L
    var lockoutActive = false
    var nextLockoutMs = BASE_LOCKOUT_MS
    var lastStrikeAt: Long? = null
    val issues = ArrayDeque<Long>()
  }

  private val slots = HashMap<String, Slot>()
  private val states = HashMap<String, AddrState>()
  private val trusted = HashMap<String, Long>()
  private val globalIssues = ArrayDeque<Long>()

  @Volatile
  var lastAcceptedCounter: Long = counterStore.load()
    private set

  @Volatile
  var isRevoked: Boolean = false
    private set

  fun isProvisioned(): Boolean = vault.isProvisioned()

  fun fingerprint(): String = vault.fingerprint()

  @Synchronized
  fun setRevoked(revoked: Boolean) {
    isRevoked = revoked
    slots.clear()
  }

  /** Call after the vault holds a new key. Clears all per-client state and resets the counter. */
  @Synchronized
  fun resetForNewKey(): Boolean {
    slots.clear()
    states.clear()
    trusted.clear()
    globalIssues.clear()
    isRevoked = false
    if (!counterStore.commit(0L)) return false
    lastAcceptedCounter = 0L
    return true
  }

  @Synchronized
  fun onDisconnect(address: String) {
    slots.remove(address)
    states[address]?.issues?.clear()
  }

  @Synchronized
  fun isTrusted(address: String): Boolean = isTrustedAt(address, clock())

  private fun isTrustedAt(address: String, now: Long): Boolean {
    val t = trusted[address] ?: return false
    return now - t < TRUSTED_MS
  }

  @Synchronized
  fun lockoutRemainingMs(address: String): Long {
    val st = states[address] ?: return 0L
    return refreshLockout(st, clock())
  }

  private fun refreshLockout(st: AddrState, now: Long): Long {
    if (!st.lockoutActive) return 0L
    val rem = st.lockoutUntil - now
    if (rem <= 0L) {
      st.lockoutActive = false
      st.strikes = 0
      return 0L
    }
    return rem
  }

  private fun stateFor(address: String): AddrState = states.getOrPut(address) { AddrState() }

  /** Returns a fresh 16-byte nonce, or 16 zero bytes when an issue cap is hit. */
  @Synchronized
  fun issueChallenge(address: String): ByteArray {
    val now = clock()
    slots.entries.removeIf { it.value.expiresAt <= now }
    val st = stateFor(address)
    prune(st.issues, now)
    prune(globalIssues, now)
    val overAddr = st.issues.size >= PER_ADDRESS_ISSUES
    val overGlobal = globalIssues.size >= GLOBAL_ISSUES && !isTrustedAt(address, now)
    if (overAddr || overGlobal) {
      slots.remove(address)
      return ByteArray(Protocol.NONCE_SIZE)
    }
    val nonce = ByteArray(Protocol.NONCE_SIZE)
    random.nextBytes(nonce)
    slots[address] = Slot(nonce, now + Protocol.NONCE_TTL_MS)
    st.issues.addLast(now)
    globalIssues.addLast(now)
    return nonce.copyOf()
  }

  private fun prune(q: ArrayDeque<Long>, now: Long) {
    while (q.isNotEmpty() && now - q.first() >= ISSUE_WINDOW_MS) q.removeFirst()
  }

  /** Steps 1 to 3 of the verification order. No state change except lockout expiry bookkeeping. */
  @Synchronized
  fun precheck(address: String, payload: ByteArray): VerifyResult.Rejected? {
    if (payload.size != Protocol.COMMAND_SIZE || RemoteOp.fromWire(payload[0]) == null) {
      return VerifyResult.Rejected(ResultCode.BAD_PAYLOAD, "Wrong length or unknown opcode")
    }
    if (!vault.isProvisioned() || isRevoked) {
      return VerifyResult.Rejected(ResultCode.NOT_PROVISIONED_OR_REVOKED, "No usable key")
    }
    val st = states[address]
    if (st != null && refreshLockout(st, clock()) > 0L) {
      return VerifyResult.Rejected(ResultCode.RATE_LIMITED, "Locked out")
    }
    return null
  }

  @Synchronized
  fun verify(address: String, payload: ByteArray): VerifyResult {
    precheck(address, payload)?.let { return it }
    val now = clock()
    val cmd = CommandPayload.decode(payload) ?: return VerifyResult.Rejected(ResultCode.BAD_PAYLOAD, "Wrong length")
    val op = RemoteOp.fromWire(cmd.opcode)!!

    val slot = slots.remove(address)
    if (slot == null || now >= slot.expiresAt) {
      return strike(address, now, ResultCode.REPLAY_REJECTED, "Nonce missing or expired")
    }
    if (cmd.counter <= lastAcceptedCounter) {
      return strike(address, now, ResultCode.REPLAY_REJECTED, "Counter not newer")
    }
    val expected =
      try {
        computeTag(vault.mac(), slot.nonce, cmd.opcode, cmd.counter)
      } catch (_: Exception) {
        return VerifyResult.Rejected(ResultCode.NOT_PROVISIONED_OR_REVOKED, "Key unavailable")
      }
    if (!MessageDigest.isEqual(cmd.tag, expected)) {
      return strike(address, now, ResultCode.AUTH_FAILED, "Tag mismatch")
    }

    val st = stateFor(address)
    st.strikes = 0
    st.nextLockoutMs = BASE_LOCKOUT_MS
    trusted[address] = now
    return VerifyResult.Accepted(op, cmd.counter)
  }

  /** Persists the counter. Returns false when the store failed; then nothing may be executed. */
  @Synchronized
  fun commit(counter: Long): Boolean {
    if (!counterStore.commit(counter)) return false
    lastAcceptedCounter = counter
    return true
  }

  private fun strike(address: String, now: Long, code: ResultCode, reason: String): VerifyResult.Rejected {
    val st = stateFor(address)
    val last = st.lastStrikeAt
    if (last != null && now - last >= RESET_AFTER_MS) st.nextLockoutMs = BASE_LOCKOUT_MS
    st.lastStrikeAt = now
    st.strikes += 1
    var started = false
    if (st.strikes >= MAX_STRIKES) {
      st.lockoutActive = true
      st.lockoutUntil = now + st.nextLockoutMs
      st.nextLockoutMs = minOf(st.nextLockoutMs * 2, MAX_LOCKOUT_MS)
      st.strikes = 0
      slots.remove(address)
      started = true
    }
    return VerifyResult.Rejected(code, reason, strike = true, lockoutStarted = started)
  }

  /** Test and self-test helper: builds a correctly signed 20-byte payload. */
  fun buildSignedPayload(nonce: ByteArray, op: RemoteOp, counter: Long): ByteArray {
    require(nonce.size == Protocol.NONCE_SIZE) { "Nonce must be 16 bytes" }
    val tag = computeTag(vault.mac(), nonce, op.wire, counter)
    return CommandPayload(op.wire, counter, tag).encode()
  }

  companion object {
    const val MAX_STRIKES = 5
    const val BASE_LOCKOUT_MS = 30_000L
    const val MAX_LOCKOUT_MS = 600_000L
    const val RESET_AFTER_MS = 24L * 60 * 60 * 1000
    const val TRUSTED_MS = 24L * 60 * 60 * 1000
    const val ISSUE_WINDOW_MS = 60_000L
    const val PER_ADDRESS_ISSUES = 10
    const val GLOBAL_ISSUES = 120

    /** First 15 bytes of HMAC-SHA256(key, "S1K1" || nonce16 || opcode || counter4). */
    fun computeTag(mac: Mac, nonce: ByteArray, opcode: Byte, counter: Long): ByteArray {
      mac.update(Protocol.MAC_PREFIX)
      mac.update(nonce)
      mac.update(opcode)
      mac.update(
        byteArrayOf(
          ((counter ushr 24) and 0xFF).toByte(),
          ((counter ushr 16) and 0xFF).toByte(),
          ((counter ushr 8) and 0xFF).toByte(),
          (counter and 0xFF).toByte(),
        )
      )
      return mac.doFinal().copyOfRange(0, Protocol.TAG_SIZE)
    }

    fun generateKey(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }
  }
}
