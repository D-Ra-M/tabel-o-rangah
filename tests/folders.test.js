const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const context = {window:{}};
vm.runInNewContext(fs.readFileSync(path.join(__dirname,'../android/folders.js'),'utf8'),context);
const tree = context.window.FolderTree;
test('Folder totals are independent of sorting and include descendants',()=>{
  const folders = [{id:'b',parent:'a'},{id:'a',parent:''},{id:'c',parent:'b'}];
  const totals = tree.totals(folders,{one:{folder:'b'},two:{folder:'c'},three:{folder:''}});
  assert.equal(totals.get('a').folders,2);
  assert.equal(totals.get('a').tables,2);
  assert.equal(totals.get('c').tables,1);
  assert.equal(tree.path(folders,'c').map(f=>f.id).join('/'),'a/b/c');
});
test('An invalid folder cycle does not stall navigation',()=>{
  assert.throws(()=>tree.path([{id:'a',parent:'b'},{id:'b',parent:'a'}],'b'),/Invalid folder tree/);
});
