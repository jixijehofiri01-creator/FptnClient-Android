<p align="center">
  <strong>Русский</strong> &nbsp;·&nbsp; <a href="DEVELOPMENT.md">English</a> &nbsp;·&nbsp; <a href="../README.md">README</a> &nbsp;·&nbsp; <a href="USER_GUIDE.ru.md">Руководство пользователя</a>
</p>

# Руководство разработчика — FPTN VPN (фанатский форк)

Документ описывает структуру пакетов проекта, контракт нативного JNI-моста, жизненный цикл VPN и мульти-серверного туннелирования, инварианты безопасности Root-режима, систему мгновенной локализации RU/EN, команды сборки и набор автотестов.

---

## 1. Структура модулей и пакетов

Весь код приложения расположен в модуле `:app` (`namespace = "com.example"`, `applicationId = "com.example"`, `versionName = "0.1"`, `versionCode = 18`):

```text
app/src/main/
├── jniLibs/
│   ├── arm64-v8a/libfptn_native_lib.so
│   ├── armeabi-v7a/libfptn_native_lib.so
│   └── x86_64/libfptn_native_lib.so
├── res/
│   ├── raw/
│   │   ├── russia.sni                  # 997 российских SNI-доменов
│   │   └── global.sni                  # 282 глобальных SNI-домена
│   ├── values/
│   │   ├── strings.xml                 # Английские строки по умолчанию
│   │   ├── always_excluded_apps.xml    # 507 официальных правил защищённых РФ-приложений
│   │   └── app_exclusion_exceptions.xml# 4 официальных исключения
│   └── values-ru/strings.xml           # Русские строковые ресурсы
└── java/
    ├── org/fptn/vpn/services/          # НЕИЗМЕНЯЕМЫЙ JNI-мост к libfptn_native_lib.so
    │   ├── snichecker/SniChecker.java
    │   └── websocket/
    │       ├── FptnNativeLoader.java
    │       ├── NativeHttpsClientImpl.java
    │       ├── NativeResponse.java
    │       └── NativeWebSocketClientImpl.java
    └── com/example/
        ├── FptnApplication.kt          # Ручная сборка графа зависимостей (Room, DataStore, Repo, Haptics)
        ├── MainActivity.kt             # Edge-to-Edge, deep-link (fptn:/fptnb:), обёртка локали
        ├── navigation/FptnNavGraph.kt  # Маршруты Navigation Compose
        ├── core/
        │   ├── clipboard/              # ClipboardHelper
        │   ├── config/                 # FptnConstants (ссылки, таймауты)
        │   ├── haptics/                # HapticEngine
        │   ├── logging/                # AppLogStore (кольцевой буфер логов в памяти)
        │   ├── performance/            # DevicePerformanceProfile
        │   └── ui/
        │       ├── components/         # UnifiedUiPrimitives, SettingsComponents, DismissibleHintBanner, SmoothSettingsSlider, FadingEdge, AppIconCache
        │       ├── effects/            # WaterWaveModifier (AGSL), CrackedGlassEffects
        │       ├── flags/              # CountryFlagCanvas, FlagMatrixTransitionCanvas, PirateFlagRenderer
        │       ├── localization/       # AppLocalization (LocalIsRussian, tr(), расширения localized*)
        │       └── theme/              # Color, Theme, Type, ExpressiveMotion (Material 3)
        ├── domain/                     # Чистая Kotlin-логика (проверяется JVM-тестами без эмулятора)
        │   ├── adaway/                 # AdAwayDomainClassifier, модели фильтров
        │   ├── atmosphere/             # SolarAtmosphereEngine
        │   ├── dns/                    # DnsEndpointParser
        │   ├── model/                  # VpnSettings (28 DoH пресетов), TokenModels, ServerRoutingModels, RoutingAndDnsModels, NetworkPresetModels, AppearanceModels
        │   ├── root/                   # SafeRootRulePlanner
        │   ├── routing/                # MultiServerRoutingEngine, DomainEcosystemRegistry, SmartRfRouter (82 РФ CIDR), ProtectedRuApps (507 правил + 4 исключения)
        │   ├── token/                  # FptnTokenParser
        │   └── vpn/                    # StallWatchdogEvaluator, VpnErrorClassifier
        ├── data/
        │   ├── local/                  # FptnDatabase (Room), TokenDao, TokenEntities, TokenSecretCipher (Keystore AES-256-GCM), SettingsDataStore
        │   ├── remote/                 # WeatherRepository, CoatOfArmsRepository (59 гербов), GeoIpAutoUpdater
        │   └── repository/             # FptnRepository, BackupCodec (v17), SponsorsFetcher
        ├── vpn/
        │   ├── adaway/                 # AdAwayTunnelDnsFilter, RootAdAwayManager
        │   ├── dns/                    # TunnelDohResolver (DoH-прокси + живой Split-DNS)
        │   ├── hotspot/                # VpnHotspotManager, VpnHotspotModels, VpnHotspotRoutingPlanner, VpnHotspotTileService
        │   ├── root/                   # RootShellManager, RootStealthTunOpener, RootTunFdHelper, AdaptiveRootBoostController
        │   ├── service/                # FptnVpnService, VpnTunConfigurator, VpnPhysicalNetworkHelper, VpnNotificationManager, PowerLockCoordinator, FptnTileService, VpnStateHolder
        │   ├── sni/                    # SniAutoScanner
        │   └── tunnel/                 # FptnProtocolClient, MultiServerTunnelManager, TunPacketLoop
        └── feature/                    # Экраны Jetpack Compose (home, settings, tokens, routing, dns, adaway, hotspot, bypass, presets, root, backup, appearance, logs, onboarding, share, help, shared)
```

**Направление зависимостей:** `feature` → `domain` / `data` / `vpn` → `org.fptn.vpn.services`. Слой `domain` не зависит от Android UI, поэтому логика маршрутизации, DNS, токенов, бэкапов и Root-инвариантов быстро проверяется JVM-тестами.

---

## 2. Контракт нативного JNI-моста

Предсобранная библиотека `libfptn_native_lib.so` (собрана из оригинального C++ ядра `libfptn` + BoringSSL) экспортирует JNI-символы, жёстко привязанные к именам пакетов, классов и сигнатурам `native`-методов:

- `org.fptn.vpn.services.websocket.FptnNativeLoader` — однократная безопасная загрузка `fptn_native_lib`.
- `org.fptn.vpn.services.websocket.NativeHttpsClientImpl` — нативный HTTPS-клиент на BoringSSL для `/api/v1/login` и `/api/v1/dns` с проверкой MD5-отпечатка сертификата.
- `org.fptn.vpn.services.websocket.NativeWebSocketClientImpl` — управляет нативным дескриптором под `ReentrantReadWriteLock` и выносит колбэки ошибок на отдельный daemon-executor во избежание дедлоков.
- `org.fptn.vpn.services.snichecker.SniChecker` — нативная проверка кандидатов SNI напрямую против выбранного сервера.

> **Запрещено перемещать, переименовывать или обфусцировать пакет `org.fptn.vpn.services.*`.**

---

## 3. Жизненный цикл VPN, мульти-сервер и контроль зависаний

- **`FptnVpnService`** (`foregroundServiceType="specialUse"`, `PROPERTY_SPECIAL_USE_FGS_SUBTYPE="vpn_tunnel"`):
  - `onStartCommand` возвращает `START_NOT_STICKY` и вызывает `stopSelf(startId)` при пустом или неизвестном Intent без активного туннеля.
  - Публикует состояние подключения и телеметрию скорости через `VpnStateHolder` (`StateFlow`), на который подписаны `FptnViewModel` и `FptnTileService`.
  - При остановке или сбое гарантированно закрывает TUN-дескриптор, освобождает нативные ресурсы и выполняет идемпотентный откат Root/Hotspot правил.
- **`TunPacketLoop`, `MultiServerTunnelManager`, `TunnelDohResolver` и `AdAwayTunnelDnsFilter`:**
  - Обрабатывают пакеты IPv4/IPv6 из TUN, фильтруют рекламные домены AdAway (в VPN-режиме), выполняют живой Split-DNS для прямых доменов, направляют домены и приложения по правилам через дополнительные серверы (`MultiServerTunnelManager`) и проксируют шифрованные DoH-запросы внутри туннеля.
  - **`StallWatchdogEvaluator`** отслеживает зависания `0 Б/с` двойными пробами (UDP:53 DNS + ICMP) и инициирует мягкое переподключение.

---

## 4. Root-режим и безопасность Netfilter (`SafeRootRulePlanner`)

Root-режим открывает ядерный интерфейс TUN (`fptn0`, валидируется `SafeRootRulePlanner.sanitizeTunName`) через `libsu` без занятия системного слота `VpnService`. Ключевые инварианты (проверяются в `SecurityAndConcurrencyAuditTest`):

1. **Только изолированные цепочки:** `FPTN_OUTPUT`, `FPTN_PREROUTING`, `FPTN_POSTROUTING`, `FPTN_MSS` и `FPTN_DNS_NAT`.
2. **Фильтр запрещённых команд (`validateSafety()`):** блокирует любые правила, затрагивающие `rp_filter`, `ip6tables`, `oem_out`, `bw_`, `st_`, `netd` и `wlan+`.
3. **Только старший байт метки (`0x46000000/0xFF000000`):** сохраняет младшие 24 бита AOSP fwmark (`netId`, `explicitlySelected`, `protectedFromVpn`, разрешения).
4. **Таблица маршрутизации и приоритет:** `table 198` с приоритетом `pref 12600` (после системных `12000`/`12500`, до правил сети по умолчанию).
5. **Обязательные исключения:** `appUid`, `AID_ROOT` (`0`), `AID_NETWORK_STACK` (`1073`), IP сервера VPN, loopback и локальные подсети RFC1918.
6. **Цепочка со вторым VPN:** сокеты FPTN получают бит `0x20000/0x20000` (`protectedFromVpn`), позволяя запускать другое `VpnService`-приложение поверх Root-режима.
7. **Сериализация операций:** `RootShellManager` защищает изменения Netfilter через `ReentrantLock` вне `suspend`-вызовов.

---

## 5. Мгновенная двуязычная локализация (RU / EN)

Три режима (`AppLanguage.SYSTEM`, `AppLanguage.RU`, `AppLanguage.EN`) сохраняются в `SettingsDataStore` и применяются на лету без пересоздания `MainActivity`:

- XML-ресурсы: `res/values/strings.xml` (EN) и `res/values-ru/strings.xml` (RU).
- `CompositionLocal` в `AppLocalization.kt`: используйте `tr(ru, en)` в `@Composable`, либо захватывайте `val isRu = LocalIsRussian.current` и вызывайте `tr(isRu, ru, en)` внутри обработчиков.

---

## 6. Сборка, зависимости и автотесты

### Версии зависимостей (`gradle/libs.versions.toml`)
- AGP `9.1.1` · Kotlin `2.4.21` · KSP `2.3.6` · Compose BOM `2024.09.00`
- Room `2.7.0` · DataStore `1.1.7` · Navigation Compose `2.8.9`
- OkHttp `4.12.0` · Brotli `0.1.2` · ZXing `3.5.3` · libsu `6.0.0` · JNA `5.17.0`
- Robolectric `4.16.1` · Coroutines Test `1.10.2`

### Команды

```bash
# Сборка Debug APK (все ABI: arm64-v8a, armeabi-v7a, x86_64)
./gradlew :app:assembleDebug

# Быстрая сборка под одну архитектуру
./gradlew :app:assembleDebug -PtargetAbi=arm64-v8a

# Запуск всех 12 наборов JVM и Robolectric тестов
./gradlew :app:testDebugUnitTest
```

### Наборы автотестов (`app/src/test/java/com/example/`)
1. `FptnDomainUnitTest.kt` — парсер токенов, валидатор DNS, Smart RU-роутинг, Split-DNS пакеты, сетевые пресеты, BackupCodec v17 и контроль зависаний.
2. `SecurityAndConcurrencyAuditTest.kt` — инварианты `SafeRootRulePlanner`, запрещённые команды Netfilter, исключения UID и потокобезопасность.
3. `domain/routing/MultiServerRoutingEngineTest.kt` — маршрутизация доменов, поддоменов, экосистем, исключений и приложений по нескольким серверам.
4. `AdAwayAndStabilityTest.kt` — классификатор AdAway, DNS-фильтрация и проверки стабильности.
5. `AdAwayAndLiveUpdatesRobolectricTest.kt` — Robolectric-тесты AdAway и обновлений интерфейса/уведомлений.
6. `FptnUiInteractionRobolectricTest.kt` — сценарии Compose UI под Robolectric.
7. `CorePolishAndPolicyTest.kt` — настройки по умолчанию и проверки соответствия политикам.
8. `NewFeaturesVerificationTest.kt` — планировщик Hotspot, Captive Portal, GeoIP и новые модули.
9. `ParityAndReliabilityVerificationTest.kt` — регрессии надёжности и паритета функций.
10. `PerformanceAndStabilityStressTest.kt` — стресс-тесты производительности движка маршрутизации.
11. `QaAuditVerificationTest.kt` — регрессионные тесты исправленных граничных случаев.
12. `ExampleRobolectricTest.kt` — базовая проверка ресурсов приложения под Robolectric.

---

## 7. Сборка APK под разные архитектуры и релизы

Параметры ключа подписи передаются только через переменные окружения (никогда не добавляйте `.jks` и `.keystore` в Git):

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

При отправке тега (`git tag v0.1 && git push origin v0.1`) workflow `.github/workflows/release.yml` автоматически прогонит тесты, соберёт все 4 APK + `SHA256SUMS.txt` и опубликует релиз на GitHub.
