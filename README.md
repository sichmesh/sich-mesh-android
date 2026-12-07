# SICH Mesh for Android

[![Discord](https://img.shields.io/badge/Discord-join-5865F2?style=flat-square&logo=discord&logoColor=white)](https://discord.gg/zpVgjRxdQJ)
[![YouTube](https://img.shields.io/badge/YouTube-Brain%20From%20Ukraine-FF0000?style=flat-square&logo=youtube&logoColor=white)](https://www.youtube.com/@BrainFromUkraine)

The Android app for devices of the **SICH** mesh network ([sichmesh.org](https://sichmesh.org)).
(The iPhone app will be its own project, `sich-mesh-ios`.)

Version 0.2. It works with the SICH-S3 and with a Heltec WiFi LoRa 32 V4 running the SICH firmware, and shows
only what the connected board has. Everything runs on the device: its keys, contacts and messages stay there; the app is
its screen over Bluetooth.

- **Finding and pairing:** a Bluetooth LE scan for SICH devices; pairing with the 6-digit code shown on the device.
- **Chats:** as on the device: the open network (receive only), our network under its name, and private chats only
  the receiver can read. A private chat can be deleted, a channel's history cleared. The length limit comes from the
  device.
- **ORLYK** (the anonymous chat over the internet): contacts, adding one by a code, comparing the safety numbers,
  conversations. When the device has no Wi-Fi the phone carries ORLYK: it passes the device's sealed frames of a
  fixed size to the relay and back, and never sees messages, contacts or keys.
- **Nodes:** what the device hears over LoRa: signal, distance, battery, signal history, ping.
- **Map** (an offline map on the phone: areas downloaded once, then drawn without the internet, in 2D or 3D, with
  the device's marks).
- **The air:** the **LoRa scanner** (the Meshtastic, MeshCore and LoRaWAN nodes around: who, where, how loud, never
  the text of their messages; on 868 the device's mesh pauses while it runs), the **radar** (our nodes and the
  others with a position, by distance and bearing) and **EW** (the device's jamming watch).
- The menu is the device's: OURS, THE AIR, SETTINGS in the device's groups, then the app's own and the maps.
  The monitor of our channel is in SETTINGS > LORA RADIO.
- **Device:** its state (LoRa, GPS, ORLYK, Wi-Fi, memory card, radio watch, SOS) and its settings through the same
  API as its web panel (LoRa, Wi-Fi, Bluetooth, name, position sharing, GPS, sound, screen, language, voice,
  time, radio watch, hotspot).
- **Firmware update:** the app reads the signed release list on flasher.sichmesh.org for the connected device and,
  on the user's OK, sends the new firmware over Bluetooth (for the Heltec V4, which has no Wi-Fi, the way to update
  without a cable). The device checks its signature again and starts it on probation.
- **SICH network:** inviting a new device (an 8-digit code for 10 minutes, to copy or send), joining with an
  inviter's code, the members with their fingerprints: confirming one, making an admin, excluding one (the founder).
  The device does every step and keeps the keys.
- **App lock:** a 6-digit PIN (required), fingerprint or face (optional); the PIN is stored as PBKDF2 sealed with a
  key of the Android Keystore.
- Keeps working with the screen off (a foreground service with a notification) and reconnects by itself.

## What runs inside and where it connects

- Android Jetpack (Compose, Activity, Lifecycle, Navigation, Biometric) and kotlinx-coroutines.
- The map page: MapLibre GL JS 6.11.2 (BSD-3-Clause) in a WebView, served from the app's own files
  (`app/src/main/assets/map`, licences in `LICENSES.txt` there); the font JetBrains Mono (OFL).
- The internet is used only for: the ORLYK relay (when the phone carries the device's frames) and downloading map
  areas (`build.protomaps.com` for OSM, Mapterhorn on `source.coop` for relief), when the user asks for an area.

## How it talks to the device

Bluetooth LE, one GATT service, messages cut into chunks: see `docs/phone-link.md` in the SICH firmware.
The app calls the same API the device's web panel uses. `link/Chunks.kt` follows the same rules as the
device code; `app/src/test/resources/vectors.txt` holds chunks made by the device code, and the unit
tests check the app against them.

## Build

JDK 17 and the Android SDK (Android Studio has both).

```sh
./gradlew testDebugUnitTest      # the tests
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk
```

GitHub Actions builds the same APK on every push (`.github/workflows/build.yml`) and signs it with the
SICH release key, which it takes from the repository's secrets: the key itself is never put in this
repository. Builds without it (forks, pull requests, your own machine) are signed with the debug key and
are for testing only. The SHA-256 fingerprint of the release key's certificate (also on sichmesh.org), to check an
APK is genuine:

```
E3:A6:00:3C:22:90:C8:8E:F5:5E:96:B4:67:F8:E1:8F:F2:EA:CA:3D:CC:97:AE:5B:01:FE:5C:BF:2D:06:AD:38
```

## Licence

GPL-3.0 (see `LICENSE`). The SICH name and the trident logo (the app icon) are trademarks of
BFU Electronics LTD and are not covered by the licence: see [TRADEMARK.md](TRADEMARK.md).
