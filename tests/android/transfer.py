"""Offline v3.7 open and encrypted transfer, partial updates and top-level bridge contract."""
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
        ctx = browser.new_context(offline=True, is_mobile=True, has_touch=True, viewport={'width':320,'height':720})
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

    p=device('a')
    p.evaluate("""async()=>{
      const photo='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';
      const rows=Array.from({length:10},(_,i)=>({name:'Person'+i,photo,grades:{5:'1',4:'',3:'',2:'',1:'',0:''},n:''}));
      const folder={id:'f',parent:'',name:'Класс',color:'#abcdef'};
      const table={rows,createdAt:100,updatedAt:100};
      const library={folders:[folder,{...folder,id:'f2',parent:'f',name:'Подгруппа'}],
        trash:[{id:'gone',name:'Old',now:Date.now(),group:false}],grid:true,sort:'name'};
      await TabelStorage.commit({library,put:{Alpha:table,Beta:{...table,folder:'f2'}},order:['Alpha','Beta'],
        archive:[{id:'gone',value:{tree:[],items:[['Old',table]]}}]});
    }""")
    p.reload()
    p.locator('[data-key="Alpha"] button').first.click()
    p.wait_for_selector('.grade-inp')
    p.evaluate("""()=>{
      const add=IDBObjectStore.prototype.add;
      window.writes=[];
      IDBObjectStore.prototype.add=function(value,id){
        if(this.name==='vault') writes.push(value.data.byteLength);
        return add.call(this,value,id);
      };
    }""")
    p.locator('.grade-inp').first.fill('11')
    p.evaluate('androidBack()')
    p.wait_for_selector('article')
    assert p.evaluate('writes.length===1'),p.evaluate('writes')
    print('PASS one edited count writes one new row, no photo rewrites')
    p.click('[data-key="Alpha"] .more')
    button(p,'История изменений')
    p.locator('.historyEntry').first.click()
    button(p,'Создать копию')
    p.wait_for_selector('article:nth-of-type(2)')
    assert p.evaluate("""async()=>{const t=(await TabelStorage.loadAll()).tables;
        const old=Object.keys(t).find(n=>n.startsWith('Alpha ') && n!=='Alpha');
        return t[old].rows[0].grades[5]==='1' && t.Alpha.rows[0].grades[5]==='11'}""")
    print('PASS version history restored as a separate copy')
    p.locator('[data-id="f"]').click(delay=620)
    button(p,'Установить пароль')
    for el in p.locator('#sheet input').all():
        el.fill('testing-test')
    button(p,'Продолжить')
    button(p,'Код сохранён')
    p.wait_for_selector('#folders .lock')
    p.click('#tools .more')
    button(p,'Поделиться')
    button(p,'Перенести всё')
    p.fill('#sheet input','testing-test')
    button(p,'Открыть')
    button(p,'С паролем')
    p.wait_for_selector('#sheet input[placeholder="Повторите пароль"]')
    for el in p.locator('#sheet input').all():
        el.fill('archive-password')
    button(p,'Сохранить файл')
    p.wait_for_selector('#panel',state='hidden')
    assert p.evaluate('window.finished')
    binary=b''.join(base64.b64decode(chunk) for chunk in p.evaluate('parts'))
    assert binary.startswith(b'TABEL36\n') and b'Person' not in binary
    print('PASS protected folders require authentication before transfer')
    q=device('b')
    def load(binary,password):
        q.click('#tools .more')
        button(q,'Загрузить')
        q.set_input_files('#importFileInput',dict(name='Copy.tabel',mimeType='application/octet-stream',buffer=binary))
        q.click('[data-click=handleImportFile]')
        q.fill('#sheet input',password)
        q.locator('#sheet button[aria-label="Загрузить"]').click()
    for payload,password in [(binary,'wrong password'),(binary[:-1],'archive-password'),(binary+b'!', 'archive-password')]:
        load(payload,password)
        q.wait_for_selector('#sheet p:has-text("Данные не заменены")')
        assert q.evaluate('async()=>!Object.keys((await TabelStorage.loadAll()).tables).length')
        q.reload()
        q.wait_for_selector('#heading')
    print('PASS wrong password, truncated archive and trailing bytes leave catalog empty')
    load(binary,'archive-password')
    q.wait_for_selector('[data-key="Alpha"]')
    assert q.evaluate("""async()=>{
      const s=TabelStorage, t=(await s.loadAll()).tables, lib=await s.readMeta('library');
      return t.Beta.folder==='f2' && lib.folders[1].parent==='f' && !!lib.folders[0].lock &&
        (await s.expand(t.Beta)).rows[9].photo.length>50 &&
        (await s.expand((await s.readMeta('gone')).items[0][1])).rows.length===10;
    }""")
    q.click('[data-id="f"]')
    q.fill('#sheet input','testing-test')
    button(q,'Открыть')
    q.wait_for_selector('[data-id="f2"]')
    print('PASS restore on a different device key, nested folders, password, photos and trash')
    q.reload()
    q.wait_for_selector('#folders .lock')
    q.click('[data-id="f"]')
    q.fill('#sheet input','wrong')
    for _ in range(5):
        button(q,'Открыть')
        q.wait_for_selector('#sheet button[aria-label="Открыть"]:enabled')
    q.wait_for_selector('#sheet p:has-text("Повторите через")')
    q.reload()
    q.wait_for_selector('#folders .lock')
    q.click('[data-id="f"]')
    q.fill('#sheet input','testing-test')
    button(q,'Открыть')
    q.wait_for_selector('#sheet p:has-text("Повторите через")')
    print('PASS folder retry delay after five failures persists across reload')
    assert q.evaluate("""async()=>{
      const bytes=new Uint8Array(32);
      const header=new DataView(bytes.buffer);
      header.setUint32(0,0x89504e47);
      header.setUint32(16,9000);
      header.setUint32(20,9000);
      try { await TabelPhoto.process(new File([bytes],'large.png',{type:'image/png'})); }
      catch(e) { return e.message.includes('24 мегапикселей'); }
      return false;
    }""")
    print('PASS reject oversized image before bitmap decoding')
    p.reload()
    p.wait_for_selector('article')
    p.click('#tools .more')
    button(p,'Поделиться')
    button(p,'Перенести всё')
    p.fill('#sheet input','testing-test')
    button(p,'Открыть')
    button(p,'Без пароля')
    p.wait_for_selector('#sheet p:has-text("Любой человек")')
    button(p,'Сохранить без пароля')
    p.wait_for_selector('#panel',state='hidden')
    plain=b''.join(base64.b64decode(chunk) for chunk in p.evaluate('parts'))
    assert plain.startswith(b'OPEN037\n')
    q=device('c')
    q.click('#tools .more')
    button(q,'Загрузить')
    q.set_input_files('#importFileInput',dict(name='Copy.tabel',mimeType='application/octet-stream',buffer=plain))
    q.click('[data-click=handleImportFile]')
    q.wait_for_selector('#sheet p:has-text("Архив без пароля")')
    assert not q.locator('#sheet input').count()
    q.locator('#sheet button[aria-label="Загрузить"]').click()
    q.wait_for_selector('[data-key="Alpha"]')
    assert q.evaluate("""async()=>{
      const s=TabelStorage, tables=(await s.loadAll()).tables;
      return (await s.expand(tables.Alpha)).rows[0].grades[5]==='11' &&
        (await s.readMeta('library')).folders[0].lock && tables.Beta.folder==='f2';
    }""")
    print('PASS open archive without password, separate device key, folder locks kept')
    assert not errors,errors
    browser.close()
