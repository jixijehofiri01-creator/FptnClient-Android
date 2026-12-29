<p align="center">
  <a href="USER_GUIDE.ru.md">Русский</a> &nbsp;·&nbsp; <strong>English</strong> &nbsp;·&nbsp; <a href="../README.en.md">README</a> &nbsp;·&nbsp; <a href="DEVELOPMENT.md">Developer Guide</a>
</p>

# User Guide — FPTN VPN (Unofficial Fan Fork)

This guide covers APK installation, multi-token setup, DPI bypass, Multi-Server Split Tunneling, Smart DNS & GeoIP routing, AdAway ad blocking, VPN Hotspot, Captive Portal bypass, optional Root mode, and troubleshooting.

---

## 1. Choosing the Right APK & Installing

FPTN VPN bundles the native BoringSSL / `libfptn` core for three CPU architectures. On **[GitHub Releases](https://github.com/jixijehofiri01-creator/FptnClient-Android/releases/latest)**, choose the build matching your device:

| Build Variant | Target Devices | Notes |
| :--- | :--- | :--- |
| **`arm64-v8a`** *(recommended)* | Almost all Android phones & tablets from 2016 onward | Smallest APK size, native 64-bit speed |
| **`armeabi-v7a`** | Older 32-bit ARM Android devices | Use only if `arm64-v8a` fails to install |
| **`x86_64`** | x86_64 tablets, Chromebooks, and Android emulators | Native x86_64 build |
| **`universal`** | Any Android 7.0+ device if unsure of CPU ABI | Contains all three ABIs in one APK |

**Installation steps:**
1. Download the APK from GitHub Releases.
2. Open the file and allow *Install unknown apps* when prompted.
3. Launch **FPTN VPN** and accept the system VPN permission on first connection (and optionally Notifications to see connection status in the status bar).

---

## 2. Adding Access Tokens (Multi-Token Support)

FPTN VPN works with both official FPTN servers and self-hosted `fptn` / `fptn-admin` deployments:

- **Official tokens:** Request from [@fptn_bot](https://t.me/fptn_bot).
- **Supported formats:** `fptnb:` / `fptnb://` (Brotli-compressed), `fptn:` / `fptn://` (Base64), raw JSON, QR codes, and `fptn://` deep links opened directly from messengers.
- **Multiple profiles:** In **Settings → Tokens**, add several tokens with custom names, toggle each profile on/off independently, and sort the combined server list by lowest ping.

---

## 3. DPI / Censorship Bypass & Connection Stability

Open **Settings → Bypass & Protocol** and **Settings → Stability**:

- **Bypass Method:**
  - `SNI / Reality` *(recommended)* — mimics genuine TLS handshakes from Chrome, Firefox, Yandex Browser, or Safari (16 profiles mapped to native BoringSSL fingerprints).
  - `TLS Obfuscation` — disguises the connection as an ongoing TLS session.
- **Auto SNI Scanner:** Tap **Find Best SNI** to probe domains from the bundled `russia.sni` (997 domains) and `global.sni` (279 domains) lists directly against your chosen server via native `SniChecker`. Enable **Auto-rotate SNI on failure** for automatic recovery after `600` errors.
- **Sliding Tunnel (`Single` / `Double` / `Triple`):** Maintains backup channels so long-lived sessions survive aggressive mobile carrier filtering.
- **Connection Stall Monitor (`0 B/s`):** Detects stalled traffic using dual probes (UDP:53 DNS + ICMP) and performs a soft reconnect. Choose *Gentle* or *Balanced* on unstable LTE/5G networks.
- **Captive Portal Bypass:** Detects Wi-Fi login portals (hotels, cafes, airports) and lets you temporarily sign in without manually disconnecting everything.
- **Network Presets & Manual Overrides:** 4 built-in presets (*Mobile 4G/5G*, *Wi-Fi / Home*, *Max DPI*, *Gaming & Calls*) switch automatically on Wi-Fi ↔ cellular changes. Any manually locked setting stays protected from auto-preset changes.

---

## 4. Multi-Server Split Tunneling

Open **Settings → Routing & Apps → Multi-Server Routing**:

- Assign specific **domains**, **subdomains**, or **installed Android apps** to a dedicated secondary VPN server while all other traffic continues through your primary server (or directly).
- **Smart Ecosystem Expansion:** Entering a root domain (e.g. `google.com`, `discord.com`) can automatically include related CDN/sibling domains, while entering a specific subdomain strictly matches only that branch.
- **Per-Rule Exclusions:** Exclude a specific subdomain back to the main server or route it to a third server.

---

## 5. Smart DNS (DoH), GeoIP & Permanent RU Protection

### DNS Modes (**Settings → DNS**)
- **Auto FPTN:** Uses the internal FPTN server DNS (`172.20.0.1` / `/api/v1/dns`).
- **Smart DNS (DoH):** Encrypted in-tunnel DoH proxy (`TunnelDohResolver`) with **28 built-in resolvers** plus custom DoH endpoints and built-in latency benchmarking.
- **AdGuard DoH:** DNS-level ad and tracker filtering over DoH.
- **Manual IPv4:** Custom IPv4 DNS server inside the tunnel.

### GeoIP Regions & Permanent Russian Route Protection
To protect upstream FPTN servers from abuse and blocking, **Russian direct bypass protection is permanently active across all modes (including Root mode)**:
- **82 Russian CIDR ranges** (`SmartRfRouter`) and **507 official protected RU app rules** (+ 4 exceptions) always bypass the tunnel directly.
- **Telegram datacenter ranges** are always routed through the encrypted tunnel.
- You can optionally enable automatic GeoIP route updates for **Russia, China, Iran, and Vietnam**, plus custom direct/VPN domain rules.

### Important Chrome / Chromium Setting for `.ru` & Direct Domains
FPTN VPN uses **live in-tunnel Split-DNS** so direct domains resolve via your local ISP without IPv6 leaks.
- If **Chrome** (or another Chromium browser) uses a custom third-party **Secure DNS (DoH)** provider, browser DNS queries bypass system UDP:53 and Split-DNS cannot inspect them.
- **Fix:** In Chrome, set *Settings → Privacy and security → Use secure DNS* to **With your current service provider**, then reconnect VPN.

---

## 6. Built-in Ad & Tracker Blocker (AdAway)

Open **Settings → Ad Blocker (AdAway)**:

- **Rootless VPN Mode:** Filters ad and tracker domains inside the VPN tunnel's DNS pipeline (`AdAwayTunnelDnsFilter`) with zero extra VPN slots required.
- **Root Hosts Mode:** Writes unified hosts rules directly to `/system/etc/hosts` when Root access is available.
- Manage custom **Allowlist** and **Blocklist** entries, update filter lists, and monitor live blocked-query statistics.

---

## 7. VPN Hotspot & Wi-Fi Direct Repeater

Open **Settings → VPN Hotspot**:

- Share your active VPN tunnel with laptops, consoles, or other phones over **Wi-Fi Hotspot**, **USB / Ethernet / Bluetooth tethering**, or **Wi-Fi Direct Repeater** (no root needed for Wi-Fi Direct client mode where supported; full hotspot routing available with Root).
- Includes **TTL spoofing**, **Hotspot Kill Switch** (blocks tethering traffic if VPN drops), and a dedicated **Quick Settings tile** (`VpnHotspotTileService`).

---

## 8. Optional Root Mode (`fptn0`)

**Settings → Root Mode** appears automatically on rooted devices (Magisk, KernelSU, APatch):

- Opens a dedicated kernel TUN interface (`fptn0`, customizable name) without occupying Android's `VpnService` slot.
- Uses strictly isolated Netfilter chains (`FPTN_*`), routing `table 198`, priority `pref 12600`, and top fwmark byte `0x46000000/0xFF000000` — never touching system `netd`, `ip6tables`, or `rp_filter`.
- **VPN Chaining:** Run another standard `VpnService` app on top of FPTN Root mode without routing loops.
- **Clean Rollback:** Disconnecting or tapping **Reset Root Rules** removes all `FPTN_*` chains, `ip rule`, `table 198`, and `fptn0`.

---

## 9. Interface, Battery Tips & Backups

- **Language:** Instant *System* / *Russian* / *English* switching in **Settings → Appearance** without dropping the tunnel.
- **Visual Effects & Battery:** Visual effects unlock the full potential of Material 3, and every effect can be turned off individually in Appearance settings. To minimize battery drain, route only the apps you need via Split Tunneling and disable Android battery optimization for **FPTN VPN**.
- **Backups (`Settings → Backup`):** Export and restore all settings with **`BackupCodec` v17**, export in official FPTN compatible format, or copy raw tokens via Android SAF / clipboard.

---

## 10. Troubleshooting (FAQ)

- **Error `600` (TLS stream truncated):** Your ISP/DPI is blocking the current SNI or TLS profile. Run **Find Best SNI**, switch browser fingerprint, or try `TLS Obfuscation`.
- **Error `401` / `403` (Unauthorized):** Your token expired or was revoked. Get a fresh token from [@fptn_bot](https://t.me/fptn_bot) or your server administrator.
- **Error `609` (Port unreachable):** The server is temporarily unreachable on your network — switch servers or enable **Auto-fallback to backup server**.
- **Connected, but speed drops to `0 B/s` on cellular:** Enable **Connection Stall Monitor** (*Gentle* or *Balanced*), check **MTU** (`1360`–`1400`), and try **Double Sliding Tunnel**.
- **Diagnostics:** Copy sanitized logs from **Settings → Logs** (tokens and passwords are never included).
