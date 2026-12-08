# Air Insights

Air Insights is a local Kotlin and Jetpack Compose app for viewing Fitbit Air data that Google Health shares through Android Health Connect. It displays a color-coded sleep-stage timeline and the latest workout's heart rate when those records are available. It refreshes on open and on demand, and does not upload health data.

## Build and install

1. Install JDK 17 and Android SDK Platform 36.
2. From the repository root, run `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`).
3. Install `app/build/outputs/apk/debug/app-debug.apk` on an Android device with Health Connect.
4. Sync the Fitbit Air in Google Health, enable sharing to Health Connect, and grant Air Insights read access to sleep, exercise, and heart rate.
