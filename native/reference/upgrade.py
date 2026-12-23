"""Android emulator only. Update the published 1.0 to the signed release and keep its data."""
from pathlib import Path
import re
import subprocess
import time
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[2]
APP = 'ru.dram.tabel.nativeapp.video'
version = re.search(r'versionName=(.+)', (ROOT/'native/version.properties').read_text())[1]


def adb(*args):
    return subprocess.check_output(['adb', *map(str, args)], timeout=60)


def wait_for(**attributes):
    for _ in range(15):
        adb('shell', 'uiautomator', 'dump', '/sdcard/upgrade.xml')
        tree = ElementTree.fromstring(adb('exec-out', 'cat', '/sdcard/upgrade.xml'))
        for node in tree.iter('node'):
            if all(node.get(k) == v for k, v in attributes.items()):
                return node
        time.sleep(1)
    raise AssertionError(attributes)


def tap(node):
    x, y, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
    adb('shell', 'input', 'tap', (x + right) // 2, (y + bottom) // 2)


def start():
    adb('shell', 'am', 'start', '-W', '-n', APP + '/ru.dram.tabel.nativeapp.MainActivity')


adb('install', ROOT/'downloads/Tabel-1.0.apk')
start()
tap(wait_for(**{'content-desc': 'Создать папку'}))
wait_for(text='Сохранить')
tap(wait_for(**{'class': 'android.widget.EditText'}))
adb('shell', 'input', 'text', 'Upgrade')
tap(wait_for(text='Сохранить'))
wait_for(text='Upgrade')
adb('install', '-r', ROOT/f'downloads/Tabel-{version}.apk')
assert f'versionName={version}' in adb('shell', 'dumpsys', 'package', APP).decode()
start()
wait_for(text='Upgrade')
Path(ROOT/'native/app/build/reports/screens/upgrade.png').write_bytes(adb('exec-out', 'screencap', '-p'))
print(f'PASS data kept after the update from 1.0 to {version}')
