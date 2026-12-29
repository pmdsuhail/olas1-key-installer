# Refreshing the bundled Ola Key (s1-key-lite) APK

1. Rebuild s1-key-lite: `cd s1-key-lite && .\gradlew.bat assembleDebug` (or assembleRelease if signing is set up).
2. Copy the new APK over this file, overwriting it exactly:
   `copy s1-key-lite\app\build\outputs\apk\debug\app-debug.apk s1-installer\app\src\main\assets\s1-key-lite.apk`
3. Rebuild s1-installer: `cd s1-installer && .\gradlew.bat assembleDebug`.

There is no build-time coupling between the two projects. This file must be refreshed by hand every time
s1-key-lite changes. s1-installer reads this asset's own versionCode via PackageManager.getPackageArchiveInfo
at runtime, so the "Update Key" button's version comparison picks up a new bundled version automatically once
this file is replaced and s1-installer is rebuilt; no other code change is needed for a routine APK refresh.
