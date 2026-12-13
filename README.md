<p align="center">
  <img src="assets/logo/pureims-icon.svg" alt="PureIMS" width="128" height="128">
</p>

<h1 align="center">PureIMS</h1>

<p align="center">Enable VoLTE, VoNR and Wi-Fi calling per SIM — no root, no Shizuku, no PC.</p>

PureIMS overrides the carrier configuration on your phone to turn on IMS features that carriers often hide, especially on Chinese OEM phones (Xiaomi/HyperOS, OPPO/ColorOS, vivo, OnePlus).

## Features

- VoLTE, VoNR (5G calling), VoWiFi, Wi-Fi calling while roaming, supplementary services over UT
- Per-SIM toggles with live IMS registration and applied-state status
- Apply / Restore carrier defaults, optional re-apply on boot
- One-time pairing over the phone's own Wireless Debugging — the guided setup in the app walks you through it, per brand

## Requirements

- Android 11+ with Wireless Debugging in Developer options
- Wi-Fi while pairing/applying
- A SIM/eSIM your carrier has provisioned for IMS (PureIMS flips the device-side config; it can't provision a line the carrier hasn't enabled)

## Usage

1. Enable Developer options → Wireless debugging, and stay on Wi-Fi.
2. Open PureIMS and follow the 3-step setup — or just type the pairing code into the PureIMS notification without leaving Settings.
3. Pick a SIM, toggle what you want, tap **Apply**.

## How it works

There is no public API for carrier config, so PureIMS pairs with the phone's own Wireless Debugging endpoint over loopback ADB ([kadb](https://github.com/FlyfishXu/kadb)), adopts the shell identity in a small broker instrumentation, and writes `CarrierConfigManager` overrides per SIM. Status is read back the same way.

## Build

```bash
./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk` (release builds are unsigned — configure signing in `app/build.gradle.kts`).

## Credits

Inspired by [Pixel IMS](https://github.com/kyujin-cho/pixel_ims). Uses [HiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass).

## License

MIT — see [LICENSE](LICENSE). Use at your own risk on your own device; not affiliated with any carrier or manufacturer.
