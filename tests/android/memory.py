"""Measure APK assets in isolated persistent Chromium profiles, not an Android device.
Usage: CHROMIUM_PATH=/usr/bin/chromium python tests/android/memory.py ../Tabel-3.{6,7}.apk
Requires playwright and psutil. Prints one JSON record per run, byte units.
"""
from pathlib import Path
import json
import mimetypes
import os
import psutil
import sys
import tempfile
import threading
from zipfile import ZipFile
from playwright.sync_api import sync_playwright

origin = 'https://appassets.androidplatform.net/'
def disk(profile):
    return sum(f.stat().st_blocks * 512 for f in (Path(profile)/'Default'/'IndexedDB').rglob('*') if f.is_file())

def measure(pw, apk_path, photos, repeat):
    with tempfile.TemporaryDirectory() as profile, ZipFile(apk_path) as apk:
        ctx=pw.chromium.launch_persistent_context(profile,executable_path=os.getenv('CHROMIUM_PATH'),
            offline=True, is_mobile=True,has_touch=True,viewport={'width':360,'height':750})
        def serve(route):
            assert route.request.url.startswith(origin)
            path='assets/'+route.request.url[len(origin):]
            route.fulfill(body=apk.read(path),content_type=mimetypes.guess_type(path)[0])
        ctx.route('**/*',serve)
        ctx.add_init_script("""window.AndroidFiles={vaultKey:e=>(e||'test')+'.'+btoa('k'.repeat(32)),
          ready:()=>{},restoring:()=>false,privateScreen:()=>{},hideKeyboard:()=>{}}""")
        p=ctx.pages[0]
        errors=[]
        p.on('pageerror',lambda e: errors.append(str(e)))
        p.goto(origin+'index.html')
        p.wait_for_selector('#heading')
        data=dict(apk=Path(apk_path).name,photos=photos,repeat=repeat,rows=500,edits=30)
        data['photoChars']=p.evaluate("""async photos=>{
          const c=document.createElement('canvas');c.width=160;c.height=120;
          const g=c.getContext('2d'), pixels=g.createImageData(160,120);
          let seed=123;
          const rows=Array.from({length:500},(_,i)=>{
            let photo='';
            if(i<photos){
              for(let j=0;j<pixels.data.length;j+=4){
                seed=(Math.imul(seed,1664525)+1013904223)>>>0;
                pixels.data[j]=pixels.data[j+1]=pixels.data[j+2]=seed>>>24;
                pixels.data[j+3]=255;
              }
              g.putImageData(pixels,0,0);
              photo=c.toDataURL('image/jpeg',.72);
            }
            return {name:'Участник '+i,grades:{5:'1',4:'',3:'',2:'',1:'',0:''},n:'',photo};
          });
          await TabelStorage.commit({put:{Demo:{rows,createdAt:100,updatedAt:100}},order:['Demo']});
          return rows.reduce((a,r)=>a+r.photo.length,0);
        }""",photos)
        p.reload()
        p.wait_for_selector('article')
        cdp=ctx.new_cdp_session(p)
        def payload():
            return p.evaluate("""async()=>{
              const req=r=>new Promise((resolve,reject)=>{r.onsuccess=()=>resolve(r.result);r.onerror=()=>reject(r.error)});
              const db=await req(indexedDB.open('TabelORangahStorage'));
              const values=await req(db.transaction('vault').objectStore('vault').getAll());
              db.close();
              return values.reduce((n,r)=>n+(r.data?.byteLength||0)+(r.iv?.byteLength||0),0);
            }""")
        data['payloadStart']=payload()
        data['diskStart']=disk(profile)
        def renderers():
            for proc in psutil.Process().children(recursive=True):
                try:
                    args=proc.cmdline()
                    if '--type=renderer' in args and '--user-data-dir='+profile in args:
                        yield proc
                except psutil.Error:
                    pass
        procs=list(renderers())
        assert procs,'Cannot identify renderer'
        def rss():
            sizes=[]
            for proc in procs:
                try: sizes.append(proc.memory_info().rss)
                except psutil.Error: pass
            return max(sizes,default=0)
        def sample(label):
            cdp.send('HeapProfiler.collectGarbage')
            p.wait_for_timeout(120)
            data['heap'+label]=cdp.send('Runtime.getHeapUsage')['usedSize']
            data['rss'+label]=rss()
        sample('Start')
        stop=threading.Event()
        peaks=[]
        def monitor():
            while not stop.wait(.025): peaks.append(rss())
        thread=threading.Thread(target=monitor,daemon=True)
        thread.start()
        p.locator('[data-key="Demo"] button').first.click()
        p.wait_for_selector('.grade-inp')
        sample('Editor')
        p.evaluate("""async()=>{
          const field=document.querySelector('.grade-inp');
          for(let i=2;i<=31;i++){
            field.value=String(i);
            field.dispatchEvent(new Event('input',{bubbles:true}));
            if(!await window.flushEditor()) throw Error('Save failed');
          }
        }""")
        sample('Edited')
        p.evaluate('androidBack()')
        p.wait_for_selector('article')
        sample('Closed')
        data['editorPeak']=max(peaks)
        if p.evaluate('!!TabelStorage.versions'):
            p.click('[data-key="Demo"] .more')
            p.get_by_role('button',name='История изменений').click()
            assert p.locator('.historyEntry').count()==30
            p.locator('.historyEntry').last.click()
            p.wait_for_selector('.versionRow')
            assert p.locator('.versionRow').count()==20
            sample('Preview')
            p.get_by_role('button',name='Ещё строки').click()
            p.wait_for_selector('.versionRow:nth-of-type(40)')
            assert p.locator('.versionRow').count()==40
            p.locator('#sheet .modal-cancel').click()
            sample('PreviewClosed')
        stop.set()
        thread.join()
        data['rssPeak']=max(peaks)
        data['payloadEnd']=payload()
        data['versions']=p.evaluate("TabelStorage.versions?.('Demo','').length ?? 0")
        assert p.evaluate("async()=> (await TabelStorage.loadAll()).tables.Demo.rows[0].grades[5]==='31'")
        assert not errors,errors
        ctx.close()
        data['diskEnd']=disk(profile)
        assert data['diskEnd'] and data['rssPeak']
        print(json.dumps(data),flush=True)

with sync_playwright() as pw:
    for repeat in range(int(os.getenv('REPEATS','3'))):
        for photos in [0,500]:
            for path in sys.argv[1:]:
                measure(pw,path,photos,repeat+1)
