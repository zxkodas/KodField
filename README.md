# Kod Field

A jobs app for small trade businesses: the owner plans and assigns jobs, workers do them on site from their phone (even offline), and the end client gets a tracking link and a report. Android and iOS from one Kotlin codebase.

Status: **M0, project setup.** The full plan is in [PLAN.md](PLAN.md).

## Layout

| Path | What |
| --- | --- |
| `shared/` | Kotlin Multiplatform module: all app code and UI (Compose Multiplatform), for Android and iOS |
| `androidApp/` | The Android app: just `MainActivity`, which shows `App()` from `shared` |
| `iosApp/` | The Xcode wrapper for iOS. Not created yet (M8); CI already compiles `shared` for iOS |

## Build

Needs JDK 17+ and the Android SDK with compile SDK 37.2 (`local.properties` points at it).

```powershell
.\gradlew.bat :androidApp:assembleDebug     # APK -> androidApp\build\outputs\apk\debug\
adb install -r androidApp\build\outputs\apk\debug\androidApp-debug.apk
```

On macOS or Linux use `./gradlew`. iOS targets are skipped on Windows and Linux.

## CI

`.github/workflows/ci.yml` builds the Android APK on Linux and compiles the shared code for the iOS simulator on macOS, on every push to `main` and every pull request.
