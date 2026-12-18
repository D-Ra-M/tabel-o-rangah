/* Only the intercepted top-level document receives this per-WebView capability.
 * Android exposes the raw Java object to subframes as well. */
(() => {
  'use strict';
  const script=document.currentScript;
  const capability=script.dataset.capability;
  script.remove();
  if(window!==window.top || location.href!=='https://appassets.androidplatform.net/index.html' ||
      !window.NativeFiles || !capability || capability.startsWith('__')) return;
  const api={};
  for(const name of ['restoring','privateScreen','vaultKey','unlockFolder','listen',
    'supportsBiometric','beginArchive','archiveChunk','finishArchive','cancelArchive','stage','send','ready','hideKeyboard','save']) {
    api[name]=(...args)=>window.NativeFiles[name](capability,...args);
  }
  Object.defineProperty(window,'AndroidFiles',{value:Object.freeze(api)});
})();
