# BBM-Tube

An ad-free YouTube app for personal use on 64-bit ARM phones with Android 8 or newer.

* **Live rewind:** up to four hours back where the channel allows it; tap LIVE to return.
* **Two engines:** a built-in extractor and yt-dlp with its own Python, FFmpeg and QuickJS. yt-dlp steps in when the first fails and updates itself from its GitHub releases.
* **Downloads:** MP4, best quality, M4A, MP3 and Opus, with subtitles, chapters and SponsorBlock cuts; also from other sites yt-dlp supports.
* **Watching:** background play, picture-in-picture, SponsorBlock, searchable transcripts, on-device caption translation, upload bells, screenshots, frame stepping, volume boost, incognito.
* **No account needed.** Signing in is only for things that belong to an account, such as posting comments.

## Build

JDK 21 and Android SDK 36, with `sdk.dir` in `local.properties`:

    ./gradlew :app:assembleRelease        # arm64-v8a; -Pabi=x86_64 for an emulator
    ./gradlew :app:testDebugUnitTest      # -PliveScreens=true also loads YouTube

Release signing reads `keystore/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Android only installs an update signed with the same key.

## Licences

Based on Stream Tube (MIT, see `LICENSE-StreamTube-MIT.txt`). NewPipe Extractor and youtubedl-android are GPL-3.0, so a build passed on to others falls under GPL-3.0.
