# DotLauncher

DotLauncher is a Kotlin/XML Android home launcher targeting Android 8.0 and newer (compile SDK 37, target SDK 36).

## Build

Open the repository in Android Studio with JDK 17 and Android SDK Platform 37 installed, then run the `app` debug configuration. From a terminal, run:

```sh
./gradlew assembleDebug
```

The installable debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The GitHub Actions workflow builds and uploads the same artifact on pushes, pull requests, and manual runs.

## Optional dot-matrix font

Download **Doto Regular** from Google Fonts and place the font file at `app/src/main/res/font/doto.ttf`. The launcher safely uses the system monospace typeface until that file is present.

Set DotLauncher as the device's default Home app to use it as a launcher. App widgets, notification dots, and global gestures require the corresponding system grants; the launcher provides setup links in Settings.