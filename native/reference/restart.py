"""Android emulator only. Confirm a saved result survives process death."""
from pathlib import Path
import re
import subprocess
from xml.etree import ElementTree

APP = 'ru.dram.tabel.nativeapp.dev'


def adb(*args):
    return subprocess.check_output(['adb', *args], timeout=30)


def wait_for(**attributes):
    for _ in range(10):
        adb('shell', 'uiautomator', 'dump', '/sdcard/alpha.xml')
        tree = ElementTree.fromstring(adb('exec-out', 'cat', '/sdcard/alpha.xml'))
        for node in tree.iter('node'):
            if all(node.get(k) == v for k, v in attributes.items()):
                return node
    raise AssertionError(attributes)


def tap(node):
    x, y, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
    adb('shell', 'input', 'tap', str((x + right) // 2), str((y + bottom) // 2))


tap(wait_for(text='Открыть рейтинг'))
wait_for(text='Сохранено на телефоне')
tap(wait_for(**{'content-desc': 'Добавить 5, сейчас 0'}))
wait_for(text='Оценок 1 · Баллы 10')
wait_for(text='Сохранено на телефоне')
adb('shell', 'am', 'force-stop', APP)
adb('shell', 'am', 'start', '-W', '-n', APP + '/ru.dram.tabel.nativeapp.MainActivity')
tap(wait_for(text='Открыть рейтинг'))
wait_for(text='Сохранено на телефоне')
wait_for(text='Оценок 1 · Баллы 10')
Path('app/build/reports/screens/ranking.png').write_bytes(adb('exec-out', 'screencap', '-p'))
print('PASS confirmed grades survived force-stop and restart')
