# Политика безопасности / Security Policy

[Русский](#русский) · [English](#english) · [README](README.md)

---

## English

### Security Architecture

FPTN VPN (unofficial fan fork) is designed as a strictly local Android client with zero external telemetry or third-party cloud dependencies:

1. **On-Device Encrypted Secrets & Protected Backups:** All imported VPN access tokens (`fptn:` / `fptnb:` / JSON) are encrypted before persistence using Android Keystore (`AES-256-GCM`) via `TokenSecretCipher`. Plaintext tokens are never logged or written to diagnostics. Unencrypted JSON backups automatically redact access tokens and custom hotspot passwords; full backups containing secrets are protected with user-supplied passphrases via `PBKDF2-HMAC-SHA256` (120,000 iterations) + `AES-256-GCM`.
2. **Zero Telemetry & Zero Embedded API Keys:** The app contains no analytics SDKs, no crash-reporting uploaders, and no embedded API keys or third-party service credentials.
3. **Server Certificate Pinning:** Every HTTPS login and WebSocket tunnel connection verifies the server's MD5 certificate fingerprint inside the native BoringSSL (`libfptn`) library.
4. **Root Mode Safety Invariants:** Optional Root mode (`SafeRootRulePlanner`) operates strictly within isolated Netfilter chains (`FPTN_*`), routing table `198` (`pref 12600`), and the top fwmark byte (`0x46000000/0xFF000000`). It never modifies `rp_filter` or AOSP `netd` chains. For IPv6, `ip6tables` is used strictly inside isolated `FPTN_*` chains (`FPTN_DNS_GUARD` to block IPv6 DNS and global `2000::/3` leaks when IPv6 is disabled, and `FPTN_TTL_MANGLE` when global TTL/Hop-Limit spoofing is enabled). `RootStealthTunOpener` attempts zero-SELinux-patch `SCM_RIGHTS` FD handoff first and never grants `tun_device` open or `untrusted_app -> su` connectto permissions. All rules are validated by automated tests (`SecurityAndConcurrencyAuditTest`).
5. **Release Signing:** Release signing keys are never committed to Git. Stable releases (`v1.0+`) strictly require repository signing secrets (`KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`) and fail CI if absent. Pre-release/beta tags (`v0.x`, `-alpha`, `-beta`, `-rc`) may fall back to a per-run randomly generated ephemeral key when secrets are not configured yet, and are explicitly published as `prerelease: true` with `make_latest: false`.

### Supported Versions

| Version | Supported |
| :--- | :--- |
| `v0.1` (latest `main`) | Yes |

### Reporting a Vulnerability

If you discover a security issue (for example, a routing leak, Netfilter rule bug, certificate validation flaw, or token exposure):

- Please avoid posting active exploits publicly in regular issues.
- Use GitHub's **Security → Report a vulnerability** (Private Vulnerability Reporting) on this repository if enabled, or open a minimal issue requesting private contact with the maintainer.
- Include affected version, Android version, device mode (standard VPN vs Root mode), and reproduction steps without real access tokens.

---

## Русский

### Архитектура безопасности

FPTN VPN (неофициальный фанатский форк) работает исключительно локально на устройстве без телеметрии и сторонних облачных бэкендов:

1. **Локальное шифрование токенов и защищённые бэкапы:** все импортированные токены (`fptn:` / `fptnb:` / JSON) шифруются на устройстве через Android Keystore (`AES-256-GCM`, класс `TokenSecretCipher`). Открытые токены и пароли никогда не попадают в журнал и не отправляются в сеть. Незашифрованный экспорт JSON автоматически вырезает токены и пароль точки доступа; полные копии с секретами шифруются пользовательским паролем (`PBKDF2-HMAC-SHA256`, 120 000 итераций + `AES-256-GCM`).
2. **Без телеметрии и API-ключей:** в коде отсутствуют трекеры, аналитика, внешние облачные SDK и какие-либо зашитые API-ключи.
3. **Проверка сертификатов сервера:** каждое подключение к серверу сверяет MD5-отпечаток сертификата внутри нативной библиотеки BoringSSL (`libfptn`).
4. **Инварианты безопасности Root-режима:** опциональный Root-режим (`SafeRootRulePlanner`) использует только изолированные цепочки Netfilter (`FPTN_*`), таблицу маршрутизации `198` (`pref 12600`) и старший байт метки (`0x46000000/0xFF000000`). Системные правила `netd` и `rp_filter` не затрагиваются. Для IPv6 правила `ip6tables` применяются строго внутри изолированных цепочек `FPTN_*` (`FPTN_DNS_GUARD` для блокировки утечек IPv6 DNS и `2000::/3` при выключенном IPv6, а также `FPTN_TTL_MANGLE` при включённой фиксации TTL/Hop-Limit). `RootStealthTunOpener` сначала выполняет передачу FD через `SCM_RIGHTS` без патчей SELinux и никогда не открывает `tun_device` или `untrusted_app -> su connectto`. Безопасность проверяется автотестами (`SecurityAndConcurrencyAuditTest`).
5. **Подпись релизов:** ключи подписи (`.keystore` / `.jks`) исключены из Git через `.gitignore`. Для стабильных релизов (`v1.0+`) CI строго требует секреты репозитория (`KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`) и завершается с ошибкой при их отсутствии. Для пререлизов/бет (`v0.x`, `-alpha`, `-beta`, `-rc`) при отсутствии секретов допускается временный случайный ключ на один запуск с обязательными флагами `prerelease: true` и `make_latest: false`.

### Сообщить об уязвимости

Если вы нашли проблему безопасности (утечку маршрутизации, ошибку в правилах Netfilter, проблему проверки сертификата или хранения токенов):

- Пожалуйста, не публикуйте рабочие эксплойты в открытых Issues.
- Воспользуйтесь разделом **Security → Report a vulnerability** в репозитории GitHub либо откройте краткий Issue с просьбой о приватном контакте.
- Укажите версию приложения, версию Android, режим работы (обычный VPN или Root-режим) и шаги воспроизведения — **без реальных токенов**.
