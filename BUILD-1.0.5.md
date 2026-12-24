# BBM-Tube 1.0.5 preview

Based on xskysharma/bbm-tube tag v1.0.3, commit e5d08709e6ab6fe84ab0ee0e954deb05eb699007. This is a development snapshot. No signing keys or prebuilt Android app are included.

## Android

Open the extracted project root in Android Studio. Use JDK 21 with Android SDK platform 36 and build tools 36.0.0. An internet connection is required for Gradle dependencies. On Windows, open PowerShell here and run

    .\gradlew.bat :app:assembleDebug
    .\gradlew.bat :app:testDebugUnitTest --tests "*Release105Test" --tests "*AdaptiveTest" --tests "*WidgetsTest"

Install app/build/outputs/apk/debug/app-debug.apk on a test device. Its ID is app.bbmtube.player.debug. It can coexist with the public build. Debug keys vary between build machines. Keep your current app installed and backed up.

For GitHub Actions, put these files at repository root on branch bbm-1.0.5-preview with .github/workflows/preview.yml included. Push the branch to run both jobs, or use Run workflow after the workflow exists on the default branch. Download the Android test artifact after success. No job publishes or signs a production update.

For a production APK preserve the v1.0.3 signing identity and app.bbmtube.player ID. Use the existing private release configuration locally with :app:assembleRelease. Compare the certificate fingerprint with the installed v1.0.3 build using apksigner verify --verbose --print-certs before distributing. Never commit a keystore or its passwords. Previous app.bbm.tube builds have a different ID. Do not delete data to resolve a mismatch.

## Device checklist

- On a playing video, use the separate PiP icon or press Home with Auto PiP set. Tap the floating video and press headphones. Verify audio continues with the window gone. Pause and resume in notifications, then tap the notification to reopen the video. Test again from the in-player headphones button. Test with background playback disabled and confirm ordinary close still works.
- Rotate a tablet both ways, open comments, dock the mini-player on both sides, try glass and solid navigation and change font scale. Test narrow multi-window and the hinge on a real foldable.
- Verify Now Playing and Search widgets. Try incognito mode to check title and artwork privacy.
- Test a permitted DVR stream. Check seeking, return to live, network interruptions and expiry of the rewind window. The supplied xhXtQn98h9E link may change status. 8K requires available formats, sufficient bandwidth and a compatible decoder.
- Download authorised media to internal and removable storage. Verify unknown sizes, separate audio/video transfers, low disk space, pause/resume, cancellation, final file playback and update confirmation.

## Linux preview

On Debian or Ubuntu with X11 or XWayland, run in the folder containing the package

    sudo apt install ./bbm-tube_1.0.5-preview1_all.deb
    bbm-tube

Build again from the project root with python3 linux/package.py. The system supplies mpv, FFmpeg, Python Tk and yt-dlp. The distro's yt-dlp version and available runtime components affect site compatibility. Paste an HTTPS YouTube link or open a local file. Float puts the window on top where supported. Audio hides video and minimises the window. Reopen it and press Audio again for video. Save video handles one download at a time, with pause, resume, cancel and a folder chooser. Use only for media you have permission to save.

This Linux preview does not include Android's account, feed, widget, update or queue features. The package has passed offline structure and helper checks only. Run linux/smoke.py with the installed app and a display or Xvfb to test local playback startup. No protected-access bypass or guaranteed network availability is provided.
