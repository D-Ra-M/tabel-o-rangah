#!/usr/bin/env bash
# Run only on a fresh isolated AVD.
set -euo pipefail
mkdir -p evidence
aapt=$(find "$ANDROID_HOME/build-tools" -name aapt -type f -executable | sort -V | tail -1)
test -n "$aapt"
pkg=$("$aapt" dump badging app-debug.apk | sed -n "s/^package: name='\([^']*\)'.*/\1/p")
test -n "$pkg"
adb shell getprop ro.build.version.sdk > evidence/api.txt
adb shell cat /proc/meminfo > evidence/memory.txt
if grep -q '^29' evidence/api.txt; then
    # Zygote can start before the emulator sets dalvik.vm.heapsize and then keeps the 16 MB default.
    adb root
    adb wait-for-device
    test -n "$(adb shell getprop dalvik.vm.heapsize | tr -d '\r')"
    adb shell stop
    adb shell setprop sys.boot_completed 0
    adb shell start
    timeout 180 bash -c 'until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 2; done'
fi
adb install -t app-debug.apk
adb install -t app-debug-androidTest.apk
adb shell am instrument -w -e class \
    ru.dram.tabel.nativeapp.BetaTest,ru.dram.tabel.nativeapp.ExchangeTest \
    "$pkg.test/androidx.test.runner.AndroidJUnitRunner" | tee evidence/tests.txt
grep -Fq 'OK (9 tests)' evidence/tests.txt
adb shell settings put system font_scale 1.4
adb shell settings put system accelerometer_rotation 0
for rotation in 0 1; do
    adb shell am start -W -n "$pkg/ru.dram.tabel.nativeapp.MainActivity"
    adb shell settings put system user_rotation "$rotation"
    if (( $(cat evidence/api.txt | tr -d '\r') >= 31 )); then
        adb shell wm user-rotation lock "$rotation"
    fi
    for attempt in {1..10}; do
        adb shell uiautomator dump /sdcard/beta.xml || continue
        adb exec-out cat /sdcard/beta.xml > "evidence/home-$rotation.xml"
        if grep -q 'Главная' "evidence/home-$rotation.xml" && grep -q 'Создать папку' "evidence/home-$rotation.xml"; then
            adb exec-out screencap -p > evidence/frame.png
            if python3 - "$rotation" <<'PYTHON'
import struct
import sys
with open('evidence/frame.png', 'rb') as frame:
    w, h = struct.unpack('>II', frame.read(24)[16:])
sys.exit(0 if (w < h if sys.argv[1] == "0" else w > h) else 1)
PYTHON
            then
                mv evidence/frame.png "evidence/home-$rotation.png"
                break
            fi
        fi
        sleep 1
    done
    test -s "evidence/home-$rotation.png"
    adb shell input keyevent HOME
done
