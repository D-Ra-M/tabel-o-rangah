/* Android-only storage driver. The index contains small previews, never photos.
 * Immutable encrypted row sets are referenced by the live index, trash and
 * the daily snapshot. Publishing a new index and retiring old rows is atomic.
 */
window.openVault = async function (db, migrateLegacy, enqueue, request) {
  'use strict';
  const logic=window.TabelLogic;
  const encoder=new TextEncoder(), decoder=new TextDecoder('utf-8',{fatal:true});
  const read=(id,store='vault')=>request(db.transaction(store).objectStore(store).get(id));
  const keys=store=>request(db.transaction(store).objectStore(store).getAllKeys());
  const copy=value=>JSON.parse(JSON.stringify(value));
  const token=()=>Array.from(crypto.getRandomValues(new Uint8Array(16)),b=>b.toString(16).padStart(2,'0')).join('');
  const primary=await read('index');
  const mirror=await read('mirror');
  const header=primary || mirror;
  if(!header && await read('initialized')) throw new Error('Missing catalog');
  const envelope=header ? header.envelope : '';
  if(header && !envelope) throw new Error('Missing envelope');
  async function getKey(wrapped) {
    const result=window.AndroidFiles.vaultKey(wrapped);
    if(!result) throw new Error('Keystore unavailable');
    const [box,base64]=result.split('.');
    if(!box || (wrapped && wrapped!==box)) throw new Error('Invalid envelope');
    const bytes=Uint8Array.from(atob(base64),c=>c.charCodeAt(0));
    try {
      return {box,key:await crypto.subtle.importKey('raw',bytes,'AES-GCM',false,['encrypt','decrypt'])};
    } finally {bytes.fill(0);}
  }
  const {box,key}=await getKey(envelope);
  const params=(id,iv)=>({name:'AES-GCM',iv,additionalData:encoder.encode('tabel:1:'+id)});
  async function seal(id,value) {
    const iv=crypto.getRandomValues(new Uint8Array(12));
    const data=await crypto.subtle.encrypt(params(id,iv),key,encoder.encode(JSON.stringify(value)));
    return {iv,data};
  }
  async function unseal(id,record,secret=key) {
    if(!record) throw new Error('Missing record');
    const bytes=await crypto.subtle.decrypt(params(id,record.iv),secret,record.data);
    return JSON.parse(decoder.decode(bytes));
  }
  function transaction(stores,write) {
    return new Promise((resolve,reject)=>{
      const tx=db.transaction(stores,'readwrite',{durability:'strict'});
      tx.oncomplete=resolve;
      tx.onabort=()=>reject(tx.error || new Error('Storage changed, reload required'));
      try {write(tx,tx.objectStore('vault'));} catch(error) {tx.abort();reject(error);}
    });
  }
  function heads(index) {
    const set=new Set();
    function include(table) {set.add(table.ref);}
    Object.values(index.tables).forEach(include);
    for(const entry of Object.values(index.trash)) entry.items.forEach(([,t])=>include(t));
    return set;
  }
  function refs(index) {
    const set=heads(index);
    if(index.snapshot) Object.values(index.snapshot.tables).forEach(t=>set.add(t.ref));
    for(const list of Object.values(index.history || {}))
      for(const version of list) if(!version.delta) set.add(version.ref);
    return set;
  }
  // The encrypted catalog owns each immutable row/photo reference. A snapshot
  // or trash entry may keep an older version alive after an edit.
  function partIds(index) {
    const ids=new Set();
    for(const list of Object.values(index.parts || {})) {
      for(const [row,photo] of list) {
        ids.add(row);
        if(photo) ids.add(photo);
      }
    }
    for(const list of Object.values(index.history || {})) {
      for(const entry of list) for(const [r,p] of entry.delta || []) {
        if(typeof r!=='string') continue;
        ids.add(r);
        if(p) ids.add(p);
      }
    }
    return ids;
  }
  function summary(table,ref) {
    const {createdAt,updatedAt,folder,rows}=table;
    const leaders=logic.rankRows(rows).filter(r=>!r.empty).slice(0,3);
    return {createdAt,updatedAt,folder,ref,hasPhotos:rows.some(r=>r.photo),rowCount:rows.length,
      rows:leaders.map(({index})=>({...rows[index],photo:''}))};
  }
  async function stage(table,verifyKey) {
    const id=token();
    const record=await seal(id,table.rows);
    await transaction(['vault'],(_,store)=>store.add(record,id));
    if(verifyKey) {
      const rows=await unseal(id,await read(id),verifyKey);
      if(rows.length!==table.rows.length) throw new Error('Incomplete migration');
    }
    return summary(table,id);
  }
  async function migrate() {
    // All v3 stores remain readable until the final transaction succeeds.
    await migrateLegacy();
    await transaction(['vault'],(_,store)=>{
      const existing=store.get('initialized');
      existing.onsuccess=()=>{
        if(existing.result) store.transaction.abort();
        else store.clear();
      };
    });
    const verifyKey=(await getKey(box)).key;
    const index={tables:Object.create(null),order:[],trash:{},library:null};
    const meta=async id=>(await read(id,'meta'))?.value;
    index.library=await meta('library') || null;
    index.order=await meta('order') || [];
    const names=await keys('tables');
    const progress=document.getElementById('storageProgress');
    let completed=0;
    for(const name of names) {
      if(progress) progress.textContent='Сохраняем на этом устройстве. После переноса сделайте отдельную копию через «Поделиться». Шифруем таблицы · '+(++completed)+' из '+names.length;

      const record=await read(name,'tables');
      index.tables[name]=await stage(record.data,verifyKey);
    }
    for(const entry of index.library?.trash || []) {
      const value=await meta(entry.id);
      if(!value) throw new Error('Missing trash entry');
      for(const pair of value.items) pair[1]=await stage(pair[1],verifyKey);
      index.trash[entry.id]=value;
    }
    // Preserve the last legacy backup and pre-migration records in sealed form.
    for(const store of ['backups','data']) {
      for(const k of await keys(store)) {
        const id='legacy:'+store+':'+k;
        const sealed=await seal(id,await read(k,store));
        await transaction(['vault'],(_,v)=>v.put(sealed,id));
        await unseal(id,await read(id),verifyKey);
      }
    }
    const record={...await seal('index',index),envelope:box,revision:1};
    await unseal('index',record,verifyKey);
    await transaction(['vault','tables','meta','backups','data'],(tx,v)=>{
      v.add(record,'index');
      v.add(record,'mirror');
      v.add(true,'initialized');
      for(const name of ['tables','meta','backups','data']) tx.objectStore(name).clear();
    });
    return index;
  }
  async function loadIndex() {
    if(!header) return migrate();
    try {
      if(primary) return await unseal('index',primary);
    } catch (error) {
      if(!mirror || primary.revision!==mirror.revision) throw error;
    }
    const restored=await unseal('index',mirror);
    await transaction(['vault'],(_,store)=>store.put(mirror,'index'));
    return restored;
  }
  let index=await loadIndex();
  let revision=header ? header.revision : 1;
  if(!index.tables || !Array.isArray(index.order)) throw new Error('Invalid index');
  // Drop only unreferenced staging records left by an interrupted write.
  if(header) {
    const keep=refs(index);
    for(const id of partIds(index)) keep.add(id);
    const stale=(await keys('vault')).filter(k=>/^[0-9a-f]{32}$/.test(k) && !keep.has(k));
    if(stale.length) await transaction(['vault'],(_,s)=>{
      const current=s.get('index');
      current.onsuccess=()=>{
        if(current.result?.revision===revision) stale.forEach(id=>s.delete(id));
      };
    });
  }
  function loadAll() {
    return {tables:Object.assign(Object.create(null),copy(index.tables)),order:index.order.slice()};
  }
  // Keep the lookup only while the editor is open. Equal values may share
  // immutable records, even if a change in rank moved the row.
  let cache=null;
  function forgetRows() { cache=null; }
  function split(row) {
    const {photo,...fields}=row;
    return [JSON.stringify(fields),photo || ''];
  }
  async function readParts(parts) {
    const rows=[];
    for(let i=0;i<parts.length;i+=64) {
      const slice=parts.slice(i,i+64);
      const store=db.transaction('vault').objectStore('vault');
      const get=id=>request(store.get(id)).then(record=>unseal(id,record));
      const batch=await Promise.all(slice.map(async ([r,p])=>{
        const [fields,photo]=await Promise.all([get(r),p?get(p):'']);
        return {...fields,photo};
      }));
      rows.push(...batch);
    }
    return rows;
  }
  function lookup(ref,rows,parts) {
    const fields=new Map(), photos=new Map();
    rows.forEach((row,i)=>{
      const [text,photo]=split(row);
      fields.set(text,parts[i][0]);
      if(photo) photos.set(photo,parts[i][1]);
    });
    return {ref,fields,photos};
  }
  async function expand(table,editing=false) {
    if(!table.ref) return table;
    const parts=index.parts?.[table.ref];
    const rows=parts ? await readParts(parts) : await unseal(table.ref,await read(table.ref));
    if(editing && parts) cache=lookup(table.ref,rows,parts);
    if(rows.length!==table.rowCount) throw new Error('Invalid row count');
    return {createdAt:table.createdAt,updatedAt:table.updatedAt,folder:table.folder,rows};
  }
  const history=window.TableHistory;
  async function version(old,current,at) {
    const entry={ref:old.ref,at,since:Math.min(at,old.updatedAt || old.createdAt || at),count:old.rowCount};
    const released=new Set();
    const before=index.parts?.[old.ref];
    if(before) {
      entry.delta=history.difference(before,current || []);
      for(const [r,p] of entry.delta) if(typeof r==='string') {
        released.add(r);
        if(p) released.add(p);
      }
      for(const [r,p] of current || []) {released.delete(r);released.delete(p);}
    } else released.add(old.ref);
    // Count only ciphertext no longer needed by the latest revision and
    // both copies of the encrypted catalog, not the entire table.
    entry.bytes=2*(JSON.stringify(entry).length+32);
    const ids=Array.from(released);
    for(let i=0;i<ids.length;i+=16) {
      const store=db.transaction('vault').objectStore('vault');
      const sizes=await Promise.all(ids.slice(i,i+16).map(async id=>{
        const item=await request(store.get(id));
        return item.data.byteLength+item.iv.byteLength+id.length;
      }));
      for(const n of sizes) entry.bytes+=n;
      if(entry.bytes>history.budget) break;
    }
    return entry;
  }
  function versions(name,folder) {
    const t=index.tables[name];
    if(!t || (t.folder||'')!==folder) return [];
    return (index.history?.[t.ref] || []).filter(v=>v.at>Date.now()-history.lifetime)
      .map(({ref,at,since,count})=>({ref,at,since,count}));
  }
  async function previous(name,folder,ref,offset=0,limit=Infinity) {
    const t=index.tables[name];
    if(!t || (t.folder||'')!==folder) throw new Error('Folder changed');
    let parts=index.parts?.[t.ref];
    const page=async (id,count,at)=>{
      const end=Math.min(offset+limit,count);
      const rows=parts ? await readParts(parts.slice(offset,end)) :
        (await unseal(id,await read(id))).slice(offset,end);
      if(rows.length!==end-offset) throw new Error('Invalid version');
      return {rows,folder,createdAt:t.createdAt,updatedAt:at};
    };
    if(ref===t.ref) return page(ref,t.rowCount,t.updatedAt);
    for(const entry of index.history?.[t.ref] || []) {
      if(entry.at<=Date.now()-history.lifetime) break;
      parts=entry.delta ? history.apply(parts,entry.delta) : null;
      if(entry.ref===ref) return page(ref,entry.count,entry.at);
    }
    throw new Error('Expired version');
  }
  function commit(change) {
    // Freeze mutable metadata at enqueue time. Row arrays are replaced by the editor.
    const library=change.library ? copy(change.library) : null;
    const put=Object.entries(change.put || {}).map(([n,t])=>[n,{...t}]);
    const order=change.order?.slice();
    const archive=change.archive || [];
    return enqueue(async()=>{
      const next={...index,tables:Object.assign(Object.create(null),index.tables),trash:{...index.trash},parts:{...index.parts},history:{...index.history}};
      const keep=refs(index);

      const now=Date.now();
      if(index.snapshot) {
        for(const [name,old] of Object.entries(index.snapshot.tables)) {
          const t=index.tables[name];
          if(t && t.ref!==old.ref && t.createdAt===old.createdAt && t.folder===old.folder &&
              index.snapshot.createdAt>now-history.lifetime)
            next.history[t.ref]=[await version(old,index.parts?.[t.ref],index.snapshot.createdAt)];
        }
        delete next.snapshot;
      }
      if(library) next.library=library;
      if(order) next.order=order;
      for(const name of change.remove || []) delete next.tables[name];
      for(const id of change.purge || []) delete next.trash[id];

      const pending=[];
      let updatedCache;
      async function compact(table,previous) {
        if(table.ref) {
          if(!keep.has(table.ref)) throw new Error('Uncommitted reference');
          const original=previous || Object.values(index.tables).find(t=>t.ref===table.ref);
          return {...table,contentAt:original?.contentAt || original?.updatedAt || table.updatedAt};
        }
        const ref=token(), parts=[];
        const old=previous && cache?.ref===previous.ref ? cache : null;
        const fields=new Map(), photos=new Map();
        async function store(value) {
          const id=token();
          const record=await seal(id,value);
          pending.push([id,record]);
          return id;
        }
        for(const row of table.rows) {
          const [text,photo]=split(row);
          const r=fields.get(text) || old?.fields.get(text) || await store(JSON.parse(text));
          const p=photo ? photos.get(photo) || old?.photos.get(photo) || await store(photo) : null;
          fields.set(text,r);
          if(photo) photos.set(photo,p);
          parts.push([r,p]);
        }
        next.parts[ref]=parts;
        if(previous) {
          const before=index.parts?.[previous.ref];
          if(before && before.length===parts.length &&
            before.every(([r,p],i)=>r===parts[i][0] && p===parts[i][1])) return summary(table,previous.ref);
          const oldList=next.history[previous.ref] || [];
          const entry=await version(previous,parts,Math.max(now,oldList[0]?.at || 0));
          entry.since=oldList[0]?.at ?? previous.contentAt ?? entry.since;
          next.history[ref]=[entry,...oldList];
          delete next.history[previous.ref];
          if(put.length===1) updatedCache={ref,fields,photos};
        }
        return {...summary(table,ref),contentAt:now};
      }
      for(const [name,table] of put) next.tables[name]=await compact(table,index.tables[name]);
      for(const {id,value} of archive) {
        const items=[];
        for(const [name,t] of value.items) items.push([name,await compact(t)]);
        next.trash[id]={...value,items};
      }
      next.history=history.prune(next.history,heads(next),now);
      const live=refs(next);
      for(const id of Object.keys(next.parts)) if(!live.has(id)) delete next.parts[id];
      const retired=partIds(index);
      for(const id of partIds(next)) retired.delete(id);
      const record={...await seal('index',next),envelope:box,revision:revision+1};
      await transaction(['vault'],(tx,s)=>{
        const current=s.get('index');
        current.onsuccess=()=>{
          if(current.result?.revision!==revision) {tx.abort();return;}
          for(const [id,value] of pending) s.add(value,id);
          for(const id of retired) s.delete(id);
          s.put(record,'index');
          s.put(record,'mirror');
          for(const id of keep) if(!live.has(id)) {
            s.delete(id);
            s.delete('draft:'+id);
          }
          for(const [name,table] of put) {
            const old=index.tables[name];
            if(old && !table.ref) s.delete('draft:'+old.ref);
          }
          if(put.length || change.purge?.length) {
            s.delete('legacy:backups:latest');
            s.delete('legacy:data:tables');
            s.delete('legacy:data:order');
          }
        };
      });
      index=next;
      revision++;
      if(updatedCache) cache=updatedCache;
    });
  }
  function remember(route) {
    return enqueue(async()=>{
      const record=await seal('route',route);
      await transaction(['vault'],(_,store)=>store.put(record,'route'));
    });
  }
  async function resume() {
    const record=await read('route');
    return record ? unseal('route',record) : null;
  }
  function saveDraft(name,table) {
    return enqueue(async()=>{
      const ref=index.tables[name]?.ref;
      if(!ref) throw new Error('No saved version');
      const id='draft:'+ref;
      const record=await seal(id,table);
      await transaction(['vault'],(_,store)=>store.put(record,id));
    });
  }
  async function readDraft(table) {
    const id='draft:'+table.ref;
    const record=await read(id);
    return record ? unseal(id,record) : null;
  }
  function transferPlan() {
    const library=copy(index.library || {folders:[],trash:[]});
    const names=[...new Set([...index.order,...Object.keys(index.tables)])].filter(n=>Object.prototype.hasOwnProperty.call(index.tables,n));
    const tables=names.map(n=>index.tables[n]);
    const trash=library.trash.map(({id})=>{
      const {tree,items,ownerFolder}=index.trash[id];
      for(const [,table] of items) tables.push(table);
      return {id,tree,ownerFolder,names:items.map(([name])=>name)};
    });
    return {metadata:{library,names,trash},tables,revision};
  }
  function installArchive(source,progress) {
    return enqueue(async()=>{
      if(Object.keys(index.tables).length || Object.keys(index.trash).length || index.library?.folders?.length ||
         index.snapshot) throw new Error('Storage not empty');
      const {library,names,trash}=source.metadata;
      const next={library,tables:Object.create(null),order:names,trash:Object.create(null)};
      const staged=[];
      async function load() {
        progress(staged.length+1,source.count);
        const table=await source.next();
        const item=await stage(table,key);
        staged.push(item.ref);
        return item;
      }
      try {
        for(const name of names) {
          const t=await load();
          if(t.folder && !library.folders.some(f=>f.id===t.folder)) throw new Error('Missing folder');
          next.tables[name]=t;
        }
        for(const {id,tree,ownerFolder,names:deleted} of trash) {
          const items=[];
          for(const name of deleted) items.push([name,await load()]);
          next.trash[id]={tree,ownerFolder,items};
        }
        if(!source.complete()) throw new Error('Incomplete archive');
        progress(source.count,source.count);
        const record={...await seal('index',next),envelope:box,revision:revision+1};
        await transaction(['vault'],(tx,s)=>{
          const current=s.get('index');
          current.onsuccess=()=>{
            if(current.result?.revision!==revision) {tx.abort();return;}
            s.put(record,'index');
            s.put(record,'mirror');
            s.delete('route');
          };
        });
        index=next;
        revision++;
      } catch(error) {
        await transaction(['vault'],(_,s)=>staged.forEach(id=>s.delete(id)));
        throw error;
      }
    });
  }
  function exportArchive(password,plan,progress) {
    return enqueue(async()=>{
      if(plan.revision!==revision) throw new Error('Catalog changed');
      await window.TabelTransfer.write(password,plan.metadata,plan.tables,progress);
    });
  }
  async function cleanHistory() {
    if(index.snapshot || Object.values(index.history || {}).some(list=>
        list.some(entry=>entry.at<=Date.now()-history.lifetime))) await commit({});
  }
  await cleanHistory();
  return {remember,resume,transferPlan,installArchive,exportArchive,forgetRows,versions,previous,cleanHistory,
    saveDraft,readDraft,mode:'indexeddb',loadAll,commit,expand,
    summary:name=>index.tables[name] && copy(index.tables[name]),
    readMeta:async id=>copy(id==='library'?index.library:index.trash[id] || null),
    getBackup:async()=>null
  };
};
