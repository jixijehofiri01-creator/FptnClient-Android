<p align="center">
  <a href="README.md">README (RU)</a> &nbsp;·&nbsp; <a href="README.en.md">README (EN)</a> &nbsp;·&nbsp; <a href="docs/DEVELOPMENT.ru.md">Разработка</a> &nbsp;·&nbsp; <a href="SECURITY.md">Безопасность</a>
</p>

# Contributing / Участие в разработке

Thank you for your interest in this unofficial fan-made fork of FPTN VPN! Contributions, bug reports, and improvements are welcome under the **GPL-3.0** license.

Спасибо за интерес к этому неофициальному фанатскому форку FPTN VPN! Баг-репорты, улучшения и Pull Request приветствуются в рамках лицензии **GPL-3.0**.

---

## Core Rules / Главные правила

1. **Preserve the JNI Contract (`org.fptn.vpn.services.*`):**
   Never rename, move, or obfuscate classes or native method signatures in `app/src/main/java/org/fptn/vpn/services/`. They are bound directly to the pre-built `libfptn_native_lib.so` binaries.
2. **Never Commit Secrets or Signing Keys:**
   Never commit `.keystore`, `.jks`, `.env`, `local.properties`, or real FPTN access tokens. Keep the app 100% free of embedded API keys and telemetry SDKs.
3. **Keep UI Bilingual (RU & EN):**
   Every user-facing string must have both Russian and English text using `tr(ru, en)` / `tr(isRu, ru, en)` in Compose or matching entries in `res/values/strings.xml` and `res/values-ru/strings.xml`.
4. **Keep UI Components Unified:**
   Reuse shared Material 3 primitives in `core/ui/components/UnifiedUiPrimitives.kt` and `SettingsComponents.kt` rather than duplicating card/button/badge layouts. Maintain `48.dp` minimum touch targets and accessibility `contentDescription` labels.
5. **Respect Root Mode Safety Invariants:**
   Any change to `SafeRootRulePlanner` or `RootShellManager` must preserve all Netfilter isolation checks (`FPTN_*` chains only, `table 198`, `pref 12600`, top fwmark byte `0x46000000/0xFF000000`, never touching `rp_filter`, `ip6tables`, or `netd`) and pass `SecurityAndConcurrencyAuditTest`.
6. **Respect Battery & Performance:**
   Avoid unconditional polling loops or always-on frame animations when the app is idle or the screen is off.

---

## Local Verification Before Opening a PR / Проверка перед PR

```bash
# 1. Verify compilation
./gradlew :app:assembleDebug

# 2. Run all 12 JVM & Robolectric test suites
./gradlew :app:testDebugUnitTest
```

Please add or update unit tests in `app/src/test/java/com/example/` whenever you modify routing, DNS parsing, backup serialization, AdAway filtering, Hotspot routing, or Root rules.
