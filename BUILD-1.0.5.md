# Building BBM-Tube 1.0.5

Use JDK 21, Android SDK 36 and Build Tools 36.0.0. Android build 106 targets ARM64 and ARMv7 phones, tablets and TVs. The minimum SDK is 26.

Run `./gradlew :app:assembleDebug` for an isolated test installation. For production use `./gradlew -PunsignedForOfflineSigning :app:assembleRelease`, sign the resulting APK offline with Android Build Tools and verify its certificate. Never commit signing credentials. See the production workflow for selected regression tests.

On Linux, run `python3 linux/package.py`, then install the package with apt and run `xvfb-run -a python3 linux/smoke.py` on a system with Xvfb and xauth.

Test physical remote navigation, playback, PiP, the live window, notifications, downloads and library migration on the target devices.
