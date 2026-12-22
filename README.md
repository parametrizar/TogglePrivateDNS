# TogglePrivateDNS

A lightweight Android Quick Settings Tile app for Pixel (and other Android 10+ devices) to toggle **Private DNS** directly from the pull-down notification shade.

## Features

- **Quick Settings Tile (`Private DNS`)** with live status icons and subtitles for each mode:
  - **Off** (`off`)
  - **Automatic** (`opportunistic`)
  - **Custom hostname** (`hostname`, displaying your configured DNS provider)
- **3-way cycle by default**: taps cycle `Off → Automatic → Custom hostname → Off` (configurable in-app to Smart On/Off, Custom Hostname ↔ Off, or Automatic ↔ Off).
- **3-tier toggle engine (works with or without ADB)**:
  1. **Direct silent toggle (ADB granted — highest priority):** Instant, zero-UI background toggling via `WRITE_SECURE_SETTINGS`.
  2. **On-device auto-toggle via Accessibility (no ADB / no PC):** Automatically opens Android's Private DNS dialog, picks the next mode, taps Save, and returns you to your screen. Scoped strictly to `com.android.settings` and idle except during a tile tap.
  3. **Settings shortcut (zero setup):** Works immediately out of the box—displays live DNS status and jumps straight to **Network & internet** settings on tap.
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

## Choosing a Toggle Method

### Method A: No-ADB Auto-Toggle (On-phone only)
1. Open **Private DNS Tile** and tap **Open Accessibility**.
2. Find **Private DNS Auto-Toggle** and turn it on.
   - *Sideloaded APK tip (Android 13+):* If Android greys out the switch, tap **Open App Info** in the app → tap **⋮** (top right) → **Allow restricted settings**, then return to Accessibility and enable it.
3. Tap **Add tile to Quick Settings**. Tapping the tile now cycles your Private DNS automatically without ever touching ADB!

### Method B: Instant Silent Toggle (One-time ADB — recommended for zero screen flash)
Grant `WRITE_SECURE_SETTINGS` **once** via USB or Wireless Debugging (persists across reboots and app updates; you can turn Developer Options back off immediately afterward):

```bash
adb shell pm grant com.parametrizar.toggleprivatedns android.permission.WRITE_SECURE_SETTINGS
```

Once granted, the app automatically switches to instant silent toggling (and you can turn the Accessibility service off).

### Method C: Zero Setup (Settings Shortcut)
Do nothing extra—just tap **Add tile to Quick Settings**. The tile shows your live Private DNS mode and opens **Network & internet** settings when tapped.

## Running Unit Tests

```bash
./gradlew testDebugUnitTest
```

## License

[CC0 1.0 Universal](LICENSE)
