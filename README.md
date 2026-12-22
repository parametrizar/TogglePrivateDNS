# TogglePrivateDNS

A lightweight Android Quick Settings Tile app for Pixel (and other Android 10+ devices) to toggle **Private DNS** directly from the pull-down notification shade.

## Features

- **Quick Settings Tile (`Private DNS`)** with distinct icons and subtitles for each mode:
  - **Off** (`off`)
  - **Automatic** (`opportunistic`)
  - **Custom hostname** (`hostname`, displaying your configured DNS provider)
- **3-way cycle by default**: taps cycle `Off → Automatic → Custom hostname → Off` (configurable in-app to Smart On/Off, Custom Hostname ↔ Off, or Automatic ↔ Off).
- **Lock-screen safeguard**: requires unlocking your Pixel (fingerprint, face, or PIN) before toggling from the lock screen (enabled by default; configurable in-app).
- **One-tap Tile Setup**: uses Android's native `Add tile to Quick Settings` prompt on Android 13+.
- **Long-press to configure**: long-pressing the Quick Settings tile opens the app directly.
- **Material You (Material 3 Dynamic Color)** UI matching your Pixel theme.

## Installation

### Option 1: Download prebuilt APK from GitHub Actions
1. Open the **Actions** tab of this repository and select the latest **Build Android APK** run.
2. Download the **`TogglePrivateDNS-debug-apk`** artifact and unzip `app-debug.apk`.
   *(Use the debug APK if you want an immediately installable signed APK without signing it yourself; the release artifact is unsigned.)*
3. Install `app-debug.apk` on your Pixel (via browser/Files app or `adb install app-debug.apk`).

### Option 2: Build locally
```bash
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

## One-Time Permission Setup (Required by Android)

Android protects `Settings.Global` (`private_dns_mode` and `private_dns_specifier`) with the `WRITE_SECURE_SETTINGS` permission. You only need to grant it **once** via ADB (it persists across reboots and app updates):

1. On your Pixel, enable **Developer options** (*Settings → About phone → tap Build number 7 times*).
2. Enable **USB debugging** (or **Wireless debugging**) under *Settings → System → Developer options*.
3. Connect to your computer (or pair via Wireless Debugging) and run:
   ```bash
   adb shell pm grant com.parametrizar.toggleprivatedns android.permission.WRITE_SECURE_SETTINGS
   ```
4. Open **Private DNS Tile**, verify it says **Permission granted**, and tap **Add tile to Quick Settings**.

## Running Unit Tests

```bash
./gradlew testDebugUnitTest
```

## License

[CC0 1.0 Universal](LICENSE)
