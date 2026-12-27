package com.example.s1keylite.auth

import com.example.s1keylite.model.Protocol
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac

enum class VerifyResult { OK, AUTH_FAILED, REPLAY_REJECTED, RATE_LIMITED }

/**
 * Challenge-response verification. `clock` must be monotonic milliseconds
 * (`SystemClock.elapsedRealtime()` in production). There is no counter: the nonce is chosen by
 * this side, bound to one address, single use and short lived.
 *
 * The caller supplies the `Mac`, so this class never touches a vault or knows the pending key.
 */
class KeyAuthEngine(
  private val clock: () -> Long,
  private val rng: SecureRandom = SecureRandom(),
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

  /** Clears nonces, strikes, lockouts, trusted addresses and issue history (key committed). */
  @Synchronized
  fun reset() {
    slots.clear()
    states.clear()
    trusted.clear()
    globalIssues.clear()
  }

  /** Drops strikes, lockout, issue history and the nonce of one address. Nothing else. */
  @Synchronized
  fun clearAddress(addr: String) {
    slots.remove(addr)
    states.remove(addr)
  }

  @Synchronized
  fun onDisconnect(addr: String) {
    slots.remove(addr)
    states[addr]?.issues?.clear()
  }

  @Synchronized
  fun isTrusted(addr: String): Boolean = isTrustedAt(addr, clock())

  private fun isTrustedAt(addr: String, now: Long): Boolean {
    val t = trusted[addr] ?: return false
    return now - t < TRUSTED_MS
  }

  /** Remaining lockout in ms, 0 when the address is not locked out. */
  @Synchronized
  fun lockoutRemainingMs(addr: String): Long {
    val st = states[addr] ?: return 0L
    return refreshLockout(st, clock())
  }

  /** Current strike count of the address (test and diagnostics). */
  @Synchronized fun strikes(addr: String): Int = states[addr]?.strikes ?: 0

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

  private fun stateFor(addr: String): AddrState = states.getOrPut(addr) { AddrState() }

  /** A fresh 16-byte nonce replacing any unused one, or 16 zero bytes when an issue cap is hit. */
  @Synchronized
  fun issueChallenge(addr: String): ByteArray {
    val now = clock()
    slots.entries.removeIf { it.value.expiresAt <= now }
    val st = stateFor(addr)
    if (refreshLockout(st, now) > 0L) {
      slots.remove(addr)
      return ByteArray(Protocol.NONCE_SIZE)
    }
    prune(st.issues, now)
    prune(globalIssues, now)
    val overAddr = st.issues.size >= PER_ADDRESS_ISSUES
    val overGlobal = globalIssues.size >= GLOBAL_ISSUES && !isTrustedAt(addr, now)
    if (overAddr || overGlobal) {
      slots.remove(addr)
      return ByteArray(Protocol.NONCE_SIZE)
    }
    val nonce = ByteArray(Protocol.NONCE_SIZE)
    rng.nextBytes(nonce)
    slots[addr] = Slot(nonce, now + NONCE_TTL_MS)
    st.issues.addLast(now)
    globalIssues.addLast(now)
    return nonce.copyOf()
  }

  private fun prune(q: ArrayDeque<Long>, now: Long) {
    while (q.isNotEmpty() && now - q.first() >= ISSUE_WINDOW_MS) q.removeFirst()
  }

  /** Removes the nonce slot first, then checks lockout, then the tag. */
  @Synchronized
  fun verify(addr: String, opcode: Int, tag: ByteArray, mac: Mac): VerifyResult {
    val now = clock()
    val slot = slots.remove(addr)
    val st0 = states[addr]
    if (st0 != null && refreshLockout(st0, now) > 0L) return VerifyResult.RATE_LIMITED
    if (slot == null || now >= slot.expiresAt) return strike(addr, now, VerifyResult.REPLAY_REJECTED)
    val expected = computeTag(mac, slot.nonce, opcode)
    if (tag.size != Protocol.TAG_SIZE || !MessageDigest.isEqual(tag, expected)) {
      return strike(addr, now, VerifyResult.AUTH_FAILED)
    }
    val st = stateFor(addr)
    st.strikes = 0
    st.nextLockoutMs = BASE_LOCKOUT_MS
    trusted[addr] = now
    return VerifyResult.OK
  }

  private fun strike(addr: String, now: Long, result: VerifyResult): VerifyResult {
    val st = stateFor(addr)
    val last = st.lastStrikeAt
    if (last != null && now - last >= RESET_AFTER_MS) st.nextLockoutMs = BASE_LOCKOUT_MS
    st.lastStrikeAt = now
    st.strikes += 1
    if (st.strikes >= MAX_STRIKES) {
      st.lockoutActive = true
      st.lockoutUntil = now + st.nextLockoutMs
      st.nextLockoutMs = minOf(st.nextLockoutMs * 2, MAX_LOCKOUT_MS)
      st.strikes = 0
      slots.remove(addr)
    }
    return result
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
    const val NONCE_TTL_MS = 15_000L

    /** First 16 bytes of HMAC-SHA256(key, "S1L1" || nonce16 || opcode). */
    fun computeTag(mac: Mac, nonce: ByteArray, opcode: Int): ByteArray {
      mac.update(Protocol.MAC_PREFIX)
      mac.update(nonce)
      mac.update(opcode.toByte())
      return mac.doFinal().copyOfRange(0, Protocol.TAG_SIZE)
    }

    /** First 3 bytes of HMAC-SHA256(key, "S1L1-HINT"). */
    fun computeHint(mac: Mac): ByteArray {
      mac.update(Protocol.HINT_LABEL)
      return mac.doFinal().copyOfRange(0, Protocol.HINT_SIZE)
    }
  }
}
