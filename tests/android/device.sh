#!/bin/bash
# Test emulator only. Install, open the encrypted catalog, stop and reopen.
set -euo pipefail
app=ru.dram.tabel
for attempt in 1 2; do
    adb install -r "$1"
    adb shell am start -W -n "$app/.MainActivity"
    ready=false
    for _ in {1..15}; do
        adb shell uiautomator dump /sdcard/tabel.xml
        if adb exec-out cat /sdcard/tabel.xml | grep -E 'Главная|Создать' >/dev/null; then
            ready=true
            break
        fi
        sleep 1
    done
    "$ready"
    adb shell input keyevent KEYCODE_HOME
    adb shell am force-stop "$app"
done
