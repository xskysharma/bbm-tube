<img src="app/src/main/res/drawable-nodpi/ic_logo_badge.webp" alt="BBM-Tube logo" width="96">

# BBM-Tube

An ad-free YouTube app for personal use, on Android (ARM phones, Android 8 or newer) and on Linux (64-bit Intel or AMD).

* **Live rewind:** up to four hours back where the channel allows it; tap LIVE to return, or Catch up to play what you missed faster until it is live again.
* **Two engines:** a built-in extractor and yt-dlp with its own Python, FFmpeg and QuickJS. yt-dlp steps in when the first fails and updates itself from its GitHub releases.
* **Downloads:** MP4, best quality, M4A, MP3 and Opus, with subtitles, chapters and SponsorBlock cuts; also from other sites yt-dlp supports. Files go to a folder you pick, on the phone, an SD card or a USB drive. The download manager pauses and goes on where it stopped, shows speed and time left, and sorts, searches and shares what you have. Videos and Shorts have a download button, playlists let you choose videos, and new uploads can be saved by themselves.
* **Every screen size:** phones, flip covers, folds and tablets, with related videos beside the player and settings in two panes where there is room.
* **Watching:** background play, picture-in-picture with a button that closes the small window and keeps the sound, SponsorBlock, searchable transcripts, on-device caption translation, upload bells, screenshots, frame stepping, volume boost, equaliser, screen lock, incognito.
* **Music:** lyrics from LRCLIB that follow the song, where it has them.
* **Look:** ten accent colours, a frosted glass theme, and two home-screen widgets in any size: what is playing, with its controls, and search.
* **Your library:** subscription groups, blocked words and patterns (`/part \d+/`), automatic backups, whole playlists as downloads.
* **In-app updates** from the GitHub releases of a repository you choose (below).
* **Blocked networks:** encrypted DNS steps in when a network hides or fakes YouTube's address, an HTTP or SOCKS5 proxy (Orbot too) can carry the app's traffic, and a connection test says what is in the way. Where YouTube's servers themselves are blocked, a VPN or proxy is still needed.
* **No account needed.** Signing in is only for things that belong to an account, such as posting comments.

## The Linux app

A native program with the same screens: Home, Shorts, Subscriptions, Explore, search, channels, playlists, history, downloads and settings, plus tabs, a queue, theatre mode and live chat. Live rewind, SponsorBlock, blocked words and patterns, subscription groups, the equaliser and automatic backups work as on the phone. Settings, Import and export also reads a full backup made on the phone.

## Install on Linux

From the [latest release](https://github.com/xskysharma/bbm-tube/releases/latest):

* **Ubuntu 22.04 or newer, Zorin OS 17 or newer, Linux Mint 21 or newer, Debian 12 or newer:** the `.deb`. Open it with the software installer, or run

      sudo apt install ./bbm-tube_1.0.3_amd64.deb

* **Fedora, Arch, openSUSE and others:** the `.AppImage`. Make it executable and open it:

      chmod +x BBM-Tube-1.0.3-x86_64.AppImage
      ./BBM-Tube-1.0.3-x86_64.AppImage

New versions are offered in the app. A `.deb` update asks for your password; an AppImage replaces itself. yt-dlp and FFmpeg, for downloads above 360p, can be fetched under Settings, Downloads.

Your data is in `~/.local/share/BBM-Tube`, and backups are in `Documents/BBM-Tube/Backups`.

## Install on Android

1. Download the APK from the [latest release](https://github.com/xskysharma/bbm-tube/releases/latest) on your phone.
2. Open it and allow installation from that source.

If Android says the app was not installed, remove any BBM-Tube already on the phone, also from a cloned-apps or second-user space, and try again. From version 1.0.3 the app has a new package name, so it installs next to an older copy; move your data with Settings, Backup in both.

New versions then arrive in the app: it looks for them here once a day and asks before installing. You can also check by hand under Settings, About.

## Build for Linux

The source is in `desktop/` (Rust). With the packages that `.github/workflows/linux.yml` installs:

    cd desktop
    cargo build --release
    packaging/linux/build-deb.sh target/release/bbm-tube dist    # uses the system's libmpv

Every push that touches `desktop/` builds the `.deb` and the AppImage, tries them on eight distributions, and leaves them under the run's Artifacts on the Actions page.

## Build for Android

JDK 21 and Android SDK 36, with `sdk.dir` in `local.properties`:

    ./gradlew :app:assembleRelease        # ARM, 64 and 32 bit; -Pabi=x86_64 for an emulator
    ./gradlew :app:testDebugUnitTest      # -PliveScreens=true also loads YouTube

Release signing reads `keystore/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Android only installs an update signed with the same key.

## Publishing an update

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts` and build with the same signing key. For Linux, raise `version` in `desktop/Cargo.toml` and take the files from the Actions page.
2. Make a release here with the tag `v1.0.3`, say, and attach `BBM-Tube-1.0.3.apk`, `bbm-tube_1.0.3_amd64.deb` and `BBM-Tube-1.0.3-x86_64.AppImage`. A release may leave out a platform that has nothing new.

A fork sets its own repository with `-PupdateRepo=owner/name`, or in the app under Settings, About, Update source.

The phone app looks once a day, the Linux app when it starts. Both check GitHub's SHA-256. The phone installs a file only when GitHub's SHA-256 matches, the package is this app, the version is newer and the signature is the same. Drafts and pre-releases are ignored. A Windows installer can sit in the same release: the phone only looks at APKs, and the Linux app only at its own kind of file.

## Licences

GPL-3.0, see `LICENSE`: NewPipe Extractor and youtubedl-android are under it. BBM-Tube grew from Stream Tube, whose code is MIT (`LICENSE-StreamTube-MIT.txt`). The Linux app in `desktop/` is based on [Stream Tube Desktop](https://github.com/Avaneesh-Inamdar/Stream-Tube-Desktop) and stays under MIT (`desktop/LICENSE`); its packages carry FFmpeg and mpv under the GPL, with the sources listed in `licences/SOURCES.txt` inside them.

BBM-Tube is not made, endorsed or supported by YouTube or Google.
