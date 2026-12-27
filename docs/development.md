# Development

Single-module Android app (`:app`, package `com.pppppu92.locshare`). Kotlin + Jetpack Compose (Material3), Room, Play Services Location, OkHttp, osmdroid (OpenStreetMap map, no API key). minSdk 29, targetSdk 34, compileSdk 35, JVM 17.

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

Enable developer options and network debugging on the TV, then `adb connect <tv-ip>:5555` and `./gradlew installDebug`. Enter the GAS URL on the Settings tab (the Google TV app on a phone can be used as a keyboard).

## Debugging

- Upload and map fetch results: `adb logcat -s SheetsUploader`
- Failures are logged with `result=BUSY|QUOTA|ERROR` and the GAS error text (HTML pages only; JSON bodies are never logged because they may contain locations). If an execution-limit error shows up as `ERROR`, add its wording to the patterns in `network/GasResult.kt`.
- No build-time secrets are needed; the GAS URL is entered in the app (see [sheets-setup.md](sheets-setup.md)).
