window.FolderTree = (() => {
  'use strict';
  function path(folders,id) {
    const seen=new Set(), parts=[];
    while(id) {
      if(seen.has(id)) throw new Error('Invalid folder tree');
      seen.add(id);
      const f=folders.find(item=>item.id===id);
      if(!f) break;
      parts.push(f);
      id=f.parent;
    }
    return parts.reverse();
  }
  function totals(folders,tables) {
    const totals=new Map();
    for(const f of folders) totals.set(f.id,{parent:f.parent,tables:0,folders:0,pending:0});
    for(const table of Object.values(tables)) {
      const owner=totals.get(table.folder);
      if(owner) owner.tables++;
    }
    for(const node of totals.values()) {
      const parent=totals.get(node.parent);
      if(parent) parent.pending++;
    }
    const leaves=[];
    for(const node of totals.values()) if(!node.pending) leaves.push(node);
    while(leaves.length) {
      const child=leaves.pop();
      const parent=totals.get(child.parent);
      if(!parent) continue;
      parent.folders+=1+child.folders;
      parent.tables+=child.tables;
      if(--parent.pending===0) leaves.push(parent);
    }
    return totals;
  }
  return {path,totals};
})();
