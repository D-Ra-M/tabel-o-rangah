"""Android emulator only. Confirm a saved result survives process death."""
from pathlib import Path
import os
import re
import subprocess
import time
from xml.etree import ElementTree

APP = os.environ['TABEL_APP_ID']


def adb(*args):
    return subprocess.check_output(['adb', *args], timeout=30)


def wait_for(**attributes):
    for _ in range(10):
        adb('shell', 'uiautomator', 'dump', '/sdcard/alpha.xml')
        tree = ElementTree.fromstring(adb('exec-out', 'cat', '/sdcard/alpha.xml'))
        for node in tree.iter('node'):
            if all(node.get(k) == v for k, v in attributes.items()):
                return node
    Path("app/build/reports/screens/failure.png").write_bytes(adb("exec-out", "screencap", "-p"))
    Path("app/build/reports/failure.xml").write_bytes(adb("exec-out", "cat", "/sdcard/alpha.xml"))
    Path("app/build/reports/crash.txt").write_bytes(adb("logcat", "-b", "crash", "-d"))
    raise AssertionError(attributes)


def tap(node):
    x, y, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
    adb('shell', 'input', 'tap', str((x + right) // 2), str((y + bottom) // 2))


def restart():
    adb('shell', 'am', 'force-stop', APP)
    adb('shell', 'am', 'start', '-W', '-n', APP + '/ru.dram.tabel.nativeapp.MainActivity')


def create(label, name, icon=False):
    tap(wait_for(**{'content-desc' if icon else 'text': label}))
    wait_for(text='Сохранить')
    Path(f'app/build/reports/screens/form-{name}.png').write_bytes(adb('exec-out', 'screencap', '-p'))
    tap(wait_for(**{'class': 'android.widget.EditText'}))
    adb('shell', 'input', 'text', name)
    tap(wait_for(text='Сохранить'))
    wait_for(text=name)


restart()
create('Создать папку', 'Group', True)
tap(wait_for(text='Group'))
wait_for(**{'content-desc': 'Назад'})
create('Создать', 'Math')
tap(wait_for(text='Math'))
create('Добавить', 'Anna')
tap(wait_for(**{'content-desc': 'Оценка 5, Anna'}))
adb('shell', 'input', 'text', '12')
wait_for(text='Баллы 120')
tap(wait_for(**{'content-desc': 'Оценка 4, Anna'}))
adb('shell', 'input', 'text', '3')
wait_for(text='Баллы 144')
time.sleep(3)
adb('shell', 'input', 'keyevent', 'KEYCODE_ESCAPE')
wait_for(text='Оценок 15')
Path('app/build/reports/screens/editor.png').write_bytes(adb('exec-out', 'screencap', '-p'))
restart()
wait_for(text='Group')
tree = ElementTree.fromstring(adb('exec-out', 'cat', '/sdcard/alpha.xml'))
assert not any(n.get('text') == 'Math' for n in tree.iter('node'))
tap(wait_for(text='Group'))
for label in ['Math', 'Anna', '144']:
    wait_for(text=label)
Path('app/build/reports/screens/folder.png').write_bytes(adb('exec-out', 'screencap', '-p'))
print('PASS folder isolation, saved participant and preview after restart')

# Exercise the Android photo picker in the minified APK on a clean emulator.
tap(wait_for(text='Math'))
path = '/sdcard/Download/PortraitTest.png'
adb('push', 'reference/portrait.png', path)
adb('shell', 'am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + path)
tap(wait_for(**{'content-desc': 'Фото Anna'}))
tap(wait_for(text='Выбрать фото'))
try:
    for attempt in range(10):
        adb('shell', 'uiautomator', 'dump', '/sdcard/chooser.xml')
        nodes = ElementTree.fromstring(adb('exec-out', 'cat', '/sdcard/chooser.xml'))
        found = next((n for n in nodes.iter('node') if n.get('content-desc', '').startswith('Photo taken')), None)
        if found is not None:
            tap(found)
            break
        time.sleep(1)
    else:
        raise AssertionError('Photo unavailable in picker')
    time.sleep(3)
    restart()
    tap(wait_for(text='Group'))
    tap(wait_for(text='Math'))
    tap(wait_for(**{'content-desc': 'Фото Anna'}))
    Path("app/build/reports/screens/loaded.png").write_bytes(adb("exec-out", "screencap", "-p"))
    wait_for(text='Заменить фото')
    tap(wait_for(text='Убрать фото'))
    time.sleep(3)
    print('PASS portrait selected through the photo picker and retained after restart')
finally:
    Path('app/build/reports/screens/portrait.png').write_bytes(adb('exec-out','screencap','-p'))
    Path('app/build/reports/chooser.xml').write_bytes(adb('exec-out','cat','/sdcard/chooser.xml'))
    Path('app/build/reports/crash.txt').write_bytes(adb('logcat','-b','crash','-d'))

restart()
tap(wait_for(**{"content-desc": "Действия"}))
sorting = wait_for(text="Сортировка")
Path('app/build/reports/screens/actions.png').write_bytes(adb('exec-out', 'screencap', '-p'))
tap(sorting)
wait_for(text="Папки")
Path('app/build/reports/screens/sort.png').write_bytes(adb('exec-out', 'screencap', '-p'))
tap(wait_for(text="Готово"))
wait_for(text="Group")
