# S1Mods Source Code Analysis — Vehicle Unlock Capability & Communication Protocol

Repository analyzed: `D:\Ola s1 pro key\ola-s1-mods-main` (real GitHub source, Kotlin + Jetpack Compose, package `com.asjohn720.s1mods`). This is a read-only investigation; nothing in the repository was modified.

Files read in full: `android/app/src/main/java/com/asjohn720/s1mods/grpc/S1GrpcClient.kt`, `grpc/ProtoUtils.kt`, `adb/AdbManager.kt`, `discovery/NetworkScanner.kt`, `model/ScooterManager.kt`, `MainActivity.kt`, `ui/screens/ShellScreen.kt`, `AndroidManifest.xml`, `app/build.gradle.kts`, `README.md`. Also checked: presence/size of the bundled APK, and confirmed no `.proto` files exist anywhere in this repository.

## Summary

**No — this repository contains no vehicle unlock/lock capability of any kind.** There is no Bluetooth code at all (no `BLUETOOTH_*` permission in the manifest, no Bluetooth API usage anywhere in source), no CAN/UDS/MCU/BMS/throttle code, and no RPC method, shell command, or intent action that unlocks, locks, or wakes the vehicle's powertrain. Every "unlock" in this codebase refers to **unlocking ADB access to the infotainment Android unit** (authorizing a wireless debugging session), not the scooter. The scope is exactly what the README claims: infotainment-only (SmartBall nav overlay, screenshots, settings, APK sideloading, root shell). This matches the README's explicit disclaimer and is independently confirmed by reading the actual implementation.

## gRPC diagnostics protocol on port 50005

No `.proto` file exists anywhere in this repository (confirmed by a repo-wide file search) — the service is called using a hand-built, "weakly-typed" `MethodDescriptor<ByteArray, ByteArray>` rather than generated protobuf stubs, with a custom varint/length-delimited encoder/decoder in `ProtoUtils.kt`.

- **Service name:** `wifican.WifiCanRpc`, constructed via `MethodDescriptor.generateFullMethodName("wifican.WifiCanRpc", method)` — `S1GrpcClient.kt:29-34`.
- **Confirmed RPC methods:**
  - `ExecuteADBCommand` — the main method, built once as `methodDescriptor` (`S1GrpcClient.kt:35`) and used for all shell execution (`executeRaw`, `S1GrpcClient.kt:69-70`). Request: a single length-delimited field 1 containing the UTF-8 command string (`ProtoUtils.buildCommandPayload`, `ProtoUtils.kt:28-34`). Response: field 1 = varint status code, field 2 = length-delimited message string (`ProtoUtils.decodeResponse`, `ProtoUtils.kt:46-73`).
  - `GetSwVersion` — a second, dedicated RPC used only to read the MoveOS software version (`S1GrpcClient.kt:77-79`: `unary(descriptor("GetSwVersion"), ByteArray(0), timeoutSeconds)`). Request is an empty byte array (comment says it corresponds to `google.protobuf.Empty`); response uses the same status+message wire shape as `ExecuteADBCommand`.
- **Transport:** plaintext gRPC over OkHttp (`OkHttpChannelBuilder.forAddress(...).usePlaintext()`, `S1GrpcClient.kt:63-66`), unary calls only, no TLS, no auth metadata sent (`io.grpc.Metadata()` passed empty, `S1GrpcClient.kt:113`) — this matches the README's "no authentication or pairing" claim and the class-level comment "Weakly-typed root execution without authentication or pairing" (`S1GrpcClient.kt:19-23`).
- **Command delivery trick:** `shell()` (`S1GrpcClient.kt:131-135`) base64-encodes the command and wraps it as `sh -c echo${IFS}<base64>|base64${IFS}-d|sh`, because the daemon's own command parsing splits on whitespace and breaks quoted arguments — this is the "weakly-typed" execution path, i.e. `ExecuteADBCommand` effectively runs **arbitrary root shell commands** on the scooter's Android unit, not a fixed vehicle-control API.
- **What this means for the user's project:** `ExecuteADBCommand` is a generic root shell executor, confirmed by its use for everything in this app — `pm list packages`, `getprop`, `cat /proc/meminfo`, `am start`, `screencap`, `mount --bind`, etc. (`ScooterManager.kt`, `S1GrpcClient.kt`). It has no vehicle-specific "unlock" verb; it is exactly as powerful (and exactly as limited) as a root ADB shell on the infotainment Android, which per the README and every code path observed has no control surface over the vehicle's powertrain, BMS, or MCU — only over the Android userland (HMI, settings, installed apps, files under `/data`).

## ADB authorization sequence (the bootstrap detail the README didn't fully explain)

Confirmed entirely in `S1GrpcClient.unlockAdb()` (`S1GrpcClient.kt:191-219`), called from `ScooterManager.runFullSetup()` step 2 and `ScooterManager.ensureAdb()`:

1. **Initial unauthenticated channel = the gRPC diagnostics daemon itself.** The port-50005 `wifican.WifiCanRpc` service requires no pairing/authentication (confirmed above), so it is the channel used to bootstrap ADB before ADB is trusted. This answers task 4 directly: the "some initial channel" the README alludes to is this same root-shell-over-gRPC service, used via `push()`/`shell()` (which both call `executeRaw` → `ExecuteADBCommand`).
2. **Key upload** — the app generates a 2048-bit RSA ADB keypair locally with `AdbKeyPair.generate()` (`AdbManager.kt:20-27`, using the `dadb` pure-Kotlin ADB client library per `build.gradle.kts:88`), then uploads the public key to the scooter via the gRPC `push()` helper, which base64-chunks the data and writes it with `sh -c echo ... | base64 -d > <path>` commands executed over `ExecuteADBCommand` (`S1GrpcClient.kt:142-163`). Target path: **`/data/local/tmp/adb_keys_mine`** (`S1GrpcClient.kt:194`), followed by `chmod 644 /data/local/tmp/adb_keys_mine` (`S1GrpcClient.kt:196`).
3. **`setprop persist.ola.security.scootermode serv`** (`S1GrpcClient.kt:198`) — a vendor system property set via the same gRPC shell channel before the bind-mount. (Note: this is a vendor-named mode property controlling the diagnostics/service posture of the infotainment unit; nothing in this source or its comments indicates it has any vehicle powertrain effect — it is set purely as part of the ADB-authorization sequence.)
4. **Bind-mount script**, pushed to `/data/local/tmp/bind_key.sh` and run via `sh /data/local/tmp/bind_key.sh` (`S1GrpcClient.kt:200-219`). Literal script logic:
   ```sh
   #!/system/bin/sh
   if [ -f /data/misc/adb/adbkeymoveos3_pub_prod ]; then
       T=/data/misc/adb/adbkeymoveos3_pub_prod
   elif [ -f /data/misc/adb/adb_keys ]; then
       T=/data/misc/adb/adb_keys
   else
       T=/adbkeymoveos3_pub_prod
   fi
   mount | grep -q " $T " && umount "$T"
   mount --bind /data/local/tmp/adb_keys_mine "$T" || exit 1
   echo "bound $T"
   ```
   This confirms the README's description exactly: it bind-mounts the attacker/owner-controlled key file over whichever real ADB key file the device actually uses (it tries the MoveOS-specific path first, then a generic fallback, then a root-level fallback), tricking `adbd` into trusting the new key — done with `mount --bind`, entirely under `/data/local/tmp` and RAM-backed mount table entries, reversed by any reboot.
5. **Result check:** `unlockAdb()` returns true only if the script's stdout contains `"bound"` (`S1GrpcClient.kt:219`).
6. **Actual ADB connection** then happens over **TCP port 5555** using the `dadb` library (`AdbManager.connect()`, `AdbManager.kt:38-46`; also confirmed in the class doc comment "Connects to the vehicle's ADB daemon... over TCP Port 5555").

This fully confirms the README's ADB section and adds the one missing detail: the bootstrap channel for placing the key file is the same port-50005 gRPC diagnostics service used for everything else, not a separate mechanism.

## Other confirmed capabilities

All reached through the same two channels (gRPC root shell on 50005, or ADB shell on 5555 once authorized) — found in `ScooterManager.kt` and `AdbManager.kt`:

- **APK install/uninstall** on the vehicle (`AdbManager.installApk`, `uninstallPackage`, `pm list packages` checks) — used to sideload the bundled `smartball-latest.apk` and arbitrary user-chosen APKs (`CustomApkScreen.kt`/`installApkFile`).
- **Permission/appops grants**: `SYSTEM_ALERT_WINDOW`, `WRITE_SETTINGS`, Accessibility Service enablement for SmartBall (`AdbManager.grantBallPermissions`, `AdbManager.kt:92-112`); a broader set (`RECORD_AUDIO`, location, storage, `BLUETOOTH_CONNECT`/`BLUETOOTH_SCAN`, `NEARBY_WIFI_DEVICES`) for an "Android Auto / OpenHeadUnit" integration (`AdbManager.grantAndroidAutoPermissions`, `AdbManager.kt:117-139`) — this exists in code but is not mentioned in the README at all.
- **Screenshot capture** via `screencap -p` + base64 pull (`S1GrpcClient.takeScreenshot`, `S1GrpcClient.kt:179-187`).
- **Settings screen launch** (`am start -a <action>`, `ScooterManager.openSettings`) and **returning to the dashboard home** (`am start -n com.olaelectric.hmiclient/.MainActivity` + `input keyevent 3`, `ScooterManager.openDashboardHome`, `S1GrpcClient.kt` grantBallPermissions step 5).
- **Root shell screen in the app itself** (`ShellScreen.kt`): a UI gated behind a local "I understand and accept the risk" checkbox and an **"Unlock" button** (`ShellScreen.kt:143-145`). This "Unlock" only reveals the app's own root-terminal UI panel (`hasAcceptedRisk = true`) — it is a client-side disclaimer gate, not a vehicle or ADB action, and has zero vehicle effect. This is the only "unlock" string match in the UI layer and it is a false positive for vehicle unlock, noted explicitly per the task's instructions.
- **RAM/system info reads**: `/proc/meminfo` parsing, `getprop` calls for model/build/Android version/`persist.ola.security.scootermode` value (read-only diagnostic display in `ToolboxScreen.kt`/`ScooterManager.fetchScooterInfo`).
- **Network discovery**: IPv6 `ff02::1` multicast ping sweep across Wi-Fi/hotspot interfaces, `ip neigh` table fallback, MAC→IPv6 SLAAC EUI-64 derivation, and an IPv4 `/24` subnet sweep on port 50005 as a last resort (`NetworkScanner.kt`) — all exactly as the README describes, with the subnet sweep as an additional undocumented fallback.

No Bluetooth code of any kind exists in this source tree (confirmed by the manifest's permission list and by the absence of any `Bluetooth*` API usage in the Kotlin sources) — all vehicle communication is over Wi-Fi/hotspot IP networking.

## Corrections to the prior (different-APK) report

The prior report examined a **different, unrelated application** — `S1ModsPro-v1.8.2.apk` (package `com.asjohn720.s1modspro`), a Flutter app — and found no unlock mechanism, no Bluetooth, and no evidence of gRPC port 50005 or ADB port 5555 usage. Those findings are **correct for that APK** but do not describe this repository. This repository (`ola-s1-mods-main`, package `com.asjohn720.s1mods`) is confirmed Kotlin + Jetpack Compose (not Flutter — no Flutter engine, plugin registrant, or Dart assets anywhere in this source tree), and it **does** implement both port 50005 gRPC (`wifican.WifiCanRpc/ExecuteADBCommand` and `GetSwVersion`) and port 5555 ADB, exactly as this repo's README claims. The two apps share a similar author handle and naming but are different codebases; the prior report's "no unlock, no Bluetooth, no gRPC/ADB" conclusion is reconfirmed here for this separate app too — this repository likewise has no vehicle unlock and no Bluetooth, but it does have real, working gRPC (50005) and ADB (5555) infotainment access, which the other APK apparently lacked or didn't expose.

## Recommendations for the user's scooter-resident BLE-unlock APK

1. **There is no vehicle unlock/lock RPC, intent, or command anywhere in this codebase to reuse.** The gRPC service's only methods are `ExecuteADBCommand` (generic root shell) and `GetSwVersion`; neither is vehicle-control-specific, and nothing in this app's permission grants, ADB commands, or shell presets touches powertrain/BMS/MCU. Building a BLE-triggered unlock APK cannot be done by calling anything found here directly, because nothing here reaches the vehicle control bus — only the infotainment Android userland.
2. **What genuinely is reusable** if the new APK runs locally **on the scooter's own Android unit** (as the user intends): since `wifican.WifiCanRpc/ExecuteADBCommand` on `127.0.0.1:50005` is unauthenticated root shell execution, an app installed on the scooter wouldn't even need this gRPC hop at all — it could run `su`/root shell commands directly if it has root, or call this loopback service for parity with this app's approach. But this only gets the new app root access to the **Android HMI**, not to the vehicle/motor/lock subsystem — the gap is the same gap this repo has: nothing here shows what shell command, property, or service actually asserts/releases a vehicle lock state.
3. **The real blocker is unknown on both sides**: this repo confirms there is no known shell command, `getprop`/`setprop` key, or service call that unlocks the vehicle. The scooter's actual unlock logic likely lives in a separate vehicle-control service/process (possibly reachable only via the official Ola companion app's cloud-authenticated session, or via a lower-level CAN/UDS link the README explicitly says this project never touches) — and the README's mention of a deliberately-excluded "private voice action to wake the vehicle" (requiring private account credentials/session keys) suggests the real unlock path is gated by Ola's own backend/account authentication, not a local command.
4. **Next concrete research steps**, grounded only in what's pointed to from here (not fabricated): consult **itsmobsys/ola-s1-rea** (`github.com/itsmobsys/ola-s1-rea`), credited in this README as the origin of both the `wifican` gRPC protocol reverse-engineering and the `scootermode`/ADB-key technique — it may document additional `wifican` RPC methods or system properties beyond what this app uses, since this app only consumes two of what could be a larger service surface. Also pursue **dynamic traffic capture**: run this app's root shell (`ShellScreen.kt` presets, or raw `ExecuteADBCommand`) to enumerate running services (`dumpsys`, `ps -A`, `getprop` dump) on the live scooter and look for a vehicle/lock-state service or property by name, and/or capture what the official Ola companion app actually sends when the user unlocks via the app, since that is the one documented working unlock path the README points to ("the official companion app, the touchscreen passkey on the dashboard, or... standard local diagnostic interfaces").

---

**One-line answer: No — the ola-s1-mods-main repository contains no vehicle unlock/lock capability; all "unlock" references are either ADB-authorization unlock or a local UI risk-acknowledgment gate, and the confirmed gRPC/ADB protocol gives root access to the infotainment Android only, not to the scooter's lock/powertrain system.**
