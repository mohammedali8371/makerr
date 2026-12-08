# Maker Android starter

This is an isolated Android Gradle project. The original Android files in the repository root are intentionally preserved and are not part of this starter yet.

## Build an unsigned debug APK

Requires JDK 17, Android SDK platform 35, Android build-tools 35.0.0, and Gradle 8.9:

```bash
gradle -p android :app:assembleDebug
```

The output is:

`android/app/build/outputs/apk/debug/app-debug.apk`

The app currently provides a visible HTTPS health-check screen only. It does not request camera, microphone, contacts, storage, SMS, call-log, or accessibility permissions. No signing configuration or release keystore is included.

Enter the deployed API base URL in the app and use the health-check button to request `/health`.
