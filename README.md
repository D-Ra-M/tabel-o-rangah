# Табель о рангах · Android 1.0.5

[Скачать APK](https://github.com/D-Ra-M/tabel-o-rangah/raw/refs/heads/main/downloads/Tabel-1.0.5.apk) · [Релиз](https://github.com/D-Ra-M/tabel-o-rangah/releases/latest)

**Чистая установка.** Удалите прежнюю версию перед установкой 1.0.5. При удалении будут потеряны локальные данные.

Приложение для Android 8.0 и новее. Создавайте таблицы, добавляйте участников и фотографии, задавайте баллы для всех таблиц или отдельно для каждой. Данные хранятся на устройстве. Для резервного копирования откройте настройки и выберите «Сохранить архив».

## Сборка

Откройте каталог [native](native) в Android Studio. Для командной строки нужны JDK 17, Android SDK Platform 37, Build Tools 36.0.0 и Platform Tools. Для сравнительных тестов нужен Node.js 20 или новее в PATH. Задайте ANDROID_HOME. Первая сборка загружает зависимости.

```sh
cd native
./gradlew assembleDebug assembleRelease
./gradlew testDebugUnitTest lintDebug detekt assembleDebugAndroidTest
./gradlew connectedDebugAndroidTest
```

Последняя команда требует эмулятора или устройства. Файл для подписи находится в `native/app/build/outputs/apk/release/app-release-unsigned.apk`. Ключ подписи хранится отдельно от репозитория.

## Документация

- [Состояние этапов и сценарии приёмки](native/README.md)
- [Контрольные результаты расчётов](native/reference/golden.json)
