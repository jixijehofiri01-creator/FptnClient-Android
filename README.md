<div align="center">

# FPTN VPN

**Material 3 Android client for the open-source [FPTN](https://fptn.org/) protocol**

**English** &nbsp;·&nbsp; [Русский](README.ru.md)

[![Version](https://img.shields.io/badge/version-v0.1-00667D?style=flat-square)](https://github.com/jixijehofiri01-creator/FPTN-FLOW/releases/latest)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/jixijehofiri01-creator/FPTN-FLOW/releases/latest)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square)](LICENSE)

[**Download APK (Releases)**](https://github.com/jixijehofiri01-creator/FPTN-FLOW/releases/latest) &nbsp;&nbsp;|&nbsp;&nbsp; [**Get Token (@fptn_bot)**](https://t.me/fptn_bot) &nbsp;&nbsp;|&nbsp;&nbsp; [**User Guide**](docs/USER_GUIDE.md)

</div>

---

> [!NOTE]
> **Personal solo project.** FPTN VPN started as an app I built for myself and maintain solo - a deeply reworked Android client on top of the open-source FPTN protocol and its native BoringSSL core. If you find it useful, I would genuinely appreciate a ⭐ star, feedback, or bug reports in [Issues](https://github.com/jixijehofiri01-creator/FPTN-FLOW/issues).

---

## Upstream FPTN vs. FPTN VPN

FPTN VPN keeps 100% compatibility with official **[@fptn_bot](https://t.me/fptn_bot)** tokens, self-hosted `fptn` servers, and the unmodified C++ BoringSSL core (`libfptn_native_lib.so`), while extending the Android client layer:

| Area | Preserved from official FPTN | Added & reworked in FPTN VPN |
| :--- | :--- | :--- |
| **Core & Protocol** | Native `libfptn` BoringSSL core, MD5 pinning, SNI/Reality, TLS Obfuscation, Rolling/Dual/Triple tunnels | Automatic SNI scanner & rotator, dual-probe stall watchdog (DNS + ICMP) for `0 B/s` freezes, smarter error diagnostics |
| **Tokens & Security** | Official `fptnb:`, `fptn:`, `fptn://`, and JSON token support | Multi-token storage (official + private tokens with custom names), Android Keystore AES-256-GCM encryption at rest, cloud backup disabled |
| **Routing & DNS** | Bypass for protected Russian banking/gov apps & domestic networks | In-tunnel **Smart DNS** DoH proxy (17 built-in presets + unlimited custom DoH/DoT/IPv4), live Split-DNS, custom direct/VPN domain lists, per-app split tunneling |
| **Mobile Stability** | Reconnect on disconnect | Network presets (`Wi-Fi`, `4G/5G`, `DPI Maximum`, `Games & Calls`) with automatic Wi-Fi <-> cellular switching and manual parameter locks |
| **UI & Ergonomics** | Basic single-screen client | Rebuilt Material 3 Compose UI for phones & tablets (two-pane layout), live speed graph, customizable quick tiles, instant **EN / RU** switch, Quick Settings tile |
| **Power-User Tools** | Standard Android `VpnService` | Optional **Root Stealth** (`fptn0` via Magisk/KernelSU/APatch, isolated `iptables`, VPN chaining), GitHub Releases update checker, full & official-compatible backups, in-app logs |

> [!TIP]
> **About the visual effects:** volumetric 3D weather, animated country flags, liquid-glass connect waves, solar lighting, and haptics are an optional visual playground exploring Material 3 and Compose Canvas. Prefer a strict, calm interface? **Every effect can be turned off in *Settings -> Appearance*** (and approximate location `ACCESS_COARSE_LOCATION` is never requested unless you explicitly enable Auto-Location weather).

---

## Quick Start

1. Open **[GitHub Releases](https://github.com/jixijehofiri01-creator/FPTN-FLOW/releases/latest)** and install the APK for your device (for almost all modern Android phones & tablets, pick **`arm64-v8a`**).
2. Get a free access token from **[@fptn_bot](https://t.me/fptn_bot)** (or use your own FPTN server token).
3. Go to **Settings -> Tokens**, paste the token (`fptnb:`, `fptn:`, or JSON), return to **Home**, and pull the switch to connect.

<details>
<summary><strong>Which APK file should I download?</strong></summary>

| File | Best for |
| :--- | :--- |
| `FPTN-VPN-v0.1-arm64-v8a.apk` | **Recommended** - modern 64-bit Android smartphones & tablets |
| `FPTN-VPN-v0.1-armeabi-v7a.apk` | Older 32-bit ARM Android devices |
| `FPTN-VPN-v0.1-x86_64.apk` | Intel/AMD tablets, Chromebooks, and emulators |
| `FPTN-VPN-v0.1-universal.apk` | Universal build for any Android 7.0+ (includes all 3 ABIs) |
| `SHA256SUMS.txt` | SHA-256 verification hashes for all APKs |

</details>

---

## Documentation

| Guide | Audience | Contents |
| :--- | :--- | :--- |
| [User Guide (EN)](docs/USER_GUIDE.md) · [RU](docs/USER_GUIDE.ru.md) | Everyday users | Setup, DPI bypass tips, Smart DNS, browser `.ru` routing, FAQ |
| [Developer Guide & Architecture (EN)](docs/DEVELOPMENT.md) · [RU](docs/DEVELOPMENT.ru.md) | Developers | Module architecture, JNI core contract, TUN lifecycle, tests, and multi-ABI builds |
| [What Changed (EN / RU)](DIFFERENCES.md) | Everyone | Detailed breakdown of upstream foundation vs. fork additions |
| [Contributing (EN / RU)](CONTRIBUTING.md) | Contributors | Bug reports, pull requests, and verification checklist |

---

<details>
<summary><strong>Original FPTN credits, native binary verification & GPL-3.0 license</strong></summary>

FPTN VPN is built on top of the open-source **FPTN** protocol and prebuilt native library (`libfptn_native_lib.so`) from **[FPTN Project](https://github.com/fptn-project)**.

- Upstream project website: [fptn.org](https://fptn.org/)
- Upstream Android client: [fptn-project/FptnClient-Android](https://github.com/fptn-project/FptnClient-Android)
- Upstream C++ core source: [fptn-project/fptn](https://github.com/fptn-project/fptn)
- Native binary SHA-256 checksums: [app/src/main/jniLibs/SHA256SUMS.txt](app/src/main/jniLibs/SHA256SUMS.txt)

Licensed under **GNU General Public License v3.0 (GPL-3.0)** - see [LICENSE](LICENSE).

</details>
