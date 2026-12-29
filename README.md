<p align="center">
  <strong>Русский</strong> &nbsp;·&nbsp; <a href="README.en.md">English</a> &nbsp;·&nbsp; <a href="DIFFERENCES.md">Отличия от оригинала</a> &nbsp;·&nbsp; <a href="docs/USER_GUIDE.ru.md">Руководство пользователя</a> &nbsp;·&nbsp; <a href="docs/DEVELOPMENT.ru.md">Разработка</a> &nbsp;·&nbsp; <a href="SECURITY.md">Безопасность</a>
</p>

# FPTN VPN для Android

Неофициальный форк Android-клиента [FPTN](https://github.com/fptn-project/FptnClient-Android). Изначально проект делался для личного использования. Приложение работает на оригинальном нативном ядре `libfptn` + BoringSSL и полностью совместимо с официальными серверами и токенами FPTN. Если проект оказался полезен, буду рад звёздочке на GitHub.

[![Релиз](https://img.shields.io/github/v/release/jixijehofiri01-creator/FptnClient-Android?label=%D0%A0%D0%B5%D0%BB%D0%B8%D0%B7&color=1a73e8)](https://github.com/jixijehofiri01-creator/FptnClient-Android/releases/latest)
[![Лицензия](https://img.shields.io/badge/%D0%9B%D0%B8%D1%86%D0%B5%D0%BD%D0%B7%D0%B8%D1%8F-GPL--3.0-blue)](LICENSE)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B%20(API%2024%E2%80%9336)-3DDC84)

## Отличия от официального клиента FPTN

Клиент переписан на Kotlin и Jetpack Compose (Material 3) и расширяет возможности официального приложения при сохранении совместимости по протоколу:

- **Нативное ядро и совместимость:** используется оригинальная библиотека `libfptn_native_lib.so` (`arm64-v8a`, `armeabi-v7a`, `x86_64`) без изменения JNI-контракта. Поддерживаются официальные токены из [@fptn_bot](https://t.me/fptn_bot) и собственные серверы (`fptn` / `fptn-admin`).
- **Мульти-токены и серверы:** одновременное хранение нескольких подписок (`fptnb:`, `fptn:`, JSON, QR-коды, ссылки `fptn://`), переименование и раздельное отключение профилей, общий список серверов с замером задержки, сортировкой и автовыбором, локальное шифрование токенов через Android Keystore (AES-256-GCM).
- **Обход DPI и подбор SNI:** 16 профилей отпечатков браузеров (`SNI / Reality`), режим `TLS Obfuscation`, встроенный сканер SNI по базам `russia.sni` (997 доменов) и `global.sni` (279 доменов) через нативный `SniChecker`, автоматическая смена SNI при ошибке `600`.
- **Стабильность соединения:** скользящий туннель (1, 2 или 3 канала), контроль зависания трафика (`0 Б/с`) с мягким переподключением, автоматический переход на резервный сервер, обход Captive Portal в публичных Wi-Fi, 4 сетевых пресета (*Wi-Fi*, *4G/5G*, *ТСПУ*, *Игры*) с автопереключением и защитой ручных параметров, настройка MTU и Kill Switch.
- **Мульти-серверная маршрутизация:** одновременная работа с несколькими серверами — привязка доменов, поддоменов, связанных доменов сервисов и отдельных приложений к выделенному серверу с поддержкой исключений и отдельного DNS для правила.
- **DNS, GeoIP и защита локальных маршрутов:** 28 встроенных DoH-резолверов, добавление своего DoH или IPv4 DNS с замером пинга, встроенный Split-DNS в туннеле, автообновление региональных баз GeoIP (Россия, Китай, Иран, Вьетнам), постоянная защита 82 российских подсетей и 507 правил российских приложений, принудительная маршрутизация подсетей Telegram через VPN.
- **Блокировка рекламы (AdAway):** фильтрация рекламы и трекеров без Root (на уровне DNS внутри VPN-туннеля) или с Root (`/system/etc/hosts`), управление списками фильтров, журнал DNS-запросов, счётчик блокировок, чёрный и белый списки.
- **Раздача VPN (Hotspot):** раздача соединения по Wi-Fi, USB, Bluetooth, Ethernet и через Wi-Fi Direct репитер, фиксация TTL, Hotspot Kill Switch и плитка в шторке быстрых настроек.
- **Опциональный Root-режим:** работа через системный TUN-интерфейс `fptn0` (Magisk, KernelSU, APatch) без занятия слота `VpnService`, параллельная работа со вторым VPN, изолированные правила Netfilter (`FPTN_*`, `table 198`) и полный откат при отключении.
- **Интерфейс и инструменты:** Jetpack Compose Material 3, единый стиль экранов и диалогов, AMOLED-тема, Dynamic Color, адаптация под планшеты, отключаемые визуальные эффекты, поиск по настройкам, режим «Только настройки ориг. FPTN», встроенная справка, переключение RU/EN без разрыва соединения, настраиваемые режимы уведомлений, плитки в шторке, бэкап v17 (полный, совместимый с оригинальным FPTN, сырые токены), проверка обновлений с GitHub Releases и локальный журнал диагностики без телеметрии.

Подробная таблица сравнения находится в файле [DIFFERENCES.md](DIFFERENCES.md).

## Установка

Готовые APK собираются в GitHub Actions и публикуются на странице [GitHub Releases](https://github.com/jixijehofiri01-creator/FptnClient-Android/releases/latest):

| Архитектура | Назначение |
| :--- | :--- |
| `arm64-v8a` | Большинство современных смартфонов и планшетов Android (рекомендуется) |
| `armeabi-v7a` | Устройства Android с 32-битным ARM-процессором |
| `x86_64` | Планшеты и Chromebook на x86_64, эмуляторы |
| `universal` | Универсальная сборка для Android 7.0+ |

1. Скачайте подходящий APK из последнего релиза и установите приложение.
2. Получите токен в [@fptn_bot](https://t.me/fptn_bot) или используйте токен собственного сервера.
3. Выберите сервер (или оставьте автовыбор) и нажмите **Подключиться**.

Подробная настройка описана в [Руководстве пользователя](docs/USER_GUIDE.ru.md).

## Проверка нативных библиотек (SHA-256)

Файлы `libfptn_native_lib.so` в `app/src/main/jniLibs/` взяты из официальных сборок FPTN без изменений. Контрольные суммы для проверки:

| ABI | SHA-256 |
| :--- | :--- |
| `arm64-v8a` | `493c95e96bfd12f8e6b0301aa6bd953b46c29ed0cf75589900d3f8809eb20af2` |
| `armeabi-v7a` | `9b4915a28fcb4bc21dc83c14ba6c11535c69bfdb11f86f5a1949b31cfc5579b1` |
| `x86_64` | `d7611d290ee38e7bebb40fd62b648439cdf47a16f8544911e8ff3b9c8a723cee` |

## Сборка из исходников

Требуются JDK 21 и Android SDK (API 36).

```bash
git clone https://github.com/jixijehofiri01-creator/FptnClient-Android.git
cd FptnClient-Android

./gradlew :app:assembleDebug
./gradlew :app:assembleDebug -PtargetAbi=arm64-v8a
./gradlew :app:testDebugUnitTest
```

Архитектура проекта и настройка релизной подписи описаны в [Руководстве разработчика](docs/DEVELOPMENT.ru.md).

## Источники и лицензия

- Оригинальный проект и ядро: [FPTN](https://fptn.org) · [fptn-project/FptnClient-Android](https://github.com/fptn-project/FptnClient-Android) · [fptn-project/FPTN](https://github.com/fptn-project/FPTN)
- Архитектурные идеи для встроенных модулей: [Mygod/VPNHotspot](https://github.com/Mygod/VPNHotspot), [AdAway/AdAway](https://github.com/AdAway/AdAway)
- Лицензия: [GNU General Public License v3.0](LICENSE)
