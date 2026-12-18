/* Portable archive. The first authenticated record defines the exact sequence
 * of tables. Each record has an independent nonce and a bound ordinal. */
window.TabelTransfer = (() => {
  'use strict';
  const enc=new TextEncoder(), dec=new TextDecoder('utf-8',{fatal:true});
  const magic='TABEL36\n';
  const openMagic='OPEN037\n';
  const embeddedKey=raw=>crypto.subtle.importKey('raw',raw,'AES-GCM',false,['encrypt','decrypt']);
  const limit=128*1024*1024;
  const random=n=>crypto.getRandomValues(new Uint8Array(n));
  const options=(iv,i)=>({name:'AES-GCM',iv,additionalData:enc.encode(magic+i)});
  async function derive(password,salt) {
    const base=await crypto.subtle.importKey('raw',enc.encode(password),'PBKDF2',false,['deriveKey']);
    return crypto.subtle.deriveKey({name:'PBKDF2',salt,iterations:600000,hash:'SHA-256'},
      base,{name:'AES-GCM',length:256},false,['encrypt','decrypt']);
  }
  function check(ok) { if(!ok) throw new Error('Invalid archive'); }
  function append(bytes) {
    for(let i=0;i<bytes.length;i+=24576) {
      const chunk=bytes.subarray(i,i+24576);
      check(AndroidFiles.archiveChunk(btoa(String.fromCharCode(...chunk))));
    }
  }
  async function write(password,metadata,tables,progress) {
    const exposed=password===null;
    check(exposed || password.length>=10);
    // In open mode the random key travels WITH the file. This framing
    // detects accidental corruption but provides no confidentiality.
    const salt=random(exposed?32:16);
    const key=exposed ? await embeddedKey(salt) : await derive(password,salt);
    let i=0;
    async function record(value) {
      const bytes=enc.encode(JSON.stringify(value));
      check(bytes.length<=limit);
      const iv=random(12);
      const sealed=await crypto.subtle.encrypt(options(iv,i++),key,bytes);
      const length=new Uint8Array(4);
      new DataView(length.buffer).setUint32(0,sealed.byteLength);
      append(length);
      append(iv);
      append(new Uint8Array(sealed));
    }
    check(AndroidFiles.beginArchive());
    try {
      append(enc.encode(exposed?openMagic:magic));
      append(salt);
      await record(metadata);
      for(const table of tables) {
        progress(i,tables.length);
        const draft=await TabelStorage.readDraft(table);
        await record(draft || await TabelStorage.expand(table));
      }
      progress(tables.length,tables.length);
      check(AndroidFiles.finishArchive());
    } catch(error) {
      AndroidFiles.cancelArchive();
      throw error;
    }
  }
  function validate(meta) {
    const {library,names,trash}=meta;
    check(Array.isArray(names) && Array.isArray(trash) && Array.isArray(library.folders) &&
      Array.isArray(library.trash) && library.trash.length===trash.length);
    const safeId=id=>typeof id==='string' && /^[a-zA-Z0-9_-]{1,128}$/.test(id) &&
      !(id in Object.prototype) && id!=='trash' && id!=='library';
    const nameOk=n=>typeof n==='string' && n.length>0 && n.length<=200;
    check(names.every(nameOk) && new Set(names).size===names.length);
    const folders=library.folders;
    const ids=new Set(folders.map(f=>f.id));
    check(ids.size===folders.length);
    function folder(f) {
      check(safeId(f.id) && nameOk(f.name) && /^#[a-f0-9]{6}$/i.test(f.color));
      if(f.lock) {
        check(['hash','recovery','salt'].every(k=>typeof f.lock[k]==='string' && /^[0-9a-f]+$/i.test(f.lock[k])));
        // The biometrics enrolled on a different device must be opted into again.
        f.lock.bio=false;
      }
    }
    for(const f of folders) {
      folder(f);
      check(!f.parent || ids.has(f.parent));
      window.FolderTree.path(folders,f.id);
    }
    const seen=new Set();
    for(const [i,t] of trash.entries()) {
      check(safeId(t.id) && !seen.has(t.id) && library.trash[i].id===t.id &&
        Array.isArray(t.names) && t.names.every(nameOk) && Array.isArray(t.tree));
      seen.add(t.id);
      t.tree.forEach(folder);
      if(t.ownerFolder) folder(t.ownerFolder);
    }
  }
  async function open(file,password) {
    let pos=0, i=0;
    async function take(size) {
      check(size>0 && pos+size<=file.size);
      const blob=file.slice(pos,pos+size);
      pos+=size;
      return new Uint8Array(await blob.arrayBuffer());
    }
    const exposed=password===null;
    check(dec.decode(await take(magic.length))===(exposed?openMagic:magic));
    const key=exposed ? await embeddedKey(await take(32)) : await derive(password,await take(16));
    async function record() {
      const size=new DataView((await take(4)).buffer).getUint32(0);
      check(size>16 && size<=limit+16);
      const iv=await take(12);
      const plain=await crypto.subtle.decrypt(options(iv,i++),key,await take(size));
      return JSON.parse(dec.decode(plain));
    }
    const metadata=await record();
    validate(metadata);
    const count=metadata.trash.reduce((n,t)=>n+t.names.length,metadata.names.length);
    return {metadata,count,complete:()=>pos===file.size && i===count+1,async next() {
      const table=await record();
      check(Array.isArray(table.rows) && table.rows.every(r=>r && typeof r.name==='string' &&
        (!r.photo || (window.TabelLogic.sanitizeRow(r).photo===r.photo && window.TabelPhoto.checkPreview(r.photo)))));
      return {rows:table.rows,createdAt:table.createdAt,updatedAt:table.updatedAt,folder:table.folder||''};
    }};
  }
  return {write,open,magic,openMagic};
})();
