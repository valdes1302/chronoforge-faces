<div align="center">

<img src="docs/banner_chronoforge.png" alt="ChronoForge Banner" width="760" />

# ChronoForge

**Персональный хаб и коллекция кастомных циферблатов для Wear OS 6 (OnePlus Watch 4)**  
на базе **Watch Face Format v4** и **Watch Face Push API**

![Wear OS 6](https://img.shields.io/badge/Wear%20OS-6.0%20(API%2036)-1FE3C6?style=for-the-badge&logo=wearos&logoColor=black)
![WFF v4](https://img.shields.io/badge/Watch%20Face%20Format-v4-0E6CCC?style=for-the-badge)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Target](https://img.shields.io/badge/Display-466×466%20OLED-111418?style=for-the-badge)

</div>

---

## О проекте

**ChronoForge** — это автономная связка из приложения-каталога на смартфон (`:phone`), лёгкого приёмника на часы (`:wear`) и коллекции декларативных циферблатов (`hasCode="false"`), которые работают максимально экономично благодаря нативному рендерингу Wear OS 6 и поддержке гибридного сопроцессора.

- **Без `adb` и ПК при смене тем:** новые циферблаты и обновления подтягиваются напрямую из `catalog.json` на GitHub и отправляются на часы по Bluetooth за пару секунд.
- **Интерактивный предпросмотр:** прямо на телефоне можно открыть любой циферблат в крупном формате и перелистать все его цветовые схемы и режим Always-On Display перед установкой.
- **Публикация в 1 команду:** скрипт `publish.ps1` сам прогоняет свежие release APK через официальный Google `validator-push-cli`, обновляет токены, пересобирает `catalog.json` и пушит изменения на GitHub.

---

## Коллекция циферблатов

### 1. Retro LCD Full (v5)
Полноэкранный ретро-циферблат с кастомным 7-сегментным шрифтом (с полной поддержкой кириллицы `А–Я, Ё`), крупными цифрами, ручным переключателем языка дня недели (**RU / EN / Авто**), 4 темами LCD + экономичным AOD и **5 настраиваемыми слотами виджетов** (3 основных с авто-центрированием и иконками + 2 дополнительных сверху и снизу).

<div align="center">
  <img src="docs/showcase_retro_lcd.png" alt="Retro LCD Full Preview" width="820" />
</div>

### 2. Электроника Ретро
Классический советский ретро-стиль с прямым жирным 7-сегментным шрифтом, 24-часовым внешним кольцом, живым индикатором дня недели (`ПН–ВС` с подсвечивающимся треугольником), 4 настраиваемыми слотами, живыми счётчиками шагов/пульса/заряда и **6 цветовыми схемами** (*Оригинал Песок, Олива, Янтарь, Бирюза EL, Рубин, Титан OLED*).

<div align="center">
  <img src="docs/showcase_elektronika.png" alt="Elektronika Retro Preview" width="820" />
</div>

---

## Структура репозитория

| Папка / Файл | Назначение |
| :--- | :--- |
| `phone/` | Приложение **ChronoForge** для Android (Jetpack Compose, Material 3 Dark, синхронизация с GitHub, галерея расцветок). |
| `wear/` | Компаньон **ChronoForge** для Wear OS 6 (`androidx.wear.watchfacepush:watchfacepush:1.0.0`, приём APK по `ChannelClient`). |
| `watchface_casio_a168/` | Модуль циферблата **Retro LCD Full** (WFF v4 + кастомный кириллический шрифт `casio_7seg.ttf`). |
| `watchface_elektronika/` | Модуль циферблата **Электроника Ретро** (WFF v4 + жирный прямой шрифт `elektronika_7seg.ttf`). |
| `previews/` | Отдельные PNG-превью всех цветовых вариантов для экрана предпросмотра на телефоне. |
| `catalog.json` | Живой манифест каталога (ссылки на `.apk`, превью, варианты тем и validation tokens). |
| `publish.ps1` | Скрипт автоматической валидации и публикации обновлений на GitHub в 1 команду. |

---

## Быстрое обновление каталога

1. Внеси правки в нужный модуль циферблата в **Android Studio** (SDK 36) и подними `versionCode` в `build.gradle.kts`.
2. Собери release APK:
   ```bash
   gradle :watchface_casio_a168:assembleRelease :watchface_elektronika:assembleRelease
   ```
3. Запусти авто-публикацию:
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\publish.ps1
   ```
4. Открой **ChronoForge** на телефоне → **Обновить** → выбери циферблат → **Установить на часы**.

---

<div align="center">

**Developed by Blacklavilas & Gemini**

</div>
