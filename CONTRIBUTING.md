# Contributing to FPTN VPN

<p>
  <strong>English</strong> &nbsp;|&nbsp; <a href="#участие-в-разработке-ru">Русский</a>
</p>

Thank you for your interest in contributing. FPTN VPN is an independent Android client built on top of the official [FPTN Project](https://github.com/fptn-project) protocol and native `libfptn` core.

---

## Core Engineering Invariants

Before opening a pull request, verify that your changes respect these invariants:

1. **Never move or rename JNI bridge classes (`org.fptn.vpn.services.*`):**
   `FptnNativeLoader`, `NativeHttpsClientImpl`, `NativeWebSocketClientImpl`, `NativeResponse`, and `SniChecker` bind directly to `Java_org_fptn_vpn_*` symbols inside `libfptn_native_lib.so`. Renaming packages, classes, or `native` signatures will break runtime loading.
2. **Preserve RU / FPTN server protection:**
   `BypassRegion.NONE` remains locked in UI, and `SmartRfRouter` / `ProtectedRuApps` keep domestic Russian subnets and banking/gov apps off FPTN exit nodes while ensuring Telegram DC subnets traverse the VPN tunnel.
3. **Follow Root Stealth Netfilter safety rules (`SafeRootRulePlanner`):**
   - Only use isolated `FPTN_*` chains, `table 198`, `pref 12600`, and `fwmark 0x46000000/0xFF000000`.
   - Never touch `ip6tables`, `rp_filter`, `netd`, `oem_out`, `bw_*`, `st_*`, or `wlan+`.
   - Always pass generated commands through `SafeRootRulePlanner.validateSafety()`.
   - Always bypass `uid 0` (`AID_ROOT`), `uid 1073` (`AID_NETWORK_STACK`), and the application UID.
4. **Keep Compose UI bilingual (English + Russian):**
   - Add new XML strings to both `app/src/main/res/values/strings.xml` (English default) and `app/src/main/res/values-ru/strings.xml` (Russian).
   - For Compose-level dynamic copy, use `tr(ru, en)` (or `val isRu = LocalIsRussian.current` + `tr(isRu, ru, en)` inside non-composable lambdas) and domain enum helpers in `com.example.core.ui.localization.AppLocalization.kt`.
5. **Preserve UI test tags & accessibility:**
   Keep existing `Modifier.testTag(...)` identifiers intact and add `contentDescription` to interactive icons/buttons with at least `48.dp` touch targets.
6. **Do not block the Main thread or Service lifecycle:**
   Use Kotlin Coroutines (`Dispatchers.IO`) for network/root/database work, keep `FptnTileService` non-blocking, and ensure `FptnVpnService.onStartCommand` returns `START_NOT_STICKY`.

## Development Workflow

1. Fork the repository and create a feature or fix branch.
2. Follow the layered architecture (`feature/*` → `domain/*` / `data/*` / `vpn/*`; see [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)).
3. Add or update unit/Robolectric tests in `app/src/test/java/com/example/` for any logic or UI flow you change.
4. Verify locally before opening a pull request:

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

5. Open a pull request describing **what** changed, **why**, and how it was tested.

## Upstream Protocol & Core Issues

Issues related to the FPTN server, C++ `libfptn` core, official tokens, or desktop clients belong in the upstream [fptn-project](https://github.com/fptn-project) repositories.

---

<a id="участие-в-разработке-ru"></a>
# Участие в разработке (RU)

Спасибо за интерес к проекту! FPTN VPN - независимый Android-клиент поверх официального протокола [FPTN Project](https://github.com/fptn-project) и нативного C++-ядра `libfptn`.

## Обязательные правила перед Pull Request

1. **Не перемещайте и не переименовывайте JNI-классы (`org.fptn.vpn.services.*`):**
   Классы `FptnNativeLoader`, `NativeHttpsClientImpl`, `NativeWebSocketClientImpl`, `NativeResponse` и `SniChecker` жёстко связаны с символами `Java_org_fptn_vpn_*` внутри `libfptn_native_lib.so`. Любое переименование сломает загрузку ядра.
2. **Сохраняйте защиту РФ-сетей и серверов FPTN:**
   `BypassRegion.NONE` заблокирован в интерфейсе; `SmartRfRouter` и `ProtectedRuApps` держат российские банки/госсервисы напрямую в обход выходных узлов FPTN, а подсети Telegram всегда идут через VPN.
3. **Соблюдайте правила безопасности Root Stealth (`SafeRootRulePlanner`):**
   - Используйте только изолированные цепочки `FPTN_*`, `table 198`, `pref 12600` и метку `fwmark 0x46000000/0xFF000000`.
   - Никогда не трогайте `ip6tables`, `rp_filter`, `netd`, `oem_out`, `bw_*`, `st_*` и `wlan+`.
   - Все команды должны проходить проверку `SafeRootRulePlanner.validateSafety()`.
   - Всегда исключайте `uid 0` (`AID_ROOT`), `uid 1073` (`AID_NETWORK_STACK`) и UID приложения.
4. **Поддерживайте двуязычность интерфейса (RU + EN):**
   - Новые строки XML добавляйте одновременно в `values/strings.xml` (EN) и `values-ru/strings.xml` (RU).
   - В Compose используйте `tr(ru, en)` и расширения в `AppLocalization.kt`.
5. **Сохраняйте `testTag` и доступность:**
   Не удаляйте существующие `Modifier.testTag(...)` и указывайте `contentDescription` для интерактивных кнопок (цель нажатия не меньше `48.dp`).
6. **Не блокируйте главный поток и жизненный цикл сервиса:**
   Сетевые, root- и БД-операции выполняйте в `Dispatchers.IO`, держите `FptnTileService` неблокирующим, а в `FptnVpnService.onStartCommand` возвращайте `START_NOT_STICKY`.

## Порядок внесения изменений

1. Сделайте форк репозитория и создайте ветку под задачу или исправление.
2. Следуйте слоистой структуре (`feature/*` → `domain/*` / `data/*` / `vpn/*`; см. [docs/DEVELOPMENT.ru.md](docs/DEVELOPMENT.ru.md)).
3. Добавьте или обновите тесты в `app/src/test/java/com/example/`.
4. Перед отправкой PR проверьте сборку и тесты:

```bash
gradle :app:assembleDebug
gradle :app:testDebugUnitTest
```

5. Опишите в PR, **что** изменено, **зачем** и как это проверено.

## Проблемы протокола и C++-ядра

Баги сервера FPTN, C++-ядра `libfptn`, официальных токенов или десктоп-клиентов лучше сразу заводить в оригинальных репозиториях [fptn-project](https://github.com/fptn-project).
