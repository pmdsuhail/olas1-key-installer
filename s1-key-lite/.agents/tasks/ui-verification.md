# UI verification (s1-key-lite)

## UI changes
Single screen redesigned with Material 3. Top bar is a centered "S1 Key Lite" app bar. Below it the persistent `TEST BUILD — NOT SECURE` banner stays on `WarningRed` with white bold text, now with a leading warning icon, `titleSmall` size and 10dp vertical padding (larger than before, same `test_build_banner` tag, always rendered). The primary area has large rounded Unlock (LockOpen) and Lock (Lock) buttons side by side and a full-width Boot button (Inventory2) in `primaryContainer`. Each shares one `ActionButton` composable with a press-scale animation and a spinner in place of the icon while `state.busy` (the existing in-flight flag). A result row shows the unchanged result text with a tone icon derived in the UI from the text (check, warning, error, info, or spinner while busy). The secondary area is a `surfaceVariant` card with a Bluetooth status icon (connected / searching / idle), the pairing text, BLE error, a tonal Pair button (same click logic as before) and the Test button (PlayArrow, spinner while busy). Content scrolls and is capped at 560dp wide. Theme gained `primaryContainer`, `onPrimaryContainer`, `secondaryContainer`, `onSecondaryContainer` for light and dark. No behavior, ViewModel, bridge, ble, model or dependency changes.

## Files
- app/src/main/java/com/example/s1keylite/MainActivity.kt
- app/src/main/java/com/example/s1keylite/ui/theme/Theme.kt
- .agents/tasks/ui-verification.md

## Build config
`app/build.gradle.kts` already matched s1-key (R8 minify, shrinkResources, `lint { disable += "ExpiredTargetSdkVersion" }`). No change. `material-icons-extended` was already a dependency, so nothing was added.

## Commands and results
- `.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease` (run via `cmd /c`, output to `.agents/tasks/build.log`): BUILD SUCCESSFUL in 1m 33s.
- Unit tests: 51 run, 0 failures, 0 errors, 0 skipped (summed from `app/build/test-results/testDebugUnitTest/*.xml`).
- Debug APK: 56,297,039 bytes (53.69 MiB, about the 53MB the user saw; debug builds are not shrunk).
- Release APK (`app/build/outputs/apk/release/app-release.apk`): 1,630,344 bytes (1.55 MiB, 1.63 MB). This is the lite deliverable, including the extended icons actually used.
- One Kotlin warning: `Icons.Filled.BluetoothSearching` is deprecated in favor of `Icons.AutoMirrored.Filled.BluetoothSearching`. Harmless.
- Tooling note: the shell repeatedly returned empty output with exit -1 (known quirk). Commands still ran; results were read from files.
- Not verified: no on-device or screenshot check of the visuals.
