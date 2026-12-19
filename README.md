# PYXL

Android app (Kotlin, Jetpack Compose) for two things: **Screenshot** and **Screen Recording**.

## Features
- **Screenshot**: floating bubble with a fan menu (capture, long/scrolling capture, area), Quick Settings tile, editor (crop, redact, arrow, text, highlight, blur), gallery with multi-select, result notification (Share, Edit, Delete).
- **Screen Recording**: resolution 480p/720p/1080p/native, 24/30/60 FPS, quality, audio (device, microphone, or both), custom save folder, countdown, pause, Quick Settings tile.
- **OCR / text scan** (ML Kit) from captures.

No internet permission.

## Build
Requires JDK 17 and Android SDK 34.

```bash
./gradlew assembleRelease
```

APK output: `app/build/outputs/apk/release/app-release.apk` (arm64-v8a only).

## Test
```bash
./gradlew test
```

## CI
GitHub Actions workflow: `.github/workflows/build.yml`.

## Notes
- The release build is minified with R8 and signed with the debug keystore for easy sideloading. Replace with your own keystore for a production release.
- Package: `cloud.wumboing.pyxl` (minSdk 26).
