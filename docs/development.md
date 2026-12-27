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

## Google TV

Enable developer options and network debugging on the TV, then `adb connect <tv-ip>:5555` and `./gradlew installDebug`. Enter the GAS URL on the Settings tab (the Google TV app on a phone can be used as a keyboard).

## Debugging

- Upload and map fetch results: `adb logcat -s SheetsUploader`
- Failures are logged with `result=BUSY|QUOTA|ERROR` and the GAS error text (HTML pages only; JSON bodies are never logged because they may contain locations). If an execution-limit error shows up as `ERROR`, add its wording to the patterns in `network/GasResult.kt`.
- No build-time secrets are needed; the GAS URL is entered in the app (see [sheets-setup.md](sheets-setup.md)).
