<p align="center">
  <img src="desktop/assets/logo.png" width="108" alt="BBM-Tube red stitched play logo">
</p>
<h1 align="center">BBM-Tube</h1>
<p align="center"><strong>Version 1.0.5</strong> &nbsp; · &nbsp; Android &nbsp; / &nbsp; Android TV &nbsp; / &nbsp; Linux<br>
Developed by <a href="https://github.com/xskysharma"><strong>Aakash Sharma</strong></a></p>

<p align="center"><a href="https://github.com/xskysharma/bbm-tube/releases/download/v1.0.5/BBM-Tube-1.0.5.apk"><strong>Download Android &amp; TV</strong></a> &nbsp; · &nbsp; <a href="https://github.com/xskysharma/bbm-tube/releases/tag/v1.0.5"><strong>Linux downloads</strong></a> &nbsp; · &nbsp; <a href="BUILD-1.0.5.md">Build from source</a></p>

## About BBM-Tube

BBM-Tube is an independent YouTube client for the moments when you want to switch between watching and listening. Rewind a live match on your phone, keep the commentary playing while you reply to a message, or settle in with a remote on Android TV.

On a tablet, keep the settings list open while you fine-tune colours and layout. On Linux, open a local video alongside your work or float the player above another window.

<table>
<tr><td width="38%" valign="top" align="center"><strong>01 &nbsp; Phone</strong><br><sub>Playback, gestures and captions</sub><br><br><a href="docs/images/settings-phone.webp"><img src="docs/images/settings-phone.webp" width="100%" alt="Android settings with player, gestures, captions and download controls"></a></td>
<td width="62%" valign="top" align="center"><strong>02 &nbsp; Tablet</strong><br><sub>Two panes and ten accent colours</sub><br><br><a href="docs/images/settings-tablet.webp"><img src="docs/images/settings-tablet.webp" width="100%" alt="Tablet appearance settings with ten accent colours and a pure black theme"></a><br><br><strong>03 &nbsp; Linux</strong><br><sub>Lightweight player with a local video</sub><br><br><a href="docs/images/linux-player.png"><img src="docs/images/linux-player.png" width="100%" alt="Lightweight Linux player with playback, floating window and save controls"></a></td></tr>
</table>

## Find your controls

| What you want to do | How it works |
| --- | --- |
| Replay a live moment | Drag the red timeline back, then tap **LIVE** to catch up. The stream must offer a rewind window. |
| Listen with the screen clear | Choose **Headphones** on Android for background audio. Choose **Picture-in-picture** to keep a small video on screen. |
| Use the TV remote | In full screen, **OK** pauses or resumes. **Left** and **Right** skip 10 seconds. Hold for larger jumps. **Up** opens settings and **Back** exits full screen. |
| Personalise your tablet | Open **Settings → General** to choose an accent, enable pure black or adjust grid columns. |

## Get BBM-Tube 1.0.5

| Download | Best for |
| --- | --- |
| [Android APK · Build 106](https://github.com/xskysharma/bbm-tube/releases/download/v1.0.5/BBM-Tube-1.0.5.apk) | Phones, foldables, tablets, Android TV and Google TV running Android 8 or later on 32-bit or 64-bit ARM |
| [Native Linux DEB](https://github.com/xskysharma/bbm-tube/releases/download/v1.0.5/bbm-tube_1.0.5_amd64.deb) | Debian and Ubuntu desktops on 64-bit Intel or AMD |
| [Linux AppImage](https://github.com/xskysharma/bbm-tube/releases/download/v1.0.5/BBM-Tube-1.0.5-x86_64.AppImage) | Other compatible 64-bit Intel or AMD Linux desktops. Make the file executable before opening it. |
| [Lightweight Linux DEB](https://github.com/xskysharma/bbm-tube/releases/download/v1.0.5/bbm-tube_1.0.5-2_all.deb) | X11 or XWayland with system mpv, FFmpeg and yt-dlp |

Choose one Debian package. In your download folder, run `sudo apt install ./filename.deb` using the file you chose. Both editions use the same package name.

**Already using Android 1.0.5?** Install the signed APK over your existing copy for build 106. The visible version stays the same, so the updater may not prompt you. If Android reports a signature mismatch, back up your library before considering removal.

## Trust and compatibility

Compare your installer’s SHA-256 hash with [the published checksums](https://github.com/xskysharma/bbm-tube/releases/download/v1.0.5/SHA256SUMS.txt). Android device backups are disabled. Keep manual exports private and only save media you have permission to download. Stream availability and picture quality depend on the source, connection and device. TV controls have automated checks and still need physical TV testing.

## Credits

BBM-Tube builds on [Stream Tube](https://github.com/Avaneesh-Inamdar/Stream-Tube-Desktop) and uses NewPipe Extractor, Media3, yt-dlp, FFmpeg and other open-source projects. See **Settings → About**, the [licence](LICENSE) and the [original MIT notice](LICENSE-StreamTube-MIT.txt).

[Report an issue](https://github.com/xskysharma/bbm-tube/issues) · [Build instructions](BUILD-1.0.5.md)
