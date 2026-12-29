# Development

Single-module Android app (`:app`, package `com.pppppu92.locshare`). Kotlin + Jetpack Compose (Material3), Room, Play Services Location, OkHttp, osmdroid (OpenStreetMap map, no API key). minSdk 29, targetSdk 35, compileSdk 35, JVM 17.

## Commands

```bash
./gradlew assembleDebug                 # build debug APK
./gradlew installDebug                  # install on connected device/emulator
./gradlew testDebugUnitTest             # JVM unit tests (app/src/test)
./gradlew testDebugUnitTest --tests "com.pppppu92.locshare.data.SettingsRepositoryTest"   # single test class
./gradlew connectedDebugAndroidTest     # instrumented tests (needs device)
./gradlew lintDebug
```

### Project path with non-ASCII characters (Windows)

With a path such as `C:\Users\<user>\Documents\開発\locshare_android`, the AGP path check (`Your project path contains non-ASCII characters`) stops the build. Do not use `-Pandroid.overridePathCheck=true`: unit tests then fail with `ClassNotFoundException`.

Moving the repository to an ASCII-only path is recommended. Otherwise map the non-ASCII parent folder to an unused drive letter and run Gradle through it (PowerShell; adjust the drive and paths):

```powershell
subst X: "C:\Users\<user>\Documents\開発"
X:\locshare_android\gradlew.bat -p X:\locshare_android testDebugUnitTest
subst X: /D
```

Run the other tasks above in the same way.

## Google TV

Enable developer options and Wireless debugging on the TV, pair once with `adb pair <tv-ip>:<pairing-port>`, then `adb connect <tv-ip>:<port>` and `./gradlew installDebug`. Step-by-step instructions for the Google TV Streamer, including entering the GAS URL: [sheets-setup.md](sheets-setup.md#3-add-a-google-tv-streamer-4k-as-a-viewer). TVs that offer only network debugging need no pairing: `adb connect <tv-ip>:5555`.

## Debugging

- Upload and map fetch results: `adb logcat -s SheetsUploader`
- Movement detection: `adb logcat -s LocationForegroundService`. After 5 min in one place the tier becomes STATIONARY; on leaving, `Significant motion detected; probing location` and then `Speed tier changed: STATIONARY -> ...` appear. If the first line is missing, the sensor did not fire, does not exist on the device, or is waiting out the 5 min cooldown after a false alarm; if only the second is missing, the fixes have not moved over 150 m (or beyond their accuracy) yet.
- Failures are logged with `result=BUSY|QUOTA|ERROR` and the GAS error text (HTML pages only; JSON bodies are never logged because they may contain locations). If an execution-limit error shows up as `ERROR`, add its wording to the patterns in `network/GasResult.kt`.
- No build-time secrets are needed; the GAS URL is entered in the app (see [sheets-setup.md](sheets-setup.md)).
