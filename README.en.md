<p align="center">
  <a href="README.md">Русский</a> &nbsp;·&nbsp; <strong>English</strong> &nbsp;·&nbsp; <a href="DIFFERENCES.md">Differences vs Official</a> &nbsp;·&nbsp; <a href="docs/USER_GUIDE.md">User Guide</a> &nbsp;·&nbsp; <a href="docs/DEVELOPMENT.md">Developer Guide</a> &nbsp;·&nbsp; <a href="SECURITY.md">Security</a>
</p>

<h1 align="center">FPTN VPN for Android (Community Fan Fork)</h1>

<p align="center">
  <strong>A personal fan-made fork of the <a href="https://github.com/fptn-project/FptnClient-Android">FPTN</a> Android client, originally built for everyday personal use.</strong><br/>
  100% compatible with official FPTN servers and tokens while significantly expanding the client experience.
</p>

<p align="center">
  <a href="https://github.com/jixijehofiri01-creator/FptnClient-Android/releases/latest"><img src="https://img.shields.io/github/v/release/jixijehofiri01-creator/FptnClient-Android?label=Release&color=1a73e8" alt="Latest Release" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-blue" alt="GPL-3.0 License" /></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024%E2%80%9336)-3DDC84" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose%20M3-7F52FF" alt="Kotlin Jetpack Compose" />
  <img src="https://img.shields.io/badge/Telemetry-Zero-brightgreen" alt="Zero Telemetry" />
</p>

> **About this fork:** This project started as a personal client built on top of the open-source **[FPTN](https://fptn.org)** project ([`fptn-project/FptnClient-Android`](https://github.com/fptn-project/FptnClient-Android)). It runs the exact same native `libfptn` + BoringSSL core, while rebuilding and expanding the Android app in Jetpack Compose. If you find it useful, a star on GitHub is always appreciated!

---

## Key Features

### Full Compatibility & Multi-Token Support
- **Works with official & self-hosted FPTN:** Supports tokens from [@fptn_bot](https://t.me/fptn_bot) and self-hosted `fptn` / `fptn-admin` servers (`fptnb:`, `fptn:`, JSON, QR codes, and direct deep links).
- **Multiple tokens at once:** Add several profiles with custom labels, toggle each independently, and pick the fastest server by live ping.

### Censorship Bypass & Connection Reliability
- **Flexible DPI bypass:** `SNI / Reality` with 16 browser TLS fingerprint profiles plus `TLS Obfuscation`.
- **Auto SNI scanner & rotation:** Built-in scanner tests domains from bundled lists (`russia.sni` and `global.sni`) directly against your server and automatically rotates SNI on `600` errors.
- **Built for unstable mobile networks:**
  - sliding tunnel (Single / Double / Triple) to keep long sessions alive;
  - automatic recovery when traffic freezes at `0 B/s`;
  - automatic failover to a backup server;
  - Captive Portal helper for hotel/cafe/airport Wi-Fi login pages;
  - 4 smart network presets (*Mobile 4G/5G*, *Wi-Fi*, *Max DPI*, *Gaming & Calls*) with auto-switching on Wi-Fi ↔ cellular changes and manual override protection;
  - configurable MTU and Kill Switch.

### Routing, Smart DNS & Ad Blocking
- **Multi-server split tunneling:** Route specific websites, subdomains, service ecosystems, or Android apps through a dedicated secondary VPN server while all other traffic stays on your primary server or goes direct.
- **Smart DNS & local route protection:** 28 built-in DoH resolvers, custom DoH/IPv4 DNS with latency testing, in-tunnel Split-DNS, auto-updating GeoIP lists (RU, CN, IR, VN), and permanent protection for local Russian routes and apps to keep upstream FPTN servers safe.
- **Built-in AdAway ad blocker:** Blocks ads and trackers **without Root** (directly inside the VPN tunnel) or **with Root** (via `/system/etc/hosts`), complete with a live DNS query log, block counter, and custom allow/block lists.

### VPN Hotspot & Optional Root Mode
- **VPN Hotspot & Wi-Fi Repeater:** Share your active VPN connection to laptops, consoles, or other phones over Wi-Fi, USB, Bluetooth, Ethernet, or Wi-Fi Direct Repeater — with TTL locking, Hotspot Kill Switch, and a Quick Settings tile.
- **Optional Root mode** *(Magisk / KernelSU / APatch)*: Opens a dedicated `fptn0` tunnel interface without occupying Android's standard VPN slot (allowing a second VPN alongside it), yields thread priority dynamically on thermal spikes, and uses only isolated rules with clean automatic teardown.

### Clean Material 3 Experience
- **100% Jetpack Compose Material 3:** Unified cards, buttons, and dialogs, tuned for smooth scrolling and low battery usage. Visual effects are designed to unlock the full potential of Material 3, and **every effect can be turned off** in Appearance settings.
- **Original FPTN Settings mode:** Prefer the classic minimal menu? Flip one switch to show only the original FPTN settings layout.
- **Built-in search & guide:** Instant settings search and an in-app help guide.
- **Notifications & Quick Settings:** Customizable notifications (including compact mode and live speed) plus Quick Settings tiles.
- **Updates & backups:** In-app GitHub Releases update checker, instant RU/EN language switching without dropping VPN, and passphrase-encrypted backup & restore (AES-256-GCM + PBKDF2) plus official FPTN compatible export.
- **Privacy first:** Tokens and Hotspot credentials are encrypted on-device with Android Keystore (AES-256-GCM), and unencrypted backups strip secrets automatically. Zero telemetry, zero analytics, zero embedded API keys.

> See **[DIFFERENCES.md](DIFFERENCES.md)** for a complete side-by-side comparison with the official client.

---

## Download & Install

Pre-built APKs are published automatically via GitHub Actions on **[GitHub Releases](https://github.com/jixijehofiri01-creator/FptnClient-Android/releases/latest)**:

| File | Target Devices |
| :--- | :--- |
| **`arm64-v8a`** *(recommended)* | Most modern 64-bit Android phones & tablets |
| **`armeabi-v7a`** | Older 32-bit ARM Android devices |
| **`x86_64`** | Intel/AMD tablets, Chromebooks & emulators |
| **`universal`** | Any Android 7.0+ device (all architectures) |

1. Download the matching APK from the latest release and install it.
2. Get a token from [@fptn_bot](https://t.me/fptn_bot) (or your own FPTN server) and import it in the app.
3. Pick a server (or keep Auto) and tap **Connect**.

> See the **[User Guide](docs/USER_GUIDE.md)** for detailed instructions on Chrome DNS, AdAway, VPN Hotspot, Root mode, and troubleshooting.

---

## Build from Source

Requires **JDK 21** and **Android SDK** (API 36).

```bash
git clone https://github.com/jixijehofiri01-creator/FptnClient-Android.git
cd FptnClient-Android

# Build Debug APK
./gradlew :app:assembleDebug

# Fast single-ABI build
./gradlew :app:assembleDebug -PtargetAbi=arm64-v8a

# Run all automated tests
./gradlew :app:testDebugUnitTest
```

See the **[Developer Guide](docs/DEVELOPMENT.md)** for architecture details and signed release builds.

---

## Credits & License

- Original project & native core: **[FPTN](https://fptn.org)** · [fptn-project/FptnClient-Android](https://github.com/fptn-project/FptnClient-Android) · [fptn-project/FPTN](https://github.com/fptn-project/FPTN)
- Feature inspiration: [Mygod/VPNHotspot](https://github.com/Mygod/VPNHotspot) (VPN tethering) & [AdAway/AdAway](https://github.com/AdAway/AdAway) (ad blocking)
- License: **[GNU General Public License v3.0](LICENSE)** (matching upstream FPTN)
