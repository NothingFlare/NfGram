<div align="center">

# NfGram

**Beta** — an actively developed Telegram client fork based on **AyuGram 13.1.1 (72401)** with Rust native kernels, performance/battery optimizations, a Chaquopy Python plugin engine, custom personalization, and backported **exteraGram 13.2.2** features.

[![Base Version](https://img.shields.io/badge/Base-13.1.1%20(72401)-2b2b2b.svg?style=flat-square)](https://telegram.org)
[![Android Version](https://img.shields.io/badge/Android-8.0+--16-2b2b2b.svg?style=flat-square)](https://www.android.com)
[![Architecture](https://img.shields.io/badge/Arch-arm64--v8a%20%7C%20armeabi--v7a-2b2b2b.svg?style=flat-square)]()
[![Rust](https://img.shields.io/badge/Native-Rust%20%2B%20C%2B%2B-2b2b2b.svg?style=flat-square)]()
[![License](https://img.shields.io/badge/License-GPL--3.0-2b2b2b.svg?style=flat-square)](LICENSE)

[Overview](#overview) • [Fork Notice](#fork-notice) • [Current Features](#current-features) • [Known Limitations](#known-limitations) • [Compatibility](#compatibility) • [Building from Source](#building-from-source) • [License & Attribution](#license--attribution) • [Русская версия](#русская-версия)

</div>

> [!WARNING]
> **Beta software:** NfGram is not extensively tested on every device and Android skin; bugs, crashes, or UI glitches may occur.

---

## Overview

**NfGram** is an independent open-source Android client fork built on top of **AyuGram 13.1.1 (72401)** and **Telegram for Android**, combining **exteraGram** aesthetics, backported **exteraGram 13.2.2** functionality (implemented cleanly in `classes9.dex` alongside surgical DEX patches), a Rust native library (`libnfgram_rust.so` on `arm64-v8a`), and targeted speed, battery, notification, and stability optimizations.

---

## Fork Notice

> [!IMPORTANT]
> **NfGram is an independent open-source fork of [AyuGram](https://github.com/AyuGram/AyuGramAndroid) and [Telegram for Android](https://github.com/DrKLO/Telegram), incorporating visual and functional components from [exteraGram](https://github.com/exteraSquad/exteraGram).**
> - Distributed under the **GNU General Public License v3.0 (GNU GPLv3)**.
> - NfGram is **not** an official release of Telegram FZ-LLC, AyuGram, or exteraSquad.
> - Custom enhancements, Rust native modules, DEX patches, and maintenance are by **NothingFlare**.
> - Bug reports and pull requests relating to this fork should be submitted to this repository.

---

## Current Features

### Settings Hub & Personalization (`Настройки NfGram`)
- Unified emerald-green **NfGram** entry in Settings opening **Настройки AyuGram**, **Настройки exteraGram**, and **Настройки NfGram** (**Основные** / **Внешний вид**).
- Native Telegram/exteraGram themed dialogs (`NfGramDialogUi` wrapping `AlertDialog$Builder`, `PopupUtils`, `Theme`, `CheckBox2`, and `EditTextBoldCursor`) adapting to both dark and light themes.
- Distinct monochrome outline icons across the NfGram settings screens.
- Optional **falling snow overlay** and **Santa hat** header overlay (both disabled by default).
- **Custom header title** (`Свой текст`) in Appearance → Title Text.
- **Custom app icon from gallery** (`NfGramCustomIcon`) in Appearance → App Icons.

### Backported `exteraGram 13.2.2` Features (`classes9.dex` + surgical hooks)
- **Message Export to PNG (`NfGramMessageExport` + `NfGramPngWriter`)**:
  - Exports up to 60 visible messages from a chat (respects no-forwards and secret chats) using a streaming PNG writer (`Deflater`, `CRC32`, `FILTER_UP`).
  - Renders cached photo/sticker thumbnails and reaction pills, supports hiding dates/authors/watermark, dark/light themes, and tap-to-cycle redaction (`Show` → `Spoiler bars` → `Exclude`).
  - Send as Photo, File, transparent 512px Sticker-PNG, or save to `Pictures/NfGram` / `Download/NfGram`.
- **Data Export (`NfGramDataExport`)**:
  - Exports account dialog overview or a single chat's history (local SQLite `messages_v2` plus optional server history fetch via `TLRPC$TL_messages_getHistory` / `ConnectionsManager`).
  - Outputs `messages.html` and/or Telegram Desktop-compatible `result.json`, with period filters, message/size limits, folder presets or custom subfolder, live progress, and cancel.
- **Quick Menus (`NfGramQuickMenus`)**:
  - Long-press the attach button (camera + 4 recent photos + All Media + PNG export) or emoji button (5 recent stickers + Stickers).
  - Supports drag-to-pick without lifting your finger (hover scale, lift, border highlight, `CLOCK_TICK` haptics, direct send on release), staggered cascade entrance animation, and lightweight glass-style border without heavy GPU blur.
- **Music Player & 7-Source Lyrics (`NfGramMusicPlayer` + `NfGramLyrics`)**:
  - Bottom-sheet player hooked into `MediaController.getInstance().getPlayingMessageObject()` with album cover thumbnail, low-res softened cover backdrop, and dominant-color gradient tint.
  - Word-by-word synced lyrics (`LRC`, enhanced `LRC`, `YRC`, `TTML`) with background vocals, duet voice alignment, translation/romanization (plus Cyrillic transliteration).
  - 7 configurable and reorderable lyrics sources: `LRCLIB`, `Deezer`, `NetEase Cloud Music`, `QQ Music`, `Better Lyrics`, `Binimum`, and `lrcmux` (`https://api.lrcmux.dev/get`).
  - Inline muted looping **Yandex Music videoshot** playback via `TextureView` + `MediaPlayer` (with optional Yandex Music OAuth token dialog).
- **Custom Pill Stack (`NfGramPillStack`)**:
  - Horizontal live pill strip positioned above the folders row on the chat list.
  - Pure `org.json` JsonPath resolver, HTTP cache, template formatting (`{path|fixed:N|compact|sign|div:X}`, `{$now|until:YYYY-MM-DD}`), 6 built-in templates, emoji/icon prefix, conditional color rules, tap action URL or refresh, reorder (`↑`/`↓`), full editor dialog, and clipboard JSON import/export.
- **Profile, Viewer & Media**:
  - Default profile tab preference (`Default` / `Media` / `Common Groups`), profile color palette & photo fade, animated photo counter (`AnimatedTextDrawable`), and `ChatReactionsEditActivity` hook.
  - **SVG preview** in chats, shared media, and `PhotoViewer`.
  - **Photo & video quality badge** (`NfGramVideoQuality`) with a transparent background matching the `PhotoViewer` header, showing quality tier (`8K` / `4K` / `2K` / `Full HD` / `HD` / `SD`) and exact `W×H` dimensions.
  - Full-resolution fix for disappearing/secret photos (`SecretMediaViewer`).
- **Input Field, Camera & Tablet Mode**:
  - Inline calculator (`2+2=`, `*`, `:`, superscript powers `2³`) and **time zones by city/country** (enabled by default on first run).
  - Widest back lens start, `CameraLensStops` ratio snap, and dual-camera support (`tryBindConcurrentCameras`, `CameraActiveLens`, `CameraLensSwitcher`).
  - Wide split-screen / desktop **tablet two-pane mode** (`AndroidUtilities.isTabletTwoPane`).

### Rust Native Module & Python Plugin Engine
- **`libnfgram_rust.so` (`arm64-v8a`)**: 18 direct `ACC_NATIVE` bindings from `classes.dex` covering hashing/hex (MD5/SHA-256), DH prime checks, emoji, gzip, SVG, Opus, updater, and memory trimming (`TMessagesProj/jni/rust_so`).
- **Chaquopy Plugin Engine + `libnfgram_hook.so`**:
  - `plugins_pysdk 1.4.6.5` overrides patched for `13.1.1`, with 10 forwarding natives registered on `JniBridgeBindings`.
  - Lazy SDK initialization, `sys.path` and import caching fixes, crash-proof metadata parsing, elimination of infinite retry loops, safe-mode compatibility, and explicit confirmation on incomplete analysis (`PluginAnalysisSection.getMaxSeverity`).

### Speed, Battery, Notifications & Stability
- **Media transfer speed**: `FileLoadOperation` (8 connections, 16 MB budget, 512 KB / 8 reqs default), `DownloadRequestPacer` (50 ms → 3 ms), `FileUploadOperation` (256 KB min chunk, 2048 KB window).
- **Notifications & background sync**: `native_pauseNetwork` suppressed for live background updates, `startPushService` / `isPushConnectionEnabled = true`, instant `NotificationsService.startForeground`, removed 7-dialog extra-notification cap, and `NotificationAvatars` initials fallback with passcode guard.
- **Smoothness & battery**: heavy live GPU blurs disabled (`useNewBlur`, `chatBlurEnabled`, `photoViewerBlur`, `drawActionBarShadow`), `RecyclerView` view cache boosted (`2 -> 7`), `screenMaxRefreshRate` lock, scroll heavy-animation pause/resume, `LOGS_ENABLED = false`, `KeepAliveJob` suppression, `LiteMode.onFlagsUpdate` guard, and proximity/ear sensor calibration (2.0 cm / 35°).
- **Fixes**: suppressed fake `OutOfMemoryError` bombs (`CleanUpTask` / `QueueFile`), false `SIGSEGV` kills (`NativeCrashHandler`), and anti-rebrand sabotage hooks.
- **AyuGram Core**: Ghost Mode, deleted/edited message history, and screenshot restriction bypass.

---

## Known Limitations

- **Base version is still `13.1.1 (72401)`**: upstream `Telegram 13.2.2` core changes, `libtmessages.49.so`, `resources.arsc`, `Monet` updates, and message widgets (`WidgetMedia` / `WidgetSandboxMessage`) require rebasing onto an **AyuGram `13.2.2`** vanilla APK.
- **Progressive header blur & live menu blur** are intentionally disabled to preserve 120 Hz smoothness and battery life.
- **Closed-source plugin backend features** (standalone analyzer updater and `hasReplied` chat-source restriction) are not present in the public `exteraGram` repository.
- Some `classes9.dex` ports are lightweight self-contained Java 11 implementations (no Spotify Canvas, no `ThemeBind`/Room/drag-and-drop reordering in Pill Stack, preset folder choices instead of system SAF in data export, cached thumbnails only in PNG message export).

---

## Compatibility

| Environment | Supported | Notes |
| :--- | :--- | :--- |
| **Android OS** | Android 8.0 (API 26) – Android 16 (API 36) | `compileSdkVersion=36`, `targetSdkVersion` from base APK |
| **Architectures** | `arm64-v8a` (recommended), `armeabi-v7a` | `libnfgram_rust.so` & `libnfgram_hook.so` are shipped for `arm64-v8a` |
| **Security** | Passcode, Biometrics, Device PIN | Android KeyStore |
| **Python Engine** | Chaquopy (`plugins_pysdk 1.4.6.5`) | Isolated plugin runtime with `libnfgram_hook.so` bridge |

---

## Building from Source

### Prerequisites
- **JDK 11+** (project compiles `classes9.dex` with `javac --release 11`)
- **Android SDK** (build-tools `34.0.0` & `36.0.0`, platform `android-34`)
- **Python 3.8+** with `Pillow`
- Base `vanilla-AyuGram-full-20261104.apk` and `exteraGram` reference files configured in `Tools/build_nfgram.py`

### Release Build & Sign Pipeline
```bash
python Tools/build_nfgram.py
```
Outputs (aligned with 16 KB page support via `zipalign -P 16` and signed):
- `NfGram-13.1.1-arm64.apk`
- `NfGram-13.1.1-universal.apk`
- `NfGram-13.1.1-telegramkey.apk`

Current release checksums are tracked in [sha256.txt](sha256.txt).

---

## License & Attribution

NfGram is licensed under the **GNU General Public License v3.0 (GNU GPLv3)**.

- **Telegram for Android**: Copyright (C) 2013–2026 Nikolai Kudashov, Telegram FZ-LLC — [https://github.com/DrKLO/Telegram](https://github.com/DrKLO/Telegram)
- **AyuGram**: Copyright (C) 2023–2026 Radolyn — [https://github.com/AyuGram/AyuGramAndroid](https://github.com/AyuGram/AyuGramAndroid)
- **exteraGram**: Copyright (C) 2021–2026 exteraSquad — [https://github.com/exteraSquad/exteraGram](https://github.com/exteraSquad/exteraGram)
- **NfGram Modifications**: Copyright (C) 2026 NothingFlare — GNU GPLv3.

See [LICENSE](LICENSE) for full terms.

---

# Русская версия

<div align="center">

# NfGram

**Бета** — активно развиваемый форк Telegram на базе **AyuGram 13.1.1 (72401)** с нативной библиотекой на Rust, оптимизациями скорости и батареи, движком Python-плагинов (Chaquopy), кастомизацией и перенесёнными функциями **exteraGram 13.2.2**.

[![База](https://img.shields.io/badge/Base-13.1.1%20(72401)-2b2b2b.svg?style=flat-square)](https://telegram.org)
[![Android](https://img.shields.io/badge/Android-8.0+--16-2b2b2b.svg?style=flat-square)](https://www.android.com)
[![Архитектура](https://img.shields.io/badge/Arch-arm64--v8a%20%7C%20armeabi--v7a-2b2b2b.svg?style=flat-square)]()
[![Rust](https://img.shields.io/badge/Native-Rust%20%2B%20C%2B%2B-2b2b2b.svg?style=flat-square)]()
[![Лицензия](https://img.shields.io/badge/License-GPL--3.0-2b2b2b.svg?style=flat-square)](LICENSE)

[Обзор](#обзор) • [Уведомление о форке](#уведомление-о-форке) • [Что уже есть](#что-уже-есть) • [Ограничения](#ограничения) • [Совместимость](#совместимость) • [Сборка из исходников](#сборка-из-исходников) • [Лицензия и авторство](#лицензия-и-авторство)

</div>

> [!WARNING]
> **Бета-версия:** приложение ещё недостаточно протестировано на всех устройствах и прошивках — возможны баги, вылеты и визуальные недочёты.

---

## Обзор

**NfGram** — независимый форк с открытым исходным кодом на базе **AyuGram 13.1.1 (72401)** и **Telegram для Android**. Объединяет интерфейс и часть функций **exteraGram 13.2.2** (чистый Java 11 в `classes9.dex` и хирургические DEX-патчи), нативное ядро на Rust (`libnfgram_rust.so` для `arm64-v8a`), исправления движка плагинов и оптимизации скорости, уведомлений и автономности.

---

## Уведомление о форке

> [!IMPORTANT]
> **NfGram является независимым форком [AyuGram](https://github.com/AyuGram/AyuGramAndroid) и [Telegram для Android](https://github.com/DrKLO/Telegram) с элементами из [exteraGram](https://github.com/exteraSquad/exteraGram).**
> - Распространяется под лицензией **GNU General Public License v3.0 (GNU GPLv3)**.
> - Не является официальным продуктом Telegram FZ-LLC, команды AyuGram или exteraSquad.
> - Доработки, Rust-модули, DEX-патчи и сопровождение — **NothingFlare**.
> - Баг-репорты и предложения направляются в этот репозиторий.

---

## Что уже есть

### Центр настроек и кастомизация (`Настройки NfGram`)
- Единая зелёная кнопка **NfGram** в настройках: **Настройки AyuGram**, **Настройки exteraGram**, **Настройки NfGram** (**Основные** / **Внешний вид**).
- Нативные диалоги в стиле Telegram/exteraGram (`NfGramDialogUi`: `AlertDialog$Builder`, `PopupUtils`, `Theme`, `CheckBox2`, `EditTextBoldCursor`) с автоматической поддержкой тёмной и светлой тем.
- Отдельные контурные иконки для каждого пункта в `Настройки NfGram`.
- Переключатели **Снег** (оверлей падающего снега) и **Шапка** (новогодняя шапочка в заголовке), оба выключены по умолчанию.
- Пункт **Свой текст** в «Внешний вид → Текст в заголовке».
- **Своя иконка приложения из галереи** (`NfGramCustomIcon`) в «Внешний вид → Иконки приложения».

### Перенесённые функции `exteraGram 13.2.2`
- **Экспорт сообщений в PNG (`NfGramMessageExport` + `NfGramPngWriter`)**:
  - До 60 видимых сообщений из чата (с учётом запрета пересылки и секретных чатов), потоковый PNG-энкодер (`Deflater`, `CRC32`, `FILTER_UP`).
  - Рендер закэшированных миниатюр фото/стикеров и плашек реакций, скрытие дат / имён / метки, светлая/тёмная тема, тап по сообщению (`Показать` → `Скрыть текст` → `Исключить`).
  - Отправка как Фото, Файл, прозрачный PNG-стикер 512px или сохранение в `Pictures/NfGram` / `Download/NfGram`.
- **Экспорт данных (`NfGramDataExport`)**:
  - Весь аккаунт (список диалогов) или история отдельного чата (SQLite `messages_v2` + опциональная докачка с сервера через `TLRPC$TL_messages_getHistory`).
  - Форматы `messages.html` и/или Telegram Desktop-совместимый `result.json`, выбор периода, лимита, папки (`Downloads` / `Documents` / своя подпапка), прогресс и отмена.
- **Быстрые меню (`NfGramQuickMenus`)**:
  - Долгое нажатие на скрепку (камера + 4 недавних фото + Медиа + PNG-экспорт) или эмодзи (5 недавних стикеров + Стикеры).
  - Перетаскивание без отпускания пальца (масштабирование `1.15x`, подъём, рамка, `CLOCK_TICK` хаптик и отправка при отпускании), каскадная анимация и подсветка без тяжёлого GPU blur.
- **Музыкальный плеер и 7 источников текстов (`NfGramMusicPlayer` + `NfGramLyrics`)**:
  - Bottom-sheet плеер, привязанный к `MediaController.getInstance().getPlayingMessageObject()`: миниатюра обложки, мягкий размытый фон из уменьшенной обложки и градиент по доминирующему цвету.
  - Пословная синхронизация (`LRC`, расширенный `LRC`, `YRC`, `TTML`), бэк-вокал, дуэты, перевод и романизация (+ транслитерация кириллицы).
  - 7 настраиваемых источников (включение и порядок): `LRCLIB`, `Deezer`, `NetEase Cloud Music`, `QQ Music`, `Better Lyrics`, `Binimum` и `lrcmux` (`https://api.lrcmux.dev/get`).
  - Встроенный фоновый зацикленный **видеошот Яндекс Музыки** без звука (`TextureView` + `MediaPlayer`, опциональный OAuth-токен).
- **Pill Stack (`NfGramPillStack`)**:
  - Компактная полоса живых API-виджетов над строкой папок в списке чатов.
  - `JsonPath` на `org.json`, HTTP-кэш, шаблоны (`{path|fixed:N|compact|sign|div:X}`, `{$now|until:YYYY-MM-DD}`), 6 шаблонов из коробки, эмодзи-иконки, условные правила цвета, ссылка или обновление по нажатию, перестановка `↑`/`↓`, полный редактор и импорт/экспорт JSON через буфер обмена.
- **Профиль, просмотрщик и медиа**:
  - Выбор стартовой вкладки профиля (`По умолчанию` / `Медиа` / `Общие группы`), цвета профиля, затухание фото, анимированный счётчик фото (`AnimatedTextDrawable`), редактор реакций (`ChatReactionsEditActivity`).
  - **Предпросмотр SVG** в чатах, общих медиа и `PhotoViewer`.
  - **Плашка качества для фото и видео** (`NfGramVideoQuality`) с прозрачным фоном в цвет шапки `PhotoViewer`: показывает `8K` / `4K` / `2K` / `Full HD` / `HD` / `SD` и точное разрешение в пикселях.
  - Исправлен просмотр исчезающих/секретных фото в полном разрешении (`SecretMediaViewer`).
- **Поле ввода, камера и планшетный режим**:
  - Калькулятор (`2+2=`, `*`, `:`, степени `2³`) и **часовые пояса по городу/стране** (включены по умолчанию).
  - Широкоугольный старт кружков, `CameraLensStops` (5x) и дуал-камера (`tryBindConcurrentCameras`, `CameraActiveLens`, `CameraLensSwitcher`).
  - Режим планшета в широких окнах и split-screen (`AndroidUtilities.isTabletTwoPane`).

### Rust и движок Python-плагинов
- **`libnfgram_rust.so` (`arm64-v8a`)**: 18 прямых `ACC_NATIVE`-привязок из `classes.dex` (MD5/SHA-256/hex, проверки DH-чисел, эмодзи, gzip, SVG, Opus, апдейтер, очистка памяти).
- **Chaquopy + `libnfgram_hook.so`**: `plugins_pysdk 1.4.6.5` с правками под `13.1.1`, 10 forwarding-методов в `JniBridgeBindings`, ленивая инициализация, кэширование импортов, защита парсера метаданных, убран бесконечный цикл повторов, подтверждение при неполном анализе плагина (`PluginAnalysisSection.getMaxSeverity`).

### Скорость, батарея, уведомления и стабильность
- **Скорость загрузки и отправки медиа**: `FileLoadOperation` (8 соединений, бюджет 16 МБ, 512 КБ / 8 запросов), `DownloadRequestPacer` (50 мс → 3 мс), `FileUploadOperation` (чанк от 256 КБ, окно 2048 КБ).
- **Уведомления и фон**: подавлен `native_pauseNetwork` (обновление сообщений в фоне), `startPushService` / `isPushConnectionEnabled = true`, мгновенный `NotificationsService.startForeground`, снят лимит 7 диалогов на пакет уведомлений, `NotificationAvatars` с инициалами и защитой код-паролем.
- **Плавность и батарея**: отключён тяжёлый GPU blur (`useNewBlur`, `chatBlurEnabled`, `photoViewerBlur`, `drawActionBarShadow`), кэш `RecyclerView` увеличен `2 -> 7`, фиксация частоты кадров (`screenMaxRefreshRate`), пауза тяжёлых анимаций при скролле, `LOGS_ENABLED = false`, подавлен `KeepAliveJob`, защита `LiteMode.onFlagsUpdate`, калибровка датчика приближения (2.0 см / 35°).
- **Стабильность**: подавлены ложные `OutOfMemoryError`-бомбы (`CleanUpTask` / `QueueFile`), ложные `SIGSEGV` (`NativeCrashHandler`) и анти-ребренд заглушки.
- **Возможности AyuGram**: режим призрака, история удалённых/изменённых сообщений, обход запрета скриншотов.

---

## Ограничения

- **Базовый APK остаётся `13.1.1 (72401)`**: системные изменения самого upstream `Telegram 13.2.2`, `libtmessages.49.so`, `resources.arsc`, `Monet` и виджеты в сообщениях (`WidgetMedia` / `WidgetSandboxMessage`) появятся только при перебазировании на ванильный `AyuGram 13.2.2`.
- **Прогрессивный blur шапки и живой blur меню** намеренно отключены ради 120 Гц и батареи.
- **Закрытые серверные части плагинов `exteraGram`** (отдельное обновление анализатора и ограничение `hasReplied`) отсутствуют в публичном репозитории.
- Облегчённые порты в `classes9.dex` не включают Spotify Canvas, `ThemeBind`/Room/drag-n-drop сортировку пальцем в Pill Stack, системный SAF-выбор папки в экспорте и докачку некэшированных медиа при экспорте в PNG.

---

## Совместимость

| Параметр | Поддержка | Примечания |
| :--- | :--- | :--- |
| **Android OS** | Android 8.0 (API 26) – Android 16 (API 36) | `compileSdkVersion=36` |
| **Архитектуры** | `arm64-v8a` (рекомендуется), `armeabi-v7a` | `libnfgram_rust.so` и `libnfgram_hook.so` поставляются под `arm64-v8a` |
| **Безопасность** | Код-пароль, биометрия, PIN | Android KeyStore |
| **Python** | Chaquopy (`plugins_pysdk 1.4.6.5`) | Изолированный рантайм с мостом `libnfgram_hook.so` |

---

## Сборка из исходников

### Требования
- **JDK 11+** (для компиляции `classes9.dex` с `javac --release 11`)
- **Android SDK** (build-tools `34.0.0` и `36.0.0`, платформа `android-34`)
- **Python 3.8+** и `Pillow`
- Базовый `vanilla-AyuGram-full-20261104.apk` и пути к исходникам в `Tools/build_nfgram.py`

### Запуск сборки
```bash
python Tools/build_nfgram.py
```
Подписанные и выровненные (`zipalign -P 16`) артефакты:
- `NfGram-13.1.1-arm64.apk`
- `NfGram-13.1.1-universal.apk`
- `NfGram-13.1.1-telegramkey.apk`

Актуальные SHA-256 суммы хранятся в [sha256.txt](sha256.txt).

---

## Лицензия и авторство

NfGram распространяется под лицензией **GNU General Public License v3.0 (GNU GPLv3)**.

- **Telegram для Android**: Copyright (C) 2013–2026 Nikolai Kudashov, Telegram FZ-LLC — [https://github.com/DrKLO/Telegram](https://github.com/DrKLO/Telegram)
- **AyuGram**: Copyright (C) 2023–2026 Radolyn — [https://github.com/AyuGram/AyuGramAndroid](https://github.com/AyuGram/AyuGramAndroid)
- **exteraGram**: Copyright (C) 2021–2026 exteraSquad — [https://github.com/exteraSquad/exteraGram](https://github.com/exteraSquad/exteraGram)
- **Модификации NfGram**: Copyright (C) 2026 NothingFlare — GNU GPLv3.

Полный текст лицензии — в файле [LICENSE](LICENSE).
