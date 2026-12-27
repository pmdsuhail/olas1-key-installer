# Design Review — Ola Key Manager (s1-installer redesign), Revision 4

Reviewed: `d:/Ola s1 pro key/.agents/tasks/s1-installer-redesign/design.md`
Scope of this review (per the capped review instructions): verify ONLY that the 9 fixes listed in design.md §18
("Responses to review findings (revision 4)") were applied correctly and completely, against real source. Naming,
navigation, and other stable decisions are explicitly out of scope and were not re-opened.

## Findings

No HIGH or MEDIUM findings. All 9 targeted fixes were checked against the real source files and each is applied
correctly and completely, with no new HIGH/MEDIUM issue introduced by the edits.

1. **NIT — `launchPackage()` fix (was HIGH #1) verified correct.** §3.3's `launchPackage()` is now
   `status in 0..1 && !out.contains("No activities found") && !out.contains("monkey aborted")`, with
   `!out.contains("Error")` removed. Confirmed against the real
   `ola-s1-mods-main/android/app/src/main/java/com/asjohn720/s1mods/model/ScooterManager.kt`: `openApp()`'s
   actual `isError` check is `out.contains("No activities found") || out.contains("monkey aborted")` — no
   `"Error"` substring anywhere. The design's text check is now textually identical to the cited precedent, and
   the prose correctly attributes the separate `status in 0..1` half to the sibling `openSettings`/
   `openDashboardHome` exit-code convention rather than to `openApp` itself. Fully resolved; no residual issue.

2. **NIT — `goHome()` fix (was HIGH #2) verified correct.** §3.4's `goHome()` is now exactly
   `val (status, out) = shell(...); shell("input keyevent 3"); return status in 0..1`, with both
   `!out.contains("Error")` and `!out.contains("does not exist")` removed. Confirmed against the real
   `openDashboardHome()`: `val (exitCode, _) = client.shell("am start -n com.olaelectric.hmiclient/.MainActivity", 15L); client.shell("input keyevent 3", 10L); val success = exitCode in 0..1` — the discarded `_` confirms the
   real method never reads shell output. The design now says "exactly" rather than "verbatim" and correctly
   explains the unused `out` variable exists only because of `shell()`'s return-type shape. Fully resolved.

3. **NIT — `shell()`/`executeRaw()` visibility fix (was MEDIUM #3) verified correct.** §2 now states plainly
   that both move from `private fun` to `internal fun`, naming every new caller needing the wider visibility.
   Confirmed against the real `s1-installer/app/src/main/java/com/example/s1installer/adb/ScooterAdbClient.kt`
   on disk today: `connect()`, `unlockAdb()`, `installApk()`, `publicKey()` are the only public members;
   `executeRaw` and `shell` are both `private fun` as the design states (correct baseline, design is
   pre-implementation so the file itself hasn't changed yet — that's expected and consistent with every other
   "NEW"/"EXTENDED" entry in §2's file table). §2 also now shows the one-line `try/catch` mapping
   `connect(ip)`'s thrown `IOException` into `InstallState.Failed(message, wasConnected = false)`, modeled on
   `InstallerViewModel.kt`'s existing `scan()` catch pattern. Fully resolved.

4. **NIT — §9's "unchanged" wording fix (was MEDIUM #4) verified correct.** §9's edge-case bullet now reads
   "Its internal logic is unchanged by this redesign (only its access modifier changes, `private` to
   `internal`, per §2/R4-3...)" instead of unconditionally claiming "unchanged." §13 has the matching
   qualified phrasing for the same guard. Fully resolved, no claim of an unqualified "unchanged" remains
   anywhere the guard's modifier is discussed.

5. **NIT — Update Key table ambiguity fix (was MEDIUM #5) verified correct.** §3.2's table now has a
   `KeyPresence value` column, and the downgrade-guard row's label reads "Ola Key Up To Date (newer)",
   visibly distinct from the plain "Ola Key Up To Date" row for the `UpToDate` case. The Edge Case prose
   immediately below the table was updated to the same label ("The button label in that case is 'Ola Key Up
   To Date (newer)' (R4-5)..."), so table and prose no longer disagree. A reader scanning only the table can
   now tell the two rows apart without reading further. Fully resolved.

6. **NIT — missing `KeyPresence` case fix (was MEDIUM #6) verified correct.** §3.5 now defines
   `data class NewerOnScooter(val installedVersionCode: Long, val bundledVersionCode: Long) : KeyPresence()`.
   §3.2 states the full derivation rule explicitly: not present → `Absent`; parse failure → `VersionUnknown`;
   `scanned < bundled` → `Outdated`; `scanned == bundled` → `UpToDate`; `scanned > bundled` → `NewerOnScooter`.
   This is now a single `when` an implementer can code directly from §3.5 without cross-referencing prose
   elsewhere. Fully resolved.

7. **NIT — missing build-gate asset-size check fix (was MEDIUM #7) verified correct.** §8.1 (R4-7) now states
   that `assembleDebug` succeeding is not sufficient proof the asset-copy step was done, and requires confirming
   `app/src/main/assets/s1-key-lite.apk` exists and is non-trivially sized (`Get-Item ... | Select-Object
   Length` > 1 MB) before declaring the build gate satisfied, folded into the Final Report's done-criteria.
   Confirmed the asset folder does not exist on disk yet (expected pre-implementation state) and that the real
   `app-debug.apk` referenced for the eventual copy is 56,468,646 bytes, matching the figure used elsewhere in
   the document (§8.2). Fully resolved.

8. **NIT — `versionCode=` manual-verification flag fix (NIT #8) verified correct.** §13's manual-verification
   list now includes the sentence placing `dumpsys package`'s exact `versionCode=` key/line-shape next to the
   pre-existing `nonLocalizedLabel` item, with the same "unverified on this vendor image" framing. Confirmed
   neither `versionCode=` nor `nonLocalizedLabel` literal strings appear anywhere in the `ola-s1-mods-main`
   source tree, so both remain correctly flagged as unverified rather than one being silently assumed proven by
   association with the other. Fully resolved.

9. **NIT — §0 miscount fix (NIT #9) verified correct.** §0 now states revision 2's review was "6 findings plus
   2 nits (2 HIGH, 4 MEDIUM)," matching §16's actual numbered list (6 items: 2 HIGH + 4 MEDIUM), and separately
   states this round's own starting count as "7 findings plus 2 nits: 2 HIGH, 5 MEDIUM." Cross-checked against
   the prior `design-review.md`'s own finding list (HIGH: 1, 2; MEDIUM: 3, 4, 5, 6, 7 — five items, not six as
   that review's verdict-rationale prose mis-stated) — the design's "2 HIGH, 5 MEDIUM" (7 total) is the
   arithmetically correct count of the previous review's own numbered findings, and is what the design in fact
   addressed (all 7 numbered findings plus both NITs appear resolved in §18, items 1–9). Fully resolved; the
   design did not propagate the prior review's own internal arithmetic slip ("6 MEDIUM" in that review's prose
   vs. 5 MEDIUM items actually listed).

All 9 items are re-ranked NIT here only because each is now fully and verifiably resolved with no residual
defect — per the capped-review instructions, resolved items that leave no new problem are not re-opened as
HIGH/MEDIUM; they are recorded as closed-out NITs for the paper trail. No new HIGH or MEDIUM issue was found in
the areas the 9 fixes touched, and no out-of-scope area (naming, navigation, other stable decisions) was
inspected or re-litigated.

## Verified Assumptions

- `ScooterManager.openApp()`'s real `isError` check (`ola-s1-mods-main/.../model/ScooterManager.kt`, confirmed
  by direct read) contains no `"Error"` substring check; the design's `launchPackage()` now matches it exactly.
- `ScooterManager.openDashboardHome()`'s real body (confirmed by direct read) never inspects shell output text
  at all (`val (exitCode, _) = ...`); the design's `goHome()` now matches it exactly, including dropping both
  previously-added text checks.
- `s1-installer/app/src/main/java/com/example/s1installer/adb/ScooterAdbClient.kt` on disk today has `shell()`
  and `executeRaw()` both `private fun`, with `connect()`, `unlockAdb()`, `installApk()`, `publicKey()` as the
  only public members, and `connect()` throws `IOException` on failure with no `Failed`/boolean return —
  exactly as §2/§18 item 3 describes as the pre-change baseline.
- `GrpcWire.PORT` (50005) and `GrpcWire.executeOverSocket(socket, command): Pair<Int, String>` exist in
  `s1-installer`'s real `GrpcWire.kt` as referenced by `ScooterAdbClient`.
- `s1-key-lite/app/src/main/java/com/example/s1keylite/auth/AdminGate.kt` and
  `.../ui/AdbTerminalViewModel.kt` exist at the cited paths with the cited SHA-256-hex-compare/`Log.w`/
  wrap-if-needed mechanics; independently recomputed SHA-256("admin") = the design's placeholder hash
  (`8c6976e5b5410415bde908bd4dee15dfb167a9c873fc4bb8a81f6f2ab448a918`) and SHA-256("s1admin") = the real
  app's placeholder hash (`4205e8fcaada4c2f29ad92da66dc2b1966ae9084100c7aa34852f6cd19fba301`) — both exactly
  64 hex characters, both match.
- The real `app-debug.apk` at `s1-key-lite/app/build/outputs/apk/debug/app-debug.apk` is 56,468,646 bytes,
  matching every citation of that figure in the design (§8.1, §8.2).
- `app/src/main/assets/` does not exist yet under `s1-installer/`, consistent with the design being
  pre-implementation and with §8.1 (R4-7)'s own caveat that the asset has not been copied in yet.
- Neither the literal string `versionCode=` nor `nonLocalizedLabel` appears anywhere in the
  `ola-s1-mods-main` source tree — both are correctly unverified-on-this-image assumptions, flagged with
  matching rigor in §13 per fix #8.
- The prior review's own numbered-findings list (`design-review.md`, read before this round's edits) contains
  5 MEDIUM items (3, 4, 5, 6, 7) and 2 HIGH items (1, 2) — 7 total — even though that review's own verdict-
  rationale prose said "6 MEDIUM findings," an internal inconsistency in the prior review document itself, not
  in the design. The design's corrected §0/§18 count ("7 findings plus 2 nits: 2 HIGH, 5 MEDIUM") matches the
  prior review's actual list, not its mis-stated prose total.

## Unverified / Wrong Assumptions

None found within the scope of this review (the 9 listed fixes). Pre-existing, already-honestly-flagged
manual-verification items outside this review's scope (whether `dadb.install()` replace-installs, whether
`ExecuteADBCommand` returns status 0/1 for a real `am`/`monkey`/`pm uninstall` call, whether `dumpsys package`
emits `nonLocalizedLabel=`/`versionCode=` on this vendor image, the real `pm list packages -3 -f` output
format) remain open per the design's own §13 and are unchanged by this round — consistent with the review
brief's instruction not to re-litigate stable/already-addressed areas.

## Verdict rationale

0 HIGH findings, 0 MEDIUM findings. All 9 items from the capped review's checklist were independently verified
against real source (`ScooterManager.kt`, `ScooterAdbClient.kt`, `AdminGate.kt`, `AdbTerminalViewModel.kt`) and
found correctly and completely applied, with no new HIGH/MEDIUM issue introduced. Per the mechanical rule,
zero HIGH/MEDIUM findings means APPROVED.
