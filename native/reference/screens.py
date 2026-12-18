"""Capture synthetic examples from APK resources in offline Chromium."""
import base64
import mimetypes
import os
import sys
from zipfile import ZipFile
from playwright.sync_api import sync_playwright

origin = 'https://appassets.androidplatform.net/'
with ZipFile(sys.argv[1]) as apk, sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv('CHROMIUM_PATH'))
    errors = []

    def device(secret):
        ctx = browser.new_context(offline=True, is_mobile=True, has_touch=True, viewport={'width':360,'height':780})
        def serve(route):
            assert route.request.url.startswith(origin)
            path = 'assets/'+route.request.url[len(origin):]
            body = apk.read(path)
            if path == 'assets/index.html':
                body = body.replace(b'__TABEL_CAPABILITY__', b'test-secret')
            route.fulfill(body=body, content_type=mimetypes.guess_type(path)[0])
        ctx.route('**/*',serve)
        ctx.add_init_script("""window.NativeFiles=new Proxy({}, {get:(_,name)=>(token,...a)=>{
          if(token!=='test-secret') throw Error('unauthorized');
          if(name==='vaultKey')return (a[0]||'box')+'.'+btoa('SECRET'.repeat(32));
          if(name==='beginArchive')window.parts=[];
          if(name==='archiveChunk')window.parts.push(a[0]);
          if(name==='finishArchive')window.finished=true;
          return ['beginArchive','archiveChunk','finishArchive'].includes(name);
        }});""".replace('SECRET',secret))
        p = ctx.new_page()
        p.on('pageerror',lambda error: errors.append(str(error)))
        p.set_default_timeout(15000)
        p.goto(origin+'index.html')
        p.wait_for_selector('#heading')
        return p

    def button(p,label):
        p.get_by_role('button',name=label,exact=True).first.click()

    from pathlib import Path
    dest=Path(__file__).parent/'screens'
    dest.mkdir(exist_ok=True)
    p=device('a')
    p.set_default_timeout(3000)
    def shot(name):
        p.wait_for_timeout(360)
        p.screenshot(path=dest/(name+'.png'),animations='disabled')
        print(name,flush=True)
    def home():
        p.reload()
        p.wait_for_selector('article')
    def menu(label):
        p.click('#tools .more')
        button(p,label)
    def table():
        p.click('[data-key="Группа А"] .more')
    shot('empty')
    p.evaluate("""async()=>{
      const rows=['Мария','Самир','Анна','Марк'].map((name,i)=>({name,grades:{5:String(6-i),4:'2'},photo:'',n:''}));
      const folder={id:'f',parent:'',name:'Класс',color:'#61bf97'};
      const table={rows,createdAt:Date.now(),updatedAt:Date.now()};
      const library={folders:[folder,{...folder,id:'f2',parent:'f',name:'Подгруппа'}],
        trash:[{id:'gone',name:'Архив',now:Date.now(),group:false}],grid:true,sort:'name'};
      await TabelStorage.commit({library,put:{'Группа А':table,'Группа Б':table,'Секция':{...table,folder:'f2'}},
        order:['Группа А','Группа Б','Секция'],archive:[{id:'gone',value:{tree:[],items:[['Архив',table]]}}]});
      await TabelStorage.commit({put:{'Группа А':{...table,rows:rows.slice(0,3)}}});
    }""")
    home()
    shot('home')
    p.emulate_media(color_scheme='dark')
    shot('dark')
    p.click('#tools .more')
    shot('actions')
    for label,name in [('Сортировка','sort'),('Вид','view'),('Создать папку','folder'),('Загрузить','load'),('Выбрать','select'),('Поделиться','share')]:
        home()
        menu(label)
        shot(name)
        if name=='folder':
            button(p,'Ещё цвета')
            shot('colors')
    button(p,'Перенести всё')
    shot('transfer')
    home()
    p.click('#fabCreateBtn')
    shot('create')
    home()
    p.click('#tools .menu')
    shot('drawer')
    p.click('#sheet .bin')
    shot('trash')
    p.click('article .more')
    shot('restore')
    home()
    p.click('#tools .search')
    p.fill('#query','Группа')
    shot('search')
    home()
    p.locator('[data-id="f"]').first.click(delay=620)
    shot('folder-menu')
    button(p,'Установить пароль')
    shot('lock')
    home()
    table()
    shot('table')
    button(p,'Переместить')
    shot('move')
    home()
    table()
    button(p,'История изменений')
    shot('history')
    p.locator('.historyEntry').first.click()
    shot('revision')
    home()
    p.locator('[data-key="Группа А"] button').first.click()
    p.wait_for_selector('.grade-inp')
    shot('editor')
    p.click('#fabEditorBtn')
    shot('editor-menu')
    button(p,'Полноэкранный режим')
    shot('fullscreen')
    p.evaluate('androidBack()')
    p.click('#fabEditorBtn')
    p.click('#fabEditorMenu .bulk-delete')
    shot('delete-rows')
    home()
    table()
    button(p,'Переименовать')
    shot('rename')
    home()
    table()
    button(p,'Удалить')
    shot('confirm-delete')
    home()
    menu('Вид')
    button(p,'Список')
    shot('list')
    home()
    menu('Поделиться')
    button(p,'Перенести всё')
    button(p,'С паролем')
    shot('password')
    home()
    menu('Поделиться')
    button(p,'Перенести всё')
    button(p,'Без пароля')
    shot('open')
    home()
    p.click('#fabCreateBtn')
    p.fill('#saveModal input','Пустая')
    p.click('#saveModalConfirm')
    p.wait_for_selector('#editorView')
    shot('first-row')
    p.click('#fabEditorBtn')
    assert p.locator('#fabEditorMenu button:disabled').count()==2
    shot('disabled')
    assert not errors,errors
    browser.close()
