# Solar Clock Android widget

This is a native Android home-screen widget. It displays the solar clock, ordinary local
time, today's sunrise and sunset, and progress through daylight. Tap the widget to change
coordinates and the configured solar sunrise/sunset targets. Defaults are Seattle,
06:00 sunrise, and 18:30 sunset.

The widget uses the device's timezone and updates on date, clock, and timezone changes, as
well as through periodic WorkManager refreshes (Android may defer background work to save
battery).

## Build and install

Open this `android` directory in Android Studio with JDK 17 and Android SDK 35 installed,
then build and install the `app` configuration. Alternatively, with Gradle installed, run:

```powershell
gradle :app:assembleDebug
```

After installation, long-press the Android launcher, open **Widgets**, and add **Solar
Clock**. The build environment used to create this project did not include Android SDK,
Gradle, or Java tooling, so an APK could not be built here.
