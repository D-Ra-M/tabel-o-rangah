/*
 * Подготовка фото. Фото в таблице показывается маленьким, поэтому храним компактное
 * JPEG-превью (до 400 px по длинной стороне) вместо исходника.
 *
 * HEIC/HEIF конвертируется библиотекой heic2any. Ей нужны eval и blob-воркеры, поэтому
 * она запускается в изолированном sandbox-iframe (vendor/heic/convert.html) со своей
 * политикой безопасности: у неё нет доступа к данным приложения, а в самой странице
 * приложения строгая CSP без 'unsafe-eval'.
 */
(function () {
  'use strict';

  const MAX_INPUT = 30 * 1024 * 1024;   // исходный файл
  const THUMB_SIDE = 400;               // длинная сторона превью, px
  const JPEG_QUALITY = 0.82;
  const MAX_DATA_URL = 700000;          // потолок для готового превью

  const HEIC_URL = './vendor/heic/convert.html';

  function isHeic(file) {
    return /\.(heic|heif)$/i.test(file.name || '') || /image\/(heic|heif)/i.test(file.type || '');
  }

  function readAsDataUrl(blob) {
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onload = () => resolve(reader.result);
      reader.onerror = () => reject(new Error('Не удалось прочитать файл.'));
      reader.readAsDataURL(blob);
    });
  }

  /* ---------- HEIC через изолированный iframe ---------- */
  let frame = null;
  let frameReady = null;
  let seq = 0;
  const pending = new Map();

  function onFrameMessage(ev) {
    if (!frame || ev.source !== frame.contentWindow) return;
    const msg = ev.data;
    if (!msg || typeof msg !== 'object') return;
    if (msg.type === 'ready') {
      if (frame._onReady) frame._onReady();
      return;
    }
    const job = pending.get(msg.id);
    if (!job) return;
    pending.delete(msg.id);
    clearTimeout(job.timer);
    if (msg.type === 'result' && msg.blob instanceof Blob) job.resolve(msg.blob);
    else job.reject(new Error('Не удалось преобразовать HEIC/HEIF. Выберите JPG или PNG.'));
  }

  function getFrame() {
    if (frameReady) return frameReady;
    frameReady = new Promise((resolve, reject) => {
      const iframe = document.createElement('iframe');
      iframe.setAttribute('sandbox', 'allow-scripts');
      iframe.setAttribute('aria-hidden', 'true');
      iframe.setAttribute('title', 'Конвертер HEIC');
      iframe.tabIndex = -1;
      iframe.className = 'heic-frame';
      frame = iframe;
      const fail = () => {
        frameReady = null;
        frame = null;
        iframe.remove();
        reject(new Error('Не удалось запустить встроенный конвертер HEIC/HEIF. Выберите JPG или PNG.'));
      };
      const timer = setTimeout(fail, 20000);
      iframe._onReady = () => { clearTimeout(timer); resolve(iframe); };
      iframe.onerror = () => { clearTimeout(timer); fail(); };
      window.addEventListener('message', onFrameMessage);
      iframe.src = HEIC_URL;
      document.body.appendChild(iframe);
    });
    return frameReady;
  }

  function convertHeic(file) {
    return getFrame().then(f => new Promise((resolve, reject) => {
      const id = ++seq;
      const timer = setTimeout(() => {
        pending.delete(id);
        reject(new Error('Преобразование HEIC заняло слишком много времени.'));
      }, 90000);
      pending.set(id, { resolve, reject, timer });
      f.contentWindow.postMessage({ type: 'convert', id, blob: file, quality: 0.9 }, '*');
    }));
  }

  /* ---------- Превью ---------- */
  // Check dimensions before decoding. A small compressed file can expand to
  // a bitmap larger than the entire WebView heap.
  function checkDimensions(buffer) {
    const d = new DataView(buffer);
    const length = buffer.byteLength;
    const valid = (w,h) => {
      if (!w || !h || w > 16384 || h > 16384 || w*h > 24000000) {
        throw new Error('Слишком большое разрешение фото. Выберите изображение до 24 мегапикселей.');
      }
      return true;
    };
    if (length < 24) return false;
    const tag = d.getUint32(0);
    if (tag === 0x89504e47) return valid(d.getUint32(16),d.getUint32(20));
    if ((tag >>> 8) === 0x474946) return valid(d.getUint16(6,true),d.getUint16(8,true));
    if (tag === 0x52494646 && length >= 30 && d.getUint32(8) === 0x57454250) {
      const mode = d.getUint32(12);
      if (mode === 0x56503858) return valid(1+(d.getUint32(24,true)&0xffffff),1+(d.getUint32(26,true)>>>8));
      if (mode === 0x5650384c) {
        const bits=d.getUint32(21,true);
        return valid(1+(bits&16383),1+((bits>>>14)&16383));
      }
      if (mode === 0x56503820) return valid(d.getUint16(26,true)&16383,d.getUint16(28,true)&16383);
    }
    if (d.getUint16(0) === 0xffd8) {
      let i=2;
      while (i+9<length && d.getUint8(i++)===255) {
        while (i<length && d.getUint8(i)===255) i++;
        if (i+8>=length) break;
        const marker=d.getUint8(i++);
        if (marker>=192 && marker<=207 && ![196,200,204].includes(marker))
          return valid(d.getUint16(i+5),d.getUint16(i+3));
        const size=d.getUint16(i);
        if (size<2 || marker===218) break;
        i+=size;
      }
    }
    if (d.getUint32(4) === 0x66747970) {
      let found=false;
      for(let i=8;i+16<=length;i++) {
        if(d.getUint32(i)===0x69737065 && d.getUint32(i-4)===20)
          found=valid(d.getUint32(i+8),d.getUint32(i+12));
      }
      return found;
    }
    return false;
  }

  function checkPreview(url) {
    if (!url) return true;
    try {
      const binary=atob(url.slice(url.indexOf(',')+1));
      return checkDimensions(Uint8Array.from(binary,c=>c.charCodeAt(0)).buffer);
    } catch { return false; }
  }

  async function loadBitmap(blob) {
    try {
      if (typeof createImageBitmap === 'function') return await createImageBitmap(blob);
    } catch (e) { /* пробуем через <img> */ }
    const url = URL.createObjectURL(blob);
    try {
      return await new Promise((resolve, reject) => {
        const image = new Image();
        image.onload = () => resolve(image);
        image.onerror = () => reject(new Error('Формат изображения не поддерживается этим браузером.'));
        image.src = url;
      });
    } finally {
      URL.revokeObjectURL(url);
    }
  }

  async function bitmapToThumb(bitmap) {
    const width = bitmap.width || bitmap.naturalWidth;
    const height = bitmap.height || bitmap.naturalHeight;
    if (!width || !height) {
      if (bitmap.close) bitmap.close();
      throw new Error('Не удалось определить размер изображения.');
    }
    const scale = Math.min(1, THUMB_SIDE / Math.max(width, height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(width * scale));
    canvas.height = Math.max(1, Math.round(height * scale));
    const ctx = canvas.getContext('2d');
    if (!ctx) {
      if (bitmap.close) bitmap.close();
      throw new Error('Не удалось подготовить изображение.');
    }
    ctx.fillStyle = '#ffffff'; // JPEG без прозрачности
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
    if (bitmap.close) bitmap.close();
    const blob = await new Promise((resolve, reject) => {
      canvas.toBlob(b => b ? resolve(b) : reject(new Error('Не удалось сжать изображение.')), 'image/jpeg', JPEG_QUALITY);
    });
    const dataUrl = await readAsDataUrl(blob);
    if (dataUrl.length > MAX_DATA_URL) throw new Error('Даже после сжатия фото получилось слишком большим. Выберите другое изображение.');
    return dataUrl;
  }

  // Файл (JPG/PNG/WebP/AVIF/GIF/HEIC) -> data-URL с компактным JPEG-превью.
  async function process(file) {
    if (file.size > MAX_INPUT) throw new Error('Размер фотографии превышает 30 МБ.');
    if (!checkDimensions(await file.slice(0,2097152).arrayBuffer()))
      throw new Error('Не удалось определить размер фотографии. Выберите JPG или PNG.');
    let source = file;
    if (isHeic(file)) source = await convertHeic(file);
    return bitmapToThumb(await loadBitmap(source));
  }

  window.TabelPhoto = { MAX_INPUT, isHeic, process, checkPreview };
})();
