"""Offline WebView asset checks. No device Keystore is used in this test."""
from imports import check_imports
import mimetypes
import os
import sys
from zipfile import ZipFile
from playwright.sync_api import sync_playwright

origin = 'https://appassets.androidplatform.net/'
with ZipFile(sys.argv[1]) as apk, sync_playwright() as pw:
    browser = pw.chromium.launch(executable_path=os.getenv('CHROMIUM_PATH'))
    ctx = browser.new_context(offline=True, is_mobile=True, has_touch=True,
                              viewport={'width': 360, 'height': 750})
    def serve(route):
        assert route.request.url.startswith(origin)
        path = 'assets/' + route.request.url[len(origin):]
        route.fulfill(body=apk.read(path), content_type=mimetypes.guess_type(path)[0])
    ctx.route('**/*', serve)
    ctx.add_init_script("""window.AndroidFiles={
      vaultKey:box=>sessionStorage.noKey ? null : (box||'test')+'.'+btoa('k'.repeat(32)),
      restoring:()=>!!sessionStorage.restore,
      privateScreen:on=>window.secure=on,ready:()=>window.ready=true,
      stage:(name,text,first)=>{if(first)window.files=[];files.push(JSON.parse(text));return true},
      send:()=>window.sent=files.length,hideKeyboard:()=>{}
    }""")
    p=ctx.new_page()
    p.set_default_timeout(10000)
    errors=[]
    p.on('pageerror',lambda e: errors.append(str(e)))
    p.goto(origin+'index.html')
    p.wait_for_selector('#heading')
    p.set_default_timeout(20000)
    if "--imports" in sys.argv:
        check_imports(p)
        assert not errors,errors
        browser.close()
        sys.exit(0)
    p.evaluate("""async()=>{
      const photo='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';
      const put={};
      for(const size of [499,500,501,1000]){
        const rows=Array.from({length:size},(_,i)=>({name:'R'+i,grades:{5:'1'},photo:i===size-1?photo:'',n:''}));
        put['T'+size]={rows,createdAt:100,updatedAt:100};
      }
      put.Protected={...put.T499,folder:'f'};
      const folder={id:'f',parent:'',name:'Секция',color:'#abcdef'};
      await TabelStorage.commit({library:{folders:[folder],trash:[],grid:true,sort:'name'},put,order:Object.keys(put)});
    }""")
    def reload():
        p.reload()
        p.wait_for_selector('article')
    def option(name):
        p.locator('#sheet').get_by_role('button',name=name,exact=True).click()
    def open_table(name):
        p.locator('[data-key="'+name+'"] button').first.click()
        p.wait_for_selector('#tableBody tr')
    def back():
        p.evaluate('androidBack()')
        p.wait_for_selector('article')
    reload()
    for size in [499,500,501,1000]:
        name='T'+str(size)
        open_table(name)
        assert p.locator('#tableBody tr').count()==size
        assert p.locator('#tableBody *').count()<2000
        field=p.locator('.grade-inp[data-grade="5"]').first
        for invalid in ['-1','1.5','10000']:
            field.fill(invalid)
            assert field.get_attribute('aria-invalid')=='true'
            assert p.locator('.total-score').first.inner_text()=='10'
        field.blur()
        assert field.input_value()=='1'
        field.fill('9999')
        p.locator('#tableBody tr').nth(200).scroll_into_view_if_needed()
        p.locator('#tableBody tr').nth(200).locator('.name-inp').fill('Edited')
        back()
        reload()
        open_table(name)
        assert field.input_value()=='9999'
        assert p.locator('.total-score').first.inner_text()=='99990'
        assert p.locator('.name-inp').last.input_value()=='R'+str(size-1)
        back()
        print('PASS edit, validate and reopen',size)
    p.click('#tools .more')
    option('Поделиться')
    p.click('#tools .check')
    for label,photos in [('Без фото',False),('Вместе с фото',True)]:
        p.click('#selection .share')
        option(label)
        for _ in range(100):
            if p.evaluate('window.sent===4'):
                break
            p.wait_for_timeout(50)
        assert p.evaluate('window.sent===4')
        assert p.evaluate("""photos=>files.every(t=>t.rows.length===Number(t.name.slice(1)) &&
          t.rows[200].name==='Edited' && t.rows[0].grades[5]==='9999' &&
          Boolean(t.rows.at(-1).photo)===photos && (photos || t.rows.every(r=>!r.photo)))""",photos)
        p.evaluate("window.sent=0")
        print('PASS sharing',label)
    reload()
    p.locator('[data-id="f"]').click(delay=620)
    option('Установить пароль')
    for el in p.locator('#sheet input').all():
        el.fill('testing-test')
    option('Продолжить')
    option('Код сохранён')
    def unlock():
        p.click('[data-id="f"]')
        p.fill('#sheet input','testing-test')
        option('Открыть')
        open_table('Protected')
    unlock()
    p.evaluate("()=>{TabelStorage.commit=async()=>{throw Error('test quota')}}")
    p.locator('.name-inp').first.fill('Recovered')
    p.evaluate('leaveProtectedFolder()')
    reload()
    assert not p.locator('[data-key="Protected"]').count()
    unlock()
    assert p.locator('.name-inp').first.input_value()=='Recovered'
    p.evaluate('leaveProtectedFolder()')
    assert p.evaluate("""async()=>{
      const t=(await TabelStorage.loadAll()).tables.Protected;
      return !(await TabelStorage.readDraft(t)) && (await TabelStorage.expand(t)).rows[0].name==='Recovered';
    }""")
    print('PASS encrypted draft after failed write, lock, reload, unlock and retry')
    open_table('T500')
    p.evaluate("""()=>{TabelStorage.commit=TabelStorage.saveDraft=async()=>{throw Error('full')}}""")
    p.locator('.name-inp').first.fill('Memory only')
    p.click('[data-click="goHome"]')
    p.wait_for_selector('#snackbarAction')
    assert p.is_visible('#editorView')
    assert p.locator('.name-inp').first.input_value()=='Memory only'
    print('PASS double write failure keeps unsaved editor open')
    assert not errors,errors
    browser.close()
