<div align="center">
  <img src="docs/images/icon.png" alt="RTK LoRa" width="112" />

  <h1>RTK LoRa</h1>

  <p>Centimetre-level RTK positioning with two cheap <b>LilyGO T-Beam v1.1</b> boards:<br />ESP32 firmware for an RTK base and rover over LoRa, and an Android app that controls them.</p>

<a href="README.bg.md"><img src="https://img.shields.io/badge/%D0%91%D1%8A%D0%BB%D0%B3%D0%B0%D1%80%D1%81%D0%BA%D0%B8-6b7685?style=for-the-badge" alt="Български" /></a>
<a href="README.md"><img src="https://img.shields.io/badge/English-2b7de9?style=for-the-badge" alt="English" /></a>

  <br />
  <br />

<a href="https://github.com/Nanich87/rtk-lora/actions/workflows/android.yml"><img src="https://github.com/Nanich87/rtk-lora/actions/workflows/android.yml/badge.svg" alt="Build" /></a>
<img src="https://img.shields.io/badge/ESP32-PlatformIO-e7352c?logo=espressif&logoColor=white" alt="ESP32 / PlatformIO" />
<img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?logo=kotlin&logoColor=white" alt="Kotlin / Jetpack Compose" />
<img src="https://img.shields.io/badge/Android-8.0%2B-34a853?logo=android&logoColor=white" alt="Android 8.0+" />
<a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-f0a500" alt="MIT License" /></a>
</div>

The T-Beam's u-blox **NEO-6M** is not an RTK receiver, but (with firmware 7.03) it can be persuaded to output raw
carrier-phase and pseudorange measurements. This project turns one board into an **RTK base** that encodes those
measurements as RTCM3 and broadcasts them over **LoRa**, and the other into a **rover** that receives the corrections
and hands both its own raw data and the base's RTCM3 to [RTKLIB](https://github.com/tomojitakasu/RTKLIB), which
computes the RTK solution. An **Android app** controls both boards over Bluetooth and can feed RTKLIB-based apps on
the phone directly.

```
 BASE (T-Beam)                                       ROVER (T-Beam)
 NEO-6M ─RXM-RAW─► ESP32 ─RTCM3 1002/1006─► LoRa ~~~► LoRa ─► ESP32 ─┬─► USB ──► tools/tbeam_demux.py ─► RTKLIB
                                         433.5 MHz           NEO-6M ─┘    └─► BLE ──► Android app ──► TCP :5001 / :5002
```

## Screenshots

| Connect | Base | Role, network and key |
| :---: | :---: | :---: |
| <img src="docs/images/screenshot-en-scan.png" alt="Connect" width="250" /> | <img src="docs/images/screenshot-en-base.png" alt="Base" width="250" /> | <img src="docs/images/screenshot-en-settings.png" alt="Role, network and key" width="250" /> |

## Features

**Firmware** ([`rtklora/`](rtklora/), ESP32 / PlatformIO)

- One image for both boards; the role (base / rover) is stored in flash and switched with a command or from the app.
- Unlocks NEO-6M raw measurements (`RXM-RAW`, `RXM-SFRB`) and re-enables them after every GPS power-up.
- RTCM3 **1002** (GPS L1 observables) every epoch and **1006** (base position) every 10 s, bit-compatible with
  RTKLIB's encoder.
- Base position from a **survey-in** (averaging) or entered manually as LLH / ECEF; stored in flash.
- **Authenticated LoRa link**: network ID + shared key (PBKDF2 → HMAC-SHA256 tag on every packet), replay protection
  based on GPS time. Corrections are not encrypted — they are not secret — but a rover only accepts its own base.
- Airtime limiter that keeps the base below the 10 % duty cycle of the EU 433 MHz SRD band (~5 % in practice).
- OLED status screen and Bluetooth LE control with PIN pairing (passkey shown on the OLED).
- Host tools: [`tbeam_cmd.py`](rtklora/tools/tbeam_cmd.py) (commands / key setup over USB),
  [`tbeam_demux.py`](rtklora/tools/tbeam_demux.py) (splits the rover stream into TCP ports and log files) and a
  ready-made [`rtkrcv` config](rtklora/tools/rtkrcv_tbeam.conf).

**Android app** ([`rtklora-app/`](rtklora-app/), Kotlin / Jetpack Compose)

- Scan and pair with boards (`rtklora-base-XXXX`, `rtklora-rover-XXXX`).
- Base: fix and satellite tiles, survey-in progress, manual position entry, airtime usage.
- Rover: link quality (RSSI / SNR / packet loss / correction age) and rejected-packet counters.
- Set the network ID and key, check that the key fingerprints match, switch the board's role.
- Forwards the rover stream to `127.0.0.1:5001` (UBX, rover) and `127.0.0.1:5002` (RTCM3, base) for RTKGPS+ or any
  other RTKLIB front end, with optional recording to files for post-processing.
- Live log of the board's console with sharing.
- Bulgarian and English interface, switched with the **BG / EN** button in the top bar.

## Hardware

| | |
|---|---|
| Boards | 2 × LilyGO T-Beam **v1.1** (ESP32, AXP192, SX1276 **433 MHz**, NEO-6M, SSD1306 OLED) |
| GPS | NEO-6M with firmware **7.03** (check with `UBX-MON-VER`; other versions do not expose raw data) |
| Antennas | an external active GPS patch antenna on each board helps a lot; a 433 MHz LoRa antenna (never transmit without one) |

Only GPS L1 is available, so expect fixes in open sky with a short baseline (a few km at most), and allow a few
minutes for ambiguity resolution.

## Quick start

### 1. Flash the firmware

Requires [PlatformIO](https://platformio.org/).

```sh
cd rtklora
pio run -e base  -t upload --upload-port /dev/ttyUSB0   # first board
pio run -e rover -t upload --upload-port /dev/ttyUSB1   # second board
```

The `base` / `rover` environments only set the default role for a board that has none stored yet. Later the role is
changed with `role base` / `role rover` (USB, Bluetooth or the app).

### 2. Set the key and network

Without a key the base does not transmit and the rover does not accept anything. Use the same key on both boards:

```sh
python3 tools/tbeam_cmd.py --new-key secret.key              # random key, kept out of git
python3 tools/tbeam_cmd.py /dev/ttyUSB0 --key-file secret.key
python3 tools/tbeam_cmd.py /dev/ttyUSB1 --key-file secret.key
python3 tools/tbeam_cmd.py /dev/ttyUSB0 "net 7"              # optional, 0..255, default 1 (same on both)
python3 tools/tbeam_cmd.py /dev/ttyUSB0 link                 # prints net + key fingerprint
```

The key and network can also be set from the Android app.

### 3. Position the base

Place the base antenna with a clear view of the sky and either let it survey itself in (`survey 300`, ~2 m absolute
accuracy) or enter known coordinates (`setllh <lat> <lon> <h>`). The rover's absolute position is only as good as the
base position; the relative (base → rover) vector is RTK-accurate.

### 4. Run RTKLIB

**On a PC** (rover on USB):

```sh
python3 tools/tbeam_demux.py /dev/ttyUSB1 --log run1    # also records run1.ubx + run1.rtcm3
rtkrcv -o tools/rtkrcv_tbeam.conf
```

**On Android**: connect to the rover in the app; it opens the TCP ports automatically. In RTKGPS+ (or another RTKLIB
app) set input 1 = TCP client `localhost:5001`, format UBX, option `-TADJ=1`; input 2 = TCP client `localhost:5002`,
format RTCM3; positioning mode *Kinematic*, L1, GPS, AR *Fix and Hold*.

See [`rtklora/README.md`](rtklora/README.md) (in Bulgarian) for the full command reference and protocol details.

## Android app

### Download

Signed APKs of tagged versions are on the [**Releases**](https://github.com/Nanich87/rtk-lora/releases) page.
Every push to `main` also builds a debug APK with GitHub Actions — download it from the **Actions** tab (artifact
`rtklora-app`). Android 8.0 (API 26) or newer is required.

> Release APKs and CI debug builds are signed with different keys, so switching between them requires uninstalling the
> app first.

### Build locally

JDK 17 and the Android SDK (API 37) are needed:

```sh
cd rtklora-app
echo "sdk.dir=$HOME/Android/Sdk" > local.properties
./gradlew detekt lintDebug testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Code checks

CI fails on any finding from:

- **detekt** with the ktlint formatting rules — official Kotlin style (`} else {`), braces on every `if`, plus
  complexity and code-smell checks. Config: [`rtklora-app/config/detekt.yml`](rtklora-app/config/detekt.yml).
  `./gradlew detekt -PdetektAutoCorrect` fixes formatting automatically.
- **Android Lint** (`lintDebug`), warnings treated as errors.

## Releases

Pushing a version tag builds a signed release APK and publishes it as a GitHub Release
([`release.yml`](.github/workflows/release.yml)):

```sh
git tag v0.3.0
git push origin v0.3.0
```

The tag sets the app version (`v1.2.3` → versionName `1.2.3`, versionCode `10203`).
Signing uses these repository secrets (_Settings → Secrets and variables → Actions_):

| Secret | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | the keystore file, `base64 -w0 my.jks` |
| `ANDROID_KEYSTORE_PASSWORD` | keystore password |
| `ANDROID_KEY_ALIAS` | key alias |
| `ANDROID_KEY_PASSWORD` | key password |

## LoRa link

| Parameter | Value |
|---|---|
| Frequency | 433.5 MHz |
| Modulation | LoRa SF7, BW 500 kHz, CR 4/5, sync word 0x5A |
| Power | 10 dBm |
| Packet | `B8 · net · seq · GPS time · RTCM3 … · HMAC-SHA256[0..7]` |
| Airtime | ~55 ms per epoch (~10 satellites) → ~5 % at 1 Hz, hard limit 9.9 % |

Check your local regulations before transmitting; the defaults target the EU 433.05–434.04 MHz SRD sub-band (10 % duty cycle).

## Repository layout

```
rtklora/          ESP32 firmware (PlatformIO)
  src/            base, rover, RTCM3 encoder, GPS, LoRa, link auth, BLE, OLED
  tools/          tbeam_cmd.py, tbeam_demux.py, rtkrcv_tbeam.conf
  test/           host test: UBX log → RTCM3, checked against RTKLIB
rtklora-app/      Android app (Kotlin, Jetpack Compose)
docs/images/      app icon and screenshots
```

## License

[MIT](LICENSE)
