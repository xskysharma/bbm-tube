# Building BBM-Tube

## Android and Android TV

Use JDK 21, Android SDK 37.2 and Build Tools 37.0.0. The lowest supported version is Android 8.0 (SDK 26), on 64-bit and 32-bit ARM.

One project builds two apps, which can be installed next to each other:

| App | Test build | Release build | Package |
| --- | --- | --- | --- |
| Phones, foldables and tablets | `./gradlew :app:assemblePhoneDebug` | `./gradlew -PunsignedForOfflineSigning :app:assemblePhoneRelease` | `app.bbmtube.player` |
| Android TV and Google TV | `./gradlew :app:assembleTvDebug` | `./gradlew -PunsignedForOfflineSigning :app:assembleTvRelease` | `app.bbmtube.tv` |

Release builds come out unsigned. Sign them offline with `apksigner` and check the certificate. Never commit a signing key or its password.

Tests: `./gradlew :app:testPhoneDebugUnitTest :app:testTvDebugUnitTest`. The ones whose names start with `Live` talk to YouTube and need a connection that it doesn't block.

## Windows and Linux

The desktop app is written in Rust and lives in `desktop/`:

    cd desktop
    cargo build --release --locked
    cargo test --release --locked

It plays video through libmpv, which it looks for next to the program on Windows (`libmpv-2.dll`) and among the system's libraries on Linux. The complete recipes, with the installer, the DEB and the AppImage, are the workflows in `.github/workflows/windows.yml` and `.github/workflows/linux.yml`. They also install and start each package on real Windows (x64 and ARM64) and on eight Linux distributions.

## Icons

`art/woven.py` draws the stitched icons from the outlines of Google's Material Icons (Apache 2.0).
