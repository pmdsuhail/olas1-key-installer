# Verification: BLE reconnect latency

No review.json existed, so this was the first iteration. The code, tests and docs from the plan were already present in the tree when this run started; I re-read them against the plan and verified builds.

## s1-key-lite
Ran (from `s1-key-lite`): `.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease --console=plain`
Result: `BUILD SUCCESSFUL in 2s` (96 tasks, 2 executed, 94 up-to-date; `testDebugUnitTest` and `assembleRelease` were up to date from an earlier identical-source run, so tests were not re-executed in this run).
`AdvertRestartPolicyTest` result XML: tests=5, failures=0, errors=0. Both debug and release APKs are produced by this build.

## esp32-key-remote
1. `python -m platformio run` with the default core dir failed while unpacking `esp32-core-3.3.12-libs` with `FileNotFoundError` (Windows 260-char path limit, the case the README documents). Environment problem, not a code problem.
2. Re-ran with `PLATFORMIO_CORE_DIR=D:\pio`: `[SUCCESS] Took 8.24 seconds`, exit 0, Flash 51.9% (680876 of 1310720 bytes). Compile only, nothing flashed.

## Git
`d:/Ola s1 pro key` is not a git repository (`fatal: not a git repository`), so nothing was committed.

## Not verified
Hardware checks A and B (advertising resumes after disconnect on the head unit; no rescan on second press) need the real scooter and fob. See README "Checks that need real hardware". Latency numbers are estimates.
