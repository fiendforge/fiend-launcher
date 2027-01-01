# FiendLauncher

[Japanese](READMEJP.md) [English](README.md)

A command-palette-style app launcher for Android.
Its own keyboard interface enables fast app launching.
Especially recommended for users of languages whose IME requires a conversion-confirmation step.

![Screenshot](docs/ss1.webp)

## Features

- Built-in keyboard with no conversion-confirmation step, for stress-free launching.
- Hardware keyboard support.
- Search by app name or package name, plus aliases for searching by arbitrary strings.
- Mod entries enable custom launching via exported activities and similar. (Advanced feature; use at your own risk.)
- Frequently used apps rank higher in the candidates, and priority can also be set manually.
- Manual export/import of settings.
- Japanese and English available.
- No ads, tracking, or network access.

## Installation

Download the APK from Releases and install it.  
Since this is not distributed via Google Play, you will need to allow installation from unknown sources.

## Usage

- The app list is created automatically on first launch.
- Search words match both app names and package names. Setting an alias adds search words.
- New apps are not added automatically, so refresh the app list manually from settings (gear icon).
- Type letters on the keyboard to narrow down candidates, then press ENT or tap a candidate to launch.
- Flick the cursor key to move the input cursor and select candidates.
- The gear button opens settings: app list refresh, alias editing, settings export/import, and more.

## Build

Requires JDK 17 or later and the Android SDK (compileSdk 37).

```sh
./gradlew assembleDebug
```

## License

[Apache License 2.0](LICENSE)
