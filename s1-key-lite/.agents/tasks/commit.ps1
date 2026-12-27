Set-Location 'd:\Ola s1 pro key\s1-key-lite'
$out = 'd:\Ola s1 pro key\s1-key-lite\.agents\tasks\commit.txt'
if (-not (Test-Path '.git')) { git init -q 2>&1 | Out-Null }
$msg = @'
feat: add S1 Key Lite test-build app

Minimal single-screen app: Pair, Unlock, Lock, Boot (trunk release) and a
Test button (Lock -> 1.5 s -> Unlock -> 1.5 s -> Boot). UI buttons and BLE
opcode writes both go through CommandCenter.runCommand. No auth/HMAC; a
persistent "TEST BUILD - NOT SECURE" banner is shown.

Verified: .\gradlew.bat testDebugUnitTest assembleDebug -> BUILD SUCCESSFUL,
51 tests, 0 failures, 0 errors; APK app/build/outputs/apk/debug/app-debug.apk.
The interactive shell stalled (empty output, exit -1) during the run; results
were read from build.log and the JUnit XML reports. s1-key unchanged
(123 files, 0 diffs).
'@
git add -A 2>&1 | Out-File $out
git commit -q -m $msg 2>&1 | Out-File $out -Append
git log --oneline -1 2>&1 | Out-File $out -Append
git status --short 2>&1 | Out-File $out -Append
