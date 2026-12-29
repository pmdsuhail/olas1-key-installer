# Ola Key Manager

Android app (package `com.aistudio.s1installer.lite01`) that runs on a phone connected to the scooter's hotspot. It talks to the scooter's gRPC daemon (port 50005) and ADB (port 5555) to:

- install or update the bundled Ola Key APK (`app/src/main/assets/s1-key-lite.apk`)
- open, force-stop, clear or uninstall apps on the scooter
- show battery and scooter health diagnostics (Garage)
- provide a Mechanic Mode terminal (open by tapping the version label 5 times and entering the admin password)

## Build

Requires JDK 17 and the Android SDK. Create `local.properties` with `sdk.dir=<path to Android SDK>`, then from the repo root:

```
./gradlew assembleDebug
```
