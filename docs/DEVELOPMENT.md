<p align="center">
  <a href="DEVELOPMENT.ru.md">Русский</a> &nbsp;·&nbsp; <strong>English</strong> &nbsp;·&nbsp; <a href="../README.en.md">README</a> &nbsp;·&nbsp; <a href="USER_GUIDE.md">User Guide</a>
</p>

# Developer Guide — FPTN VPN (Unofficial Fan Fork)

This document covers module & package architecture, the native JNI bridge contract, VPN lifecycle & multi-server tunneling, Root mode safety invariants, instant RU/EN localization, build commands, and the automated test suite.

---

## 1. Module & Package Layout

All application source code lives in `:app` (`namespace = "com.example"`, `applicationId = "com.example"`, `versionName = "0.1"`, `versionCode = 18`):

```text
app/src/main/
├── jniLibs/
│   ├── arm64-v8a/libfptn_native_lib.so
│   ├── armeabi-v7a/libfptn_native_lib.so
│   └── x86_64/libfptn_native_lib.so
├── res/
│   ├── raw/
│   │   ├── russia.sni                  # 997 Russian SNI domains
│   │   └── global.sni                  # 282 global SNI domains
│   ├── values/
│   │   ├── strings.xml                 # Default English strings
│   │   ├── always_excluded_apps.xml    # 507 official protected RU app rules
│   │   └── app_exclusion_exceptions.xml# 4 official exclusion exceptions
│   └── values-ru/strings.xml           # Russian string resources
└── java/
    ├── org/fptn/vpn/services/          # IMMUTABLE JNI bridge to libfptn_native_lib.so
    │   ├── snichecker/SniChecker.java
    │   └── websocket/
    │       ├── FptnNativeLoader.java
    │       ├── NativeHttpsClientImpl.java
    │       ├── NativeResponse.java
    │       └── NativeWebSocketClientImpl.java
    └── com/example/
        ├── FptnApplication.kt          # Manual dependency graph (Room, DataStore, Repo, Haptics)
        ├── MainActivity.kt             # Edge-to-Edge, deep links (fptn:/fptnb:), locale wrapper
        ├── navigation/FptnNavGraph.kt  # Navigation Compose routes
        ├── core/
        │   ├── clipboard/              # ClipboardHelper
        │   ├── config/                 # FptnConstants (links, timeouts)
        │   ├── haptics/                # HapticEngine
        │   ├── logging/                # AppLogStore (in-memory ring buffer)
        │   ├── performance/            # DevicePerformanceProfile
        │   └── ui/
        │       ├── components/         # UnifiedUiPrimitives, SettingsComponents, DismissibleHintBanner, SmoothSettingsSlider, FadingEdge, AppIconCache
        │       ├── effects/            # WaterWaveModifier (AGSL), CrackedGlassEffects
        │       ├── flags/              # CountryFlagCanvas, FlagMatrixTransitionCanvas, PirateFlagRenderer
        │       ├── localization/       # AppLocalization (LocalIsRussian, tr(), localized* extensions)
        │       └── theme/              # Color, Theme, Type, ExpressiveMotion (Material 3)
        ├── domain/                     # Pure Kotlin logic (tested on JVM without emulator)
        │   ├── adaway/                 # AdAwayDomainClassifier, hosts/filter models
        │   ├── atmosphere/             # SolarAtmosphereEngine
        │   ├── dns/                    # DnsEndpointParser
        │   ├── model/                  # VpnSettings (28 DoH presets), TokenModels, ServerRoutingModels, RoutingAndDnsModels, NetworkPresetModels, AppearanceModels
        │   ├── root/                   # SafeRootRulePlanner
        │   ├── routing/                # MultiServerRoutingEngine, DomainEcosystemRegistry, SmartRfRouter (82 RU CIDR), ProtectedRuApps (507 rules + 4 exceptions)
        │   ├── token/                  # FptnTokenParser
        │   └── vpn/                    # StallWatchdogEvaluator, VpnErrorClassifier
        ├── data/
        │   ├── local/                  # FptnDatabase (Room), TokenDao, TokenEntities, TokenSecretCipher (Keystore AES-256-GCM), SettingsDataStore
        │   ├── remote/                 # WeatherRepository, CoatOfArmsRepository (59 crests), GeoIpAutoUpdater
        │   └── repository/             # FptnRepository, BackupCodec (v17), SponsorsFetcher
        ├── vpn/
        │   ├── adaway/                 # AdAwayTunnelDnsFilter, RootAdAwayManager
        │   ├── dns/                    # TunnelDohResolver (DoH proxy + live Split-DNS)
        │   ├── hotspot/                # VpnHotspotManager, VpnHotspotModels, VpnHotspotRoutingPlanner, VpnHotspotTileService
        │   ├── root/                   # RootShellManager, RootStealthTunOpener, RootTunFdHelper, AdaptiveRootBoostController
        │   ├── service/                # FptnVpnService, VpnTunConfigurator, VpnPhysicalNetworkHelper, VpnNotificationManager, PowerLockCoordinator, FptnTileService, VpnStateHolder
        │   ├── sni/                    # SniAutoScanner
        │   └── tunnel/                 # FptnProtocolClient, MultiServerTunnelManager, TunPacketLoop
        └── feature/                    # Jetpack Compose feature screens (home, settings, tokens, routing, dns, adaway, hotspot, bypass, presets, root, backup, appearance, logs, onboarding, share, help, shared)
```

**Dependency direction:** `feature` → `domain` / `data` / `vpn` → `org.fptn.vpn.services`. The `domain` layer is Android-UI free so routing, DNS, token, backup, and Root safety logic run fast in JVM tests.

---

## 2. Native JNI Bridge Contract

The pre-built `libfptn_native_lib.so` (compiled from upstream `libfptn` + BoringSSL) binds JNI symbols strictly to package names, class names, and `native` method signatures:

- `org.fptn.vpn.services.websocket.FptnNativeLoader` — safe single load of `fptn_native_lib`.
- `org.fptn.vpn.services.websocket.NativeHttpsClientImpl` — BoringSSL HTTPS client for `/api/v1/login` and `/api/v1/dns` with MD5 certificate pinning and DPI bypass strategy.
- `org.fptn.vpn.services.websocket.NativeWebSocketClientImpl` — manages native handles under `ReentrantReadWriteLock` and dispatches failure callbacks on a daemon executor to prevent native-thread deadlocks.
- `org.fptn.vpn.services.snichecker.SniChecker` — native SNI candidate checker directly against the target server.

> **Never rename, move, or obfuscate `org.fptn.vpn.services.*`.**

---

## 3. VPN Lifecycle, Multi-Server Tunneling & Watchdog

- **`FptnVpnService`** (`foregroundServiceType="specialUse"`, `PROPERTY_SPECIAL_USE_FGS_SUBTYPE="vpn_tunnel"`):
  - `onStartCommand` returns `START_NOT_STICKY` and calls `stopSelf(startId)` on null/unknown intents when no tunnel is active.
  - Exposes live state and speed telemetry via `VpnStateHolder` (`StateFlow`), observed by `FptnViewModel` and `FptnTileService`.
  - Guarantees TUN descriptor cleanup, native handle teardown, and idempotent Root/Hotspot rollback on stop or error.
- **`TunPacketLoop`, `MultiServerTunnelManager`, `TunnelDohResolver`, and `AdAwayTunnelDnsFilter`:**
  - Processes IPv4/IPv6 TUN packets, applies AdAway DNS filtering (when enabled in VPN mode), performs live Split-DNS for direct domains, routes rule-matched domains/apps through dedicated secondary tunnels (`MultiServerTunnelManager`), and resolves encrypted DoH queries inside the tunnel.
  - **`StallWatchdogEvaluator`** detects silent `0 B/s` freezes via dual probes (UDP:53 DNS + ICMP) and triggers soft reconnection.

---

## 4. Root Mode & Netfilter Safety (`SafeRootRulePlanner`)

Root mode opens a kernel TUN (`fptn0`, validated by `SafeRootRulePlanner.sanitizeTunName`) via `libsu` without claiming Android's `VpnService` slot. Key safety invariants enforced and tested in `SecurityAndConcurrencyAuditTest`:

1. **Isolated chains only:** `FPTN_OUTPUT`, `FPTN_PREROUTING`, `FPTN_POSTROUTING`, `FPTN_MSS`, and `FPTN_DNS_NAT`.
2. **Forbidden command filter (`validateSafety()`):** rejects any command touching `rp_filter`, `ip6tables`, `oem_out`, `bw_`, `st_`, `netd`, or `wlan+`.
3. **Top fwmark byte only (`0x46000000/0xFF000000`):** preserves Android's lower 24 fwmark bits (`netId`, `explicitlySelected`, `protectedFromVpn`, permissions).
4. **Routing table & priority:** `table 198` at `pref 12600` (after AOSP `12000`/`12500`, before default network rules).
5. **Mandatory exclusions:** `appUid`, `AID_ROOT` (`0`), `AID_NETWORK_STACK` (`1073`), VPN server IP, loopback, and RFC1918 subnets.
6. **VPN chaining:** FPTN sockets carry `0x20000/0x20000` (`protectedFromVpn`) so another `VpnService` app can run cleanly on top.
7. **Serialized mutations:** `RootShellManager` guards Netfilter updates with `ReentrantLock` outside suspend boundaries.

---

## 5. Instant Bilingual Localization (RU / EN)

Three modes (`AppLanguage.SYSTEM`, `AppLanguage.RU`, `AppLanguage.EN`) are stored in `SettingsDataStore` and applied live without recreating `MainActivity`:

- XML resources: `res/values/strings.xml` (EN) and `res/values-ru/strings.xml` (RU).
- `CompositionLocal` helpers in `AppLocalization.kt`: use `tr(ru, en)` inside composables, or capture `val isRu = LocalIsRussian.current` and call `tr(isRu, ru, en)` inside click lambdas/callbacks.

---

## 6. Build, Dependencies & Automated Tests

### Toolchain & Library Versions (`gradle/libs.versions.toml`)
- AGP `9.1.1` · Kotlin `2.4.21` · KSP `2.3.6` · Compose BOM `2024.09.00`
- Room `2.7.0` · DataStore `1.1.7` · Navigation Compose `2.8.9`
- OkHttp `4.12.0` · Brotli `0.1.2` · ZXing `3.5.3` · libsu `6.0.0` · JNA `5.17.0`
- Robolectric `4.16.1` · Coroutines Test `1.10.2`

### Commands

```bash
# Build Debug APK (all ABIs: arm64-v8a, armeabi-v7a, x86_64)
./gradlew :app:assembleDebug

# Fast single-ABI Debug APK
./gradlew :app:assembleDebug -PtargetAbi=arm64-v8a

# Run all 12 JVM & Robolectric test suites
./gradlew :app:testDebugUnitTest
```

### Automated Test Suites (`app/src/test/java/com/example/`)
1. `FptnDomainUnitTest.kt` — token parsing, DNS validation, Smart RU routing, Split-DNS packets, network presets, BackupCodec v17, WMO weather mapping, and Stall Watchdog.
2. `SecurityAndConcurrencyAuditTest.kt` — `SafeRootRulePlanner` invariants, forbidden Netfilter commands, UID exclusions, and concurrency safety.
3. `domain/routing/MultiServerRoutingEngineTest.kt` — multi-server domain/subdomain/ecosystem routing, exclusions, and app pinning.
4. `AdAwayAndStabilityTest.kt` — AdAway domain classifier, DNS filter behavior, and stability checks.
5. `AdAwayAndLiveUpdatesRobolectricTest.kt` — Robolectric tests for AdAway integration and live UI/notification updates.
6. `FptnUiInteractionRobolectricTest.kt` — Compose UI interaction flows under Robolectric.
7. `CorePolishAndPolicyTest.kt` — core polish, defaults, and policy compliance checks.
8. `NewFeaturesVerificationTest.kt` — Hotspot routing planner, Captive Portal, GeoIP updates, and feature verification.
9. `ParityAndReliabilityVerificationTest.kt` — feature parity and reliability regressions.
10. `PerformanceAndStabilityStressTest.kt` — high-throughput routing & packet-loop stress benchmarks.
11. `QaAuditVerificationTest.kt` — regression tests for audited edge cases.
12. `ExampleRobolectricTest.kt` — Robolectric application resource smoke test.

---

## 7. Multi-ABI & Signed Release Packaging

Pass signing credentials exclusively via environment variables (never commit `.jks` or `.keystore` files):

```bash
export KEYSTORE_PATH=/path/to/your-release-key.jks
export STORE_PASSWORD="your-keystore-password"
export KEY_PASSWORD="your-key-password"

for ABI in arm64-v8a armeabi-v7a x86_64; do
  ./gradlew :app:assembleRelease -PtargetAbi=$ABI
  cp app/build/outputs/apk/release/app-release.apk "FPTN-VPN-v0.1-${ABI}.apk"
done

./gradlew :app:assembleRelease
cp app/build/outputs/apk/release/app-release.apk FPTN-VPN-v0.1-universal.apk
```

Pushing a version tag (e.g., `git tag v0.1 && git push origin v0.1`) automatically triggers `.github/workflows/release.yml` to run all tests, build all four APKs + `SHA256SUMS.txt`, and publish a GitHub Release.
