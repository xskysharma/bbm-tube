# BBM-Tube 1.0.5

**Developed by Aakash Sharma** · Android, Android TV and Linux

[Download the release](https://github.com/xskysharma/bbm-tube/releases/tag/v1.0.5) · [Build instructions](BUILD-1.0.5.md)

## Phones and tablets

Install the signed APK on an ARM device running Android 8 or later. Tap the picture-in-picture button to float the player or choose headphones for background audio. During supported live streams, drag the red timeline to rewind and tap LIVE to catch up.

## Android TV and Google TV

Use the same APK on ARM TVs running Android TV 8 or later. Open BBM-Tube from the TV launcher. Use the directional pad to browse and OK to select a video. In full screen, OK pauses or resumes. Left and right seek by 10 seconds. Hold for larger jumps. Up opens playback settings. Down returns to live on seekable streams or opens details. Back exits full screen.

## Linux

For a native desktop interface on 64-bit Intel and AMD systems, use the amd64 Debian package or AppImage. The system-dependency edition is another option. Install that edition with `sudo apt install ./bbm-tube_1.0.5-2_all.deb` in the download folder. Run `bbm-tube` on X11 or XWayland. The lightweight player uses system mpv, FFmpeg and yt-dlp for local media, supported links and one download at a time. The two Debian packages share a package name. Choose one.

## Privacy and compatibility

Android device backups are disabled. Keep manual exports private. If Android reports an incompatible signature, back up your library before considering removal. Video availability, rewind history and resolution depend on the source, connection and decoder. Only save media you have permission to download.

## Credits

BBM-Tube builds on [Stream Tube](https://github.com/Avaneesh-Inamdar/Stream-Tube-Desktop) and uses NewPipe Extractor, Media3, yt-dlp, FFmpeg and other open-source projects. See Settings → About, [LICENSE](LICENSE) and [the original MIT notice](LICENSE-StreamTube-MIT.txt).
