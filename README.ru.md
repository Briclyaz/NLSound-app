<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/banner-dark.svg" />
  <source media="(prefers-color-scheme: light)" srcset=".github/assets/banner-light.svg" />
  <img alt="NLSound — Студия системного аудио и Dolby Atmos DAX3 для Android с Root" src=".github/assets/banner-dark.svg" width="100%" />
</picture>

<br />
<br />

[English](README.md) · **Русский**

<p>
  <a href="https://github.com/Briclyaz/NLSound-app/actions/workflows/verify-android.yml">
    <img src="https://img.shields.io/github/actions/workflow/status/Briclyaz/NLSound-app/verify-android.yml?branch=main&style=flat-square&label=CI%20Build" alt="CI Build" />
  </a>
  <a href="https://github.com/Briclyaz/NLSound-app/releases">
    <img src="https://img.shields.io/github/v/release/Briclyaz/NLSound-app?include_prereleases&style=flat-square&color=FF6B35" alt="Последний релиз" />
  </a>
  <img src="https://img.shields.io/badge/Android-12%2B%20(API%2031%2B)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 12+" />
  <img src="https://img.shields.io/badge/ABI-arm64--v8a-1C1C23?style=flat-square" alt="arm64-v8a" />
  <img src="https://img.shields.io/badge/Root-Magisk%20%7C%20KernelSU%20%7C%20APatch-5D528F?style=flat-square" alt="Root-менеджеры" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square" alt="Лицензия GPL-3.0" />
  </a>
  <a href="https://t.me/nlsound_team">
    <img src="https://img.shields.io/badge/Telegram-%40nlsound__team-26A5E4?style=flat-square&logo=telegram&logoColor=white" alt="Telegram-канал" />
  </a>
  <a href="https://t.me/nlsound_support">
    <img src="https://img.shields.io/badge/Support-%40nlsound__support-00677D?style=flat-square&logo=telegram&logoColor=white" alt="Поддержка в Telegram" />
  </a>
</p>

<p>
  <a href="#почему-nlsound">Почему NLSound</a> ·
  <a href="#возможности">Возможности</a> ·
  <a href="#архитектура">Архитектура</a> ·
  <a href="#установка">Установка</a> ·
  <a href="#сборка-из-исходников">Сборка</a> ·
  <a href="ROADMAP.ru.md">Дорожная карта</a> ·
  <a href="#благодарности">Благодарности</a>
</p>

</div>

---

## Почему NLSound?

**NLSound** заменяет «слепые» прошиваемые ZIP-модули единой **аппаратно-осведомлённой студией системного звука и Dolby Atmos DAX3** для Android-устройств с Root-правами.

Вместо перезаписи вендорных файлов наугад приложение динамически сканирует ваши реальные аудиокодеки, усилители SmartPA, ALSA-контролы `tinymix`, системные XML-конфиги, калибровки ACDB и бинарные ELF64-библиотеки Dolby — отсекает неподдерживаемые опции, показывает параметры, уже реализованные в прошивке, выводит точный unified diff до применения и проверяет реальный аудиотракт после.

- **Никакого хардкода — только реальное железо:** динамическое сканирование `/vendor`, `/odm`, `/system_ext`, узлов ALSA и нативный ARM64 ELF/DEX-анализатор (`Overridify`) отделяют реально работающие параметры от плацебо-пропов.
- **Один единый модуль — ноль конфликтов:** патчинг системного аудио и встроенная DSP-студия **DaxTune Dolby Atmos DAX3** работают внутри одного systemless-модуля (`/data/adb/modules/nlsound_engine`) с активным обнаружением конфликтов (старый `NLSound`, отдельный `zz_daxtune_overlay`, `AML`).
- **Прозрачность до применения и полный откат после:** предпросмотр точного diff, криптографические бэкапы **Golden Stock (SHA-256)**, журнал транзакций Room с отменой/восстановлением, **Bootloop Guard** и **Integrity Guard** (защита от стороннего вмешательства и перебазирование после OTA).
- **Безопасные лимиты по умолчанию:** потенциально опасные для железа настройки (снятие лимитов усиления RX/TX, Dolby Speaker Regulator, сырые дампы) скрыты за явным включением **«Режима эксперта»**.

---

## Возможности

### Движок системного аудио
| Направление | Что умеет |
| :--- | :--- |
| **Аппаратное усиление (RX/TX)** | Цифровое усиление в реальных границах обнаруженного кодека/усилителя (безопасные лимиты по умолчанию; полный диапазон — в Режиме эксперта). |
| **Аудиотракт и PCM** | Настройка разрядности и частоты дискретизации вывода, Direct PCM, качество ресемплера AudioFlinger, обход DRC/лимитера, фильтр 4 Hz HPF. |
| **ALSA `tinymix`** | Встроенная утилита `libtinymix_ext.so` разворачивается в `$MODDIR/bin/tinymix_ext`, применяется на лету, закрепляется на автозагрузке и проверяется в диагностике. |
| **USB ЦАП и Bluetooth** | Исправление маршрутизации микрофона при подключении USB DAC (с плиткой в шторке) и оптимизация Bluetooth A2DP. |
| **OEM-эффекты и ACDB** | Точечное урезание или полный обход OEM-эффектов (с явным предупреждением о совместимости с Dolby), шаги громкости медиа, скрытые флаги прошивки и загрузка ACDB-калибровок через GitHub CDN без лимитов API. |
| **Аудит соответствия прошивки (1:1)** | По каждому твику видно, что уже настроено самой прошивкой, а что реально патчится приложением. |

### Встроенная студия Dolby Atmos DAX3
- **Предпрослушивание в реальном времени:** живой AudioEffect-превью до сохранения без потерь в XML (`systemless`-оверлей или прямое сохранение в SQLite, автоследование за аудиовыходом, синхронизация системных профилей).
- **Точная эквализация:** 20-полосный графический эквалайзер (GEQ), **77-бинный гибридный QMF Complex EQ** (10-полосный параметрический EQ, рисование кривой пальцем, импорт AutoEQ / EqualizerAPO, выравнивание фазы и задержки), Intelligent EQ (IEQ) и Audio Optimizer.
- **Полный набор DSP-модулей:** Bass Enhancer, Virtual Bass, многополосный DRC (MBDRC), Dynamics & Volume Modeler (включая `peak-value`), Stage Radar, Sibilance Suppressor и **Speaker Regulator** *(Режим эксперта)*.
- **ELF64-верификация пропов Dolby:** нативный сканер отличает реально читаемые библиотеками системные свойства Dolby от неактивных «пустышек».
- **Пресеты и быстрые плитки:** кросс-девайсный импорт/экспорт JSON-профилей, настраиваемая сетка быстрых переключателей и плитки Quick Settings.

### Живая диагностика и Центр безопасности
- **Телеметрия аудиотракта в реальном времени:** проверка выравнивания AudioFlinger (bit-perfect против ресемплинга), активные AudioEffects, потоки ALSA/USB, состояние Bluetooth A2DP, индикатор проверки `tinymix`, статус стека Dolby и захват `param.tee`.
- **Экспорт Support Pack:** сборка диагностического ZIP-архива в одно касание (`hardware_profile.json`, `audio_flinger.txt`, `audio_policy.txt`, `tinymix_contents.txt`, `dolby_environment.txt`, отфильтрованные `dmesg`/`logcat`, скрипты модуля) с отправкой через системное меню и сохранением в `/sdcard/Download/NLSound/`.
- **Криптографическое восстановление:** эталонные бэкапы **Golden Stock (SHA-256)** и Dolby OEM Stock, лента транзакций Room с diff и откатом, пересборка с нуля (Clean Rebuild), сторожевой таймер **Bootloop Guard**, **Integrity Guard** (ремонт / слияние AML / перебазирование после OTA), отдельный сброс Dolby и полный откат в сток.

### Интерфейс и локализация
- Нативный интерфейс на **Jetpack Compose** и **Material 3 Expressive**: адаптация под смартфоны и планшеты, студия тем (Midnight Coral, Warm Tube, Studio Monochrome, Dynamic Color), предиктивный жест «Назад» и настраиваемый тактильный отклик.
- Встроенное переключение языка на лету: **Русский (`ru`)**, **English (`en`)** и **简体中文 (`zh-CN`)**.

---

## Архитектура

Приложение построено на модульной архитектуре Kotlin (`:app`, `:core:audio-engine`, `:core:dax-model`, `:core:root-engine`) и работает через единый UID-0 Binder root-сервис на базе `libsu`.

```mermaid
flowchart LR
    UI["Compose UI (:app)\nСистемное аудио · Dolby DAX3 · Диагностика · Безопасность"]
    AE["Audio Engine (:core:audio-engine)\nСкан железа · Патчи XML/Tinymix · Diff"]
    DM["DAX Model (:core:dax-model)\nРеестр DAX3 · 77-bin QMF · Уровни риска"]
    RE["Root Engine (:core:root-engine)\nUID-0 Binder сервис · Integrity & Rollback"]
    OV["Сканер Overridify\nliboverridify_scan.so (ELF64 / DEX)"]
    MOD["Единый systemless-модуль\n/data/adb/modules/nlsound_engine"]
    SYS["Аудиостек Android\nAudioFlinger · ALSA tinymix_ext · Dolby DAX3 HAL"]

    UI --> AE
    UI --> DM
    AE --> RE
    DM --> RE
    RE --> OV
    RE --> MOD
    MOD --> SYS
    RE -. "SHA-256 Golden Stock\nи журнал Room" .-> UI
```

**Единый контракт файловой системы:**
- Systemless-модуль: `/data/adb/modules/nlsound_engine`
- Состояние и эталонные бэкапы Golden Stock: `/data/adb/nlsound_state`

---

## Требования

| Параметр | Поддержка |
| :--- | :--- |
| **Версия Android** | Android 12+ (`minSdk 31`, `targetSdk 36`) |
| **Архитектура** | `arm64-v8a` |
| **Root-менеджер** | Magisk, KernelSU или APatch (обязательный доступ UID-0) |
| **Студия Dolby Atmos** | Опционально — активируется автоматически при обнаружении вендорного стека Dolby DAX3 |

---

## Установка

1. Скачайте свежий подписанный APK из [GitHub Releases](https://github.com/Briclyaz/NLSound-app/releases) или Telegram-канала [@nlsound_team](https://t.me/nlsound_team).
2. Установите APK и выдайте **Root-права** при первом запуске.
3. Дождитесь завершения первичного сканирования железа и автоматического создания бэкапа **Golden Stock**.
4. *(Рекомендуется)* Если ранее стояли старый `NLSound`, отдельный `DaxTune` (`zz_daxtune_overlay`) или `AML`, воспользуйтесь подсказкой **Integrity Guard** для чистой миграции на единый оверлей `nlsound_engine`.
5. Выберите нужные параметры, проверьте diff-предпросмотр, примените изменения и перезагрузите устройство (либо выполните горячий перезапуск Audio HAL там, где это поддерживается).

> [!CAUTION]
> NLSound изменяет системную маршрутизацию звука, цифровые усиления и аппаратные лимиты Dolby с правами root. Всегда проверяйте diff перед применением, не включайте **Режим эксперта** без понимания пределов ваших динамиков/усилителя и тестируйте изменения на низкой громкости.

---

## Сборка из исходников

Проект использует современный стек Android/Kotlin (версии зафиксированы в [`gradle/libs.versions.toml`](gradle/libs.versions.toml) и проверены в [`.github/actions/setup-android-build/action.yml`](.github/actions/setup-android-build/action.yml)).

### Необходимое окружение
- **JDK 26** (Eclipse Temurin 26)
- **Android SDK** с платформой `android-37.2` и `build-tools;38.0.0-rc1`

### Команды сборки и тестов
```bash
# Прогон unit-тестов всех модулей (:app, :core:audio-engine, :core:dax-model, :core:root-engine)
./gradlew test testDebugUnitTest

# Сборка debug APK
./gradlew :app:assembleDebug

# Быстрая релизная сборка с debug-подписью (без R8-минификации)
./gradlew :app:assembleReleaseFast

# Полноценная release-сборка (подпись через keystore.properties или переменные окружения SIGNING_*)
./gradlew :app:assembleRelease
```

---

## Дорожная карта (Roadmap)

Подробный инженерный план развития с архитектурой, политикой приватности и чеклистами находится в **[`ROADMAP.ru.md`](ROADMAP.ru.md)** ([English version](ROADMAP.md)).

| Этап | Фокус | Ключевые изменения |
| :--- | :--- | :--- |
| **v2.1** | Мастер настройки, безопасность и прозрачность | Строгий однократный Setup Wizard при холодном старте, интерактивный гид по установщику, обязательный дисклеймер с ручным вводом (`Понятно` / `I understand` / `我明白`), закрытие `DolbyPropsSection` за Режимом эксперта и добровольная privacy-first телеметрия без Google/Firebase SDK с предпросмотром JSON. |
| **v2.2** | Дашборд Dolby и защита от опасных опций | Кураторский блок реально полезных фишек на главном экране Dolby (`peak-value`, Leveler, Bass/Virtual Bass, Dialogue/Sibilance, Optimizer/PEQ) + двухступенчатые предупреждения о риске сжечь динамик и постоянный красный баннер при отключении Regulator или Speaker Distortion/Clipping Protection. |
| **v2.3** | Ручной Tinymix Manager (Режим эксперта) | Полноценный редактор ALSA на базе встроенного `libtinymix_ext.so` строго в Режиме эксперта: выбор звуковой карты `-D`, поиск и фильтры, живые редакторы `INT`/`BOOL`/`ENUM`/`BYTE`, явное закрепление в `service.sh`, diff от стока и откат через Центр безопасности. |
| **v2.4** | Аудио-дампы и «Добровольная помощь» | Сбор полного аудио-дампа устройства в ZIP и отправка в 1 клик через защищённый Cloudflare Worker в [`@nlsound_support`](https://t.me/nlsound_support) + динамический `contributors.json` на GitHub для раздела **«Добровольная помощь»** внутри приложения. |

---

## Сообщество и поддержка

- **Релизы и новости:** [t.me/nlsound_team](https://t.me/nlsound_team)
- **Поддержка и отправка дампов:** [t.me/nlsound_support](https://t.me/nlsound_support)
- **Баг-репорты и предложения:** [GitHub Issues](https://github.com/Briclyaz/NLSound-app/issues)

При обращении по проблемам со звуком прикладывайте **Support Pack ZIP** (*Диагностика → Экспорт Support Pack*).

---

## Благодарности

NLSound опирается на труд open-source сообщества Android-разработчиков:

- **[DaxTune](https://github.com/pohorg43/daxtune)** от `pohorg43` (`GNU GPL-3.0`) — соавторство и основа встроенной DSP-студии Dolby Atmos DAX3, реестра параметров и 77-бинного QMF Complex EQ.
- **[Overridify](https://github.com/pohorg43/Overridify)** от `pohorg43` (`GNU GPL-3.0`) — нативный ARM64 ELF64/DEX-сканер системных свойств (`liboverridify_scan.so`).
- **[libsu](https://github.com/topjohnwu/libsu)** от `topjohnwu` (`Apache-2.0`) — фреймворк root-оболочки и UID-0 Binder-сервиса.
- **[NLSound Legacy](https://github.com/briclyaz/nlsound)** — оригинальный Magisk-модуль, из которого вырос NLSound v2.0.
- **TinyALSA / `libtinymix_ext`** — расширенная нативная утилита ALSA-микшера для точной диагностики и настройки контролов.

---

## Лицензия

Проект распространяется под лицензией **GNU General Public License v3.0** — подробности в файле [`LICENSE`](LICENSE).

Приложение предоставляется «КАК ЕСТЬ» (*AS IS*), без каких-либо гарантий. Всю ответственность за изменения на устройстве пользователь несёт самостоятельно.
