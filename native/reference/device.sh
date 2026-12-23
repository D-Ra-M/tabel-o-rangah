#!/usr/bin/env bash
# Run only on an isolated emulator, from the repository root.
set -euo pipefail
adb install -r downloads/Tabel-3.7.apk
cd native
mkdir -p app/build/reports
adb logcat -s TabelBench:I > app/build/reports/photo-memory.txt &
logger=$!
trap 'kill "$logger" 2>/dev/null || true' EXIT
./gradlew connectedDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
aapt="$ANDROID_HOME/build-tools/35.0.0/aapt"
TABEL_APP_ID=$("$aapt" dump badging app/build/outputs/apk/debug/app-debug.apk | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
test -n "$TABEL_APP_ID"
export TABEL_APP_ID
for target in "ru.dram.tabel/ru.dram.tabel.MainActivity" "$TABEL_APP_ID/ru.dram.tabel.nativeapp.MainActivity"; do
    adb shell pm path "${target%/*}" | grep 'package:'
    adb shell am start -W -n "$target" | grep "Status: ok"
done
mkdir -p app/build/reports/screens
adb logcat -d -s TabelBench:I > app/build/reports/storage-comparison.txt
for mode in no yes; do
    adb shell cmd uimode night "$mode"
    adb shell am force-stop "$TABEL_APP_ID"
    adb shell am start -W -n "$TABEL_APP_ID/ru.dram.tabel.nativeapp.MainActivity"
    for attempt in {1..15}; do
        adb shell uiautomator dump /sdcard/alpha.xml
        if adb exec-out cat /sdcard/alpha.xml | grep "Главная" >/dev/null; then
            adb exec-out screencap -p > "app/build/reports/screens/night-$mode.png"
            break
        fi
        sleep 1
    done
    test -s "app/build/reports/screens/night-$mode.png"
done
adb install -r app/build/outputs/apk/rc/app-rc.apk
adb shell am start -W -n "$TABEL_APP_ID/ru.dram.tabel.nativeapp.MainActivity"
python3 reference/restart.py
