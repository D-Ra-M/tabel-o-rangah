#!/usr/bin/env bash
# Run only on an isolated emulator, from the repository root.
set -euo pipefail
adb install -r downloads/Tabel-3.7.apk
cd native
./gradlew connectedDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
for id in ru.dram.tabel ru.dram.tabel.nativeapp.dev; do
    adb shell pm path "$id" | grep 'package:'
    adb shell am start -W -n "$id/${id%.dev}.MainActivity" | grep "Status: ok"
done
mkdir -p app/build/reports/screens
for mode in no yes; do
    adb shell cmd uimode night "$mode"
    adb shell am force-stop ru.dram.tabel.nativeapp.dev
    adb shell am start -W -n ru.dram.tabel.nativeapp.dev/ru.dram.tabel.nativeapp.MainActivity
    for attempt in {1..15}; do
        adb shell uiautomator dump /sdcard/alpha.xml
        if adb exec-out cat /sdcard/alpha.xml | grep 'Таблиц пока нет' >/dev/null; then
            adb exec-out screencap -p > "app/build/reports/screens/night-$mode.png"
            break
        fi
        sleep 1
    done
    test -s "app/build/reports/screens/night-$mode.png"
done
# Open the sample by its accessible text on any emulator density.
python3 - <<'PY'
import re
import subprocess
from xml.etree import ElementTree

tree = ElementTree.fromstring(subprocess.check_output(['adb', 'exec-out', 'cat', '/sdcard/alpha.xml']))
button = tree.find(".//node[@text='Попробовать рейтинг']")
left, top, right, bottom = map(int, re.findall(r'\d+', button.attrib['bounds']))
subprocess.run(['adb', 'shell', 'input', 'tap', str((left+right)//2), str((top+bottom)//2)], check=True)
PY
adb shell uiautomator dump /sdcard/ranking.xml
adb exec-out cat /sdcard/ranking.xml | grep 'Пример рейтинга' >/dev/null
adb exec-out screencap -p > app/build/reports/screens/ranking.png
