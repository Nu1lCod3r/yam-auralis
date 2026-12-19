<div align="center">

# Auralis

**Альтернативный клиент Яндекс Музыки для Android в стиле Material 3 Expressive**  
FckCensor · SoundCloud · Моя волна · 10-полосный EQ · Адаптивные виджеты

[![Release](https://img.shields.io/github/v/release/Nu1lCod3r/yam-auralis?style=for-the-badge&color=8B5CF6&label=Release)](https://github.com/Nu1lCod3r/yam-auralis/releases/latest)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#требования)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](ya-m3-player)
[![Downloads](https://img.shields.io/github/downloads/Nu1lCod3r/yam-auralis/total?style=for-the-badge&color=0EA5E9&label=Downloads)](https://github.com/Nu1lCod3r/yam-auralis/releases)

<br />

<a href="https://github.com/Nu1lCod3r/yam-auralis/releases/latest">
  <img src="https://img.shields.io/badge/Скачать_Auralis.apk-последняя_версия-6D28D9?style=for-the-badge&logo=android&logoColor=white" alt="Скачать APK" />
</a>

</div>

---

> Приложение было полностью вайбкожено чисто ради спортивного интереса. Начиная с `v1.5.3`, весь исходный код открыт и лежит в папке [`ya-m3-player/`](ya-m3-player).

## Скриншоты

<p align="center">
  <img src="screenshots/wave.jpg" width="185" alt="Моя волна" />
  <img src="screenshots/player.jpg" width="185" alt="Плеер" />
  <img src="screenshots/collection.jpg" width="185" alt="Коллекция" />
  <img src="screenshots/playlists.jpg" width="185" alt="Плейлисты ЯМ" />
</p>

<p align="center">
  <img src="screenshots/landscape.jpg" width="440" alt="Горизонтальный режим и текст" />
  &nbsp;&nbsp;
  <img src="screenshots/quote.jpg" width="210" alt="Карточка цитаты" />
</p>

<p align="center">
  <img src="screenshots/widgets.jpg" width="240" alt="Виджеты 2x2, 4x1 и 4x2" />
  &nbsp;&nbsp;
  <img src="screenshots/settings.jpg" width="215" alt="Настройки" />
</p>

## Возможности

| Раздел | Что внутри |
| --- | --- |
| **Моя волна** | Секторное колесо настроений (плюс режимы «Капсулы» и «Скрыто»), 8 фонов на выбор (волны, живой 24-полосный FFT-эквалайзер, частицы, кольца, неоновая сетка, северное сияние, звёздный варп, выкл), волна по треку и исполнителю, авто-продолжение волной после трека из поиска. |
| **FckCensor + SoundCloud** | Восстановление удалённых и зацензуренных треков, локальные подмены, поиск и прослушивание нерелизнутых треков с SoundCloud, отдельный плейлист лайков SoundCloud, значки источника на обложках. |
| **Звук** | Бесшовный кроссфейд с наслоением треков, 10-полосный эквалайзер (`60..16k`, уровень, 19 пресетов), скорость и тональность (`Slowed` / `Nightcore`), таймер сна с плавным затуханием, автозапуск при подключении наушников. |
| **Коллекция и офлайн** | Поиск и сортировка в «Мне нравится», двусторонняя синхронизация плейлистов Яндекс Музыки, скачивание треков/альбомов/плейлистов (включая SoundCloud), умный автокеш последних 50 треков. |
| **Виджеты и Android Auto** | 3 фиксированных виджета (`2×2`, `4×1`, `4×2` с лайком) с автопалитрой из обложки + поддержка Android Auto. |
| **Кастомизация** | Material You, цвета из обложки, AMOLED-чёрная тема, формы обложек (`Squircle` / квадрат / круг), стили прогресс-бара, шеринг карточек с цитатами из текста, экспорт/импорт настроек, встроенный автоапдейтер. |

## Установка

1. Скачайте `Auralis.apk` со страницы [Releases](https://github.com/Nu1lCod3r/yam-auralis/releases/latest).
2. Установите APK на устройство — встроенный апдейтер сам уведомит о выходе новых версий.

## Сборка из исходников

```bash
cd ya-m3-player
./gradlew assembleRelease
```

Готовый APK появится в `ya-m3-player/app/build/outputs/apk/release/app-release.apk`.

## Требования

- Android 8.0+ (Material You и размытие фона — Android 12+).
- Аккаунт Яндекс Музыки.
