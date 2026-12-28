<div align="center">

# FPTN VPN

**Android-клиент для открытого протокола [FPTN](https://fptn.org/) в стиле Material 3**

[English](README.md) &nbsp;·&nbsp; **Русский**

[![Version](https://img.shields.io/badge/version-v0.1-00667D?style=flat-square)](https://github.com/jixijehofiri01-creator/FPTN-FLOW/releases/latest)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/jixijehofiri01-creator/FPTN-FLOW/releases/latest)
[![License](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square)](LICENSE)

[**Скачать APK (Релизы)**](https://github.com/jixijehofiri01-creator/FPTN-FLOW/releases/latest) &nbsp;&nbsp;|&nbsp;&nbsp; [**Получить токен (@fptn_bot)**](https://t.me/fptn_bot) &nbsp;&nbsp;|&nbsp;&nbsp; [**Руководство пользователя**](docs/USER_GUIDE.ru.md)

</div>

---

> [!NOTE]
> **Личный проект.** FPTN VPN изначально создавался под себя и развивается одним человеком - это глубоко переработанный Android-клиент поверх открытого протокола и нативного ядра FPTN. Если приложение окажется полезным, буду рад звёздочке ⭐, обратной связи и баг-репортам в [Issues](https://github.com/jixijehofiri01-creator/FPTN-FLOW/issues).

---

## Что из оригинала FPTN и что добавлено в FPTN VPN

Приложение полностью совместимо с официальными токенами **[@fptn_bot](https://t.me/fptn_bot)**, личными серверами `fptn` и нетронутым C++-ядром BoringSSL (`libfptn_native_lib.so`), но серьёзно расширяет клиентскую часть:

| Раздел | Сохранено из оригинального FPTN | Добавлено и переработано в FPTN VPN |
| :--- | :--- | :--- |
| **Ядро и обход ТСПУ** | Нативное ядро `libfptn` (BoringSSL), MD5-пиннинг, SNI/Reality, TLS Obfuscation, Rolling/Dual/Triple туннели | Автосканер и ротация SNI-доменов, сторож зависаний `0 Б/с` (пробы DNS + ICMP), подробная расшифровка ошибок |
| **Токены и безопасность** | Поддержка форматов `fptnb:`, `fptn:`, `fptn://` и JSON | Хранение нескольких токенов под своими именами, шифрование секретов через Android Keystore (AES-256-GCM), отключённый облачный бэкап |
| **Маршруты и DNS** | Обход для защищённых российских банков/госсервисов и локальных подсетей | Встроенный **Smart DNS** DoH-прокси (17 пресетов + свои DoH/DoT/IPv4), живой Split-DNS, свои списки доменов (напрямую / через VPN), выбор приложений |
| **Мобильная сеть** | Базовое переподключение при обрыве | Сетевые пресеты (`Wi-Fi`, `4G/5G`, `ТСПУ Максимум`, `Игры и звонки`) с автопереключением Wi-Fi <-> мобильная сеть и ручными фиксациями параметров |
| **Интерфейс** | Базовый одноэкранный клиент | Новый Material 3 UI на Compose для телефонов и планшетов (двухколоночный режим), график скорости, быстрые плитки, мгновенный выбор языка **RU / EN**, плитка в шторке |
| **Дополнительно** | Обычный Android `VpnService` | Опциональный **Root Stealth** (`fptn0` на Magisk/KernelSU/APatch, изолированный `iptables`, цепочка со вторым VPN), проверка обновлений с GitHub, бэкапы (полные и совместимые с оригиналом), встроенные логи |

> [!TIP]
> **Про визуальные эффекты:** объёмный 3D-туман и погода, анимированные флаги стран, водная волна при подключении, солнечное освещение и тактильная отдача (Haptics) - это опциональная визуальная песочница, раскрывающая возможности Material 3 и Compose Canvas. Нужен строгий минимализм? **Любой эффект (или все сразу) отключается в «Настройки -> Оформление»** (геолокация `ACCESS_COARSE_LOCATION` не запрашивается, пока не включена авто-погода по локации).

---

## Быстрый старт

1. Откройте **[GitHub Releases](https://github.com/jixijehofiri01-creator/FPTN-FLOW/releases/latest)** и скачайте APK (для почти всех современных Android-смартфонов и планшетов берите **`arm64-v8a`**).
2. Получите токен в официальном боте **[@fptn_bot](https://t.me/fptn_bot)** или используйте токен своего сервера FPTN.
3. Откройте **Настройки -> Токены**, вставьте токен (`fptnb:`, `fptn:` или JSON), вернитесь на **Главную** и потяните переключатель.

<details>
<summary><strong>Какой именно APK скачать?</strong></summary>

| Файл | Для каких устройств |
| :--- | :--- |
| `FPTN-VPN-v0.1-arm64-v8a.apk` | **Рекомендуется** - современные 64-бит Android-смартфоны и планшеты |
| `FPTN-VPN-v0.1-armeabi-v7a.apk` | Старые 32-бит ARM-устройства |
| `FPTN-VPN-v0.1-x86_64.apk` | Планшеты на Intel/AMD, Chromebook и эмуляторы |
| `FPTN-VPN-v0.1-universal.apk` | Универсальный файл для любого Android 7.0+ (все 3 архитектуры) |
| `SHA256SUMS.txt` | Контрольные суммы SHA-256 для проверки целостности |

</details>

---

## Документация

| Документ | Для кого | О чём внутри |
| :--- | :--- | :--- |
| [Руководство пользователя (RU)](docs/USER_GUIDE.ru.md) · [EN](docs/USER_GUIDE.md) | Пользователям | Установка, советы по обходу ТСПУ, Smart DNS, `.ru`-сайты в браузере, FAQ |
| [Архитектура и разработка (RU)](docs/DEVELOPMENT.ru.md) · [EN](docs/DEVELOPMENT.md) | Разработчикам | Устройство модулей, JNI-контракт ядра, цикл TUN, тесты и сборка под все ABI |
| [Отличия от оригинала (EN / RU)](DIFFERENCES.md) | Всем | Подробное сравнение с официальным Android-клиентом FPTN |
| [Участие в разработке (EN / RU)](CONTRIBUTING.md) | Контрибьюторам | Правила баг-репортов и pull request |

---

<details>
<summary><strong>Благодарности оригинальному FPTN, проверка нативных библиотек и лицензия GPL-3.0</strong></summary>

FPTN VPN построен поверх открытого протокола **FPTN** и нативной библиотеки (`libfptn_native_lib.so`) от команды **[FPTN Project](https://github.com/fptn-project)**.

- Официальный сайт протокола: [fptn.org](https://fptn.org/)
- Официальный Android-клиент: [fptn-project/FptnClient-Android](https://github.com/fptn-project/FptnClient-Android)
- Исходный код C++-ядра: [fptn-project/fptn](https://github.com/fptn-project/fptn)
- Контрольные суммы `libfptn_native_lib.so`: [app/src/main/jniLibs/SHA256SUMS.txt](app/src/main/jniLibs/SHA256SUMS.txt)

Распространяется по лицензии **GNU General Public License v3.0 (GPL-3.0)** - см. [LICENSE](LICENSE).

</details>
