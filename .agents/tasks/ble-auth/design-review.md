# Design Review: BLE Auth (design.md revision 5, re-review)

Verdict: **APPROVED** (0 HIGH, 0 MEDIUM, 3 NIT).

All five findings from the previous review are resolved. The fixes introduced no HIGH or MEDIUM gaps. The three NITs below are new and small.

## Prior findings

1. Locked-out fob cannot pair (MEDIUM): **resolved.** `KeyAuthEngine.clearAddress(addr)` is defined in 6.4 with clear semantics (one address only; the global counter and the trusted map are untouched). `onPairingRead` calls it when it creates the bind, under the gate lock, and the lock order gate then engine is consistent (6.4a). The 6.5 step 3 text and the section 12 side effect are correct. A rebind by the same address after a timeout clears again, which gives no extra power. The test case is specified.
2. Connection-slot exhaustion (MEDIUM): **resolved.** `IdleConnectionPolicy` (6.6) is specified with injectable `delayFn`, `isActive` and `cancel`. I checked `BleGattServerManager`: `devices` is a `ConcurrentHashMap<String, BluetoothDevice>` and `cancel(device)` exists, so mapping an address to a device is feasible. The residual risk is stated in section 12. See NIT 1 for one hole in the rule as written.
3. Scope dispatcher (NIT): resolved. The existing `scope` field is reused.
4. `boundAtMs` ambiguity (NIT): resolved. It is the first read that created the bind and is never refreshed. A test exists.
5. Out-of-order `onState` (NIT): resolved by the value-free trigger plus `gate.snapshot()` inside `uiLock`. See NIT 2.

## Findings

1. **NIT. The 10 s idle rule is a single check at connect + 10 s, so a late bind escapes it.**
   - Where: 6.6 (`onConnect` launches one delay then one `isActive` check) and the sentence "a bystander who binds and holds is cancelled at 10 s".
   - Problem: a client that connects, waits 9 s, then reads `Pairing` during the window is bound at the 10 s check, so it is not cancelled. The bind later expires lazily at 5 s, but nothing re-checks the connection, so it holds one slot until it disconnects. Only one address can bind per window, so at most one slot is held.
   - Fix: make the policy loop. `jobs[addr] = scope.launch { while (true) { delayFn(idleMs); if (!isActive(addr)) { cancel(addr); break }; if (gate verified) break } }`, or simpler, after the first check re-check once at `idleMs` after each bind. Alternatively state that a late-binding connection is accepted as a held slot. Add this case to the `IdleConnectionPolicyTest` list.

2. **NIT. `snapshot()` can fire `onState` re-entrantly, and the doc still has value-carrying `onState` notation.**
   - Where: 6.4a and 6.4 (`snapshot()` runs `expireIfDue()`, whose rule is "the method that noticed it fires `onState` after releasing the lock"). The wired lambda calls `gate.snapshot()` inside `uiLock`. Also `endPairing()` in 6.4 still says `onState(…, false)` and the section 13 lazy-deadline test says `onState(_, false) fired once`.
   - Problem: if `snapshot()` is the method that notices the expiry, it fires `onState` from inside the lambda. This recurses once and stops (the flag is already consumed), but it publishes twice. The text also contradicts the value-free signature.
   - Fix: state that `snapshot()` never fires `onState`, so it clears `stateChanged` without notifying. Reword the two places to "`onState` fires once and `snapshot().pairingOpen` is false".

3. **NIT. Size estimate for the idle policy differs between documents.**
   - Where: section 17 and 6.6 say "about 25 lines"; the previous review said about 8. Cosmetic. Fix: drop the number.

## Verified Assumptions

- `BleGattServerManager` has `devices: ConcurrentHashMap<String, BluetoothDevice>`, `MAX_CONNECTIONS = 4`, a `cancel(device)` helper and a disconnect path that removes the device and restarts advertising. The 6.6 description matches it.
- The test vectors, the s1-key engine signature, the `start()` early return, the 29-byte advert arithmetic, and the NimBLE facts were verified in the previous review or in the design's section 1. I did not re-derive them.
- Lock order is consistent: `uiLock`, then `AuthGate.lock`, then the engine monitor. The gate fires `onState` only after releasing its own lock.
- `clearAddress` at the bind does not conflict with `engine.reset()` at commit or with `engine.onDisconnect` at bind timeout.

## Unverified / Wrong Assumptions

- Still unverified by design and flagged by it: Android's handling of an incoming Just Works bond, the head unit accepting the 29-byte advert, the precedent citations. None of them blocks the build.
- Wrong as written: "a bystander who binds and holds is cancelled at 10 s" (NIT 1).

## Verdict

0 HIGH, 0 MEDIUM, 3 NIT. APPROVED.
