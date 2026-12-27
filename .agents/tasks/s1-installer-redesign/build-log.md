
## Steps 1-11 (single pass, from scratch; no build-review.json existed) - 2026-12-26T17:08:36
- Step 1: copied s1-key-lite debug APK to s1-installer/app/src/main/assets/s1-key-lite.apk; added README-update-apk.md.
- Steps 2-10: added model/InstallState.kt (rewritten), InstalledApp.kt, DiagnosticInfo.kt; extended adb/ScooterAdbClient.kt; rewrote InstallerViewModel.kt and MainActivity.kt (Main, Garage, Mechanic terminal screens); added ui/TapGate.kt, auth/AdminGate.kt, ui/AdbTerminalViewModel.kt, ui/theme/Theme.kt; strings.xml app_name = Ola Key Manager. Manifest label already uses @string/app_name, so no manifest edit was needed.
- Interim note: steps 2-3 are not buildable alone (old ViewModel/Activity); the first build was run after all edits.
- AdminGate hash check (SHA-256 of "admin"): 8c6976e5b5410415bde908bd4dee15dfb167a9c873fc4bb8a81f6f2ab448a918 (matches the constant in the file).
- Command: .\gradlew.bat assembleDebug (cwd d:\Ola s1 pro key\s1-installer)
  Outcome: BUILD SUCCESSFUL (35 actionable tasks; compileDebugKotlin passed; a repeat run was up to date).
- Command: Get-Item '...\assets\s1-key-lite.apk' | Select-Object Length
  Outcome: Length = 56468646 (> 1 MB). Built installer APK: 39758358 bytes (assets are compressed).
- Manual hardware verification still needed (design section 13): real discovery sweep, ADB-key bind-mount, dadb replace-install over an existing package, whether dumpsys exposes nonLocalizedLabel / versionCode, real pm list packages -3 -f output, am start / monkey status codes, Garage data on the real head unit.
