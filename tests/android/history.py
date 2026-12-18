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
      const s=TabelStorage, row=name=>({name,grades:{5:'1'},photo:'',n:''});
      const t=Date.now()-3*86400000;
      const folder={name:'Май',id:'f',parent:'',color:'#abcdef'};
      await s.commit({put:{Before:{rows:[row('First'),row('Second')],createdAt:t,updatedAt:t}},
        library:{folders:[folder],trash:[]},order:['Before']});
      await s.commit({put:{Before:{rows:[row('Changed')],createdAt:t,updatedAt:t+100}}});
    }""")
    if len(sys.argv)>2:
        apk=ZipFile(sys.argv[2])
    p.reload()
    p.wait_for_selector('article')
    p.evaluate("""async()=>{
      const s=TabelStorage;
      const [old]=s.versions('Before','');
      if(!old || (await s.previous('Before','',old.ref)).rows[1].name!=='Second')throw Error('migration');
      window.epoch=Date.now();
      window.realNow=Date.now;
      Date.now=()=>epoch+60000;
      const full=await s.expand((await s.loadAll()).tables.Before,true);
      full.rows[0].name='Day one';
      await s.commit({put:{Before:full}});
      Date.now=()=>epoch+86400000;
      full.rows[0].name='Day two';
      await s.commit({put:{Before:full}});
      const t=(await s.loadAll()).tables.Before;
      await s.commit({remove:['Before'],put:{After:{...t,folder:'f'}},order:['After']});
      if(s.versions('After','').length || s.versions('After','f').length!==3)throw Error('move');
      const [v]=s.versions('After','f');
      if((await s.previous('After','f',v.ref)).rows[0].name!=='Day one')throw Error('prior');
    }""")
    epoch=p.evaluate('epoch')
    p.reload()
    p.wait_for_selector('[data-id="f"]')
    p.evaluate("t=>{window.epoch=t;Date.now=()=>epoch+86460000}",epoch)
    p.click('[data-id="f"]')
    p.click('[data-key="After"] .more')
    p.get_by_role('button',name='История изменений').click()
    assert p.locator('.historyEntry').count()==3
    p.get_by_role('button',name='Выбрать дату и время').click()
    p.locator('#sheet input').evaluate("""input=>{
      const d=new Date(epoch+120000);
      input.value=new Date(d-d.getTimezoneOffset()*60000).toISOString().slice(0,19);
    }""")
    p.get_by_role('button',name='Посмотреть').click()
    p.wait_for_selector('.versionRow strong')
    assert p.locator('.versionRow strong').first.inner_text()=='Day one'
    p.get_by_role('button',name='Создать копию').click()
    p.wait_for_selector('[data-key="After (копия)"]')
    print('PASS multiple saves, rename and folder change, reload, time lookup, read-only preview and copy')
    p.evaluate("""async()=>{
      const s=TabelStorage;
      const tables=(await s.loadAll()).tables;
      if(tables.After.rows[0].name!=='Day two'||tables['After (копия)'].rows[0].name!=='Day one')throw Error('copy');
      const old=tables.After;
      await s.commit({remove:['After'],archive:[{id:'gone',value:{tree:[],items:[['After',old]]}}]});
      await s.commit({put:{Restored:old},purge:['gone']});
      if(s.versions('Restored','f').length!==3) throw Error('trash');
      Date.now=()=>epoch+7*86400000+120000;
      await s.cleanHistory();
      if(s.versions('Restored','f').length!==1)throw Error('expiry');
      Date.now=()=>epoch+9*86400000;
      await s.cleanHistory();
      if(s.versions('Restored','f').length || (await s.expand(old)).rows[0].name!=='Day two')throw Error('cleanup');
    }""")
    print('PASS trash restore, partial and full expiration at seven days, active table intact')
    assert not errors,errors
    browser.close()
