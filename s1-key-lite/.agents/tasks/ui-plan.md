# UI + Release Size Plan (s1-key-lite)

Scope: visual and build-config only. Do not touch `bridge/`, `ble/`, `LiteCommandCenter.kt`, `TestSequenceRunner.kt`, `model/Protocol.kt`, or `plan.md`/`review.md`.

## Findings

### Build config (Problem 1)
- `app/build.gradle.kts` in s1-key-lite already matches s1-key: `release { isMinifyEnabled = true; isShrinkResources = true; isCrunchPngs = false; proguardFiles(optimize.txt, "proguard-rules.pro"); signing falls back to debug key }`, `lint { disable += "ExpiredTargetSdkVersion" }`, `dependenciesInfo { includeInApk = false }`. **No build-config change needed.**
- The 53.59MB file is `app/build/outputs/apk/debug/app-debug.apk`. No release APK exists yet in `app/build/outputs/apk/release/`. Task: build it and report the real size.
- `proguard-rules.pro` is the default template with no rules. s1-key shipped the same way at ~2.2MB, so keep it empty unless the release build or a smoke check shows a crash. Do not add keep rules speculatively.
- Both `material-icons-core` and `material-icons-extended` are already declared (`libs.versions.toml`, BOM 2024.09.00). R8 + resource shrinking strips unused extended icons, so using extended icons costs only the icon classes actually referenced. No dependency change. Report the release size after the redesign.

### Existing screen (Problem 2)
- Single file `app/src/main/java/com/example/s1keylite/MainActivity.kt`: `S1KeyLiteApp(viewModel)`. Scaffold + TopAppBar("S1 Key Lite") + banner `Text(TEST_BUILD_BANNER)` (red `WarningRed` background, `OnWarning`, bold, centered, 8dp padding, `testTag("test_build_banner")`) + a Column with plain Buttons.
- State exposed by `S1KeyLiteViewModel.state: StateFlow<LiteUiState>` (`model/LiteUiState.kt`), collected as `state`:
  - `busy: Boolean` is the in-flight flag. All of Unlock/Lock/Boot/Test are `enabled = !state.busy` today.
  - `lastResultText: String` (default "No command yet"; shows "Running…" while busy).
  - `paired: Boolean` (derived: `connectedDevices > 0`), `advertising: Boolean`, `connectedDevices: Int`, `bleError: String?`, `serviceRunning: Boolean`.
  - Callbacks: `viewModel::onUnlock/onLock/onBoot/onTest/onPair`. The Pair button has special handling: if `state.bleError == "Bluetooth is turned off"` launch `enableBt` (ACTION_REQUEST_ENABLE), else `viewModel.onPair()`. Keep this logic byte for byte.
- There is no per-button in-flight state and no success boolean. Do not add any. Per-button spinner: show it on every action button while `state.busy` (the only in-flight signal). That is truthful (one command runs at a time) and needs no new state.
- Success/failure cue: derive purely in the UI from `lastResultText` with a private `resultTone(text: String, busy: Boolean)` helper in the UI file. Strings come from `bridge/ResultText.kt` (read only):
  - busy → progress spinner (small `CircularProgressIndicator`).
  - "No command yet" → neutral (`Icons.Outlined.Info`, `onSurfaceVariant`).
  - starts with "Frames sent, not confirmed" → sent (`Icons.Filled.CheckCircle`, `primary`).
  - starts with "Frames sent, but" / "Partly sent" / "Nothing sent" / "Busy" / "Cancelled" → warning (`Icons.Filled.Warning`, `tertiary`).
  - starts with "Failed" / "Rejected" / "Timed out" / "Internal error" → error (`Icons.Filled.Error`, `error`).
  - anything else (e.g. "Dry run") → neutral.
  - Keep the full text visible (it is deliberately worded "sent, not confirmed"; the icon must not imply the scooter acted). Use a check-style icon but no "success" wording.
- Theme: `ui/theme/Theme.kt` has `Mint`, `WarningRed`, `OnWarning`, dark/light schemes with only `primary`/`onPrimary` overridden. Extend minimally: add `secondary`/`primaryContainer`/`onPrimaryContainer` only if the container buttons lack contrast. Leave `WarningRed`/`OnWarning` untouched.
- Tests: `app/src/test` has 7 unit tests (CanCommand, CommandExecutor, GrpcLoopbackCanSender, GrpcWire, LiteCommandCenter, StatusQueue, TestSequenceRunner). None test the UI. Keep `TEST_BUILD_BANNER` const and the `test_build_banner` tag.
- Encoding warning: the PowerShell console showed `â€”`/`â†’`/`…` mojibake for the banner and arrows. That is console decoding. The file is UTF-8. When editing with a tool, do NOT rewrite those literals through a lossy path. Check afterwards that `TEST_BUILD_BANNER` still equals "TEST BUILD — NOT SECURE" (em dash, U+2014). Prefer writing `\u2014`, `\u2192`, `\u2026` escapes in the changed strings so encoding cannot corrupt them.

## Icon choices
| Use | Icon | Set |
|---|---|---|
| Unlock | `Icons.Filled.LockOpen` | core |
| Lock | `Icons.Filled.Lock` | core |
| Boot (trunk) | `Icons.Filled.Inventory2` | extended |
| Pair, disconnected | `Icons.Filled.BluetoothSearching` (advertising) / `Icons.Filled.Bluetooth` (idle) | extended |
| Pair, connected | `Icons.Filled.BluetoothConnected` | extended |
| Test | `Icons.Filled.PlayArrow` | core |
| Result cue | `CheckCircle`, `Warning`, `Error`, `Info` (Filled/Outlined) | core |
| Banner | `Icons.Filled.Warning` (optional, leading the banner text) | core |

If `BluetoothSearching` or `Inventory2` is unresolved at the BOM version, compile will say so. Fall back to `Icons.Filled.Bluetooth` and `Icons.Filled.Archive`/`Icons.Filled.Luggage`. Core has no Bluetooth or trunk icon, so extended is required (already a dependency).

## Implementation steps

- [ ] 1. Confirm release config and build a release APK baseline (no code change).
      Files: none (`app/build.gradle.kts` already equivalent).
      Verify: from `d:\Ola s1 pro key\s1-key-lite` run `.\gradlew.bat assembleRelease`, then read the size of `app\build\outputs\apk\release\app-release.apk` (`(Get-Item ...).Length/1MB`). Record it as the baseline.

- [ ] 2. Extend theme minimally (only if needed for contrast).
      Files: `app/src/main/java/com/example/s1keylite/ui/theme/Theme.kt`.
      Add container/secondary roles to `DarkColors`/`LightColors` so primary action cards use `primaryContainer`/`onPrimaryContainer` and the utility area uses `surfaceVariant`. Do not change `WarningRed`/`OnWarning`/`Mint`.
      Verify: `.\gradlew.bat assembleDebug` succeeds.

- [ ] 3. Redesign the screen in `MainActivity.kt` (same file, plus optional new `ui/Components.kt` for small private composables). Keep `MainActivity`, `S1KeyLiteApp(viewModel)` signature, `TEST_BUILD_BANNER`, the `enableBt` launcher and the Pair click logic.
      Layout, top to bottom, inside the existing Scaffold with `contentWindowInsets = WindowInsets.safeDrawing`:
      1. TopAppBar "S1 Key Lite" (use `CenterAlignedTopAppBar` or keep `TopAppBar`; `topAppBarColors` may use `surface`). Banner directly below it, same `WarningRed` background, same bold `OnWarning` text, same or larger padding (at least 8dp), same `testTag`. Optionally add a leading Warning icon in a `Row`. Never smaller, hidden or dimmed.
      2. Status card (secondary): `Card`/`ElevatedCard` with a Bluetooth icon in a tinted circle (connected → `BluetoothConnected` in `primary`; advertising → `BluetoothSearching`; else `Bluetooth` in `onSurfaceVariant`), `pairingText(state)` as title, `connectedDevices` as subtitle only if you can show it from existing state, `bleError` in `error` color. A `FilledTonalButton` with `Icons.Filled.Link` or Bluetooth icon labeled "Pair" at the card's end. Same onClick as today.
      3. Primary action area: Unlock and Lock as two large square-ish `Button`s side by side (`Modifier.weight(1f).height(112.dp)`, icon 32dp above label, `RoundedCornerShape(24.dp)`), Boot as a full-width large `Button`/`FilledTonalButton` with `Inventory2` and text "Boot (trunk release)". All `enabled = !state.busy`. While `state.busy`, replace the icon with a 24dp `CircularProgressIndicator` (strokeWidth 3dp, color `LocalContentColor`) on each action button.
      4. Utility area: `OutlinedButton` with `PlayArrow` for "Test: Lock → Unlock → Boot", `enabled = !state.busy`, spinner while busy.
      5. Result row: `Surface`/`Card` with the tone icon from `resultTone` and the existing text (`if (state.busy) "Running…" else state.lastResultText`), with `AnimatedContent`/`Crossfade` on the tone, and `animateColorAsState` for icon tint.
      Press feedback: Material 3 buttons already ripple. Add an `InteractionSource`-driven scale (`collectIsPressedAsState` + `animateFloatAsState` → `Modifier.graphicsLayer { scaleX = s; scaleY = s }`, 0.96 when pressed) in one shared private composable `ActionButton(icon, label, busy, enabled, onClick, modifier, container)`. Only standard Compose APIs.
      Add `@Preview` composables only if they do not need the ViewModel (state-less content composable `S1KeyLiteContent(state, onPair, onUnlock, ...)` is recommended so `S1KeyLiteApp` just collects state and delegates).
      Make the layout scroll-safe: wrap the Column in `verticalScroll(rememberScrollState())` so it is usable on the small head-unit/phone screens. Max content width `widthIn(max = 560.dp)` centered.
      Files: `app/src/main/java/com/example/s1keylite/MainActivity.kt` (and optionally `ui/Components.kt`).
      Verify: `.\gradlew.bat assembleDebug` compiles; `.\gradlew.bat testDebugUnitTest` still passes all 51 tests.

- [ ] 4. Final verification and size report.
      Verify: from `d:\Ola s1 pro key\s1-key-lite` in PowerShell run `.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease`. Expect BUILD SUCCESSFUL, 51 tests passing, no changes under `bridge/`, `ble/`, `LiteCommandCenter.kt`, `TestSequenceRunner.kt`, `model/Protocol.kt` (`git status`/`git diff --stat` shows only `MainActivity.kt`, optional `ui/Components.kt`, optional `Theme.kt`). Report real sizes of `app-debug.apk` and `app-release.apk`, and the delta vs step 1 (the extended icon impact). If the release APK is over about 5MB, inspect it, don't guess.
      Also confirm `TEST_BUILD_BANNER` text is exactly "TEST BUILD — NOT SECURE" and the banner composable is still rendered unconditionally.

## Tooling quirk
This shell intermittently returns empty output with exit code -1. That is a tooling stall, not a build failure. If a gradle command returns empty output or -1, retry the same command (for long builds use a timeout of 1800000 ms or run it in the background and redirect output to `.agents/tasks/build.log`, then read the log). If it stalls repeatedly, report the stall explicitly and do not claim pass/fail or invent APK sizes.
