window.createLibrary = async function (app) {
  const {state, getTableOrder, commit} = app;
  const $ = id => document.getElementById(id);
  const UI = window.TabelUI;
  const L = window.TabelLogic;
  const esc = L.escapeHtml;
  const data = await TabelStorage.readMeta('library') || {
    folders: [], trash: [], grid: false, sort: 'updatedAt'
  };
  data.folderSort ||= 'manual';
  if(data.folderGrid===undefined) data.folderGrid=true;
  const colors = ['#55bb83','#9391ed','#ef945d','#e77391','#5faade'];
  const extraColors = [
    '#ffb9c9','#ffafb0','#ffc399','#ffe290','#bce589','#83e3d3',
    '#ed65ab','#ea5656','#f47932','#e9bb47','#85bd43','#22b8a7',
    '#92d8ff','#7097ff','#8166e3','#c68ae9','#b68d75','#97a8b8',
    '#328eb5','#375fc9','#654db6','#aa52bc','#94604b','#66798e'
  ];
  const expiry = 30 * 86400000;
  const uid = () => 'item-' + crypto.getRandomValues(new Uint32Array(4)).join('-');
  const folder = id => data.folders.find(f => f.id === id);
  const selected = new Set();
  let current = '';
  let selectionMode = null;
  let visible = [];
  let sorting, folderSorting;
  const selectedFolders=new Set();
  let limit = 48;
  let busy = false;
  const paths = {
    expand:'M9 4H4v5m11-5h5v5M4 15v5h5m6 0h5v-5',
    keyboard:'M4 3h16q2 0 2 2v9q0 2-2 2H4q-2 0-2-2V5q0-2 2-2M6 7h.1M10 7h.1M14 7h.1M18 7h.1M7 12h10M9 19l3 3 3-3',
    list:'M4 5h1m4 0h11M4 12h1m4 0h11M4 19h1m4 0h11',
    home:'M2 11l10-8 10 8M5 10v11h5v-7h4v7h5V10',
    edit:'M4 16L16 4q2-2 4 0t0 4L8 20l-5 1zM14 6l4 4',
    import:'M12 3v12m-5-5 5 5 5-5M4 16v4h16v-4',
    export:'M12 16V3M7 8l5-5 5 5M4 16v4h16v-4',
    backup:'M3 5q0-2 2-2h11l5 5v11q0 2-2 2H5q-2 0-2-2zM8 3v6h7V3M7 20v-7h10v7',
    sort:'M4 5h10M4 11h7M4 17h4M18 5v15m-4-4 4 4 4-4',
    calendar:'M5 5h14q2 0 2 2v12q0 2-2 2H5q-2 0-2-2V7q0-2 2-2M3 10h18M8 3v4M16 3v4M8 15h2m4 0h2',
    down:'M6 9l6 6 6-6',
    copy:'M8 8h13v13H8zM4 16H3V3h13v1',
    person:'M16 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21q0-6 8-6t8 6',
    newFolder:'M2 6q0-2 2-2h6l3 3h7q2 0 2 2v9q0 2-2 2H4q-2 0-2-2zM12 10v7M8.5 13.5h7',
    clear:'M3 16l11-12q1-1 2 0l5 5q1 1 0 2L12 21H8zM9 10l8 7M11 21h10',
    lock:'M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0v3M12 14v3',
    unlock:'M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0M12 14v3',
    menu:'M3 6h18M3 12h14M3 18h18',
    search:'M17 10a7 7 0 1 1-14 0 7 7 0 1 1 14 0M15 15l6 6',
    more:'M12 5h.2M12 12h.2M12 19h.2',
    add:'M12 4v16M4 12h16',
    folder:'M2 6q0-2 2-2h6l3 3h7q2 0 2 2v9q0 2-2 2H4q-2 0-2-2z',
    back:'M15 5l-7 7 7 7',
    mic:'M9 5a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0zM5 10a7 7 0 0 0 14 0M12 17v5',
    share:'M18 5L6 12l12 7M21 5a3 3 0 1 1-6 0 3 3 0 1 1 6 0M9 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0M21 19a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
    trash:'M3 6h18M9 6V3h6v3M6 6l1 15h10l1-15M10 10v7M14 10v7',
    table:'M4 3h16v18H4zM4 9h16M4 15h16M10 9v12',
    restore:'M3 11a9 9 0 1 1 2 7M3 4v7h7',
    close:'M5 5l14 14M19 5L5 19',
    check:'M4 12l5 5L20 6',
    grid:'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z'
  };
  const icon = key => '<svg aria-hidden="true" viewBox="0 0 24 24" class="i '+key+'"><path d="'+paths[key]+'"/></svg>';
  function button(label, fn, symbol, compact = false) {
    const b = document.createElement('button');
    b.type = 'button';
    b.setAttribute('aria-label', label);
    if (symbol) b.innerHTML = icon(symbol);
    if (!compact) b.append(document.createTextNode(label));
    b.onclick = fn;
    return b;
  }
  function decorate(el, symbol) {
    el.insertAdjacentHTML('afterbegin',icon(symbol));
  }
  const backButton = document.querySelector('.btn-back');
  backButton.setAttribute('aria-label','Назад');
  backButton.innerHTML = icon('back');
  $('fabEditorBtn').innerHTML = icon('more');
  $('fabAddRowBtn').innerHTML = icon('add')+'Добавить строку';
  $('fabEditorMenu').querySelectorAll('button').forEach(b=>decorate(b,b.classList.contains('save')?'edit':b.classList.contains('clear')?'clear':'trash'));
  for (const b of document.querySelectorAll('.modal-btns button, #bulkRowBar button')) {
    const symbol = b.matches('.modal-cancel,.bulk-cancel')?'close':
      b.matches('.danger,.bulk-confirm')?'trash':b.id==='saveModalConfirm'?'add':'check';
    decorate(b,symbol);
  }
  const editorEmpty = document.createElement('div');
  editorEmpty.className='blank editorEmpty';
  editorEmpty.innerHTML=icon('person')+'<h3>Добавьте первую строку</h3>';
  document.querySelector('.table-wrap').prepend(editorEmpty);
  const rowActions = $('fabEditorMenu').querySelectorAll('.bulk-delete, .clear');
  function updateEmpty() {
    const empty = !$('tableBody').childElementCount;
    editorEmpty.hidden = !empty;
    for (const action of rowActions) action.disabled = empty;
  }
  updateEmpty();
  new MutationObserver(updateEmpty).observe($('tableBody'), {childList:true});

  const editor = $('editorView');
  const wrap = editor.querySelector('.table-wrap');
  const full = button('Полноэкранный режим', () => {
    app.closeEditorFab();
    editor.classList.remove('scrolled');
    document.body.classList.add('table-only');
    UI.snackbar('Для выхода нажмите «Назад»');
  }, 'expand');
  full.className = 'fab-mini';
  $('fabEditorMenu').prepend(full);
  let lastY = 0;
  wrap.addEventListener('scroll', () => {
    const y = Math.max(0,wrap.scrollTop);
    if (y === 0 || y > lastY + 4 || y < lastY - 24) {
      editor.classList.toggle('scrolled', y >= 65 && (y > lastY || y + wrap.clientHeight >= wrap.scrollHeight - 1));
      lastY = y;
    }
  }, {passive:true});

  let activeAction;
  function editRow(action) {
    if (activeAction === action) return;
    if (activeAction) {
      activeAction.classList.remove('confirmRow');
      activeAction.innerHTML = icon('trash');
      activeAction.setAttribute('aria-label','Удалить строку'+(activeAction.closest('tr')?.dataset.context || ''));
    }
    activeAction = action;
    if (action) {
      action.classList.add('confirmRow');
      action.innerHTML = icon('check');
      action.setAttribute('aria-label','Сохранить строку'+(action.closest('tr')?.dataset.context || ''));
    }
  }
  function finishEditing() {
    document.activeElement?.blur();
    editRow(null);
    app.autoSave(false);
    AndroidFiles.hideKeyboard();
  }
  const rows = $('tableBody');
  rows.addEventListener('focusin', e => {
    if (e.target.matches('.name-inp,.grade-inp,.n-inp'))
      editRow(e.target.closest('tr').querySelector('.del-row-btn'));
  });
  rows.addEventListener('focusout', e => {
    if (!e.relatedTarget || !e.target.closest('tr')?.contains(e.relatedTarget)) editRow(null);
  });
  // Keep the input focused until the check is clicked, before ranking moves the row.
  rows.addEventListener('mousedown', e => {
    if (e.target.closest('.confirmRow')) e.preventDefault();
  });
  rows.addEventListener('click', e => {
    if (!e.target.closest('.confirmRow')) return;
    e.stopImmediatePropagation();
    finishEditing();
  }, true);
  const hideKeyboard = button('Свернуть клавиатуру', finishEditing, 'keyboard', true);
  hideKeyboard.id = 'hideKeyboard';
  document.querySelector('.editor-topbar').append(hideKeyboard);
  window.keyboardChanged = visible => {
    document.body.classList.toggle('keyboard-open', visible);
    if (visible) app.closeEditorFab();
    else if (activeAction) {
      document.activeElement?.blur();
      editRow(null);
      app.autoSave(false);
    }
  };
  const home = $('homeView');
  home.className = 'library';
  home.innerHTML = `
    <header id="hero"><h1 id="heading"></h1><span id="summary"></span></header>
    <div id="libraryContent"><nav id="tools"></nav>
    <div id="finder" hidden><input type="search" placeholder="Поиск в текущей папке" aria-label="Поиск таблиц" id="query"></div>
    <div id="folders"></div><div id="cards"></div><footer id="selection" hidden></footer></div>`;
  $('fabContainer').classList.add('mobileFab');
  $('fabCreateBtn').innerHTML = icon('edit')+'Создать';
  const titleField = $('saveName');
  titleField.placeholder = 'Название';
  titleField.enterKeyHint = 'done';
  titleField.setAttribute('data-autofocus','');
  const titleButton = $('groupNameDisplay');
  titleButton.setAttribute('role','button');
  titleButton.setAttribute('aria-haspopup','dialog');
  titleButton.tabIndex = 0;
  titleButton.onclick = editTitle;
  titleButton.onkeydown = e => {
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      e.stopPropagation();
      editTitle();
    }
  };
  const titlePanel = $('saveModal').querySelector('.modal');
  const done = $('saveModalConfirm');
  const cancel = titlePanel.querySelector('.modal-cancel');
  cancel.className = 'discardTitle';
  cancel.setAttribute('aria-label','Отмена');
  cancel.innerHTML = icon('close');
  done.innerHTML = icon('down');
  done.setAttribute('aria-label','Сохранить и свернуть');
  titlePanel.prepend(done, $('saveModalTitle'), cancel);
  titlePanel.querySelector('.modal-btns').remove();
  const dates = document.createElement('div');
  dates.id = 'titleDates';
  titlePanel.append(dates);
  function editTitle() {
    app.closeEditorFab();
    app.autoSave(false);
    const name = state.current;
    const table = name === null ? null : state.tables[name];
    $('saveModalTitle').textContent = table ? 'Название таблицы' : 'Новая таблица';
    titleField.value = name || '';
    dates.hidden = !table;
    dates.textContent = table ? 'Последнее изменение · '+L.formatDate(table.updatedAt)+'\nСоздано · '+L.formatDate(table.createdAt) : '';
    const error = $('saveNameError');
    function validate() {
      const value = L.normalizeTableName(titleField.value);
      const duplicate = value !== name && Object.prototype.hasOwnProperty.call(state.tables,value);
      error.textContent = duplicate ? 'Таблица с таким именем уже существует' : 'Введите название';
      done.disabled = duplicate || (!!table && !value);
      // Back and the backdrop save valid input, but discard empty or invalid drafts.
      cancel.classList.toggle('modal-cancel', !value || duplicate);
      error.style.display = done.disabled ? 'block' : 'none';
    }
    titleField.oninput = validate;
    validate();
    UI.showModal('saveModal');
    titleField.setSelectionRange(titleField.value.length,titleField.value.length);
  }
  $('importFileTitle').textContent='Загрузить таблицы';
  $('importNameTitle').textContent='Загрузить таблицу';
  $('importNameMessage').textContent='Введите название таблицы';
  $('xlsxTitle').textContent='Загрузить из Excel';
  $('importFileInput').accept+=',.tabel';
  document.querySelector('.file-drop-hint').textContent='Excel, JSON или архив .tabel';
  document.querySelector('#importFileModal .modal-message').remove();
  $('importPasteText').remove();
  decorate($('fileDrop'),'import');
  for(const btn of document.querySelectorAll('#importFileModal .modal-confirm,#xlsxConfirmBtn,#importNameConfirmBtn')) {
    btn.innerHTML=icon('import')+'Загрузить';
  }
  document.body.insertAdjacentHTML('beforeend','<div class="modal-overlay" id="panel"><div class="modal library" role="dialog" aria-modal="true" id="sheet"></div></div>');
  const sheet = $('sheet');
  const panelEl = $('panel');
  const reduced = matchMedia('(prefers-reduced-motion: reduce)');
  const motion = () => !reduced.matches;
  let historyTicket=0;
  function close() {
    historyTicket++;
    if(sheet.querySelector('.historyPreview')) sheet.replaceChildren();
    window.folderAuth=null;
    window.AndroidFiles?.privateScreen?.(path(current).some(f=>!!f.lock));
    sheet.querySelectorAll('input[type=password]').forEach(input=>{input.value='';input.remove();});
    sheet.querySelector('code')?.remove();
    UI.hideModal('panel');
  }
  function panel(title, drawer = false) {
    close();
    UI.hideSnackbar();
    panelEl.classList.toggle('drawer',drawer);
    sheet.replaceChildren();
    sheet.scrollTop=0;
    const h = document.createElement('h2');
    h.textContent = title;
    const cancel = button('Закрыть',close,'close',true);
    cancel.className = 'modal-cancel';
    sheet.setAttribute('aria-label',title);
    sheet.append(cancel,h);
    UI.showModal('panel');
  }
  function option(label,fn,symbol) {
    const b = button(label,()=>{close();fn();},symbol);
    if(symbol==='trash' && !label.startsWith('Корзина')) b.classList.add('destructive');
    sheet.append(b);
    return b;
  }
  const path=id=>window.FolderTree.path(data.folders,id);
  const base = () => folder(current) ? current : '';
  // Only the open path is unlocked. Every other entry point checks its ancestors.
  function locked(f) {
    return f.lock && !path(current).includes(f);
  }
  function access(f, done) {
    const next=path(f.id).reverse().filter(locked);
    function step() {
      if(!next.length) return done();
      verify(next.shift(),step);
    }
    step();
  }
  const bytes = size=>crypto.getRandomValues(new Uint8Array(size));
  const hex = array=>Array.from(array,x=>x.toString(16).padStart(2,'0')).join('');
  async function digest(secret,salt) {
    const encoder=new TextEncoder();
    const key=await crypto.subtle.importKey('raw',encoder.encode(secret),'PBKDF2',false,['deriveBits']);
    const bits=await crypto.subtle.deriveBits({name:'PBKDF2',hash:'SHA-256',salt:encoder.encode(salt),iterations:600000},key,256);
    return hex(new Uint8Array(bits));
  }
  function field(label,secret=true) {
    const input=document.createElement('input');
    input.type=secret?'password':'text';
    input.autocomplete='off';
    input.placeholder=label;
    input.setAttribute('aria-label',label);
    input.maxLength=128;
    sheet.append(input);
    return input;
  }
  function note(message) {
    const el=document.createElement('p');
    el.textContent=message;
    el.setAttribute('role','status');
    sheet.append(el);
    return el;
  }
  function submit(label,input,task) {
    const error=note('');
    const ok=button(label,async()=>{
      ok.disabled=true;
      error.textContent='Проверка…';
      try {error.textContent=await task(ok)||'';}
      catch {error.textContent='Не удалось выполнить операцию. Попробуйте ещё раз.';}
      finally {ok.disabled=false;}
    },'check');
    ok.className='primary';
    sheet.append(ok);
    if(input) input.onkeydown=e=>{
      if(e.key==='Enter'&&!e.isComposing){e.preventDefault();e.stopPropagation();ok.click();}
    };
  }
  function setup(f,after=render) {
    panel(f.lock?'Новый пароль':'Пароль папки');
    window.AndroidFiles?.privateScreen?.(true);
    note('Данные зашифрованы на этом устройстве. Пароль дополнительно ограничивает доступ к папке в приложении.');
    const first=field('Пароль от 6 символов');
    const second=field('Повторите пароль');
    let bio=false;
    if(window.AndroidFiles?.supportsBiometric?.()) {
      const toggle=button('Вход по биометрии',()=>{
        bio=!bio;
        toggle.setAttribute('aria-pressed',String(bio));
      },'lock');
      toggle.setAttribute('aria-pressed','false');
      sheet.append(toggle);
    }
    submit('Продолжить',second,async ok=>{
      const password=first.value;
      if(password.trim().length<6) return 'Введите не менее 6 символов';
      if(password!==second.value) return 'Пароли не совпадают';
      const code=hex(bytes(12)).toUpperCase();
      const salt=hex(bytes(16));
      const hash=await digest(password,salt);
      const recovery=await digest(code,salt+'-reset');
      if(!ok.offsetWidth) return;
      panel('Код восстановления');
      window.AndroidFiles?.privateScreen?.(true);
      note('Сохраните код отдельно. Он понадобится для сброса пароля без интернета. После смены пароля старый код перестанет действовать.');
      const out=document.createElement('code');
      out.textContent=code.match(/.{4}/g).join('-');
      sheet.append(out);
      option('Код сохранён',async()=>{
        f.lock={salt,hash,recovery,bio};
        if(await save()) after();
      },'check').className='primary';
    });
    first.focus();
  }
  let authToken=0;
  // Throttle password and recovery attempts together across restarts.
  function attemptKey(lock) { return 'retry:'+lock.salt; }
  function attempts(lock) {
    try { return JSON.parse(localStorage.getItem(attemptKey(lock))) || {failures:0,until:0}; }
    catch { return {failures:0,until:0}; }
  }
  function failed(lock) {
    const failures=attempts(lock).failures+1;
    const wait=failures<5 ? 0 : Math.min(300,15*2**(failures-5));
    localStorage.setItem(attemptKey(lock),JSON.stringify({failures,until:Date.now()+wait*1000}));
    return wait;
  }

  function verify(f,done,reset=false) {
    panel(reset?'Сброс пароля':f.name);
    window.AndroidFiles?.privateScreen?.(true);
    const lock=f.lock;
    const input=field(reset?'Код восстановления':'Пароль',!reset);
    submit(reset?'Сменить пароль':'Открыть',input,async ok=>{
      const delay=Math.ceil((attempts(lock).until-Date.now())/1000);
      if(delay>0) return 'Повторите через '+delay+' с';
      const value=reset?input.value.toUpperCase().replace(/[-\s]/g,''):input.value;
      const hash=await digest(value,lock.salt+(reset?'-reset':''));
      if(hash!==(reset?lock.recovery:lock.hash)) {
        const delay=failed(lock);
        return delay ? 'Повторите через '+delay+' с' : reset?'Неверный код':'Неверный пароль';
      }
      localStorage.removeItem(attemptKey(lock));
      if(!ok.offsetWidth || lock!==f.lock || document.hidden) return;
      close();
      if(reset) setup(f,done); else done();
    });
    if(!reset) {
      if(lock.bio && window.AndroidFiles?.supportsBiometric?.()) {
        const bio=button('Открыть по биометрии',()=>{
          const token=++authToken;
          window.folderAuth=(id,success)=>{
            if(id!==token||!bio.offsetWidth||f.lock!==lock) return;
            window.folderAuth=null;
            if(success){close();done();}
            else input.focus();
          };
          AndroidFiles.unlockFolder(token);
        },'lock');
        sheet.append(bio);
        bio.click();
      }
      option('Забыли пароль?',()=>verify(f,done,true),'restore');
    }
    if(!window.folderAuth) input.focus();
  }
  function protection(f) {
    option(f.lock?'Изменить пароль':'Установить пароль',()=>setup(f),'lock');
    if(f.lock) option('Снять пароль',()=>verify(f,async()=>{
      delete f.lock;
      await save();
      render();
    }),'unlock');
  }
  function folderMenu(f) {
    panel(f.name);
    option('Выбрать',()=>{
      if(current!==f.parent || !$('finder').hidden) enter(f.parent);
      selectedFolders.add(f);
      selectionMode='manage';
      render();
      $('folders').querySelector('[aria-pressed=true]')?.scrollIntoView({block:'nearest',inline:'nearest'});
    },'check');
    option('Переместить',()=>move([],[f]),'folder');
    option('Переименовать',()=>editFolder(f,render),'edit');
    protection(f);
    option('Удалить папку',()=>remove([],f),'trash');
  }
  // Wait for release so a long press can still become a Sortable drag.
  function onHold(el,action) {
    let start, suppress=false;
    el.addEventListener('pointerdown',e=>{
      suppress=false;
      start=e.isPrimary && e.button===0 ? e : null;
    });
    el.addEventListener('pointermove',e=>{
      if(start && Math.hypot(e.clientX-start.clientX,e.clientY-start.clientY)>7) start=null;
    });
    for(const type of ['pointercancel','pointerleave']) el.addEventListener(type,()=>start=null);
    el.addEventListener('pointerup',e=>{
      if(start && e.timeStamp-start.timeStamp>=420 && !Sortable.active) {
        suppress=true;
        setTimeout(()=>{if(el.isConnected) action();},0);
      }
      start=null;
    });
    el.addEventListener('contextmenu',e=>{
      e.preventDefault();
      if(e.button===2 && !start && e.pointerType!=='touch' && !Sortable.active) action();
    });
    el.addEventListener('click',e=>{
      if(suppress) {e.stopImmediatePropagation();suppress=false;}
    },true);
  }
  function folderGestures(el,f) {
    onHold(el,()=>access(f,()=>folderMenu(f)));
  }

  function orderedFolders() {
    const list=data.folders.slice();
    const key=data.folderSort||'manual';
    if(key!=='manual') {
      const times=new Map(list.map(f=>[f.id,f[key]||0]));
      if(key==='updatedAt') for(const table of Object.values(state.tables)) {
        if(table.folder) times.set(table.folder,Math.max(times.get(table.folder)||0,table.updatedAt||0));
      }
      list.sort((a,b)=>key==='name'?collator.compare(a.name,b.name):times.get(b.id)-times.get(a.id));
      if(data.folderReverse) list.reverse();
    }
    return list;
  }
  function folderTree(container, active, choose, exclude) {
    const moving=container.classList.contains('moveTree');
    const branches = new Map();
    for (const f of orderedFolders()) {
      if (f===exclude || exclude instanceof Set && exclude.has(f)) continue;
      if (!branches.has(f.parent)) branches.set(f.parent,[]);
      branches.get(f.parent).push(f);
    }
    container.replaceChildren();
    const drawerMode = panelEl.classList.contains('drawer');
    if (!drawerMode) {
      const root=button('Главная',()=>choose(''),'home');
      root.classList.toggle('active',active==='');
      container.append(root);
    } else if (!data.folders.length) {
      const empty=document.createElement('p');
      empty.textContent='Папок пока нет';
      container.append(empty);
    }
    function branch(parent, target, depth) {
      for (const f of branches.get(parent)||[]) {
        const row=document.createElement('div');
        row.className='treeRow';
        row.classList.toggle('active',active===f.id);
        const open=button(f.name,()=>{
          if(locked(f) && !drawerMode) {
            if(container.hidden) return;
            if(moving) return access(f,()=>choose(f.id,true));
            return;
          }
          choose(f.id);
        },f.lock?'lock':'folder');
        if(drawerMode) folderGestures(open,f);
        else if(locked(f) && !moving) open.disabled=true;
        open.firstChild.style.color=f.color;
        row.append(open);
        target.append(row);
        if (locked(f)||!branches.has(f.id)) continue;
        const nested=document.createElement('div');
        nested.className=depth<5?'branches':'';
        nested.hidden=moving || (drawerMode && !!f.collapsed);
        const toggle=button('Подпапки · '+f.name,()=>{
          nested.hidden=!nested.hidden;
          if(!nested.hidden && !nested.childElementCount) branch(f.id,nested,depth+1);
          if (drawerMode) {
            f.collapsed=nested.hidden;
            save();
          }
          toggle.setAttribute('aria-expanded',String(!nested.hidden));
        },'down',true);
        toggle.setAttribute('aria-expanded',String(!nested.hidden));
        row.append(toggle);
        target.append(nested);
        if(!nested.hidden) branch(f.id,nested,depth+1);
      }
    }
    branch('',container,0);
  }
  function treeContainer() {
    const tree=document.createElement('div');
    tree.className='tree';
    sheet.append(tree);
    return tree;
  }
  function reveal(el, distance) {
    if (!motion()) return;
    el.animate([{opacity:0.45,transform:'translateX('+distance+'px)'},{opacity:1,transform:'none'}],
      {duration:230,easing:'cubic-bezier(.2,.8,.2,1)'});
  }
  // No table names or folder paths in Android saved state.
  function remember() {
    const route=path(current).some(f=>f.lock)?null:{folder:base(),table:state.current};
    TabelStorage.remember(route).catch(()=>UI.snackbar('Не удалось запомнить открытый раздел'));
  }
  async function resume() {
    const route=await TabelStorage.resume().catch(()=>null);
    if(!route || (route.folder && !folder(route.folder)) || path(route.folder).some(f=>f.lock)) return;
    if(route.folder) enter(route.folder);
    const table=state.tables[route.table];
    if(route.table && table && (table.folder || '')===base()) await app.openTable(route.table);
  }
  let homeScroll=0;
  function enterEditor() {
    remember();
    lastY=0;
    editor.classList.remove('scrolled');
    homeScroll=window.scrollY;
    document.querySelector('.table-wrap').scrollTop=0;
    reveal($('editorView'),24);
  }
  function returnHome() {
    remember();
    document.body.classList.remove('table-only');
    editRow(null);
    window.scrollTo(0,homeScroll);
    reveal($('cards'),-16);
  }
  function navigate(id) {
    const target=folder(id);
    if(target && path(id).some(locked)) return access(target,()=>enter(id));
    enter(id);
  }
  function enter(id) {
    window.AndroidFiles?.privateScreen?.(path(id).some(f=>!!f.lock));
    const changed = current!==id;
    current = id;
    remember();
    selectionMode = null;
    selected.clear();
    selectedFolders.clear();
    $('finder').hidden = true;
    $('query').value = '';
    limit = 48;
    render();
    window.scrollTo(0,0);
    if(changed) reveal($('cards'),16);
  }
  async function save(change = {}) {
    if (!await commit({...change,library:data})) {
      UI.alert('Ошибка сохранения','Откроется последняя сохранённая версия.',()=>location.reload());
      return false;
    }
    return true;
  }
  function editFolder(item, done = navigate, excluded=item) {
    panel(item?'Изменить папку':'Новая папка');
    sheet.insertAdjacentHTML('beforeend','<input maxlength="60" placeholder="Название папки" id="folderName"><div id="palette"></div>');
    let parent=item?item.parent:excluded?.size ? [...excluded][0].parent : base();
    const parentButton=button('Родительская папка',()=>{
      tree.hidden=!tree.hidden;
      parentButton.setAttribute('aria-expanded',String(!tree.hidden));
    },'folder');
    parentButton.className='parentButton';
    sheet.append(parentButton);
    const tree=treeContainer();
    function pickParent(id) {
      parent=id;
      parentButton.innerHTML=icon('folder')+'<span>'+esc(folder(id)?.name||'Главная')+'</span>'+icon('down');
      parentButton.firstChild.style.color=folder(id)?.color||'';
      parentButton.setAttribute('aria-expanded','false');
      tree.hidden=true;
      folderTree(tree,parent,pickParent,excluded);
    }
    pickParent(parent);
    $('folderName').value = item ? item.name : '';
    let color = item ? item.color : colors[0];
    const palette=$('palette');
    const extra=document.createElement('div');
    extra.id='extraColors';
    palette.after(extra);
    const expand=button('Ещё цвета',()=>expandColors(extra.hidden),'add',true);
    expand.id='expandColors';
    expand.setAttribute('aria-controls',extra.id);

    function expandColors(open) {
      extra.hidden=!open;
      expand.setAttribute('aria-expanded',String(open));
      expand.setAttribute('aria-label',open?'Скрыть цвета':'Ещё цвета');
      expand.innerHTML=icon(open?'close':'add');
    }

    function swatch(value,index) {
      const choice=button('Цвет '+(index+1),()=>{
        color=value;
        sheet.querySelector('.swatch[aria-checked="true"]')?.setAttribute('aria-checked','false');
        choice.setAttribute('aria-checked','true');
      },'check',true);
      choice.className='swatch';
      choice.style.backgroundColor=value;
      choice.setAttribute('role','radio');
      choice.setAttribute('aria-checked',String(color===value));
      return choice;
    }
    palette.append(...colors.map(swatch),expand);
    extra.append(...extraColors.map((value,i)=>swatch(value,colors.length+i)));
    expandColors(extraColors.includes(color));
    const ok = button('Сохранить',async ()=>{
      const name = $('folderName').value.trim();

      if (!name || data.folders.some(f=>f!==item && f.parent===parent && f.name===name)) {
        UI.snackbar('Введите уникальное название папки');
        return;
      }
      const f = item || {id:uid(),createdAt:Date.now()};
      Object.assign(f,{name,color,parent,updatedAt:Date.now()});
      if(!item) data.folders.push(f);
      close();
      if(await save()) done(f.id);
    },'check');
    ok.className='primary';
    sheet.append(ok);
    $('folderName').focus();
  }
  function drawer() {
    panel('Папки',true);
    folderTree(treeContainer(),current,id=>{close();navigate(id);});
    const bin=option('Корзина',()=>navigate('trash'),'trash');
    bin.className='bin';
    const count=document.createElement('span');
    count.textContent=data.trash.length;
    bin.append(count);
    bin.setAttribute('aria-label','Корзина, объектов: '+data.trash.length);
    bin.classList.toggle('active',current==='trash');
  }
  function tabs(folders,key,change) {
    const group=document.createElement('div');
    group.className='scope';
    for(const flag of [true,false]){
      const tab=button(flag?'Папки':'Таблицы',()=>{
        if(flag===folders) return;
        data[key]=flag;
        save();
        change(flag);
      },flag?'folder':'table');
      tab.classList.toggle('active',flag===folders);
      tab.setAttribute('aria-current',String(flag===folders));
      group.append(tab);
    }
    sheet.append(group);
  }
  function viewOptions(folders=current!=='trash' && !!data.viewFolders) {
    panel('Вид');
    if(current!=='trash') tabs(folders,'viewFolders',viewOptions);
    const key=folders?'folderGrid':'grid';
    for (const grid of [false,true]) {
      option(grid?'Сетка':'Список',()=>{
        data[key]=grid;
        save();render();
      },grid?'grid':'list').classList.toggle('active',data[key]===grid);
    }
  }
  function sortOptions(folders=!!data.sortFolders) {
    panel('Сортировка');
    tabs(folders,'sortFolders',sortOptions);
    const sort=folders?'folderSort':'sort';
    const reverse=folders?'folderReverse':'reverse';
    for(const [key,title] of Object.entries({updatedAt:'По изменению',createdAt:'По дате',name:'По названию',manual:'Вручную'})) {
      const active=data[sort]===key;
      const row=document.createElement('div');
      row.className='sortRow'+(active?' active':'');
      const choice=button(title,()=>{
        if(active) return;
        data[sort]=key;
        save();render();sortOptions(folders);
      },active?'check':'sort');
      row.append(choice);
      sheet.append(row);
      if(active && key!=='manual') {
        const direction=button('',()=>{
          data[reverse]=!data[reverse];
          save();render();updateDirection();
        });
        function updateDirection() {
          const label=key==='name'?(data[reverse]?'Я → А':'А → Я'):(data[reverse]?'Старые':'Новые');
          direction.textContent=label+(key==='name'?'':data[reverse]?' ↑':' ↓');
          direction.setAttribute('aria-label',label+(key==='name'?'':' сначала')+'. Изменить порядок');
        }
        direction.className='direction';
        updateDirection();
        row.append(direction);
      }
    }
    if(data[sort]==='manual') note(folders
      ? 'Удерживайте папку и перетащите её вверх или вниз, влево или вправо. Отпустите без движения, чтобы открыть меню.'
      : 'Удерживайте таблицу и перетащите её. Для выбора отпустите без движения.');
    if(!folders && ['createdAt','updatedAt'].includes(data[sort])) {
      option('Группировать по дням',()=>{
        data.grouped=data.grouped===false;save();render();sortOptions(folders);
      },'calendar').setAttribute('aria-pressed',data.grouped!==false);
    }
  }
  function menu() {
    panel('Действия');
    if(visible.length || $('folders').childElementCount) option('Выбрать',()=>{selectionMode='manage';render();},'check');
    option('Вид',viewOptions,'grid');
    if(current==='trash') {
      if(data.trash.length) option('Очистить корзину',()=>remove(data.trash.map(t=>t.id)),'trash');
      return;
    }
    option('Сортировка',sortOptions,'sort');
    option('Создать папку',()=>editFolder(),'newFolder');
    if(folder(current)) {
      protection(folder(current));
      option('Изменить папку',()=>editFolder(folder(current)),'edit');
      option('Удалить папку',()=>remove([],folder(current)),'trash');
    }
    option('Загрузить',app.fabImport,'import');
    option('Поделиться',()=>chooseForSharing(),'share').disabled=!visible.length;
    if(!current && !visible.length && (data.folders.length || data.trash.length))
      option('Перенести все данные',startTransfer,'backup');
  }
  function archivePanel(file,plan,exposed=false) {
    const importing=!!file;
    if(importing && (Object.keys(state.tables).length || data.folders.length || data.trash.length)) {
      UI.alert('Данные уже есть','Полный архив можно открыть только в пустом приложении. Ваши данные не изменены.');
      return;
    }
    panel(importing?'Открыть архив':'Перенести все данные');
    window.AndroidFiles?.privateScreen?.(true);
    if(exposed) note(importing ?
      'Архив без пароля. Открывайте только файлы из надёжного источника. Будут загружены таблицы, фото, настройки, папки и корзина.' :
      'Любой человек с файлом сможет прочитать все данные, включая фото, корзину и содержимое закрытых папок. Передавайте архив только доверенному получателю.');
    else note(importing?'Будут загружены папки, таблицы с фото, настройки и корзина.':
      'Защитите все таблицы, фото, папки, настройки и корзину паролем. Восстановить забытый пароль архива нельзя.');
    if(importing) note('Пароли папок сохранятся. Биометрию нужно настроить заново.');
    else note('История изменений остаётся на этом устройстве.');
    const first=exposed?null:field('Пароль архива');
    const second=importing||exposed?null:field('Повторите пароль');
    if(second) note('Минимум 10 символов. Сохраните файл вне телефона, а пароль отдельно.');
    const label=importing?'Загрузить':exposed?'Сохранить без пароля':'Сохранить файл';
    submit(label,second||first,async ok=>{
      const password=exposed?null:first.value;
      if(second && password.trim().length<10) return 'Введите не менее 10 символов';
      if(second && password!==second.value) return 'Пароли не совпадают';
      if((!exposed && !password) || busy) return 'Проверьте данные и повторите попытку';
      const progress=(i,total)=>{
        if(!ok.isConnected || !ok.offsetWidth || document.hidden) throw new Error('Cancelled');
        ok.textContent='Обработка · '+i+' из '+total;
      };
      busy=true;
      try {
        if(importing) {
          const source=await window.TabelTransfer.open(file,password);
          await TabelStorage.installArchive(source,progress);
          close();
          location.reload();
        } else {
          await TabelStorage.exportArchive(password,plan,progress);
          close();
        }
      } catch {
        ok.textContent=label;
        if(importing && exposed) return 'Проверьте целостность архива и свободное место.';
        return importing?'Проверьте пароль, целостность архива и свободное место. Данные не заменены.':
          'Не удалось подготовить архив. Проверьте свободное место и повторите попытку.';
      } finally {busy=false;}
    });
    first?.focus();
  }
  function startTransfer() {
    const plan=TabelStorage.transferPlan();
    const {library,trash}=plan.metadata;
    const all=[...library.folders,...trash.flatMap(t=>[...t.tree,t.ownerFolder])];
    const pending=[...new Map(all.filter(f=>f?.lock).map(f=>[f.lock.salt,f])).values()];
    function next() {
      if(pending.length) verify(pending.shift(),next);
      else {
        panel('Перенести все данные');
        note('Выберите способ сохранения файла .tabel');
        option('С паролем',()=>archivePanel(null,plan),'lock');
        option('Без пароля',()=>archivePanel(null,plan,true),'export');
      }
    }
    next();
  }
  function chooseForSharing(names=[]) {
    selected.clear();
    selectedFolders.clear();
    names.forEach(name=>selected.add(name));
    selectionMode='share';
    render();
  }
  let sharing=false;
  async function share(names,photos) {
    if(sharing || !names.length) return;
    sharing=true;
    try {
      const scope=current;
      if(photos===undefined) {
        for(const name of names) {
          const table=state.tables[name];
          const hasPhotos=table.hasPhotos ?? (await TabelStorage.expand(table)).rows.some(row=>row.photo);
          if(scope!==current || !selectionMode) return;
          if(hasPhotos) {
            panel('Поделиться таблицами');
            note('Получатель увидит имена и оценки в открытом файле JSON. Папки и пароли не переносятся.');
            option('Без фото',()=>share(names,false),'share');
            option('Вместе с фото',()=>share(names,true),'share');
            return;
          }
        }
      }
      for(const [index,name] of names.entries()) {
        const {rows,createdAt,updatedAt}=await TabelStorage.expand(state.tables[name]);
        if(!state.tables[name] || state.tables[name].folder && state.tables[name].folder!==current) return;
        if(scope!==current || !selectionMode) return;
        const output=photos ? rows : rows.map(row=>({...row,photo:''}));
        const json=JSON.stringify({name,rows:output,createdAt,updatedAt});
        if(!AndroidFiles.stage(name,json,index===0)) throw new Error();
        if(index+1<names.length) await new Promise(resolve=>setTimeout(resolve,0));
      }
      AndroidFiles.send();
    } catch {
      UI.snackbar('Не удалось подготовить файлы');
    } finally {sharing=false;}
  }
  function authorize(groups,done) {
    const pending=groups.filter(locked);
    function next() {
      if(pending.length) access(pending.shift(),next);
      else done();
    }
    next();
  }
  function move(names,groups=[]) {
    const excluded=new Set(groups);
    panel('Куда переместить');
    async function place(id,verified=false) {
      if(path(id).some(f=>excluded.has(f))) return;
      const movingNames=new Set(groups.map(g=>g.name));
      if(groups.length && data.folders.some(f=>f.parent===id && !excluded.has(f) && movingNames.has(f.name))) {
        UI.snackbar('В этом месте уже есть папка с таким названием');
        return;
      }
      groups.forEach(g=>{g.parent=id;g.updatedAt=Date.now();});
      const put = Object.create(null);
      names.forEach(n=>{put[n]={...state.tables[n],folder:id};});
      if(await save({put})) {
        Object.assign(state.tables,put);
        if(verified) enter(id); else navigate(id);
      }
    }
    option('Создать папку',()=>editFolder(null,place,excluded),'add');
    const tree=treeContainer();
    tree.classList.add('moveTree');
    folderTree(tree,groups[0]?.parent ?? base(),(id,verified)=>{close();place(id,verified);},excluded);
  }
  function remove(names,group) {
    const groups=Array.isArray(group)?group:group?[group]:[];
    if(groups.length && data.folders.some(f=>!groups.includes(f) && f.lock && path(f.id).some(g=>groups.includes(g)))){
      UI.alert('Внутри есть защищённые папки','Сначала переместите защищённые подпапки или снимите с них пароль.');
      return;
    }
    const permanent = current==='trash';
    UI.confirm(permanent?'Удалить навсегда?':'Переместить в корзину?',
      permanent?'Восстановить эти данные будет невозможно.':(groups.length?'Папки будут перемещены со всем содержимым. ':'')+'Можно восстановить в течение 30 дней.',
      ()=>permanent?purge(names):archive(names,groups),null,true,'Удалить');
  }
  async function archive(names,groups) {
    if(busy) return;
    busy=true;
    try {
      const trees=new Map(groups.map(g=>[g,{tree:[],items:[]}]));
      const owners=new Map();
      if(groups.length) {
        for(const f of data.folders) {
          const owner=trees.get(path(f.id).find(g=>trees.has(g)));
          if(owner) {owner.tree.push(f);owners.set(f.id,owner);}
        }
        for(const name of getTableOrder()) owners.get(state.tables[name].folder)?.items.push(name);
      }
      const deleted = new Set(names);

      const archive=[];
      const now=Date.now();
      function store(name,items,tree,group) {
        items.forEach(n=>deleted.add(n));
        const id=uid();
        const parent=tree.length?group.parent:state.tables[items[0]].folder;
        const owner=path(parent).find(f=>f.lock);
        data.trash.push({id,name,now,group:!!tree.length,folderId:tree.length?group.id:null,owner:owner?.id});
        archive.push({id,value:{tree,ownerFolder:owner,items:items.map(n=>[n,state.tables[n]])}});
      }
      for(const [group,{tree,items}] of trees) store(group.name,items,tree,group);
      names.forEach(n=>store(n,[n],[]));
      data.folders=data.folders.filter(f=>!owners.has(f.id));
      const order=getTableOrder().filter(n=>!deleted.has(n));
      if(await save({archive,remove:[...deleted],order})) {
        deleted.forEach(n=>delete state.tables[n]);
        state.order=order;
        navigate(owners.has(current)?groups[0].parent:current);
        UI.snackbar('Перемещено в корзину');
      }
    } finally {busy=false;}
  }
  async function purge(ids,restore=false) {
    if(busy || !ids.length) return;
    if(restore) {
      const byId=new Map(data.trash.map(record=>[record.id,record]));
      const archived=new Map(data.trash.filter(t=>t.folderId).map(t=>[t.folderId,t.id]));
      const required=new Set(ids);
      for(const id of required) {
        const parent=archived.get(byId.get(id)?.owner);
        if(parent) required.add(parent);
      }
      ids=[...required].sort((a,b)=>Number(!!byId.get(a)?.owner)-Number(!!byId.get(b)?.owner));
    }
    busy=true;
    const put=Object.create(null);
    const order=getTableOrder().slice();
    try {
      if(restore) {
        for(const id of ids) {
          const {tree,items,ownerFolder}=await TabelStorage.readMeta(id);
          if(ownerFolder && !folder(ownerFolder.id)) {
            data.folders.push({...ownerFolder,parent:''});
          }
          data.folders.push(...tree);
          tree.forEach(f=>{if(!folder(f.parent)) f.parent=data.trash.find(t=>t.id===id)?.owner||'';});
          for(const [name,t] of items) {
            const key=L.generateUniqueName(name,order);
            const owner=data.trash.find(t=>t.id===id)?.owner;
            if(!folder(t.folder)) t.folder=owner||'';
            put[key]=t;
            order.push(key);
          }
        }
      }
      data.trash=data.trash.filter(t=>!ids.includes(t.id));
      if(await save(restore ? {put,order,purge:ids} : {purge:ids})) {
        Object.assign(state.tables,put);
        state.order=order;
        if(!document.body.classList.contains('in-editor')) navigate(restore?'':current);
      }
    } finally {busy=false;}
  }
  function clean() {
    const ids=data.trash.filter(t=>Date.now()-t.now>=expiry).map(t=>t.id);
    if(ids.length) purge(ids);
    else TabelStorage.cleanHistory().catch(()=>UI.snackbar('Не удалось очистить историю'));
  }
  document.addEventListener('visibilitychange',()=>{if(!document.hidden) clean();});
  setInterval(clean,3600000);
  clean();
  function showHistory(name) {
    const parent=base();
    panel('История изменений');
    const entries=TabelStorage.versions(name,parent);
    note(name+' · Состояние перед сохранением. История доступна до 7 дней, пока хватает места.');
    if(!entries.length) note('Предыдущих версий пока нет.');
    const date=new Intl.DateTimeFormat('ru-RU',{day:'numeric',month:'long'});
    const time=new Intl.DateTimeFormat('ru-RU',{hour:'2-digit',minute:'2-digit',second:'2-digit'});
    if(entries.length) option('Выбрать дату и время',()=>{
      panel('Состояние на момент');
      note('Покажем последнюю сохранённую версию на выбранное время телефона.');
      const input=field('Дата и время',false);
      input.type='datetime-local';
      input.step='1';
      const local=ms=>{
        const d=new Date(ms);
        return new Date(ms-d.getTimezoneOffset()*60000).toISOString().slice(0,19);
      };
      input.max=local(Date.now());
      input.value=local(entries[0].at-1000);
      submit('Посмотреть',input,async()=>{
        const ms=new Date(input.value).getTime();
        if(!Number.isFinite(ms) || ms>Date.now()) return 'Укажите прошедшие дату и время';
        const instant=Math.min(ms+999,Date.now());
        if(instant<=Date.now()-window.TableHistory.lifetime) return 'Доступны только последние семь дней';
        const item=entries.slice().reverse().find(v=>v.at>instant);
        if(item && instant<item.since) return 'За это время нет сохранённой версии';
        if(base()!==parent) return;
        const t=state.tables[name];
        await previewVersion(name,parent,item || {ref:t.ref,count:t.rowCount},
          date.format(ms)+' · '+time.format(ms));
      });
      option('К истории',()=>showHistory(name),'back');
    },'calendar');
    let lastDay='',offset=0;
    function more() {
      const end=Math.min(entries.length,offset+30);
      for(;offset<end;offset++) {
        const item=entries[offset];
        const day=date.format(item.at);
        if(day!==lastDay) {note(day).className='historyDay';lastDay=day;}
        const label=time.format(item.at)+' · '+item.count+' '+app.plural(item.count,'строка','строки','строк');
        const b=option(label,()=>previewVersion(name,parent,item,day+' · '+time.format(item.at)),'table');
        b.className='historyEntry';
      }
      if(offset<entries.length) {
        const next=button('Показать ещё',()=>{next.remove();more();},'down');
        sheet.append(next);
      }
    }
    more();
  }
  async function previewVersion(name,parent,item,title) {
    panel(title);
    const ticket=historyTicket;
    const valid=()=>ticket===historyTicket && base()===parent;
    option('К истории',()=>showHistory(name),'back');
    const info=note('Открываем версию…');
    info.className='historyPreview';
    try {
      const first=await TabelStorage.previous(name,parent,item.ref,0,20);
      if(!valid()) return;
      info.textContent=name+' · '+item.count+' '+app.plural(item.count,'строка','строки','строк')+
        '. Текущая таблица сохранится.';
      const create=button('Создать копию',async()=>{
        if(!valid() || create.disabled) return;
        create.disabled=true;
        let full;
        try { full=item.count<=20 ? first : await TabelStorage.previous(name,parent,item.ref); }
        catch {info.textContent='Не удалось прочитать все строки. Обновите список.';create.disabled=false;return;}
        if(!valid()) return;
        const key=L.generateUniqueName(name+' (копия)',Object.keys(state.tables));
        const order=getTableOrder().concat(key);
        const now=Date.now();
        if(await save({put:{[key]:{...full,folder:parent,createdAt:now,updatedAt:now}},order})) {
          state.tables[key]=TabelStorage.summary(key);
          state.order=order;
          if(valid()) {close();UI.snackbar('Копия создана');}
          render();
        } else create.disabled=false;
      },'copy');
      create.className='primary';
      sheet.append(create);
      function more(page,offset) {
        for(const row of page.rows) {
          const line=document.createElement('div');
          line.className='versionRow';
          const title=document.createElement('strong');
          title.textContent=row.name||'—';
          const score=document.createElement('b');
          score.textContent='Балл '+L.calcRow(row).score;
          const values=document.createElement('small');
          values.textContent=['5','4','3','2','1','0','n'].map(k=>
            (k==='n'?'Н':k==='0'?'О':k)+' · '+((k==='n'?row.n:row.grades?.[k])||0)).join('    ');
          if(row.photo) {
            const img=new Image();
            img.loading='lazy';
            img.src=row.photo;
            img.alt='';
            line.append(img);
          }
          line.append(title,score,values);
          sheet.append(line);
        }
        offset+=page.rows.length;
        if(offset<item.count) {
          const next=button('Ещё строки',async()=>{
            next.disabled=true;
            try {
              const rows=await TabelStorage.previous(name,parent,item.ref,offset,20);
              if(valid()) {next.remove();more(rows,offset);}
            } catch { next.disabled=false;info.textContent='Не удалось открыть строки'; }
          },'down');
          sheet.append(next);
        }
      }
      more(first,0);
    } catch { if(valid()) info.textContent='Версия недоступна. Обновите список.'; }
  }
  function actions(names) {
    panel(current==='trash'?data.trash.find(t=>t.id===names[0]).name:names[0]);
    if(current==='trash') {
      option('Восстановить',()=>purge(names,true),'restore');
    } else {
      option('Выбрать',()=>{
        selected.add(names[0]);
        selectionMode='manage';
        render();
      },'check');
      option('Переименовать',()=>app.showRenameModal(names[0]),'edit');
      option('Переместить',()=>move(names),'folder');
      option('Поделиться',()=>chooseForSharing(names),'share');
      option('История изменений',()=>showHistory(names[0]),'restore');
    }
    option('Удалить',()=>remove(names),'trash');

  }
  function bar() {
    const foot=$('selection');
    foot.classList.toggle('shareOnly',selectionMode==='share');
    foot.hidden=!selectionMode;
    $('fabContainer').hidden=!!selectionMode||current==='trash';
    if(!selectionMode) return;
    const names=[...selected];
    const groups=[...selectedFolders];
    const count=groups.length+names.length;
    $('heading').textContent='Выбрано: '+count;
    $('compactTitle').textContent=$('heading').textContent;
    foot.replaceChildren();
    function add(label,fn,symbol) {
      const b=button(label,fn,symbol);
      b.disabled=!count || (symbol==='share' && groups.length>0);
      foot.append(b);
    }
    if(selectionMode==='share') {
      add('Поделиться',()=>share(names),'share');
      return;
    }
    if(current==='trash') add('Вернуть',()=>purge(names,true),'restore');
    else {
      add('Переместить',()=>authorize(groups,()=>move(names,groups)),'folder');
      add('Поделиться',()=>share(names),'share');
    }
    add('Удалить',()=>authorize(groups,()=>remove(names,groups)),'trash');
  }
  // Saving replaces the rows array, so unchanged tables can reuse their ranking.
  const previews = new WeakMap();
  function previewRows(rows) {
    if (!previews.has(rows)) {
      const leaders = L.rankRows(rows).filter(item => !item.empty).slice(0, 3);
      previews.set(rows, leaders.map(({index, score}) => {
        const name = rows[index].name.trim() || 'Без имени';
        return '<span><em>' + esc(name) + '</em><b>' + score + '</b></span>';
      }).join(''));
    }
    return previews.get(rows);
  }

  function dayLabel(time) {
    const today=new Date();
    const day=new Date(time).toDateString();
    if (day===today.toDateString()) return 'Сегодня';
    today.setDate(today.getDate()-1);
    return day===today.toDateString()?'Вчера':date.format(time);
  }
  const clock=new Intl.DateTimeFormat('ru',{hour:'2-digit',minute:'2-digit'});
  const date=new Intl.DateTimeFormat('ru',{day:'numeric',month:'short',year:'numeric'});
  const collator=new Intl.Collator('ru',{numeric:true});
  function dragOptions() {
    return {
      delay:175,delayOnTouchOnly:true,touchStartThreshold:6,fallbackTolerance:7,
      swapThreshold:.65,invertSwap:true,invertedSwapThreshold:.85,
      scrollSensitivity:55,scrollSpeed:12,animation:motion()?110:0,easing:'ease-out'
    };
  }
  function render() {
    if(!sheet.querySelector('code,input[type=password]')) window.AndroidFiles?.privateScreen?.(path(current).some(f=>!!f.lock));
    const selecting=!!selectionMode;
    if(sorting) sorting.destroy();
    sorting=null;
    folderSorting?.destroy();
    folderSorting=null;
    const trash=current==='trash';
    const term=$('query').value.trim().toLowerCase();
    const title=trash?'Корзина':folder(current)?.name||'Главная';
    $('heading').textContent=title;
    const tools=$('tools');
    tools.replaceChildren();
    if(selecting) {
      tools.append(button('Все',()=>{
        if(selected.size===visible.length && selectedFolders.size===shownFolders.length) {
          selected.clear();selectedFolders.clear();
        } else {
          visible.forEach(n=>selected.add(n));
          shownFolders.forEach(f=>selectedFolders.add(f));
        }
        render();
      },'check'),button('Отмена',()=>navigate(current),'close'));
    } else {
      tools.append(button('Меню',drawer,'menu',true));
      if(current!=='') tools.append(button('Назад',back,'back',true));
      if(!trash) tools.append(button('Новая папка',()=>editFolder(),'newFolder',true));
      tools.append(button('Поиск',()=>{
        $('finder').hidden=!$('finder').hidden;
        $('query').value='';
        if(!$('finder').hidden) $('query').focus();
        render();
      },'search',true),button('Ещё',menu,'more',true));
    }
    if(selectionMode==='share' && current==='') {
      tools.append(button('Перенести всё',startTransfer,'backup'));
    }
    const compact=document.createElement('strong');
    compact.id='compactTitle';
    compact.textContent=title;
    tools.firstElementChild.after(compact);
    $('finder').hidden=selecting||(!term && $('finder').hidden);
    const groups=$('folders');
    const shownFolders=[];
    const scroll=groups.dataset.parent===current ? groups.scrollLeft : 0;
    groups.dataset.parent=current;
    groups.replaceChildren();
    groups.className=data.folderGrid?'folderGrid':'folderList';
    if(selectionMode!=='share' && !trash) {
      const parent=base();
      const totals=data.folderGrid?null:window.FolderTree.totals(data.folders,state.tables);
      for(const f of orderedFolders()) {
        if(f.parent!==parent || (term && !f.name.toLowerCase().includes(term))) continue;
        shownFolders.push(f);
        const b=button(f.name,()=>{
          if(!selecting) return navigate(f.id);
          if(selectedFolders.has(f)) selectedFolders.delete(f); else selectedFolders.add(f);
          b.setAttribute('aria-pressed',String(selectedFolders.has(f)));
          bar();
        },'folder');
        b.dataset.id=f.id;
        if(selecting) b.setAttribute('aria-pressed',String(selectedFolders.has(f)));
        b.innerHTML='<span class="folderArt"></span><span>'+esc(f.name)+'</span>';
        if(totals && !f.lock) {
          const {folders,tables}=totals.get(f.id);
          const label=b.lastChild;
          label.className='folderLabel';
          label.innerHTML='<span>'+esc(f.name)+'</span><small><b>Папок</b> '+folders+' · <b>Таблиц</b> '+tables+'</small>';
          b.setAttribute('aria-description',label.lastChild.textContent);
        }
        if(selecting) b.firstChild.innerHTML=icon('check');
        else folderGestures(b,f);
        if(f.lock) b.insertAdjacentHTML('beforeend','<small>'+icon('lock')+'</small>');
        b.style.setProperty('--folder',f.color);
        groups.append(b);
      }
    }
    groups.scrollLeft=scroll;
    if(!selecting && !term && data.folderSort==='manual' && shownFolders.length>1) {
      folderSorting=new Sortable(groups,{
         ...dragOptions(),draggable:'button',invertSwap:data.folderGrid,swapThreshold:1,
        direction:data.folderGrid?'horizontal':'vertical',
        onEnd({oldIndex,newIndex}) {
          if(oldIndex===newIndex) return;
          const [moved]=shownFolders.splice(oldIndex,1);
          shownFolders.splice(newIndex,0,moved);
          let i=0;
          data.folders=data.folders.map(f=>f.parent===current?shownFolders[i++]:f);
          save();
        }
      });
    }
    const records=new Map(data.trash.map(t=>[t.id,t]));
    visible=trash?[...records.keys()].reverse():getTableOrder().filter(n=>(state.tables[n].folder||'')===current);
    if(term) visible=visible.filter(n=>(trash?records.get(n).name:n).toLowerCase().includes(term));
    if(!trash && data.sort!=='manual') visible.sort((a,b)=>data.sort==='name'?collator.compare(a,b):state.tables[b][data.sort]-state.tables[a][data.sort]);
    if(!trash && data.reverse && data.sort!=='manual') visible.reverse();
    const grouped=!trash && data.grouped!==false && ['updatedAt','createdAt'].includes(data.sort);
    const folderCount=groups.childElementCount;
    const tableLabel=visible.length+' '+app.plural(visible.length,'таблица','таблицы','таблиц');
    const folderLabel=folderCount+' '+app.plural(folderCount,'папка','папки','папок');
    $('summary').textContent=trash?'Удаление через 30 дней · '+visible.length:
      selectionMode==='share'?'JSON с именами и оценками без шифрования · '+tableLabel:folderLabel+' · '+tableLabel;
    const cards=$('cards');
    cards.className=data.grid?'tiles':'';
    cards.replaceChildren();
    if(!visible.length && !groups.childElementCount) {
      cards.innerHTML='<div class="blank">'+icon(trash?'trash':'table')+'<h3>'+(term?'Ничего не найдено':trash?'Корзина пуста':'Здесь пока нет таблиц')+'</h3></div>';
    }
    const chunk=document.createDocumentFragment();
    let lastDay;
    for(const key of visible.slice(0,limit)) {
      const t=trash?records.get(key):state.tables[key];
      const name=trash?t.name:key;
      if(grouped) {
        const day=dayLabel(t[data.sort]||Date.now());
        if(day!==lastDay) {
          const caption=document.createElement('h3');
          caption.className='day';
          caption.textContent=day;
          chunk.append(caption);
          lastDay=day;
        }
      }
      const card=document.createElement('article');
      card.dataset.key=key;
      card.classList.toggle('picked',selected.has(key));
      const count=trash?0:(t.rowCount ?? t.rows.length);
      const info=trash?'Осталось дней: '+Math.ceil((expiry-Date.now()+t.now)/86400000):(grouped?clock.format(t[data.sort]||Date.now()):date.format(t.updatedAt||Date.now()))+' · '+count+' '+app.plural(count,'строка','строки','строк');
      const open=button(name,()=>{
        if(selecting) {
          if(selected.has(key)) selected.delete(key); else selected.add(key);
          card.classList.toggle('picked',selected.has(key));
          open.setAttribute('aria-pressed',String(selected.has(key)));
          bar();
        } else if(trash) actions([key]); else app.openTable(key);
      });
      open.innerHTML=icon(selecting?'check':trash&&t.group?'folder':'table')+'<span><em>'+esc(name)+'</em><small>'+info+'</small></span>';
      if(!trash) {
        const thumbnail=document.createElement('span');
        thumbnail.className='preview';
        const group=folder(t.folder);
        if(group) thumbnail.style.setProperty('--folder',group.color);
        const preview = t.rows.length ? previewRows(t.rows) : '';
        thumbnail.classList.toggle('populated', Boolean(preview));
        thumbnail.innerHTML = preview || icon('table');
        open.firstChild.replaceWith(thumbnail);
        if(selecting) {
          open.setAttribute('aria-pressed',String(selected.has(key)));
          open.lastChild.insertAdjacentHTML('beforebegin',icon('check'));
        }
      }
      if(!selecting) onHold(open,()=>{
        selected.add(key);
        selectionMode='manage';
        render();
      });
      card.append(open);
      if(!selecting) card.append(button('Действия',()=>actions([key]),'more',true));
      chunk.append(card);
    }
    cards.append(chunk);
    if(visible.length>limit) cards.append(button('Показать ещё',()=>{limit+=48;render();},'down'));
    if(!trash && !selecting && data.sort==='manual' && !term) {
      sorting=new Sortable(cards,{...dragOptions(),draggable:'article',onEnd(){
        const keys=Array.from(cards.querySelectorAll('article'),el=>el.dataset.key);
        const shown=new Set(keys);
        let i=0;
        state.order=getTableOrder().map(k=>shown.has(k)?keys[i++]:k);
        commit({order:state.order});
      }});
    }
    bar();
  }
  function back() {
    if(document.body.classList.contains('table-only')) {
      document.body.classList.remove('table-only');
      editor.classList.remove('scrolled');
      UI.hideSnackbar();
      return true;
    }
    if(document.body.classList.contains('in-editor')) return false;
    if(selectionMode||!$('finder').hidden) navigate(current);
    else if(current!=='') navigate(folder(current)?.parent||'');
    else return false;
    return true;
  }
  window.libraryBack=back;
  window.leaveProtectedFolder=async()=>{
    if(sheet.querySelector('code,input[type=password]')) close();
    if(!path(current).some(f=>f.lock)) return;
    if(state.current!==null) {
      document.body.style.visibility='hidden';
      await app.goHome(true);
      document.body.style.visibility='';
    }
    document.querySelectorAll('.modal-overlay[style*="flex"]').forEach(el=>UI.hideModal(el));
    close();
    UI.hideSnackbar();
    navigate('');
  };
  const titleObserver = new IntersectionObserver(([entry])=>{
    home.classList.toggle('compact',entry.intersectionRatio < .5);
  }, {threshold:.5});
  titleObserver.observe($('heading'));
  // The drawer follows horizontal drags, the bottom sheet follows a downward pull.
  let drag;
  document.addEventListener('touchstart',event=>{
    drag=null;
    if(event.touches.length!==1 || document.body.classList.contains('in-editor')) return;
    const touch=event.touches[0];
    const inside=panelEl.contains(event.target);
    if(!inside && (event.target.closest('#folders') || selectionMode || touch.clientX>34 || event.target.closest('.modal-overlay'))) return;
    const horizontal=!inside || panelEl.classList.contains('drawer');
    if(!horizontal && sheet.scrollTop>0) return;
    drag={x:touch.clientX,y:touch.clientY,opening:!inside,horizontal,distance:0};
  },{passive:true});
  document.addEventListener('touchmove',event=>{
    if(!drag) return;
    const touch=event.touches[0];
    const dx=touch.clientX-drag.x, dy=touch.clientY-drag.y;
    const distance=drag.horizontal?(drag.opening?dx:-dx):dy;
    if(!drag.active) {
      if(Math.max(Math.abs(dx),Math.abs(dy))<10) return;
      if(distance<Math.abs(drag.horizontal?dy:dx) || distance<=0) {drag=null;return;}
      if(drag.opening) drawer();
      drag.active=true;
      drag.width=sheet.offsetWidth;
      sheet.classList.add('tracking');
    }
    drag.distance=Math.max(0,distance);
    if(!motion()) return;
    const x=drag.opening?Math.min(0,drag.distance-drag.width):-drag.distance;
    sheet.style.transform=drag.horizontal?'translateX('+x+'px)':'translateY('+drag.distance+'px)';
  },{passive:true});
  function finishDrag(event) {
    const gesture=drag;
    drag=null;
    if(!gesture?.active) return;
    const complete=event.type!=='touchcancel' && gesture.distance>65;
    const dismiss=gesture.opening?!complete:complete;
    const from=sheet.style.transform;
    sheet.style.transform='';
    sheet.classList.remove('tracking');
    if(dismiss) close();
    else if(motion() && from) sheet.animate([{transform:from},{transform:'none'}],
      {duration:180,easing:'ease-out'});
  }
  document.addEventListener('touchend',finishDrag);
  document.addEventListener('touchcancel',finishDrag);
  let timer;
  $('query').oninput=()=>{clearTimeout(timer);timer=setTimeout(()=>{limit=48;render();},150);};
  $('finder').append(button('Голосовой поиск',()=>AndroidFiles.listen(),'mic',true));
  window.voiceResult=value=>{$('query').value=value;render();};
  window.openTableFile = async path => {
    try {
      const response=await fetch(path,{cache:'no-store'});
      if(!response.ok) throw new Error();
      const reader=response.body.getReader();
      const chunks=[];
      let size=0;
      while(true) {
        const {value,done}=await reader.read();
        if(done) break;
        size+=value.length;
        if(size>100*1024*1024) {
          await reader.cancel();
          UI.alert('Файл слишком большой','Максимальный размер — 100 МБ.');
          return;
        }
        chunks.push(value);
      }
      if(state.current!==null && !await app.goHome()) return;
      document.querySelectorAll('.modal-overlay[style*="flex"]').forEach(el=>UI.hideModal(el));
      navigate(base());
      UI.hideSnackbar();
      app.runImport(await new Blob(chunks).text(),'Таблица.json',true);
    } catch {
      UI.alert('Не удалось открыть файл','Выберите доступный JSON-файл через «Загрузить».');
    }
  };
  return {render,data,base,archivePanel,icon,editTitle,enterEditor,returnHome,navigate,resume,remember};
};
