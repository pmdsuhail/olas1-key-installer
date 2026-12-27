# S1Mods Pro v1.8.2 APK — Reverse Engineering Findings

Analyzed: `D:\Ola s1 pro key\S1ModsPro-v1.8.2.apk`
SHA-256 (unchanged, verified at end of analysis): `D3862639D3D07A51732AE39E59928AC5F987CCEACEAFC2DE279EC791A1C22322`
Extracted output retained at: `D:\Ola s1 pro key\.apk-analysis\` (`apktool-out\`, `jadx-out\`)

## Summary

**S1Mods Pro is a Flutter app.** Its Java/Kotlin layer (visible to `jadx`) is almost entirely
Flutter engine embedding boilerplate, AndroidX, Firebase, Unity Ads, and Google Play Billing —
none of which talks to the scooter. The actual scooter-communication logic (networking,
authentication, the unlock command itself) is compiled Dart code inside `lib/<abi>/libapp.so`,
which Dart's AOT compiler turns into machine code plus a VM-internal symbol/type table. That
symbol table contains **no application string literals or class names** — it is Dart/VM
runtime metadata only (type names, GC/VM internals, ELF-style symbols). This is a real
limitation of static analysis on Flutter release builds, not a tooling failure.

One concrete, confirmed fact did surface from the Java layer: the home-screen widget sends
the literal command strings `"lock"`, `"unlock"`, `"boot"`, `"refresh"`, `"home"` into the
Dart side over a Flutter **MethodChannel named `"s1mods/widget"`**. That is the full extent of
what is directly provable from static analysis of this APK. The previously circulating claim
that S1Mods uses gRPC on port 50005 and/or wireless ADB on port 5555 could **not be confirmed
or refuted** from this APK — those strings do not appear anywhere in the extracted resources,
smali, Java sources, or native symbol table searched.

## Manifest findings

`com.asjohn720.s1modspro`, compiled against SDK 36, Flutter app (`flutterEmbedding=2`).

**Permissions requested:**
- `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE`
- `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` — required by Android to read Wi-Fi SSID/scan results
- `NEARBY_WIFI_DEVICES` (flagged `neverForLocation`) — Android 13+ replacement for some Wi-Fi-adjacent location requirements
- `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `FOREGROUND_SERVICE`
- `WRITE_EXTERNAL_STORAGE` (maxSdkVersion 29, legacy)
- Billing/ads permissions (`com.android.vending.BILLING`, `AD_ID`, AdServices topics/attribution) — monetization, unrelated to scooter control

**Notably absent:** no `BLUETOOTH`, `BLUETOOTH_ADMIN`, `BLUETOOTH_CONNECT`, `BLUETOOTH_SCAN`, or
`BLUETOOTH_ADVERTISE` permission anywhere in the manifest.

**CONFIRMED: S1Mods Pro does not use Bluetooth/BLE to talk to the scooter.** Its permission
set is built entirely around Wi-Fi (station/hotspot join + multicast, likely for mDNS/NSD
discovery of the scooter on the local network) plus standard location permissions Android
requires for Wi-Fi scan access. This matches the user's description of the actual flow:
phone hotspot on, scooter joins it, app talks to the scooter over that local Wi-Fi link.

**Exported components:**
- `MainActivity` (launcher activity) — exported, but only reachable via the launcher intent filter; not a remote attack surface by itself.
- `ScooterWidget`, `ScooterWidgetCompact` (app widgets) — exported, standard `APPWIDGET_UPDATE` intent-filter only.
- A handful of AndroidX WorkManager/diagnostics receivers exported system-wide (`DiagnosticsReceiver`, `ProfileInstallReceiver`) — these are stock AndroidX components, not app-specific, and require `android.permission.DUMP` (system-level) to invoke.
- `ScooterWidget$CommandReceiver` — **not exported** (`android:exported="false"`), so it can only be triggered from within the app's own process (via the `PendingIntent`s the widget itself creates). This is the one receiver that actually carries scooter commands; it's not reachable from outside the app.

No custom scooter-related exported service, receiver, or content provider was found in the manifest.

## Network/transport findings — the port 50005 / 5555 question

**Explicitly answered: NOT CONFIRMED either way.**

Searched (recursively, case-insensitive) across:
- `apktool-out\res\` (all string/XML resources)
- `apktool-out\smali*\` directory trees (implicitly, via the equivalent jadx Java output)
- `jadx-out\sources\` (all decompiled Java, including every third-party library bundled: OkHttp, Firebase, Play Billing, Unity Ads, AndroidX)
- A full byte-level printable-string extraction of `lib/arm64-v8a/libapp.so` (19,533 strings ≥6 characters)

for the literal strings `50005`, `5555`, `grpc`, `vehiclehal`, `vehiclestate`, `vehicledata`,
`uartcan`, `udsservice`, `udstest`, `canlogger`, `diagnostics_server`, `hmiclient`,
`connectivityservice`, `adb`, `shell`, `.proto`, `socket`, `websocket` — **zero matches** for
any of them, anywhere in the APK's static content.

This is a real negative result, not an artifact of incomplete extraction (the `libapp.so`
string dump is complete; it returned 19,533 matches for a 6+ character ASCII pattern, just
none relevant). The reason this doesn't prove those ports/protocols are unused is explained
in **Obfuscation/tooling caveats** below — Dart's AOT compiler does not keep ordinary string
literals in an easily-greppable form in the compiled snapshot the way Java/Kotlin bytecode
does, so the actual networking code (if it uses those ports) is invisible to this kind of
static string search. **This question requires dynamic analysis** (see Recommendations) —
e.g. capturing the actual network traffic between a phone running S1Mods and the scooter
while triggering lock/unlock/boot from the widget or app UI — not further static analysis
of this APK.

What IS confirmed: the app requests exactly the Wi-Fi/location/multicast permission set
needed for a phone-hotspot + local-network (likely mDNS/NSD-discovered) connection to the
scooter. No gRPC client library (e.g. `io.grpc:grpc-okhttp`, `io.grpc:grpc-android`) appears
anywhere in the bundled Java dependency tree, which somewhat weakens (but does not
disprove — a Dart-side gRPC/HTTP client wouldn't show up in Java deps at all) the gRPC-port-50005 theory as it would be implemented from the Dart side if true.

## Unlock call chain — confirmed vs. inferred

1. **CONFIRMED** — User taps "Unlock" button on the `ScooterWidget` home-screen widget.
   `D:\Ola s1 pro key\.apk-analysis\jadx-out\sources\com\asjohn720\s1modspro\widget\a.java`,
   method `c()`: builds a `PendingIntent` with action
   `"com.asjohn720.s1modspro.widget.COMMAND"` and extra `cmd="unlock"`.

2. **CONFIRMED** — That intent is delivered to `ScooterWidget.CommandReceiver.onReceive()`
   (`D:\Ola s1 pro key\.apk-analysis\jadx-out\sources\com\asjohn720\s1modspro\widget\ScooterWidget.java`).
   It reads the `cmd` extra (`"unlock"`), shows a "Sending…" toast, then opens a Flutter
   `MethodChannel` named **`"s1mods/widget"`** on a Flutter engine instance it spins up
   (`new p090u3.c(applicationContext, null, new r(), true, false)` — a `FlutterEngine`/
   `FlutterTextureView`-style construct from the decompiled names) and calls into it: when
   Dart asks `"getCommand"`, Java replies with the string `"unlock"`; Java then waits (up to
   25 seconds) for Dart to call back with `"done"` and a result string, which becomes the
   toast/widget status text (e.g. "Scooter not reachable" on timeout).

3. **INFERRED (not provable from this APK's static content)** — Inside the Dart code that
   receives `"unlock"` via that channel, the app performs whatever network/local
   communication actually unlocks the scooter. This is the step that matters most and is
   exactly the step that is NOT visible via jadx or static string extraction, because it's
   compiled Dart in `libapp.so`. Given the confirmed permission set (Wi-Fi, multicast,
   location-for-Wi-Fi, no Bluetooth), the most plausible mechanism remains some kind of
   local-network call (HTTP/gRPC/raw socket/ADB-over-TCP) to the scooter while it's joined
   to the phone's hotspot — consistent with the user's description of how they actually use
   the app — but the specific protocol, port, and payload are **unconfirmed**.

No other hops were found. In particular, no evidence was found of the app invoking `adb`
directly via `Runtime.exec`/`ProcessBuilder` from Java, and no gRPC Java client library is
bundled — but neither rules out the Dart side doing either of those things internally, since
Dart has its own `dart:io` socket/HTTP stack independent of Java.

## Native libraries present

`apktool-out\lib\` contains three ABI folders: `arm64-v8a`, `armeabi-v7a`, `x86_64`. Each contains:
- `libapp.so` — the compiled Dart AOT application code (the real app logic; ~7 MB on arm64-v8a)
- `libflutter.so` — the Flutter/Dart VM engine runtime
- `libdartjni.so` — Dart↔JNI bridge (small; part of Flutter's Android embedding)
- `libdatastore_shared_counter.so` — AndroidX DataStore native helper
- `libunitycoherencenative.so` — Unity Ads SDK native component

None of these are scooter/vendor-specific; all are standard Flutter/third-party-SDK
artifacts. No disassembly of these binaries was performed in this pass (that would require
Ghidra/IDA and is a separate, heavier follow-up if still wanted — see Recommendations).

## Obfuscation/tooling caveats

- **apktool**: completed cleanly. `AndroidManifest.xml`, `res/`, `smali/`, `lib/`, `assets/` all extracted without error.
- **jadx**: completed in ~20 seconds (exit code 1, which is jadx's normal "completed with some non-fatal decompile warnings" exit, not a crash). Produced real Java source for every non-Dart class.
- **Java/Kotlin layer obfuscation**: heavy. Most third-party library classes (Google Play Services, Firebase, AndroidX internals, Unity Ads) are ProGuard/R8-minified to single- and double-letter package/class names (`A`, `B0`, `p047k`, etc.) — this is normal release-build minification, not deliberate anti-RE hardening, and it affected none of the three app-specific files that mattered (`MainActivity.java`, `ScooterWidget.java`, `widget/a.java`), which kept their real method bodies and string literals intact (string literals are not renamed by ProGuard/R8, only identifiers are).
- **The actual limitation is architectural, not obfuscation**: the scooter-communication logic is Dart, compiled ahead-of-time into `libapp.so`. Dart AOT snapshots do not store a reversible, greppable list of string literals the way a Java class file's constant pool does — the 19,533 "strings" extracted from `libapp.so` are exclusively VM/runtime type and symbol names (`_kDartIsolateSnapshotData`, `MonomorphicSmiableCall`, `_NativeFinalizer`, etc.), confirmed by direct inspection, with zero app-specific content. Reading the real Dart logic would require a dedicated Dart/Flutter reverse-engineering toolchain (e.g. `blutter`, `reFlutter`, or manual AOT snapshot disassembly) rather than apktool/jadx. That was out of scope for this pass but is the correct next step if static analysis is to continue (see Recommendations).

## Recommendations for the user's BLE-key integration

The goal is a lightweight APK installed on the **scooter's own Android** (not the phone),
triggered by an ESP32-C6 over Bluetooth, that replicates S1Mods' real unlock action. Based
strictly on what this analysis found:

1. **Do not design around gRPC port 50005 or ADB port 5555 yet** — neither was confirmed as
   what S1Mods actually uses. Building a new APK against an unconfirmed protocol risks
   building the wrong thing.
2. **The highest-value next step is dynamic, not static analysis**: run S1Mods on a phone,
   connect it to the scooter via hotspot as normal, and capture the actual network traffic
   while pressing Unlock/Lock/Boot in the app. On the phone side, Android's
   `PCAPdroid`/`tPacketCapture`, or a rooted `tcpdump` via ADB, or a Wi-Fi-side capture from
   the scooter's hotspot connection, will show the literal destination IP, port, and
   payload bytes sent at the moment of unlock — that single capture will answer the
   port 50005/5555 question definitively and reveal the exact command format, which no
   amount of further static analysis of this APK can do.
3. **Given the Wi-Vi/location/multicast-only permission set confirmed here**, the new
   scooter-side APK's realistic options are: (a) replicate whatever local-network
   call is captured in step 2, run as a local service on the scooter triggered by BLE
   instead of over the hotspot network (likely simpler and more reliable, since the new
   APK runs ON the scooter and can skip the network hop entirely and call the underlying
   mechanism directly — e.g. a Binder/AIDL call to `vehiclestatemanager` or `vehiclehal` if
   step 2's capture reveals that's the ultimate target, or a local-loopback call to whatever
   service S1Mods' capture shows it hitting), or (b) if step 2 reveals the mechanism is
   simple enough (e.g. a specific ADB shell command or a specific local HTTP/gRPC call),
   replicate exactly that call from the new APK with root/system privileges instead of over
   a network hop.
4. **Do not assume BLE GATT server capability on the scooter's Android build** is
   independent of this finding — that remains a separate, still-open question from the
   original investigation (whether `BluetoothAdapter.bluetoothLeAdvertiser` works reliably
   on this vendor Android 10 build with the screen off) and needs its own test, unrelated to
   what S1Mods does.
5. If deeper static analysis of the Dart logic is still wanted instead of dynamic capture,
   the correct tool is a Flutter-specific AOT snapshot analyzer (e.g. the `blutter` or
   `reFlutter` projects) pointed at `libapp.so` plus the Dart snapshot's symbol/type
   information — not apktool/jadx, which cannot see into compiled Dart code. This is a
   separate, heavier task than this pass if pursued.
