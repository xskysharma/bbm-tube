<p align="center">
  <img src="app/src/main/res/drawable-nodpi/ic_logo_badge.webp" alt="BBM-Tube logo" width="128">
</p>

<h1 align="center">BBM-Tube</h1>

<p align="center">
  A calm, ad-free way to watch YouTube on Android phones, foldables and tablets.<br>
  No account. No adverts. No usage figures sent to anyone.
</p>

<p align="center">
  <a href="https://github.com/xskysharma/bbm-tube/releases/latest"><b>Download the APK</b></a> ·
  <a href="#install">Install</a> ·
  <a href="#security-and-privacy">Security and privacy</a> ·
  <a href="#build-it-yourself">Build it yourself</a>
</p>

<p align="center">
  <img src="docs/images/settings-tablet.webp" alt="Settings on a tablet, in two panes" width="70%">
  <img src="docs/images/settings-phone.webp" alt="Settings on a phone" width="20.2%">
</p>

BBM-Tube 1.0.3 is the first release. It runs on Android 8 and newer, on 64-bit and 32-bit ARM devices.

## What it does

### Watching
* **Live rewind.** Go back up to four hours in a live stream where the channel allows it. Tap LIVE to return at once, or **Catch up** to play what you missed at 1.5x until you are live again.
* **A player of its own.** Frosted glass controls over the picture, a seek bar that grows under your finger, gestures for brightness, volume and speed, chapters, frame stepping, screenshots and a screen lock.
* **Up to 8K**, where the video and the device support it.
* **Picture-in-picture** with its own button. The small window has a button too, which closes it and keeps the sound playing in the background.
* **SponsorBlock**, Return YouTube Dislike and DeArrow, live chat, comments, searchable transcripts, captions translated on the device, and lyrics from LRCLIB that follow the song.

### Downloads
* MP4, best quality, M4A, MP3 or Opus, with subtitles, chapters and SponsorBlock cuts, also from other sites that yt-dlp supports.
* Pause and go on where it stopped, see speed and time left, and search, sort, share or delete what you have.
* Save to a folder you choose: on the device, an SD card or a USB drive.

### Every screen
* Phones, flip covers, foldables half open or flat, tablets upright or on their side, and split screen.
* On wide screens related videos sit beside the player. On an upright tablet the comments open under a smaller video, with the details next to it.
* Two home-screen widgets in any size: what is playing, with its controls, and search. Ten accent colours and a glass theme.

### Your library
* Subscriptions, groups, playlists, history and upload bells, all kept on the device.
* Blocked channels, words and patterns, automatic backups, and import from YouTube Takeout, NewPipe, FreeTube and OPML.

### Two engines
A built-in extractor does the everyday work. When it fails, yt-dlp takes over, with its own Python, FFmpeg and QuickJS inside the app. yt-dlp updates itself, so a change at YouTube can often be dealt with before the app needs a new version.

## Blocked networks

Some networks hide YouTube's address or send you to a wrong one. BBM-Tube notices and looks the address up over **encrypted DNS** instead. Where YouTube's servers themselves are blocked, you can send the app's traffic through an **HTTP or SOCKS5 proxy**, Orbot included. **Settings, Network, Test the connection** says which of these you need.

Where everything is blocked, a working VPN or proxy is still necessary. No app can change that.

## Install

1. Download `BBM-Tube-1.0.3.apk` from the [latest release](https://github.com/xskysharma/bbm-tube/releases/latest).
2. Open it, and allow installation from that source when Android asks.

If Android says the app was not installed, remove any older BBM-Tube first, also from a cloned-apps or second-user space, and try again. To keep your library, make a full backup in the old app under Settings, Backup, and restore it in the new one.

New versions arrive in the app. It looks here once a day and asks before installing. You can also check under Settings, About.

## Security and privacy

* **HTTPS only**, trusting the system's certificate authorities alone.
* **Updates are checked four ways** before they are installed: GitHub's SHA-256, the package name, a higher version, and the same signing certificate.
* **Signing in is optional.** A sign-in, and a proxy password, are encrypted with a key held in the Android Keystore, and are in no backup.
* **Links from web pages** can open YouTube videos and the app's own pages, nothing else.
* **Other installed apps cannot steer or read playback.** Only Android itself can, for the lock screen, notifications and headset buttons.
* **No analytics.** The reporting parts of the translation library are removed.

What leaves the device: requests to YouTube; to SponsorBlock, Return YouTube Dislike, DeArrow and LRCLIB while those features are on; to a DNS provider while encrypted DNS is in use; to Google for a language model the first time you translate captions; and to GitHub for updates. YouTube sees your IP address, as it does with any app, unless you use a VPN or proxy.

The certificate of official releases has this SHA-256 fingerprint:

    ffa386eedfb46e2431ec1b3be727c57a66ee3ecbf636c5b4039051adb5edb5ba

No software is free of flaws. [SECURITY.md](SECURITY.md) says how to report a problem and how to check a download.

## Build it yourself

You need JDK 21 and Android SDK 36, with `sdk.dir` in `local.properties`:

    ./gradlew :app:assembleRelease        # ARM, 64 and 32 bit; -Pabi=x86_64 for an emulator
    ./gradlew :app:testDebugUnitTest      # -PliveScreens=true also loads YouTube

Release signing reads `keystore/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), which is not in this repository. Android installs an update only when it is signed with the same key.

<details>
<summary>Publishing an update</summary>

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts` and build with the same signing key.
2. Make a release with a tag such as `v1.0.4` and attach the APK, named `BBM-Tube-1.0.4.apk`. Drafts and pre-releases are ignored by the app.

A fork sets its own repository with `-PupdateRepo=owner/name`, or in the app under Settings, About, Update source.
</details>

Bug reports, ideas and code are welcome: see [CONTRIBUTING.md](CONTRIBUTING.md).

A Linux version is in progress on the [`linux`](https://github.com/xskysharma/bbm-tube/tree/linux) branch.

## Licence and thanks

GPL-3.0, see [`LICENSE`](LICENSE). BBM-Tube stands on [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor), [youtubedl-android](https://github.com/JunkFood02/youtubedl-android), [yt-dlp](https://github.com/yt-dlp/yt-dlp), AndroidX Media3 and FFmpeg. It grew from Stream Tube, whose code is MIT ([`LICENSE-StreamTube-MIT.txt`](LICENSE-StreamTube-MIT.txt)).

BBM-Tube is not made, endorsed or supported by YouTube or Google. Download only what you have the right to keep.
