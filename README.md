# BBM-Tube

An ad-free YouTube app for personal use on 64-bit ARM phones with Android 8 or newer.

* **Live rewind:** up to four hours back where the channel allows it; tap LIVE to return.
* **Two engines:** a built-in extractor and yt-dlp with its own Python, FFmpeg and QuickJS. yt-dlp steps in when the first fails and updates itself from its GitHub releases.
* **Downloads:** MP4, best quality, M4A, MP3 and Opus, with subtitles, chapters and SponsorBlock cuts; also from other sites yt-dlp supports.
* **Watching:** background play, picture-in-picture, SponsorBlock, searchable transcripts, on-device caption translation, upload bells, screenshots, frame stepping, volume boost, equaliser, screen lock, incognito.
* **Your library:** subscription groups, blocked words and patterns (`/part \d+/`), automatic backups, whole playlists as downloads.
* **In-app updates** from the GitHub releases of a repository you choose (below).
* **No account needed.** Signing in is only for things that belong to an account, such as posting comments.

## Build

JDK 21 and Android SDK 36, with `sdk.dir` in `local.properties`:

    ./gradlew :app:assembleRelease        # arm64-v8a; -Pabi=x86_64 for an emulator
    ./gradlew :app:testDebugUnitTest      # -PliveScreens=true also loads YouTube

Release signing reads `keystore/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Android only installs an update signed with the same key.

## Publishing an update

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts` and build with the same signing key.
2. Make a release in a public GitHub repository with the tag `v1.0.1`, say, and attach the APK as `BBM-Tube-1.0.1-arm64-v8a.apk`.
3. In the app, set that repository under Settings, About, Update source; or build with `-PupdateRepo=owner/name` to have it filled in.

The app looks once a day. It installs a file only when GitHub's SHA-256 matches, the package is this app, the version is newer and the signature is the same. Drafts and pre-releases are ignored. A Windows installer can sit in the same release: the phone only looks at APKs.

## Licences

Based on Stream Tube (MIT, see `LICENSE-StreamTube-MIT.txt`). NewPipe Extractor and youtubedl-android are GPL-3.0, so a build passed on to others falls under GPL-3.0.
