<div align="center">
  <img src="./icon.svg" alt="Sony RAWBridge" width="112" />
  <h1>Sony RAWBridge</h1>
  <a href="./README.md">简体中文</a> · <a href="./README_EN.md">English</a>
</div>

Sony RAWBridge lets you browse photos on a Sony camera and import selected RAW and JPEG originals to Android over **USB MTP**. Browsing and importing work without a network connection. Wired browsing and RAW import have been tested with the Sony α7 III (ILCE-7M3).

**[Download the 1.1.0 APK](https://github.com/XavierZane/Snoy-RawBridge/releases/download/v1.1.0/Sony-RAWBridge-1.1.0.apk)** · [User guide in Chinese](使用文档.md) · [Release notes in Chinese](RELEASE_NOTES_v1.1.0.md) · [Report a problem](https://github.com/XavierZane/Snoy-RawBridge/issues)

For help troubleshooting camera connections or imports, download the [1.1.0 Debug APK](https://github.com/XavierZane/Snoy-RawBridge/releases/download/v1.1.0/Sony-RAWBridge-1.1.0-debug.apk). It can run alongside the release app. Check USB logs for personal information such as filenames and paths before sharing them.

## Getting started

1. Use an Android 8.0 or newer phone with USB Host / OTG and a data-capable USB cable.
2. Set the **camera** to **MTP**, connect it to the phone, open Sony RAWBridge and grant USB access. The app detects the camera automatically. The default settings are ready to use.
3. Tap a photo for a full-screen preview. Tap the multi-select icon at the top right, select photos, tap the count (已选 X 张) to review them, then tap 导入所选 to import.
4. Open 记录 to check results and file locations. The default folders use the import date and file type, for example `Pictures/RAWBridge/2026-12-31/RAW/`.

## Features and limitations

| Feature | Behavior |
| --- | --- |
| Gallery | Choose 2, 3 or 5 columns. The default is 3 and the app remembers your choice. Filter by all photos, RAW, JPEG or selected items. |
| Preview | Tap to view, double-tap or pinch to zoom, and drag to pan. Detail depends on the thumbnail supplied by the camera. |
| Orientation | When orientation is missing, the app tries to read the first 4 KB of the original. If unavailable, it keeps the thumbnail as supplied. |
| Selection | Select individually or by filter. Review RAW and JPEG selections together. Finish multi-select to preview without changing the selection. |
| Import | Full originals transfer only on request. Follow batch progress, stop a transfer and check successes and failures. The app renames conflicting destination files. |
| History | Filter the latest 100 file records and expand an entry to see the saved path or error. Clearing history keeps your photos. |
| Cache | Thumbnails persist across connections by default. View usage, clear them manually or enable automatic cleanup on disconnect. Clear the cache if card formatting causes filenames to repeat. |
| Settings | Choose the save location, date and file-type folders, cache behavior and light, dark or system theme. |

The app scans the camera directory again on reconnect and displays results progressively. Cached previews still require a connected camera. Video import, wireless transfer and remote capture are outside the current feature set. Android 10 and later use MediaStore. Android 8–9 use the app-specific external pictures directory. Some gallery apps do not display RAW files, so check the path in 记录.

## Development

Use JDK 17, Android SDK 36 and the included Gradle Wrapper. These Windows commands assume a connected debugging device. On macOS or Linux use `./gradlew` and forward slashes.

```powershell
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat :app:testDebugUnitTest :transfer-backend:testDebugUnitTest :app:lintDebug :transfer-backend:lintDebug
```

- Debug builds use `com.rawbridge.app.debug` and release builds use `com.rawbridge.app`. In-place updates require matching signatures.
- Run `.\gradlew.bat :app:connectedDebugAndroidTest` with an unlocked test device for UI tests.
- For distribution, run `.\gradlew.bat "-PsignPublishedDebug=true" :app:assembleRelease :app:assembleDebug` to build both APKs. This requires local `keystore.properties` and the matching keystore so users can update both published apps in place. Omit the flag during development to use the default debug key.

## Project layout

- `app/` contains the Kotlin, Jetpack Compose and Material 3 UI. Coil renders previews and DataStore persists UI preferences.
- `transfer-backend/` implements MTP over Android USB Host bulk transfers, catalog scans, the thumbnail cache, foreground imports, media storage and Room history.
- `gradle/` contains build tooling and the version catalog. `icon.svg` is the icon source.

## Project and license

[XavierZane / Snoy-RawBridge](https://github.com/XavierZane/Snoy-RawBridge) is licensed under [Apache License 2.0](LICENSE).
