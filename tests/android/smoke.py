"""Offline WebView asset checks. No device Keystore is used in this test."""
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
    p.evaluate("""async()=>{
      const rows=Array.from({length:7},(_,i)=>({name:'Участник '+i,grades:{5:String(i+1)},photo:'',n:''}));
      const t={rows,createdAt:100,updatedAt:100};
      await TabelStorage.commit({put:{Alpha:t,Beta:t},order:['Alpha','Beta']});
    }""")
    p.reload()
    p.wait_for_selector('article')
    p.click('#tools .more')
    p.locator('#sheet').get_by_role('button',name='Поделиться',exact=True).click()
    p.click('#tools .check')
    p.click('#selection .share')
    p.wait_for_timeout(500)
    assert p.evaluate('window.sent===2 && files.every(t=>t.rows.length===7)')
    print('PASS two complete tables shared')
    p.reload()
    p.locator('[data-key="Alpha"] button').first.click()
    p.locator('.name-inp').first.fill('Изменение')
    p.evaluate("window.flushEditor()")
    p.evaluate("sessionStorage.restore='yes'")
    p.reload()
    p.wait_for_selector('#tableBody .name-inp')
    assert p.locator('.name-inp').first.input_value()=='Изменение'
    assert p.locator('.name-inp').count()==7
    print('PASS pause flush and restored editor')
    p.evaluate("sessionStorage.noKey='1'")
    p.reload()
    p.wait_for_selector('#storageProgress button')
    assert p.locator('article').count()==0
    p.evaluate('sessionStorage.clear()')
    p.reload()
    p.wait_for_selector('article')
    print('PASS missing key blocks access without clearing records')
    p.evaluate("""async()=>{
      const db=await new Promise(r=>{const q=indexedDB.open('TabelORangahStorage');q.onsuccess=()=>r(q.result)});
      const tx=db.transaction('vault','readwrite'), store=tx.objectStore('vault');
      const q=store.get('index');
      q.onsuccess=()=>{
        const record=q.result;
        new Uint8Array(record.data)[0]^=1;
        store.put(record,'index');
      };
      await new Promise((resolve,reject)=>{tx.oncomplete=resolve;tx.onabort=reject});
      db.close();
    }""")
    p.reload()
    p.wait_for_selector('[data-key="Alpha"]')
    assert 'Изменение' in p.inner_text('[data-key="Alpha"]')
    assert p.locator('article').count()==2
    print('PASS current catalog restored from mirror')
    p.locator('[data-key="Alpha"] button').first.click()
    p.wait_for_selector('.name-inp')
    p.evaluate("""()=>{
      window.oldCommit=TabelStorage.commit;
      TabelStorage.commit=async()=>{throw new Error('test quota')};
    }""")
    p.locator('.name-inp').first.fill('Повторная запись')
    p.click('[data-click="goHome"]')
    p.wait_for_selector('#snackbarAction')
    assert p.is_visible('#editorView')
    p.evaluate('()=>{TabelStorage.commit=window.oldCommit;}')
    p.click('#snackbarAction')
    p.wait_for_selector('[data-key="Alpha"]')
    p.reload()
    p.wait_for_selector('[data-key="Alpha"]')
    assert 'Повторная запись' in p.inner_text('[data-key="Alpha"]')
    print('PASS storage failure keeps the editor open and retry survives reload')
    p.evaluate("""async()=>{
      const store=TabelStorage;
      const t=(await store.loadAll()).tables.Alpha;
      const [version]=store.versions('Alpha','');
      const snap=await store.previous('Alpha','',version.ref);
      if(!snap || snap.rows.length!==7)throw Error('missing snapshot');
      await store.commit({remove:['Alpha'],put:{Gamma:t},order:['Gamma','Beta']});
      const saved=(await store.loadAll()).tables;
      if(saved.Alpha || (await store.expand(saved.Gamma)).rows.length!==7)throw Error('rename');
    }""")
    print('PASS snapshot and rename preserve complete row data')
    assert not errors,errors
    browser.close()
