# Verification — s1-key-lite (first iteration)

No `review.json` existed, so this was the first iteration: full plan implemented.

## Command run
From `d:\Ola s1 pro key\s1-key-lite`:

```
.\gradlew.bat testDebugUnitTest assembleDebug --console=plain
```

Shell behaviour: the interactive shell hit the known stall (empty output, exit -1) on the first
foreground invocation and on most later commands. The Gradle process itself kept running and wrote
its output to `.agents/tasks/build.log`, so the results below come from log files and the JUnit XML
reports, not from the stalled shell.

- Run 1 (foreground, fresh): `BUILD SUCCESSFUL in 2m 42s`, 46 actionable tasks: 39 executed, 7 from cache.
- Run 2 (`.agents/tasks/run-build.ps1`): `BUILD SUCCESSFUL in 10s`, 46 up-to-date, `EXIT=0`.
- Run 3 (background cmd, `.agents/tasks/build2.log`): `BUILD SUCCESSFUL in 40s`, 46 up-to-date.

## Unit tests (app/build/test-results/testDebugUnitTest)
| Suite | Tests | Failures | Errors | Skipped |
|---|---|---|---|---|
| CanCommandTest | 6 | 0 | 0 | 0 |
| CommandExecutorTest | 14 | 0 | 0 | 0 |
| GrpcLoopbackCanSenderTest | 5 | 0 | 0 | 0 |
| GrpcWireTest | 6 | 0 | 0 | 0 |
| LiteCommandCenterTest | 6 | 0 | 0 | 0 |
| StatusQueueTest | 7 | 0 | 0 | 0 |
| TestSequenceRunnerTest | 7 | 0 | 0 | 0 |
| **Total** | **51** | **0** | **0** | **0** |

Frame checks: `CanCommandTest`, `GrpcLoopbackCanSenderTest` and `LiteCommandCenterTest` assert
`6A1#0100000000000000` (unlock), `6A1#0200000000000000` (lock), `6A1#0500000000000000` (boot).
`TestSequenceRunnerTest` and `LiteCommandCenterTest` assert the Test order Lock → Unlock → Boot,
the 1.5 s wait between steps, and that a failed step does not abort the remaining ones.

## APK
`d:\Ola s1 pro key\s1-key-lite\app\build\outputs\apk\debug\app-debug.apk` — 56,189,196 bytes,
built 2026-12-21T23:41:03+05:30. applicationId `com.aistudio.s1keylite.lite01`.

## s1-key untouched
`.agents/tasks/verify-untouched.ps1` compared path + size + last-write time for every file in
`d:\Ola s1 pro key\s1-key` (excluding build/.gradle/.kotlin output folders) before any work and
after the builds: 123 files before, 123 after, 0 differences (`verify-untouched.txt`).
