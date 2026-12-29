<p align="center">
  <a href="README.md">Русский</a> &nbsp;·&nbsp; <strong>English</strong> &nbsp;·&nbsp; <a href="DIFFERENCES.md">Differences</a> &nbsp;·&nbsp; <a href="docs/USER_GUIDE.md">User Guide</a> &nbsp;·&nbsp; <a href="docs/DEVELOPMENT.md">Development</a> &nbsp;·&nbsp; <a href="SECURITY.md">Security</a>
</p>

# FPTN VPN for Android

An unofficial fork of the [FPTN](https://github.com/fptn-project/FptnClient-Android) Android client, originally created for personal use. It runs on the upstream `libfptn` + BoringSSL native core and remains compatible with official FPTN servers and tokens. If you find this project useful, a star on GitHub is appreciated.

[![Release](https://img.shields.io/github/v/release/jixijehofiri01-creator/FptnClient-Android?label=Release&color=1a73e8)](https://github.com/jixijehofiri01-creator/FptnClient-Android/releases/latest)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue)](LICENSE)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B%20(API%2024%E2%80%9336)-3DDC84)

## Differences from the Official FPTN Client

The client is rewritten in Kotlin and Jetpack Compose (Material 3) and extends the official client while preserving full protocol compatibility:

- **Native core & compatibility:** Uses the upstream `libfptn_native_lib.so` binary (`arm64-v8a`, `armeabi-v7a`, `x86_64`) without changing the JNI contract. Compatible with official [@fptn_bot](https://t.me/fptn_bot) tokens and self-hosted `fptn` / `fptn-admin` servers.
- **Multi-token & server management:** Store multiple subscriptions (`fptnb:`, `fptn:`, JSON, QR codes, `fptn://` deep links), rename or toggle profiles individually, sort and auto-select servers by measured latency, and encrypt tokens locally via Android Keystore (AES-256-GCM).
- **DPI bypass & SNI selection:** 16 browser TLS/Reality profiles, `TLS Obfuscation` mode, built-in SNI scanner using `russia.sni` (997 domains) and `global.sni` (279 domains) via native `SniChecker`, and automatic SNI rotation on `600` errors.
- **Connection stability:** Sliding tunnel (1, 2, or 3 channels), connection stall monitor (`0 B/s`) with soft reconnection, automatic fallback to backup servers, public Wi-Fi Captive Portal bypass, 4 network presets (*Wi-Fi*, *4G/5G*, *Max DPI*, *Gaming*) with auto-switching and manual override protection, configurable MTU, and Kill Switch.
- **Multi-server routing:** Use multiple servers simultaneously by assigning domains, subdomains, related service domains, and installed apps to dedicated secondary servers, with per-rule exclusions and custom DNS overrides.
- **DNS, GeoIP & local route protection:** 28 built-in DoH resolvers, custom DoH/IPv4 DNS with latency benchmarking, in-tunnel Split-DNS, automatic regional GeoIP updates (Russia, China, Iran, Vietnam), permanent bypass for 82 Russian CIDR ranges and 507 Russian app rules, and forced VPN routing for Telegram datacenter ranges.
- **Ad blocking (AdAway):** Filter ads and trackers without Root (in-tunnel DNS filtering) or with Root (`/system/etc/hosts`), including filter sources, live DNS log, blocked counter, allowlist, and blocklist.
- **VPN sharing (Hotspot):** Share the active VPN over Wi-Fi Hotspot, USB, Bluetooth, Ethernet, or Wi-Fi Direct repeater, with TTL spoofing, Hotspot Kill Switch, and a Quick Settings tile.
- **Optional Root mode:** Dedicated kernel TUN interface `fptn0` (Magisk, KernelSU, APatch) without occupying Android's `VpnService` slot, parallel chaining with a second VPN, isolated Netfilter rules (`FPTN_*`, `table 198`), and automatic rollback on disconnect.
- **Interface & utilities:** Jetpack Compose Material 3, unified components, AMOLED theme, Dynamic Color, tablet layouts, individually toggleable visual effects, settings search, "Original FPTN Settings Only" mode, built-in help, instant RU/EN language switching without dropping VPN, configurable notification modes, Quick Settings tiles, Backup v17 (full, official FPTN compatible, raw tokens), GitHub Releases update checker, and local diagnostic logs with no telemetry.

See [DIFFERENCES.md](DIFFERENCES.md) for the full side-by-side table.

## Installation

Pre-built APKs are built via GitHub Actions and published on [GitHub Releases](https://github.com/jixijehofiri01-creator/FptnClient-Android/releases/latest):

| Architecture | Target Devices |
| :--- | :--- |
| `arm64-v8a` | Most modern Android phones and tablets (recommended) |
| `armeabi-v7a` | Older 32-bit ARM Android devices |
| `x86_64` | x86_64 tablets, Chromebooks, and emulators |
| `universal` | Universal build for Android 7.0+ |

1. Download the matching APK from the latest release and install it.
2. Obtain a token from [@fptn_bot](https://t.me/fptn_bot) or your own FPTN server.
3. Choose a server (or keep auto-selection) and tap **Connect**.

Detailed instructions are available in the [User Guide](docs/USER_GUIDE.md).

## Native Library Verification (SHA-256)

The `libfptn_native_lib.so` binaries in `app/src/main/jniLibs/` are taken unchanged from official FPTN releases. Reference checksums:

| ABI | SHA-256 |
| :--- | :--- |
| `arm64-v8a` | `493c95e96bfd12f8e6b0301aa6bd953b46c29ed0cf75589900d3f8809eb20af2` |
| `armeabi-v7a` | `9b4915a28fcb4bc21dc83c14ba6c11535c69bfdb11f86f5a1949b31cfc5579b1` |
| `x86_64` | `d7611d290ee38e7bebb40fd62b648439cdf47a16f8544911e8ff3b9c8a723cee` |

## Building from Source

Requires JDK 21 and Android SDK (API 36).

```bash
git clone https://github.com/jixijehofiri01-creator/FptnClient-Android.git
cd FptnClient-Android

./gradlew :app:assembleDebug
./gradlew :app:assembleDebug -PtargetAbi=arm64-v8a
./gradlew :app:testDebugUnitTest
```

Project architecture and release signing setup are documented in the [Developer Guide](docs/DEVELOPMENT.md).

## Credits & License

- Upstream project & native core: [FPTN](https://fptn.org) · [fptn-project/FptnClient-Android](https://github.com/fptn-project/FptnClient-Android) · [fptn-project/FPTN](https://github.com/fptn-project/FPTN)
- Architectural references for built-in modules: [Mygod/VPNHotspot](https://github.com/Mygod/VPNHotspot), [AdAway/AdAway](https://github.com/AdAway/AdAway)
- License: [GNU General Public License v3.0](LICENSE)
