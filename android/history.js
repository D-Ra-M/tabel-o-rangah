/* Each version describes how to reconstruct the previous row order from
 * the following one. Unchanged ranges share the existing immutable records. */
window.TableHistory = (() => {
  'use strict';
  const lifetime=7*86400000;
  const budget=32*1024*1024;
  function difference(before,after) {
    const positions=new Map(after.map(([r,p],i)=>[r+(p||''),i]));
    const delta=[];
    for(const pair of before) {
      const i=positions.get(pair[0]+(pair[1]||''));
      const last=delta[delta.length-1];
      if(i===undefined) delta.push(pair);
      else if(last && typeof last[0]==='number' && last[0]+last[1]===i) last[1]++;
      else delta.push([i,1]);
    }
    return delta;
  }
  function apply(current,delta) {
    const rows=[];
    for(const pair of delta) {
      if(typeof pair[0]==='string') rows.push(pair);
      else for(let i=0;i<pair[1];i++) rows.push(current[pair[0]+i]);
    }
    return rows;
  }
  function prune(history,live,now) {
    const queue=[];
    for(const [id,list] of Object.entries(history)) {
      if(!live.has(id)) {delete history[id];continue;}
      for(const entry of list) queue.push({id,entry});
    }
    queue.sort((a,b)=>b.entry.at-a.entry.at);
    const kept={}, blocked=new Set();
    let used=0;
    for(const {id,entry} of queue) {
      if(blocked.has(id)) continue;
      if(entry.at<=now-lifetime || used+entry.bytes>budget) {
        blocked.add(id);
        continue;
      }
      used+=entry.bytes;
      (kept[id] ||= []).push(entry);
    }
    return kept;
  }
  return {difference,apply,prune,lifetime,budget};
})();
