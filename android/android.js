window.androidBack = function () {
  const visible = selector => Array.from(document.querySelectorAll(selector)).find(el => el.offsetWidth);
  if (visible('.modal-overlay[style*="flex"], #fabMenu.open, #fabEditorMenu.open')) {
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', cancelable: true }));
    return true;
  }
  if (window.libraryBack && window.libraryBack()) return true;
  const action = visible('.bulk-action-bar .bulk-cancel, #fabDoneBtn') || visible('[data-click="goHome"]');
  if (!action) return false;
  action.click();
  return true;
};
