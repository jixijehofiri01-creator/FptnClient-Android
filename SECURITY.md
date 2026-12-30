# Политика безопасности / Security Policy

[Русский](#русский) · [English](#english) · [README](README.md)

---

## Русский

### Архитектура безопасности

FPTN VPN (неофициальный фанатский форк) работает локально на устройстве без телеметрии и сторонних облачных сервисов:

1. **Локальное шифрование секретов:** все импортированные токены (`fptn:` / `fptnb:` / JSON) и сохранённый пароль точки доступа шифруются через Android Keystore (`AES-256-GCM`, `TokenSecretCipher`). Открытые токены и пароли не попадают в журнал и не отправляются третьим лицам.
2. **Безопасные резервные копии и deep-link:** экспорт резервной копии поддерживает шифрование паролем (`PBKDF2-HMAC-SHA256` + `AES-256-GCM`); при экспорте без пароля токены и пароль точки доступа автоматически удаляются из JSON. Импорт токенов по внешним ссылкам `fptn:` / `fptnb:` требует явного подтверждения пользователя.
3. **Без телеметрии и встроенных API-ключей:** в приложении нет трекеров, аналитики и зашитых ключей сторонних сервисов.
4. **Проверка сертификатов сервера:** каждое подключение проверяет MD5-отпечаток и срок действия сертификата сервера внутри нативной библиотеки BoringSSL (`libfptn`).
5. **Изоляция правил Root-режима:** опциональный Root-режим (`SafeRootRulePlanner`) использует только выделенные цепочки Netfilter (`FPTN_*`), таблицу маршрутизации `198` (`pref 12600`) и старший байт метки (`0x46000000/0xFF000000`). Системные цепочки `netd` и `rp_filter` не изменяются; когда IPv6 отключён, добавляются изолированные правила `ip6tables` (`FPTN_DNS_GUARD`, `2000::/3`) для предотвращения утечек IPv6. Все правила проверяются автотестами (`SecurityAndConcurrencyAuditTest`).
6. **Подпись релизов:** ключи подписи (`.keystore` / `.jks`) исключены из Git через `.gitignore` и передаются через GitHub Actions Secrets (`KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`). Если секреты не заданы, CI помечает сборку как `prerelease` с временным ключом и не заменяет `latest`.

### Поддерживаемые версии

| Версия | Поддержка |
| :--- | :--- |
| `v0.1` (актуальная ветка) | Да |

### Сообщить об уязвимости

Если вы нашли проблему безопасности (утечку маршрутизации, ошибку в правилах Netfilter, проблему проверки сертификата или хранения секретов):

- Не публикуйте рабочие эксплойты в открытых Issues.
- Воспользуйтесь разделом **Security → Report a vulnerability** в репозитории GitHub либо откройте краткий Issue с просьбой о приватном контакте.
- Укажите версию приложения, версию Android, режим работы (стандартный VPN или Root-режим) и шаги воспроизведения — **без реальных токенов**.

---

## English

### Security Architecture

FPTN VPN (unofficial fan fork) is a strictly local Android client with zero telemetry or third-party cloud backends:

1. **On-Device Encrypted Secrets:** All imported VPN access tokens (`fptn:` / `fptnb:` / JSON) and saved hotspot passwords are encrypted at rest with Android Keystore (`AES-256-GCM`, `TokenSecretCipher`). Plaintext secrets are never written to logs or diagnostics.
2. **Encrypted Backups & Deep-Link Confirmation:** Backups support password-based encryption (`PBKDF2-HMAC-SHA256` + `AES-256-GCM`); plaintext exports automatically strip raw tokens and hotspot passwords. External `fptn:` / `fptnb:` deep-link imports require explicit user confirmation before saving.
3. **Zero Telemetry & Zero Embedded API Keys:** The app contains no analytics SDKs, crash uploaders, or hardcoded third-party credentials.
4. **Server Certificate Pinning:** Every HTTPS login and WebSocket tunnel validates both the server's MD5 certificate fingerprint and certificate validity window via native BoringSSL (`libfptn`).
5. **Root Mode Safety Invariants:** Optional Root mode (`SafeRootRulePlanner`) operates strictly within isolated Netfilter chains (`FPTN_*`), routing table `198` (`pref 12600`), and the top fwmark byte (`0x46000000/0xFF000000`). System `netd` chains and `rp_filter` are never modified; when IPv6 is disabled, isolated `ip6tables` rules (`FPTN_DNS_GUARD`, `2000::/3`) prevent non-DNS IPv6 leaks. Invariants are verified by automated tests (`SecurityAndConcurrencyAuditTest`).
6. **Release Signing:** Release signing keys are excluded from Git via `.gitignore` and injected via GitHub Actions Secrets (`KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`). When secrets are absent, CI marks builds as `prerelease` with an ephemeral key instead of replacing `latest`.

### Supported Versions

| Version | Supported |
| :--- | :--- |
| `v0.1` (latest branch) | Yes |

### Reporting a Vulnerability

If you discover a security issue (routing leak, Netfilter rule bug, certificate validation flaw, or secret exposure):

- Avoid posting active exploits publicly in regular issues.
- Use GitHub's **Security → Report a vulnerability** (Private Vulnerability Reporting) on this repository if enabled, or open a brief issue requesting private contact with the maintainer.
- Include the app version, Android version, mode (standard VPN vs Root mode), and reproduction steps without real access tokens.
