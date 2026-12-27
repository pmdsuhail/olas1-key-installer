# Implementation Plan

Context: this is a single read-only reverse-engineering and reporting task, not a
code-change task. There is no repo, build system, or test suite — "verification" for
each item below means "the expected file/output exists and contains the expected
content," checked by reading the file or its listing. Java 17 (Corretto) is already
installed and on PATH; apktool and jadx are NOT installed and must be fetched as
standalone, self-contained distributions (jar + wrapper script for apktool, a
zip bundle for jadx) rather than via an interactive package manager, since winget/choco
prompts don't script reliably in this shell. Do not modify or delete
`D:\Ola s1 pro key\S1ModsPro-v1.8.2.apk`.

- [ ] 1. Create the working directories and copy the APK in.
      Create `D:\Ola s1 pro key\.apk-analysis` and its subfolders `tools`, `apktool-out`,
      `jadx-out`. Create `D:\Ola s1 pro key\.agents\tasks\s1mods-apk-analysis` (already
      exists, used for this plan file and the final report). Copy (not move)
      `D:\Ola s1 pro key\S1ModsPro-v1.8.2.apk` to
      `D:\Ola s1 pro key\.apk-analysis\S1ModsPro-v1.8.2.apk` so extraction tools operate
      on the copy.
      Files: `D:\Ola s1 pro key\.apk-analysis\**` (new)
      Verify: `Test-Path "D:\Ola s1 pro key\.apk-analysis\S1ModsPro-v1.8.2.apk"` returns
      `True`, and the original APK's `LastWriteTime`/hash is unchanged
      (`Get-FileHash "D:\Ola s1 pro key\S1ModsPro-v1.8.2.apk"` matches the copy's hash).

- [ ] 2. Install apktool as a standalone jar + wrapper into
      `D:\Ola s1 pro key\.apk-analysis\tools\apktool`.
      Download the latest `apktool_X.Y.Z.jar` from the iBotPeaches/Apktool GitHub
      releases page (https://github.com/iBotPeaches/Apktool/releases) and the Windows
      wrapper `apktool.bat` from the repo's `scripts/windows/apktool.bat`, save both into
      that folder, and rename/configure the wrapper so it points at the downloaded jar
      (or invoke the jar directly with `java -jar apktool_X.Y.Z.jar ...` if simpler).
      Document in the final report which exact version was downloaded and how.
      Files: `D:\Ola s1 pro key\.apk-analysis\tools\apktool\*`
      Verify: `java -jar "D:\Ola s1 pro key\.apk-analysis\tools\apktool\apktool_X.Y.Z.jar" --version`
      (or `.\apktool.bat --version` if using the wrapper) prints a version string with
      no error.

- [ ] 3. Install jadx as a standalone zip bundle into
      `D:\Ola s1 pro key\.apk-analysis\tools\jadx`.
      Download the latest `jadx-X.Y.Z.zip` from skylot/jadx GitHub releases
      (https://github.com/skylot/jadx/releases) and expand it into that folder
      (`Expand-Archive`). Note the exact version used in the report.
      Files: `D:\Ola s1 pro key\.apk-analysis\tools\jadx\*`
      Verify: `& "D:\Ola s1 pro key\.apk-analysis\tools\jadx\<extracted-dir>\bin\jadx.bat" --version`
      prints a version string with no error.

- [ ] 4. Run apktool against the copied APK to produce manifest/resources/smali output.
      Run apktool's `decode` (`d`) command on
      `D:\Ola s1 pro key\.apk-analysis\S1ModsPro-v1.8.2.apk` with output directory
      `D:\Ola s1 pro key\.apk-analysis\apktool-out`.
      Files: `D:\Ola s1 pro key\.apk-analysis\apktool-out\**` (new, includes
      `AndroidManifest.xml`, `res/`, `smali*/`)
      Verify: `Test-Path "D:\Ola s1 pro key\.apk-analysis\apktool-out\AndroidManifest.xml"`
      returns `True` and the file is well-formed XML (readable, not binary).

- [ ] 5. Run jadx against the copied APK to produce decompiled Java/Kotlin source.
      Run jadx on `D:\Ola s1 pro key\.apk-analysis\S1ModsPro-v1.8.2.apk` with output
      directory `D:\Ola s1 pro key\.apk-analysis\jadx-out` (`-d` flag). Expect and tolerate
      partial-decompile warnings/errors on some classes; note any fatal failure in the
      report's Obfuscation caveats section.
      Files: `D:\Ola s1 pro key\.apk-analysis\jadx-out\**` (new, includes `sources/`,
      `resources/`)
      Verify: `Get-ChildItem -Recurse "D:\Ola s1 pro key\.apk-analysis\jadx-out\sources" -Filter *.java | Measure-Object`
      reports a count greater than 0.

- [ ] 6. Read `AndroidManifest.xml` from the apktool output and extract permissions,
      exported components, and intent-filters.
      Read `D:\Ola s1 pro key\.apk-analysis\apktool-out\AndroidManifest.xml` in full.
      List every `<uses-permission>`, every `<activity>`/`<service>`/`<receiver>`/
      `<provider>` with `android:exported="true"` (or exported by virtue of having an
      intent-filter with no explicit `exported` attribute, per Android's pre-API-31
      default), and any intent-filter whose action/category/data mentions networking,
      Bluetooth, boot (`BOOT_COMPLETED`), or vehicle-related strings. Keep these notes
      as the draft "Manifest findings" section content (hold in memory/scratch, final
      write happens in item 10).
      Files: none created yet (read-only analysis step)
      Verify: re-read the manifest file and confirm every exported component found is
      actually present with `android:exported="true"` or a matching intent-filter block
      at the quoted line.

- [ ] 7. Search the jadx decompiled source for networking/ADB/transport code and resolve
      the port 50005 / 5555 question.
      Grep `D:\Ola s1 pro key\.apk-analysis\jadx-out\sources` recursively for: gRPC
      indicators (`io.grpc`, `ManagedChannel`, `Stub`, `.proto`-generated class names),
      raw socket usage (`java.net.Socket`, `ServerSocket`, `DatagramSocket`), HTTP
      clients (`OkHttp`, `HttpURLConnection`, `Retrofit`), literal ports `50005` and
      `5555`, ADB-protocol indicators (`Runtime.exec`, `ProcessBuilder`, strings
      containing `adb`, `shell`), and any hardcoded IPs/hostnames (e.g. `192.168.`,
      `.local`, literal dotted-quad patterns) or tokens/API-keys/credentials. For every
      hit, record the file path, class/method name, and surrounding context needed to
      judge whether it is actually reachable from the unlock flow. Explicitly state
      whether `50005` and/or `5555` appear anywhere in source/strings, and if so, in
      what code path.
      Files: none created yet (read-only analysis step)
      Verify: for each claimed hit, the quoted file path and line exist when the file is
      re-opened at that location; for the "port not found" conclusion, confirm a
      recursive search for the literal strings `50005` and `5555` across
      `jadx-out\sources` and `jadx-out\resources` (including `res/values` XML and
      `assets/`) returns no matches before asserting absence.

- [ ] 8. Search the jadx decompiled source for unlock/vehicle-domain keywords and
      native library listing.
      Grep `D:\Ola s1 pro key\.apk-analysis\jadx-out\sources` (and `apktool-out\res` for
      string resources) for: `unlock`, `lock`, `vehicle`, `can`, `uds`, `vehiclehal`,
      `vehiclestatemanager`, `vehicledataservice`, `diagnostics`, `hmiclient`,
      `connectivityservice`, `boot` (case-insensitive, expect noise from unrelated
      matches like `Locked`/`CanvasLayout` — filter by judgment). For each relevant hit
      record class/method and a short excerpt. Separately, list the contents of
      `D:\Ola s1 pro key\.apk-analysis\apktool-out\lib\*` (all ABI folders) by filename
      only — do not disassemble `.so` files in this pass.
      Files: none created yet (read-only analysis step)
      Verify: `Get-ChildItem -Recurse "D:\Ola s1 pro key\.apk-analysis\apktool-out\lib"`
      (if the folder exists) lists filenames matching what's quoted in the report; if
      the folder doesn't exist, confirm that and report "no native libraries present."

- [ ] 9. Reconstruct the unlock call chain from UI entry point to final
      command/payload, using only what steps 6-8 surfaced.
      Starting from manifest-exported activities or UI-related classes found in step 8
      (search jadx output for button/click handlers or ViewModel/Presenter classes
      referencing the unlock keywords), trace forward through method calls to whatever
      networking/ADB/socket code was found in step 7. Write this trace as a short
      ordered list of call hops, each hop tagged CONFIRMED (seen directly in decompiled
      code/strings, with file:line) or INFERRED (plausible given names/structure but not
      directly evidenced). If no concrete chain can be traced end-to-end because of
      obfuscation (see step 10), say so explicitly rather than guessing.
      Files: none created yet (read-only analysis step)
      Verify: every CONFIRMED hop in the trace has a corresponding file path quoted that
      exists under `jadx-out\sources` or `apktool-out`, re-checked by opening that file.

- [ ] 10. Assess obfuscation level and its impact on confidence.
      Check whether jadx-out class/method/field names are short/meaningless
      (single/double-letter identifiers typical of ProGuard/R8) versus readable, and
      whether `apktool-out` contains a `proguard` mapping artifact or
      `META-INF/*.kotlin_module`/`R8` markers. Note which specific findings from steps
      6-9 are weakened by obfuscation (e.g., "method names are obfuscated so call-chain
      step X relies on structural inference, not a named method call").
      Files: none created yet (read-only analysis step)
      Verify: spot-check 3 class names from `jadx-out\sources` referenced in step 9's
      trace and confirm the report's obfuscation claim about them (readable vs.
      obfuscated) matches what's actually in the file.

- [ ] 11. Write the final findings report.
      Compose `D:\Ola s1 pro key\.agents\tasks\s1mods-apk-analysis\report.md` with
      sections, in order: Summary; Manifest findings (from step 6); Network/transport
      findings (from step 7, explicitly answering the port 50005/5555 question);
      Unlock call chain — confirmed vs inferred (from step 9); Native libraries present
      (from step 8); Obfuscation caveats (from step 10); Recommendations for the user's
      own BLE-key-to-unlock integration, grounded only in what was actually found (e.g.
      if unlock turns out to ride over the hotspot network, recommend the BLE key
      trigger a bridge that replicates that specific network call; if it's ADB-based,
      recommend replicating the specific shell command over port 5555; do not recommend
      a mechanism the analysis didn't find evidence for). Every claim in
      Network/transport and Unlock-call-chain sections must carry its CONFIRMED/INFERRED
      tag and, for CONFIRMED items, a file reference into `.apk-analysis`.
      Files: `D:\Ola s1 pro key\.agents\tasks\s1mods-apk-analysis\report.md` (new)
      Verify: read the written report back and confirm all seven required sections are
      present with non-empty content, the port 50005/5555 question has an explicit
      answer (not left open), and no CONFIRMED claim lacks a file reference.

- [ ] 12. Final sanity check and handoff.
      Confirm `D:\Ola s1 pro key\.apk-analysis` (with `apktool-out`, `jadx-out`, `tools`)
      still exists and was not deleted, and confirm the original APK at
      `D:\Ola s1 pro key\S1ModsPro-v1.8.2.apk` is untouched (hash matches step 1's
      recorded hash). Report the absolute path to `report.md` as the final deliverable.
      Files: none (verification-only)
      Verify: `Test-Path "D:\Ola s1 pro key\.apk-analysis"` and
      `Test-Path "D:\Ola s1 pro key\.agents\tasks\s1mods-apk-analysis\report.md"` both
      return `True`; `Get-FileHash "D:\Ola s1 pro key\S1ModsPro-v1.8.2.apk"` unchanged
      from step 1.
