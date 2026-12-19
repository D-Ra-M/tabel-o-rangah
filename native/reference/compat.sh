#!/usr/bin/env bash
# Run only on a fresh isolated AVD.
set -euo pipefail
mkdir -p evidence
pkg=ru.dram.tabel.nativeapp.dev
adb shell getprop ro.build.version.sdk > evidence/api.txt
adb shell cat /proc/meminfo > evidence/memory.txt
adb install -t app-debug.apk
adb install -t app-debug-androidTest.apk
adb shell am instrument -w -e class \
    ru.dram.tabel.nativeapp.BetaTest,ru.dram.tabel.nativeapp.ExchangeTest \
    "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee evidence/tests.txt
grep -Fq 'OK (6 tests)' evidence/tests.txt
adb shell settings put system font_scale 1.4
adb shell settings put system accelerometer_rotation 0
for rotation in 0 1; do
    adb shell settings put system user_rotation "$rotation"
    adb shell am start -W -n "$pkg/ru.dram.tabel.nativeapp.MainActivity"
    for attempt in {1..10}; do
        adb shell uiautomator dump /sdcard/beta.xml || continue
        adb exec-out cat /sdcard/beta.xml > "evidence/home-$rotation.xml"
        if grep -q 'Главная' "evidence/home-$rotation.xml" && grep -q 'Создать папку' "evidence/home-$rotation.xml"; then
            adb exec-out screencap -p > "evidence/home-$rotation.png"
            break
        fi
        sleep 1
    done
    test -s "evidence/home-$rotation.png"
    adb shell input keyevent HOME
done
python3 - <<'PY'
from pathlib import Path
import struct
for rotation in [0, 1]:
    data = Path(f'evidence/home-{rotation}.png').read_bytes()
    w, h = struct.unpack('>II', data[16:24])
    assert (w < h) if rotation == 0 else (w > h), (rotation, w, h)
PY
