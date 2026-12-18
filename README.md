# Табель о рангах · Android 1.0 Alpha 2

Ветка `develop-1.0` содержит нативный проект для Android 8.0 и новее. Нажмите «Попробовать рейтинг», чтобы добавлять оценки и смотреть, как меняются баллы и места. Пример сбрасывается при выходе. Настройки оформления сохраняются на устройстве. Создание и хранение своих таблиц запланированы на следующие этапы.

## Сборка

Откройте каталог [native](native) в Android Studio. Для командной строки нужны JDK 17, Android SDK Platform 35, Build Tools 35.0.0 и Platform Tools. Для сравнительных тестов нужен Node.js 20 или новее в PATH. Задайте ANDROID_HOME. Первая сборка загружает зависимости.

```sh
cd native
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug detekt assembleDebugAndroidTest
./gradlew connectedDebugAndroidTest
```

Последняя команда требует запущенного эмулятора или устройства. APK записывается в `native/app/build/outputs/apk/debug/app-debug.apk`. Для автоматического форматирования выполните `./gradlew detekt -Pformat`.

Сборка «Табель · Альфа» использует отдельный идентификатор `ru.dram.tabel.nativeapp.dev`. Устанавливайте обновления из одного источника. Локальная сборка и разные запуски GitHub Actions могут использовать разные отладочные ключи.

## Документация

- [Состояние этапов и сценарии приёмки](native/README.md)
- [Экраны версии 3.7](native/reference/screens)
- [Контрольные результаты расчётов](native/reference/golden.json)
- [Код исходной версии по тегу v3.7](https://github.com/D-Ra-M/tabel-o-rangah/tree/v3.7) и [инструкция к ней](REFERENCE-3.7.md)

Каталоги android, assets, downloads и сценарий ci.yml относятся к 3.7. Исходники новой версии находятся в native, её проверки описаны в native.yml. Перенос базы из 3.7 исключён из плана.
