"""Android emulator only. Confirm a saved result survives process death."""
from pathlib import Path
import os
import re
import subprocess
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


tap(wait_for(**{"content-desc": "Действия"}))
tap(wait_for(text="Пример и тема"))
tap(wait_for(text='Открыть рейтинг'))
wait_for(text='Сохранено на телефоне')
tap(wait_for(**{'content-desc': 'Добавить 5, сейчас 0'}))
wait_for(text='Оценок 1 · Баллы 10')
wait_for(text='Сохранено на телефоне')
adb('shell', 'am', 'force-stop', APP)
adb('shell', 'am', 'start', '-W', '-n', APP + '/ru.dram.tabel.nativeapp.MainActivity')
tap(wait_for(**{"content-desc": "Действия"}))
tap(wait_for(text="Пример и тема"))
tap(wait_for(text='Открыть рейтинг'))
wait_for(text='Сохранено на телефоне')
wait_for(text='Оценок 1 · Баллы 10')
Path('app/build/reports/screens/ranking.png').write_bytes(adb('exec-out', 'screencap', '-p'))
print('PASS confirmed grades survived force-stop and restart')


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
create('Добавить строку', 'Anna')
tap(wait_for(**{'content-desc': 'Оценка 5, Anna'}))
adb('shell', 'input', 'text', '12')
wait_for(text='Баллы 120')
tap(wait_for(**{'content-desc': 'Оценка 4, Anna'}))
adb('shell', 'input', 'text', '3')
wait_for(text='Баллы 144')
wait_for(text='Сохранено на телефоне')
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

# Exercise the system document picker in the minified APK on a clean emulator.
tap(wait_for(text='Math'))
path = '/sdcard/Download/PortraitTest.png'
adb('push', '../assets/icons/icon-512.png', path)
adb('shell', 'am', 'broadcast', '-a', 'android.intent.action.MEDIA_SCANNER_SCAN_FILE', '-d', 'file://' + path)
tap(wait_for(**{'content-desc': 'Фото Anna'}))
tap(wait_for(text='Выбрать фото'))
try:
    for attempt in range(8):
        adb('shell', 'uiautomator', 'dump', '/sdcard/chooser.xml')
        nodes = ElementTree.fromstring(adb('exec-out', 'cat', '/sdcard/chooser.xml'))
        found = next((node for node in nodes.iter('node') if "PortraitTest" in (node.get("text", "") + node.get("content-desc", ""))), None)
        if found is not None:
            # On small screens the preview button overlaps the centre of the tile.
            x, y, right, bottom = map(int, re.findall(r"\d+", found.get("bounds")))
            adb("shell", "input", "tap", str((x + right) // 2), str(bottom - 8))
            break
        if attempt == 1:
            adb('shell', 'input', 'swipe', '0', '300', '300', '300', '300')
        if attempt == 2:
            folder = next((node for node in nodes.iter('node') if node.get('text') in ['Downloads','Загрузки']), None)
            if folder is not None:
                tap(folder)
    else:
        raise AssertionError('Document unavailable in picker')
    wait_for(text='Сохранено на телефоне')
    restart()
    tap(wait_for(text='Group'))
    tap(wait_for(text='Math'))
    tap(wait_for(**{'content-desc': 'Фото Anna'}))
    Path("app/build/reports/screens/loaded.png").write_bytes(adb("exec-out", "screencap", "-p"))
    wait_for(text='Заменить фото')
    tap(wait_for(text='Убрать фото'))
    wait_for(text='Сохранено на телефоне')
    print('PASS portrait selected through DocumentsUI and retained after restart')
finally:
    Path('app/build/reports/screens/portrait.png').write_bytes(adb('exec-out','screencap','-p'))
    Path('app/build/reports/chooser.xml').write_bytes(adb('exec-out','cat','/sdcard/chooser.xml'))
    Path('app/build/reports/crash.txt').write_bytes(adb('logcat','-b','crash','-d'))

restart()
tap(wait_for(**{"content-desc": "Действия"}))
tap(wait_for(text="Сортировка"))
wait_for(text="Папки")
Path('app/build/reports/screens/sort.png').write_bytes(adb('exec-out', 'screencap', '-p'))
tap(wait_for(text="Готово"))
wait_for(text="Group")
