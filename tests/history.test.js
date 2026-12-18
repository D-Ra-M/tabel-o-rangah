const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const context = {window:{}};
vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../android/history.js'),'utf8'),context);
const H = context.window.TableHistory;
test('Version reconstruction handles ranking changes, duplicate rows, photos and clearing',()=>{
  let seed=68;
  function random() {seed=(Math.imul(seed,1664525)+1013904223)>>>0;return seed/4294967296;}
  const rows=()=>Array.from({length:Math.floor(random()*100)},()=>[
    'row'+Math.floor(random()*12),random()<.5?null:'photo'+Math.floor(random()*8)]);
  let current=rows();
  const versions=[];
  for(let n=0;n<150;n++){
    const next=n%19===0?[]:rows();
    versions.unshift({before:current,delta:H.difference(current,next)});
    current=next;
  }
  for(const {before,delta} of versions){
    current=H.apply(current,delta);
    assert.deepEqual(Array.from(current),before);
  }
});
test('History expiration and storage budget preserve the latest reconstructible chain',()=>{
  const now=H.lifetime*2,live=new Set(['a','b']);
  const result=H.prune({a:[{at:now,bytes:H.budget-1},{at:now-2,bytes:5},{at:now-3,bytes:1}],
    b:[{at:now-1,bytes:1},{at:now-H.lifetime,bytes:1}],c:[{at:now,bytes:1}]},live,now);
  assert.equal(result.a.length,1);
  assert.equal(result.b.length,1);
  assert.equal(result.c,undefined);
  assert.equal(Object.keys(H.prune({a:[{at:now-H.lifetime,bytes:1}]},live,now)).length,0);
});
